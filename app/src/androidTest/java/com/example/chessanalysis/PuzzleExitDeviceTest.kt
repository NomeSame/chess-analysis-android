package com.example.chessanalysis

import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chessanalysis.data.PuzzleThemeGroup
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PuzzleExitDeviceTest {
    @Test fun closeButtonLeavesThePuzzleAndReturnsToTraining() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.puzzleController.startPuzzle(600, 3600, PuzzleThemeGroup.entries.toSet())
                val exit = activity.findViewById<View>(R.id.btnExitReview)
                assertTrue(activity.puzzleController.isActive)
                assertTrue(exit.isShown)
                exit.performClick()
                assertFalse(activity.puzzleController.isActive)
                assertFalse(exit.isShown)
                assertTrue(activity.findViewById<View>(R.id.pageTraining).isShown)
            }
        }
    }
}