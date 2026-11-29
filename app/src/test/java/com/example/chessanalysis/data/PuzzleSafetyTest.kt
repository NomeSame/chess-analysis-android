package com.example.chessanalysis.data

import com.example.chessanalysis.engine.PuzzleSession
import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PuzzleSafetyTest {
    @Test fun malformedPuzzleMovesAreRejectedBeforeBoardIndexing() {
        val puzzle = Puzzle("x", PgnImporter.START_FEN, listOf("e2e4", "e7e5"), 1000, listOf("fork"))
        assertTrue(PuzzleSession.isPlayable(puzzle))
        for (move in listOf("x", "a9a0", "e7e8k", "e7e5garbage"))
            assertFalse(move, PuzzleSession.isPlayable(puzzle.copy(solutionUci = listOf("e2e4", move))))
        assertFalse(PuzzleSession.isPlayable(puzzle.copy(fen = "4k3/8/8/8/8/8/8/4K3Q w - - 0 1")))
    }

    @Test fun progressRecoversTheLastCompleteBackup() {
        val context = RuntimeEnvironment.getApplication()
        val base = File(context.filesDir, PuzzleManager.PROGRESS_FILE)
        val backup = File(base.path + ".bak")
        backup.writeText(JSONObject().put("solved", JSONObject().put("x", true)).put("attempts", JSONObject().put("x", 3)).toString())
        base.writeText("{partial")
        try {
            val progress = PuzzleManager(context).loadProgress()
            assertEquals(true, progress.solved["x"])
            assertEquals(3, progress.attempts["x"])
        } finally { for (suffix in listOf("", ".bak", ".new")) File(base.path + suffix).delete() }
    }
}
