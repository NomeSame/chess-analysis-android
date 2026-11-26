package com.example.chessanalysis

import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chessanalysis.data.PuzzleThemeGroup
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PuzzleReviewResumeDeviceTest {
    @Test fun resumeButtonContinuesTheSessionWithTheNextPuzzle() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val puzzles = activity.puzzleController
                puzzles.startPuzzle(600, 3600, PuzzleThemeGroup.entries.toSet())
                val reviewedId = puzzles.activeSession!!.puzzle.id

                puzzles.reviewCurrentPuzzle()
                val resume = activity.findViewById<View>(R.id.btnPuzzleResume)
                assertFalse(puzzles.isActive)
                assertTrue(activity.gameModel.reviewMode)
                assertTrue(resume.isShown)

                resume.performClick()
                assertTrue(puzzles.isActive)
                assertFalse(activity.gameModel.reviewMode)
                assertFalse(resume.isShown)
                assertNotEquals(reviewedId, puzzles.activeSession!!.puzzle.id)
            }
        }
    }

    @Test fun closingTheReviewDropsThePausedSession() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val puzzles = activity.puzzleController
                puzzles.startPuzzle(600, 3600, PuzzleThemeGroup.entries.toSet())
                puzzles.reviewCurrentPuzzle()
                activity.findViewById<View>(R.id.btnExitReview).performClick()
                assertFalse(puzzles.canResumeAfterReview)
                assertFalse(activity.findViewById<View>(R.id.btnPuzzleResume).isShown)
                assertFalse(puzzles.isActive)
            }
        }
    }
}
