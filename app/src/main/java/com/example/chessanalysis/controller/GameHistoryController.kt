package com.example.chessanalysis.controller

import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.example.chessanalysis.MainActivity
import com.example.chessanalysis.R
import com.example.chessanalysis.data.GameHistoryManager
import com.example.chessanalysis.data.GameRecord
import com.example.chessanalysis.data.SettingsRepository
import com.example.chessanalysis.engine.EngineHolder
import com.example.chessanalysis.engine.GameReviewSnapshotMapper
import com.example.chessanalysis.model.MoveClass
import com.example.chessanalysis.state.GameViewModel
import com.example.chessanalysis.ui.ChessBoardView
import com.google.android.material.snackbar.Snackbar

class GameHistoryController(
    private val activity: MainActivity,
    private val gameModel: GameViewModel,
    private val chessBoard: ChessBoardView,
    private val settingsRepo: SettingsRepository
) {
    fun refreshGameHistoryList() {
        val records = GameHistoryManager.loadAll(activity)
        activity.findViewById<View>(R.id.tvHistoryEmpty).visibility =
            if (records.isEmpty()) View.VISIBLE else View.GONE
        if (records.isEmpty()) {
            activity.tvGameHistoryHeader.visibility = View.GONE
            activity.lvGameHistory.visibility = View.GONE
            return
        }
        activity.tvGameHistoryHeader.visibility = View.VISIBLE
        activity.lvGameHistory.visibility = View.VISIBLE
        activity.lvGameHistory.removeAllViews()
        records.forEachIndexed { pos, rec ->
            val date = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                .format(java.util.Date(rec.timestamp))
            val result = rec.result ?: "\u2014"
            val names = if (rec.blackName != null && rec.whiteName != null)
                "| ${rec.blackName} vs ${rec.whiteName} |" else "|-|"
            val d = activity.resources.displayMetrics.density
            val pad = (16 * d).toInt()
            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_card_tap)
                setPadding(pad, pad, pad, pad)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (8 * d).toInt() }
                addView(TextView(activity).apply {
                    text = if (rec.whiteName != null && rec.blackName != null)
                        "${rec.whiteName} – ${rec.blackName}" else date
                    setTextColor(activity.getColor(R.color.text_primary))
                    textSize = 16f
                })
                addView(TextView(activity).apply {
                    val acc = rec.accuracy?.let {
                        "%.0f%% / %.0f%%".format(it["white"] ?: 0.0, it["black"] ?: 0.0)
                    }
                    text = listOfNotNull(
                        date, rec.result, activity.getString(R.string.moves_fmt, rec.fens.size - 1), acc
                    ).joinToString("  ·  ")
                    setTextColor(activity.getColor(R.color.text_secondary))
                    textSize = 14f
                })
                setOnClickListener { loadGame(records[pos]) }
                setOnLongClickListener {
                    MaterialAlertDialogBuilder(activity)
                        .setTitle(R.string.delete_game_title)
                        .setMessage(
                            (if (rec.whiteName != null && rec.blackName != null) "${rec.whiteName} – ${rec.blackName}\n" else "") +
                                "$date  ·  ${activity.getString(R.string.moves_fmt, rec.fens.size - 1)}"
                        )
                        .setPositiveButton(R.string.saved_game_delete) { _, _ -> GameHistoryManager.deleteGame(activity, rec.id); refreshGameHistoryList() }
                        .setNegativeButton(R.string.saved_game_cancel, null)
                        .show()
                    true
                }
            }
            activity.lvGameHistory.addView(card)
        }
    }

    fun loadGame(rec: GameRecord) {
        activity.gamePlayController.resetClock()
        activity.puzzleController.onReviewClosed()
        activity.navigation.showBoard()
        chessBoard.setupMode = false
        activity.btnSetup.text = activity.getString(R.string.setup_board)
        gameModel.vsEngine = false
        activity.analysisController.exitAnalysisView()
        gameModel.positionHistory.clear()
        gameModel.moveFromHistory.clear()
        gameModel.positionHistory.addAll(rec.fens)
        gameModel.moveFromHistory.addAll(rec.moveFrom)
        gameModel.currentFen = rec.fens.last()
        gameModel.viewIndex = 0
        gameModel.gameOverShown = false
        gameModel.currentPgnGame = null
        gameModel.liveSessionActive = false
        activity.analysisController.lastReview = null
        val storedReview = rec.review?.let(GameReviewSnapshotMapper::restore)
        if (storedReview != null) {
            activity.analysisController.lastReview = storedReview
            activity.analysisController.enterAnalysisView()
        } else {
            activity.analysisController.enterReviewMode()
            if (rec.accuracy != null && rec.counts != null && EngineHolder.ready) {
                // Older history entries predate per-ply snapshots. Analyze once, then autoSaveGame()
                // upgrades the matching record so subsequent opens are immediate.
                activity.analysisController.startAnalysis()
            } else {
                activity.tvStatus.text = activity.getString(R.string.loaded_game_fmt, java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(rec.timestamp)))
            }
        }
    }

    fun autoSaveGame() {
        if (gameModel.positionHistory.size < 2) return
        val result = when {
            chessBoard.isCheckmate() -> {
                val winner = chessBoard.sideToMove != 'w'
                if (winner) "1-0" else "0-1"
            }
            chessBoard.isStalemate() -> "\u00BD-\u00BD"
            else -> null
        }
        val pgnTags = activity.gameModel.currentPgnGame?.tags
        val whiteName = pgnTags?.get("White")
        val blackName = pgnTags?.get("Black")
        val review = activity.analysisController.lastReview
        val accuracy = review?.let {
            mapOf("white" to (it.accuracy[true] ?: 0.0), "black" to (it.accuracy[false] ?: 0.0))
        }
        val counts = review?.let {
            fun Map<MoveClass, Int>.toStrMap(): Map<String, Int> = mapKeys { it.key.name }
            mapOf(
                "white" to (it.counts[true]?.toStrMap() ?: emptyMap()),
                "black" to (it.counts[false]?.toStrMap() ?: emptyMap())
            )
        }
        val depth = settingsRepo.analysisDepth
        val fens = gameModel.positionHistory.toList()
        val moveFrom = gameModel.moveFromHistory.toList()
        val updated = GameHistoryManager.updateGame(
            context = activity,
            fens = fens,
            moveFrom = moveFrom,
            depth = depth,
            result = result,
            accuracy = accuracy,
            counts = counts,
            whiteName = whiteName,
            blackName = blackName,
            review = review?.let(GameReviewSnapshotMapper::snapshot)
        )
        if (updated) {
            Snackbar.make(chessBoard, R.string.analysis_updated, Snackbar.LENGTH_SHORT).show()
        } else {
            GameHistoryManager.saveGame(
                context = activity,
                fens = fens,
                moveFrom = moveFrom,
                depth = depth,
                result = result,
                accuracy = accuracy,
                counts = counts,
                whiteName = whiteName,
                blackName = blackName,
                review = review?.let(GameReviewSnapshotMapper::snapshot)
            )
            android.widget.Toast.makeText(activity, R.string.game_saved, android.widget.Toast.LENGTH_SHORT).show()
        }
        refreshGameHistoryList()
    }
}
