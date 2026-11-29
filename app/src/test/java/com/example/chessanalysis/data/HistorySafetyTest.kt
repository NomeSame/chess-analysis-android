package com.example.chessanalysis.data

import android.net.Uri
import java.io.File
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class HistorySafetyTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val file get() = File(context.filesDir, "game_history.json")
    @Before fun before() = clean()
    @After fun after() = clean()
    private fun clean() {
        for (suffix in listOf("", ".bak", ".new")) File(file.path + suffix).delete()
    }
    private fun save() = GameHistoryManager.saveGame(context, listOf(PgnImporter.START_FEN), listOf(null), 16)

    @Test fun corruptFileIsPreservedWhenASaveIsAttempted() {
        file.writeText("[broken")
        val result = runCatching { save() }
        assertTrue("Saving must fail visibly rather than erase the old file", result.isFailure)
        assertEquals("[broken", file.readText())
    }

    @Test fun interruptedWriteRestoresLastCompleteHistory() {
        save()
        val original = file.readText()
        assertTrue(file.renameTo(File(file.path + ".bak")))
        file.writeText("[partial")
        assertEquals(1, GameHistoryManager.loadAll(context).size)
        assertEquals(original, file.readText())
    }

    @Test fun invalidImportedEntryCannotPoisonExistingHistory() {
        save()
        val original = file.readText()
        val incoming = File(context.cacheDir, "invalid-history.json").apply { writeText("[{\"id\":\"broken\"}]") }
        try {
            assertTrue(runCatching { GameHistoryManager.importGames(context, Uri.fromFile(incoming)) }.isFailure)
            assertEquals(original, file.readText())
        } finally { incoming.delete() }
    }

    @Test fun oneBadLegacyEntryDoesNotHideTheValidGames() {
        save()
        val array = JSONArray(file.readText()).put(org.json.JSONObject().put("id", "broken"))
        file.writeText(array.toString())
        assertEquals(1, GameHistoryManager.loadAll(context).size)
    }
}
