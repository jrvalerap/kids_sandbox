package com.petpal.app.ui.games.arcade

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.petpal.app.resources.Res
import com.petpal.app.resources.arcade_level_easy
import com.petpal.app.resources.arcade_level_easy_hint
import com.petpal.app.resources.arcade_level_hard
import com.petpal.app.resources.arcade_level_hard_hint
import com.petpal.app.resources.arcade_level_normal
import com.petpal.app.resources.arcade_level_normal_hint
import com.petpal.app.resources.arcade_level_question
import com.petpal.app.resources.balloons_title
import com.petpal.app.resources.hunt_title
import com.petpal.app.resources.math_title
import com.petpal.app.ui.PetColors
import com.petpal.protocol.Emotion
import com.petpal.protocol.GameId
import com.petpal.shared.domain.GameOutcome
import com.petpal.shared.domain.GameSound
import com.petpal.shared.domain.PetPhase
import com.petpal.shared.domain.VoiceStyle
import com.petpal.shared.games.arcade.ArcadeLevel
import com.petpal.shared.skins.PetSkin
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Punto de entrada de los minijuegos visuales: un único `when` aquí para que [com.petpal.app.ui.PetApp]
 * solo tenga una rama para todos (menos conflictos al añadir juegos en paralelo).
 * Antes de jugar, el niño elige nivel ([ArcadeLevel]); «Jugar otra vez» repite el mismo nivel y
 * «Cambiar nivel» vuelve a esta pantalla. [familyId] es la familia de la mascota activa (decide qué se caza).
 */
@Composable
fun ArcadeGame(
    game: GameId,
    skin: PetSkin?,
    familyId: String?,
    phase: PetPhase,
    say: suspend (String, VoiceStyle) -> Unit,
    playSound: (GameSound) -> Unit,
    onFinished: (GameOutcome, Int?, ArcadeLevel?) -> Unit,
) {
    // Se guarda el nombre (String) para sobrevivir a giros de pantalla en cualquier plataforma.
    var levelName by rememberSaveable(game) { mutableStateOf<String?>(null) }
    val level = ArcadeLevel.fromName(levelName)
    val title = stringResource(titleOf(game))
    if (level == null) {
        LevelPicker(
            title = title,
            skin = skin,
            phase = phase,
            say = say,
            onPick = { levelName = it.name },
            onExit = { onFinished(GameOutcome.ABANDONED, null, null) },
        )
        return
    }
    val finished: (GameOutcome, Int?) -> Unit = { outcome, score -> onFinished(outcome, score, level) }
    val changeLevel = { levelName = null }
    when (game) {
        GameId.BALLOONS -> BalloonGame(skin, level, phase, say, playSound, finished, changeLevel)
        GameId.MATH_BALLOONS -> MathGame(skin, level, phase, say, playSound, finished, changeLevel)
        GameId.CRITTER_HUNT -> HuntGame(skin, familyId, level, phase, say, playSound, finished, changeLevel)
        else -> Unit
    }
}

private fun titleOf(game: GameId): StringResource = when (game) {
    GameId.MATH_BALLOONS -> Res.string.math_title
    GameId.CRITTER_HUNT -> Res.string.hunt_title
    else -> Res.string.balloons_title
}

/** Texto corto del nivel (chip de la cabecera, botones). */
@Composable
fun levelLabel(level: ArcadeLevel): String = stringResource(
    when (level) {
        ArcadeLevel.EASY -> Res.string.arcade_level_easy
        ArcadeLevel.NORMAL -> Res.string.arcade_level_normal
        ArcadeLevel.HARD -> Res.string.arcade_level_hard
    },
)

/** Estrellas del nivel: la dificultad se ve sin leer (y nunca solo por color). */
fun levelStars(level: ArcadeLevel): String = "⭐".repeat(level.ordinal + 1)

/** Pantalla de elección de nivel: la mascota pregunta y hay tres botones grandes. */
@Composable
private fun LevelPicker(
    title: String,
    skin: PetSkin?,
    phase: PetPhase,
    say: suspend (String, VoiceStyle) -> Unit,
    onPick: (ArcadeLevel) -> Unit,
    onExit: () -> Unit,
) {
    val c = PetColors
    val question = stringResource(Res.string.arcade_level_question)
    val currentSay by rememberUpdatedState(say)
    LaunchedEffect(Unit) { currentSay(question, VoiceStyle.NORMAL) }
    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ArcadeHud(
            title = title,
            skin = skin,
            phase = phase,
            emotion = Emotion.CURIOUS,
            message = question,
            chip = null,
            onExit = onExit,
            timeLeft = null,
        )
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            LevelButton(ArcadeLevel.EASY, Res.string.arcade_level_easy_hint, c.successContainer, c.success, c.onSuccessContainer, onPick)
            LevelButton(ArcadeLevel.NORMAL, Res.string.arcade_level_normal_hint, c.tertiaryContainer, c.tertiary, c.onTertiaryContainer, onPick)
            LevelButton(ArcadeLevel.HARD, Res.string.arcade_level_hard_hint, c.secondaryContainer, c.secondary, c.onSecondaryContainer, onPick)
        }
    }
}

@Composable
private fun LevelButton(
    level: ArcadeLevel,
    hint: StringResource,
    fill: Color,
    stroke: Color,
    ink: Color,
    onPick: (ArcadeLevel) -> Unit,
) {
    Surface(
        onClick = { onPick(level) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp),
        shape = RoundedCornerShape(28.dp),
        color = fill,
        border = BorderStroke(2.dp, stroke),
    ) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(levelLabel(level), style = MaterialTheme.typography.headlineSmall, color = ink)
                Text(stringResource(hint), style = MaterialTheme.typography.bodyMedium, color = ink)
            }
            Spacer(Modifier.padding(start = 8.dp))
            Text(levelStars(level), style = MaterialTheme.typography.titleLarge)
        }
    }
}
