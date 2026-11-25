package com.example.chessanalysis.controller

import android.app.Activity
import android.view.View
import com.example.chessanalysis.R
import com.google.android.material.bottomnavigation.BottomNavigationView

/** Switches between the four top-level pages; the board page stays alive in the background. */
class MainNavigationController(
    private val activity: Activity,
    private val onStatsShown: () -> Unit
) {
    private val pages = mapOf(
        R.id.nav_board to R.id.pageBoard,
        R.id.nav_games to R.id.pageGames,
        R.id.nav_training to R.id.pageTraining,
        R.id.nav_stats to R.id.pageStats
    )
    private val bottomNav: BottomNavigationView = activity.findViewById(R.id.bottomNav)

    fun attach() {
        bottomNav.setOnItemSelectedListener { show(it.itemId); true }
        // After recreation the view restores its selected item without calling the listener.
        bottomNav.post { show(bottomNav.selectedItemId) }
    }

    fun showBoard() {
        if (bottomNav.selectedItemId != R.id.nav_board) bottomNav.selectedItemId = R.id.nav_board
    }

    fun showTraining() {
        bottomNav.selectedItemId = R.id.nav_training
    }

    /** @return true when a page other than the board was open and has been left. */
    fun backToBoard(): Boolean {
        if (bottomNav.selectedItemId == R.id.nav_board) return false
        showBoard()
        return true
    }

    private fun show(itemId: Int) {
        for ((item, pageId) in pages) {
            val page = activity.findViewById<View>(pageId)
            val visible = item == itemId
            if (visible && page.visibility != View.VISIBLE) {
                page.alpha = 0f
                page.animate().alpha(1f).setDuration(FADE_MS).start()
            }
            page.visibility = if (visible) View.VISIBLE else View.GONE
        }
        if (itemId == R.id.nav_stats) onStatsShown()
    }

    private companion object {
        const val FADE_MS = 140L
    }
}
