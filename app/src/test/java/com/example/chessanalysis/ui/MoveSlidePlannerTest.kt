package com.example.chessanalysis.ui

import com.example.chessanalysis.ui.MoveSlidePlanner.Slide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MoveSlidePlannerTest {
    private fun board(vararg pieces: Pair<Pair<Int, Int>, Char>): Array<Array<Char?>> =
        Array(8) { arrayOfNulls<Char>(8) }.also { b -> pieces.forEach { (sq, p) -> b[sq.first][sq.second] = p } }

    @Test
    fun `quiet move and its takeback slide`() {
        val a = board((6 to 4) to 'P')
        val b = board((4 to 4) to 'P')
        assertEquals(listOf(Slide(6, 4, 4, 4)), MoveSlidePlanner.plan(a, b))
        assertEquals(listOf(Slide(4, 4, 6, 4)), MoveSlidePlanner.plan(b, a))
    }

    @Test
    fun `capture slides onto the captured piece`() {
        val a = board((4 to 4) to 'P', (3 to 3) to 'p')
        val b = board((3 to 3) to 'P')
        assertEquals(listOf(Slide(4, 4, 3, 3)), MoveSlidePlanner.plan(a, b))
    }

    @Test
    fun `en passant slides only the capturing pawn`() {
        val a = board((3 to 4) to 'P', (3 to 3) to 'p')
        val b = board((2 to 3) to 'P')
        assertEquals(listOf(Slide(3, 4, 2, 3)), MoveSlidePlanner.plan(a, b))
    }

    @Test
    fun `castling slides king and rook`() {
        val a = board((7 to 4) to 'K', (7 to 7) to 'R')
        val b = board((7 to 6) to 'K', (7 to 5) to 'R')
        assertEquals(setOf(Slide(7, 4, 7, 6), Slide(7, 7, 7, 5)), MoveSlidePlanner.plan(a, b).toSet())
    }

    @Test
    fun `unchanged, promoted and unrelated boards do not slide`() {
        val a = board((1 to 0) to 'P')
        assertTrue(MoveSlidePlanner.plan(a, a).isEmpty())
        assertTrue(MoveSlidePlanner.plan(a, board((0 to 0) to 'Q')).isEmpty())
        val full = board((0 to 0) to 'r', (0 to 1) to 'n', (0 to 2) to 'b', (7 to 4) to 'K')
        assertTrue(MoveSlidePlanner.plan(board(), full).isEmpty())
    }
}
