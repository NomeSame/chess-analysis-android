package com.example.chessanalysis.engine

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PuzzleSamplerTest {
    /** A source with `sizes[s]` records in stratum s, interleaved; ref = stratum * 1_000_000 + n. */
    private fun select(sizes: IntArray, limit: Int, seed: Int = 1): LongArray =
        PuzzleSampler(limit, sizes.size, Random(seed)).select { visitor ->
            for (n in 0 until sizes.max()) for (stratum in sizes.indices) {
                if (n < sizes[stratum]) visitor.visit(stratum, stratum * 1_000_000L + n)
            }
        }

    private fun perStratum(picks: LongArray) = picks.groupBy { (it / 1_000_000).toInt() }.mapValues { it.value.size }

    @Test fun upToTheLimitEverythingIsReturned() {
        val picks = select(intArrayOf(90, 0, 1, 9), limit = 100)
        assertEquals(100, picks.toSet().size)
        assertEquals(mapOf(0 to 90, 2 to 1, 3 to 9), perStratum(picks))
    }

    @Test fun aboveTheLimitTheResultIsExactlyFullAndDistinct() {
        val picks = select(IntArray(102) { if (it == 0) 5_000 else 1 }, limit = 100)
        assertEquals(100, picks.size)
        assertEquals(100, picks.toSet().size)
    }

    @Test fun everyStratumGetsItsShare() {
        assertEquals(mapOf(0 to 10, 1 to 10, 2 to 10, 3 to 10), perStratum(select(intArrayOf(10_000, 50, 50, 50), 40)))
    }

    @Test fun placesASmallStratumCannotFillGoToTheLargerOnes() {
        assertEquals(mapOf(0 to 3, 1 to 19, 2 to 19), perStratum(select(intArrayOf(3, 500, 500), 41)))
    }

    @Test fun everyPositionOfALongStreamHasTheSameChance() {
        val quarters = IntArray(4)
        repeat(200) { run ->
            select(intArrayOf(1_000), limit = 20, seed = run).forEach { quarters[(it / 250).toInt()]++ }
        }
        // 4000 picks, 1000 expected per quarter.
        assertTrue(quarters.joinToString(), quarters.all { it in 880..1120 })
    }

    @Test fun moreStrataThanPlacesStaysWithinTheLimit() {
        val picks = select(IntArray(500) { 3 }, limit = 5)
        assertEquals(5, perStratum(picks).size)
        assertEquals(5, picks.size)
    }

    @Test fun anEmptySourceAndInvalidArgumentsAreHandled() {
        assertEquals(0, PuzzleSampler(5, 3).select { }.size)
        assertThrows(IllegalArgumentException::class.java) { PuzzleSampler(0, 1) }
        assertThrows(IllegalArgumentException::class.java) { PuzzleSampler(1, 0) }
    }

    @Test fun aSourceThatShrinksBetweenThePassesIsRejected() {
        var pass = 0
        assertThrows(IllegalStateException::class.java) {
            PuzzleSampler(10, 1).select { visitor ->
                val size = if (pass++ == 0) 10 else 5
                repeat(size) { visitor.visit(0, it.toLong()) }
            }
        }
    }
}
