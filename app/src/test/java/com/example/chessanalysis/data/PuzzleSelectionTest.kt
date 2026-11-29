package com.example.chessanalysis.data

import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Streaming selection over the bundled seed plus a downloaded file. */
@RunWith(RobolectricTestRunner::class)
class PuzzleSelectionTest {
    private val context = RuntimeEnvironment.getApplication()
    private val manager = PuzzleManager(context)
    private val file = File(context.filesDir, PuzzleManager.DOWNLOAD_FILE)
    private val header = "PuzzleId,FEN,Moves,Rating,RatingDeviation,Popularity,NbPlays,Themes,GameUrl,OpeningTags\n"
    private val fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
    private fun row(id: String, rating: Int = 3500, themes: String = "fork", moves: String = "e2e4 e7e5") =
        "$id,$fen,$moves,$rating,70,90,100,$themes,https://x.org/$id,\n"

    private val index = PuzzleIndex.fileFor(file)

    @Before fun clean() {
        file.parentFile!!.deleteRecursively()
        file.parentFile!!.mkdirs()
    }
    @After fun remove() = clean()

    private fun write(rows: List<String>) = file.writeText(header + rows.joinToString(""))

    /** Ratings no seed puzzle has, so results come from the written file only. */
    private fun select(limit: Int = 100, groups: Set<PuzzleThemeGroup> = PuzzleThemeGroup.entries.toSet(), seed: Int = 1) =
        manager.selectPuzzles(3400, 3600, groups, limit = limit, random = Random(seed))

    @Test fun selectionIsBoundedAndNotJustTheStartOfTheFile() {
        write((1..20_000).map { row("p$it") })
        val result = select(limit = 100)
        assertEquals(100, result.size)
        assertEquals(100, result.map { it.id }.toSet().size)
        val numbers = result.map { it.id.drop(1).toInt() }
        assertTrue("late lines are reachable: ${numbers.maxOrNull()}", numbers.count { it > 10_000 } > 20)
        assertTrue("early lines are reachable", numbers.count { it <= 10_000 } > 20)
    }

    @Test fun ratingThemeAndPlayabilityFiltersApply() {
        write(listOf(
            row("hit"), row("edgeLow", 3400), row("edgeHigh", 3600), row("tooLow", 3399), row("tooHigh", 3601),
            row("wrongTheme", themes = "endgame"), row("unplayable", moves = "e2e4"),
            "broken line\n", "short,$fen,e2e4 e7e5,3500\n", row("nan").replace(",3500,", ",abc,")
        ))
        val ids = select(groups = setOf(PuzzleThemeGroup.FORKS_PINS)).map { it.id }.sorted()
        assertEquals(listOf("edgeHigh", "edgeLow", "hit"), ids)
        assertTrue(select(groups = emptySet()).isEmpty())
    }

    @Test fun aRareThemeSurvivesAMuchLargerOne() {
        write((1..5_000).map { row("fork$it") } + listOf(row("rare", themes = "zugzwang")))
        assertTrue(select(limit = 50).any { it.id == "rare" })
    }

    @Test fun seedPuzzlesRepeatedInTheDownloadAppearOnce() {
        val seed = manager.loadSeedPuzzles()
        val first = seed.first()
        write(listOf(row(first.id, first.rating, first.themes.joinToString(" "))))
        val all = manager.selectPuzzles(limit = 10_000)
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(first.fen, all.single { it.id == first.id }.fen)
    }

    @Test fun withoutADownloadTheSeedIsUsed() {
        file.delete()
        assertTrue(manager.selectPuzzles().isNotEmpty())
        assertTrue(select().isEmpty())
    }

    @Test fun anInterruptedPublicationIsRecoveredBeforeReading() {
        File(file.path + ".bak").writeText(header + row("kept"))
        assertEquals(listOf("kept"), select().map { it.id })
    }

    @Test fun cancellationWhileIndexingStopsAndLeavesNoIndex() {
        write((1..20_000).map { row("p$it") })
        var checks = 0
        assertThrows(CancellationException::class.java) {
            manager.selectPuzzles(isCancelled = { ++checks > 3 })
        }
        assertEquals(4, checks)
        assertEquals(listOf(file.name), file.parentFile!!.list()!!.toList())
    }

    @Test fun cancellationAlsoStopsASelectionFromAnExistingIndex() {
        write((1..20_000).map { row("p$it") })
        select()
        var checks = 0
        assertThrows(CancellationException::class.java) {
            manager.selectPuzzles(isCancelled = { ++checks > 2 })
        }
        assertEquals(3, checks)
    }

    @Test fun theIndexIsBuiltOnceWithRisingProgress() {
        write((1..20_000).map { row("p$it") })
        val first = ArrayList<Int>()
        manager.selectPuzzles(onProgress = { first.add(it) })
        assertEquals(first.sorted().distinct(), first)
        assertTrue(first.toString(), first.size > 2 && first.all { it in 0..100 })
        // v2 header 36 bytes + 8 per puzzle
        assertEquals(36L + 20_000 * 8, index.length())
        val stamp = index.lastModified()
        val again = ArrayList<Int>()
        manager.selectPuzzles(onProgress = { again.add(it) })
        assertTrue(again.isEmpty())
        assertEquals(stamp, index.lastModified())
    }

