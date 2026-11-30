package com.petpal.server

import com.petpal.protocol.CHAT_PATH
import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.ChatTurn
import com.petpal.protocol.PetJson
import com.petpal.protocol.Role
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Servidor detrás de Cloudflare Tunnel: identificación del cliente y token obligatorio. */
class ProxyTest {
    private val token = "t".repeat(ServerConfig.MIN_EXPOSED_TOKEN_LENGTH)

    private object DoneBrain : PetBrainService {
        override fun reply(request: ChatRequest): Flow<ChatEvent> = flowOf(ChatEvent.Done)
    }

    private fun runApp(trustProxy: Boolean, block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application {
            module(ServerConfig(appToken = token, devMode = false, rateLimitPerMinute = 1, trustProxy = trustProxy), DoneBrain)
        }
        block()
    }

    private suspend fun ApplicationTestBuilder.postChat(headers: Map<String, String> = emptyMap()): HttpResponse =
        client.post(CHAT_PATH) {
            header(HttpHeaders.Authorization, "Bearer $token")
            headers.forEach { (k, v) -> header(k, v) }
            contentType(ContentType.Application.Json)
            setBody(PetJson.encodeToString(ChatRequest.serializer(), ChatRequest(history = listOf(ChatTurn(Role.USER, "hola")))))
        }

    // --- Límite de peticiones por cliente ---

    @Test
    fun withTrustProxyEachCfConnectingIpHasItsOwnLimit() = runApp(trustProxy = true) {
        assertEquals(HttpStatusCode.OK, postChat(mapOf("CF-Connecting-IP" to "203.0.113.1")).status)
        assertEquals(HttpStatusCode.OK, postChat(mapOf("CF-Connecting-IP" to "203.0.113.2")).status)
        assertEquals(HttpStatusCode.TooManyRequests, postChat(mapOf("CF-Connecting-IP" to "203.0.113.1")).status)
    }

    @Test
    fun withoutTrustProxyHeadersAreIgnored() = runApp(trustProxy = false) {
        assertEquals(HttpStatusCode.OK, postChat(mapOf("CF-Connecting-IP" to "203.0.113.1")).status)
        // Otra IP en la cabecera no da otro cupo: cuenta la IP de la conexión.
        assertEquals(HttpStatusCode.TooManyRequests, postChat(mapOf("CF-Connecting-IP" to "203.0.113.2")).status)
    }

    @Test
    fun forwardedForUsesTheLastEntryAddedByTheProxy() = runApp(trustProxy = true) {
        assertEquals(HttpStatusCode.OK, postChat(mapOf("X-Forwarded-For" to "1.1.1.1, 198.51.100.7")).status)
        // Cambiar la primera entrada (inventable por el cliente) no da otro cupo.
        assertEquals(HttpStatusCode.TooManyRequests, postChat(mapOf("X-Forwarded-For" to "9.9.9.9, 198.51.100.7")).status)
    }

    @Test
    fun resolvePrefersCfConnectingIpAndRejectsGarbage() {
        assertEquals("203.0.113.1", ClientIp.resolve("127.0.0.1", "203.0.113.1", "198.51.100.7", trustProxy = true))
        assertEquals("198.51.100.7", ClientIp.resolve("127.0.0.1", "no es una ip", "198.51.100.7", trustProxy = true))
        assertEquals("2001:db8::1", ClientIp.resolve("127.0.0.1", " 2001:db8::1 ", null, trustProxy = true))
        assertEquals("127.0.0.1", ClientIp.resolve("127.0.0.1", "x".repeat(100), "", trustProxy = true))
        assertEquals("127.0.0.1", ClientIp.resolve("127.0.0.1", "203.0.113.1", "198.51.100.7", trustProxy = false))
    }

    // --- APP_TOKEN obligatorio al exponer el servidor ---

    @Test
    fun trustProxyWithoutTokenDoesNotStart() {
        assertFailsWith<IllegalStateException> { ServerConfig.fromEnv(mapOf("TRUST_PROXY" to "true")) }
    }

    @Test
    fun trustProxyWithDevTokenDoesNotStart() {
        assertFailsWith<IllegalStateException> {
            ServerConfig.fromEnv(mapOf("TRUST_PROXY" to "true", "APP_TOKEN" to ServerConfig.DEV_TOKEN))
        }
    }

    @Test
    fun trustProxyWithShortTokenDoesNotStart() {
        assertFailsWith<IllegalStateException> { ServerConfig.fromEnv(mapOf("TRUST_PROXY" to "1", "APP_TOKEN" to "corto")) }
    }

    @Test
    fun errorMessageNeverContainsTheToken() {
        val secret = "secreto-corto"
        val e = assertFailsWith<IllegalStateException> {
            ServerConfig.fromEnv(mapOf("TRUST_PROXY" to "true", "APP_TOKEN" to secret))
        }
        assertFalse(e.message.orEmpty().contains(secret))
    }

    @Test
    fun trustProxyWithStrongTokenStarts() {
        val c = ServerConfig.fromEnv(mapOf("TRUST_PROXY" to "TRUE", "APP_TOKEN" to token))
        assertTrue(c.trustProxy)
        assertFalse(c.devMode)
    }

    @Test
    fun trustProxyIsOffByDefault() {
        assertFalse(ServerConfig.fromEnv(emptyMap()).trustProxy)
        assertFalse(ServerConfig.fromEnv(mapOf("TRUST_PROXY" to "false")).trustProxy)
    }

    @Test
    fun hostDefaultsToAllInterfacesAndCanBeLocalhost() {
        assertEquals("0.0.0.0", ServerConfig.fromEnv(emptyMap()).host)
        assertEquals("127.0.0.1", ServerConfig.fromEnv(mapOf("HOST" to "127.0.0.1")).host)
    }
}
