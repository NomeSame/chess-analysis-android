package com.example.chessanalysis

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chessanalysis.engine.LiveAnalyzer
import com.example.chessanalysis.engine.StockfishEngine
import com.example.chessanalysis.engine.StockfishLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Logs nodes/nps per position so two builds can be compared; node counts must match exactly. */
@RunWith(AndroidJUnit4::class)
class EngineThroughputDeviceTest {
    private val fens = listOf(
        "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
        "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 10",
        "8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 11"
    )

    @Test fun depthIsReachedAndRepeatedRunsAreIdentical() {
        // Activity teardown is asynchronous; hand the process-wide JNI engine over only after it stops.
        com.example.chessanalysis.engine.EngineHolder.awaitShutdown()
        val engine = StockfishEngine()
        val analyzer = LiveAnalyzer(engine)
        try {
            assertTrue(engine.init(ApplicationProvider.getApplicationContext<Context>()))
            val first = run(analyzer)
            val second = run(analyzer)
            first.second.forEach { timing ->
                Log.i("EngineThroughput", "${StockfishLibrary.forThisDevice()} $timing")
                assertEquals(16, timing.reachedDepth)
            }
            assertEquals(first.second.map { it.nodes }, second.second.map { it.nodes })
            assertEquals(first.first, second.first)
        } finally {
            analyzer.stop()
            engine.shutdown()
        }
    }

    private fun run(analyzer: LiveAnalyzer): Pair<List<List<LiveAnalyzer.PvLine>>, List<LiveAnalyzer.PosTiming>> {
        val done = CountDownLatch(1)
        var result: Pair<List<List<LiveAnalyzer.PvLine>>, List<LiveAnalyzer.PosTiming>>? = null
        analyzer.evaluatePositions(fens, depth = 16, multiPv = 2) { lines, timings ->
            result = lines to timings
            done.countDown()
        }
        assertTrue("Review timed out", done.await(180, TimeUnit.SECONDS))
        return result!!
    }
}
