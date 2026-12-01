package com.petpal.server

import com.petpal.protocol.CHAT_PATH
import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.ChatTurn
import com.petpal.protocol.Emotion
import com.petpal.protocol.GameId
import com.petpal.protocol.NDJSON_CONTENT_TYPE
import com.petpal.protocol.PetJson
import com.petpal.protocol.Role
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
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
import kotlin.test.assertTrue

class RoutesTest {
    private val token = "test-token"

    private class FakeBrain(private val events: List<ChatEvent>) : PetBrainService {
        var lastRequest: ChatRequest? = null
        override fun reply(request: ChatRequest): Flow<ChatEvent> {
            lastRequest = request
            return flowOf(*events.toTypedArray())
        }
    }

    private val defaultEvents = listOf(
        ChatEvent.EmotionChanged(Emotion.HAPPY),
        ChatEvent.TextDelta("¡Hola! "),
        ChatEvent.TextDelta("¿Jugamos?"),
        ChatEvent.StartGame(GameId.TIC_TAC_TOE),
        ChatEvent.Done,
    )

    private fun runApp(
        brain: PetBrainService = FakeBrain(defaultEvents),
        rateLimit: Int = 100,
        block: suspend ApplicationTestBuilder.() -> Unit,
    ) = testApplication {
        application {
            module(ServerConfig(appToken = token, devMode = false, rateLimitPerMinute = rateLimit), brain)
        }
        block()
    }

    private fun validBody(history: List<ChatTurn> = listOf(ChatTurn(Role.USER, "Hola Pipo"))) =
        PetJson.encodeToString(ChatRequest.serializer(), ChatRequest(history = history))

    private suspend fun ApplicationTestBuilder.postChat(body: String, auth: String? = "Bearer $token"): HttpResponse =
        client.post(CHAT_PATH) {
            if (auth != null) header(HttpHeaders.Authorization, auth)
            contentType(ContentType.Application.Json)
            setBody(body)
        }

    @Test
    fun healthIsOk() = runApp {
        val res = client.get("/health")
        assertEquals(HttpStatusCode.OK, res.status)
    }

    @Test
    fun missingTokenIs401() = runApp {
        assertEquals(HttpStatusCode.Unauthorized, postChat(validBody(), auth = null).status)
    }

    @Test
    fun wrongTokenIs401() = runApp {
        assertEquals(HttpStatusCode.Unauthorized, postChat(validBody(), auth = "Bearer nope").status)
    }

    @Test
    fun malformedJsonIs400() = runApp {
        assertEquals(HttpStatusCode.BadRequest, postChat("{not json").status)
    }

    @Test
    fun lastTurnFromPetIs400() = runApp {
        val body = validBody(listOf(ChatTurn(Role.USER, "hola"), ChatTurn(Role.PET, "¡hola!")))
        assertEquals(HttpStatusCode.BadRequest, postChat(body).status)
    }

    @Test
    fun tooLongTurnIs400() = runApp {
        val body = validBody(listOf(ChatTurn(Role.USER, "a".repeat(1001))))
        assertEquals(HttpStatusCode.BadRequest, postChat(body).status)
    }

    @Test
    fun longPetTurnIsClippedNotRejected() {
        // Tras un cuento o una canción larga la conversación debe seguir (antes daba 400 siempre).
        val brain = FakeBrain(defaultEvents)
        runApp(brain) {
            val body = validBody(
                listOf(ChatTurn(Role.USER, "cuéntame un cuento"), ChatTurn(Role.PET, "b".repeat(1500)), ChatTurn(Role.USER, "otro")),
            )
            assertEquals(HttpStatusCode.OK, postChat(body).status)
            assertEquals(ChatValidation.MAX_CHARS_PER_TURN, brain.lastRequest!!.history[1].text.length)
        }
    }

    @Test
    fun blankLastUserTurnIs400() = runApp {
        assertEquals(HttpStatusCode.BadRequest, postChat(validBody(listOf(ChatTurn(Role.USER, "   ")))).status)
    }

    @Test
    fun streamsNdjsonEvents() {
        val brain = FakeBrain(defaultEvents)
        runApp(brain = brain) {
            val res = postChat(validBody())
            assertEquals(HttpStatusCode.OK, res.status)
            assertTrue(res.headers[HttpHeaders.ContentType]!!.startsWith(NDJSON_CONTENT_TYPE))
            val lines = res.bodyAsText().lines().filter { it.isNotBlank() }
            val events = lines.map { PetJson.decodeFromString(ChatEvent.serializer(), it) }
            assertEquals(defaultEvents, events)
        }
    }

    @Test
    fun historyIsTrimmedToLast20Turns() {
        val brain = FakeBrain(listOf(ChatEvent.Done))
        val history = (1..30).map { i -> ChatTurn(if (i % 2 == 1) Role.USER else Role.PET, "t$i") } +
            ChatTurn(Role.USER, "último")
        runApp(brain = brain) {
            assertEquals(HttpStatusCode.OK, postChat(validBody(history)).status)
            val received = brain.lastRequest!!.history
            assertEquals(20, received.size)
            assertEquals("último", received.last().text)
        }
    }

    @Test
    fun rateLimitReturns429() = runApp(rateLimit = 2) {
        assertEquals(HttpStatusCode.OK, postChat(validBody()).status)
        assertEquals(HttpStatusCode.OK, postChat(validBody()).status)
        assertEquals(HttpStatusCode.TooManyRequests, postChat(validBody()).status)
    }
}
