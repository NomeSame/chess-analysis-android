package com.example.chessanalysis.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import com.example.chessanalysis.R
import com.example.chessanalysis.model.MoveClass

class MoveClassBarChart @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private data class Bar(val cls: MoveClass, val count: Int)

    private var bars: List<Bar> = emptyList()
    private val d = resources.displayMetrics.density
    private val rowH = 32 * d
    private val barH = 10 * d
    private val labelW = 96 * d
    private val countW = 44 * d

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.surface_high) }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.text_secondary)
        textSize = 14 * resources.displayMetrics.scaledDensity
    }
    private val countPaint = Paint(labelPaint).apply {
        color = context.getColor(R.color.text_primary)
        textAlign = Paint.Align.RIGHT
    }

    fun setData(counts: Map<String, Int>) {
        bars = MoveClass.entries
            .filter { (counts[it.name] ?: 0) > 0 }
            .map { Bar(it, counts.getValue(it.name)) }
        contentDescription = bars.joinToString { "${it.cls.label} ${it.count}" }
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), (bars.size * rowH).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val maxCount = bars.maxOfOrNull { it.count } ?: return
        val plotW = width - labelW - countW
        bars.forEachIndexed { i, bar ->
            val cy = i * rowH + rowH / 2f
            val baseline = cy - (labelPaint.ascent() + labelPaint.descent()) / 2f
            canvas.drawText(bar.cls.label, 0f, baseline, labelPaint)
            val top = cy - barH / 2f
            val r = barH / 2f
            canvas.drawRoundRect(labelW, top, labelW + plotW, top + barH, r, r, trackPaint)
            barPaint.color = bar.cls.color
            canvas.drawRoundRect(labelW, top, labelW + maxOf(plotW * bar.count / maxCount, barH), top + barH, r, r, barPaint)
            canvas.drawText(bar.count.toString(), width.toFloat(), baseline, countPaint)
        }
    }
}
