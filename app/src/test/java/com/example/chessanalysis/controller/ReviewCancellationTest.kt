package com.example.chessanalysis.controller

import android.os.Looper
import com.example.chessanalysis.MainActivity
import com.example.chessanalysis.R
import com.example.chessanalysis.audio.SoundManager
import com.example.chessanalysis.data.SettingsRepository
import com.example.chessanalysis.engine.*
import com.example.chessanalysis.state.GameViewModel
import com.example.chessanalysis.ui.ChessBoardView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
class ReviewCancellationTest {
    private class Transport : AnalysisEngine {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        private val responses = LinkedBlockingQueue<String>()
        override fun setMultiPv(n: Int) {}
        override fun setElo(elo: Int, applyImmediately: Boolean) {}
        override fun clearHash() {}
        override fun setPosition(fen: String, moves: List<String>) {}
        override fun sendCommand(command: String) {}
        override fun stop() { responses.add("bestmove e2e4") }
        override fun go(depth: Int?, movetime: Long?) = "bestmove e2e4"
        override fun startSearch(depth: Int, movetimeMs: Long?) {
            responses.add("info depth $depth multipv 1 score cp 0 pv e2e4")
            responses.add("bestmove e2e4")
        }
        override fun getResponse(): String {
            entered.countDown()
            release.await(3, TimeUnit.SECONDS)
            return responses.poll() ?: ""
        }
    }

    @Test fun closingAReviewDiscardsItsPendingResult() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()
        activity.setTheme(R.style.Theme_ChessAnalysis)
        activity.setContentView(R.layout.main_content)
        val model = GameViewModel().apply {
            positionHistory.add("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1")
            moveFromHistory.add(6 to 4)
            reviewMode = true
        }
        val board = activity.findViewById<ChessBoardView>(R.id.chessBoard).apply { setFen(model.positionHistory.last()) }
        val settings = SettingsRepository(activity)
        val transport = Transport()
        val analyzer = LiveAnalyzer(transport)
        val sound = SoundManager(activity)
        val controller = AnalysisReviewController(activity, model, board, settings, analyzer, null)
        activity.analysisController = controller
        activity.gamePlayController = GamePlayController(activity, model, board, sound, settings, analyzer, StockfishEngine())
        activity.puzzleController = PuzzleController(activity, model, board, settings, sound, analyzer)
        activity.coachController = CoachCommentController(activity, model, board, analyzer)
        val results = AtomicInteger()
        val drained = CountDownLatch(1)
        val wasReady = EngineHolder.ready
        EngineHolder.ready = true
        try {
            controller.runGameReview { results.incrementAndGet() }
            assertTrue(transport.entered.await(2, TimeUnit.SECONDS))
            controller.closeReview()
            analyzer.evaluatePositions(emptyList()) { _, _ -> drained.countDown() }
            transport.release.countDown()
            assertTrue(drained.await(3, TimeUnit.SECONDS))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(0, results.get())
            assertNull(controller.lastReview)
        } finally { transport.release.countDown(); analyzer.stop(); EngineHolder.ready = wasReady }
    }
}
