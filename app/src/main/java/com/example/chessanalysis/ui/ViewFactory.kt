package com.example.chessanalysis.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.Button
import com.example.chessanalysis.R
import com.google.android.material.button.MaterialButton
import android.widget.LinearLayout
import android.widget.TextView

object ViewFactory {
    fun makeActionButton(text: String, filled: Boolean, ctx: Context): Button {
        val d = ctx.resources.displayMetrics.density
        val style = if (filled) com.google.android.material.R.attr.materialButtonStyle
        else com.google.android.material.R.attr.materialButtonOutlinedStyle
        return MaterialButton(ctx, null, style).apply {
            this.text = text
            minimumHeight = (56 * d).toInt()
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = ((if (filled) 16 else 10) * d).toInt() }
        }
    }

    fun sectionLabel(text: String, topPad: Int, ctx: Context): TextView = TextView(ctx).apply {
        this.text = text
        textSize = 14f
        setTextColor(ctx.getColor(R.color.text_secondary))
        setPadding(0, topPad, 0, (4 * ctx.resources.displayMetrics.density).toInt())
    }

    fun darken(c: Int): Int {
        val f = 0.82f
        return Color.rgb((Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())
    }

    fun pickerBg(base: Int, selected: Boolean, ctx: Context): GradientDrawable {
        val d = ctx.resources.displayMetrics.density
        return GradientDrawable().apply {
            cornerRadius = 6 * d
            if (selected) {
                setColor(darken(base))
                setStroke((3 * d).toInt(), ctx.getColor(R.color.accent))
            } else {
                setColor(base)
                setStroke((1 * d).toInt(), ctx.getColor(R.color.outline))
            }
        }
    }

    fun segBg(selected: Boolean, left: Boolean, ctx: Context): GradientDrawable = GradientDrawable().apply {
        val density = ctx.resources.displayMetrics.density
        val r = 12 * density
        cornerRadii = if (left) floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
        else floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
        setColor(if (selected) ctx.getColor(R.color.accent) else Color.TRANSPARENT)
        setStroke((1 * density).toInt(), ctx.getColor(R.color.accent))
    }
}
