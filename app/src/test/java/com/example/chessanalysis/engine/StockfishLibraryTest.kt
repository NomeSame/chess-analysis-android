package com.example.chessanalysis.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class StockfishLibraryTest {
    private val modern = "processor\t: 0\nFeatures\t: fp asimd crc32 atomics asimddp\n"
    private val old = "processor\t: 1\nFeatures\t: fp asimd crc32\n"

    @Test
    fun `all cores with dotprod select the dotprod build`() {
        assertEquals(StockfishLibrary.DOTPROD, StockfishLibrary.select(modern + "\n" + modern))
    }

    @Test
    fun `cpu without dotprod keeps the baseline build`() {
        assertEquals(StockfishLibrary.BASELINE, StockfishLibrary.select(old))
    }

    @Test
    fun `one core without dotprod is enough to keep the baseline build`() {
        assertEquals(StockfishLibrary.BASELINE, StockfishLibrary.select(modern + "\n" + old))
    }

    @Test
    fun `missing cpu information keeps the baseline build`() {
        assertEquals(StockfishLibrary.BASELINE, StockfishLibrary.select(""))
        assertEquals(StockfishLibrary.BASELINE, StockfishLibrary.select("processor : 0\n"))
    }

    @Test
    fun `similar names and other lines do not count as dotprod`() {
        assertEquals(StockfishLibrary.BASELINE, StockfishLibrary.select("Features : fp asimddpx\n"))
        assertEquals(StockfishLibrary.BASELINE, StockfishLibrary.select("Hardware : asimddp\n$old"))
    }

    @Test
    fun `windows line endings are accepted`() {
        assertEquals(StockfishLibrary.DOTPROD, StockfishLibrary.select(modern.replace("\n", "\r\n")))
    }
}
