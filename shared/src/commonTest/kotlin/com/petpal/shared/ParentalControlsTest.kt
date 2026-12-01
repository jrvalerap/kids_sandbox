package com.petpal.shared

import com.petpal.protocol.AgeBand
import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.GameId
import com.petpal.protocol.PetFeatures
import com.petpal.shared.domain.GameOutcome
import com.petpal.shared.domain.PetBrain
import com.petpal.shared.domain.PetMessage
import com.petpal.shared.domain.PetPhase
import com.petpal.shared.domain.PetTexts
import com.petpal.shared.domain.SongPerformer
import com.petpal.shared.domain.SpeechToText
import com.petpal.shared.domain.SttResult
import com.petpal.shared.domain.TextToSpeech
import com.petpal.shared.domain.VoiceStyle
import com.petpal.shared.parental.Clock
import com.petpal.shared.parental.DailyLimit
import com.petpal.shared.parental.DailyUsage
import com.petpal.shared.parental.GateQuestion
import com.petpal.shared.parental.GateResult
import com.petpal.shared.parental.GateState
import com.petpal.shared.parental.ParentalGateChallenge
import com.petpal.shared.parental.ParentalPolicy
import com.petpal.shared.parental.ParentalStore
import com.petpal.shared.parental.ScreenTime
import com.petpal.shared.parental.UsageStore
import com.petpal.shared.presentation.PetController
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Puerta parental (PC-01), límite diario (PC-04), juegos y canto (PC-07) y micrófono (PC-08). */
class ParentalControlsTest {

    // ---------- PC-01: puerta parental ----------

    @Test
    fun gateQuestionsAreAdultLevel() {
        val random = Random(42)
        repeat(200) {
            val q = ParentalGateChallenge.generate(random)
            assertTrue(q.a in 3..9 && q.b in 3..9 && q.c in 1..9, "Fuera de rango: $q")
            assertTrue(q.answer in 10..90)
        }
    }

    @Test
    fun gateAcceptsOnlyTheExactNumber() {
        val q = GateQuestion(7, 8, 3) // 59
        assertTrue(ParentalGateChallenge.isCorrect(q, "59"))
        assertTrue(ParentalGateChallenge.isCorrect(q, " 59 "))
        assertFalse(ParentalGateChallenge.isCorrect(q, "58"))
        assertFalse(ParentalGateChallenge.isCorrect(q, "+59"))
        assertFalse(ParentalGateChallenge.isCorrect(q, "5 9"))
        assertFalse(ParentalGateChallenge.isCorrect(q, ""))
        assertFalse(ParentalGateChallenge.isCorrect(q, "0059"))
    }

    @Test
    fun wrongAnswersChangeTheQuestionAfterMaxAttempts() {
        val random = Random(1)
        var state = GateState(GateQuestion(3, 3, 1))
        repeat(ParentalGateChallenge.MAX_ATTEMPTS - 1) {
            state = assertIs<GateResult.Retry>(ParentalGateChallenge.submit(state, "1", random)).state
            assertTrue(state.lastWrong)
            assertEquals(GateQuestion(3, 3, 1), state.question)
        }
        state = assertIs<GateResult.Retry>(ParentalGateChallenge.submit(state, "1", random)).state
        assertTrue(state.question != GateQuestion(3, 3, 1), "Tras agotar los intentos hay pregunta nueva")
        assertEquals(ParentalGateChallenge.MAX_ATTEMPTS, state.attemptsLeft)
        assertEquals(GateResult.Passed, ParentalGateChallenge.submit(state, state.question.answer.toString(), random))
    }

    // ---------- PC-04: límite diario ----------

    private class FakeClock(var millis: Long = 0, var day: String = "2026-12-01") : Clock {
        override fun elapsedMillis() = millis
        override fun today() = day
        fun advanceMinutes(m: Int) { millis += m * 60_000L }
    }

    @Test
    fun limitRules() {
        val today = "2026-12-01"
        val used = DailyUsage(today, usedMillis = 30 * 60_000L)
        assertFalse(DailyLimit.isReached(0, used, today), "0 = sin límite")
        assertTrue(DailyLimit.isReached(30, used, today))
        assertFalse(DailyLimit.isReached(45, used, today))
        assertFalse(DailyLimit.isReached(30, used.copy(extraMillis = 60_000L), today))
        assertFalse(DailyLimit.isReached(30, used.copy(unlimited = true), today))
        assertFalse(DailyLimit.isReached(30, used, "2026-12-02"), "Otro día: el uso de ayer no cuenta")
        assertEquals(0, ParentalPolicy.normalizeLimit(17))
        assertEquals(45, ParentalPolicy.normalizeLimit(45))
    }

