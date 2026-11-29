package com.example.chessanalysis.engine

import com.example.chessanalysis.data.Puzzle

/**
 * Progress through one Lichess puzzle. `solutionUci[0]` is the opponent's move leading to the puzzle
 * position; from index 1 on the user and the opponent alternate, starting with the user.
 */
class PuzzleSession(val puzzle: Puzzle) {
    enum class Goal { MATE_IN_N, MATE, DECISIVE, ADVANTAGE, EQUALITY, BEST_MOVE }

    sealed class Result {
        object Wrong : Result()
        object Solved : Result()
        data class Continue(val reply: String) : Result()
    }

    /** Number of solution moves already on the board (including the opponent's first move). */
    var index = 1
        private set
    var failed = false
        private set

    val userIsWhite: Boolean = puzzle.fen.split(" ").getOrNull(1) == "b"
    val userMoveCount: Int get() = puzzle.solutionUci.size / 2
    val currentUserMove: Int get() = ((index + 1) / 2).coerceAtMost(userMoveCount)
    val expected: String? get() = puzzle.solutionUci.getOrNull(index)

    val goal: Goal get() = when {
        mateIn != null -> Goal.MATE_IN_N
        puzzle.themes.any { it == "mate" || it.endsWith("Mate") } -> Goal.MATE
        "crushing" in puzzle.themes -> Goal.DECISIVE
        "advantage" in puzzle.themes -> Goal.ADVANTAGE
        "equality" in puzzle.themes -> Goal.EQUALITY
        else -> Goal.BEST_MOVE
    }
    val mateIn: Int? get() = puzzle.themes.firstNotNullOfOrNull { it.removePrefix("mateIn").toIntOrNull() }

    /** [givesMate]: any checkmate solves the puzzle, even when the recorded line mates differently. */
    fun submit(uci: String, givesMate: Boolean): Result {
        val solution = expected ?: return Result.Wrong
        if (uci != solution && !givesMate) {
            failed = true
            return Result.Wrong
        }
        index++
        val reply = puzzle.solutionUci.getOrNull(index)
        if (givesMate || reply == null) return Result.Solved
        index++
        return Result.Continue(reply)
    }

    fun markFailed() { failed = true }

    companion object {
        /** A playable puzzle has the opponent's move and at least one user move, ending with the user. */
        fun isPlayable(puzzle: Puzzle): Boolean =
            puzzle.solutionUci.size >= 2 && puzzle.solutionUci.size % 2 == 0 &&
                com.example.chessanalysis.model.FenValidation.isEngineSafe(puzzle.fen) &&
                puzzle.solutionUci.all { Regex("[a-h][1-8][a-h][1-8][qrbn]?").matches(it) && it.take(2) != it.substring(2, 4) }
    }
}
