package com.petpal.shared.domain

import com.petpal.protocol.PetPersonality

/**
 * Cómo se nota la personalidad en la app (sin IA): voz, movimiento en reposo, adorno y reacción.
 * Valores suaves a propósito (tabla de movimiento de Stitch, docs/design/personality/): la mascota
 * debe seguir entendiéndose bien, no marear y servir también a la hora de dormir.
 *
 * Unidades: las distancias van en unidades del lienzo de 200×200 de la mascota; los giros, en grados.
 */
data class PersonalityTraits(
    /** Multiplica el tono y la velocidad base del TTS (1.0 = voz por defecto). */
    val voice: VoiceStyle,
    val idle: IdleMotion,
    val overlay: PersonalityOverlay?,
    val reaction: Reaction,
) {
    companion object {
        /** Sin personalidad: igual que antes de existir las personalidades (rebote simple, sin adornos). */
        val DEFAULT = PersonalityTraits(
            VoiceStyle.NORMAL,
            IdleMotion(periodMillis = 3600, lift = 7f),
            overlay = null,
            reaction = Reaction(hop = 8f),
        )

        fun of(personality: PetPersonality?): PersonalityTraits = when (personality) {
            null -> DEFAULT
            // Rebote suave con estrellitas; al tocarlo, un saltito rápido.
            PetPersonality.PLAYFUL -> PersonalityTraits(
                VoiceStyle(pitch = 1.08f, rate = 1.1f),
                IdleMotion(periodMillis = 2400, lift = 6f, hops = true),
                PersonalityOverlay.SPARKLES, Reaction(hop = 10f),
            )
            // Ladea la cabeza con un «?»; al tocarlo, ladeo mayor y el «?» salta.
            PetPersonality.CURIOUS -> PersonalityTraits(
                VoiceStyle(pitch = 1.05f, rate = 1.02f),
                IdleMotion(periodMillis = 3200, tiltDegrees = 3f),
                PersonalityOverlay.QUESTION, Reaction(tiltDegrees = 6f),
            )
            // Respira despacio con una nube; al tocarlo, un halo cálido que se desvanece.
            PetPersonality.CALM -> PersonalityTraits(
                VoiceStyle(pitch = 0.94f, rate = 0.86f),
                IdleMotion(periodMillis = 4800, breathe = 0.02f),
                PersonalityOverlay.CLOUD, Reaction(halo = true),
            )
            // Se mece de lado con corazones; al tocarlo, dos corazones suben.
            PetPersonality.SWEET -> PersonalityTraits(
                VoiceStyle(pitch = 1.06f, rate = 0.94f),
                IdleMotion(periodMillis = 3600, swayX = 4.5f),
                PersonalityOverlay.HEARTS, Reaction(hop = 4f),
            )
            // Sube y baja firme con una estrella de brújula; al tocarlo, saca pecho (×1,05).
            PetPersonality.BRAVE -> PersonalityTraits(
                VoiceStyle(pitch = 0.92f, rate = 1.05f),
                IdleMotion(periodMillis = 3000, lift = 4.5f),
                PersonalityOverlay.COMPASS_STAR, Reaction(puff = 0.05f),
            )
            // Bamboleo divertido con confeti; al tocarlo, doble meneo.
            PetPersonality.FUNNY -> PersonalityTraits(
                VoiceStyle(pitch = 1.1f, rate = 1.06f),
                IdleMotion(periodMillis = 2800, tiltDegrees = 4f),
                PersonalityOverlay.CONFETTI, Reaction(wiggleDegrees = 6f),
            )
            // Flota lento con luna, estrellas y «z»; al tocarlo, la luna brilla.
            PetPersonality.DREAMY -> PersonalityTraits(
                VoiceStyle(pitch = 1.0f, rate = 0.9f),
                IdleMotion(periodMillis = 5000, lift = 7.5f),
                PersonalityOverlay.MOON, Reaction(halo = true),
            )
            // Balanceo con ritmo y notas; al tocarlo, estallido de notas y vaivén.
            PetPersonality.MUSICAL -> PersonalityTraits(
                VoiceStyle(pitch = 1.04f, rate = 1.0f),
                IdleMotion(periodMillis = 2600, tiltDegrees = 3f, lift = 4.5f, hops = true),
                PersonalityOverlay.NOTES, Reaction(wiggleDegrees = 4f),
            )
        }
    }
}

/**
 * Movimiento en reposo: un ciclo de [periodMillis] con estas amplitudes (0 = sin ese movimiento).
 * [hops] = el levantamiento son saltitos (dos por ciclo) en vez de un vaivén suave.
 */
data class IdleMotion(
    val periodMillis: Int,
    val lift: Float = 0f,
    val swayX: Float = 0f,
    val tiltDegrees: Float = 0f,
    /** Escala extra al «respirar» (0.02 = crece un 2 %). */
    val breathe: Float = 0f,
    val hops: Boolean = false,
)

/** Adorno pequeño que aparece de vez en cuando junto a la mascota (y queda fijo con «reducir movimiento»). */
enum class PersonalityOverlay { SPARKLES, QUESTION, CLOUD, HEARTS, COMPASS_STAR, CONFETTI, MOON, NOTES }

/**
 * Reacción breve al tocar la mascota o al empezar a responder: además, el adorno sube y se ilumina.
 * [puff] es escala extra (0.05 = 5 %); [halo] dibuja un halo cálido que se desvanece.
 */
data class Reaction(
    val hop: Float = 0f,
    val tiltDegrees: Float = 0f,
    val wiggleDegrees: Float = 0f,
    val puff: Float = 0f,
    val halo: Boolean = false,
) {
    companion object {
        const val DURATION_MILLIS = 700
    }
}
