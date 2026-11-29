package com.petpal.shared.games.tictactoe

import kotlin.random.Random

enum class Mark { X, O }

/** Estado inmutable del tres en raya. El usuario juega con X y la mascota con O. */
data class TicTacToeState(
    val cells: List<Mark?> = List(9) { null },
    val turn: Mark = Mark.X,
) {
    val winner: Mark? get() = LINES.firstNotNullOfOrNull { (a, b, c) ->
        cells[a]?.takeIf { it == cells[b] && it == cells[c] }
    }
    val winningLine: List<Int>? get() = LINES.firstOrNull { (a, b, c) ->
        cells[a] != null && cells[a] == cells[b] && cells[a] == cells[c]
    }
    val isDraw: Boolean get() = winner == null && cells.all { it != null }
    val isOver: Boolean get() = winner != null || isDraw

    companion object {
        val LINES = listOf(
            listOf(0, 1, 2), listOf(3, 4, 5), listOf(6, 7, 8),
            listOf(0, 3, 6), listOf(1, 4, 7), listOf(2, 5, 8),
            listOf(0, 4, 8), listOf(2, 4, 6),
        )
    }
}

object TicTacToe {
    /** Aplica una jugada; devuelve null si no es válida. */
    fun play(state: TicTacToeState, index: Int): TicTacToeState? {
        if (state.isOver || index !in 0..8 || state.cells[index] != null) return null
        val cells = state.cells.toMutableList().also { it[index] = state.turn }
        return TicTacToeState(cells, if (state.turn == Mark.X) Mark.O else Mark.X)
    }

    /**
     * Jugada de la mascota. Gana si puede; bloquea solo con probabilidad [blockChance]
     * para que sea ganable (pensado para jugar con niños, no para ser imbatible).
     */
    fun petMove(state: TicTacToeState, random: Random = Random, blockChance: Double = 0.7): Int? {
        val free = state.cells.indices.filter { state.cells[it] == null }
        if (free.isEmpty() || state.isOver) return null
        val me = state.turn
        val rival = if (me == Mark.X) Mark.O else Mark.X
        completing(state, me)?.let { return it }
        if (random.nextDouble() < blockChance) completing(state, rival)?.let { return it }
        if (4 in free) return 4
        return free.random(random)
    }

    private fun completing(state: TicTacToeState, mark: Mark): Int? =
        TicTacToeState.LINES.firstNotNullOfOrNull { line ->
            val marks = line.map { state.cells[it] }
            if (marks.count { it == mark } == 2 && marks.count { it == null } == 1) line[marks.indexOf(null)] else null
        }
}
