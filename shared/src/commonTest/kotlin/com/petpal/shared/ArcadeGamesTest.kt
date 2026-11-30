package com.petpal.shared

import com.petpal.protocol.GameId
import com.petpal.shared.domain.AppEvent
import com.petpal.shared.domain.GameOutcome
import com.petpal.shared.games.arcade.AnswerResult
import com.petpal.shared.games.arcade.Balloon
import com.petpal.shared.games.arcade.BalloonPop
import com.petpal.shared.games.arcade.BalloonRules
import com.petpal.shared.games.arcade.CritterHunt
import com.petpal.shared.games.arcade.MathBalloons
import com.petpal.shared.games.arcade.MathRules
import com.petpal.shared.games.arcade.PreySet
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BalloonPopTest {

    private fun run(state: com.petpal.shared.games.arcade.BalloonPopState, ms: Long, random: Random) =
        (0 until (ms / 16)).fold(state) { s, _ -> BalloonPop.step(s, 16, random) }

    @Test
    fun balloonsAppearRiseAndLeave() {
        val random = Random(1)
        var s = BalloonPop.newGame(aspect = 1.5f)
        s = BalloonPop.step(s, 16, random)
        assertEquals(1, s.balloons.size, "el primer globo aparece enseguida")
        val first = s.balloons.single()
        s = run(s, 1_000, random)
        val sameAfter = s.balloons.first { it.id == first.id }
        assertTrue(sameAfter.y < first.y, "los globos suben")
        assertTrue(s.balloons.size <= BalloonRules().maxBalloons)
        s = run(s, 12_000, random)
        assertTrue(s.balloons.none { it.id == first.id }, "un globo sale por arriba y desaparece")
    }

    @Test
    fun tapPopsTheNearestBalloonAndScores() {
        val a = Balloon(id = 1, x = 0.3f, y = 0.5f, radius = 0.1f, speed = 0.2f, colorIndex = 0, sway = 0f)
        val b = Balloon(id = 2, x = 0.7f, y = 0.5f, radius = 0.1f, speed = 0.2f, colorIndex = 1, sway = 0f)
        val s = BalloonPop.newGame(1.5f).copy(balloons = listOf(a, b))
        val popped = BalloonPop.tap(s, 0.33f, 0.52f)
        assertEquals(1, popped.score)
        assertEquals(listOf(b), popped.balloons)
        assertEquals(1, popped.pops.size)
        // Un toque lejos de todo no cuenta (sin castigo: la puntuación no baja).
        val miss = BalloonPop.tap(popped, 0.1f, 0.05f)
        assertEquals(popped, miss)
    }

    @Test
    fun gameEndsAfterDurationWithKindOutcome() {
        val rules = BalloonRules(durationMs = 2_000, goal = 3)
        var s = BalloonPop.newGame(1.5f, rules)
        s = run(s, 2_100, Random(3))
        assertTrue(s.isOver)
        assertEquals(GameOutcome.DRAW, s.outcome, "sin llegar a la meta: empate amable, nunca derrota")
        assertEquals(GameOutcome.USER_WON, s.copy(score = 3).outcome)
        assertEquals(s, BalloonPop.step(s, 16, Random(3)), "terminada, no cambia")
    }
}

class MathBalloonsTest {

    @Test
    fun optionsContainTheAnswerOnceAndAreDistinct() {
        repeat(200) { seed ->
            val random = Random(seed)
            var s = MathBalloons.newGame(random)
            repeat(s.rules.rounds) { index ->
                val r = s.round
                assertEquals(3, r.options.size)
                assertEquals(r.options.toSet().size, r.options.size, "sin respuestas repetidas")
                assertEquals(1, r.options.count { it == r.question.answer })
                assertTrue(r.options.all { it >= 0 })
                assertTrue(r.question.answer <= s.rules.maxSum)
                if (index < s.rules.easyRounds) assertTrue(r.question.a <= 3 && r.question.b <= 3, "empieza fácil")
                s = MathBalloons.answer(s, r.question.answer).first
                s = MathBalloons.nextRound(s, random)
            }
            assertTrue(s.isOver)
        }
    }

