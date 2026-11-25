package com.example.chessanalysis.data

import com.example.chessanalysis.engine.PuzzleSession
import com.example.chessanalysis.ui.ChessBoardView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PuzzleSeedValidityTest {
    @Test
    fun `every bundled puzzle is legal, complete and reaches its announced mate`() {
        val context = RuntimeEnvironment.getApplication()
        val puzzles = PuzzleManager(context).loadSeedPuzzles()
        assertEquals(264, puzzles.size)
        assertEquals(264, puzzles.map { it.id }.toSet().size)
        val problems = ArrayList<String>()
        for (p in puzzles) {
            if (!PuzzleSession.isPlayable(p)) { problems += "${p.id}: not playable"; continue }
            val session = PuzzleSession(p)
            val board = ChessBoardView(context).apply { setFen(p.fen) }
            for ((i, uci) in p.solutionUci.withIndex()) {
                val fr = 8 - (uci[1] - '0'); val fc = uci[0] - 'a'
                val tr = 8 - (uci[3] - '0'); val tc = uci[2] - 'a'
                val piece = board.board[fr][fc]
                val userToMove = i % 2 == 1
                if (piece == null || piece.isWhite != (board.sideToMove == 'w')) problems += "${p.id}: wrong piece at $uci"
                else if (userToMove != (piece.isWhite == session.userIsWhite)) problems += "${p.id}: wrong side at $uci"
                else if ((tr to tc) !in board.generateLegalMoves(fr, fc)) problems += "${p.id}: illegal $uci"
                board.makeMove(fr, fc, tr, tc, uci.getOrNull(4)?.uppercaseChar())
            }
            val mateGoal = session.goal == PuzzleSession.Goal.MATE_IN_N || session.goal == PuzzleSession.Goal.MATE
            if (mateGoal && !board.isCheckmate()) problems += "${p.id}: no mate at the end"
            session.mateIn?.let { if (it != session.userMoveCount) problems += "${p.id}: mateIn$it has ${session.userMoveCount} moves" }
            if (!mateGoal && session.goal == PuzzleSession.Goal.BEST_MOVE) println("no explicit goal: ${p.id} ${p.themes}")
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
}