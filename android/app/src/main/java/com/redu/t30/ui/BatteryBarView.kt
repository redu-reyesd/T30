package com.redu.t30.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import java.util.Locale

/**
 * Horizontal battery voltage bar (10–16 V). Red zone below 11.5 V,
 * big readout always visible (ANDROID_PLAN.md §3).
 */
class BatteryBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    companion object {
        private val GREEN = Color.parseColor("#3DDC84")
        private val RED = Color.parseColor("#EF5350")
        private val LOW_TINT = Color.parseColor("#55EF5350")
    }

    var minValue: Float = 10f
    var maxValue: Float = 16f
    var lowFrom: Float = 11.5f

    var value: Float? = null
        set(v) {
            field = v
            invalidate()
        }

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2A2F36")
    }
    private val lowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = LOW_TINT
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = GREEN
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#9AA0A6")
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val d = resources.displayMetrics.density
        val textSize = 13f * d

        // Header row: label left, value right
        labelPaint.textSize = textSize
        textPaint.textSize = textSize
        canvas.drawText("BATTERY", 0f, textSize, labelPaint)
        val v = value
        val valueStr = if (v != null) String.format(Locale.US, "%.1f V", v) else "--"
        canvas.drawText(valueStr, w - textPaint.measureText(valueStr), textSize, textPaint)

        // Bar
        val barTop = textSize + 10f * d
        val barBottom = h - 4f * d
        val barH = (barBottom - barTop).coerceAtLeast(1f)
        val radius = barH / 2f
        val track = RectF(0f, barTop, w, barBottom)
        canvas.drawRoundRect(track, radius, radius, trackPaint)

        if (v != null) {
            val span = maxValue - minValue
            if (span > 0f) {
                val frac = ((v - minValue) / span).coerceIn(0f, 1f)
                val lowFrac = ((lowFrom - minValue) / span).coerceIn(0f, 1f)
                // Low-voltage zone tint
                val lowW = w * lowFrac
                if (lowW > 0f) {
                    canvas.drawRoundRect(RectF(0f, barTop, lowW, barBottom), radius, radius, lowPaint)
                }
                // Value fill (red when inside the low zone)
                fillPaint.color = if (v < lowFrom) RED else GREEN
                val fillW = w * frac
                if (fillW > 0f) {
                    val rx = minOf(radius, fillW / 2f)
                    canvas.drawRoundRect(RectF(0f, barTop, fillW, barBottom), rx, rx, fillPaint)
                }
            }
        }
    }
}