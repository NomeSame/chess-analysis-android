package com.example.chessanalysis.controller

import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.chessanalysis.R
import com.example.chessanalysis.data.Puzzle
import com.example.chessanalysis.data.PuzzleDownloader
import com.example.chessanalysis.data.PuzzleManager
import com.example.chessanalysis.state.PuzzleDownloadViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Both slow puzzle operations (download, selection): off the main thread, visible and cancellable. */
class PuzzleLoadController(
    private val activity: AppCompatActivity,
    private val downloads: PuzzleDownloadViewModel,
    private val io: CoroutineDispatcher = Dispatchers.IO
) {
    private var selection: Job? = null
    private var selectionDialog: AlertDialog? = null
    private var downloadBar: Snackbar? = null

    internal companion object {
        /** Faster selections (e.g. the bundled seed alone) show no dialog at all. */
        const val DIALOG_DELAY_MS = 250L
    }

    fun observeDownload() {
        activity.lifecycleScope.launch { downloads.state.collect(::render) }
    }

    fun startDownload() {
        // Only the application context may live as long as the download.
        val manager = PuzzleManager(activity.applicationContext)
        downloads.start(io) { onProgress, onPreparing, isCancelled ->
            manager.downloadPuzzles(onProgress = onProgress, isCancelled = isCancelled, onIndexProgress = onPreparing)
        }
    }

    /**
     * Runs the blocking [select] in the background and hands its puzzles to [onLoaded] on the main
     * thread, unless the selection is cancelled first. A newer call replaces a running one.
     */
    fun load(
        select: (onProgress: (Int) -> Unit, isCancelled: () -> Boolean) -> List<Puzzle>,
        onLoaded: (List<Puzzle>) -> Unit
    ): Job {
        cancelSelection()
        val dialog = MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.puzzle_loading)
            .setMessage(activity.getString(R.string.percent_fmt, 0))
            .setNegativeButton(android.R.string.cancel) { _, _ -> cancelSelection() }
            .setOnCancelListener { cancelSelection() }
            .create()
        selectionDialog = dialog
        val job = activity.lifecycleScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            val reveal = launch { delay(DIALOG_DELAY_MS); dialog.show() }
            try {
                val puzzles = withContext(io) {
                    val worker = this
                    select(
                        { percent -> activity.runOnUiThread { dialog.setMessage(activity.getString(R.string.percent_fmt, percent)) } },
                        { !worker.isActive }
                    )
                }
                reveal.cancel()
                dialog.dismiss()
                selection = null   // entering the puzzle must not cancel its own load
                onLoaded(puzzles)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("Puzzle", "Selection failed", e)
                showMessage(activity.getString(R.string.puzzle_load_failed))
            } finally {
                reveal.cancel()
                dialog.dismiss()
            }
        }
        selection = job
        job.start()
        return job
    }

    fun cancelSelection() {
        selection?.cancel()
        selection = null
        selectionDialog?.dismiss()
        selectionDialog = null
    }

    private fun render(state: PuzzleDownloadViewModel.State) {
        when (state) {
            PuzzleDownloadViewModel.State.Idle -> Unit
            is PuzzleDownloadViewModel.State.Running -> {
                val text = activity.getString(
                    if (state.preparing) R.string.puzzle_preparing_fmt else R.string.puzzle_downloading_fmt, state.percent
                )
                val bar = downloadBar ?: Snackbar.make(activity.findViewById(R.id.drawerLayout), text, Snackbar.LENGTH_INDEFINITE)
                    .setAction(android.R.string.cancel) { downloads.cancel() }
                    .also { downloadBar = it }
                bar.setText(text)
                // Another message may have replaced the bar; cancelling must stay reachable.
                if (!bar.isShownOrQueued) bar.show()
            }
            is PuzzleDownloadViewModel.State.Finished -> {
                downloadBar?.dismiss()
                downloadBar = null
                showMessage(resultText(state.result))
                downloads.consume()
            }
        }
    }

    private fun resultText(result: PuzzleDownloader.Result): String = when (result) {
        is PuzzleDownloader.Result.Success -> activity.getString(R.string.puzzle_download_done, result.puzzleCount)
        PuzzleDownloader.Result.Cancelled -> activity.getString(R.string.puzzle_download_cancelled)
        PuzzleDownloader.Result.Failed, PuzzleDownloader.Result.Busy -> activity.getString(R.string.puzzle_download_failed)
    }

    private fun showMessage(text: String) {
        Snackbar.make(activity.findViewById(R.id.drawerLayout), text, Snackbar.LENGTH_LONG).show()
    }
}
