package com.example.chessanalysis.controller

import com.example.chessanalysis.MainActivity
import com.example.chessanalysis.data.SettingsRepository
import com.example.chessanalysis.engine.LiveAnalyzer
import com.example.chessanalysis.engine.StockfishEngine
import com.example.chessanalysis.state.GameViewModel
import com.example.chessanalysis.ui.ChessBoardView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SanResolverSafetyTest {
    @Test fun castleMustBeLegalBeforeImportCanApplyIt() {
        val context = RuntimeEnvironment.getApplication()
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()
        val board = ChessBoardView(context)
        val model = GameViewModel()
        val settings = SettingsRepository(context)
        val analyzer = LiveAnalyzer(StockfishEngine())
        val analysis = AnalysisReviewController(activity, model, board, settings, analyzer, null)
        val theory = TheoryController(activity, model, board, analyzer, settings, null, analysis)
        board.setFen(GamePlayController.START_FEN)
        assertNull(theory.resolveSan("O-O"))
        board.setFen("4kr2/8/8/8/8/8/8/4K2R w K - 0 1")
        assertNull(theory.resolveSan("O-O"))
        board.setFen("4k3/8/8/8/8/8/8/4K2R w K - 0 1")
        assertEquals(6, theory.resolveSan("O-O")!!.tc)
    }
}
