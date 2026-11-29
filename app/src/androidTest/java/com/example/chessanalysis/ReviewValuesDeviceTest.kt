package com.example.chessanalysis

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chessanalysis.engine.*
import com.example.chessanalysis.ui.ChessBoardView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReviewValuesDeviceTest {
    @Test fun validMateStalematePromotionEnPassantAndFiftyMovePositionsRemainReviewable() {
        EngineHolder.awaitShutdown()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cases = listOf(
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1" to "e2e4",
            "rnbqkbnr/pppp1ppp/8/4p3/6P1/5P2/PPPPP2P/RNBQKBNR b KQkq - 0 2" to "d8h4",
            "7k/8/8/6Q1/8/8/8/4K3 w - - 0 1" to "g5g6",
            "7k/P7/8/8/8/8/8/4K3 w - - 0 1" to "a7a8n",
            "4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 2" to "e5d6",
            "4k3/8/8/8/8/8/8/Q3K3 w - - 99 70" to "a1a2"
        )
        val fens = cases.flatMap { (fen, move) ->
            val board = ChessBoardView(context)
            board.setFen(fen)
            board.makeMove('8' - move[1], move[0] - 'a', '8' - move[3], move[2] - 'a', move.getOrNull(4)?.uppercaseChar())
            listOf(fen, board.getFen())
        }
        val engine = StockfishEngine()
        val analyzer = LiveAnalyzer(engine)
        try {
            assertTrue(engine.init(context))
            var lines = emptyList<List<LiveAnalyzer.PvLine>>()
            val done = CountDownLatch(1)
            analyzer.evaluatePositions(fens, 16, 2) { result, _ -> lines = result; done.countDown() }
            assertTrue("Native measurements timed out", done.await(120, TimeUnit.SECONDS))
            for (case in cases.indices) {
                val review = GameReviewer(null).review(fens.subList(case * 2, case * 2 + 2), lines.subList(case * 2, case * 2 + 2))
                assertEquals(cases[case].toString(), 1, review.perPly.size)
            }
        } finally { analyzer.stop(); engine.shutdown() }
    }
}