    @Test
    fun wrongAnswerIsGentleAndRetryable() {
        var s = MathBalloons.newGame(Random(7), MathRules(rounds = 2))
        val wrong = s.round.options.first { it != s.round.question.answer }
        val (afterWrong, result) = MathBalloons.answer(s, wrong)
        assertEquals(AnswerResult.WRONG, result)
        assertEquals(setOf(wrong), afterWrong.round.wrongTaps)
        assertEquals(AnswerResult.IGNORED, MathBalloons.answer(afterWrong, wrong).second, "el mismo globo no cuenta dos veces")
        val (solved, ok) = MathBalloons.answer(afterWrong, s.round.question.answer)
        assertEquals(AnswerResult.CORRECT, ok)
        assertEquals(0, solved.firstTryCorrect, "acertar tras fallar no suma al primer intento")
        s = MathBalloons.nextRound(solved, Random(7))
        assertEquals(1, s.roundIndex)
        val (end, _) = MathBalloons.answer(s, s.round.question.answer)
        assertEquals(1, end.firstTryCorrect)
        assertTrue(end.isOver)
        assertEquals(GameOutcome.USER_WON, end.outcome)
        assertEquals(end, MathBalloons.nextRound(end, Random(7)))
    }
}

class CritterHuntTest {

    @Test
    fun preyDependsOnFamilyWithDefault() {
        assertEquals(PreySet.CATS, PreySet.forFamily("cats"))
        assertTrue("🐭" in PreySet.CATS.emojis)
        assertEquals(PreySet.DEFAULT, PreySet.forFamily("classic"))
        assertEquals(PreySet.DEFAULT, PreySet.forFamily(null))
        assertTrue(PreySet.entries.all { it.emojis.isNotEmpty() })
    }

    @Test
    fun critterPeeksAndCanBeCaughtOnlyWhileVisible() {
        val random = Random(5)
        var s = CritterHunt.newGame(PreySet.CATS)
        s = CritterHunt.step(s, 16, random)
        val critter = s.critters.single()
        val empty = (0 until 9).first { it != critter.hole }
        assertEquals(s, CritterHunt.tap(s, empty), "tocar un agujero vacío no hace nada")
        val caught = CritterHunt.tap(s, critter.hole)
        assertEquals(1, caught.score)
        assertEquals(caught, CritterHunt.tap(caught, critter.hole), "no se atrapa dos veces")
        // Si nadie lo toca, se esconde.
        var later = s
        repeat(200) { later = CritterHunt.step(later, 16, random) }
        assertNull(later.critters.firstOrNull { it.id == critter.id })
    }

    @Test
    fun neverTwoCrittersInTheSameHoleAndEndsKindly() {
        val random = Random(11)
        var s = CritterHunt.newGame(PreySet.DOGS)
        while (!s.isOver) {
            s = CritterHunt.step(s, 16, random)
            val holes = s.critters.map { it.hole }
            assertEquals(holes.toSet().size, holes.size)
            s.critters.firstOrNull { it.isVisible(s.elapsedMs) }?.let { if (s.elapsedMs % 3 == 0L) s = CritterHunt.tap(s, it.hole) }
        }
        assertTrue(s.outcome == GameOutcome.USER_WON || s.outcome == GameOutcome.DRAW)
    }
}

class AppEventScoreTest {
    @Test
    fun scoreIsOptionalInTheEvent() {
        assertEquals("[app_event] game=tic_tac_toe outcome=user_won", AppEvent.gameFinished(GameId.TIC_TAC_TOE, GameOutcome.USER_WON))
        assertEquals("[app_event] game=balloons outcome=draw score=9", AppEvent.gameFinished(GameId.BALLOONS, GameOutcome.DRAW, score = 9))
    }
}

class ArcadeLevelTest {
    private val levels = com.petpal.shared.games.arcade.ArcadeLevel.entries

