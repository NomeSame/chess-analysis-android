package com.example.chessanalysis.data

import java.io.File

/** Durable replacement with recovery, including Windows where rename cannot replace a file. */
internal object AtomicTextFile {
    @Synchronized
    fun read(file: File): String {
        recover(file)
        return file.readText(Charsets.UTF_8)
    }

    @Synchronized
    fun write(file: File, text: String) {
        recover(file)
        val pending = File(file.path + ".new")
        file.parentFile?.mkdirs()
        try {
            pending.outputStream().use { output ->
                output.write(text.toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            publish(pending, file)
        } catch (error: Exception) {
            pending.delete()
            throw error
        }
    }

    /**
     * Replaces [file] by the completely written and synced [pending] file (text or binary). On
     * failure the previous [file] is restored.
     */
    @Synchronized
    fun publish(pending: File, file: File) {
        recover(file)
        val backup = File(file.path + ".bak")
        try {
            check(!file.exists() || file.renameTo(backup)) { "Cannot back up ${file.path}" }
            check(pending.renameTo(file)) { "Cannot publish ${pending.path}" }
            check(!backup.exists() || backup.delete()) { "Cannot finish ${file.path}" }
        } catch (error: Exception) {
            runCatching { recover(file) }.exceptionOrNull()?.let(error::addSuppressed)
            throw error
        }
    }

    /** Restores the previous version if a replacement of [file] was interrupted. */
    @Synchronized
    fun recover(file: File) {
        val backup = File(file.path + ".bak")
        if (backup.exists()) {
            check(!file.exists() || file.delete()) { "Cannot discard incomplete ${file.path}" }
            check(backup.renameTo(file)) { "Cannot restore ${backup.path}" }
        }
    }
}
