package com.example.chessanalysis.data

import android.content.Context
import android.util.Log
import com.example.chessanalysis.R
import com.example.chessanalysis.engine.PuzzleSampler
import com.example.chessanalysis.engine.PuzzleSession
import com.example.chessanalysis.ui.ChessBoardView
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random

data class Puzzle(
    val id: String,
    val fen: String,
    val solutionUci: List<String>,
    val rating: Int,
    val themes: List<String>,
    val openingTags: String = ""
)

enum class PuzzleThemeGroup(val displayNameRes: Int, val themes: List<String>) {
    MATE_BASIC(R.string.puzzle_theme_mate_basic, listOf("mate")),
    MATE_IN_N(R.string.puzzle_theme_mate_in_n, listOf("mateIn1", "mateIn2", "mateIn3", "mateIn4", "mateIn5")),
    MATE_PATTERNS(R.string.puzzle_theme_mate_patterns, listOf("anastasiaMate", "arabianMate", "backRankMate", "bodenMate", "doubleBishopMate", "dovetailMate", "hookMate", "killBoxMate", "smotheredMate", "vukovicMate")),
    FORKS_PINS(R.string.puzzle_theme_forks_pins, listOf("fork", "pin", "skewer")),
    DISCOVERED(R.string.puzzle_theme_discovered, listOf("discoveredAttack", "doubleCheck")),
    DEFLECTION(R.string.puzzle_theme_deflection, listOf("deflection", "attraction", "capturingDefender", "interference", "clearance", "xRayAttack", "intermezzo")),
    HANGING(R.string.puzzle_theme_hanging, listOf("hangingPiece", "trappedPiece")),
    KING_ATTACK(R.string.puzzle_theme_king_attack, listOf("kingsideAttack", "queensideAttack", "exposedKing", "attackingF2F7")),
    SACRIFICE(R.string.puzzle_theme_sacrifice, listOf("sacrifice")),
    QUIET(R.string.puzzle_theme_quiet, listOf("quietMove", "defensiveMove", "zugzwang")),
    PAWNS(R.string.puzzle_theme_pawns, listOf("advancedPawn", "promotion", "underPromotion", "enPassant")),
    ENDGAME(R.string.puzzle_theme_endgame, listOf("endgame", "pawnEndgame", "knightEndgame", "bishopEndgame", "rookEndgame", "queenEndgame", "queenRookEndgame")),
    PHASE(R.string.puzzle_theme_phase, listOf("opening", "middlegame")),
    LENGTH(R.string.puzzle_theme_length, listOf("oneMove", "short", "long", "veryLong"));

    companion object {
        fun fromTheme(theme: String): PuzzleThemeGroup? =
            entries.firstOrNull { theme in it.themes }

        fun allThemes(): List<String> =
            entries.flatMap { it.themes }
    }
}

class PuzzleManager(private val context: Context) {

    companion object {
        const val SEED_ASSET = "puzzles/lichess_seed.csv"
        const val DOWNLOAD_URL = "https://database.lichess.org/lichess_db_puzzle.csv.zst"
        const val DOWNLOAD_FILE = "puzzles/downloaded.csv"
        const val PROGRESS_FILE = "puzzles_progress.json"
        /** Candidates kept for one session; far more than one sitting plays. */
        const val SESSION_LIMIT = 2000
        private const val TAG = "Puzzle"
        private const val CHECK_EVERY_PUZZLES = 128
    }

    private val downloadedFile: File get() = File(context.filesDir, DOWNLOAD_FILE)

