package com.example.chessanalysis.engine

import com.example.chessanalysis.data.Puzzle
import com.example.chessanalysis.engine.PuzzleSession.Result
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PuzzleSessionTest {
    private fun puzzle(side: String = "w", moves: String = "a1a2 b1b2 c1c2 d1d2", themes: String = "short") =
        Puzzle("x", "4k3/8/8/8/8/8/8/4K3 $side - - 0 1", moves.split(" "), 1000, themes.split(" "))

    @Test
    fun `the user plays the side that did not make the first move`() {
        assertFalse(PuzzleSession(puzzle("w")).userIsWhite)
        assertTrue(PuzzleSession(puzzle("b")).userIsWhite)
        assertEquals("b1b2", PuzzleSession(puzzle()).expected)
    }

    @Test
    fun `correct moves get the planned reply until solved`() {
        val s = PuzzleSession(puzzle())
        assertEquals(1, s.currentUserMove)
        assertEquals(Result.Continue("c1c2"), s.submit("b1b2", false))
        assertEquals(2, s.currentUserMove)
        assertEquals("d1d2", s.expected)
        assertEquals(Result.Solved, s.submit("d1d2", false))
        assertFalse(s.failed)
    }

    @Test
    fun `a wrong move fails the puzzle without advancing`() {
        val s = PuzzleSession(puzzle())
        assertEquals(Result.Wrong, s.submit("h1h2", false))
        assertTrue(s.failed)
        assertEquals("b1b2", s.expected)
        s.submit("b1b2", false)
        assertEquals(Result.Solved, s.submit("d1d2", false))
        assertTrue(s.failed)
    }

    @Test
    fun `another checkmate also solves`() {
        assertEquals(Result.Solved, PuzzleSession(puzzle()).submit("h1h2", true))
    }

    @Test
    fun `promotion piece must match`() {
        val s = PuzzleSession(puzzle(moves = "a1a2 b7b8n"))
        assertEquals(Result.Wrong, s.submit("b7b8q", false))
        assertEquals(Result.Solved, s.submit("b7b8n", false))
    }

    @Test
    fun `goal follows the themes`() {
        fun goal(t: String) = PuzzleSession(puzzle(themes = t)).goal
        assertEquals(PuzzleSession.Goal.MATE_IN_N, goal("mate mateIn2"))
        assertEquals(2, PuzzleSession(puzzle(themes = "mate mateIn2")).mateIn)
        assertEquals(PuzzleSession.Goal.MATE, goal("backRankMate"))
        assertEquals(PuzzleSession.Goal.DECISIVE, goal("crushing fork"))
        assertEquals(PuzzleSession.Goal.ADVANTAGE, goal("advantage"))
        assertEquals(PuzzleSession.Goal.EQUALITY, goal("equality"))
        assertEquals(PuzzleSession.Goal.BEST_MOVE, goal("short"))
    }

    @Test
    fun `incomplete puzzles are not playable`() {
        assertTrue(PuzzleSession.isPlayable(puzzle()))
        assertFalse(PuzzleSession.isPlayable(puzzle(moves = "a1a2")))
        assertFalse(PuzzleSession.isPlayable(puzzle(moves = "a1a2 b1b2 c1c2")))
        assertFalse(PuzzleSession.isPlayable(puzzle().copy(fen = "8/8/8/8/8/8/8/4K3 w - - 0 1")))
    }
}