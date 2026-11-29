package com.example.chessanalysis

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.luben.zstd.Zstd
import com.github.luben.zstd.ZstdInputStream
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

/** The download relies on the native decoder rejecting a cut-off frame (not testable on the JVM). */
@RunWith(AndroidJUnit4::class)
class PuzzleZstdDeviceTest {
    @Test fun aTruncatedFrameFailsInsteadOfEndingQuietly() {
        val data = ByteArray(200_000) { (it % 251).toByte() }
        val packed = Zstd.compress(data)
        assertArrayEquals(data, ZstdInputStream(packed.inputStream()).use { it.readBytes() })
        assertThrows(IOException::class.java) {
            ZstdInputStream(packed.copyOf(packed.size - 8).inputStream()).use { it.readBytes() }
        }
    }
}
