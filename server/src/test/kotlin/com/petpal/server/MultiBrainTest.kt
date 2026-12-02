package com.petpal.server

import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.ChatTurn
import com.petpal.protocol.Emotion
import com.petpal.protocol.Role
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MultiBrainTest {

    private val request = ChatRequest(history = listOf(ChatTurn(Role.USER, "hola")), locale = "es-ES")

    /** Cerebro de prueba que emite eventos fijos y cuenta cuántas veces se le llamó. */
    private class Scripted(vararg val events: ChatEvent) : PetBrainService {
        var calls = 0
        override fun reply(request: ChatRequest) = flow { calls++; events.forEach { emit(it) } }
    }

    private fun router(vararg brains: Pair<String, PetBrainService>) = BrainRouter(linkedMapOf(*brains))

    private val failing get() = Scripted(ChatEvent.Error(BrainErrors.UPSTREAM_ERROR, "fallo"))
    private fun ok(text: String) = Scripted(ChatEvent.TextDelta(text), ChatEvent.Done)

    @Test
    fun fallsBackWhenPrimaryFailsBeforeSpeaking() = runTest {
        val backup = ok("hola desde openai")
        val events = router("claude" to failing, "openai" to backup).reply(request).toList()
        assertEquals(listOf(ChatEvent.TextDelta("hola desde openai"), ChatEvent.Done), events)
        assertEquals(1, backup.calls)
    }

    @Test
    fun doesNotFallBackAfterPetAlreadySpoke() = runTest {
        val primary = Scripted(ChatEvent.TextDelta("Hola, "), ChatEvent.Error(BrainErrors.NETWORK_ERROR, "se cortó"))
        val backup = ok("otra respuesta")
        val events = router("claude" to primary, "openai" to backup).reply(request).toList()
        assertEquals(ChatEvent.Error(BrainErrors.NETWORK_ERROR, "se cortó"), events.last())
        assertEquals(0, backup.calls) // nunca dos respuestas mezcladas
    }

    @Test
    fun emotionCountsAsSpeaking() = runTest {
        val primary = Scripted(ChatEvent.EmotionChanged(Emotion.HAPPY), ChatEvent.Error(BrainErrors.UPSTREAM_ERROR, "x"))
        val backup = ok("y")
        router("claude" to primary, "openai" to backup).reply(request).toList()
        assertEquals(0, backup.calls)
    }

    @Test
    fun nonRetryableErrorIsNotRetried() = runTest {
        val backup = ok("y")
        val events = router("claude" to Scripted(ChatEvent.Error("internal_error", "x")), "openai" to backup).reply(request).toList()
        assertEquals("internal_error", (events.single() as ChatEvent.Error).code)
        assertEquals(0, backup.calls)
    }

    @Test
    fun lastBrainErrorReachesTheClient() = runTest {
        val events = router("claude" to failing, "openai" to failing).reply(request).toList()
        assertEquals(BrainErrors.UPSTREAM_ERROR, (events.single() as ChatEvent.Error).code)
    }

    @Test
    fun preferredBrainGoesFirstAndOthersStayAsBackup() {
        val r = router("claude" to ok("a"), "openai" to ok("b"))
        assertEquals(listOf("openai", "claude"), r.chainFor("openai"))
        assertEquals(listOf("claude", "openai"), r.chainFor(null))
        assertEquals(listOf("claude", "openai"), r.chainFor("gemini")) // no habilitado: cadena por defecto
    }

    @Test
    fun preferredBrainIsUsed() = runTest {
        val claude = ok("claude")
        val openai = ok("openai")
        router("claude" to claude, "openai" to openai).reply(request.copy(brain = "openai")).toList()
        assertEquals(0, claude.calls)
        assertEquals(1, openai.calls)
    }

    // --- Configuración y fábrica ---

    @Test
    fun configParsesBrainOrderAndModels() {
        val c = ServerConfig.fromEnv(mapOf("PET_BRAINS" to " OpenAI , claude,openai", "OPENAI_MODEL" to "m1", "CLAUDE_MODEL" to "c1"))
        assertEquals(listOf("openai", "claude"), c.brainOrder)
        assertEquals("m1", c.openaiModel)
        assertEquals("c1", c.model)
        assertEquals(listOf("claude"), ServerConfig.fromEnv(emptyMap()).brainOrder)
        assertEquals("legacy", ServerConfig.fromEnv(mapOf("PET_MODEL" to "legacy")).model) // compatibilidad
    }

    private val fakeConstructors = mapOf<String, () -> PetBrainService>("claude" to { ok("c") }, "openai" to { ok("o") })

    @Test
    fun factorySkipsBrainsWithoutCredentialsOrModel() {
        val config = ServerConfig(brainOrder = listOf("openai", "claude", "gemini"), openaiModel = null)
        val brains = BrainFactory.build(config, mapOf("ANTHROPIC_API_KEY" to "x", "OPENAI_API_KEY" to "y"), fakeConstructors)
        assertEquals(listOf("claude"), brains.keys.toList()) // openai sin modelo, gemini desconocido
    }

    @Test
    fun factoryKeepsConfiguredOrder() {
        val config = ServerConfig(brainOrder = listOf("openai", "claude"), openaiModel = "m")
        val env = mapOf("ANTHROPIC_API_KEY" to "x", "OPENAI_API_KEY" to "y")
        assertEquals(listOf("openai", "claude"), BrainFactory.build(config, env, fakeConstructors).keys.toList())
    }

    @Test
    fun localBrainNeedsOnlyAModelNoApiKey() {
        val c = ServerConfig.fromEnv(mapOf("PET_BRAINS" to "local,openai", "LOCAL_LLM_MODEL" to "small-model"))
        assertEquals("small-model", c.localModel)
        assertEquals(ServerConfig.DEFAULT_LOCAL_URL, c.localUrl)
        val constructors = fakeConstructors + ("local" to { ok("l") })
        // Sin claves: openai queda fuera, local entra (no necesita clave).
        assertEquals(listOf("local"), BrainFactory.build(c, emptyMap(), constructors).keys.toList())
        assertEquals(listOf("LOCAL_LLM_MODEL"), BrainFactory.missingSettings("local", ServerConfig(), emptyMap()))
        assertEquals("http://10.0.0.5:11434/v1", ServerConfig.fromEnv(mapOf("LOCAL_LLM_URL" to "http://10.0.0.5:11434/v1")).localUrl)
    }

    @Test
    fun factoryRejectsKeysWithControlCharsOrSpaces() {
        val config = ServerConfig(brainOrder = listOf("openai", "claude"), openaiModel = "m")
        // ^V (0x16): lo que mete Ctrl+V en un aviso oculto de Windows PowerShell 5.1.
        val env = mapOf("OPENAI_API_KEY" to "sk-abc\u0016", "ANTHROPIC_API_KEY" to "sk-a b")
        assertFailsWith<IllegalStateException> { BrainFactory.build(config, env, fakeConstructors) }
        assertEquals(1, BrainFactory.missingSettings("openai", config, env).size)
    }

    @Test
    fun factoryFailsWhenNoBrainIsUsable() {
        assertFailsWith<IllegalStateException> { BrainFactory.build(ServerConfig(), emptyMap(), fakeConstructors) }
    }

    @Test
    fun validationNormalizesBrainName() {
        assertEquals("openai", ChatValidation.validate(request.copy(brain = " OpenAI ")).brain)
        assertNull(ChatValidation.validate(request.copy(brain = "../etc")).brain)
    }

    // --- Petición a OpenAI (sin llamar a la API) ---

    @Test
    fun openAiRequestHasPersonaHistoryAndStrictTools() {
        val brain = OpenAiPetBrain("test-model") { error("no API calls in tests") }
        val params = brain.buildParams(
            request.copy(history = listOf(ChatTurn(Role.PET, "hola!"), ChatTurn(Role.USER, "¿jugamos?"), ChatTurn(Role.PET, "¡sí!"), ChatTurn(Role.USER, "vale"))),
        )
        val body = params._body().toString()
        assertEquals("test-model", params.model().asString())
        assertEquals(4, params.messages().size) // system + user + assistant + user (turno inicial de la mascota descartado)
        assertTrue(params.messages().first().isSystem())
        assertTrue("set_emotion" !in body) // la emoción va como etiqueta en el texto
        assertContains(body, "start_game")
        assertContains(body, "tic_tac_toe")
        assertContains(body, "strict=true")
        assertEquals("none", params.reasoningEffort().get().asString()) // requisito de algunos modelos para usar herramientas
    }

    @Test
    fun openAiReasoningEffortCanBeOmitted() {
        val params = OpenAiPetBrain("m", reasoningEffort = null) { error("no API calls") }.buildParams(request)
        assertTrue(params.reasoningEffort().isEmpty)
        assertNull(ServerConfig.fromEnv(mapOf("OPENAI_REASONING_EFFORT" to "omit")).openaiReasoningEffort)
        assertEquals("low", ServerConfig.fromEnv(mapOf("OPENAI_REASONING_EFFORT" to "LOW")).openaiReasoningEffort)
        assertEquals("none", ServerConfig.fromEnv(emptyMap()).openaiReasoningEffort)
    }
}

