package com.petpal.shared.domain

import com.petpal.protocol.PetPersonality

/**
 * Cómo se nota la personalidad en la app (sin IA): voz y movimiento en reposo.
 * Valores suaves a propósito: la mascota debe seguir entendiéndose bien y no marear.
 *
 * - [voice]: multiplica el tono y la velocidad base del TTS (1.0 = voz por defecto).
 * - [idleBobMillis]: duración de medio rebote en reposo (más corto = más inquieto).
 * - [idleBobHeight]: altura del rebote en unidades del lienzo de 200×200 (antes, fijo en 7).
 * - [idleSway]: balanceo lateral en reposo, en grados (0 = quieto).
 */
data class PersonalityTraits(
    val voice: VoiceStyle,
    val idleBobMillis: Int,
    val idleBobHeight: Float,
    val idleSway: Float,
) {
    companion object {
        /** Sin personalidad: igual que antes de existir las personalidades. */
        val DEFAULT = PersonalityTraits(VoiceStyle.NORMAL, idleBobMillis = 1800, idleBobHeight = 7f, idleSway = 0f)

        fun of(personality: PetPersonality?): PersonalityTraits = when (personality) {
            null -> DEFAULT
            PetPersonality.PLAYFUL -> PersonalityTraits(VoiceStyle(pitch = 1.08f, rate = 1.1f), 1100, 11f, 0f)
            PetPersonality.CURIOUS -> PersonalityTraits(VoiceStyle(pitch = 1.05f, rate = 1.02f), 1600, 7f, 3f)
            PetPersonality.CALM -> PersonalityTraits(VoiceStyle(pitch = 0.94f, rate = 0.86f), 2600, 4f, 0f)
            PetPersonality.SWEET -> PersonalityTraits(VoiceStyle(pitch = 1.06f, rate = 0.94f), 2000, 6f, 2f)
            PetPersonality.BRAVE -> PersonalityTraits(VoiceStyle(pitch = 0.92f, rate = 1.05f), 1500, 8f, 0f)
            PetPersonality.FUNNY -> PersonalityTraits(VoiceStyle(pitch = 1.1f, rate = 1.06f), 1300, 8f, 5f)
            PetPersonality.DREAMY -> PersonalityTraits(VoiceStyle(pitch = 1.0f, rate = 0.9f), 2800, 9f, 2f)
            PetPersonality.MUSICAL -> PersonalityTraits(VoiceStyle(pitch = 1.04f, rate = 1.0f), 1400, 7f, 4f)
        }
    }
}
