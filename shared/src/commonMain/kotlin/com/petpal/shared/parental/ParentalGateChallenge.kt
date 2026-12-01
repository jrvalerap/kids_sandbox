package com.petpal.shared.parental

import kotlin.random.Random

/**
 * Pregunta de la puerta parental (PC-01): «¿Cuánto es [a] por [b] más [c]?», con los números
 * escritos en palabras en la UI. Multiplicar y sumar con números en palabras es una tarea de
 * adulto para niños de 4 a 9 años, y un lector de pantalla la lee bien (alternativa accesible).
 */
data class GateQuestion(val a: Int, val b: Int, val c: Int) {
    val answer: Int get() = a * b + c
}

/** Estado de un intento de pasar la puerta. */
data class GateState(
    val question: GateQuestion,
    val attemptsLeft: Int = ParentalGateChallenge.MAX_ATTEMPTS,
    /** La última respuesta fue incorrecta (la UI lo dice con texto, no solo con color). */
    val lastWrong: Boolean = false,
)

sealed interface GateResult {
    data object Passed : GateResult
    data class Retry(val state: GateState) : GateResult
}

/** Lógica pura de la puerta parental (con [Random] inyectado para los tests). */
object ParentalGateChallenge {
    /** Intentos por pregunta; después se cambia de pregunta (adivinar al azar no sirve). */
    const val MAX_ATTEMPTS = 3

    /** Factores 3..9 (evita los triviales 1 y 2) y sumando 1..9: respuestas de 10 a 90. */
    fun generate(random: Random): GateQuestion =
        GateQuestion(a = random.nextInt(3, 10), b = random.nextInt(3, 10), c = random.nextInt(1, 10))

    fun start(random: Random): GateState = GateState(generate(random))

    /** Solo cifras (sin signos ni espacios intermedios); acepta espacios a los lados. */
    fun isCorrect(question: GateQuestion, input: String): Boolean {
        val clean = input.trim()
        if (clean.isEmpty() || clean.length > 3 || !clean.all { it in '0'..'9' }) return false
        return clean.toInt() == question.answer
    }

    fun submit(state: GateState, input: String, random: Random): GateResult {
        if (isCorrect(state.question, input)) return GateResult.Passed
        val left = state.attemptsLeft - 1
        val next = if (left > 0) state.copy(attemptsLeft = left, lastWrong = true) else GateState(newQuestion(state.question, random), lastWrong = true)
        return GateResult.Retry(next)
    }

    /** Otra pregunta distinta de [previous] (botón «Otra pregunta» o tras agotar los intentos). */
    fun newQuestion(previous: GateQuestion, random: Random): GateQuestion {
        repeat(10) { generate(random).let { if (it != previous) return it } }
        return generate(random)
    }
}
