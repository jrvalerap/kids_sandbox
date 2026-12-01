package com.petpal.shared.games.arcade

import com.petpal.shared.domain.GameOutcome
import kotlin.random.Random

/** Cuenta pequeña «a + b» o, si [minus], «a − b» (nunca negativa). */
data class SumQuestion(val a: Int, val b: Int, val minus: Boolean = false) {
    val answer: Int get() = if (minus) a - b else a + b
}

/** Una ronda: la pregunta, las respuestas en globos y los globos ya tocados por error. */
data class MathRound(
    val question: SumQuestion,
    val options: List<Int>,
    val wrongTaps: Set<Int> = emptySet(),
    val solved: Boolean = false,
)

/** Reglas de «Mates en globos». Por defecto (nivel fácil): 5 sumas hasta 10 con 3 globos. */
data class MathRules(
    val rounds: Int = 5,
    /** Las primeras rondas usan sumandos de 1 a [easyMax]; las siguientes, sumas hasta [maxSum]. */
    val easyRounds: Int = 2,
    val easyMax: Int = 3,
    val maxSum: Int = 10,
    val options: Int = 3,
    /** Probabilidad de que una ronda (fuera de las fáciles) sea una resta. */
    val minusChance: Float = 0f,
    /** Se dibujan puntitos para contar solo en números hasta este valor (0 = nunca). */
    val dotsUpTo: Int = 10,
) {
    companion object {
        /** Normal: sumas hasta 15 y alguna resta, 4 globos. Difícil: sumas y restas hasta 20, sin puntitos. */
        fun forLevel(level: ArcadeLevel): MathRules = when (level) {
            ArcadeLevel.EASY -> MathRules()
            ArcadeLevel.NORMAL -> MathRules(rounds = 6, easyRounds = 1, easyMax = 5, maxSum = 15, options = 4, minusChance = 0.35f)
            ArcadeLevel.HARD -> MathRules(rounds = 8, easyRounds = 0, maxSum = 20, options = 4, minusChance = 0.5f, dotsUpTo = 0)
        }
    }
}

enum class AnswerResult { CORRECT, WRONG, IGNORED }

data class MathBalloonsState(
    val rules: MathRules,
    val roundIndex: Int,
    val round: MathRound,
    /** Rondas acertadas al primer intento (la «puntuación» que se comenta). */
    val firstTryCorrect: Int = 0,
) {
    /** Se acaba al resolver la última ronda. */
    val isOver: Boolean get() = roundIndex == rules.rounds - 1 && round.solved
    val outcome: GameOutcome? get() = if (isOver) GameOutcome.USER_WON else null
}

/**
 * Lógica pura de «Mates en globos». Fallar no resta: el globo tocado se marca, Pipo anima y se
 * vuelve a intentar con los que quedan. Al acertar, la UI celebra y llama a [nextRound].
 */
object MathBalloons {

    fun newGame(random: Random = Random, rules: MathRules = MathRules()): MathBalloonsState =
        MathBalloonsState(rules, roundIndex = 0, round = roundFor(0, rules, previous = null, random))

    fun answer(state: MathBalloonsState, value: Int): Pair<MathBalloonsState, AnswerResult> {
        val round = state.round
        if (round.solved || value !in round.options || value in round.wrongTaps) return state to AnswerResult.IGNORED
        return if (value == round.question.answer) {
            val firstTry = round.wrongTaps.isEmpty()
            state.copy(
                round = round.copy(solved = true),
                firstTryCorrect = state.firstTryCorrect + if (firstTry) 1 else 0,
            ) to AnswerResult.CORRECT
        } else {
            state.copy(round = round.copy(wrongTaps = round.wrongTaps + value)) to AnswerResult.WRONG
        }
    }

    /** Pasa a la ronda siguiente (solo si la actual está resuelta y quedan rondas). */
    fun nextRound(state: MathBalloonsState, random: Random = Random): MathBalloonsState {
        if (!state.round.solved || state.isOver) return state
        val index = state.roundIndex + 1
        return state.copy(roundIndex = index, round = roundFor(index, state.rules, state.round.question, random))
    }

    internal fun roundFor(index: Int, rules: MathRules, previous: SumQuestion?, random: Random): MathRound {
        var question: SumQuestion
        do {
            question = if (index < rules.easyRounds) {
                SumQuestion(random.nextInt(1, rules.easyMax + 1), random.nextInt(1, rules.easyMax + 1))
            } else if (rules.minusChance > 0f && random.nextFloat() < rules.minusChance) {
                // Resta: a entre 3 y maxSum, b entre 1 y a - 1 (el resultado nunca es 0 ni negativo).
                val a = random.nextInt(3, rules.maxSum + 1)
                SumQuestion(a, random.nextInt(1, a), minus = true)
            } else {
                val a = random.nextInt(1, rules.maxSum)
                SumQuestion(a, random.nextInt(1, rules.maxSum - a + 1))
            }
        } while (question == previous)
        return MathRound(question, optionsFor(question.answer, rules, random))
    }

    /** Respuesta correcta + distractores cercanos (±1, ±2…), distintos y no negativos, en orden aleatorio. */
    internal fun optionsFor(answer: Int, rules: MathRules, random: Random): List<Int> {
        val candidates = listOf(-1, 1, -2, 2, -3, 3, 4, 5)
            .map { answer + it }
            .filter { it >= 0 && it <= rules.maxSum + 3 }
            .shuffled(random)
        return (listOf(answer) + candidates.take(rules.options - 1)).shuffled(random)
    }
}
