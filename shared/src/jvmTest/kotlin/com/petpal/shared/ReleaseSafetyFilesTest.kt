package com.petpal.shared

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * PC-03: revisa el código real de la app (composeApp) para que la opción «Servidor», el ajuste de
 * voz por adb y el servidor guardado dependan solo de [com.petpal.shared.data.DevOptions] (es decir,
 * de `BuildConfig.DEBUG`), y que la URL y el token del backend no lleguen a textos de UI ni a logs.
 */
class ReleaseSafetyFilesTest {
    private val app = File("../composeApp/src")
    private val shared = File("src")

    private fun kotlinFiles(dir: File) = dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    @Test
    fun debugOnlyFeaturesGoThroughDevOptions() {
        val activity = File(app, "androidMain/kotlin/com/petpal/app/MainActivity.kt").readText()
        val application = File(app, "androidMain/kotlin/com/petpal/app/PetPalApplication.kt").readText()
        assertTrue("DevOptions(buildConfig.isDebug)" in application, "PetPalApplication debe crear DevOptions con la marca de desarrollo de la compilación")
        assertTrue("serverSettingsForMenu(" in activity, "La opción «Servidor» del menú debe pasar por DevOptions")
        assertTrue("devOptions.voiceTuning" in activity, "handleVoiceTuning debe comprobar DevOptions.voiceTuning")
        assertTrue("devOptions.persistentServer" in application, "El servidor guardado solo existe en desarrollo")
        // Ningún otro uso de BuildConfig.DEBUG: una sola decisión, probada en DevOptionsTest.
        val debugUses = kotlinFiles(app).sumOf { Regex("BuildConfig\\.DEBUG").findAll(it.readText()).count() }
        assertTrue(debugUses == 1, "BuildConfig.DEBUG solo debe leerse una vez, al crear AppBuildConfig (usos: $debugUses)")
    }

    @Test
    fun urlAndTokenNeverReachLogs() {
        val secretNames = Regex("baseUrl|appToken|BACKEND_URL|APP_TOKEN|backendSettings|BackendEndpoint|\\.current\\b")
        val logCall = Regex("""(Log\.[vdiwe]|println|print)\((.*)\)""")
        val offenders = (kotlinFiles(app) + kotlinFiles(shared)).flatMap { file ->
            file.readLines().filter { line -> logCall.find(line)?.let { secretNames.containsMatchIn(it.groupValues[2]) } == true }
                .map { "${file.name}: ${it.trim()}" }
        }
        assertTrue(offenders.isEmpty(), "Logs con datos del servidor:\n" + offenders.joinToString("\n"))
    }

    @Test
    fun uiStringsHaveNoServerAddressesOrTokens() {
        val resources = File(app, "commonMain/composeResources").walkTopDown()
            .filter { it.isFile && it.name == "strings.xml" }.toList() +
            File(app, "androidMain/res").walkTopDown().filter { it.isFile && it.name == "strings.xml" }.toList()
        assertTrue(resources.isNotEmpty())
        val forbidden = Regex("""localhost|10\.0\.2\.2|trycloudflare|dev-token|https?://[a-z0-9]""", RegexOption.IGNORE_CASE)
        val offenders = resources.flatMap { file -> file.readLines().filter { forbidden.containsMatchIn(it) }.map { "${file.path}: ${it.trim()}" } }
        assertTrue(offenders.isEmpty(), "Textos de UI con direcciones o tokens:\n" + offenders.joinToString("\n"))
    }
}