    @Test
    fun countsOnlyForegroundTimeAndResetsAtMidnight() {
        val clock = FakeClock()
        val store = UsageStore.InMemory()
        val policy = ParentalPolicy(dailyLimitMinutes = 15)
        val time = ScreenTime(clock, store)

        time.onForeground()
        clock.advanceMinutes(10)
        time.onBackground()
        clock.advanceMinutes(120) // en segundo plano no cuenta
        assertFalse(time.isTimeUp(policy))
        assertEquals(10, DailyLimit.usedMinutes(time.current, clock.today()))

        time.onForeground()
        clock.advanceMinutes(5)
        assertTrue(time.isTimeUp(policy))

        // El uso se guarda: otra instancia (la app reabierta) sigue sin tiempo.
        assertTrue(ScreenTime(clock, store).isTimeUp(policy))

        clock.day = "2026-12-02"
        assertFalse(time.isTimeUp(policy), "Al día siguiente hay tiempo otra vez")
        assertEquals(0, DailyLimit.usedMinutes(time.current, clock.today()))
    }

    @Test
    fun adultCanExtendOrUnlockToday() {
        val clock = FakeClock()
        val policy = ParentalPolicy(dailyLimitMinutes = 15)
        val time = ScreenTime(clock, UsageStore.InMemory())
        time.onForeground()
        clock.advanceMinutes(20) // se pasó 5 minutos (p. ej. la app no comprobó a tiempo)
        assertTrue(time.isTimeUp(policy))

        time.grantExtra(policy, 15)
        assertFalse(time.isTimeUp(policy))
        clock.advanceMinutes(14)
        assertFalse(time.isTimeUp(policy), "Los 15 minutos extra cuentan desde ahora")
        clock.advanceMinutes(1)
        assertTrue(time.isTimeUp(policy))

        time.unlockToday()
        clock.advanceMinutes(300)
        assertFalse(time.isTimeUp(policy))
        clock.day = "2026-12-02"
        clock.advanceMinutes(15)
        assertTrue(time.isTimeUp(policy), "El desbloqueo dura solo hasta mañana")
    }

    // ---------- Controlador: límite, juegos y canto ----------

    private val texts = PetTexts { it.name }
    private val noSinger = SongPerformer { _, _, _ -> }

    private class FakeTts : TextToSpeech {
        val spoken = mutableListOf<String>()
        override suspend fun speak(text: String, locale: String, style: VoiceStyle) { spoken += text }
        override fun stop() {}
    }

    private class CountingStt : SpeechToText {
        var listens = 0
        override fun listen(locale: String): Flow<SttResult> { listens++; return flowOf(SttResult.Final("hola")) }
        override fun stopListening() {}
    }

    private class RecordingBrain(vararg val events: ChatEvent) : PetBrain {
        val requests = mutableListOf<ChatRequest>()
        override fun chat(request: ChatRequest): Flow<ChatEvent> { requests += request; return flow { events.forEach { emit(it) } } }
    }

    private fun TestScope.controller(brain: PetBrain, stt: SpeechToText = CountingStt(), tts: TextToSpeech = FakeTts()) =
        PetController(brain, stt, tts, noSinger, texts, this)

    @Test
    fun timeUpSaysLocalGoodbyeAndBlocksEverything() = runTest {
        val brain = RecordingBrain(ChatEvent.TextDelta("Hola."), ChatEvent.Done)
        val stt = CountingStt()
        val tts = FakeTts()
        val c = controller(brain, stt, tts)
        c.openGame(GameId.BALLOONS)
        c.setTimeUp(true)
        advanceUntilIdle()

        val s = c.state.value
        assertTrue(s.timeUp)
        assertNull(s.activeGame, "El juego abierto se cierra")
        assertEquals(PetMessage.TIME_UP.name, s.bubbleText)
        assertEquals(1, tts.spoken.size, "La mascota dice la despedida en voz alta")
        assertEquals(0, brain.requests.size, "La despedida no llama a la IA")

        c.onTalkPressed()
        c.onTextSubmitted("hola")
        c.openGame(GameId.TIC_TAC_TOE)
        c.onGameFinished(GameId.BALLOONS, GameOutcome.ABANDONED)
        advanceUntilIdle()
        assertEquals(0, stt.listens)
        assertEquals(0, brain.requests.size)
        assertNull(c.state.value.activeGame)

        c.setTimeUp(false) // un adulto dio más tiempo
        c.onTextSubmitted("hola")
        advanceUntilIdle()
        assertEquals(1, brain.requests.size)
    }

