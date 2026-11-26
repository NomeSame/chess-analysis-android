package com.example.chessanalysis.controller

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PuzzleSessionFinishedTest {
    @Test
    fun limitedSessionEndsWhenNoPuzzleRemains() {
        assertTrue(PuzzleController.sessionFinished(remaining = 0, infinite = false))
    }

    @Test
    fun limitedSessionWithPuzzlesLeftContinues() {
        assertFalse(PuzzleController.sessionFinished(remaining = 1, infinite = false))
        assertFalse(PuzzleController.sessionFinished(remaining = 95, infinite = false))
    }

    @Test
    fun infiniteSessionNeverEnds() {
        // Infinite sessions keep the counter at -1; 0 must not end them either.
        assertFalse(PuzzleController.sessionFinished(remaining = -1, infinite = true))
        assertFalse(PuzzleController.sessionFinished(remaining = 0, infinite = true))
    }
}
