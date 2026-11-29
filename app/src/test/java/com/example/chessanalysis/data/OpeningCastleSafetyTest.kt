package com.example.chessanalysis.data

import org.junit.Assert.*
import org.junit.Test

class OpeningCastleSafetyTest {
    @Test fun openingResolverRejectsBlockedCastleButKeepsLegalOpening() {
        assertNull(OpeningBookManager.sanLineToUci(listOf("O-O")))
        assertNull(OpeningBookManager.sanLineToUci(listOf("e4", "e5", "O-O")))
        assertEquals("e1g1", OpeningBookManager.sanLineToUci(listOf("e4", "e5", "Nf3", "Nc6", "Bc4", "Bc5", "O-O"))!!.last())
    }
}
