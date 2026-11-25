package com.example.chessanalysis.ui

/** Derives which pieces slid between two boards, so a position change can be animated. */
object MoveSlidePlanner {
    data class Slide(val fromRow: Int, val fromCol: Int, val toRow: Int, val toCol: Int)

    /** Up to two slides (castling); empty when the change is not a single move. */
    fun <P : Any> plan(before: Array<Array<P?>>, after: Array<Array<P?>>): List<Slide> {
        val vacated = ArrayList<Triple<Int, Int, P>>()
        val filled = ArrayList<Triple<Int, Int, P>>()
        for (r in 0..7) for (c in 0..7) {
            val old = before[r][c]
            val new = after[r][c]
            if (old == new) continue
            if (old != null && new == null) vacated.add(Triple(r, c, old))
            if (new != null) filled.add(Triple(r, c, new))
        }
        if (filled.isEmpty() || filled.size > 2 || vacated.size > 2) return emptyList()
        val slides = ArrayList<Slide>()
        for ((r, c, piece) in filled) {
            val source = vacated.firstOrNull { it.third == piece } ?: continue
            vacated.remove(source)
            slides.add(Slide(source.first, source.second, r, c))
        }
        return slides
    }
}
