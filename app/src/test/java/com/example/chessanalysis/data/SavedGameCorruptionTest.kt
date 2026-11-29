package com.example.chessanalysis.data

import java.io.File
import com.example.chessanalysis.model.LiveGameSnapshot
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SavedGameCorruptionTest {
    @Test fun creatingASlotCannotReplaceAnUnreadableSlotFile() {
        val context = RuntimeEnvironment.getApplication()
        val base = File(context.filesDir, SavedGameRepository.TEMPLATES_FILE_NAME)
        base.writeText("[broken")
        try {
            val snapshot = LiveGameSnapshot(PgnImporter.START_FEN, listOf(PgnImporter.START_FEN), listOf(null), "*", false, false, 1500)
            assertTrue(runCatching { SavedGameRepository.create(context, "New", snapshot) }.isFailure)
            assertEquals("[broken", base.readText())
        } finally {
            for (suffix in listOf("", ".bak", ".new")) File(base.path + suffix).delete()
        }
    }
}
