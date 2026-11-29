package com.example.chessanalysis.model

import kotlin.math.abs

/** Validates untrusted standard-chess FEN before it reaches indexed/native board code. */
object FenValidation {
    fun isStructurallyValid(fen: String): Boolean = board(fen) != null

    fun isEngineSafe(fen: String): Boolean {
        val board = board(fen) ?: return false
        val fields = fen.split(' ')
        if (board.count { it == 'K' } != 1 || board.count { it == 'k' } != 1) return false
        if ((0..7).any { board[it]?.uppercaseChar() == 'P' || board[56 + it]?.uppercaseChar() == 'P' }) return false
        for (white in listOf(true, false)) {
            if (board.count { it != null && it.isUpperCase() == white } > 16) return false
            if (board.count { it == if (white) 'P' else 'p' } > 8) return false
        }
        for ((right, king, rook) in listOf(
            Triple('K', 60, 63), Triple('Q', 60, 56), Triple('k', 4, 7), Triple('q', 4, 0)
        )) {
            if (right in fields[2] && (board[king] != (if (right.isUpperCase()) 'K' else 'k') ||
                    board[rook] != (if (right.isUpperCase()) 'R' else 'r'))) return false
        }
        // The king of the side that just moved cannot still be in check.
        val moverWhite = fields[1] == "w"
        val otherKing = board.indexOf(if (moverWhite) 'k' else 'K')
        return !attacked(board, otherKing, moverWhite)
    }

    private fun board(fen: String): Array<Char?>? {
        val fields = fen.split(' ')
        if (fields.size != 6 || fields[1] !in listOf("w", "b")) return null
        if (fields[2] != "-" && (fields[2].isEmpty() || fields[2].any { it !in "KQkq" } ||
                fields[2].toSet().size != fields[2].length)) return null
        if (fields[3] != "-" && !Regex(if (fields[1] == "w") "[a-h]6" else "[a-h]3").matches(fields[3])) return null
        if (fields[4].toIntOrNull()?.let { it in 0..1_000_000 } != true ||
            fields[5].toIntOrNull()?.let { it in 1..1_000_000 } != true) return null
        val ranks = fields[0].split('/')
        if (ranks.size != 8) return null
        val cells = arrayOfNulls<Char>(64)
        for (row in 0..7) {
            var col = 0
            for (token in ranks[row]) {
                if (token in '1'..'8') col += token - '0' else {
                    if (token !in "PNBRQKpnbrqk" || col !in 0..7) return null
                    cells[row * 8 + col++] = token
                }
                if (col > 8) return null
            }
            if (col != 8) return null
        }
        return cells
    }

    private fun attacked(board: Array<Char?>, target: Int, white: Boolean): Boolean {
        for (from in board.indices) {
            val piece = board[from] ?: continue
            if (piece.isUpperCase() != white) continue
            val dr = target / 8 - from / 8
            val dc = target % 8 - from % 8
            val attacks = when (piece.uppercaseChar()) {
                'P' -> abs(dc) == 1 && dr == if (white) -1 else 1
                'N' -> abs(dr) * abs(dc) == 2
                'K' -> maxOf(abs(dr), abs(dc)) == 1
                'B' -> abs(dr) == abs(dc)
                'R' -> dr == 0 || dc == 0
                'Q' -> dr == 0 || dc == 0 || abs(dr) == abs(dc)
                else -> false
            }
            if (!attacks) continue
            if (piece.uppercaseChar() in "PNK") return true
            var row = from / 8 + dr.compareTo(0)
            var col = from % 8 + dc.compareTo(0)
            var clear = true
            while (row != target / 8 || col != target % 8) {
                if (board[row * 8 + col] != null) { clear = false; break }
                row += dr.compareTo(0)
                col += dc.compareTo(0)
            }
            if (clear) return true
        }
        return false
    }
}
