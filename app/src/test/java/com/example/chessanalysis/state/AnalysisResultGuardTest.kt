package com.example.chessanalysis.state

import org.junit.Assert.*
import org.junit.Test

class AnalysisResultGuardTest {
    @Test fun liveBadgeRequiresTheSameTransition() {
        val model = GameViewModel()
        val before = model.positionHistory.single()
        model.positionHistory.add("after")
        assertTrue(model.matchesMoveResult(before, "after", -1))
        model.positionHistory[1] = "other-game"
        assertFalse(model.matchesMoveResult(before, "after", -1))
    }

    @Test fun replacingAVariationCannotReceiveItsOldBadge() {
        val model = GameViewModel().apply { exploring = true; explorationLine.add("after") }
        val before = model.positionHistory.single()
        assertTrue(model.matchesMoveResult(before, "after", 0))
        model.explorationLine[0] = "new-variation"
        assertFalse(model.matchesMoveResult(before, "after", 0))
        model.exploring = false
        assertFalse(model.matchesMoveResult(before, "after", 0))
    }
}
