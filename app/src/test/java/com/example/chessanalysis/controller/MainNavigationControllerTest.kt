package com.example.chessanalysis.controller

import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.example.chessanalysis.R
import com.google.android.material.bottomnavigation.BottomNavigationView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainNavigationControllerTest {
    private lateinit var activity: AppCompatActivity
    private lateinit var navigation: MainNavigationController
    private var statsShown = 0
    private val pages = listOf(R.id.pageBoard, R.id.pageGames, R.id.pageTraining, R.id.pageStats)

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(AppCompatActivity::class.java).get()
        activity.setTheme(R.style.Theme_ChessAnalysis)
        activity.setContentView(R.layout.main_content)
        navigation = MainNavigationController(activity) { statsShown++ }.also { it.attach() }
    }

    private fun select(id: Int) {
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = id
    }

    private fun visiblePages() = pages.filter { activity.findViewById<View>(it).visibility == View.VISIBLE }

    @Test
    fun `exactly one page is visible per tab`() {
        assertEquals(listOf(R.id.pageBoard), visiblePages())
        select(R.id.nav_games)
        assertEquals(listOf(R.id.pageGames), visiblePages())
        select(R.id.nav_training)
        assertEquals(listOf(R.id.pageTraining), visiblePages())
    }

    @Test
    fun `statistics are refreshed only when opened`() {
        select(R.id.nav_games)
        assertEquals(0, statsShown)
        select(R.id.nav_stats)
        assertEquals(1, statsShown)
    }

    @Test
    fun `leaving a puzzle can return to training`() {
        navigation.showTraining()
        assertEquals(listOf(R.id.pageTraining), visiblePages())
    }

    @Test
    fun `back returns to the board once and then leaves the app`() {
        select(R.id.nav_stats)
        assertTrue(navigation.backToBoard())
        assertEquals(listOf(R.id.pageBoard), visiblePages())
        assertFalse(navigation.backToBoard())
    }
}
