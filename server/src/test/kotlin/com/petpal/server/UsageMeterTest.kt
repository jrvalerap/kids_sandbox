package com.petpal.server

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.openai.client.okhttp.OpenAIOkHttpClient
import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.ChatTurn
import com.petpal.protocol.PetJson
import com.petpal.protocol.Role
import com.sun.net.httpserver.HttpServer
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.slf4j.LoggerFactory
import java.net.InetSocketAddress
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Agregado diario y formato del log de consumo. */
class UsageMeterTest {
    private class MutableClock(var now: Instant) : Clock() {
        override fun getZone() = ZoneOffset.UTC
        override fun withZone(zone: java.time.ZoneId?) = this
        override fun instant() = now
    }

    @Test
    fun aggregatesPerDayBrainModelAndKindAndForgetsOldDays() {
        val clock = MutableClock(Instant.parse("2026-12-01T10:00:00Z"))
        val meter = UsageMeter(clock, keepDays = 2)
        meter.record("openai", "gpt-x", "chat", "ok", 100, TokenUsage(input = 10, cacheRead = 90, output = 5, reasoning = 0), calls = 2)
        meter.record("openai", "gpt-x", "chat", "upstream_500", 50, TokenUsage.NONE)
        meter.record("claude", "claude-y", "words", "ok", 70, TokenUsage(input = 30, cacheWrite = 4, output = 300))

        val today = meter.snapshot().days.single()
        assertEquals("2026-12-01", today.date)
        val chat = today.entries.single { it.brain == "openai" }
        assertEquals(2, chat.requests)
        assertEquals(1, chat.failed)
        assertEquals(3, chat.calls)
        assertEquals(1, chat.unknownUsage)
        assertEquals(10, chat.inTokens)
        assertEquals(90, chat.cacheReadTokens)
        assertEquals(5, chat.outTokens)
        assertEquals(4, today.entries.single { it.kind == "words" }.cacheWriteTokens)

        clock.now = Instant.parse("2026-12-02T01:00:00Z")
        meter.record("openai", "gpt-x", "chat", "ok", 10, TokenUsage(input = 1, output = 1))
        assertEquals(listOf("2026-12-02", "2026-12-01"), meter.snapshot().days.map { it.date })
        clock.now = Instant.parse("2026-12-03T01:00:00Z")
        meter.record("openai", "gpt-x", "chat", "ok", 10, TokenUsage(input = 1, output = 1))
        assertEquals(listOf("2026-12-03", "2026-12-02"), meter.snapshot().days.map { it.date })
    }

    @Test
    fun sumKeepsUnknownFieldsUnknown() {
        val sum = TokenUsage(input = 1, output = 2) + TokenUsage(input = 3, output = 4, reasoning = 1)
        assertEquals(TokenUsage(input = 4, output = 6, reasoning = 1), sum)
        assertTrue((TokenUsage.NONE + TokenUsage.NONE).isUnknown)
    }

    @Test
    fun logLineHasOnlyMetadataAndNaForMissingFields() {
        val logs = captureLogs()
        UsageMeter().record("openai", "gpt x", "chat", "ok", 12, TokenUsage(input = 5, output = 3))
        val line = logs.list.map { it.formattedMessage }.single { it.startsWith("usage ") }
        assertEquals(
            "usage brain=openai model=gpt_x kind=chat outcome=ok calls=1 inTokens=5 cacheReadTokens=na " +
                "cacheWriteTokens=na outTokens=3 reasoningTokens=na latencyMs=12",
            line,
        )
    }
}

/** `GET /v1/usage`: solo con el token de la app y sin datos por usuario. */
class UsageRouteTest {
    private val token = "test-token"
    private object SilentBrain : PetBrainService {
        override fun reply(request: ChatRequest): Flow<ChatEvent> = flowOf(ChatEvent.Done)
    }

    @Test
    fun requiresTokenAndReturnsTheAggregate() = testApplication {
        val meter = UsageMeter().apply { record("claude", "claude-y", "chat", "ok", 10, TokenUsage(input = 7, output = 2)) }
        application { module(ServerConfig(appToken = token, devMode = false), SilentBrain, usage = meter) }
        assertEquals(HttpStatusCode.Unauthorized, client.get(USAGE_PATH).status)
        assertEquals(HttpStatusCode.Unauthorized, client.get(USAGE_PATH) { header(HttpHeaders.Authorization, "Bearer otro") }.status)

        val ok = client.get(USAGE_PATH) { header(HttpHeaders.Authorization, "Bearer $token") }
        assertEquals(HttpStatusCode.OK, ok.status)
        val entry = PetJson.decodeFromString(UsageReport.serializer(), ok.bodyAsText()).days.single().entries.single()
        assertEquals(1, entry.requests)
        assertEquals(7, entry.inTokens)
        assertEquals(2, entry.outTokens)
    }
}

/**
 * Lectura del consumo que devuelven los SDK reales, contra un servidor HTTP falso local
 * (respuestas grabadas a mano con el formato de cada API; ninguna llamada a un proveedor real).
 */
class SdkUsageTest {
    private var server: HttpServer? = null
    private var lastBody = ""

    @AfterTest
    fun stop() {
        server?.stop(0)
    }

