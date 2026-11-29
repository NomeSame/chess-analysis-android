package com.example.chessanalysis.data

import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** Real HttpURLConnection against a local socket: the previous download must survive every failure. */
@RunWith(RobolectricTestRunner::class)
class PuzzleDownloaderTest {
    private val directory = File(RuntimeEnvironment.getApplication().filesDir, "download-test")
    private val target = File(directory, "downloaded.csv")
    private val header = "PuzzleId,FEN,Moves,Rating,RatingDeviation,Popularity,NbPlays,Themes,GameUrl,OpeningTags\n"
    private fun row(id: String) =
        "$id,rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1,e2e4 e7e5,1200,70,90,100,fork,https://x.org/$id,\n"
    private val old = header + row("old")
    private val servers = ArrayList<ServerSocket>()

    @Before fun writeOldDownload() {
        directory.deleteRecursively()
        directory.mkdirs()
        target.writeText(old)
    }

    @After fun close() {
        servers.forEach { it.close() }
        directory.deleteRecursively()
    }

    /** Serves one response; [declaredLength] may promise more bytes than are sent. */
    private fun serve(body: String, status: String = "200 OK", declaredLength: Int? = body.toByteArray().size): String {
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).also(servers::add)
        thread(isDaemon = true) {
            runCatching {
                server.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader()
                    while (!reader.readLine().isNullOrEmpty()) Unit
                    val output = socket.getOutputStream()
                    val length = declaredLength?.let { "Content-Length: $it\r\n" }.orEmpty()
                    output.write("HTTP/1.1 $status\r\n${length}Connection: close\r\n\r\n".toByteArray())
                    output.write(body.toByteArray())
                    output.flush()
                }
            }
        }
        return "http://127.0.0.1:${server.localPort}/puzzles.csv"
    }

    private fun assertOldFileUntouched() {
        assertEquals(old, target.readText())
        assertEquals(listOf("downloaded.csv"), directory.list()!!.toList())
    }

    private fun assertOnlyCsvAndItsIndex() {
        assertEquals(listOf("downloaded.csv", "downloaded.idx"), directory.list()!!.sorted())
        PuzzleIndex.open(target).use { assertTrue("index matches the published file", it != null) }
    }

    @Test fun aCompleteDownloadReplacesTheOldFileAndCountsItsRows() {
        // Several buffers long, and the last line has no line break.
        val body = header + (1..3000).joinToString("") { row("p$it") } + row("last").trimEnd('\n')
        val percents = ArrayList<Int>()
        val result = PuzzleDownloader(target).download(serve(body), onProgress = { percents.add(it) })
        assertEquals(PuzzleDownloader.Result.Success(3001), result)
        assertEquals(body, target.readText())
        assertOnlyCsvAndItsIndex()
        assertEquals(100, percents.last())
        assertEquals("each percentage is reported once", percents.distinct(), percents)
    }

    @Test fun cancellingWhileIndexingKeepsTheOldFileAndItsIndex() {
        assertTrue(PuzzleIndex.rebuild(target))
        val oldIndex = PuzzleIndex.fileFor(target).readBytes()
        var indexing = false
        val body = header + (1..3000).joinToString("") { row("p$it") }
        val result = PuzzleDownloader(target).download(
            serve(body), isCancelled = { indexing }, onIndexProgress = { indexing = true })
        assertEquals(PuzzleDownloader.Result.Cancelled, result)
        assertTrue("the download reached the indexing phase", indexing)
        assertEquals(old, target.readText())
        assertTrue(oldIndex.contentEquals(PuzzleIndex.fileFor(target).readBytes()))
        assertOnlyCsvAndItsIndex()
    }

    @Test fun anIndexWriteFailureKeepsBothOldFiles() {
        assertTrue(PuzzleIndex.rebuild(target))
        val index = PuzzleIndex.fileFor(target)
        val before = index.readBytes()
        // Opening an output stream fails, like a storage write failure; no CSV is published yet.
        val blocked = File(index.path + ".part").apply { mkdir() }
        try {
            assertEquals(PuzzleDownloader.Result.Failed, PuzzleDownloader(target).download(serve(header + row("new"))))
            assertEquals(old, target.readText())
            assertTrue(before.contentEquals(index.readBytes()))
            assertOnlyCsvAndItsIndex()
        } finally { blocked.delete() }
    }
    @Test fun aFailedDownloadKeepsTheExistingIndexUsable() {
        assertTrue(PuzzleIndex.rebuild(target))
        val result = PuzzleDownloader(target).download(serve("broken", status = "500 Error"))
        assertEquals(PuzzleDownloader.Result.Failed, result)
        assertEquals(old, target.readText())
        assertOnlyCsvAndItsIndex()
    }

    @Test fun theFirstDownloadNeedsNoPreviousFile() {
        target.delete()
        val result = PuzzleDownloader(target).download(serve(header + row("a")))
        assertEquals(PuzzleDownloader.Result.Success(1), result)
        assertTrue(target.isFile)
    }

    @Test fun httpErrorKeepsTheOldFile() {
        val result = PuzzleDownloader(target).download(serve("broken", status = "503 Service Unavailable"))
        assertEquals(PuzzleDownloader.Result.Failed, result)
        assertOldFileUntouched()
    }

    @Test fun truncatedBodyKeepsTheOldFile() {
        val body = header + row("a")
        val result = PuzzleDownloader(target).download(serve(body, declaredLength = body.length + 5000))
        assertEquals(PuzzleDownloader.Result.Failed, result)
        assertOldFileUntouched()
    }

    @Test fun emptyForeignAndUnplayableContentKeepsTheOldFile() {
        val unplayable = header + "x,not a fen,e2e4 e7e5,1200,70,90,100,fork,u,\n"
        for (body in listOf("", "<html>captive portal</html>\n", header, unplayable, row("no-header"))) {
            val result = PuzzleDownloader(target).download(serve(body))
            assertEquals(body, PuzzleDownloader.Result.Failed, result)
            assertOldFileUntouched()
        }
    }

    @Test fun unreachableServerKeepsTheOldFile() {
        val port = ServerSocket(0).use { it.localPort }
        assertEquals(PuzzleDownloader.Result.Failed, PuzzleDownloader(target).download("http://127.0.0.1:$port/x"))
        assertOldFileUntouched()
    }

    @Test fun cancellingKeepsTheOldFileAndRemovesThePartialOne() {
        var chunks = 0
        val body = header + (1..4000).joinToString("") { row("p$it") }
        val result = PuzzleDownloader(target).download(serve(body), isCancelled = { chunks++ > 0 })
        assertEquals(PuzzleDownloader.Result.Cancelled, result)
        assertOldFileUntouched()
    }

    @Test fun aSecondDownloadIsRefusedWhileOneIsWritingAndPossibleAfterwards() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val url = serve(header + row("a"))
        var first: PuzzleDownloader.Result? = null
        val running = thread {
            first = PuzzleDownloader(target).download(url, isCancelled = {
                entered.countDown(); release.await(3, TimeUnit.SECONDS); false
            })
        }
        try {
            assertTrue(entered.await(3, TimeUnit.SECONDS))
            assertEquals(PuzzleDownloader.Result.Busy, PuzzleDownloader(target).download(url))
            assertEquals("a refused call must not touch the files", old, target.readText())
        } finally { release.countDown(); running.join(5000) }
        assertEquals(PuzzleDownloader.Result.Success(1), first)
        assertEquals(PuzzleDownloader.Result.Success(1), PuzzleDownloader(target).download(serve(header + row("b"))))
    }

    @Test fun aPartialFileLeftByAKilledProcessIsReplaced() {
        val stale = File(target.path + ".part").apply { writeText("garbage") }
        assertEquals(PuzzleDownloader.Result.Success(1), PuzzleDownloader(target).download(serve(header + row("a"))))
        assertFalse(stale.exists())
    }

    @Test fun anInterruptedPublicationRestoresThePreviousFile() {
        assertTrue(target.renameTo(File(target.path + ".bak")))
        AtomicTextFile.recover(target)
        assertOldFileUntouched()
    }
}
