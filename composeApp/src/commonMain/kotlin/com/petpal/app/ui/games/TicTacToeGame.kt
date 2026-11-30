package com.petpal.app.ui.games

import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.unit.dp
import com.petpal.app.resources.Res
import com.petpal.app.resources.cell_description
import com.petpal.app.resources.cell_empty
import com.petpal.app.resources.game_exit
import com.petpal.app.resources.mark_o
import com.petpal.app.resources.mark_x
import com.petpal.app.resources.ttt_back_to_pet
import com.petpal.app.resources.ttt_draw
import com.petpal.app.resources.ttt_pet_turn
import com.petpal.app.resources.ttt_pet_won
import com.petpal.app.resources.ttt_play_again
import com.petpal.app.resources.ttt_you_won
import com.petpal.app.resources.ttt_your_turn
import com.petpal.app.resources.vaq_you
import com.petpal.app.ui.PetAvatar
import com.petpal.app.ui.PetColors
import com.petpal.app.ui.skins.SkinGraphics
import com.petpal.protocol.Emotion
import com.petpal.shared.domain.GameOutcome
import com.petpal.shared.domain.PetPhase
import com.petpal.shared.games.tictactoe.Mark
import com.petpal.shared.games.tictactoe.TicTacToe
import com.petpal.shared.games.tictactoe.TicTacToeState
import com.petpal.shared.skins.PetSkin
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/**
 * Tres en raya: el niño juega con X (cobalto) y la mascota con O (terracota): forma y color
 * distintos. La lógica vive en :shared (testeable). Al terminar, la línea ganadora queda resaltada
 * y se espera a que el niño elija «Jugar otra vez» o «Volver con Pipo» (entonces Pipo comenta).
 */
