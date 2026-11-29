package com.example.chessanalysis.engine

import com.example.chessanalysis.ui.ChessBoardView

object DrawDetector {
    fun isFiftyMoves(halfMoveClock: Int): Boolean = halfMoveClock >= 100

    fun isThreefoldRepetition(positionHistory: List<String>): Boolean {
        val current = positionHistory.lastOrNull()?.let(::repetitionKey) ?: return false
        return positionHistory.count { repetitionKey(it) == current } >= 3
    }

    private fun repetitionKey(fen: String): String {
        val fields = fen.trim().split(Regex("\\s+")).take(4).toMutableList()
        // FIDE 9.2.3: an EP target changes a position only if the capture is legal.
        if (fields.size == 4 && fields[3] != "-" && !SanFormatter.hasLegalEnPassant(fen)) fields[3] = "-"
        return fields.joinToString(" ")
    }

    fun isInsufficientMaterial(board: Array<Array<ChessBoardView.Piece?>>): Boolean {
        val pieces = board.flatMap { it.toList() }.filterNotNull()
        if (pieces.count { it.type == 'K' && it.isWhite } != 1 ||
            pieces.count { it.type == 'K' && !it.isWhite } != 1) return false
        val nonKings = pieces.filter { it.type != 'K' }
        if (nonKings.isEmpty()) return true
        if (nonKings.size == 1) return nonKings.single().type in "BN"
        if (nonKings.any { it.type != 'B' }) return false
        val colors = mutableSetOf<Int>()
        for (row in 0..7) for (col in 0..7) {
            if (board[row][col]?.type == 'B') colors.add((row + col) % 2)
        }
        return colors.size == 1
    }
}
