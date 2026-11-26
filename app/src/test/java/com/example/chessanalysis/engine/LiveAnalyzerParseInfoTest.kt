package com.example.chessanalysis.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LiveAnalyzerParseInfoTest {
    @Test
    fun scoreOnlyUpdatePreservesPreviouslyReportedPrincipalVariation() {
        val previous = LiveAnalyzer.PvLine(
            rank = 1,
            cp = 24,
            mate = null,
            firstMove = "e2e4",
            pv = listOf("e2e4", "e7e5"),
            reachedDepth = 14
        )
        val scoreOnlyUpdate = LiveAnalyzer.PvLine(
            rank = 1,
            cp = 31,
            mate = null,
            firstMove = null,
            reachedDepth = 16
        )

        val merged = scoreOnlyUpdate.preservingPvFrom(previous)

        assertEquals(31, merged.cp)
        assertEquals(16, merged.reachedDepth)
        assertEquals("e2e4", merged.firstMove)
        assertEquals(listOf("e2e4", "e7e5"), merged.pv)
    }

    @Test
    fun finalBestmoveFillsMissingRootMove() {
        val scoreOnly = LiveAnalyzer.PvLine(
            rank = 1,
            cp = 31,
            mate = null,
            firstMove = null,
            reachedDepth = 16
        )

        val completed = scoreOnly.withFinalBestMove("e2e4")

        assertEquals("e2e4", completed.firstMove)
        assertEquals(listOf("e2e4"), completed.pv)
        assertEquals(31, completed.cp)
    }


    // parseInfo is a pure instance method that never touches the engine (native lib unavailable on JVM),
    // so allocate a LiveAnalyzer instance without running its constructor or StockfishEngine's <clinit>.
    private val analyzer: LiveAnalyzer = allocateLiveAnalyzer()

    private fun parseInfo(line: String): LiveAnalyzer.PvLine? {
        val m = LiveAnalyzer::class.java.getDeclaredMethod("parseInfo", String::class.java)
        m.isAccessible = true
        return m.invoke(analyzer, line) as LiveAnalyzer.PvLine?
    }

    private fun allocateLiveAnalyzer(): LiveAnalyzer {
        val unsafeClass = Class.forName("sun.misc.Unsafe")
        val theUnsafe = unsafeClass.getDeclaredField("theUnsafe").also { it.isAccessible = true }
        val unsafe = theUnsafe.get(null)
        val alloc = unsafeClass.getMethod("allocateInstance", Class::class.java)
        return alloc.invoke(unsafe, LiveAnalyzer::class.java) as LiveAnalyzer
    }

    @Test
    fun `parses cp score with multipv and pv`() {
        val line = "info depth 22 seldepth 30 multipv 1 score cp 45 nodes 123 nps 1000 time 500 pv e2e4 e7e5 g1f3"
        val pl = parseInfo(line)
        assertEquals(1, pl!!.rank)
        assertEquals(45, pl.cp!!.toLong())
        assertNull(pl.mate)
        assertEquals("e2e4", pl.firstMove)
        assertEquals(listOf("e2e4", "e7e5", "g1f3"), pl.pv)
        assertEquals(22, pl.reachedDepth)
    }

    @Test
    fun `parses mate score as negative`() {
        val line = "info depth 30 multipv 2 score mate -2 pv g7g8q h7h8"
        val pl = parseInfo(line)
        assertEquals(2, pl!!.rank)
        assertNull(pl.cp)
        assertEquals(-2, pl.mate!!.toLong())
        assertEquals("g7g8q", pl.firstMove)
    }

    @Test
    fun `returns null when pv seen before multipv`() {
        // If the PV token arrives while rank is still < 1 -> null (engine protocol guarantee).
        val line = "info depth 15 pv e2e4 e7e5"
        assertNull(parseInfo(line))
    }

    @Test
    fun `returns line with no pv if multipv present but score after`() {
        val line = "info depth 12 multipv 1 score cp 12"
        val pl = parseInfo(line)
        assertEquals(1, pl!!.rank)
        assertEquals(12, pl.cp!!.toLong())
        assertNull(pl.firstMove)
        assertEquals(0, pl.pv.size.toLong())
    }

    @Test
    fun `non-info line returns null`() {
        assertNull(parseInfo("bestmove e2e4"))
        assertNull(parseInfo("uciok"))
    }

    @Test
    fun `depth defaults to 22 when absent`() {
        val line = "info multipv 3 score cp -30 pv a2a3"
        val pl = parseInfo(line)
        assertEquals(3, pl!!.rank)
        assertEquals(22, pl.reachedDepth)
    }

    private fun parseLiveInfo(line: String): LiveAnalyzer.PvLine? {
        val m = LiveAnalyzer::class.java.getDeclaredMethod("parseLiveInfo", String::class.java)
        m.isAccessible = true
        return m.invoke(analyzer, line) as LiveAnalyzer.PvLine?
    }

    // Regression: the JNI wrapper keeps the trailing newline of every engine line. A mate-in-1 PV
    // consists of a single move, so the eval bars and the hint showed no move in mating positions.
    @Test
    fun `live parser keeps a single mating move despite the trailing newline`() {
        val pl = parseLiveInfo("info depth 22 seldepth 2 multipv 1 score mate 1 nodes 40 time 1 pv d8h4\n")
        assertEquals(1, pl!!.mate)
        assertEquals("d8h4", pl.firstMove)
        assertEquals(listOf("d8h4"), pl.pv)
    }

    @Test
    fun `live parser keeps the last pv move with lf or crlf endings`() {
        assertEquals(listOf("e2e4", "e7e5", "g1f3"),
            parseLiveInfo("info depth 20 multipv 2 score cp 30 pv e2e4 e7e5 g1f3\n")!!.pv)
        assertEquals(listOf("e2e4", "e7e5", "g1f3"),
            parseLiveInfo("info depth 20 multipv 2 score cp 30 pv e2e4 e7e5 g1f3\r\n")!!.pv)
    }

    @Test
    fun `live parser handles promotion mate as single move`() {
        val pl = parseLiveInfo("info depth 22 multipv 3 score mate 1 pv a7a8q\n")
        assertEquals(3, pl!!.rank)
        assertEquals("a7a8q", pl.firstMove)
    }

    @Test
    fun `live parser still returns score only lines without a move`() {
        val pl = parseLiveInfo("info depth 12 multipv 1 score mate 1\n")
        assertEquals(1, pl!!.mate)
        assertNull(pl.firstMove)
    }

    // Invariant for the calibration corpus: the game review keeps the raw parser, whose behaviour
    // on newline-terminated lines must not change silently (see MOVE_CLASSIFICATION_CALIBRATION.md).
    @Test
    fun `review parser behaviour on newline terminated lines is frozen`() {
        assertNull(parseInfo("info depth 16 multipv 1 score mate 1 pv d8h4\n")!!.firstMove)
        assertEquals(listOf("e2e4", "e7e5"), parseInfo("info depth 16 multipv 1 score cp 30 pv e2e4 e7e5 g1f3\n")!!.pv)
    }

    @Test
    fun `pv stops at non-move token`() {
        val line = "info depth 20 multipv 1 score cp 5 pv e2e4 e7e5 currmove g1f3"
        val pl = parseInfo(line)
        assertEquals(listOf("e2e4", "e7e5"), pl!!.pv)
        assertEquals("e2e4", pl.firstMove)
    }
}
