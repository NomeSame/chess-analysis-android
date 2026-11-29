package com.example.chessanalysis.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.chessanalysis.data.PuzzleDownloader
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The puzzle download takes minutes: it survives rotation and ends with the screen. */
class PuzzleDownloadViewModel : ViewModel() {
    sealed class State {
        object Idle : State()
        /** [preparing]: the transfer is done and the new file is being indexed. */
        data class Running(val percent: Int, val preparing: Boolean = false) : State()
        data class Finished(val result: PuzzleDownloader.Result) : State()
    }

    private val mutableState = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = mutableState.asStateFlow()
    private var job: Job? = null

    /**
     * Runs [download] unless one is already running. The lambda outlives the Activity, so it must
     * not capture one.
     */
    fun start(
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
        download: (onProgress: (Int) -> Unit, onPreparing: (Int) -> Unit, isCancelled: () -> Boolean) -> PuzzleDownloader.Result
    ) {
        if (mutableState.value is State.Running) return
        mutableState.value = State.Running(0)
        job = viewModelScope.launch {
            val result = try {
                withContext(dispatcher) {
                    val worker = this
                    fun report(running: State.Running) =
                        mutableState.update { if (it is State.Running && worker.isActive) running else it }
                    download(
                        { percent -> report(State.Running(percent)) },
                        { percent -> report(State.Running(percent, preparing = true)) },
                        { !worker.isActive }
                    )
                }
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("Puzzle", "Download failed", e)
                PuzzleDownloader.Result.Failed
            }
            mutableState.value = State.Finished(result)
        }
    }

    /** Stops the running download; the previous puzzle file stays. */
    fun cancel() {
        if (mutableState.value !is State.Running) return
        job?.cancel()
        mutableState.value = State.Finished(PuzzleDownloader.Result.Cancelled)
    }

    /** The result was shown. */
    fun consume() {
        if (mutableState.value is State.Finished) mutableState.value = State.Idle
    }
}
