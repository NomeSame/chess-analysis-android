package com.example.chessanalysis.model

import com.example.chessanalysis.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MoveClassNameTest {
    private val context = RuntimeEnvironment.getApplication()

    private fun checkNames() {
        val ids = listOf(
            R.string.mc_brilliant, R.string.mc_great, R.string.mc_best, R.string.mc_excellent, R.string.mc_good,
            R.string.mc_book, R.string.mc_inaccuracy, R.string.mc_mistake, R.string.mc_miss, R.string.mc_blunder
        )
        assertEquals(MoveClass.entries.map { it.label }, ids.map { context.getString(it) })
        assertTrue(MoveClass.entries.all { it.label.first().isUpperCase() })
    }

    @Test @Config(qualifiers = "en")
    fun `class names are capitalized english names in english`() = checkNames()

    @Test @Config(qualifiers = "de")
    fun `class names stay the same in german`() {
        checkNames()
        assertEquals("Partie löschen?", context.getString(R.string.delete_game_title))
    }
}