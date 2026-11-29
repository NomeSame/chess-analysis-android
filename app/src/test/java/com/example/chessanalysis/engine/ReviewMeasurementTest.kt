package com.example.chessanalysis.engine

import com.example.chessanalysis.model.EvalInfo
import com.example.chessanalysis.model.MoveClass
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Complete review PVs and the rule that a missing engine value is never invented. */
@RunWith(RobolectricTestRunner::class)
class ReviewMeasurementTest {
    private val start = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
    private val afterE4 = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1"
    private val stalemate = "7k/8/6Q1/8/8/8/8/4K3 b - - 0 1"
    private val beforeStalemate = "7k/8/8/6Q1/8/8/8/4K3 w - - 0 1"
    private val foolsMate = "rnb1kbnr/pppp1ppp/8/4p3/6Pq/5P2/PPPPP2P/RNBQKBNR w KQkq - 1 3"
    private val beforeFoolsMate = "rnbqkbnr/pppp1ppp/8/4p3/6P1/5P2/PPPPP2P/RNBQKBNR b KQkq - 0 2"

    private fun line(rank: Int, cp: Int? = null, mate: Int? = null, first: String? = null) =
        LiveAnalyzer.PvLine(rank, cp, mate, first, listOfNotNull(first))

    // ---- review PVs ----

    /** Replays raw engine output (newline-terminated, as the JNI wrapper delivers it) per search. */
    private class ScriptedEngine(private val searches: List<List<String>>) : AnalysisEngine {
        private val queue = ConcurrentLinkedQueue<String>()
        private var next = 0
        override fun setMultiPv(n: Int) {}
        override fun setElo(elo: Int, applyImmediately: Boolean) {}
        override fun stop() {}
        override fun clearHash() {}
        override fun setPosition(fen: String, moves: List<String>) {}
        override fun sendCommand(command: String) {}
        override fun go(depth: Int?, movetime: Long?) = "bestmove e2e4\n"
        override fun startSearch(depth: Int, movetimeMs: Long?) { queue.addAll(searches[next++].map { "$it\n" }) }
        override fun getResponse(): String = queue.poll() ?: ""
    }

    private fun evaluate(fens: List<String>, searches: List<List<String>>): List<List<LiveAnalyzer.PvLine>> {
        val analyzer = LiveAnalyzer(ScriptedEngine(searches))
        val done = CountDownLatch(1)
        var result = emptyList<List<LiveAnalyzer.PvLine>>()
        try {
            analyzer.evaluatePositions(fens) { lines, _ -> result = lines; done.countDown() }
            check(done.await(3, TimeUnit.SECONDS)) { "review did not finish" }
        } finally { analyzer.stop() }
        return result
    }

    private fun review(vararg output: String) = evaluate(listOf(start), listOf(output.toList())).single()

    @Test fun reviewKeepsTheLastPvMove() {
        val lines = review(
            "info depth 16 multipv 1 score cp 30 pv e2e4 e7e5 g1f3",
            "info depth 16 multipv 2 score cp 20 pv d2d4 d7d5",
            "bestmove e2e4 ponder e7e5"
        )
        assertEquals(listOf("e2e4", "e7e5", "g1f3"), lines[0].pv)
        assertEquals(listOf("d2d4", "d7d5"), lines[1].pv)
    }

    /** A queen takes a defended pawn; only the second PV move shows that the queen is given up. */
    private fun queenOfferDetected(reply: String): Boolean {
        val fens = listOf("rr2k3/8/4p3/3p4/8/8/8/3QK3 w - - 0 1", "rr2k3/8/4p3/3Q4/8/8/8/4K3 b - - 0 1")
        val lines = evaluate(fens, listOf(
            listOf("info depth 16 multipv 1 score cp 0 pv d1d5 $reply", "bestmove d1d5"),
            listOf("info depth 16 multipv 1 score cp 0 pv $reply", "bestmove $reply")
        ))
        return GameReviewer(null).review(fens, lines).measurements.single().materialSacrificed
    }

    @Test fun aSacrificeShownByTheLastPvMoveIsDetected() = assertTrue(queenOfferDetected("e6d5"))

    @Test fun aReplyThatLeavesTheOfferedPieceAloneIsNoSacrifice() = assertFalse(queenOfferDetected("e8e7"))

    @Test fun reviewKeepsSingleMoveAndPromotionPvs() {
        val lines = review(
            "info depth 16 multipv 1 score mate 1 pv a7a8q",
            "info depth 16 multipv 2 score cp 20 pv d2d4",
            "bestmove a7a8q"
        )
        assertEquals(listOf("a7a8q"), lines[0].pv)
        assertEquals("d2d4", lines[1].firstMove)
        assertEquals(listOf("d2d4"), lines[1].pv)
    }

    @Test fun aLineWithoutScoreDoesNotReplaceAMeasurement() {
        val lines = review(
            "info depth 16 multipv 1 score cp 30 pv e2e4 e7e5",
            "info depth 17 multipv 1 pv e2e4 e7e5",
            "bestmove e2e4"
        )
        assertEquals(30, lines.single().cp)
        assertEquals(16, lines.single().reachedDepth)
    }

    @Test fun anEarlyBestmoveDoesNotTurnAShallowScoreIntoACompleteMeasurement() {
        val lines = review("info depth 8 multipv 1 score cp 30 pv e2e4", "bestmove e2e4")
        assertTrue("A depth-16 review must not accept depth 8", lines.isEmpty())
    }

