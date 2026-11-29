package com.example.chessanalysis.engine

import java.util.concurrent.Executors

/** Orders process-wide start/stop work without making Activity teardown wait for native I/O. */
internal class EngineLifecycle(
    private val requestStop: () -> Unit,
    private val stop: () -> Unit
) {
    private val lock = Any()
    private val executor = Executors.newSingleThreadExecutor { task ->
        Thread(task, "engine-lifecycle").apply { isDaemon = true }
    }
    private var generation = 0L
    @Volatile var ready = false

    /** Blocking: callers run this off the UI thread. Starts queued after a stop wait for that stop. */
    fun start(isCancelled: () -> Boolean = { false }, initialize: () -> Boolean): Boolean {
        val result = synchronized(lock) {
            val ticket = generation
            executor.submit<Boolean> {
                if (isCancelled() || synchronized(lock) { ticket != generation }) return@submit false
                val initialized = if (ready) true else initialize()
                if (isCancelled()) {
                    ready = false
                    requestStop()
                    stop()
                    return@submit false
                }
                synchronized(lock) {
                    if (ticket != generation) false else initialized.also { ready = it }
                }
            }
        }
        return result.get()
    }

    /** Non-blocking, including when startup or a native join is still in progress. */
    fun shutdown() = synchronized(lock) {
        generation++
        ready = false
        requestStop()
        executor.execute(stop)
    }

    /** Test/native-client barrier. Never call on the UI thread. */
    fun awaitIdle() { synchronized(lock) { executor.submit {} }.get() }
}
