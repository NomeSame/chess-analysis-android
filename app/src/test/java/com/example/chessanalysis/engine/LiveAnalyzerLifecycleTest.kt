package com.example.chessanalysis.engine

import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LiveAnalyzerLifecycleTest {
    private class Transport : AnalysisEngine {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val responses = LinkedBlockingQueue<String>()
        @Volatile var block = true
        override fun getResponse(): String {
            if (block) {
                entered.countDown()
                release.await(4, TimeUnit.SECONDS)
                block = false
            }
            return responses.poll() ?: ""
        }
        override fun startSearch(depth: Int, movetimeMs: Long?) {
            responses.add("info depth $depth multipv 1 score cp 12 pv e2e4\n")
            responses.add("bestmove e2e4\n")
        }
        override fun setPosition(fen: String, moves: List<String>) {}
        override fun setMultiPv(n: Int) {}
        override fun setElo(elo: Int, applyImmediately: Boolean) {}
        override fun stop() { responses.add("bestmove e2e4\n") }
        override fun clearHash() {}
        override fun go(depth: Int?, movetime: Long?) = "bestmove e2e4"
        override fun sendCommand(command: String) {}
    }

    @Test
    fun queuedReviewsBothCompleteInsteadOfOverwritingOneAnother() {
        val transport = Transport()
        val analyzer = LiveAnalyzer(transport)
        val done = CountDownLatch(2)
        try {
            analyzer.start()
            assertTrue(transport.entered.await(2, TimeUnit.SECONDS))
            repeat(2) { analyzer.evaluatePositions(listOf("position-$it")) { _, _ -> done.countDown() } }
            transport.release.countDown()
            assertTrue("Each queued review must complete", done.await(3, TimeUnit.SECONDS))
        } finally { transport.release.countDown(); analyzer.stop() }
    }

    @Test
    fun stopDropsQueuedMoveBeforeTheNextSessionStarts() {
        val transport = Transport()
        val analyzer = LiveAnalyzer(transport)
        val staleMoves = AtomicInteger()
        val reviewed = CountDownLatch(1)
        try {
            analyzer.start()
            assertTrue(transport.entered.await(2, TimeUnit.SECONDS))
            analyzer.requestMove("old-session", 1800, 3200) { staleMoves.incrementAndGet() }
            analyzer.stop()
            transport.block = false
            transport.release.countDown()
            analyzer.evaluatePositions(listOf("new-session")) { _, _ -> reviewed.countDown() }
            assertTrue(reviewed.await(3, TimeUnit.SECONDS))
            analyzer.stop()
            assertEquals(0, staleMoves.get())
        } finally { transport.release.countDown(); analyzer.stop() }
    }
}
