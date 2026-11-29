package com.example.chessanalysis.data

import android.util.Log
import com.example.chessanalysis.engine.PuzzleSession
import com.github.luben.zstd.ZstdInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Downloads the puzzle CSV next to the current one and replaces it only when the new file is
 * complete and readable. Failure or cancellation leaves the previous download untouched.
 */
class PuzzleDownloader(private val targetFile: File) {

    sealed class Result {
        data class Success(val puzzleCount: Int) : Result()
        object Failed : Result()
        object Cancelled : Result()
        /** Another download is still writing. */
        object Busy : Result()
    }

    /**
     * Blocking; call off the main thread. A `.zst` [url] is decompressed on the fly, so the target
     * holds plain CSV, accompanied by its [PuzzleIndex]. [onProgress] reports each new percentage
     * of the transferred bytes, [onIndexProgress] those of the indexing that follows.
     */
    fun download(
        url: String,
        onProgress: (percent: Int) -> Unit = {},
        isCancelled: () -> Boolean = { false },
        onIndexProgress: (percent: Int) -> Unit = {}
    ): Result {
        if (!running.compareAndSet(false, true)) return Result.Busy
        val pending = File(targetFile.path + ".part")
        val index = PuzzleIndex.fileFor(targetFile)
        val pendingIndex = File(index.path + ".part")
        var connection: HttpURLConnection? = null
        try {
            targetFile.parentFile?.mkdirs()
            val http = URL(url).openConnection() as HttpURLConnection
            connection = http
            http.connectTimeout = 15000
            http.readTimeout = 30000
            // Without transparent gzip the byte count can be compared with Content-Length.
            http.setRequestProperty("Accept-Encoding", "identity")
            if (http.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${http.responseCode}")
            val total = http.contentLengthLong
            val counting = CountingInputStream(http.inputStream)
            val source = if (url.endsWith(".zst")) ZstdInputStream(counting) else counting
            val report = percentReporter(total, onProgress)
            val lines = source.use { input ->
                FileOutputStream(pending).use { output ->
                    copyLines(input, output, isCancelled) { report(counting.bytesRead) }
                }
            } ?: return Result.Cancelled
            if (total > 0 && counting.bytesRead < total) {
                throw IOException("Truncated download: ${counting.bytesRead}/$total bytes")
            }
            if (!isPuzzleCsv(pending)) throw IOException("Downloaded file is no puzzle CSV")
            if (!PuzzleIndex.build(pending, pendingIndex, onIndexProgress, isCancelled)) return Result.Cancelled
            if (isCancelled()) return Result.Cancelled
            synchronized(PuzzleIndex.lock) {
                AtomicTextFile.publish(pending, targetFile)
                // The new CSV is in place; should this fail, the next selection rebuilds the index.
                runCatching { PuzzleIndex.publish(pendingIndex, index) }
                    .onFailure { Log.w(TAG, "Could not publish the puzzle index", it) }
            }
            return Result.Success(lines - 1)   // without the header
        } catch (e: Exception) {
            if (isCancelled()) return Result.Cancelled
            Log.e(TAG, "Download failed", e)
            return Result.Failed
        } finally {
            pending.delete()   // already renamed after a successful publication
            pendingIndex.delete()
            connection?.disconnect()
            running.set(false)
        }
    }

    /** Copies and syncs the whole stream; returns its number of lines, or null when cancelled. */
    private fun copyLines(
        input: InputStream,
        output: FileOutputStream,
        isCancelled: () -> Boolean,
        onChunk: () -> Unit
    ): Int? {
        val newline = '\n'.code.toByte()
        val buffer = ByteArray(64 * 1024)
        var lineBreaks = 0
        var lastByte = newline
        while (!isCancelled()) {
            val read = input.read(buffer)
            if (read == -1) {
                output.fd.sync()
                return lineBreaks + if (lastByte == newline) 0 else 1
            }
            if (read == 0) continue
            output.write(buffer, 0, read)
            for (i in 0 until read) if (buffer[i] == newline) lineBreaks++
            lastByte = buffer[read - 1]
            onChunk()
        }
        return null
    }

    /** Header plus at least one playable puzzle near the start (reads only the first lines). */
    private fun isPuzzleCsv(file: File): Boolean = file.bufferedReader().use { reader ->
        reader.readLine()?.startsWith(PuzzleCsv.HEADER_PREFIX) == true &&
            generateSequence { reader.readLine() }.take(VALIDATED_LINES)
                .any { line -> PuzzleCsv.parseLine(line)?.let(PuzzleSession::isPlayable) == true }
    }

    private companion object {
        const val TAG = "Puzzle"
        const val VALIDATED_LINES = 1000
        /** Process-wide: every instance writes the same `.part` file. */
        val running = AtomicBoolean()
    }
}

/** Turns processed byte counts into one callback per new percentage of [total]. */
internal fun percentReporter(total: Long, onProgress: (Int) -> Unit): (Long) -> Unit {
    var last = -1
    return { bytes ->
        if (total > 0) {
            val percent = ((bytes * 100) / total).toInt().coerceIn(0, 100)
            if (percent != last) { last = percent; onProgress(percent) }
        }
    }
}

/**
 * Counts bytes pulled from the wrapped stream so progress can be reported against the size of the
 * source, also while the *decompressed* bytes are read off a zstd stream.
 */
internal class CountingInputStream(stream: InputStream) : FilterInputStream(stream) {
    @Volatile var bytesRead = 0L
        private set
    override fun read(): Int = super.read().also { if (it != -1) bytesRead++ }
    override fun read(b: ByteArray, off: Int, len: Int): Int =
        super.read(b, off, len).also { if (it != -1) bytesRead += it }
}
