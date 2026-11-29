package com.example.chessanalysis.engine

import org.junit.Assert.*
import org.junit.Test

class StockfishFenValidationTest {
    @Test fun malformedBoardsNeverReachTheNativeParser() {
        for (fen in listOf(
            "8/8/8/8/8/8/8/4K2kQ w - - 0 1",
            "8/8/8/8/8/8/4K2k w - - 0 1",
            "4k3/8/8/8/8/8/8/4K2X w - - 0 1",
            "4k3/8/8/8/8/8/8/4K3 x - - 0 1",
            "4k3/8/8/8/8/8/8/4K3 w K - 0 1",
            "4k3/8/8/8/8/8/4K3/8 w - - -1 1",
            "4k3/8/8/8/8/8/4K3/8 w - - 0 2147483647"
        )) assertFalse(fen, StockfishEngine.isValidFenPlacement(fen))
    }

    @Test fun impossibleKingsAndPawnsNeverReachTheNativeSearch() {
        assertFalse(StockfishEngine.isValidFenPlacement("8/8/8/8/8/8/4k3/4K3 w - - 0 1"))
        assertFalse(StockfishEngine.isValidFenPlacement("P3k3/8/8/8/8/8/8/4K3 w - - 0 1"))
        assertFalse(StockfishEngine.isValidFenPlacement("4k3/8/8/8/8/8/4R3/4K3 w - - 0 1"))
    }

    @Test fun validStartAndCheckmateRemainAccepted() {
        assertTrue(StockfishEngine.isValidFenPlacement("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"))
        assertTrue(StockfishEngine.isValidFenPlacement("7k/6Q1/5K2/8/8/8/8/8 b - - 0 40"))
    }
}
