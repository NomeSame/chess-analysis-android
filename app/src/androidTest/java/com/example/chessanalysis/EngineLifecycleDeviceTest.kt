package com.example.chessanalysis

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chessanalysis.engine.EngineHolder
import com.example.chessanalysis.ui.ChessBoardView
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Closing the screen while Stockfish is still starting in the background used to run native start-up
 * and shutdown at the same time (SIGABRT in `thread::join`).
 */
@RunWith(AndroidJUnit4::class)
class EngineLifecycleDeviceTest {
    @Test fun closingDuringEngineStartUpNeitherCrashesNorLeavesADeadEngine() {
        // Different points of the start-up, each followed at once by the next screen.
        repeat(3) {
            for (delayMs in longArrayOf(0, 50, 150, 300, 500, 800, 1200, 1700)) {
                ActivityScenario.launch(MainActivity::class.java).use { SystemClock.sleep(delayMs) }
                assertNull("Destroyed Activity retained by the shared analyzer", EngineHolder.analyzer.onUpdate)
            }
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            await("engine ready") { EngineHolder.ready }
            // A ready flag alone proves nothing: the live analysis must actually answer.
            scenario.onActivity {
                it.importController.importFenText("4k3/8/8/8/8/8/8/Q3K3 w - - 0 1")
            }
            await("evaluation from the running engine") {
                var answered = false
                scenario.onActivity {
                    answered = kotlin.math.abs(it.findViewById<ChessBoardView>(R.id.chessBoard).evalScore) >= 500f
                }
                answered
            }
        }
    }

    private fun await(label: String, condition: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + 60_000
        while (!condition() && SystemClock.uptimeMillis() < end) SystemClock.sleep(50)
        assertTrue("Timed out waiting for $label", condition())
    }
}