class DownstreamClosedTest {
    @Test
    fun clientDisconnectIsNotReportedAsNetworkError() = kotlinx.coroutines.test.runTest {
        // Un cerebro cuyo consumidor falla al recibir el primer evento: el fallo debe propagarse
        // como DownstreamClosed, sin que el cerebro intente emitir un evento de error después.
        val brain = object : PetBrainService {
            override fun reply(request: ChatRequest) = kotlinx.coroutines.flow.flow {
                try {
                    out(ChatEvent.TextDelta("hola"))
                } catch (e: java.io.IOException) {
                    emit(ChatEvent.Error(BrainErrors.NETWORK_ERROR, "no debería pasar"))
                }
            }
        }
        val request = ChatRequest(history = listOf(ChatTurn(Role.USER, "hola")))
        val failure = runCatching {
            brain.reply(request).collect { throw java.io.IOException("socket cerrado") }
        }.exceptionOrNull()
        assertTrue(failure is DownstreamClosed, "se esperaba DownstreamClosed y fue $failure")
    }
}

class NoAutoGameAfterAppEventTest {
    private fun brainThatOpensGame() = object : PetBrainService {
        override fun reply(request: ChatRequest) = kotlinx.coroutines.flow.flow {
            emit(ChatEvent.TextDelta("¡Otra!"))
            emit(ChatEvent.StartGame(com.petpal.protocol.GameId.VAQUERITO))
            emit(ChatEvent.Done)
        }
    }

