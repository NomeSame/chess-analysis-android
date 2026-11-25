package com.example.chessanalysis

import android.os.SystemClock
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chessanalysis.data.PuzzleManager
import com.example.chessanalysis.ui.ChessBoardView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PuzzlePlayDeviceTest {
    @Test fun userStartsAndTheOpponentRepliesAfterACorrectMove() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            fun play(uci: String) = scenario.onActivity { a ->
                val board = a.findViewById<ChessBoardView>(R.id.chessBoard)
                val fr = 8 - (uci[1] - '0'); val fc = uci[0] - 'a'
                board.legalMoves = board.generateLegalMoves(fr, fc)
                a.gamePlayController.tryMove(fr, fc, 8 - (uci[3] - '0'), uci[2] - 'a')
            }
            lateinit var moves: List<String>
            scenario.onActivity { a ->
                val puzzle = PuzzleManager(a).loadSeedPuzzles().first {
                    it.solutionUci.size == 4 && it.solutionUci.all { m -> m.length == 4 }
                }
                moves = puzzle.solutionUci
                a.puzzleController.enterPuzzleMode(puzzle)
                val s = a.puzzleController.activeSession!!
                val board = a.findViewById<ChessBoardView>(R.id.chessBoard)
                assertEquals(s.userIsWhite, board.sideToMove == 'w')
                assertEquals(!s.userIsWhite, board.flipBoard)
                assertTrue(a.findViewById<View>(R.id.tvPuzzleGoal).isShown)
                assertTrue(a.findViewById<View>(R.id.tvPuzzleFeedback).isShown)
            }
            play(moves[1])
            SystemClock.sleep(1500)
            scenario.onActivity { a ->
                val s = a.puzzleController.activeSession!!
                val board = a.findViewById<ChessBoardView>(R.id.chessBoard)
                assertEquals(3, s.index)
                assertFalse(s.failed)
                assertEquals(s.userIsWhite, board.sideToMove == 'w')
                assertEquals(Pair(8 - (moves[2][3] - '0'), moves[2][2] - 'a'), board.lastMoveTo)
                assertTrue(board.interactionEnabled)

                val before = board.getFen()
                val wrong = (0..7).flatMap { r -> (0..7).map { c -> r to c } }
                    .filter { (r, c) -> board.board[r][c]?.isWhite == s.userIsWhite }
                    .flatMap { (r, c) -> board.generateLegalMoves(r, c).map { listOf(r, c, it.first, it.second) } }
                    .first { (r, c, tr, tc) ->
                        val uci = "${'a' + c}${8 - r}${'a' + tc}${8 - tr}"
                        val probe = ChessBoardView(a).apply { setFen(before); makeMove(r, c, tr, tc) }
                        uci != moves[3] && board.board[r][c]?.type != 'P' && !probe.isCheckmate()
                    }
                board.legalMoves = board.generateLegalMoves(wrong[0], wrong[1])
                a.gamePlayController.tryMove(wrong[0], wrong[1], wrong[2], wrong[3])
                assertTrue(s.failed)
                assertEquals(before, board.getFen())
            }
        }
    }
}