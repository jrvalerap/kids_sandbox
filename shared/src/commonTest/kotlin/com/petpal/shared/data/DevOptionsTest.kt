package com.petpal.shared.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** PC-03: lo que es solo de desarrollo no existe en release, y la URL y el token no se filtran. */
class DevOptionsTest {
    private val settings = InMemoryBackendSettings(BackendEndpoint("https://secreto.example.com", "token-super-secreto"))

    @Test
    fun releaseHasNoServerOptionNorVoiceTuning() {
        val release = DevOptions(isDebug = false)
        assertFalse(release.serverOption)
        assertFalse(release.voiceTuning)
        assertFalse(release.persistentServer)
        assertNull(release.serverSettingsForMenu(settings))
    }

    @Test
    fun debugKeepsDeveloperTools() {
        val debug = DevOptions(isDebug = true)
        assertTrue(debug.serverOption && debug.voiceTuning && debug.persistentServer)
        assertSame(settings, debug.serverSettingsForMenu(settings))
    }

    @Test
    fun endpointNeverPrintsUrlOrToken() {
        val text = settings.current.toString() + " " + listOf(settings.current) + " ${settings.current}"
        assertFalse("secreto" in text, "toString no debe incluir la URL ni el token: $text")
        // La igualdad sigue funcionando (data class).
        assertEquals(BackendEndpoint("a", "b"), BackendEndpoint("a", "b"))
    }
}
