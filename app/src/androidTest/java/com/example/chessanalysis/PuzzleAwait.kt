package com.example.chessanalysis

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import com.example.chessanalysis.data.PuzzleThemeGroup
import org.junit.Assert.assertTrue

/** Starts a puzzle session and waits for the background selection to enter the first puzzle. */
fun ActivityScenario<MainActivity>.startPuzzlesAndWait(timeoutMs: Long = 120_000) {
    onActivity { it.puzzleController.startPuzzle(600, 3600, PuzzleThemeGroup.entries.toSet()) }
    val end = SystemClock.uptimeMillis() + timeoutMs
    var active = false
    while (!active && SystemClock.uptimeMillis() < end) {
        SystemClock.sleep(50)
        onActivity { active = it.puzzleController.isActive }
    }
    assertTrue("puzzle selection did not finish", active)
}