    @Test fun aReplacedDownloadGetsANewIndex() {
        write(listOf(row("old")))
        assertEquals(listOf("old"), select().map { it.id })
        write(listOf(row("newer"), row("second")))
        assertEquals(listOf("newer", "second"), select().map { it.id }.sorted())
    }

    @Test fun aDamagedIndexIsRebuilt() {
        write(listOf(row("a"), row("b")))
        select()
        for (damaged in listOf(ByteArray(0), ByteArray(10), index.readBytes().copyOf(40), ByteArray(44) { 7 })) {
            index.writeBytes(damaged)
            assertEquals(listOf("a", "b"), select().map { it.id }.sorted())
        }
    }

    @Test fun offsetsStayCorrectAcrossReadBuffersAndLineEndings() {
        // About 2 MB: many read buffers; plus CRLF, a quoted field, a line longer than the buffer
        // and a last line without a line break.
        val rows = (1..20_000).map { row("p$it", 3400 + it % 200) }.toMutableList()
        rows.add(row("crlf").replace("\n", "\r\n"))
        rows.add(row("quoted").replace(",https://x.org/quoted,", ",\"u,v\","))
        rows.add("huge," + "x".repeat(600_000) + "\n")
        rows.add(row("afterHuge"))
        rows.add(row("last").trimEnd('\n'))
        write(rows)
        val result = select(limit = 100_000)
        assertEquals(20_004, result.size)
        assertTrue(result.map { it.id }.containsAll(listOf("crlf", "quoted", "afterHuge", "last", "p1", "p20000")))
        assertTrue(result.all { it.fen == fen && (!it.id.startsWith("p") || it.rating == 3400 + it.id.drop(1).toInt() % 200) })
    }

    @Test fun theIndexAgreesWithTheCsvParserOnThemes() {
        for (theme in PuzzleThemeGroup.allThemes()) {
            clean()
            val group = PuzzleThemeGroup.fromTheme(theme)!!
            write(listOf(row("t", themes = "unknownTheme $theme alsoUnknown")))
            assertEquals(theme, listOf("t"), select(groups = setOf(group)).map { it.id })
            assertTrue(theme, select(groups = PuzzleThemeGroup.entries.toSet() - group).isEmpty())
        }
    }

    @Test fun everyFieldDelimiterCanStraddleTheByteBufferBoundary() {
        val hit = row("boundary")
        val commas = hit.indices.filter { hit[it] == ',' }.take(8)
        for (comma in commas) for (delta in -1..1) {
            clean()
            val padding = 256 * 1024 - header.toByteArray().size - comma + delta - 1
            file.writeText(header + "x".repeat(padding) + "\n" + hit)
            assertEquals("comma=$comma delta=$delta", listOf("boundary"), select().map { it.id })
        }
    }

    @Test fun damagedRatingsAreNotClampedIntoAnotherFilter() {
        write(listOf(row("outside", 5000), row("negative", -1), row("overflow").replace(",3500,", ",2147483648,")))
        assertTrue(manager.selectPuzzles(4090,4095).isEmpty())
    }

    @Test fun cancellingChecksumVerificationClosesTheFiles() {
        write((1..20_000).map { row("p$it") })
        select()
        var checks = 0
        assertThrows(CancellationException::class.java) { PuzzleIndex.open(file) { ++checks > 1 } }
        // Reopening and rebuilding must still work after the cancellation.
        assertEquals(100, select().size)
    }
    @Test fun damageInsideAWellFormedIndexIsDetectedAndRebuilt() {
        write(listOf(row("a"), row("b")))
        select()
        val bytes = index.readBytes()
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        index.writeBytes(bytes)
        assertNull("A valid header does not certify the records", PuzzleIndex.open(file))
        assertEquals(listOf("a", "b"), select().map { it.id }.sorted())
    }

    @Test fun signedAndZeroPaddedRatingsAgreeWithTheCsvParser() {
        write(listOf(row("plus").replace(",3500,", ",+3500,"),
            row("padded").replace(",3500,", ",0003500,")))
        assertEquals(listOf("padded", "plus"), select().map { it.id }.sorted())
    }
    @Test fun theFastSummaryAgreesWithTheFullParser() {
        for (line in listOf(row("a", themes = "fork pin"), row("b").replace(",https://x.org/b,", ",\"u,v\","))) {
            val full = PuzzleCsv.parseLine(line.trimEnd())!!
            val summary = PuzzleCsv.summary(line.trimEnd(), 0..4000)!!
            assertEquals(full.id, summary.id)
            assertEquals(full.rating, summary.rating)
            assertEquals(full.themes, summary.themes)
        }
        assertNull(PuzzleCsv.summary(row("c"), 0..100))
        assertNull(PuzzleCsv.summary("a,b,c", 0..4000))
        assertNull(PuzzleCsv.summary("", 0..4000))
    }
}
