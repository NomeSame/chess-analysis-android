package com.example.chessanalysis.data

import org.junit.Assert.*
import org.junit.Test

class PgnBoundaryTest {
    @Test fun commentsAndVariationsSeparateAdjacentMoveTokens() {
        assertEquals(listOf("e4", "e5", "Nf3"), PgnImporter.parse("1.e4{note}e5 2.Nf3")!!.sanMoves)
        assertEquals(listOf("e4", "e5"), PgnImporter.parse("1.e4(1.d4)e5")!!.sanMoves)
    }
    @Test fun multiGameFileImportsOnlyTheFirstGame() {
        val game = PgnImporter.parse("[White \"First\"]\n\n1.e4 e5 1-0\n\n[White \"Second\"]\n\n1.d4 d5 0-1")!!
        assertEquals("First", game.tags["White"])
        assertEquals(listOf("e4", "e5"), game.sanMoves)
        assertEquals("1-0", game.tags["Result"])
    }
}