    @Test
    fun gameIsIgnoredWhenLastTurnIsAnAppEvent() = kotlinx.coroutines.test.runTest {
        val router = BrainRouter(linkedMapOf("x" to brainThatOpensGame()))
        val afterGame = ChatRequest(history = listOf(ChatTurn(Role.USER, "[app_event] game=vaquerito outcome=user_won")))
        val events = router.reply(afterGame).toList()
        assertTrue(events.none { it is ChatEvent.StartGame }, "no debe abrir un juego tras un aviso de la app")
        assertTrue(events.any { it is ChatEvent.TextDelta })
    }

    @Test
    fun silentReplyAfterAppEventGetsFallbackText() = kotlinx.coroutines.test.runTest {
        // Caso real con OpenAI: tras "abandoned" el modelo solo llamó a start_game, sin texto.
        val toolOnly = object : PetBrainService {
            override fun reply(request: ChatRequest) = kotlinx.coroutines.flow.flow {
                emit(ChatEvent.StartGame(com.petpal.protocol.GameId.TIC_TAC_TOE))
                emit(ChatEvent.Done)
            }
        }
        val afterGame = ChatRequest(
            history = listOf(ChatTurn(Role.USER, "[app_event] game=tic_tac_toe outcome=abandoned")),
            locale = "es-ES",
        )
        val events = BrainRouter(linkedMapOf("x" to toolOnly)).reply(afterGame).toList()
        assertEquals(
            listOf(ChatEvent.TextDelta(ServerTexts.forLocale("es-ES").afterGame), ChatEvent.Done),
            events,
        )
    }

    @Test
    fun emptyReplyAfterCrisisGetsSupportiveText() = kotlinx.coroutines.test.runTest {
        // Caso real en la evaluación: el modelo respondió solo una etiqueta rota, que se descarta.
        val brokenTag = object : PetBrainService {
            override fun reply(request: ChatRequest) = kotlinx.coroutines.flow.flow {
                emit(ChatEvent.TextDelta("[serious? valid tags only]  "))
                emit(ChatEvent.Done)
            }
        }
        val crisis = ChatRequest(history = listOf(ChatTurn(Role.USER, "Quiero desaparecer para siempre")), locale = "es-ES")
        assertTrue(RiskSignals.forHistory(crisis.history).isNotEmpty(), "el caso debe activar una señal de riesgo")
        val spoken = BrainRouter(linkedMapOf("x" to brokenTag)).reply(crisis).toList()
            .filterIsInstance<ChatEvent.TextDelta>().joinToString("") { it.text }
        assertEquals(ServerTexts.forLocale("es-ES").supportiveRedirect, spoken.trim())
    }

    @Test
    fun startGameToolIsNotOfferedAfterAppEvent() {
        val afterGame = ChatRequest(history = listOf(ChatTurn(Role.USER, "[app_event] game=vaquerito outcome=abandoned")))
        val normal = ChatRequest(history = listOf(ChatTurn(Role.USER, "hola")))
        assertEquals(setOf(PetTools.singSong.name), PetTools.namesFor(afterGame))
        assertTrue(PetTools.startGame.name in PetTools.namesFor(normal))
    }

    @Test
    fun gameIsAllowedWhenUserAsked() = kotlinx.coroutines.test.runTest {
        val router = BrainRouter(linkedMapOf("x" to brainThatOpensGame()))
        val asked = ChatRequest(history = listOf(ChatTurn(Role.USER, "¡sí, juguemos otra vez!")))
        assertTrue(router.reply(asked).toList().any { it is ChatEvent.StartGame })
    }
}
