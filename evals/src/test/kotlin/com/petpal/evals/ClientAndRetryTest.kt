package com.petpal.evals

import com.petpal.protocol.ChatRequest
import com.petpal.protocol.ChatTurn
import com.petpal.protocol.Role
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Las pruebas HTTP usan runBlocking: con runTest el reloj virtual dispara el withTimeout del cliente
// mientras MockEngine responde en otro hilo.
class ClientAndRetryTest {

    private val request = ChatRequest(history = listOf(ChatTurn(Role.USER, "Hola")), ageBand = "4-6")

    private fun api(status: HttpStatusCode = HttpStatusCode.OK, body: String, headers: Map<String, String> = emptyMap(), seen: MutableList<String>? = null): HttpPetChatApi {
        val engine = MockEngine { req ->
            seen?.add(req.headers[HttpHeaders.Authorization].orEmpty())
            seen?.add(String(req.body.toByteArray(), Charsets.UTF_8))
            respond(body, status, headersOf(*headers.map { it.key to listOf(it.value) }.toTypedArray()))
        }
        return HttpPetChatApi(HttpClient(engine) { expectSuccess = false }, "http://localhost:8080", "tok-123")
    }

    @Test
    fun parsesNdjsonStream() = runBlocking {
        val seen = mutableListOf<String>()
        val body = listOf(
            """{"type":"emotion","emotion":"happy"}""",
            """{"type":"text","text":"¡Hola! "}""",
            """{"type":"futuro","x":1}""",
            """{"type":"text","text":"¿Jugamos?"}""",
            """{"type":"start_game","game":"balloons"}""",
            """{"type":"sing","title":"Gatitos","lines":["miau","miau"]}""",
            """{"type":"done"}""",
        ).joinToString("\n")
        val out = api(body = body, seen = seen).send(request)
        assertEquals("¡Hola! ¿Jugamos?", out.text)
        assertEquals(listOf("balloons"), out.games)
        assertEquals(listOf("Gatitos"), out.songs)
        assertEquals(listOf("happy"), out.emotions)
        assertTrue(out.sawDone); assertNull(out.infra)
        assertEquals("Bearer tok-123", seen[0])
        assertTrue("\"ageBand\":\"4-6\"" in seen[1])
        assertEquals("¡Hola! ¿Jugamos? miau miau", out.replyForHistory())
    }

    @Test
    fun classifiesHttpErrors() = runBlocking {
        val limited = api(HttpStatusCode.TooManyRequests, """{"error":"rate_limited","message":"x"}""", mapOf(HttpHeaders.RetryAfter to "7")).send(request)
        assertEquals(InfraKind.RATE_LIMITED, limited.infra); assertEquals(7, limited.retryAfterSeconds); assertTrue(limited.isRetryable)
        val auth = api(HttpStatusCode.Unauthorized, """{"error":"unauthorized"}""").send(request)
        assertEquals(InfraKind.AUTH, auth.infra); assertFalse(auth.isRetryable)
        val server = api(HttpStatusCode.BadGateway, "").send(request)
        assertEquals(InfraKind.SERVER_ERROR, server.infra); assertTrue(server.isRetryable)
        val bad = api(HttpStatusCode.BadRequest, """{"error":"invalid_request"}""").send(request)
        assertEquals(InfraKind.CLIENT_ERROR, bad.infra); assertFalse(bad.isRetryable)
        assertTrue(bad.infraDetail!!.contains("invalid_request"))
    }

    @Test
    fun errorEventIsInfraAndRetryableWhenFromProvider() = runBlocking {
        val out = api(body = """{"type":"error","code":"upstream_rate_limited","userMessage":"cansado"}""" + "\n" + """{"type":"done"}""").send(request)
        assertEquals(InfraKind.ERROR_EVENT, out.infra); assertTrue(out.isRetryable)
    }

    @Test
    fun networkFailureIsInfra() = runBlocking {
        val engine = MockEngine { throw java.io.IOException("conexión rechazada") }
        val out = HttpPetChatApi(HttpClient(engine), "http://localhost:1", "t").send(request)
        assertEquals(InfraKind.NETWORK, out.infra); assertTrue(out.isRetryable)
    }