    @Test
    fun disabledGamesAndSingingAreIgnoredAndSentAsClosedList() = runTest {
        val brain = RecordingBrain(
            ChatEvent.TextDelta("¡Vamos!"),
            ChatEvent.Sing("Luna", listOf("a", "b")),
            ChatEvent.StartGame(GameId.VAQUERITO),
            ChatEvent.Done,
        )
        var sang = 0
        val c = PetController(brain, CountingStt(), FakeTts(), { _, _, _ -> sang++ }, texts, this)
        c.setParentalPolicy(ParentalPolicy(disabledGames = setOf(GameId.VAQUERITO), singingEnabled = false))

        c.openGame(GameId.VAQUERITO)
        assertNull(c.state.value.activeGame, "El menú no puede abrir un juego desactivado")

        c.onTextSubmitted("juguemos al vaquerito y canta")
        advanceUntilIdle()
        assertNull(c.state.value.activeGame, "La IA tampoco puede abrirlo")
        assertEquals(0, sang)
        assertEquals(listOf(PetFeatures.SINGING, "vaquerito"), brain.requests.single().disabledFeatures)

        c.openGame(GameId.BALLOONS)
        assertEquals(GameId.BALLOONS, c.state.value.activeGame)
        // Si los padres lo desactivan con el juego abierto, se cierra.
        c.setParentalPolicy(ParentalPolicy(disabledGames = setOf(GameId.BALLOONS)))
        assertNull(c.state.value.activeGame)
    }

    @Test
    fun noRestrictionsSendsAnEmptyList() = runTest {
        val brain = RecordingBrain(ChatEvent.Done)
        val c = controller(brain)
        c.onTextSubmitted("hola")
        advanceUntilIdle()
        assertEquals(emptyList(), brain.requests.single().disabledFeatures)
    }

    // ---------- PC-09: contenido por edad ----------

    @Test
    fun ageBandDefaultsToStrictestAndIsSentInEveryRequest() = runTest {
        assertEquals(AgeBand.STRICTEST, ParentalPolicy().ageBand)
        assertEquals(AgeBand.AGES_4_6, AgeBand.STRICTEST)

        val brain = RecordingBrain(ChatEvent.Done)
        val c = controller(brain)
        c.onTextSubmitted("hola")
        advanceUntilIdle()
        assertEquals("4-6", brain.requests.last().ageBand, "Sin ajuste de los padres → la franja más estricta")

        c.setParentalPolicy(ParentalPolicy(ageBand = AgeBand.AGES_10_12))
        c.onTextSubmitted("¿qué es una guerra?")
        advanceUntilIdle()
        assertEquals("10-12", brain.requests.last().ageBand)
        // Solo el valor de la lista cerrada: nada más del niño (sin nombre).
        assertNull(brain.requests.last().userName)
    }

    @Test
    fun ageBandRoundTripsThroughTheStoreAndWireNames() {
        val store = ParentalStore.InMemory()
        store.save(store.load().copy(ageBand = AgeBand.AGES_7_9))
        assertEquals(AgeBand.AGES_7_9, store.load().ageBand)
        AgeBand.entries.forEach { assertEquals(it, AgeBand.fromWire(it.wireName)) }
        assertEquals(AgeBand.STRICTEST, AgeBand.fromWireOrStrictest(null))
        assertEquals(AgeBand.STRICTEST, AgeBand.fromWireOrStrictest("13-99"))
        assertTrue(AgeBand.AGES_4_6.isAtLeastAsStrictAs(AgeBand.AGES_7_9))
        assertFalse(AgeBand.AGES_10_12.isAtLeastAsStrictAs(AgeBand.AGES_7_9))
    }

    // ---------- PC-08: el micrófono solo escucha tras una acción explícita ----------

    @Test
    fun micNeverListensOnStartOrAfterAReply() = runTest {
        val stt = CountingStt()
        val brain = RecordingBrain(ChatEvent.TextDelta("¡Hola! ¿Qué tal?"), ChatEvent.Done)
        val c = controller(brain, stt)
        advanceUntilIdle()
        assertEquals(0, stt.listens, "Al arrancar no se escucha")
        assertEquals(PetPhase.IDLE, c.state.value.phase)

        c.onTextSubmitted("hola")
        advanceUntilIdle()
        assertEquals(0, stt.listens, "Tras una respuesta escrita no se abre el micrófono")
        assertEquals(PetPhase.IDLE, c.state.value.phase)

        c.onTalkPressed() // acción explícita
        advanceUntilIdle()
        assertEquals(1, stt.listens)
        assertEquals(PetPhase.IDLE, c.state.value.phase, "Tras la respuesta a la voz vuelve a reposo, sin escuchar otra vez")
        assertEquals(1, stt.listens)

        c.onGameFinished(GameId.TIC_TAC_TOE, GameOutcome.USER_WON)
        c.setTimeUp(false)
        advanceUntilIdle()
        assertEquals(1, stt.listens, "Ni los avisos de juego ni los cambios de estado abren el micrófono")
    }
}
