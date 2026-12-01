package com.petpal.shared.storage

import com.petpal.shared.data.AppBuildConfig
import com.petpal.shared.data.BackendEndpoint
import com.petpal.shared.data.InMemoryBackendSettings
import com.petpal.shared.data.createBackendSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KeyValueStoresTest {

    @Test
    fun skinStoreUsesTheSameKeyAsBefore() {
        val kv = InMemoryKeyValueStore()
        val store = KeyValueSkinStore(kv)
        assertNull(store.load())
        store.save("mochi")
        assertEquals("mochi", store.load())
        assertEquals("mochi", kv.getString("skin")) // clave histórica de Android
    }

    @Test
    fun recentWordsRoundTripAsLines() {
        val kv = InMemoryKeyValueStore()
        val store = KeyValueRecentWordsStore(kv)
        assertEquals(emptyList(), store.load())
        store.save(listOf("LUNA", "TIJERA"))
        assertEquals("LUNA\nTIJERA", kv.getString("letter_cake_recent"))
        assertEquals(listOf("LUNA", "TIJERA"), store.load())
        kv.putString("letter_cake_recent", "\nSOL\n\n")
        assertEquals(listOf("SOL"), store.load())
    }

    @Test
    fun backendSettingsPersistAndReset() {
        val default = BackendEndpoint("http://localhost:8080", "dev-token")
        val kv = InMemoryKeyValueStore()
        val settings = KeyValueBackendSettings(kv, default)
        assertEquals(default, settings.current)
        assertFalse(settings.isCustom)
        val tunnel = BackendEndpoint("https://x.trycloudflare.com", "tok")
        settings.save(tunnel)
        assertEquals(tunnel, KeyValueBackendSettings(kv, default).current) // sobrevive a reiniciar
        assertTrue(settings.isCustom)
        settings.reset()
        assertEquals(default, settings.current)
        assertFalse(settings.isCustom)
    }

    @Test
    fun onlyDebugBuildsUseTheStoredServer() {
        val kv = InMemoryKeyValueStore()
        KeyValueBackendSettings(kv, BackendEndpoint("http://a", "t")).save(BackendEndpoint("https://saved", "s"))

        val debug = createBackendSettings(AppBuildConfig("http://build", "b", isDebug = true)) { KeyValueBackendSettings(kv, it) }
        assertEquals(BackendEndpoint("https://saved", "s"), debug.current)
        assertEquals(BackendEndpoint("http://build", "b"), debug.default)

        var created = false
        val release = createBackendSettings(AppBuildConfig("http://build", "b", isDebug = false)) {
            created = true
            KeyValueBackendSettings(kv, it)
        }
        assertIs<InMemoryBackendSettings>(release)
        assertEquals(BackendEndpoint("http://build", "b"), release.current)
        assertFalse(created, "en release no se abre el almacén del servidor")
    }

    @Test
    fun buildConfigNeverPrintsTheToken() {
        val text = AppBuildConfig("http://build", "secret-token-123", isDebug = true).toString()
        assertFalse("secret-token-123" in text)
    }
}