    @Test
    fun easyKeepsTheOriginalRules() {
        val easy = com.petpal.shared.games.arcade.ArcadeLevel.EASY
        assertEquals(BalloonRules(), BalloonRules.forLevel(easy))
        assertEquals(MathRules(), MathRules.forLevel(easy))
        assertEquals(com.petpal.shared.games.arcade.HuntRules(), com.petpal.shared.games.arcade.HuntRules.forLevel(easy))
    }

    @Test
    fun eachLevelIsHarderThanThePrevious() {
        levels.zipWithNext().forEach { (a, b) ->
            val ba = BalloonRules.forLevel(a); val bb = BalloonRules.forLevel(b)
            assertTrue(bb.goal > ba.goal && bb.speedStart > ba.speedStart && bb.radius < ba.radius, "globos $a → $b")
            val ha = com.petpal.shared.games.arcade.HuntRules.forLevel(a); val hb = com.petpal.shared.games.arcade.HuntRules.forLevel(b)
            assertTrue(hb.goal > ha.goal && hb.visibleStartMs < ha.visibleStartMs && hb.decoyChance > ha.decoyChance, "cazar $a → $b")
            val ma = MathRules.forLevel(a); val mb = MathRules.forLevel(b)
            assertTrue(mb.maxSum > ma.maxSum && mb.rounds > ma.rounds && mb.minusChance > ma.minusChance, "mates $a → $b")
        }
    }

    @Test
    fun subtractionsAreNeverNegativeAndOptionsAreValid() {
        val random = Random(7)
        val rules = MathRules.forLevel(com.petpal.shared.games.arcade.ArcadeLevel.HARD)
        var minus = 0
        repeat(300) {
            val round = MathBalloons.roundFor(3, rules, null, random)
            val q = round.question
            if (q.minus) minus++
            assertTrue(q.answer in 1..rules.maxSum, "$q")
            assertEquals(rules.options, round.options.toSet().size)
            assertTrue(q.answer in round.options && round.options.all { it >= 0 })
        }
        assertTrue(minus in 100..200, "más o menos la mitad son restas: $minus")
    }

    @Test
    fun touchingTheCactusTakesAPointButNeverBelowZero() {
        val decoy = com.petpal.shared.games.arcade.Critter(id = 0, hole = 4, variant = 0, appearedAtMs = 0, visibleMs = 1_000, decoy = true)
        val s = com.petpal.shared.games.arcade.CritterHuntState(critters = listOf(decoy), score = 1)
        val pricked = CritterHunt.tap(s, 4)
        assertEquals(0, pricked.score)
        assertEquals(1, pricked.pricks)
        val again = CritterHunt.tap(pricked.copy(critters = listOf(decoy)), 4)
        assertEquals(0, again.score)
        assertEquals(2, again.pricks)
    }

    @Test
    fun hardHuntUsesTwelveHolesAndSpawnsCactusesButAlwaysPrey() {
        val random = Random(3)
        var s = CritterHunt.newGame(PreySet.CATS, com.petpal.shared.games.arcade.HuntRules.forLevel(com.petpal.shared.games.arcade.ArcadeLevel.HARD))
        val seen = mutableListOf<com.petpal.shared.games.arcade.Critter>()
        while (!s.isOver) {
            s = CritterHunt.step(s, 16, random)
            s.critters.forEach { c -> if (seen.none { it.id == c.id }) seen += c }
        }
        assertTrue(seen.all { it.hole in 0 until 12 })
        assertTrue(seen.any { it.hole >= 9 }, "se usa la cuarta fila")
        val decoys = seen.count { it.decoy }
        assertTrue(decoys > 0 && decoys < seen.size / 2, "cactus: $decoys de ${seen.size}")
    }

    @Test
    fun levelTravelsInTheEvent() {
        assertEquals(
            "[app_event] game=critter_hunt outcome=user_won score=20 level=hard",
            AppEvent.gameFinished(GameId.CRITTER_HUNT, GameOutcome.USER_WON, 20, "hard"),
        )
        assertEquals("[app_event] game=balloons outcome=draw", AppEvent.gameFinished(GameId.BALLOONS, GameOutcome.DRAW, null, "no válido"))
    }
}
