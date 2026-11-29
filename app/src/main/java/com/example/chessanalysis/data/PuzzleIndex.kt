package com.example.chessanalysis.data

import java.io.Closeable
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.zip.CRC32
import kotlin.coroutines.cancellation.CancellationException

/**
 * Compact side file of a downloaded puzzle CSV with 8 bytes per puzzle (byte offset of its line,
 * rating, theme groups). A selection reads this instead of parsing the whole CSV and then fetches
 * only the chosen lines.
 *
 * An index belongs to exactly one CSV (length and timestamp in its header). It is derived data:
 * missing, damaged or outdated, it is rebuilt from the CSV.
 */
internal object PuzzleIndex {
    private const val MAGIC = 0x505A4958   // "PZIX"
    private const val VERSION = 2
    private const val HEADER_BYTES = 36    // magic, version, CSV length, CSV timestamp, count, records CRC
    private const val RECORD_BYTES = 8     // offset (unsigned 32 bit), rating, group mask
    private const val BUFFER_BYTES = 256 * 1024
    private const val MAX_CSV_BYTES = 0xFFFFFFFFL
    const val MAX_RATING = 4095
    private const val FIELDS_NEEDED = 8    // commas up to the end of the themes field

    /** Held while a CSV and its index are replaced or opened together. */
    val lock = Any()
    /** One rebuild at a time: they share the temporary file. */
    private val rebuildLock = Any()

    private val groupBits: Map<String, Int> = HashMap<String, Int>().apply {
        for (group in PuzzleThemeGroup.entries) for (theme in group.themes) {
            put(theme, (get(theme) ?: 0) or (1 shl group.ordinal))
        }
    }

    /** Bit `n` set: one of the themes belongs to the theme group with ordinal `n`. */
    fun groupMask(themes: List<String>): Int = themes.fold(0) { mask, theme -> mask or (groupBits[theme] ?: 0) }

    fun fileFor(csv: File): File = File(csv.parentFile, csv.nameWithoutExtension + ".idx")

    /**
     * Writes the index of [csv] to [target]. [onProgress] reports each new percentage.
     * @return false if cancelled
     */
    fun build(csv: File, target: File, onProgress: (Int) -> Unit = {}, isCancelled: () -> Boolean = { false }): Boolean {
        val length = csv.length()
        val modified = csv.lastModified()
        if (length > MAX_CSV_BYTES) throw IOException("Puzzle file too large to index: $length bytes")
        val themes = ThemeTable()
        val checksum = CRC32()
        var count = 0
        val report = percentReporter(length, onProgress)
        FileOutputStream(target).use { output ->
            val records = ByteBuffer.allocate(RECORD_BYTES * 8192)
            fun flush() {
                checksum.update(records.array(), 0, records.position())
                output.write(records.array(), 0, records.position())
                records.clear()
            }
            output.write(ByteArray(HEADER_BYTES))   // filled in last: a partial file never looks valid
            csv.inputStream().use { input ->
                val buffer = ByteArray(BUFFER_BYTES)
                var bufferOffset = 0L          // position of buffer[0] in the file
                var filled = 0
                var isHeader = true
                var skipping = false           // inside a line longer than the buffer
                fun line(start: Int, end: Int) {
                    if (isHeader) { isHeader = false; return }
                    if (skipping) { skipping = false; return }
                    val entry = entry(buffer, start, end, themes)
                    if (entry < 0) return
                    if (!records.hasRemaining()) flush()
                    records.putInt((bufferOffset + start).toInt()).putShort((entry ushr 16).toShort()).putShort(entry.toShort())
                    count++
                }
                while (true) {
                    if (isCancelled()) return false
                    val read = input.read(buffer, filled, buffer.size - filled)
                    var start = 0
                    if (read > 0) {
                        val end = filled + read
                        for (i in filled until end) if (buffer[i] == NEWLINE) { line(start, i); start = i + 1 }
                        filled = end
                    }
                    if (read == -1) {
                        if (filled > 0) line(0, filled)   // last line without a line break
                        break
                    }
                    if (start == 0 && filled == buffer.size) {
                        skipping = true
                        start = filled
                    }
                    System.arraycopy(buffer, start, buffer, 0, filled - start)
                    bufferOffset += start
                    filled -= start
                    report(bufferOffset)
                }
            }
            flush()
            output.fd.sync()
        }
        RandomAccessFile(target, "rw").use {
            it.writeInt(MAGIC); it.writeInt(VERSION); it.writeLong(length); it.writeLong(modified); it.writeInt(count)
            it.writeLong(checksum.value)
            it.fd.sync()
        }
        return true
    }

