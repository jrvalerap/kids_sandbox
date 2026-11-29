package com.petpal.shared

import com.petpal.shared.games.tictactoe.Mark
import com.petpal.shared.games.tictactoe.TicTacToe
import com.petpal.shared.games.tictactoe.TicTacToeState
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TicTacToeTest {
    private fun board(s: String) = TicTacToeState(
        cells = s.map { when (it) { 'X' -> Mark.X; 'O' -> Mark.O; else -> null } },
        turn = if (s.count { it == 'X' } > s.count { it == 'O' }) Mark.O else Mark.X,
    )

    @Test fun rejectsOccupiedCell() {
        val s = TicTacToe.play(TicTacToeState(), 0)!!
        assertNull(TicTacToe.play(s, 0))
    }

    @Test fun detectsWinner() {
        val s = board("XXX OO   ")
        assertEquals(Mark.X, s.winner)
        assertTrue(s.isOver)
    }

    @Test fun petTakesWinningMove() {
        assertEquals(3, TicTacToe.petMove(board("X X OO X "), Random(1))) // O en 4 y 5 -> gana en 3
    }

    @Test fun petBlocksWhenBlockChanceIsOne() {
        assertEquals(2, TicTacToe.petMove(board("XX  O    "), Random(1), blockChance = 1.0))
    }
}
