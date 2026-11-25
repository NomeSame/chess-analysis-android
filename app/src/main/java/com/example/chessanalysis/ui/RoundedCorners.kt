package com.example.chessanalysis.ui

import android.graphics.Outline
import android.view.View
import android.view.ViewOutlineProvider

/** Clips the view on the GPU, so its own drawing code stays rectangular. */
fun View.roundCorners(radiusDp: Float, drawnHeight: () -> Int = { height }) {
    val radius = radiusDp * resources.displayMetrics.density
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) =
            outline.setRoundRect(0, 0, view.width, drawnHeight(), radius)
    }
    clipToOutline = true
}
