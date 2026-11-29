package com.example.chessanalysis.engine

/** UCI transport used by the single analysis worker; native code stays behind this boundary. */
interface AnalysisEngine {
    fun setMultiPv(n: Int)
    fun setElo(elo: Int, applyImmediately: Boolean = false)
    fun stop()
    fun getResponse(): String
    fun clearHash()
    fun setPosition(fen: String, moves: List<String> = emptyList())
    fun startSearch(depth: Int, movetimeMs: Long? = null)
    fun go(depth: Int? = null, movetime: Long? = null): String
    fun sendCommand(command: String)
}
