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
