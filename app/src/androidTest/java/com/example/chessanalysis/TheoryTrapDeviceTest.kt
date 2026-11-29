package com.example.chessanalysis

import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chessanalysis.data.OpeningBookManager
import com.example.chessanalysis.engine.LiveAnalyzer
import com.example.chessanalysis.engine.StockfishEngine
import com.example.chessanalysis.ui.ChessBoardView
import org.json.JSONArray
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Stockfish must confirm that each trap line wins for the side the text claims. */
@RunWith(AndroidJUnit4::class)
class TheoryTrapDeviceTest {
    private class Trap(val name: String, val forWhite: Boolean, val fen: String, val mate: Boolean)

    @Test fun trapLinesWinForTheClaimedSide() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val json = JSONArray(context.assets.open("opening_theory.json").bufferedReader().use { it.readText() })
        val traps = (0 until json.length()).map { json.getJSONObject(it) }.filter { it.has("trapMoves") }.map { o ->
            val sans = o.getJSONArray("trapMoves").let { a -> List(a.length()) { a.getString(it) } }
            val board = ChessBoardView(context).apply {
                setFen("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1")
            }
            for (uci in OpeningBookManager.sanLineToUci(sans)!!) board.makeMove(
                '8' - uci[1], uci[0] - 'a', '8' - uci[3], uci[2] - 'a', uci.getOrNull(4)?.uppercaseChar()
            )
            Trap(o.getString("name"), o.getString("trapFor") == "white", board.getFen(), sans.last().endsWith("#")).also {
                assertTrue(it.name, it.mate == board.isCheckmate())
            }
        }
        assertTrue(traps.size >= 10)
        val open = traps.filterNot { it.mate }
        // Activity teardown is asynchronous; hand the process-wide JNI engine over only after it stops.
        com.example.chessanalysis.engine.EngineHolder.awaitShutdown()
        val engine = StockfishEngine()
        val analyzer = LiveAnalyzer(engine)
        try {
            assertTrue(engine.init(context))
            val done = CountDownLatch(1)
            var lines: List<List<LiveAnalyzer.PvLine>> = emptyList()
            analyzer.evaluatePositions(open.map { it.fen }, 18, 1) { l, _ -> lines = l; done.countDown() }
            assertTrue(done.await(240, TimeUnit.SECONDS))
            val failures = open.mapIndexedNotNull { i, trap ->
                val top = lines[i].first()
                val score = top.mate?.let { if (it > 0) 10_000 else -10_000 } ?: top.cp!!
                val whiteScore = if (trap.fen.split(" ")[1] == "w") score else -score
                val winner = if (trap.forWhite) whiteScore else -whiteScore
                Log.i("TheoryTrap", "${trap.name}: $winner")
                if (winner < 150) "${trap.name}: $winner" else null
            }
            assertTrue(failures.joinToString(), failures.isEmpty())
        } finally {
            analyzer.stop()
            engine.shutdown()
        }
    }
}