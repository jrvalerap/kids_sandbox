package com.petpal.app.ui.games

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.petpal.app.ui.PetColors
import com.petpal.app.resources.Res
import com.petpal.app.resources.cell_description
import com.petpal.app.resources.cell_empty
import com.petpal.app.resources.game_exit
import com.petpal.app.resources.mark_o
import com.petpal.app.resources.mark_x
import com.petpal.app.resources.ttt_draw
import com.petpal.app.resources.ttt_pet_won
import com.petpal.app.resources.ttt_thinking
import com.petpal.app.resources.ttt_you_won
import com.petpal.app.resources.ttt_your_turn
import org.jetbrains.compose.resources.stringResource
import com.petpal.shared.domain.GameOutcome
import com.petpal.shared.games.tictactoe.Mark
import com.petpal.shared.games.tictactoe.TicTacToe
import com.petpal.shared.games.tictactoe.TicTacToeState
import kotlinx.coroutines.delay

/** Tres en raya: el niño juega con ❌ y la mascota con ⭕. La lógica vive en :shared (testeable). */
@Composable
fun TicTacToeGame(
    onFinished: (GameOutcome) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var board by remember { mutableStateOf(TicTacToeState()) }
    var reported by remember { mutableStateOf(false) }

    // Turno de la mascota, con una pequeña pausa para que parezca que "piensa".
    LaunchedEffect(board) {
        if (!board.isOver && board.turn == Mark.O) {
            delay(650)
            TicTacToe.petMove(board)?.let { move -> TicTacToe.play(board, move)?.let { board = it } }
        }
    }
    LaunchedEffect(board.isOver) {
        if (board.isOver && !reported) {
            reported = true
            delay(900)
            onFinished(
                when (board.winner) {
                    Mark.X -> GameOutcome.USER_WON
                    Mark.O -> GameOutcome.PET_WON
                    null -> GameOutcome.DRAW
                },
            )
        }
    }

    Column(modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = when {
                board.winner == Mark.X -> stringResource(Res.string.ttt_you_won)
                board.winner == Mark.O -> stringResource(Res.string.ttt_pet_won)
                board.isDraw -> stringResource(Res.string.ttt_draw)
                board.turn == Mark.X -> stringResource(Res.string.ttt_your_turn)
                else -> stringResource(Res.string.ttt_thinking)
            },
            fontSize = 22.sp, fontWeight = FontWeight.Bold, color = PetColors.Ink,
        )
        Column(
            Modifier.fillMaxWidth(0.9f).aspectRatio(1f).background(PetColors.Soft, RoundedCornerShape(24.dp)).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (row in 0..2) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (col in 0..2) {
                        val index = row * 3 + col
                        val mark = board.cells[index]
                        val cellLabel = stringResource(
                            Res.string.cell_description, index + 1,
                            stringResource(when (mark) { Mark.X -> Res.string.mark_x; Mark.O -> Res.string.mark_o; null -> Res.string.cell_empty }),
                        )
                        val highlighted = board.winningLine?.contains(index) == true
                        val canPlay = mark == null && board.turn == Mark.X && !board.isOver
                        Box(
                            Modifier.weight(1f).aspectRatio(1f)
                                .background(if (highlighted) PetColors.Accent.copy(alpha = 0.3f) else PetColors.Bubble, RoundedCornerShape(16.dp))
                                .clickable(enabled = canPlay) { TicTacToe.play(board, index)?.let { board = it } }
                                .semantics { contentDescription = cellLabel },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = when (mark) { Mark.X -> "❌"; Mark.O -> "⭕"; null -> "" },
                                fontSize = 40.sp,
                            )
                        }
                    }
                }
            }
        }
        // Al terminar, la partida se cierra sola y la mascota comenta el resultado (y puede proponer revancha).
        OutlinedButton(onClick = {
            if (!board.isOver) onFinished(GameOutcome.ABANDONED) else onClose()
        }) { Text(stringResource(Res.string.game_exit)) }
    }
}
