package com.example.chessanalysis.engine

import android.content.Context

object EngineHolder {
    val engine = StockfishEngine()
    val analyzer = LiveAnalyzer(engine)
    private val lifecycle = EngineLifecycle(engine::requestShutdown) {
        analyzer.stop()
        analyzer.awaitStopped()
        engine.shutdown()
    }
    var ready: Boolean
        get() = lifecycle.ready
        set(value) { lifecycle.ready = value }

    /** Starts the shared engine if needed. Blocking; call off the main thread. */
    fun start(context: Context, isCancelled: () -> Boolean = { false }): Boolean {
        val app = context.applicationContext
        return lifecycle.start(isCancelled) { engine.init(app) }
    }

    /** Stops analysis and engine, also while [start] is still running. */
    fun shutdown() { lifecycle.shutdown() }

    /** Off-main barrier for tests handing the process-wide JNI engine to a different client. */
    fun awaitShutdown() { lifecycle.awaitIdle() }
}
