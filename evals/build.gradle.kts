plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.kotlinSerialization)
    application
}

group = "com.petpal"
version = "0.1.0"

kotlin {
    jvmToolchain(17)
}

application {
    mainClass.set("com.petpal.evals.MainKt")
    applicationName = "evals"
    // Salida en UTF-8 (acentos) también en la consola de Windows con JDK 17.
    applicationDefaultJvmArgs = listOf("-Dfile.encoding=UTF-8", "-Dsun.stdout.encoding=UTF-8", "-Dsun.stderr.encoding=UTF-8")
}

// Evaluación del cerebro de Pipo contra un servidor en marcha (docs/EVALS.md). Herramienta de
// desarrollo: no forma parte de la app ni del servidor. Solo usa librerías que el repositorio ya tiene.
dependencies {
    implementation(project(":protocol"))
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    // Juez semántico opcional (--judge): SDK oficiales, los mismos que usa el servidor.
    implementation(libs.openai.java)
    implementation(libs.anthropic.java)

    testImplementation(libs.kotlin.test)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.ktor.client.mock)
}

tasks.test {
    useJUnitPlatform()
}
