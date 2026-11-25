package com.example.chessanalysis.data

import android.content.Context
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ClockDefaultTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun `games start without a clock`() {
        assertFalse(SettingsRepository(context).clockEnabled)
    }

    @Test
    fun `a clock stored by an older version or chosen earlier is not carried over`() {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)
            .edit().putBoolean("clock_enabled", true).commit()
        SettingsRepository(context).clockEnabled = true
        assertFalse(SettingsRepository(context).clockEnabled)
    }
}