    /** For small CSV sources (the bundled seed): the whole result is held in memory. */
    fun parseCsv(inputStream: InputStream): List<Puzzle> {
        val result = mutableListOf<Puzzle>()
        try {
            val reader = BufferedReader(InputStreamReader(inputStream))
            reader.readLine()
            while (true) {
                val line = reader.readLine() ?: break
                PuzzleCsv.parseLine(line)?.let(result::add)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse CSV stream", e)
        }
        return result
    }

    fun loadSeedPuzzles(): List<Puzzle> {
        try {
            val inputStream = context.assets.open(SEED_ASSET)
            return parseCsv(inputStream).also { inputStream.close() }
        } catch (e: Exception) {
            Log.e(TAG, "Seed asset not found", e)
        }
        return emptyList()
    }

    /** Replaces the downloaded puzzle file only on success, see [PuzzleDownloader]. Blocking. */
    fun downloadPuzzles(
        url: String = DOWNLOAD_URL,
        onProgress: (percent: Int) -> Unit = {},
        isCancelled: () -> Boolean = { false },
        onIndexProgress: (percent: Int) -> Unit = {}
    ): PuzzleDownloader.Result =
        PuzzleDownloader(downloadedFile).download(url, onProgress, isCancelled, onIndexProgress)

    /**
     * Playable puzzles from the seed and the download that match rating and themes, at most [limit]
     * (chosen by [PuzzleSampler]). Of the download only its [PuzzleIndex] and the chosen lines are
     * read. Blocking; call off the main thread.
     *
     * @param onProgress only reports while a missing index has to be built first (once per file)
     * @throws CancellationException as soon as [isCancelled] returns true
     */
    fun selectPuzzles(
        eloMin: Int = 600,
        eloMax: Int = 3600,
        enabledThemeGroups: Set<PuzzleThemeGroup> = PuzzleThemeGroup.entries.toSet(),
        limit: Int = SESSION_LIMIT,
        onProgress: (percent: Int) -> Unit = {},
        isCancelled: () -> Boolean = { false },
        random: Random = Random.Default
    ): List<Puzzle> {
        fun checkCancelled() { if (isCancelled()) throw CancellationException("Puzzle selection cancelled") }
        val ratings = eloMin..eloMax
        val enabled = enabledThemeGroups.fold(0) { mask, group -> mask or (1 shl group.ordinal) }
        val groups = PuzzleThemeGroup.entries.size
        // A puzzle's stratum is its rating band and its first enabled theme group.
        fun stratum(rating: Int, matching: Int) = (rating / 100) * groups + Integer.numberOfTrailingZeros(matching)
        val strata = (PuzzleIndex.MAX_RATING / 100 + 1) * groups

        checkCancelled()
        val seed = loadSeedPuzzles().filter(PuzzleSession::isPlayable)
        val download = openDownload(onProgress, isCancelled)
        try {
            // References: negative = index into the seed, otherwise a byte offset in the download.
            val picks = PuzzleSampler(limit, strata, random).select { visitor ->
                seed.forEachIndexed { index, puzzle ->
                    val matching = PuzzleIndex.groupMask(puzzle.themes) and enabled
                    if (matching != 0 && puzzle.rating in ratings && puzzle.rating <= PuzzleIndex.MAX_RATING) {
                        visitor.visit(stratum(puzzle.rating, matching), -(index + 1L))
                    }
                }
                download?.forEach(::checkCancelled) { rating, mask, offset ->
                    val matching = mask and enabled
                    if (matching != 0 && rating in ratings) visitor.visit(stratum(rating, matching), offset)
                }
            }
            val result = ArrayList<Puzzle>(picks.size)
            picks.sort()   // seed first, then the download front to back
            for ((n, ref) in picks.withIndex()) {
                if (n % CHECK_EVERY_PUZZLES == 0) checkCancelled()
                if (ref < 0) result.add(seed[(-ref - 1).toInt()])
                else PuzzleCsv.parseLine(download!!.line(ref))?.takeIf(PuzzleSession::isPlayable)?.let(result::add)
            }
            checkCancelled()
            // The seed is part of the Lichess database, so a download repeats it.
            return result.distinctBy { it.id }.shuffled(random)
        } catch (e: IOException) {
            Log.e(TAG, "Failed to read downloaded puzzles", e)   // the seed stays usable
            return seed.filter { it.rating in ratings && PuzzleIndex.groupMask(it.themes) and enabled != 0 }
                .shuffled(random).take(limit)
        } finally {
            download?.close()
        }
    }

    /**
     * The download with its index, building the index first if it is missing or outdated (files from
     * earlier app versions). Null without a usable download.
     */
    private fun openDownload(onProgress: (Int) -> Unit, isCancelled: () -> Boolean): PuzzleIndex.Snapshot? {
        val file = downloadedFile
        try {
            synchronized(PuzzleIndex.lock) { AtomicTextFile.recover(file) }
            if (!file.exists()) return null
            PuzzleIndex.open(file, isCancelled)?.let { return it }
            if (!PuzzleIndex.rebuild(file, onProgress, isCancelled)) {
                throw CancellationException("Puzzle selection cancelled")
            }
            return PuzzleIndex.open(file, isCancelled)
        } catch (e: IOException) {
            Log.e(TAG, "Failed to open downloaded puzzles", e)
        } catch (e: CancellationException) {
            throw e   // a subclass of IllegalStateException: keep it apart from the next branch
        } catch (e: IllegalStateException) {
            Log.e(TAG, "Failed to recover downloaded puzzles", e)
        }
        return null
    }

    data class PuzzleProgress(
        val solved: Map<String, Boolean>,
        val attempts: Map<String, Int>
    )

    fun recordSolve(puzzleId: String) {
        val progress = loadProgress()
        val solved = progress.solved.toMutableMap().apply { put(puzzleId, true) }
        val attempts = progress.attempts.toMutableMap()
        saveProgress(PuzzleProgress(solved, attempts))
    }

    fun recordAttempt(puzzleId: String) {
        val progress = loadProgress()
        val attempts = progress.attempts.toMutableMap().apply {
            put(puzzleId, (get(puzzleId) ?: 0) + 1)
        }
        saveProgress(PuzzleProgress(progress.solved, attempts))
    }

    fun isSolved(puzzleId: String): Boolean =
        loadProgress().solved[puzzleId] == true

    fun loadProgress(): PuzzleProgress {
        val file = File(context.filesDir, PROGRESS_FILE)
        if (!file.exists() && !File(file.path + ".bak").exists()) return PuzzleProgress(emptyMap(), emptyMap())
        return try {
            val json = JSONObject(AtomicTextFile.read(file))
            val solved = mutableMapOf<String, Boolean>()
            val solvedObj = json.optJSONObject("solved")
            if (solvedObj != null) {
                for (key in solvedObj.keys()) solved[key] = solvedObj.getBoolean(key)
            }
            val attempts = mutableMapOf<String, Int>()
            val attObj = json.optJSONObject("attempts")
            if (attObj != null) {
                for (key in attObj.keys()) attempts[key] = attObj.getInt(key)
            }
            PuzzleProgress(solved, attempts)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load progress", e)
            PuzzleProgress(emptyMap(), emptyMap())
        }
    }

    private fun saveProgress(progress: PuzzleProgress) {
        try {
            val json = JSONObject().apply {
                put("solved", JSONObject(progress.solved))
                put("attempts", JSONObject(progress.attempts))
            }
            AtomicTextFile.write(File(context.filesDir, PROGRESS_FILE), json.toString())
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save progress", e)
        }
    }

    fun applyPuzzleMoves(board: ChessBoardView, puzzle: Puzzle, moveCount: Int) {
        board.setFen(puzzle.fen)
        for (i in 0 until moveCount.coerceAtMost(puzzle.solutionUci.size)) {
            val uci = puzzle.solutionUci[i]
            val fromCol = uci[0] - 'a'
            val fromRow = 8 - (uci[1] - '0')
            val toCol = uci[2] - 'a'
            val toRow = 8 - (uci[3] - '0')
            board.makeMove(fromRow, fromCol, toRow, toCol, uci.getOrNull(4)?.uppercaseChar())
        }
    }
}
