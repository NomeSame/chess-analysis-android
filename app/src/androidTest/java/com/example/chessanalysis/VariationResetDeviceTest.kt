package com.example.chessanalysis

import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chessanalysis.data.SavedGameRepository
import com.example.chessanalysis.ui.ChessBoardView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VariationResetDeviceTest {
    @Test fun resetButtonReturnsToThePositionWhereTheVariationStarted() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val board = activity.findViewById<ChessBoardView>(R.id.chessBoard)
                val reset = activity.findViewById<View>(R.id.btnResetView)
                val play = activity.gamePlayController
                fun move(fr: Int, fc: Int, tr: Int, tc: Int) {
                    board.legalMoves = board.generateLegalMoves(fr, fc)
                    play.tryMove(fr, fc, tr, tc)
                }
                play.newGame()
                move(6, 4, 4, 4)
                move(1, 4, 3, 4)
                move(6, 3, 4, 3)
                activity.analysisController.enterReviewMode()
                activity.analysisController.showPosition(2)
                val chosen = board.getFen()
                assertFalse(reset.isActivated)

                move(6, 2, 4, 2)
                move(1, 2, 3, 2)
                assertTrue(activity.gameModel.exploring)
                assertTrue(reset.isShown && reset.isActivated)

                val saved = activity.savedGameController
                val name = "variation-test-" + System.nanoTime()
                val original = activity.gameModel.positionHistory.toList()
                assertFalse(saved.isSaveBlocked())
                assertTrue(saved.saveAsNew(name))
                val slot = SavedGameRepository.loadAll(activity).first { it.name == name }
                assertEquals(original.take(3) + activity.gameModel.explorationLine, slot.snapshot.fens)
                assertFalse(slot.snapshot.vsEngine)
                assertEquals(original, activity.gameModel.positionHistory.toList())
                assertTrue(saved.delete(slot.id))

                reset.performClick()
                assertFalse(activity.gameModel.exploring)
                assertFalse(reset.isActivated)
                assertTrue(activity.gameModel.reviewMode)
                assertEquals(2, activity.gameModel.viewIndex)
                assertEquals(chosen, board.getFen())
                assertTrue(activity.savedGameController.isSaveBlocked())

                reset.performClick()
                assertTrue(activity.gameModel.reviewMode)
                assertEquals(chosen, board.getFen())

                move(6, 2, 4, 2)
                play.undoMove()
                assertFalse(activity.gameModel.exploring)
                assertEquals(2, activity.gameModel.viewIndex)
                assertEquals(chosen, board.getFen())

                val exit = activity.findViewById<View>(R.id.btnExitReview)
                assertTrue(exit.isShown)
                exit.performClick()
                assertFalse(activity.gameModel.reviewMode)
                assertFalse(exit.isShown)
            }
        }
    }
}
