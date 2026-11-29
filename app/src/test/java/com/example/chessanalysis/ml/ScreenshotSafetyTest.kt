package com.example.chessanalysis.ml

import android.graphics.Bitmap
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ScreenshotSafetyTest {
    @Test fun rescalingAnImmutableSquareNeverRecyclesTheCallerBitmap() {
        val source = Bitmap.createBitmap(768, 768, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, false)
        val cropped = ScreenshotImporter.cropBoard(source)
        try {
            assertNotNull(cropped)
            assertFalse("cropBoard must leave its input usable for recognize", source.isRecycled)
        } finally { cropped?.recycle(); source.recycle() }
    }

    @Test fun exactSizeCropOwnsItsBitmapWhenTheInputIsRecycled() {
        val source = Bitmap.createBitmap(384, 384, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, false)
        val cropped = ScreenshotImporter.cropBoard(source)!!
        source.recycle()
        try { assertFalse("The retained correction crop must survive input cleanup", cropped.isRecycled) }
        finally { cropped.recycle() }
    }

    @Test fun incompleteCorrectionMasksCannotCrashTemplateRebuilding() {
        val base = Array(12) { BooleanArray(28 * 28) { true } }
        val result = OnDeviceFineTuner(RuntimeEnvironment.getApplication()).computeWeightedTemplates(
            listOf(PieceTemplateMatcher.CorrectionSample(listOf(1), 'P')), base
        )
        assertArrayEquals(base[0], result[0])
    }
}
