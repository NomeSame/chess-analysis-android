package com.example.chessanalysis.controller

import android.os.Looper
import com.example.chessanalysis.MainActivity
import com.example.chessanalysis.R
import com.example.chessanalysis.data.Puzzle
import com.example.chessanalysis.data.PuzzleDownloader
import com.example.chessanalysis.state.PuzzleDownloadViewModel
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.LooperMode

/** Slow puzzle work runs off the main thread and a cancelled result never reaches the screen. */
@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.PAUSED)
class PuzzleLoadControllerTest {
    private val puzzle = Puzzle("x", "fen", listOf("e2e4", "e7e5"), 1000, listOf("fork"))

    private fun controller(): PuzzleLoadController {
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()
        activity.setTheme(R.style.Theme_ChessAnalysis)
        activity.setContentView(R.layout.main_content)
        return PuzzleLoadController(activity, PuzzleDownloadViewModel())
    }

    private fun idleUntil(condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 3000
        while (!condition() && System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("timed out", condition())
    }

    @Test fun selectionRunsInTheBackgroundAndDeliversOnTheMainThread() {
        val loader = controller()
        var worker: Thread? = null
        var delivered: List<Puzzle>? = null
        var deliveredOn: Thread? = null
        loader.load({ _, _ -> worker = Thread.currentThread(); listOf(puzzle) }) {
            delivered = it; deliveredOn = Thread.currentThread()
        }
        idleUntil { delivered != null }
        assertEquals(listOf(puzzle), delivered)
        assertNotEquals(Looper.getMainLooper().thread, worker)
        assertEquals(Looper.getMainLooper().thread, deliveredOn)
    }

    @Test fun aCancelledSelectionSeesTheCancellationAndDeliversNothing() {
        val loader = controller()
        val entered = CountDownLatch(1)
        val left = CountDownLatch(1)
        var delivered = false
        val job = loader.load({ _, isCancelled ->
            entered.countDown()
            val end = System.currentTimeMillis() + 3000
            while (!isCancelled() && System.currentTimeMillis() < end) Thread.sleep(5)
            if (isCancelled()) left.countDown()
            listOf(puzzle)
        }) { delivered = true }
        idleUntil { entered.count == 0L }
        loader.cancelSelection()
        assertTrue(left.await(2, TimeUnit.SECONDS))
        idleUntil { job.isCompleted }
        assertEquals(false, delivered)
    }

    @Test fun aNewerSelectionReplacesTheRunningOne() {
        val loader = controller()
        val release = CountDownLatch(1)
        val results = ArrayList<String>()
        loader.load({ _, _ -> release.await(3, TimeUnit.SECONDS); listOf(puzzle) }) { results.add("first") }
        val second = loader.load({ _, _ -> emptyList() }) { results.add("second") }
        release.countDown()
        idleUntil { second.isCompleted }
        assertEquals(listOf("second"), results)
    }

    @Test fun cancellingADownloadReportsItAndStopsTheWorker() {
        val model = PuzzleDownloadViewModel()
        val entered = CountDownLatch(1)
        val stopped = CountDownLatch(1)
        model.start { onProgress, onPreparing, isCancelled ->
            entered.countDown()
            val end = System.currentTimeMillis() + 3000
            while (!isCancelled() && System.currentTimeMillis() < end) Thread.sleep(5)
            onProgress(50)   // late progress must not revive the download
            onPreparing(60)
            if (isCancelled()) stopped.countDown()
            PuzzleDownloader.Result.Cancelled
        }
        idleUntil { entered.count == 0L }
        model.start { _, _, _ -> error("a second download must not start") }
        model.cancel()
        assertTrue(stopped.await(2, TimeUnit.SECONDS))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(PuzzleDownloadViewModel.State.Finished(PuzzleDownloader.Result.Cancelled), model.state.value)
        model.consume()
        assertEquals(PuzzleDownloadViewModel.State.Idle, model.state.value)
    }

    @Test fun aFinishedOrCrashedDownloadIsReported() {
        val model = PuzzleDownloadViewModel()
        model.start { _, _, _ -> PuzzleDownloader.Result.Success(7) }
        idleUntil { model.state.value is PuzzleDownloadViewModel.State.Finished }
        assertEquals(PuzzleDownloadViewModel.State.Finished(PuzzleDownloader.Result.Success(7)), model.state.value)
        model.consume()
        model.start { _, _, _ -> throw SecurityException("no network") }
        idleUntil { model.state.value is PuzzleDownloadViewModel.State.Finished }
        assertEquals(PuzzleDownloadViewModel.State.Finished(PuzzleDownloader.Result.Failed), model.state.value)
    }

    @Test fun theIndexingPhaseIsReportedSeparately() {
        val model = PuzzleDownloadViewModel()
        val release = CountDownLatch(1)
        model.start { onProgress, onPreparing, _ ->
            onProgress(100)
            onPreparing(40)
            release.await(3, TimeUnit.SECONDS)
            PuzzleDownloader.Result.Success(1)
        }
        try {
            idleUntil { model.state.value == PuzzleDownloadViewModel.State.Running(40, preparing = true) }
        } finally { release.countDown() }
        idleUntil { model.state.value is PuzzleDownloadViewModel.State.Finished }
    }
}
