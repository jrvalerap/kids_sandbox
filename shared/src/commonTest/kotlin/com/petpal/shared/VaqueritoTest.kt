package com.petpal.shared

import com.petpal.shared.games.vaquerito.BothShootRule
import com.petpal.shared.games.vaquerito.Cowboy
import com.petpal.shared.games.vaquerito.Difficulty
import com.petpal.shared.games.vaquerito.DuelAction
import com.petpal.shared.games.vaquerito.DuelAction.BLOCK
import com.petpal.shared.games.vaquerito.DuelAction.REFLECT
import com.petpal.shared.games.vaquerito.DuelAction.RELOAD
import com.petpal.shared.games.vaquerito.DuelAction.SHOOT
import com.petpal.shared.games.vaquerito.Duelist
import com.petpal.shared.games.vaquerito.TurnEffect
import com.petpal.shared.games.vaquerito.Vaquerito
import com.petpal.shared.games.vaquerito.VaqueritoAi
import com.petpal.shared.games.vaquerito.VaqueritoRules
import com.petpal.shared.games.vaquerito.VaqueritoState
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VaqueritoTest {

    /** Juega un turno con la acción de la mascota fijada a mano (como si la hubiera comprometido). */
    private fun VaqueritoState.turn(user: DuelAction, pet: DuelAction): VaqueritoState =
        assertNotNull(Vaquerito.play(copy(petCommitted = pet), user), "turno inválido: $user / $pet")

    private fun VaqueritoState.rejects(user: DuelAction, pet: DuelAction) =
        assertNull(Vaquerito.play(copy(petCommitted = pet), user), "debería ser inválido: $user / $pet")

    /** Los dos con una bala: todas las acciones son posibles. */
    private val armed = VaqueritoState(user = Cowboy(bullets = 1, lives = 1), pet = Cowboy(bullets = 1, lives = 1))

    private data class Expect(val effect: TurnEffect, val userBullets: Int, val petBullets: Int, val winner: Duelist?)

    @Test
    fun allSixteenCombinationsFollowTheMatrix() {
        val table = mapOf(
            (RELOAD to RELOAD) to Expect(TurnEffect.BOTH_RELOADED, 2, 2, null),
            (RELOAD to SHOOT) to Expect(TurnEffect.PET_HIT_USER, 2, 0, Duelist.PET),
            (RELOAD to BLOCK) to Expect(TurnEffect.USER_RELOADED, 2, 1, null),
            (RELOAD to REFLECT) to Expect(TurnEffect.USER_RELOADED, 2, 1, null),
            (SHOOT to RELOAD) to Expect(TurnEffect.USER_HIT_PET, 0, 2, Duelist.USER),
            (SHOOT to SHOOT) to Expect(TurnEffect.SHOTS_COLLIDED, 0, 0, null),
            (SHOOT to BLOCK) to Expect(TurnEffect.PET_BLOCKED_SHOT, 0, 1, null),
            (SHOOT to REFLECT) to Expect(TurnEffect.PET_REFLECTED_SHOT, 0, 1, Duelist.PET),
            (BLOCK to RELOAD) to Expect(TurnEffect.PET_RELOADED, 1, 2, null),
            (BLOCK to SHOOT) to Expect(TurnEffect.USER_BLOCKED_SHOT, 1, 0, null),
            (BLOCK to BLOCK) to Expect(TurnEffect.NOTHING, 1, 1, null),
            (BLOCK to REFLECT) to Expect(TurnEffect.NOTHING, 1, 1, null),
            (REFLECT to RELOAD) to Expect(TurnEffect.PET_RELOADED, 1, 2, null),
            (REFLECT to SHOOT) to Expect(TurnEffect.USER_REFLECTED_SHOT, 1, 0, Duelist.USER),
            (REFLECT to BLOCK) to Expect(TurnEffect.NOTHING, 1, 1, null),
            (REFLECT to REFLECT) to Expect(TurnEffect.NOTHING, 1, 1, null),
        )
        assertEquals(16, table.size)
        table.forEach { (pair, e) ->
            val s = armed.turn(pair.first, pair.second)
            val label = "${pair.first} / ${pair.second}"
            assertEquals(e.effect, s.lastTurn?.effect, label)
            assertEquals(e.userBullets, s.user.bullets, label)
            assertEquals(e.petBullets, s.pet.bullets, label)
            assertEquals(e.winner, s.roundWinner, label)
            assertEquals(e.winner != null, s.isRoundOver, label)
        }
    }

    @Test
    fun cannotShootWithoutBulletsAndBulletsNeverGoNegative() {
        val s = VaqueritoState.start()
        assertEquals(listOf(RELOAD, BLOCK, REFLECT), Vaquerito.legalActions(s, Duelist.USER))
        s.rejects(SHOOT, RELOAD)
        s.rejects(RELOAD, SHOOT)
        val after = s.turn(BLOCK, REFLECT)
        assertEquals(0, after.user.bullets); assertEquals(0, after.pet.bullets)
    }

    @Test
    fun bulletsAccumulateAndRespectTheConfiguredMaximum() {
        var free = VaqueritoState.start()
        repeat(5) { free = free.turn(RELOAD, RELOAD) }
        assertEquals(5, free.user.bullets) // sin límite por defecto
        var capped = VaqueritoState.start(VaqueritoRules(maxBullets = 2))
        repeat(4) { capped = capped.turn(RELOAD, BLOCK) }
        assertEquals(2, capped.user.bullets)
        assertEquals(2, VaqueritoState.start(VaqueritoRules(startingBullets = 2)).user.bullets)
    }

    @Test
    fun reflectorUsesPerRoundAreLimitedAndResetEachRound() {
        val s = armed.turn(REFLECT, BLOCK) // 1 uso por ronda por defecto
        assertEquals(0, s.reflectorUsesLeft(Duelist.USER))
        assertFalse(s.canReflect(Duelist.USER))
        s.rejects(REFLECT, BLOCK)
        assertTrue(s.canReflect(Duelist.PET))
        // Nueva ronda: se reinician municiones y recursos.
        val next = Vaquerito.nextRound(s.turn(SHOOT, RELOAD))
        assertEquals(1, next.reflectorUsesLeft(Duelist.USER))
        assertEquals(0, next.user.bullets)
        assertEquals(1, next.userScore)
        assertEquals(2, next.round)
    }

    @Test
    fun reflectorCostCooldownAndDisabling() {
        val costly = VaqueritoRules(reflectorCost = 1, reflectorMaxUsesPerRound = null)
        val s = VaqueritoState(rules = costly)
        assertFalse(s.canReflect(Duelist.USER)) // sin balas para pagarlo
        val paid = s.copy(user = Cowboy(bullets = 1, lives = 1)).turn(REFLECT, BLOCK)
        assertEquals(0, paid.user.bullets)

        val cooldown = VaqueritoState(rules = VaqueritoRules(reflectorCooldownTurns = 1, reflectorMaxUsesPerRound = null))
        val used = cooldown.turn(REFLECT, BLOCK)
        assertFalse(used.canReflect(Duelist.USER)) // hay que esperar un turno
        val waited = used.turn(BLOCK, BLOCK)
        assertTrue(waited.canReflect(Duelist.USER))

        val disabled = VaqueritoState(rules = VaqueritoRules(reflectorEnabled = false))
        assertEquals(listOf(RELOAD, BLOCK), Vaquerito.legalActions(disabled, Duelist.USER))
        assertNull(disabled.reflectorUsesLeft(Duelist.USER))
    }

    @Test
    fun bothShootRuleIsConfigurableAndDoubleHitIsADrawRound() {
        val rules = VaqueritoRules(bothShoot = BothShootRule.BOTH_HIT)
        val s = VaqueritoState(rules = rules, user = Cowboy(1, 1), pet = Cowboy(1, 1)).turn(SHOOT, SHOOT)
        assertEquals(TurnEffect.SHOTS_HIT_BOTH, s.lastTurn?.effect)
        assertTrue(s.isRoundDraw)
        assertEquals(0, s.userScore); assertEquals(0, s.petScore)
        assertEquals(2, Vaquerito.nextRound(s).round)
    }

    @Test
    fun severalLivesNeedSeveralHits() {
        val rules = VaqueritoRules(lives = 2)
        var s = VaqueritoState(rules = rules, user = Cowboy(2, 2), pet = Cowboy(0, 2))
        s = s.turn(SHOOT, RELOAD)
        assertEquals(1, s.pet.lives)
        assertFalse(s.isRoundOver)
        s = s.turn(SHOOT, RELOAD)
        assertEquals(Duelist.USER, s.roundWinner)
    }

    @Test
    fun firstToReachRoundsToWinWinsAndRestartResetsEverything() {
        var s = VaqueritoState.start()
        repeat(3) {
            s = s.turn(RELOAD, RELOAD).turn(RELOAD, SHOOT)
            if (!s.isMatchOver) s = Vaquerito.nextRound(s)
        }
        assertEquals(Duelist.PET, s.matchWinner)
        assertEquals(s, Vaquerito.nextRound(s)) // la partida terminó
        assertEquals(s, Vaquerito.commitPet(s))
        s.rejects(BLOCK, BLOCK)
        assertEquals(6, s.matchTurns.size)
        assertEquals(VaqueritoState.start(), Vaquerito.restart(s))
        // «Mejor de 3» = llegar a 2.
        assertEquals(2, VaqueritoState.start(VaqueritoRules(roundsToWin = 2)).rules.roundsToWin)
    }

    @Test
    fun petCommitsBeforeUserAndCannotChange() {
        val s = VaqueritoState.start()
        assertNull(Vaquerito.play(s, RELOAD), "el niño no puede jugar antes de que la mascota elija")
        val committed = Vaquerito.commitPet(s, Difficulty.NORMAL, Random(1))
        val choice = assertNotNull(committed.petCommitted)
        assertTrue(committed.awaitingUser)
        repeat(20) { seed -> assertEquals(choice, Vaquerito.commitPet(committed, Difficulty.HARD, Random(seed)).petCommitted) }
        val played = assertNotNull(Vaquerito.play(committed, BLOCK))
        assertEquals(choice, played.lastTurn?.pet)
        assertNull(played.petCommitted)
    }

    @Test
    fun resolutionIsDeterministic() {
        val moves = listOf(RELOAD to RELOAD, BLOCK to SHOOT, RELOAD to REFLECT, SHOOT to BLOCK)
        fun run() = moves.fold(VaqueritoState.start()) { s, (u, p) -> s.turn(u, p) }
        assertEquals(run(), run())
        repeat(10) { seed ->
            val a = VaqueritoAi.choose(armed, Difficulty.HARD, Random(seed))
            assertEquals(a, VaqueritoAi.choose(armed, Difficulty.HARD, Random(seed)))
        }
    }

    @Test
    fun aiNeverPicksAnUnavailableActionAtAnyDifficulty() {
        val situations = listOf(
            VaqueritoState.start(),
            armed,
            armed.turn(BLOCK, REFLECT), // la mascota gastó su Reflector
            VaqueritoState(rules = VaqueritoRules(reflectorEnabled = false), user = Cowboy(3, 1), pet = Cowboy(0, 1)),
        )
        for (s in situations) for (d in Difficulty.entries) repeat(200) { seed ->
            val action = VaqueritoAi.choose(s, d, Random(seed))
            assertTrue(s.isLegal(Duelist.PET, action), "$d eligió $action sin poder")
        }
        // Las tres dificultades varían sus jugadas.
        for (d in Difficulty.entries) {
            val choices = (0 until 300).map { VaqueritoAi.choose(armed, d, Random(it)) }.toSet()
            assertTrue(choices.size >= 2, "$d es predecible: $choices")
        }
    }

    @Test
    fun hardAiLearnsFromHistoryWithoutCheating() {
        // El niño siempre recarga: en difícil la mascota, con balas, debería disparar casi siempre.
        var s = VaqueritoState.start()
        repeat(6) { s = s.turn(RELOAD, BLOCK) }
        s = s.copy(pet = s.pet.copy(bullets = 1))
        val shots = (0 until 200).count { VaqueritoAi.choose(s, Difficulty.HARD, Random(it)) == SHOOT }
        assertTrue(shots > 140, "disparó solo $shots/200")
        // Si el niño suele disparar al tener balas, la mascota usa el Reflector o se defiende.
        var t = VaqueritoState(user = Cowboy(9, 1), pet = Cowboy(0, 1), rules = VaqueritoRules(reflectorMaxUsesPerRound = null))
        repeat(5) { t = t.turn(SHOOT, BLOCK) }
        val prediction = VaqueritoAi.predictUser(t)
        assertTrue(prediction.getValue(SHOOT) > 0.5)
        val defensive = (0 until 200).count { VaqueritoAi.choose(t, Difficulty.HARD, Random(it)) in setOf(REFLECT, BLOCK) }
        assertTrue(defensive > 140, "se protegió solo $defensive/200")
    }

    @Test
    fun invalidRulesAreRejected() {
        assertFailsWith<IllegalArgumentException> { VaqueritoRules(lives = 0) }
        assertFailsWith<IllegalArgumentException> { VaqueritoRules(startingBullets = 3, maxBullets = 2) }
        assertFailsWith<IllegalArgumentException> { VaqueritoRules(roundsToWin = 0) }
    }
}
