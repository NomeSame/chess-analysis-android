package com.example.chessanalysis

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.chessanalysis.controller.PuzzleLoadController
import com.example.chessanalysis.data.PuzzleThemeGroup
import com.example.chessanalysis.state.PuzzleDownloadViewModel
import com.example.chessanalysis.ui.ChessBoardView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PuzzleLoadRaceDeviceTest {
    @Test fun downloadSurvivesRotationAndStopsWhenTheActivityEnds() {
        val entered = CountDownLatch(1)
        val stopped = CountDownLatch(1)
        var original: PuzzleDownloadViewModel? = null
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            scenario.onActivity { activity ->
                val model = androidx.lifecycle.ViewModelProvider(activity)[PuzzleDownloadViewModel::class.java]
                original = model
                model.start { _, _, isCancelled ->
                    entered.countDown()
                    val end = System.currentTimeMillis() + 15_000
                    while (!isCancelled() && System.currentTimeMillis() < end) Thread.sleep(10)
                    if (isCancelled()) stopped.countDown()
                    com.example.chessanalysis.data.PuzzleDownloader.Result.Cancelled
                }
            }
            assertTrue(entered.await(3, TimeUnit.SECONDS))
            scenario.recreate()
            scenario.onActivity { activity ->
                val model = androidx.lifecycle.ViewModelProvider(activity)[PuzzleDownloadViewModel::class.java]
                assertSame(original, model)
                assertTrue(model.state.value is PuzzleDownloadViewModel.State.Running)
            }
            scenario.close()
            assertTrue("Activity end did not cancel the download", stopped.await(3, TimeUnit.SECONDS))
        } finally { original?.cancel(); scenario.close() }
    }
    @Test fun aMovePlayedWhileSelectionIsQueuedKeepsItsBoard() {
        val executor = Executors.newSingleThreadExecutor()
        val dispatcher = executor.asCoroutineDispatcher()
        val release = CountDownLatch(1)
        executor.submit { check(release.await(15, TimeUnit.SECONDS)) }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                var job: Job? = null
                var playedFen = ""
                scenario.onActivity { activity ->
                    activity.gamePlayController.newGame()
                    val loader = PuzzleLoadController(activity, PuzzleDownloadViewModel(), dispatcher)
                    val field = activity.puzzleController.javaClass.getDeclaredField("loader").apply { isAccessible = true }
                    field.set(activity.puzzleController, loader)
                    job = activity.puzzleController.startPuzzle(600, 3600, PuzzleThemeGroup.entries.toSet())
                    val board = activity.findViewById<ChessBoardView>(R.id.chessBoard)
                    board.selectedSq = 6 to 4
                    board.legalMoves = board.generateLegalMoves(6, 4)
                    activity.gamePlayController.tryMove(6, 4, 4, 4)
                    playedFen = activity.findViewById<ChessBoardView>(R.id.chessBoard).getFen()
                    assertTrue("Fixture move was not played", playedFen.contains("4P3"))
                }
                release.countDown()
                val end = System.currentTimeMillis() + 10_000
                while (job?.isCompleted == false && System.currentTimeMillis() < end) Thread.sleep(20)
                assertTrue("Selection did not finish", job?.isCompleted == true)
                scenario.onActivity { activity ->
                    assertFalse("A stale selection replaced the played game", activity.puzzleController.isActive)
                    assertEquals(playedFen, activity.findViewById<ChessBoardView>(R.id.chessBoard).getFen())
                }
            }
        } finally { release.countDown(); dispatcher.close(); executor.shutdownNow() }
    }
}