    /** Sirve [body] con [contentType] en cualquier ruta y devuelve la URL base. */
    private fun fake(contentType: String, body: String): String {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        s.createContext("/") { ex ->
            lastBody = ex.requestBody.readBytes().decodeToString()
            val bytes = body.toByteArray()
            ex.responseHeaders.add("Content-Type", contentType)
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        s.start()
        server = s
        return "http://127.0.0.1:${s.address.port}"
    }

    private fun sse(vararg events: Pair<String?, String>): String =
        events.joinToString("") { (name, data) -> (name?.let { "event: $it\n" } ?: "") + "data: $data\n\n" }

    private val request = ChatRequest(history = listOf(ChatTurn(Role.USER, "Hola")))

    @Test
    fun openAiStreamingAsksForUsageAndReadsTheFinalChunk() = runTest {
        val chunk = """{"id":"c1","object":"chat.completion.chunk","created":1,"model":"gpt-test""""
        val url = fake(
            "text/event-stream",
            sse(
                null to """$chunk,"choices":[{"index":0,"delta":{"role":"assistant","content":"Hola"},"finish_reason":null}]}""",
                null to """$chunk,"choices":[{"index":0,"delta":{},"finish_reason":"stop"}]}""",
                null to """$chunk,"choices":[],"usage":{"prompt_tokens":120,"completion_tokens":7,"total_tokens":127,""" +
                    """"prompt_tokens_details":{"cached_tokens":100},"completion_tokens_details":{"reasoning_tokens":2}}}""",
                null to "[DONE]",
            ),
        )
        val meter = UsageMeter()
        val brain = OpenAiPetBrain("gpt-test", usageMeter = meter) {
            OpenAIOkHttpClient.builder().baseUrl(url).apiKey("test").maxRetries(0).build()
        }
        val events = brain.reply(request).toList()
        assertTrue(ChatEvent.Done in events)
        assertTrue(lastBody.contains("\"include_usage\":true"), "Debe pedir el uso en el stream")
        val entry = meter.snapshot().days.single().entries.single()
        assertEquals("chat", entry.kind)
        assertEquals("gpt-test", entry.model)
        assertEquals(20, entry.inTokens)
        assertEquals(100, entry.cacheReadTokens)
        assertEquals(7, entry.outTokens)
        assertEquals(2, entry.reasoningTokens)
        assertEquals(0, entry.unknownUsage)
    }

    @Test
    fun claudeStreamingCombinesMessageStartAndDelta() = runTest {
        val url = fake(
            "text/event-stream",
            sse(
                "message_start" to """{"type":"message_start","message":{"id":"msg_1","type":"message","role":"assistant",""" +
                    """"model":"claude-test","content":[],"stop_reason":null,"stop_sequence":null,""" +
                    """"usage":{"input_tokens":50,"cache_read_input_tokens":2000,"cache_creation_input_tokens":30,"output_tokens":1}}}""",
                "content_block_start" to """{"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}""",
                "content_block_delta" to """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Hola"}}""",
                "content_block_stop" to """{"type":"content_block_stop","index":0}""",
                "message_delta" to """{"type":"message_delta","delta":{"stop_reason":"end_turn","stop_sequence":null},"usage":{"output_tokens":12}}""",
                "message_stop" to """{"type":"message_stop"}""",
            ),
        )
        val meter = UsageMeter()
        val brain = ClaudePetBrain(ServerConfig(model = "claude-test"), meter) {
            AnthropicOkHttpClient.builder().baseUrl(url).apiKey("test").maxRetries(0).build()
        }
        val events = brain.reply(request).toList()
        assertTrue(ChatEvent.Done in events)
        val entry = meter.snapshot().days.single().entries.single()
        assertEquals("claude", entry.brain)
        assertEquals(50, entry.inTokens)
        assertEquals(2000, entry.cacheReadTokens)
        assertEquals(30, entry.cacheWriteTokens)
        assertEquals(12, entry.outTokens)
    }

    @Test
    fun wordSourcesRecordUsageWithoutLoggingWords() {
        val logs = captureLogs()
        val url = fake(
            "application/json",
            """{"id":"c2","object":"chat.completion","created":1,"model":"gpt-test","choices":[{"index":0,""" +
                """"message":{"role":"assistant","content":"{\"words\":[{\"text\":\"globo\"}]}"},"finish_reason":"stop"}],""" +
                """"usage":{"prompt_tokens":300,"completion_tokens":40,"total_tokens":340}}""",
        )
        val meter = UsageMeter()
        val source = OpenAiWordSource("gpt-test", null, usageMeter = meter) {
            OpenAIOkHttpClient.builder().baseUrl(url).apiKey("test").maxRetries(0).build()
        }
        assertTrue(source.generate("es", 3, listOf("tambor")).orEmpty().contains("globo"))
        val entry = meter.snapshot().days.single().entries.single()
        assertEquals("words", entry.kind)
        assertEquals(300, entry.inTokens)
        assertEquals(0, entry.cacheReadTokens)
        assertEquals(40, entry.outTokens)
        val lines = logs.list.map { it.formattedMessage }
        assertTrue(lines.any { it.startsWith("usage brain=openai model=gpt-test kind=words outcome=ok") })
        assertFalse(lines.any { it.contains("globo") || it.contains("tambor") }, "Nunca palabras en el log")
    }
}

private fun captureLogs(): ListAppender<ILoggingEvent> {
    val logger = LoggerFactory.getLogger(UsageMeter::class.java) as Logger
    return ListAppender<ILoggingEvent>().also { it.start(); logger.addAppender(it) }
}