    @Test fun aDifferentFinalMoveCannotInheritThePreviousMovesScore() {
        val lines = review("info depth 16 multipv 1 score cp 300 pv e2e4", "bestmove d2d4")
        assertTrue("The score of e2e4 cannot describe d2d4", lines.isEmpty())
    }

    @Test fun boundScoresAreNotExactMeasurements() {
        val lines = review("info depth 16 multipv 1 score cp 30 lowerbound pv e2e4", "bestmove e2e4")
        assertTrue("A bound cannot be used as an exact score", lines.isEmpty())
    }

    @Test fun noDepthDoesNotPretendToHaveReachedDepth22() {
        val lines = review("info multipv 1 score cp 30 pv e2e4", "bestmove e2e4")
        assertTrue("No measured depth", lines.isEmpty())
    }
    // ---- missing values ----

    private fun missingPositions(fens: List<String>, lines: List<List<LiveAnalyzer.PvLine>>) =
        assertThrows(IncompleteReviewException::class.java) { GameReviewer(null).review(fens, lines) }.positions

    @Test fun anUnmeasuredRunningPositionIsNotTreatedAsAGameEnd() {
        // Position 1 is a normal position without engine lines: neither mate nor stalemate.
        assertEquals(listOf(1), missingPositions(
            listOf(start, afterE4), listOf(listOf(line(1, cp = 30, first = "e2e4")), emptyList())))
        // A shorter result list must not silently shorten the game.
        assertEquals(listOf(1), missingPositions(
            listOf(start, afterE4), listOf(listOf(line(1, cp = 30, first = "e2e4")))))
    }

    @Test fun missingBestMoveScoreOrFirstPositionIsReported() {
        val reply = listOf(line(1, cp = -30, first = "e7e5"))
        assertEquals(listOf(0), missingPositions(listOf(start, afterE4), listOf(emptyList(), reply)))
        assertEquals(listOf(0), missingPositions(listOf(start, afterE4), listOf(listOf(line(1, first = "e2e4")), reply)))
        assertEquals(listOf(0), missingPositions(listOf(start, afterE4), listOf(listOf(line(1, cp = 30)), reply)))
        assertEquals(listOf(0), missingPositions(listOf(start, afterE4), listOf(listOf(line(2, cp = 30, first = "e2e4")), reply)))
    }

    @Test fun aPositionTheEngineCannotReceiveIsMissingEvenWithLines() {
        // The engine adapter replaces such a FEN by the start position; those values belong elsewhere.
        val broken = "8/8/8/8/8/8/8/8 w - - 0 1"
        assertEquals(listOf(0), missingPositions(listOf(broken), listOf(listOf(line(1, cp = 0, first = "e2e4")))))
    }

    @Test fun finishedPositionsAreDecidedByTheRules() {
        assertEquals(PlyEvaluation.Score(0, null), PlyEvaluation.positionScore(stalemate, emptyList()))
        assertEquals(PlyEvaluation.Score(null, 0), PlyEvaluation.positionScore(foolsMate, emptyList()))
        assertNull(PlyEvaluation.positionScore(start, emptyList()))
    }

    @Test fun stalemateShowsAsEqualInTheChartInsteadOfRepeatingTheLastValue() {
        val review = GameReviewer(null).review(
            listOf(beforeStalemate, stalemate),
            listOf(listOf(line(1, cp = 900, first = "g5g6")), emptyList()))
        assertEquals(listOf(900, 0), review.evalWhitePov)
        assertEquals("+0.0", review.playedEvalPerPos.single()?.replace(',', '.'))
    }

    @Test fun deliveredMateIsShownAsMateAndNotAsBeingMated() {
        val review = GameReviewer(null).review(
            listOf(beforeFoolsMate, foolsMate),
            listOf(listOf(line(1, mate = 1, first = "d8h4")), emptyList()))
        assertEquals("#", review.playedEvalPerPos.single())
        assertEquals(0, review.measurements.single().playedMate)
        assertEquals(-2000, review.evalWhitePov.last())
        assertEquals(listOf("d8h4"), review.bestPvPerPos.first())
    }

    @Test fun beingMatedIsNotReportedAsAMissedChance() {
        val reviewer = GameReviewer(null)
        val fens = listOf(start, afterE4)
        val lines = listOf(listOf(line(1, mate = -3, first = "e2e4")), listOf(line(1, cp = 30, first = "e7e5")))
        val base = GameReviewer.GameReview(
            perPly = listOf(MoveClass.BLUNDER), evalWhitePov = listOf(0, 0), counts = emptyMap(),
            accuracy = emptyMap(), bestMovePerPos = emptyList(), cpLosses = listOf(500))
        assertEquals(0, reviewer.detectTactics(base, fens, lines).size)
        assertEquals(0, reviewer.detectTactics(base, fens, listOf(listOf(line(1, first = "e2e4")), lines[1])).size)
    }

    @Test fun anAbsentSecondLineDoesNotCountAsAFiftyPercentAlternative() {
        // Equal capture, small loss, only one measured line: there is nothing it could tie with.
        val forced = EvalInfo(
            ply = 0, fenBefore = "4k3/8/8/3r4/8/8/8/3RK3 w - - 0 1",
            bestMoveUci = "d1d5", bestCp = 0, bestMate = null, secondCp = null, secondMate = null,
            playedMoveUci = "d1d5", playedCp = -5, playedMate = null)
        assertEquals(MoveClass.BEST, MoveClass.classify(forced))
        assertEquals(MoveClass.EXCELLENT, MoveClass.classify(forced.copy(secondCp = 0)))
        assertNotEquals(MoveClass.classify(forced), MoveClass.classify(forced.copy(secondCp = 0)))
    }
}
