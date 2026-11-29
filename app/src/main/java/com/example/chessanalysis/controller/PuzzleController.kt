package com.example.chessanalysis.controller

import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import androidx.lifecycle.ViewModelProvider
import com.example.chessanalysis.MainActivity
import com.example.chessanalysis.R
import com.example.chessanalysis.state.GameViewModel
import com.example.chessanalysis.state.PuzzleDownloadViewModel
import com.example.chessanalysis.data.Puzzle
import com.example.chessanalysis.data.PuzzleManager
import com.example.chessanalysis.data.PuzzleThemeGroup
import com.example.chessanalysis.data.SettingsRepository
import com.example.chessanalysis.audio.SoundManager
import com.example.chessanalysis.engine.LiveAnalyzer
import com.example.chessanalysis.engine.PuzzleSession
import com.example.chessanalysis.engine.SanFormatter
import com.example.chessanalysis.ui.ChessBoardView
import com.google.android.material.slider.RangeSlider
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Job

class PuzzleController(
    private val activity: MainActivity,
    private val gameModel: GameViewModel,
    private val chessBoard: ChessBoardView,
    private val settingsRepo: SettingsRepository,
    private val soundManager: SoundManager,
    private val analyzer: LiveAnalyzer
) {
    private var puzzleManager: PuzzleManager? = null
    private var loader: PuzzleLoadController? = null
    private var puzzleMode = false
    private var session: PuzzleSession? = null
    private var nextCandidate = 0
    private var flipBefore = false
    private var pendingReply: Runnable? = null
    private var puzzleCandidates: List<Puzzle> = emptyList()
    private var puzzleCountLimit = 10
    private var puzzleCountInfinite = true
    private var puzzleCountRemaining = -1
    private var puzzlesSolvedInSession = 0
    private lateinit var tvPuzzleRating: TextView
    private lateinit var tvPuzzleSide: TextView
    private lateinit var tvPuzzleTheme: TextView
    private lateinit var tvPuzzleGoal: TextView
    private lateinit var tvPuzzleFeedback: TextView
    private lateinit var btnPuzzleSkip: Button
    private lateinit var btnPuzzleHint: Button
    private lateinit var btnPuzzleResume: Button
    /** A puzzle is shown in the review; the session (candidates, counter) waits to be resumed. */
    private var pausedForReview = false
    private var reviewedStartFen: String? = null

    val isActive: Boolean get() = puzzleMode
    internal val activeSession: PuzzleSession? get() = session
    internal val canResumeAfterReview: Boolean get() = pausedForReview

    internal companion object {
        const val REPLY_DELAY_MS = 500L

        /** A limited session ends once its last puzzle was played; an infinite one never does. */
        fun sessionFinished(remaining: Int, infinite: Boolean): Boolean = remaining == 0 && !infinite
    }

    fun init() {
        puzzleManager = PuzzleManager(activity)
        val downloads = ViewModelProvider(activity)[PuzzleDownloadViewModel::class.java]
        loader = PuzzleLoadController(activity, downloads).also { it.observeDownload() }
        tvPuzzleRating = activity.findViewById(R.id.tvPuzzleRating)
        tvPuzzleSide = activity.findViewById(R.id.tvPuzzleSide)
        tvPuzzleTheme = activity.findViewById(R.id.tvPuzzleTheme)
        tvPuzzleGoal = activity.findViewById(R.id.tvPuzzleGoal)
        tvPuzzleFeedback = activity.findViewById(R.id.tvPuzzleFeedback)
        btnPuzzleSkip = activity.findViewById(R.id.btnPuzzleSkip)
        btnPuzzleSkip.setOnClickListener { skipPuzzle() }
        btnPuzzleHint = activity.findViewById(R.id.btnPuzzleHint)
        btnPuzzleHint.setOnClickListener { showHint() }
        btnPuzzleResume = activity.findViewById(R.id.btnPuzzleResume)
        btnPuzzleResume.setOnClickListener { resumeAfterReview() }
        activity.findViewById<View>(R.id.btnPuzzles).setOnClickListener { showPuzzleSetupDialog() }
    }

    fun showPuzzleSetupDialog() {
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val p = (20 * resources.displayMetrics.density).toInt()
            setPadding(p, p / 2, p, p / 2)
        }

        container.addView(TextView(activity).apply {
            text = activity.getString(R.string.puzzle_elo_min) + " — " + activity.getString(R.string.puzzle_elo_max)
            setTextColor(activity.getColor(R.color.text_primary))
            textSize = 15f
        })

        val eloSlider = RangeSlider(activity).apply {
            setValueFrom(600f)
            setValueTo(3600f)
            setValues(600f, 3600f)
            setStepSize(100f)
        }
        container.addView(eloSlider)

        val tvElo = TextView(activity).apply {
            text = "600 — 3600"
            setTextColor(activity.getColor(R.color.text_secondary))
            textSize = 13f
        }
        container.addView(tvElo)
        eloSlider.addOnChangeListener { _, _, _ ->
            tvElo.text = "${eloSlider.values[0].toInt()} — ${eloSlider.values[1].toInt()}"
        }

        // Puzzle count
        container.addView(TextView(activity).apply {
            text = activity.getString(R.string.puzzle_count)
            setTextColor(activity.getColor(R.color.text_primary))
            textSize = 15f
            setPadding(0, 16, 0, 4)
        })
        val countSwitch = com.google.android.material.materialswitch.MaterialSwitch(activity).apply {
            text = activity.getString(R.string.puzzle_count_infinite)
            isChecked = puzzleCountInfinite
            setTextColor(activity.getColor(R.color.text_primary))
        }
        container.addView(countSwitch)
        val tvCount = TextView(activity).apply {
            text = if (puzzleCountInfinite) "∞" else puzzleCountLimit.toString()
            setTextColor(activity.getColor(R.color.text_secondary))
            textSize = 13f
        }
        container.addView(tvCount)
        val countSlider = SeekBar(activity).apply {
            max = 19 // 5..100 step 5 → 20 Stufen
            progress = ((puzzleCountLimit - 5) / 5).coerceIn(0, 19)
            isEnabled = !puzzleCountInfinite
        }
        countSlider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                puzzleCountLimit = 5 + p * 5
                tvCount.text = puzzleCountLimit.toString()
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })
        countSwitch.setOnCheckedChangeListener { _, isChecked ->
            puzzleCountInfinite = isChecked
            countSlider.isEnabled = !isChecked
            tvCount.text = if (isChecked) "∞" else puzzleCountLimit.toString()
        }
        container.addView(countSlider)

        container.addView(TextView(activity).apply {
            text = activity.getString(R.string.puzzle_themes)
            setTextColor(activity.getColor(R.color.text_primary))
            textSize = 15f
            setPadding(0, 16, 0, 4)
        })

        val themeCbs = mutableMapOf<PuzzleThemeGroup, android.widget.CheckBox>()
        LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(com.google.android.material.button.MaterialButton(activity, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                text = activity.getString(R.string.puzzle_select_all)
                setOnClickListener { themeCbs.values.forEach { it.isChecked = true } }
            })
            addView(com.google.android.material.button.MaterialButton(activity, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                text = activity.getString(R.string.puzzle_deselect_all)
                setOnClickListener { themeCbs.values.forEach { it.isChecked = false } }
            })
        }.also { container.addView(it) }

        for (group in PuzzleThemeGroup.entries) {
            val cb = android.widget.CheckBox(activity).apply {
                text = activity.getString(group.displayNameRes)
                isChecked = true
                setTextColor(activity.getColor(R.color.text_primary))
            }
            themeCbs[group] = cb
            container.addView(cb)
        }

        val scroll = android.widget.ScrollView(activity).apply { addView(container) }

        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.puzzle_setup_title)
            .setView(scroll)
            .setPositiveButton(R.string.puzzle_start) { _, _ ->
                val vals = eloSlider.values
                val groups = themeCbs.filter { it.value.isChecked }.keys
                startPuzzle(vals[0].toInt(), vals[1].toInt(), groups)
            }
            .setNeutralButton(R.string.puzzle_load_more) { _, _ -> downloadMorePuzzles() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Selects the candidates in the background (cancellable), then enters the first puzzle. */
    internal fun startPuzzle(eloMin: Int, eloMax: Int, enabledGroups: Set<PuzzleThemeGroup>): Job? {
        val pm = puzzleManager ?: return null
        val boardFen = chessBoard.getFen()
        val line = gameModel.effectiveLine().toList()
        val viewIndex = gameModel.viewIndex
        val modes = listOf(chessBoard.setupMode, gameModel.reviewMode, gameModel.analysisMode, gameModel.vsEngine)
        return loader?.load({ onProgress, isCancelled ->
            pm.selectPuzzles(eloMin, eloMax, enabledGroups, onProgress = onProgress, isCancelled = isCancelled)
        }) { candidates ->
            // A legal move (or a setup edit) need not close a review. Never take over a board
            // the user changed while the background selection was running.
            if (chessBoard.getFen() == boardFen && gameModel.effectiveLine() == line &&
                gameModel.viewIndex == viewIndex &&
                listOf(chessBoard.setupMode, gameModel.reviewMode, gameModel.analysisMode, gameModel.vsEngine) == modes) {
                beginSession(candidates)
            }
        }
    }

    private fun beginSession(candidates: List<Puzzle>) {
        puzzleCandidates = candidates
        if (puzzleCandidates.isEmpty()) {
            Snackbar.make(activity.findViewById(R.id.drawerLayout), R.string.puzzle_none_found, Snackbar.LENGTH_LONG).show()
            return
        }
        puzzleCountRemaining = if (puzzleCountInfinite) -1 else puzzleCountLimit
        puzzlesSolvedInSession = 0
        nextCandidate = 0
        enterPuzzleMode(takeNextPuzzle())
    }

    /** The candidates are shuffled, so walking through them never repeats a puzzle early. */
    private fun takeNextPuzzle(): Puzzle = puzzleCandidates[nextCandidate++ % puzzleCandidates.size]

    internal fun enterPuzzleMode(puzzle: Puzzle) {
        activity.gamePlayController.resetClock()
        if (chessBoard.setupMode) {
            chessBoard.setupMode = false
            activity.findViewById<Button>(R.id.btnSetupMode).text = activity.getString(R.string.setup_board)
        }
        activity.navigation.showBoard()
        cancelReply()
        if (!puzzleMode) {
            flipBefore = chessBoard.flipBoard
            activity.analysisController.exitReviewMode()
        }
        gameModel.vsEngine = false
        puzzleMode = true
        val current = PuzzleSession(puzzle)
        session = current
        puzzleManager?.recordAttempt(puzzle.id)
        if (puzzleCountRemaining > 0) puzzleCountRemaining--
        setPuzzleChrome(true)
        chessBoard.flipBoard = !current.userIsWhite
        showCurrentPosition()
        val side = activity.getString(if (current.userIsWhite) R.string.color_white else R.string.color_black)
        tvPuzzleSide.text = activity.getString(R.string.puzzle_you_play_fmt, side)
        tvPuzzleGoal.text = activity.getString(R.string.puzzle_goal_fmt, goalText(current))
        val themeNames = puzzle.themes.mapNotNull { PuzzleThemeGroup.fromTheme(it)?.displayNameRes }
            .distinct().map { activity.getString(it) }
        tvPuzzleTheme.text = themeNames.joinToString(", ")
        tvPuzzleRating.text = activity.getString(R.string.puzzle_rating_fmt, puzzle.rating)
        for (v in puzzleViews()) v.visibility = View.VISIBLE
        if (themeNames.isEmpty() || !settingsRepo.puzzleShowTheme) tvPuzzleTheme.visibility = View.GONE
        showFeedback(yourMoveText(current), R.color.text_primary)
        activity.analysisController.updateResetButton()
        chessBoard.interactionEnabled = true
        activity.findViewById<TextView>(R.id.tvStatus).text = activity.getString(R.string.puzzles)
    }

    private fun puzzleViews(): List<View> = listOf(
        tvPuzzleSide, tvPuzzleGoal, tvPuzzleTheme, tvPuzzleRating, tvPuzzleFeedback, btnPuzzleSkip, btnPuzzleHint
    )

    private fun goalText(s: PuzzleSession): String = when (s.goal) {
        PuzzleSession.Goal.MATE_IN_N -> activity.getString(R.string.puzzle_goal_mate_in_fmt, s.mateIn)
        PuzzleSession.Goal.MATE -> activity.getString(R.string.puzzle_goal_mate)
        PuzzleSession.Goal.DECISIVE -> activity.getString(R.string.puzzle_goal_decisive)
        PuzzleSession.Goal.ADVANTAGE -> activity.getString(R.string.puzzle_goal_advantage)
        PuzzleSession.Goal.EQUALITY -> activity.getString(R.string.puzzle_goal_equality)
        PuzzleSession.Goal.BEST_MOVE -> activity.getString(R.string.puzzle_goal_best)
    }

    private fun yourMoveText(s: PuzzleSession): String =
        activity.getString(R.string.puzzle_your_turn_fmt, s.currentUserMove, s.userMoveCount)

    private fun showFeedback(text: String, colorRes: Int) {
        tvPuzzleFeedback.text = text
        tvPuzzleFeedback.setTextColor(activity.getColor(colorRes))
    }

    /** Board after all moves played so far, with the opponent's last move highlighted. */
    private fun showCurrentPosition() {
        val s = session ?: return
        puzzleManager?.applyPuzzleMoves(chessBoard, s.puzzle, s.index)
        highlight(s.puzzle.solutionUci[s.index - 1])
        chessBoard.hintSquare = null
        chessBoard.interactionEnabled = true
        chessBoard.invalidate()
    }

    private fun highlight(uci: String) {
        chessBoard.lastMoveFrom = Pair(8 - (uci[1] - '0'), uci[0] - 'a')
        chessBoard.lastMoveTo = Pair(8 - (uci[3] - '0'), uci[2] - 'a')
    }

    private fun cancelReply() {
        pendingReply?.let { chessBoard.removeCallbacks(it) }
        pendingReply = null
    }

    private fun leavePuzzleViews() {
        cancelReply()
        puzzleMode = false
        session = null
        chessBoard.flipBoard = flipBefore
        for (v in puzzleViews()) v.visibility = View.GONE
        setPuzzleChrome(false)
    }

    fun close() { cancelReply(); onReviewClosed() }

    fun exitPuzzleMode() {
        leavePuzzleViews()
        activity.gamePlayController.newGame()
        activity.navigation.showTraining()
    }

    private fun setPuzzleChrome(puzzle: Boolean) {
        val homeRows = listOf(
            R.id.navButtonsRow, R.id.homeActionsRow, R.id.savedGameActionsRow,
            R.id.historyHeaderRow, R.id.historyImportRow, R.id.btnExportPgnHistory
        )
        if (puzzle) {
            for (id in homeRows) activity.findViewById<View>(id).visibility = View.GONE
            activity.findViewById<View>(R.id.moveBarsContainer).visibility = View.GONE
            activity.findViewById<View>(R.id.lvGameHistory).visibility = View.GONE
            activity.findViewById<View>(R.id.coachPanel).visibility = View.GONE
            activity.findViewById<View>(R.id.evalChart).visibility = View.GONE
            activity.findViewById<View>(R.id.countsPanel).visibility = View.GONE
            activity.findViewById<View>(R.id.llAnalysisProgress).visibility = View.GONE
            activity.findViewById<View>(R.id.moveListRecycler).visibility = View.GONE
            activity.findViewById<View>(R.id.btnExportPgn).visibility = View.GONE
            chessBoard.showEvalBar = false
            chessBoard.bestMoveArrow = null
            chessBoard.hintSquare = null
            analyzer.idle()
        } else {
            for (id in homeRows) activity.findViewById<View>(id).visibility = View.VISIBLE
            val showMoveBars = settingsRepo.moveBarsEnabled
            activity.findViewById<View>(R.id.moveBarsContainer).visibility =
                if (showMoveBars) View.VISIBLE else View.GONE
            chessBoard.showEvalBar = settingsRepo.evalBarEnabled
            activity.historyController.refreshGameHistoryList()
        }
    }

    /** Called after the user's move is already on the board. */
    fun handlePuzzleMove(fromRow: Int, fromCol: Int, toRow: Int, toCol: Int, promotion: Char? = null) {
        val s = session ?: return
        val uci = "${'a' + fromCol}${8 - fromRow}${'a' + toCol}${8 - toRow}${promotion?.lowercase() ?: ""}"
        val step = s.currentUserMove
        when (val result = s.submit(uci, chessBoard.isCheckmate())) {
            PuzzleSession.Result.Wrong -> {
                val played = chessBoard.formatUciMove(uci)
                showCurrentPosition()
                showFeedback(activity.getString(R.string.puzzle_failed), R.color.danger)
                showPuzzleWrongPopup(played)
            }
            PuzzleSession.Result.Solved -> {
                highlight(uci)
                playPuzzleSound()
                chessBoard.interactionEnabled = false
                chessBoard.hintSquare = null
                if (!s.failed) puzzleManager?.recordSolve(s.puzzle.id)
                showFeedback(
                    activity.getString(if (s.failed) R.string.puzzle_solved_after_fail else R.string.puzzle_complete),
                    if (s.failed) R.color.accent else R.color.positive
                )
                showPuzzleCompletePopup(s)
            }
            is PuzzleSession.Result.Continue -> {
                highlight(uci)
                playPuzzleSound()
                chessBoard.interactionEnabled = false
                chessBoard.hintSquare = null
                showFeedback(activity.getString(R.string.puzzle_correct_reply_fmt, step, s.userMoveCount), R.color.positive)
                val reply = Runnable {
                    pendingReply = null
                    if (session !== s) return@Runnable
                    val r = result.reply
                    chessBoard.makeMove(8 - (r[1] - '0'), r[0] - 'a', 8 - (r[3] - '0'), r[2] - 'a', r.getOrNull(4)?.uppercaseChar())
                    highlight(r)
                    playPuzzleSound()
                    chessBoard.interactionEnabled = true
                    showFeedback(yourMoveText(s), R.color.text_primary)
                }
                pendingReply = reply
                chessBoard.postDelayed(reply, REPLY_DELAY_MS)
            }
        }
    }

    private fun showPuzzleWrongPopup(played: String) {
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.puzzle_failed)
            .setMessage(activity.getString(R.string.puzzle_failed_msg_fmt, played))
            .setCancelable(false)
            .setPositiveButton(R.string.puzzle_try_again) { _, _ ->
                session?.let { showFeedback(yourMoveText(it), R.color.text_primary) }
            }
            .setNeutralButton(R.string.puzzle_give_up) { _, _ -> showPuzzleGiveUp() }
            .setNegativeButton(R.string.puzzle_back) { _, _ -> exitPuzzleMode() }
            .show()
    }

    private fun showPuzzleCompletePopup(s: PuzzleSession) {
        if (!s.failed) puzzlesSolvedInSession++
        val total = puzzleCandidates.size
        val msg = activity.getString(R.string.puzzle_progress_fmt, puzzlesSolvedInSession, total)
        val remainingText = if (puzzleCountRemaining > 0)
            "\n${activity.getString(R.string.puzzle_remaining_fmt, puzzleCountRemaining)}" else ""
        MaterialAlertDialogBuilder(activity)
            .setTitle(if (s.failed) R.string.puzzle_solved_after_fail else R.string.puzzle_complete)
            .setMessage(msg + remainingText)
            .setCancelable(false)
            .setPositiveButton(
                if (sessionFinished(puzzleCountRemaining, puzzleCountInfinite)) R.string.puzzle_finish else R.string.puzzle_next
            ) { _, _ -> advanceOrFinish() }
            .setNeutralButton(R.string.puzzle_review) { _, _ -> reviewCurrentPuzzle() }
            .setNegativeButton(R.string.puzzle_back) { _, _ -> exitPuzzleMode() }
            .show()
    }

    private fun solutionFens(puzzle: Puzzle): List<String> {
        val scratch = ChessBoardView(activity).apply { setFen(puzzle.fen) }
        return listOf(scratch.getFen()) + puzzle.solutionUci.map { uci ->
            scratch.makeMove(8 - (uci[1] - '0'), uci[0] - 'a', 8 - (uci[3] - '0'), uci[2] - 'a', uci.getOrNull(4)?.uppercaseChar())
            scratch.getFen()
        }
    }

    private fun showPuzzleGiveUp() {
        val s = session ?: return
        s.markFailed()
        val fens = solutionFens(s.puzzle)
        val text = (1 until s.puzzle.solutionUci.size).joinToString("  ") { i ->
            val san = SanFormatter.fromPositions(fens[i], fens[i + 1]) ?: s.puzzle.solutionUci[i]
            if (i % 2 == 1) "${(i + 1) / 2}. $san" else "($san)"
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.puzzle_give_up)
            .setMessage(text)
            .setCancelable(false)
            .setPositiveButton(R.string.puzzle_next) { _, _ -> advanceOrFinish() }
            .setNeutralButton(R.string.puzzle_review) { _, _ -> reviewCurrentPuzzle() }
            .setNegativeButton(R.string.puzzle_retry) { _, _ ->
                showCurrentPosition()
                showFeedback(yourMoveText(s), R.color.text_primary)
            }
            .show()
    }

    private fun advanceOrFinish() {
        if (sessionFinished(puzzleCountRemaining, puzzleCountInfinite)) exitPuzzleMode() else enterPuzzleMode(takeNextPuzzle())
    }

    /** Leaves the puzzle review and continues the session with the next puzzle (or finishes it). */
    internal fun resumeAfterReview() {
        if (!pausedForReview) return
        val stillOnPuzzle = gameModel.positionHistory.firstOrNull() == reviewedStartFen
        onReviewClosed()
        if (!stillOnPuzzle) return
        activity.analysisController.closeReview()
        advanceOrFinish()
    }

    /**
     * Called whenever the review closes or another game replaces it: the paused session is dropped,
     * and so is a selection still loading (it must not take over the new board).
     */
    fun onReviewClosed() {
        loader?.cancelSelection()
        pausedForReview = false
        if (::btnPuzzleResume.isInitialized) btnPuzzleResume.visibility = View.GONE
    }

    internal fun reviewCurrentPuzzle() {
        val puzzle = session?.puzzle ?: return
        leavePuzzleViews()
        val fens = solutionFens(puzzle)
        gameModel.resetHistory(fens.first())
        for ((i, uci) in puzzle.solutionUci.withIndex()) {
            gameModel.positionHistory.add(fens[i + 1])
            gameModel.moveFromHistory.add(Pair(8 - (uci[1] - '0'), uci[0] - 'a'))
        }
        gameModel.currentFen = fens.last()
        gameModel.viewIndex = gameModel.positionHistory.lastIndex
        gameModel.liveSessionActive = false
        activity.analysisController.enterReviewMode()
        pausedForReview = true
        reviewedStartFen = fens.first()
        btnPuzzleResume.setText(
            if (sessionFinished(puzzleCountRemaining, puzzleCountInfinite)) R.string.puzzle_resume_finish
            else R.string.puzzle_resume
        )
        btnPuzzleResume.visibility = View.VISIBLE
    }

    private fun showHint() {
        val s = session ?: return
        if (!chessBoard.interactionEnabled) return
        // 1st tap: piece to move, 2nd: arrow to the target square, 3rd: off.
        chessBoard.advanceHint(s.expected ?: return)
    }

    private fun playPuzzleSound() {
        val isMate = chessBoard.isCheckmate()
        val isCheck = chessBoard.isInCheck(chessBoard.sideToMove == 'w')
        when {
            isMate -> soundManager.playMoveSound(false, false, true, true)
            isCheck -> soundManager.playMoveSound(false, false, true, false)
            else -> soundManager.playMoveSound(false, false, false, false)
        }
    }

    private fun skipPuzzle() {
        if (puzzleCandidates.isNotEmpty()) advanceOrFinish()
    }

    private fun downloadMorePuzzles() {
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.puzzle_download_title)
            .setMessage(R.string.puzzle_download_msg)
            .setPositiveButton(R.string.puzzle_download_start) { _, _ -> loader?.startDownload() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