    /** Replaces the index by the completely written [pending] one. */
    fun publish(pending: File, target: File) = synchronized(lock) {
        // No backup needed: an index lost here is rebuilt from the CSV.
        if (target.exists() && !target.delete()) throw IOException("Cannot replace ${target.path}")
        if (!pending.renameTo(target)) throw IOException("Cannot publish ${pending.path}")
    }

    /** Builds and publishes the index of [csv] unless a current one exists. False if cancelled. */
    fun rebuild(csv: File, onProgress: (Int) -> Unit = {}, isCancelled: () -> Boolean = { false }): Boolean =
        synchronized(rebuildLock) {
            val target = fileFor(csv)
            if (recordCount(csv, target, isCancelled) != null) return true
            val pending = File(target.path + ".tmp")
            try {
                if (!build(csv, pending, onProgress, isCancelled)) return false
                synchronized(lock) {
                    // A download can replace the CSV while the old open file is being indexed.
                    // Never overwrite its new index with one belonging to that old file.
                    if (recordCount(csv, pending, isCancelled) != null) publish(pending, target)
                }
                true
            } finally {
                pending.delete()
            }
        }

    /** The index and CSV opened as a pair, or null if there is no index matching [csv]. */
    fun open(csv: File, isCancelled: () -> Boolean = { false }): Snapshot? = synchronized(lock) {
        val index = fileFor(csv)
        val count = recordCount(csv, index, isCancelled) ?: return null
        val records = RandomAccessFile(index, "r")
        try {
            Snapshot(RandomAccessFile(csv, "r"), records, count)
        } catch (e: IOException) {
            records.close()
            throw e
        }
    }

    private fun recordCount(csv: File, index: File, isCancelled: () -> Boolean = { false }): Int? {
        if (!index.isFile || index.length() < HEADER_BYTES) return null
        return try {
            DataInputStream(index.inputStream()).use {
                if (it.readInt() != MAGIC || it.readInt() != VERSION) return null
                if (it.readLong() != csv.length() || it.readLong() != csv.lastModified()) return null
                val count = it.readInt()
                if (count < 0 || index.length() != HEADER_BYTES + count.toLong() * RECORD_BYTES) return null
                val expected = it.readLong()
                val checksum = CRC32()
                val buffer = ByteArray(BUFFER_BYTES)
                while (true) {
                    if (isCancelled()) throw CancellationException("Puzzle index verification cancelled")
                    val read = it.read(buffer)
                    if (read == -1) break
                    checksum.update(buffer, 0, read)
                }
                count.takeIf { checksum.value == expected }
            }
        } catch (e: IOException) {
            null
        }
    }

    fun interface Record {
        fun accept(rating: Int, groupMask: Int, offset: Long)
    }

    /** Keeps both files open, so a download published meanwhile does not mix old and new data. */
    class Snapshot(private val csv: RandomAccessFile, private val index: RandomAccessFile, val count: Int) : Closeable {

        /** Reports all records in file order; [checkpoint] is called between blocks. */
        fun forEach(checkpoint: () -> Unit, record: Record) {
            val buffer = ByteArray(RECORD_BYTES * 8192)
            index.seek(HEADER_BYTES.toLong())
            var remaining = count
            while (remaining > 0) {
                checkpoint()
                val records = minOf(remaining, buffer.size / RECORD_BYTES)
                index.readFully(buffer, 0, records * RECORD_BYTES)
                var at = 0
                repeat(records) {
                    val offset = ((buffer.unsigned(at) shl 24) or (buffer.unsigned(at + 1) shl 16) or
                        (buffer.unsigned(at + 2) shl 8) or buffer.unsigned(at + 3)).toLong() and MAX_CSV_BYTES
                    val rating = (buffer.unsigned(at + 4) shl 8) or buffer.unsigned(at + 5)
                    val mask = (buffer.unsigned(at + 6) shl 8) or buffer.unsigned(at + 7)
                    record.accept(rating, mask, offset)
                    at += RECORD_BYTES
                }
                remaining -= records
            }
        }

