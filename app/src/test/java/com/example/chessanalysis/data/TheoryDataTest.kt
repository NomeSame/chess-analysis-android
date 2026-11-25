package com.example.chessanalysis.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class TheoryDataTest {
    @Before
    fun setUp() = TheoryRepository.load(RuntimeEnvironment.getApplication())

    private fun path(sans: String) = OpeningBookManager.sanLineToUci(sans.split(" "))!!
    private fun entry(name: String) = TheoryRepository.all().first { it.name == name }

    @Test
    fun `all openings load with both names and a valid eco code`() {
        assertEquals(100, TheoryRepository.all().size)
        for (e in TheoryRepository.all()) {
            assertTrue(e.name, e.nameDe.isNotBlank())
            assertTrue(e.name, Regex("[A-E]\\d\\d").matches(e.eco))
        }
        assertEquals(100, TheoryRepository.all().map { it.nameDe }.toSet().size)
    }

    @Test
    fun `every trap line is legal and every trap has both languages`() {
        val withLine = TheoryRepository.all().filter { it.trapMoves.isNotEmpty() }
        assertEquals(10, withLine.size)
        for (e in withLine) assertNotNull(e.name, OpeningBookManager.sanLineToUci(e.trapMoves))
        for (e in TheoryRepository.all()) assertEquals(e.name, e.trap.isEmpty(), e.trapDe.isEmpty())
    }

    @Test
    fun `names and trap notation follow the language`() {
        assertEquals("Spanische Partie", entry("Ruy Lopez").getName(Locale.GERMAN))
        assertEquals("Ruy Lopez", entry("Ruy Lopez").getName(Locale.ENGLISH))
        val petrov = entry("Petrov's Defense (Russian Game)")
        assertEquals("1.e4 e5 2.Sf3 Sf6 3.Sxe5 Sxe4 4.De2 Sf6 5.Sc6+", petrov.trapLine(Locale.GERMAN))
        assertTrue(petrov.trapLine(Locale.ENGLISH).startsWith("1.e4 e5 2.Nf3 Nf6"))
    }

    @Test
    fun `leaving theory is not reported as a transposition`() {
        assertNull(TheoryRepository.openingContaining(path("e4 c5 h4")))
        assertEquals("Ruy Lopez", TheoryRepository.openingContaining(path("e4 e5 Nf3 Nc6 Bb5"))?.name)
        assertNull(TheoryRepository.openingContaining(emptyList()))
    }
}