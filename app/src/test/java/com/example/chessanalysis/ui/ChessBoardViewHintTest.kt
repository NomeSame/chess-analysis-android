package com.example.chessanalysis.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ChessBoardViewHintTest {
    private lateinit var view: ChessBoardView

    @Before
    fun setup() {
        view = ChessBoardView(RuntimeEnvironment.getApplication())
        view.setFen("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1")
    }

    @Test
    fun firstTapMarksThePieceSecondDrawsTheArrowThirdClears() {
        view.advanceHint("g1f3")
        assertEquals(Pair(7, 6), view.hintSquare)
        assertNull(view.hintArrow)

        view.advanceHint("g1f3")
        assertEquals(Pair(7, 6), view.hintSquare)
        val arrow = view.hintArrow!!
        assertEquals(listOf(7, 6, 5, 5), listOf(arrow.fromRow, arrow.fromCol, arrow.toRow, arrow.toCol))
        assertEquals('N', arrow.pieceType)

        view.advanceHint("g1f3")
        assertNull(view.hintSquare)
        assertNull(view.hintArrow)
    }

    @Test
    fun clearingTheHintSquareAlsoRemovesTheArrow() {
        // Every move/navigation resets the hint via hintSquare = null; the arrow must not survive it.
        view.advanceHint("e2e4")
        view.advanceHint("e2e4")
        view.hintSquare = null
        assertNull(view.hintArrow)
        view.advanceHint("e2e4")
        assertEquals(Pair(6, 4), view.hintSquare)
        assertNull(view.hintArrow)
    }

    @Test
    fun arrowFollowsTheCurrentBestMoveIfItChangedBetweenTaps() {
        view.advanceHint("e2e4")
        view.advanceHint("d2d4")
        assertEquals(Pair(6, 3), view.hintSquare)
        assertEquals(4, view.hintArrow!!.toRow)
        assertEquals(3, view.hintArrow!!.toCol)
    }

    @Test
    fun missingOrInvalidMoveShowsNothingAndClearsAnExistingHint() {
        view.advanceHint(null)
        assertNull(view.hintSquare)
        view.advanceHint("e2e4")
        view.advanceHint("zz")
        assertNull(view.hintSquare)
        assertNull(view.hintArrow)
    }
}
