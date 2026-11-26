package com.example.chessanalysis.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HintStageTest {
    @Test
    fun parsesSourceAndTargetOfANormalMove() {
        assertEquals(Pair(Pair(6, 4), Pair(4, 4)), HintStage.parseUci("e2e4"))
    }

    @Test
    fun parsesBoardCornersAndPromotion() {
        assertEquals(Pair(Pair(7, 0), Pair(0, 7)), HintStage.parseUci("a1h8"))
        assertEquals(Pair(Pair(1, 0), Pair(0, 0)), HintStage.parseUci("a7a8q"))
    }

    @Test
    fun rejectsMissingShortAndOffBoardMoves() {
        assertNull(HintStage.parseUci(null))
        assertNull(HintStage.parseUci(""))
        assertNull(HintStage.parseUci("e2e"))
        assertNull(HintStage.parseUci("i2e4"))
        assertNull(HintStage.parseUci("e9e4"))
        assertNull(HintStage.parseUci("e2e0"))
        // Regression guard: an untrimmed engine token must not produce coordinates for a wrong square.
        assertEquals(Pair(Pair(0, 3), Pair(4, 7)), HintStage.parseUci("d8h4\n"))
    }
}
