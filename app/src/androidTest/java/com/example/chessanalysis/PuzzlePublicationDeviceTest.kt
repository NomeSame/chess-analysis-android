package com.example.chessanalysis

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chessanalysis.data.AtomicTextFile
import com.example.chessanalysis.data.PuzzleIndex
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PuzzlePublicationDeviceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val header = "PuzzleId,FEN,Moves,Rating,RatingDeviation,Popularity,NbPlays,Themes,GameUrl\n"
    private fun row(id: String) = "$id,4k3/8/8/8/8/8/4P3/4K3 w - - 0 1,e2e4 e8d7,3500,70,90,100,fork,url\n"

    @Test fun anOpenReaderKeepsTheOldPairAcrossPublication() {
        val dir = File(context.cacheDir, "publication-snapshot").apply { mkdirs() }
        try {
            val csv = File(dir,"downloaded.csv").apply { writeText(header + row("old")) }
            assertTrue(PuzzleIndex.rebuild(csv))
            val old = PuzzleIndex.open(csv)!!
            old.use { snapshot ->
                val pending = File(dir,"next.csv").apply { writeText(header + row("new-one") + row("new-two")) }
                val pendingIndex = File(dir,"next.idx")
                assertTrue(PuzzleIndex.build(pending,pendingIndex))
                synchronized(PuzzleIndex.lock) {
                    AtomicTextFile.publish(pending,csv)
                    PuzzleIndex.publish(pendingIndex,PuzzleIndex.fileFor(csv))
                }
                val lines = ArrayList<String>()
                snapshot.forEach({}) { _, _, offset -> lines.add(snapshot.line(offset)) }
                assertEquals(1,lines.size)
                assertTrue(lines.single().startsWith("old,"))
                PuzzleIndex.open(csv)!!.use { assertEquals(2,it.count) }
            }
        } finally { dir.deleteRecursively() }
    }

    @Test fun aRebuildCannotOverwriteAnIndexPublishedByADownloadMeanwhile() {
        val dir = File(context.cacheDir,"publication-rebuild").apply { mkdirs() }
        try {
            val csv = File(dir,"downloaded.csv").apply { writeText(header + (1..5000).joinToString("") { row("old$it") }) }
            var replaced = false
            assertTrue(PuzzleIndex.rebuild(csv, onProgress = {
                if (!replaced) {
                    replaced = true
                    val pending = File(dir,"next.csv").apply { writeText(header + row("new")) }
                    val pendingIndex = File(dir,"next.idx")
                    assertTrue(PuzzleIndex.build(pending,pendingIndex))
                    synchronized(PuzzleIndex.lock) {
                        AtomicTextFile.publish(pending,csv)
                        PuzzleIndex.publish(pendingIndex,PuzzleIndex.fileFor(csv))
                    }
                }
            }))
            assertTrue(replaced)
            PuzzleIndex.open(csv)!!.use { snapshot ->
                assertEquals(1,snapshot.count)
                snapshot.forEach({}) { _, _, offset -> assertTrue(snapshot.line(offset).startsWith("new,")) }
            }
        } finally { dir.deleteRecursively() }
    }
}