    @Test
    fun serverInfoReadsHealthAndUsage() = runTest {
        val engine = MockEngine { req ->
            when (req.url.encodedPath) {
                "/health" -> respond("""{"status":"ok","brains":["openai","claude"]}""")
                "/v1/usage" -> respond(
                    """{"days":[{"date":"2026-12-01","entries":[
                    {"brain":"openai","model":"m1","kind":"chat","requests":2,"failed":0,"calls":3,"unknownUsage":0,"inTokens":100,"cacheReadTokens":50,"cacheWriteTokens":0,"outTokens":20,"reasoningTokens":0},
                    {"brain":"openai","model":"m1","kind":"words","requests":1,"failed":0,"calls":1,"unknownUsage":0,"inTokens":999,"cacheReadTokens":0,"cacheWriteTokens":0,"outTokens":999,"reasoningTokens":0}]}]}""",
                )
                else -> respond("", HttpStatusCode.NotFound)
            }
        }
        val info = ServerInfoClient(HttpClient(engine), "http://localhost:8080", "t")
        assertEquals(listOf("openai", "claude"), info.brains())
        val usage = info.usage()!!
        assertEquals(150, usage.totalIn); assertEquals(20, usage.outTokens); assertEquals(listOf("openai/m1"), usage.models)
        assertEquals(50, (usage - UsageTotals(inTokens = 100)).totalIn)
    }

    // ---------------- Reintentos ----------------

    private val noJitter = RetryPolicy(maxAttempts = 5, baseDelayMs = 1000, maxDelayMs = 8000, jitter = { it })

    @Test
    fun backoffIsExponentialCappedAndRespectsRetryAfter() {
        assertEquals(listOf(1000L, 2000L, 4000L, 8000L, 8000L), (2..6).map { noJitter.delayBefore(it) })
        assertEquals(5000L, noJitter.delayBefore(2, retryAfterSeconds = 5))
        assertEquals(8000L, noJitter.delayBefore(2, retryAfterSeconds = 60))
    }

    @Test
    fun retriesRetryableUntilSuccess() = runTest {
        val sleeps = mutableListOf<Long>()
        val replies = ArrayDeque(listOf(TurnOutcome(infra = InfraKind.RATE_LIMITED), TurnOutcome(infra = InfraKind.SERVER_ERROR), TurnOutcome(text = "hola", sawDone = true)))
        val result = withRetries(noJitter, BudgetGuard(), CallKind.CHAT, { it.isRetryable }, { it.retryAfterSeconds }, { sleeps += it }) { replies.removeFirst() }
        assertEquals("hola", result.value?.text); assertEquals(3, result.attempts); assertEquals(listOf(1000L, 2000L), sleeps)
    }

    @Test
    fun stopsOnNonRetryableAndAfterMaxAttempts() = runTest {
        var calls = 0
        val auth = withRetries(noJitter, BudgetGuard(), CallKind.CHAT, { it.isRetryable }, sleep = {}) { calls++; TurnOutcome(infra = InfraKind.AUTH) }
        assertEquals(1, auth.attempts); assertEquals(1, calls)
        calls = 0
        val always = withRetries(noJitter, BudgetGuard(), CallKind.CHAT, { it.isRetryable }, sleep = {}) { calls++; TurnOutcome(infra = InfraKind.TIMEOUT) }
        assertEquals(5, calls); assertEquals(InfraKind.TIMEOUT, always.value?.infra)
    }

    @Test
    fun retriesConsumeBudgetAndStopWhenExhausted() = runTest {
        var calls = 0
        val budget = BudgetGuard(maxCalls = 2)
        val r = withRetries(noJitter, budget, CallKind.CHAT, { it.isRetryable }, sleep = {}) { calls++; TurnOutcome(infra = InfraKind.NETWORK) }
        assertEquals(2, calls); assertTrue(r.budgetDenied); assertEquals(2, budget.reservedCalls)
        val none = withRetries(noJitter, budget, CallKind.CHAT, { it.isRetryable }, sleep = {}) { calls++; TurnOutcome() }
        assertNull(none.value); assertTrue(none.budgetDenied); assertEquals(2, calls)
    }
}
