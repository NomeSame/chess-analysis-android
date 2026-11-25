package com.example.chessanalysis.controller

import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import com.example.chessanalysis.R
import org.junit.Assert
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ZZDarkModeVisibilityTest {

    @Test
    fun drawerRadioButtonsStayLightOnTheDarkDrawer() {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        activity.setTheme(R.style.Theme_ChessAnalysis)

        // Production factory used by the settings drawer:
        val rb = SettingsDrawerController.drawerRadioButton(activity, "Classic")
        val luma = android.graphics.Color.luminance(rb.currentTextColor)
        System.out.println("drawerRadioButton textColor=#%06X luma=%.2f".format(rb.currentTextColor and 0xFFFFFF, luma))
        Assert.assertTrue("drawer radio button text must be light on the dark drawer (luma>=0.8)", luma >= 0.8f)
        Assert.assertEquals(SettingsDrawerController.DRAWER_TEXT_COLOR, rb.currentTextColor)
    }

    @Test
    fun unselectedRadioBallIsVisibleInDarkMode() {
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        activity.setTheme(R.style.Theme_ChessAnalysis)

        val rb = SettingsDrawerController.drawerRadioButton(activity, "Classic")
        rb.isChecked = false
        val tint = rb.buttonTintList ?: Assert.fail("drawer radio button must pin an explicit buttonTintList")
        val idleColor = (tint as android.content.res.ColorStateList).getColorForState(intArrayOf(-android.R.attr.state_checked), 0)
        val checkedColor = tint.getColorForState(intArrayOf(android.R.attr.state_checked), 0)
        System.out.println("drawer radio idle ball=#%06X checked ball=#%06X".format(idleColor and 0xFFFFFF, checkedColor and 0xFFFFFF))
        Assert.assertTrue("unselected radio ball must be visible against the dark drawer (luma>=0.3)",
            android.graphics.Color.luminance(idleColor) >= 0.3f)
        Assert.assertEquals(SettingsDrawerController.DRAWER_RADIO_IDLE, idleColor)
        Assert.assertEquals(SettingsDrawerController.DRAWER_RADIO_ACTIVE, checkedColor)
    }
}