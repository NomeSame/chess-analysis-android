package com.example.chessanalysis.engine

import java.io.File
import java.io.IOException

/** Picks the fastest Stockfish build this CPU can execute; both builds compute identical results. */
object StockfishLibrary {
    const val BASELINE = "stockfish_jni"
    const val DOTPROD = "stockfish_jni_dotprod"

    fun forThisDevice(): String = select(
        try {
            File("/proc/cpuinfo").readText()
        } catch (_: IOException) {
            ""
        }
    )

    /** Every core must report `asimddp`, because the scheduler may move the search to any of them. */
    fun select(cpuInfo: String): String {
        val features = cpuInfo.lineSequence()
            .filter { it.substringBefore(':').trim() == "Features" }
            .map { it.substringAfter(':').trim().split(Regex("\\s+")) }
            .toList()
        return if (features.isNotEmpty() && features.all { "asimddp" in it }) DOTPROD else BASELINE
    }
}
