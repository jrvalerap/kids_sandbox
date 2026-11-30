package com.petpal.shared.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackendSettingsTest {
    private val build = BackendEndpoint("http://localhost:8080", "dev-token")

    @Test
    fun validatesUrlAndToken() {
        assertTrue(BackendEndpoint.isValidUrl("https://abc-def.trycloudflare.com"))
        assertTrue(BackendEndpoint.isValidUrl("http://192.168.0.14:8080/"))
        assertFalse(BackendEndpoint.isValidUrl("abc.trycloudflare.com"))
        assertFalse(BackendEndpoint.isValidUrl("https://"))
        assertFalse(BackendEndpoint.isValidUrl("https://a b.com"))
        assertTrue(BackendEndpoint.isValidToken("Abc123_-xyz"))
        assertFalse(BackendEndpoint.isValidToken(""))
        assertFalse(BackendEndpoint.isValidToken("con espacio"))
        assertFalse(BackendEndpoint.isValidToken("abc\u0016")) // ^V de un pegado fallido
    }

    @Test
    fun cleansPastedValues() {
        assertEquals(
            BackendEndpoint("https://x.trycloudflare.com", "tok"),
            BackendEndpoint.cleaned("  https://x.trycloudflare.com/ \n", " tok\n"),
        )
    }

    @Test
    fun savedEndpointOverridesBuildUntilReset() {
        val settings = InMemoryBackendSettings(build)
        assertEquals(build, settings.current)
        assertFalse(settings.isCustom)
        val tunnel = BackendEndpoint("https://x.trycloudflare.com", "t")
        settings.save(tunnel)
        assertEquals(tunnel, settings.current)
        assertTrue(settings.isCustom)
        settings.reset()
        assertEquals(build, settings.current)
    }
}
