package com.example.chessanalysis.engine

/** Monotonic chess clock; rendering frequency never changes the amount of time charged. */
class GameClock(private val nowMs: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private var whiteMs = 0L
    private var blackMs = 0L
    private var since = 0L
    private var whiteToMove = true
    var active = false
        private set
    var running = false
        private set

    fun start(initialMs: Long, whiteToMove: Boolean) {
        require(initialMs > 0)
        whiteMs = initialMs
        blackMs = initialMs
        this.whiteToMove = whiteToMove
        since = nowMs()
        active = true
        running = true
    }

    fun remaining(white: Boolean): Long {
        val stored = if (white) whiteMs else blackMs
        val elapsed = if (running && white == whiteToMove) (nowMs() - since).coerceAtLeast(0) else 0
        return (stored - elapsed).coerceAtLeast(0)
    }

    /** Commits a turn change once. Repeated rendering/callbacks do not award extra increment. */
    fun movePlayed(nextWhiteToMove: Boolean, incrementMs: Long) {
        require(incrementMs >= 0)
        if (!running || nextWhiteToMove == whiteToMove) return
        val left = remaining(whiteToMove)
        if (whiteToMove) whiteMs = if (left > 0) left + incrementMs else 0
        else blackMs = if (left > 0) left + incrementMs else 0
        whiteToMove = nextWhiteToMove
        since = nowMs()
    }

    fun expiredSide(): Boolean? = when {
        !active -> null
        remaining(true) == 0L -> true
        remaining(false) == 0L -> false
        else -> null
    }

    fun stop() {
        whiteMs = remaining(true)
        blackMs = remaining(false)
        running = false
    }

    fun reset() {
        running = false
        active = false
        whiteMs = 0
        blackMs = 0
    }
}