@Composable
fun TicTacToeGame(
    skin: PetSkin?,
    phase: PetPhase,
    onFinished: (GameOutcome) -> Unit,
    modifier: Modifier = Modifier,
) {
    var matchKey by remember { mutableIntStateOf(0) }
    var board by remember(matchKey) { mutableStateOf(TicTacToeState()) }
    val c = PetColors
    val petName = skin?.name?.forLocale(Locale.current.toLanguageTag()) ?: "🐾"

    // Turno de la mascota, con una pequeña pausa para que parezca que "piensa".
    LaunchedEffect(board) {
        if (!board.isOver && board.turn == Mark.O) {
            delay(650)
            TicTacToe.petMove(board)?.let { move -> TicTacToe.play(board, move)?.let { board = it } }
        }
    }

    val outcome = when {
        !board.isOver -> null
        board.winner == Mark.X -> GameOutcome.USER_WON
        board.winner == Mark.O -> GameOutcome.PET_WON
        else -> GameOutcome.DRAW
    }
    val emotion = when (outcome) {
        GameOutcome.USER_WON -> Emotion.HAPPY // buen perdedor: celebra con el niño
        GameOutcome.PET_WON -> Emotion.EXCITED
        GameOutcome.DRAW -> Emotion.SURPRISED
        else -> if (board.turn == Mark.O) Emotion.CURIOUS else Emotion.HAPPY
    }
    val message = when (outcome) {
        GameOutcome.USER_WON -> stringResource(Res.string.ttt_you_won)
        GameOutcome.PET_WON -> stringResource(Res.string.ttt_pet_won)
        GameOutcome.DRAW -> stringResource(Res.string.ttt_draw)
        else -> if (board.turn == Mark.X) stringResource(Res.string.ttt_your_turn) else stringResource(Res.string.ttt_pet_turn, petName)
    }
    val headerColor = when (outcome) {
        GameOutcome.USER_WON -> c.successContainer
        GameOutcome.PET_WON, GameOutcome.DRAW -> c.tertiaryContainer
        else -> c.surface
    }

    Column(
        modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Cabecera: salir + Pipo con el mensaje del turno o del resultado.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (outcome == null) {
                OutlinedButton(
                    onClick = { onFinished(GameOutcome.ABANDONED) },
                    modifier = Modifier.heightIn(min = 48.dp),
                    border = BorderStroke(1.5.dp, c.outline),
                ) { Text("← " + stringResource(Res.string.game_exit), color = c.ink, style = MaterialTheme.typography.labelMedium) }
            }
        }
        Row(
            Modifier.fillMaxWidth()
                .background(headerColor, RoundedCornerShape(24.dp))
                .border(1.5.dp, c.outline.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
                .padding(10.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (skin != null) {
                val graphics = remember(skin.id) { SkinGraphics(skin) }
                PetAvatar(graphics, phase, emotion, Modifier.size(84.dp), description = petName)
            }
            Text(
                message, style = MaterialTheme.typography.titleLarge, color = c.ink,
                modifier = Modifier.padding(start = 8.dp).weight(1f),
            )
        }

        Spacer(Modifier.weight(0.2f))

        Column(
            Modifier.fillMaxWidth().widthIn(max = 420.dp).aspectRatio(1f)
                .background(c.surfaceLow, RoundedCornerShape(28.dp)).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            for (row in 0..2) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (col in 0..2) {
                        val index = row * 3 + col
                        Cell(
                            mark = board.cells[index],
                            index = index,
                            highlighted = board.winningLine?.contains(index) == true,
                            // Al ganar alguien, se apaga todo menos la línea ganadora (en empate no se apaga nada).
                            dimmed = board.winningLine?.contains(index) == false,
                            canPlay = board.cells[index] == null && board.turn == Mark.X && !board.isOver,
                            onPlay = { TicTacToe.play(board, index)?.let { board = it } },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
            }
        }

        // Leyenda: quién es quién (forma + color + texto).
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Legend(Mark.X, stringResource(Res.string.vaq_you))
            Legend(Mark.O, petName)
        }

        Spacer(Modifier.weight(0.3f))

        if (outcome != null) {
            Button(
                onClick = { matchKey++ },
                modifier = Modifier.fillMaxWidth().height(64.dp),
                shape = RoundedCornerShape(32.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.primary, contentColor = c.onPrimary),
            ) { Text("↻  " + stringResource(Res.string.ttt_play_again), style = MaterialTheme.typography.labelLarge) }
            OutlinedButton(
                onClick = { onFinished(outcome) },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(28.dp),
                border = BorderStroke(1.5.dp, c.outline),
            ) { Text(stringResource(Res.string.ttt_back_to_pet, petName), color = c.ink, style = MaterialTheme.typography.labelLarge) }
        }
    }
}

@Composable
private fun Cell(
    mark: Mark?,
    index: Int,
    highlighted: Boolean,
    dimmed: Boolean,
    canPlay: Boolean,
    onPlay: () -> Unit,
    modifier: Modifier,
) {
    val c = PetColors
    val label = stringResource(
        Res.string.cell_description, index + 1,
        stringResource(when (mark) { Mark.X -> Res.string.mark_x; Mark.O -> Res.string.mark_o; null -> Res.string.cell_empty }),
    )
    val (fill, stroke) = when {
        highlighted -> c.successContainer to c.success
        mark == Mark.X -> c.playerXContainer to c.playerX
        mark == Mark.O -> c.playerOContainer to c.playerO
        else -> c.surface to c.outline.copy(alpha = 0.4f)
    }
    // Pequeño «pop» al aparecer la ficha (y al ganar).
    val pop = remember { Animatable(1f) }
    LaunchedEffect(mark, highlighted) {
        if (mark != null) {
            pop.snapTo(0.6f)
            pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
        }
    }
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier
            .background(fill.copy(alpha = if (dimmed) 0.5f else 1f), shape)
            .border(if (mark != null || highlighted) 2.dp else 1.dp, stroke.copy(alpha = if (dimmed) 0.4f else 1f), shape)
            .clip(shape) // sin esto, el resaltado de foco/pulsación sale cuadrado por detrás de las esquinas
            .clickable(enabled = canPlay, role = Role.Button, onClick = onPlay)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (mark != null) {
            val color = when {
                highlighted -> c.success
                mark == Mark.X -> c.playerX
                else -> c.playerO
            }
            MarkGlyph(mark, color.copy(alpha = if (dimmed) 0.55f else 1f), Modifier.fillMaxSize(0.55f).scale(pop.value))
        }
    }
}

/** X y O dibujadas (no emoji): trazo grueso y redondeado. */
@Composable
private fun MarkGlyph(mark: Mark, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.minDimension * 0.16f
        val stroke = Stroke(width = w, cap = StrokeCap.Round)
        val pad = w / 2
        when (mark) {
            Mark.X -> {
                drawLine(color, Offset(pad, pad), Offset(size.width - pad, size.height - pad), w, StrokeCap.Round)
                drawLine(color, Offset(size.width - pad, pad), Offset(pad, size.height - pad), w, StrokeCap.Round)
            }
            Mark.O -> drawCircle(color, radius = size.minDimension / 2 - pad, style = stroke)
        }
    }
}

@Composable
private fun Legend(mark: Mark, name: String) {
    val c = PetColors
    val (fill, color) = if (mark == Mark.X) c.playerXContainer to c.playerX else c.playerOContainer to c.playerO
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp).background(fill, RoundedCornerShape(8.dp)).border(1.5.dp, color, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
            MarkGlyph(mark, color, Modifier.size(14.dp))
        }
        Text(name, style = MaterialTheme.typography.labelMedium, color = c.ink, modifier = Modifier.padding(start = 6.dp))
    }
}
