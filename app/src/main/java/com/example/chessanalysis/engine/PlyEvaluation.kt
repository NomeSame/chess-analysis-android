package com.example.chessanalysis.engine

import com.example.chessanalysis.model.EvalInfo
import com.example.chessanalysis.model.FenValidation

/**
 * Turns the engine lines around one played move into scores. A value the engine did not deliver
 * stays missing (null); it is never replaced by 0, by the score of another position or by a guessed
 * game end (see MOVE_CLASSIFICATION_CALIBRATION.md, section 3).
 */
object PlyEvaluation {

    /** Score from the point of view named by the caller; exactly one of [cp] and [mate] is set. */
    data class Score(val cp: Int?, val mate: Int?)

    /**
     * Score of [fen] for the side to move. A finished position is decided by the rules (mated side:
     * `mate 0`, stalemate: `cp 0`) because the engine reports no variation for it. Null means the
     * measurement is missing or the position cannot be sent to the engine.
     */
    fun positionScore(fen: String, lines: List<LiveAnalyzer.PvLine>): Score? {
        if (!FenValidation.isEngineSafe(fen)) return null
        return when (SanFormatter.positionState(fen)) {
            SanFormatter.PositionState.CHECKMATE -> Score(null, 0)
            SanFormatter.PositionState.STALEMATE -> Score(0, null)
            SanFormatter.PositionState.ONGOING ->
                lines.firstOrNull { it.rank == 1 && it.hasScore && it.exactScore }?.let { Score(it.cp, it.mate) }
            null -> null
        }
    }

    /**
     * All values needed to classify the move [fenBefore] -> [fenAfter], from the mover's point of
     * view (`playedMate = 0`: the mover delivered mate). Null when the best move, its score or the
     * score after the played move is missing. The second line may legitimately be absent.
     */
    fun measure(
        ply: Int,
        fenBefore: String,
        fenAfter: String,
        before: List<LiveAnalyzer.PvLine>,
        after: List<LiveAnalyzer.PvLine>
    ): EvalInfo? {
        if (!FenValidation.isEngineSafe(fenBefore)) return null
        val best = before.firstOrNull { it.rank == 1 && it.hasScore && it.exactScore && it.firstMove != null } ?: return null
        val second = before.firstOrNull { it.rank == 2 && it.hasScore && it.exactScore }
        val reply = positionScore(fenAfter, after) ?: return null
        return EvalInfo(
            ply = ply, fenBefore = fenBefore,
            bestMoveUci = best.firstMove, bestCp = best.cp, bestMate = best.mate,
            bestAlternative = best.firstMove, bestAlternativeCp = best.cp,
            secondCp = second?.cp, secondMate = second?.mate,
            playedMoveUci = GameReviewer.playedUci(fenBefore, fenAfter),
            playedCp = reply.cp?.let { -it }, playedMate = reply.mate?.let { -it }
        )
    }
}

/** A review needs every position measured; [positions] lists the indices that are not. */
class IncompleteReviewException(val positions: List<Int>) :
    IllegalStateException("Missing engine values for positions $positions")
