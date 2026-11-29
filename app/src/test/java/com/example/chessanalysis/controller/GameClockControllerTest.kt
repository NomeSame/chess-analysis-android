package com.example.chessanalysis.controller

import com.example.chessanalysis.MainActivity
import com.example.chessanalysis.R
import com.example.chessanalysis.audio.SoundManager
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
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.annotation.LooperMode
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
class GameClockControllerTest {
    @Test fun delayedUiTickChargesElapsedTimeAndDoesNotChangeFenCounters() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()
        activity.setTheme(R.style.Theme_ChessAnalysis)
        activity.setContentView(R.layout.main_content)
        val model = GameViewModel()
        val board = activity.findViewById<ChessBoardView>(R.id.chessBoard).apply {
            setFen("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 17 47")
        }
        val settings = SettingsRepository(activity).apply { clockEnabled = true; clockMinutes = 1; clockIncrement = 0 }
        val engine = StockfishEngine()
        val controller = GamePlayController(activity, model, board, SoundManager(activity), settings, LiveAnalyzer(engine), engine)
        try {
            GamePlayController::class.java.getDeclaredMethod("startClockIfNeeded").apply { isAccessible = true }.invoke(controller)
            ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
            val tick = GamePlayController::class.java.getDeclaredField("clockTick").apply { isAccessible = true }.get(controller) as Runnable
            tick.run()
            assertEquals(activity.getString(R.string.clock_time_fmt, 0, 55), activity.findViewById<android.widget.TextView>(R.id.tvClockWhite).text.toString())
            assertEquals(17, board.halfMoveClock)
            assertEquals(47, board.fullMoveNumber)
        } finally { controller.resetClock() }
    }
}
