package com.example.chessanalysis.engine

import kotlin.random.Random

/**
 * Picks at most [limit] records from a source that is walked twice: first to count every stratum
 * (rating band / theme group), then to collect the drawn positions. Memory depends on [limit] and
 * [strata], not on the size of the source.
 *
 * - Up to [limit] records: all of them.
 * - More: every stratum gets an equal share, so rare combinations stay represented; places a small
 *   stratum cannot fill are shared among the larger ones.
 *
 * Within a stratum every position has the same chance; this is not "the first N records".
 */
class PuzzleSampler(private val limit: Int, private val strata: Int, private val random: Random = Random.Default) {
    init { require(limit > 0 && strata > 0) }

    /** A fun interface keeps the millions of calls free of boxing. */
    fun interface Visitor {
        fun visit(stratum: Int, ref: Long)
    }

    /**
     * The references of the picked records, in no particular order. [walk] must report the same
     * records in the same order each time it is called; strata are `0 until strata`.
     */
    fun select(walk: (Visitor) -> Unit): LongArray {
        val counts = IntArray(strata)
        walk { stratum, _ -> counts[stratum]++ }
        // Ascending positions (within its stratum) to take from each stratum.
        val wanted = shares(counts).let { shares ->
            Array(strata) { if (shares[it] == 0) null else draw(counts[it], shares[it]) }
        }
        val result = LongArray(wanted.sumOf { it?.size ?: 0 })
        var picked = 0
        val position = IntArray(strata)
        val next = IntArray(strata)
        walk { stratum, ref ->
            val positions = wanted[stratum]
            if (positions != null && next[stratum] < positions.size && positions[next[stratum]] == position[stratum]) {
                next[stratum]++
                result[picked++] = ref
            }
            position[stratum]++
        }
        check(picked == result.size) { "The source changed between the two passes" }
        return result
    }

    /** How many records to take per stratum: equal rounds until [limit] or the source is used up. */
    private fun shares(counts: IntArray): IntArray {
        if (counts.sumOf { it.toLong() } <= limit) return counts.copyOf()
        val shares = IntArray(strata)
        var open = counts.indices.filter { counts[it] > 0 }.shuffled(random)
        var places = limit
        while (places > 0 && open.isNotEmpty()) {
            val each = maxOf(1, places / open.size)
            for (stratum in open) {
                val take = minOf(each, counts[stratum] - shares[stratum], places)
                shares[stratum] += take
                places -= take
            }
            open = open.filter { shares[it] < counts[it] }
        }
        return shares
    }

    /** [take] distinct values of `0 until size`, sorted (Floyd's algorithm). */
    private fun draw(size: Int, take: Int): IntArray {
        if (take >= size) return IntArray(size) { it }
        val chosen = HashSet<Int>(take * 2)
        for (upper in size - take until size) {
            val candidate = random.nextInt(upper + 1)
            if (!chosen.add(candidate)) chosen.add(upper)
        }
        return chosen.toIntArray().apply { sort() }
    }
}
