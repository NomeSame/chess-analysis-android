package com.example.chessanalysis.model

/** Stages of the Tipp button: nothing shown, the piece to move marked, arrow to its target added. */
enum class HintStage {
    NONE, PIECE, ARROW;

    companion object {
        /** Board coordinates (row 0 = rank 8, col 0 = file a) of a UCI move's source and target. */
        fun parseUci(uci: String?): Pair<Pair<Int, Int>, Pair<Int, Int>>? {
            if (uci == null || uci.length < 4) return null
            val fromCol = uci[0] - 'a'
            val fromRow = '8' - uci[1]
            val toCol = uci[2] - 'a'
            val toRow = '8' - uci[3]
            if (listOf(fromCol, fromRow, toCol, toRow).any { it !in 0..7 }) return null
            return Pair(Pair(fromRow, fromCol), Pair(toRow, toCol))
        }
    }
}