        /** The CSV line starting at [offset], without its line break. */
        fun line(offset: Long): String {
            csv.seek(offset)
            var buffer = ByteArray(512)
            var filled = 0
            while (true) {
                val read = csv.read(buffer, filled, buffer.size - filled)
                if (read == -1) break
                for (i in filled until filled + read) {
                    if (buffer[i] == NEWLINE) return String(buffer, 0, i, Charsets.UTF_8).trimEnd('\r')
                }
                filled += read
                if (filled == buffer.size) {
                    if (filled >= BUFFER_BYTES) throw IOException("Puzzle line too long at $offset")
                    buffer = buffer.copyOf(filled * 2)
                }
            }
            return String(buffer, 0, filled, Charsets.UTF_8).trimEnd('\r')
        }

        override fun close() {
            try { csv.close() } finally { index.close() }
        }

        private fun ByteArray.unsigned(at: Int): Int = this[at].toInt() and 0xFF
    }

    private const val NEWLINE = '\n'.code.toByte()
    private const val COMMA = ','.code.toByte()
    private const val QUOTE = '"'.code.toByte()
    private const val SPACE = ' '.code.toByte()

    /**
     * `rating shl 16 or groupMask` of the line in `bytes[start until end]`, or -1 if it is
     * unreadable or has no theme any selection could ask for. Works on bytes: millions of lines.
     */
    private fun entry(bytes: ByteArray, start: Int, end: Int, themes: ThemeTable): Int {
        val commas = themes.commas
        var found = 0
        var i = start
        while (i < end && found < FIELDS_NEEDED) {
            when (bytes[i]) {
                COMMA -> commas[found++] = i
                QUOTE -> return quotedEntry(String(bytes, start, end - start, Charsets.UTF_8))
            }
            i++
        }
        if (found < FIELDS_NEEDED) return -1
        var rating = 0
        val ratingStart = commas[2] + 1
        if (ratingStart == commas[3]) return -1
        if (commas[3] - ratingStart > 5) return quotedEntry(String(bytes, start, end - start, Charsets.UTF_8))
        for (at in ratingStart until commas[3]) {
            val digit = bytes[at] - '0'.code
            if (digit !in 0..9) return quotedEntry(String(bytes, start, end - start, Charsets.UTF_8))
            rating = rating * 10 + digit
        }
        var mask = 0
        var wordStart = commas[6] + 1
        for (at in wordStart..commas[7]) {
            if (at == commas[7] || bytes[at] == SPACE) {
                if (at > wordStart) mask = mask or themes.mask(bytes, wordStart, at)
                wordStart = at + 1
            }
        }
        return if (mask == 0 || rating !in 0..MAX_RATING) -1 else (rating shl 16) or mask
    }

    private fun quotedEntry(line: String): Int {
        val summary = PuzzleCsv.summary(line.trimEnd('\r'), 0..MAX_RATING) ?: return -1
        val mask = groupMask(summary.themes)
        return if (mask == 0) -1 else (summary.rating shl 16) or mask
    }

    /** Theme name -> group mask, looked up from bytes without creating a String. */
    private class ThemeTable {
        val commas = IntArray(FIELDS_NEEDED)
        private val names = arrayOfNulls<ByteArray>(SLOTS)
        private val masks = IntArray(SLOTS)

        init {
            for ((theme, mask) in groupBits) {
                val bytes = theme.toByteArray(Charsets.UTF_8)
                var slot = slot(bytes, 0, bytes.size)
                while (names[slot] != null) slot = (slot + 1) % SLOTS
                names[slot] = bytes
                masks[slot] = mask
            }
        }

        fun mask(bytes: ByteArray, from: Int, to: Int): Int {
            var slot = slot(bytes, from, to)
            while (true) {
                val name = names[slot] ?: return 0
                if (name.size == to - from && matches(name, bytes, from)) return masks[slot]
                slot = (slot + 1) % SLOTS
            }
        }

        private fun matches(name: ByteArray, bytes: ByteArray, from: Int): Boolean {
            for (i in name.indices) if (name[i] != bytes[from + i]) return false
            return true
        }

        private fun slot(bytes: ByteArray, from: Int, to: Int): Int {
            var hash = 0
            for (i in from until to) hash = hash * 31 + bytes[i]
            return hash and (SLOTS - 1)
        }

        private companion object { const val SLOTS = 256 }   // far more than there are themes
    }
}
