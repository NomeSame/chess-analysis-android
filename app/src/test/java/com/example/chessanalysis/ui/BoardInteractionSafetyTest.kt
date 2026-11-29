package com.example.chessanalysis.ui

import android.view.MotionEvent
import com.example.chessanalysis.data.PgnImporter
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class BoardInteractionSafetyTest {
    @Test fun canceledSetupDragRestoresItsSourcePiece() {
        val board = ChessBoardView(RuntimeEnvironment.getApplication()).apply {
            setupMode = true
            setFen(PgnImporter.START_FEN)
            layout(0, 0, 800, 1300)
        }
        val pawn = board.board[6][0]
        val down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 50f, 900f, 0)
        val cancel = MotionEvent.obtain(0, 1, MotionEvent.ACTION_CANCEL, 50f, 900f, 0)
        try {
            board.onTouchEvent(down)
            assertNull(board.board[6][0])
            board.onTouchEvent(cancel)
            assertEquals(pawn, board.board[6][0])
        } finally { down.recycle(); cancel.recycle() }
    }

    @Test fun replacingThePositionClearsAnOldPromotionPicker() {
        val board = ChessBoardView(RuntimeEnvironment.getApplication())
        board.pendingProm = ChessBoardView.PendingPromotion(1, 0, 0, 0, true)
        board.setFen(PgnImporter.START_FEN)
        assertNull(board.pendingProm)
    }
}
