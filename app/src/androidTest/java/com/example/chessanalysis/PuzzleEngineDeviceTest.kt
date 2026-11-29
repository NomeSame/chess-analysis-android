package com.example.chessanalysis

import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chessanalysis.data.PuzzleManager
import com.example.chessanalysis.engine.LiveAnalyzer
import com.example.chessanalysis.engine.StockfishEngine
import com.example.chessanalysis.ui.ChessBoardView
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Stockfish checks that every expected user move is (nearly) the best move of its position. */
@RunWith(AndroidJUnit4::class)
class PuzzleEngineDeviceTest {
    private class Step(val label: String, val uci: String, val before: String, val after: String)

    private fun score(line: LiveAnalyzer.PvLine): Int =
        line.mate?.let { if (it > 0) 20_000 - it else -20_000 - it } ?: line.cp!!

    @Test fun expectedMovesAreSound() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val manager = PuzzleManager(context)
        val steps = ArrayList<Step>()
        for (p in manager.loadSeedPuzzles()) for (i in 1 until p.solutionUci.size step 2) {
            val board = ChessBoardView(context)
            manager.applyPuzzleMoves(board, p, i); val before = board.getFen()
            manager.applyPuzzleMoves(board, p, i + 1)
            if (!board.isCheckmate()) steps += Step("${p.id}#${(i + 1) / 2} ${p.themes}", p.solutionUci[i], before, board.getFen())
        }
        // Activity teardown is asynchronous; hand the process-wide JNI engine over only after it stops.
        com.example.chessanalysis.engine.EngineHolder.awaitShutdown()
        val engine = StockfishEngine()
        val analyzer = LiveAnalyzer(engine)
        try {
            assertTrue(engine.init(context))
            val done = CountDownLatch(1)
            var lines: List<List<LiveAnalyzer.PvLine>> = emptyList()
            analyzer.evaluatePositions(steps.flatMap { listOf(it.before, it.after) }, 14, 1) { l, _ -> lines = l; done.countDown() }
            assertTrue(done.await(25, TimeUnit.MINUTES))
            val bad = steps.mapIndexedNotNull { i, s ->
                val best = lines[2 * i].first()
                val played = lines[2 * i + 1].firstOrNull()?.let { -score(it) } ?: 0
                val loss = score(best) - played
                val clearlyWinning = played >= 500
                if (best.firstMove == s.uci || loss <= 80 || clearlyWinning) null
                else "${s.label}: ${s.uci} ($played), best ${best.firstMove} (${score(best)})"
            }
            Log.i("PuzzleCheck", "steps=${steps.size} bad=${bad.size}")
            bad.forEach { Log.i("PuzzleCheck", it) }
            assertTrue(bad.joinToString("\n"), bad.isEmpty())
        } finally {
            analyzer.stop()
            engine.shutdown()
        }
    }
}