package com.petpal.app.ui.games.arcade

import androidx.compose.runtime.Composable
import com.petpal.protocol.GameId
import com.petpal.shared.domain.GameOutcome
import com.petpal.shared.domain.GameSound
import com.petpal.shared.domain.PetPhase
import com.petpal.shared.domain.VoiceStyle
import com.petpal.shared.skins.PetSkin

/**
 * Punto de entrada de los minijuegos visuales: un único `when` aquí para que [com.petpal.app.ui.PetApp]
 * solo tenga una rama para todos (menos conflictos al añadir juegos en paralelo).
 * [familyId] es la familia de la mascota activa (decide qué se caza).
 */
@Composable
fun ArcadeGame(
    game: GameId,
    skin: PetSkin?,
    familyId: String?,
    phase: PetPhase,
    say: suspend (String, VoiceStyle) -> Unit,
    playSound: (GameSound) -> Unit,
    onFinished: (GameOutcome, Int?) -> Unit,
) {
    when (game) {
        GameId.BALLOONS -> BalloonGame(skin, phase, say, playSound, onFinished)
        GameId.MATH_BALLOONS -> MathGame(skin, phase, say, playSound, onFinished)
        GameId.CRITTER_HUNT -> HuntGame(skin, familyId, phase, say, playSound, onFinished)
        else -> Unit
    }
}
