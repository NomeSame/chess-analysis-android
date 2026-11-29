package com.example.chessanalysis.controller

import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.example.chessanalysis.MainActivity
import com.example.chessanalysis.R
import com.example.chessanalysis.audio.SoundManager
import com.example.chessanalysis.data.SettingsRepository
import com.example.chessanalysis.engine.DrawDetector
import com.example.chessanalysis.engine.EngineHolder
import com.example.chessanalysis.engine.LiveAnalyzer
import com.example.chessanalysis.engine.SoundEventDetector
import com.example.chessanalysis.engine.StockfishEngine
import com.example.chessanalysis.model.GameEndReason
import com.example.chessanalysis.state.GameViewModel
import com.example.chessanalysis.ui.ChessBoardView
import com.google.android.material.snackbar.Snackbar

class GamePlayController(
    private val activity: MainActivity,
    private val gameModel: GameViewModel,
    private val chessBoard: ChessBoardView,
    private val soundManager: SoundManager,
    private val settingsRepo: SettingsRepository,
    private val analyzer: LiveAnalyzer,
    private val engine: StockfishEngine,
    private val onLiveGameChanged: () -> Unit = {}
) {
    companion object {
        const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
    }

    private var engineReady: Boolean
        get() = EngineHolder.ready
        set(v) { EngineHolder.ready = v }

    private val clock get() = gameModel.clock
    private val whiteTimeMs get() = clock.remaining(true)
    private val blackTimeMs get() = clock.remaining(false)
    private val clockRunning get() = clock.running
    private val clockHandler = Handler(Looper.getMainLooper())
    private val clockTick = object : Runnable {
        override fun run() {
            if (!clock.running) return
            updateClockDisplay()
            clock.expiredSide()?.let { onTimeout(it); return }
            clockHandler.removeCallbacks(this)
            clockHandler.postDelayed(this, 250)
        }
    }

    fun resumeClockDisplay() {
        if (!clock.active) return
        activity.findViewById<View>(R.id.clockRow).visibility = View.VISIBLE
        clockHandler.removeCallbacks(clockTick)
        clockTick.run()
    }

    fun stopClockDisplay() { clockHandler.removeCallbacks(clockTick) }
    private fun isGameOver(board: ChessBoardView): Boolean =
        board.isCheckmate() || board.isStalemate() ||
        DrawDetector.isFiftyMoves(board.halfMoveClock) ||
        DrawDetector.isInsufficientMaterial(board.board)

    fun initPromotionCallback() {
        chessBoard.onPromotionSelected = promotion@{ fromRow, fromCol, toRow, toCol, pieceType ->
            if (!gameModel.reviewMode && (gameModel.gameOverShown || rejectExpiredMove())) return@promotion
            chessBoard.makeMove(fromRow, fromCol, toRow, toCol, pieceType)
            if (activity.puzzleController.isActive) {
                activity.puzzleController.handlePuzzleMove(fromRow, fromCol, toRow, toCol, pieceType)
            } else if (gameModel.reviewMode) {
                exploreMove(Pair(fromRow, fromCol))
            } else {
                commitMove(Pair(fromRow, fromCol))
                updateGameStatus()
                maybeEngineMove()
            }
        }
    }

    fun tryMove(fromRow: Int, fromCol: Int, toRow: Int, toCol: Int) {
        if (gameModel.gameOverShown && !gameModel.reviewMode) return
        if (!gameModel.reviewMode && rejectExpiredMove()) return
        val piece = chessBoard.board[fromRow][fromCol] ?: return
        val isWhiteTurn = chessBoard.sideToMove == 'w'
        if (!gameModel.reviewMode && gameModel.vsEngine && isWhiteTurn == gameModel.engineIsWhite) {
            chessBoard.clearSelection()
            return
        }
        if (piece.isWhite != isWhiteTurn) {
            chessBoard.clearSelection()
            return
        }
        val target = chessBoard.board[toRow][toCol]
        if (target != null && target.isWhite == piece.isWhite) {
            chessBoard.selectedSq = Pair(toRow, toCol)
            chessBoard.legalMoves = chessBoard.generateLegalMoves(toRow, toCol)
            chessBoard.invalidate()
            return
        }
        val legal = chessBoard.legalMoves
        if (Pair(toRow, toCol) !in legal) {
            chessBoard.clearSelection()
            return
        }
        if (piece.type == 'P' && (toRow == 0 || toRow == 7)) {
            chessBoard.pendingProm = ChessBoardView.PendingPromotion(fromRow, fromCol, toRow, toCol, piece.isWhite)
            chessBoard.invalidate()
            return
        }
        chessBoard.makeMove(fromRow, fromCol, toRow, toCol)
        if (activity.puzzleController.isActive) { activity.puzzleController.handlePuzzleMove(fromRow, fromCol, toRow, toCol); return }
        if (gameModel.reviewMode) { exploreMove(Pair(fromRow, fromCol)); return }
        commitMove(Pair(fromRow, fromCol))
        updateGameStatus()
        maybeEngineMove()
    }

    fun exploreMove(from: Pair<Int, Int>?) {
        activity.analysisController.stopAutoPlay()
        chessBoard.moveBadge = null
        chessBoard.moveBadgeSquare = null
        val fenBefore = gameModel.effectiveLine().getOrNull(gameModel.viewIndex) ?: gameModel.positionHistory.last()
        if (!gameModel.exploring || gameModel.viewIndex <= gameModel.branchIndex) {
            gameModel.branchIndex = gameModel.viewIndex
            gameModel.explorationLine.clear(); gameModel.explorationFrom.clear()
            gameModel.explorationClass.clear(); gameModel.explorationBest.clear()
            gameModel.exploring = true
        } else if (gameModel.viewIndex < gameModel.lastViewIndex()) {
            val keep = gameModel.viewIndex - gameModel.branchIndex
            while (gameModel.explorationLine.size > keep) {
                gameModel.explorationLine.removeAt(gameModel.explorationLine.lastIndex)
                gameModel.explorationFrom.removeAt(gameModel.explorationFrom.lastIndex)
                gameModel.explorationClass.removeAt(gameModel.explorationClass.lastIndex)
                gameModel.explorationBest.removeAt(gameModel.explorationBest.lastIndex)
            }
        }
        gameModel.currentFen = chessBoard.getFen()
        gameModel.explorationLine.add(gameModel.currentFen)
        gameModel.explorationFrom.add(from)
        gameModel.explorationClass.add(null)
        gameModel.explorationBest.add(null)
        gameModel.viewIndex = gameModel.lastViewIndex()
        activity.analysisController.updateResetButton()
        chessBoard.hintSquare = null
        chessBoard.lastMoveFrom = from
        chessBoard.lastMoveTo = gameModel.destSquare(fenBefore, gameModel.currentFen)
        chessBoard.interactionEnabled = true
        if (engineReady) { gameModel.analyzedFen = gameModel.currentFen; analyzer.analyze(gameModel.currentFen) }
        activity.findViewById<TextView>(R.id.tvStatus).text =
            activity.getString(R.string.variation_fmt, gameModel.viewIndex - gameModel.branchIndex)
        if (gameModel.analysisMode || gameModel.liveEvalEnabled)
            activity.analysisController.classifyMoveAsync(fenBefore, gameModel.currentFen, gameModel.explorationLine.lastIndex)
        playPositionSound(fenBefore)
        if (!gameModel.theoryMode) activity.coachController.requestCoachComment()
    }

    fun commitMove(from: Pair<Int, Int>?) {
        gameModel.currentFen = chessBoard.getFen()
        gameModel.positionHistory.add(gameModel.currentFen)
        gameModel.moveFromHistory.add(from)
        gameModel.viewIndex = gameModel.positionHistory.lastIndex
        onLiveGameChanged()
        chessBoard.interactionEnabled = true
        chessBoard.hintSquare = null
        chessBoard.lastMoveFrom = from
        val fenBefore = gameModel.positionHistory.getOrNull(gameModel.positionHistory.lastIndex - 1) ?: ""
        val fenAfter  = gameModel.positionHistory.last()
        chessBoard.lastMoveTo = gameModel.destSquare(fenBefore, fenAfter)
        playMoveSound(SoundEventDetector.detect(fenBefore, fenAfter))
        activity.analysisController.requestAnalysis()
        if (gameModel.liveEvalEnabled && gameModel.positionHistory.size >= 2) {
            chessBoard.moveBadge2 = chessBoard.moveBadge
            chessBoard.moveBadgeSquare2 = chessBoard.moveBadgeSquare
            chessBoard.moveBadge = null
            chessBoard.moveBadgeSquare = null
            activity.analysisController.classifyMoveAsync(
                gameModel.positionHistory[gameModel.positionHistory.size - 2], gameModel.currentFen
            )
        }
        startClockIfNeeded()
        maybeShowGameOver()
        if (!gameModel.theoryMode) activity.coachController.requestCoachComment()
    }

    private fun startClockIfNeeded() {
        if (gameModel.reviewMode || gameModel.analysisMode) return
        val nextWhite = chessBoard.sideToMove == 'w'
        if (!clock.active) {
            if (!settingsRepo.clockEnabled || settingsRepo.clockMinutes <= 0) return
            clock.start(settingsRepo.clockMinutes * 60_000L, !nextWhite)
        }
        clock.movePlayed(nextWhite, settingsRepo.clockIncrement.coerceAtLeast(0) * 1_000L)
        resumeClockDisplay()
    }

    fun resetClock() {
        clock.reset()
        stopClockDisplay()
        activity.findViewById<View>(R.id.clockRow).visibility = View.GONE
    }
    private fun updateClockDisplay() {
        val tvW = activity.findViewById<TextView>(R.id.tvClockWhite)
        val tvB = activity.findViewById<TextView>(R.id.tvClockBlack)
        if (tvW != null) tvW.text = formatTime(whiteTimeMs)
        if (tvB != null) tvB.text = formatTime(blackTimeMs)
        if (tvW != null) tvW.setTextColor(if (clockRunning && chessBoard.sideToMove == 'w') activity.getColor(R.color.accent) else activity.getColor(R.color.text_secondary))
        if (tvB != null) tvB.setTextColor(if (clockRunning && chessBoard.sideToMove == 'b') activity.getColor(R.color.accent) else activity.getColor(R.color.text_secondary))
    }

    private fun formatTime(ms: Long): String {
        val totalSec = (ms / 1000).toInt()
        val min = totalSec / 60
        val sec = totalSec % 60
        return activity.getString(R.string.clock_time_fmt, min, sec)
    }

    private fun rejectExpiredMove(): Boolean {
        val expired = clock.expiredSide() ?: return false
        onTimeout(expired)
        return true
    }

    private fun onTimeout(whiteExpired: Boolean) {
        if (gameModel.gameOverShown) return
        gameModel.gameOverShown = true
        clock.stop()
        showGameOverDialog(winnerWhite = !whiteExpired, reason = GameEndReason.TIMEOUT)
    }

    fun resign() {
        if (gameModel.gameOverShown || gameModel.reviewMode || gameModel.analysisMode) return
        if (chessBoard.setupMode || gameModel.positionHistory.size <= 1) return
        gameModel.gameOverShown = true
        clock.stop()
        showGameOverDialog(winnerWhite = chessBoard.sideToMove != 'w', reason = GameEndReason.RESIGNATION)
    }

    fun maybeEngineMove() {
        if (!gameModel.vsEngine || !engineReady || gameModel.gameOverShown || chessBoard.setupMode ||
            gameModel.reviewMode || gameModel.analysisMode || isGameOver(chessBoard)) return
        if (!StockfishEngine.isValidFenPlacement(gameModel.currentFen)) {
            android.util.Log.w("EngineMove", "Invalid FEN (king count), not sending to engine: ${gameModel.currentFen}")
            Snackbar.make(chessBoard, R.string.invalid_position_for_engine, Snackbar.LENGTH_LONG).show()
            return
        }
        val engineToMove = (chessBoard.sideToMove == 'w') == gameModel.engineIsWhite
        if (!engineToMove) return
        activity.findViewById<TextView>(R.id.tvStatus).text = activity.getString(R.string.engine_thinking)
        val requestedFen = gameModel.currentFen
        analyzer.requestMove(requestedFen, gameModel.gameElo, StockfishEngine.MAX_ELO) { uci ->
            activity.runOnUiThread {
                if (!activity.isDestroyed && !activity.isFinishing && gameModel.vsEngine &&
                    !gameModel.reviewMode && !chessBoard.setupMode && !gameModel.gameOverShown &&
                    gameModel.currentFen == requestedFen) applyEngineMove(uci)
            }
        }
    }

    fun applyEngineMove(uci: String?) {
        if (gameModel.gameOverShown || rejectExpiredMove()) return
        if (uci == null || !Regex("[a-h][1-8][a-h][1-8][qrbn]?").matches(uci)) { updateGameStatus(); return }
        val fromCol = uci[0] - 'a'
        val fromRow = '8' - uci[1]
        val toCol = uci[2] - 'a'
        val toRow = '8' - uci[3]
        val promo = if (uci.length >= 5) uci[4].uppercaseChar() else null
        val piece = chessBoard.board[fromRow][fromCol] ?: return
        if (piece.isWhite != (chessBoard.sideToMove == 'w') ||
            toRow to toCol !in chessBoard.generateLegalMoves(fromRow, fromCol)) return
        chessBoard.makeMove(fromRow, fromCol, toRow, toCol, promo)
        commitMove(Pair(fromRow, fromCol))
        updateGameStatus()
    }

    fun playMoveSound(isCapture: Boolean, isCastle: Boolean, isCheck: Boolean, isCheckmate: Boolean) {
        soundManager.playMoveSound(isCapture, isCastle, isCheck, isCheckmate)
    }

    fun playMoveSound(event: SoundEventDetector.SoundEvent) {
        soundManager.playMoveSound(
            event == SoundEventDetector.SoundEvent.CAPTURE,
            event == SoundEventDetector.SoundEvent.CASTLE,
            event == SoundEventDetector.SoundEvent.CHECK || event == SoundEventDetector.SoundEvent.CHECKMATE,
            event == SoundEventDetector.SoundEvent.CHECKMATE
        )
    }

    fun maybeShowGameOver() {
        if (gameModel.gameOverShown) return
        when {
            chessBoard.isCheckmate() -> {
                gameModel.gameOverShown = true
                showGameOverDialog(winnerWhite = chessBoard.sideToMove != 'w', reason = GameEndReason.CHECKMATE)
            }
            chessBoard.isStalemate() -> {
                gameModel.gameOverShown = true; showDrawDialog()
            }
            DrawDetector.isFiftyMoves(chessBoard.halfMoveClock) -> {
                gameModel.gameOverShown = true; showDrawDialog()
            }
            DrawDetector.isThreefoldRepetition(gameModel.positionHistory) -> {
                gameModel.gameOverShown = true; showDrawDialog()
            }
            DrawDetector.isInsufficientMaterial(chessBoard.board) -> {
                gameModel.gameOverShown = true; showDrawDialog()
            }
        }
    }

    private fun showDrawDialog() {
        clock.stop()
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.stalemate)
            .setMessage(R.string.stalemate)
            .setCancelable(true)
            .setPositiveButton(R.string.start_analyzation) { d, _ -> d.dismiss(); activity.analysisController.startAnalysis() }
            .setNegativeButton(R.string.review_board) { d, _ -> d.dismiss(); activity.analysisController.enterReviewMode() }
            .show()
    }

    fun showGameOverDialog(winnerWhite: Boolean, reason: GameEndReason) {
        clock.stop()
        stopClockDisplay()
        val color = activity.getString(if (winnerWhite) R.string.color_white else R.string.color_black)
        val message = activity.getString(R.string.won_by_fmt, color, activity.getString(reason.nameRes))
        MaterialAlertDialogBuilder(activity)
            .setTitle(message)
            .setMessage(message)
            .setCancelable(true)
            .setPositiveButton(R.string.start_analyzation) { d, _ -> d.dismiss(); activity.analysisController.startAnalysis() }
            .setNegativeButton(R.string.review_board) { d, _ -> d.dismiss(); activity.analysisController.enterReviewMode() }
            .show()
    }

    fun updateGameStatus() {
        activity.findViewById<TextView>(R.id.tvStatus).text = when {
            chessBoard.isCheckmate() -> {
                val winner = activity.getString(if (chessBoard.sideToMove == 'w') R.string.color_black else R.string.color_white)
                activity.getString(R.string.checkmate_fmt, winner)
            }
            chessBoard.isStalemate() -> activity.getString(R.string.stalemate)
            chessBoard.isInCheck(chessBoard.sideToMove == 'w') -> activity.getString(R.string.check)
            else -> activity.getString(R.string.ready)
        }
    }

    fun renderRestoredLiveSession() {
        chessBoard.interactionEnabled = true
        activity.analysisController.updateResetButton()
        settingsRepo.clockEnabled = false
        resetClock()
        activity.findViewById<TextView>(R.id.tvEloLevel)?.apply {
            if (gameModel.vsEngine) {
                text = activity.getString(R.string.engine_strength_fmt, SettingsRepository.eloLabel(gameModel.gameElo))
                visibility = View.VISIBLE
            } else {
                visibility = View.GONE
            }
        }
        updateGameStatus()
        activity.analysisController.requestAnalysis()
    }

    fun newGame() {
        activity.analysisController.hideReviewUi()
        activity.puzzleController.onReviewClosed()
        gameModel.vsEngine = false
        settingsRepo.clockEnabled = false
        resetClock()
        activity.findViewById<android.widget.TextView>(R.id.tvEloLevel)?.visibility = View.GONE
        gameModel.currentFen = START_FEN
        chessBoard.setFen(gameModel.currentFen)
        chessBoard.evalScore = 0f
        chessBoard.hintSquare = null
        gameModel.resetHistory(gameModel.currentFen)
        activity.analysisController.updateResetButton()
        onLiveGameChanged()
        activity.analysisController.requestAnalysis()
        updateGameStatus()
    }

    fun undoMove() {
        if (chessBoard.setupMode || gameModel.positionHistory.size <= 1) return
        if (gameModel.exploring && gameModel.viewIndex > gameModel.branchIndex) {
            if (gameModel.explorationLine.size == 1) {
                activity.analysisController.onResetView()
                return
            }
            gameModel.explorationLine.removeAt(gameModel.explorationLine.lastIndex)
            gameModel.explorationFrom.removeAt(gameModel.explorationFrom.lastIndex)
            gameModel.explorationClass.removeAt(gameModel.explorationClass.lastIndex)
            gameModel.explorationBest.removeAt(gameModel.explorationBest.lastIndex)
            gameModel.viewIndex--
            gameModel.currentFen = gameModel.explorationLine.last()
            activity.analysisController.updateResetButton()
            chessBoard.setFen(gameModel.currentFen)
            chessBoard.hintSquare = null
            chessBoard.moveBadge = null
            chessBoard.moveBadgeSquare = null
            chessBoard.moveBadge2 = null
            chessBoard.moveBadgeSquare2 = null
            chessBoard.lastMoveFrom = gameModel.effectiveFrom().getOrNull(gameModel.viewIndex)
            chessBoard.lastMoveTo = null
            chessBoard.interactionEnabled = true
            activity.analysisController.requestAnalysis()
            updateGameStatus()
            val fb = gameModel.effectiveLine().getOrNull(gameModel.viewIndex - 1)
            playPositionSound(fb)
            if (!gameModel.theoryMode) activity.coachController.requestCoachComment()
            return
        }
        if (gameModel.reviewMode || gameModel.analysisMode) return
        if (!gameModel.undoMove(gameModel.vsEngine, gameModel.engineIsWhite)) return
        onLiveGameChanged()
        chessBoard.hintSquare = null
        chessBoard.moveBadge = null
        chessBoard.moveBadgeSquare = null
        chessBoard.moveBadge2 = null
        chessBoard.moveBadgeSquare2 = null
        chessBoard.lastMoveFrom = gameModel.moveFromHistory.last()
        chessBoard.lastMoveTo = null
        chessBoard.setFen(gameModel.currentFen)
        chessBoard.interactionEnabled = !chessBoard.setupMode
        activity.analysisController.requestAnalysis()
        updateGameStatus()
        val fb = gameModel.positionHistory.getOrNull(gameModel.positionHistory.lastIndex - 1)
        playPositionSound(fb)
        if (!gameModel.theoryMode) activity.coachController.requestCoachComment()
    }

    fun playPositionSound(fenBefore: String? = null) {
        val fenB = fenBefore ?: return
        // Same event detection as commitMove: the sound depends only on the two positions, so
        // forward navigation, backward navigation and undo of the same move all report the same event.
        playMoveSound(SoundEventDetector.detect(fenB, chessBoard.getFen()))
    }

    /** 1st tap: piece of the engine's best move, 2nd: arrow to its target square, 3rd: off. */
    fun toggleHint() = chessBoard.advanceHint(gameModel.bestMoveUci)
}
