import java.util.Properties

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

// Configuración local (no versionada): backend y token de la app.
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun prop(key: String, default: String) = (localProps.getProperty(key) ?: providers.gradleProperty(key).orNull ?: default)

kotlin {
    jvmToolchain(17)
    androidTarget()
    // iosArm64(); iosSimulatorArm64()  // + MainViewController.kt y adaptadores iOS (ver docs/ARCHITECTURE.md)

    sourceSets {
        commonMain.dependencies {
            implementation(project(":shared"))
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(libs.lifecycle.viewmodel.compose)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.kotlinx.coroutines.android)
        }
    }
}

compose.resources {
    packageOfResClass = "com.petpal.app.resources"
    publicResClass = false
}

android {
    namespace = "com.petpal.app"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.petpal.app"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "0.1.0"
        // 10.0.2.2 = el PC anfitrión visto desde el emulador de Android.
        buildConfigField("String", "BACKEND_URL", "\"${prop("petpal.backendUrl", "http://10.0.2.2:8080")}\"")
        buildConfigField("String", "APP_TOKEN", "\"${prop("petpal.appToken", "dev-token")}\"")
    }
    buildFeatures { buildConfig = true }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// PC-18: auditoría de SDK (Google Families / Apple Kids). Falla la compilación si el classpath de
// ejecución de la app incluye un grupo prohibido (anuncios, analítica, atribución, rastreo) o un
// grupo que no está en la lista de aprobados. Detalles y cómo aprobar uno nuevo: docs/PARENTAL_CONTROLS.md.
val auditSdks = tasks.register("auditSdks") {
    group = "verification"
    description = "Comprueba que la app no incluye SDK de anuncios, analítica ni rastreo (PC-18)."
    // Grupos Maven aprobados: coincidencia exacta o prefijo terminado en '.'. Añadir solo tras revisar el SDK.
    val allowed = listOf(
        "androidx.", "org.jetbrains.", "com.google.android.material", "com.google.guava",
        "com.google.errorprone", "com.google.code.findbugs", "com.google.j2objc", "org.checkerframework",
        "org.jspecify",
        // Cliente HTTP con el servidor de PetPal (Ktor + OkHttp) y fachada de logs sin envío a terceros.
        "io.ktor", "com.squareup.okhttp3", "com.squareup.okio", "org.slf4j",
    )
    // Prohibidos siempre, aunque alguien los añada a la lista de aprobados (prefijo de "grupo:artefacto").
    val denied = listOf(
        "com.google.android.gms:play-services-ads", "com.google.android.gms:play-services-measurement",
        "com.google.android.gms:play-services-analytics", "com.google.android.gms:play-services-appset",
        "com.google.firebase:firebase-analytics", "com.google.firebase:firebase-measurement",
        "com.google.firebase:firebase-crashlytics", "com.google.firebase:firebase-perf",
        "com.google.ads", "com.facebook", "com.appsflyer", "com.adjust", "io.branch", "com.kochava",
        "com.mixpanel", "com.amplitude", "com.segment", "com.flurry", "com.yandex", "com.onesignal",
        "com.unity3d.ads", "com.applovin", "com.ironsource", "com.chartboost", "com.vungle", "com.mopub",
        "com.inmobi", "com.bugsnag", "io.sentry", "com.newrelic", "com.datadoghq", "com.instabug",
    )
    val roots = listOf("debugRuntimeClasspath", "releaseRuntimeClasspath").map { name ->
        configurations.named(name).flatMap { it.incoming.resolutionResult.rootComponent }
    }
    inputs.property("allowed", allowed)
    inputs.property("denied", denied)
    val report = layout.buildDirectory.file("reports/sdk-audit.txt")
    outputs.file(report)
    doLast {
        val modules = sortedSetOf<String>()
        fun visit(component: org.gradle.api.artifacts.result.ResolvedComponentResult, seen: MutableSet<Any>) {
            if (!seen.add(component.id)) return
            // Los módulos del repositorio (:shared, :protocol) no son SDK externos.
            if (component.id !is org.gradle.api.artifacts.component.ProjectComponentIdentifier) {
                component.moduleVersion?.let { modules += "${it.group}:${it.name}" }
            }
            component.dependencies.filterIsInstance<org.gradle.api.artifacts.result.ResolvedDependencyResult>()
                .forEach { visit(it.selected, seen) }
        }
        roots.forEach { visit(it.get(), mutableSetOf()) }
        val problems = modules.mapNotNull { module ->
            val group = module.substringBefore(':')
            when {
                denied.any { if (':' in it) module.startsWith(it) else group == it || group.startsWith("$it.") } ->
                    "PROHIBIDO   $module"
                allowed.none { group == it.removeSuffix(".") || group.startsWith(if (it.endsWith(".")) it else "$it.") } ->
                    "NO APROBADO $module"
                else -> null
            }
        }
        report.get().asFile.writeText((listOf("Módulos revisados: ${modules.size}") + problems).joinToString("\n"))
        if (problems.isNotEmpty()) {
            throw GradleException(
                "Auditoría de SDK (PC-18) fallida:\n" + problems.joinToString("\n") +
                    "\nRevisa docs/PARENTAL_CONTROLS.md (PC-18) antes de aprobar un SDK nuevo.",
            )
        }
    }
}
tasks.matching { it.name == "preBuild" || it.name == "check" }.configureEach { dependsOn(auditSdks) }
