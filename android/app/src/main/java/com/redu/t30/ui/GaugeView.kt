package com.redu.t30.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

/**
 * Circular gauge (M2): 270° track, colored zone ring, needle, big numeric
 * readout underneath (always visible, per ANDROID_PLAN.md §3).
 * Driven by a fake data source until M3 wires the real scanner.
 */
class GaugeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    companion object {
        private const val START_ANGLE = 135f
        private const val SWEEP = 270f
        private val GREEN = Color.parseColor("#3DDC84")
        private val ORANGE = Color.parseColor("#FFA726")
        private val RED = Color.parseColor("#EF5350")
        private val TRACK = Color.parseColor("#2A2F36")
    }

    private val zonePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
    }
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = TRACK
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val needlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL_AND_STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#ECEFF1")
    }
    private val hubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#ECEFF1")
    }
    private val bigTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#9AA0A6")
        textAlign = Paint.Align.CENTER
    }

    var label: String = ""
    var minValue: Float = 0f
    var maxValue: Float = 100f

    /** [warningFrom, criticalFrom) draws orange, [criticalFrom, max] red. Null = no zone. */
    var warningFrom: Float? = null
        set(v) {
            field = v
            invalidate()
        }
    var criticalFrom: Float? = null
        set(v) {
            field = v
            invalidate()
        }

    /** null → readout shows "--" and no needle. */
    var value: Float? = null
        set(v) {
            field = v
            invalidate()
        }

    private fun zoneColor(v: Float): Int {
        val crit = criticalFrom
        val warn = warningFrom
        return when {
            crit != null && v >= crit -> RED
            warn != null && v >= warn -> ORANGE
            else -> GREEN
        }
    }

    private fun angleFor(v: Float): Float {
        val span = maxValue - minValue
        if (span <= 0f) return START_ANGLE
        val frac = ((v - minValue) / span).coerceIn(0f, 1f)
        return START_ANGLE + SWEEP * frac
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val d = resources.displayMetrics.density
        val labelH = 13f * d
        val numH = 54f * d

        // Radius: fit the circle between label and numeric readout.
        val r = min(w / 2f - 6f * d, (h - labelH - numH) / 2f - 6f * d).coerceAtLeast(1f)
        val cx = w / 2f
        val cy = labelH + 8f * d + r

        // Label (includes unit, e.g. "COOLANT °C")
        labelPaint.textSize = labelH
        canvas.drawText(label, cx, labelH, labelPaint)

        // Outer zone ring
        val zoneRect = RectF(cx - r, cy - r, cx + r, cy + r)
        zonePaint.strokeWidth = 7f * d
        drawZones(canvas, zoneRect)

        // Main track + colored progress arc
        val trackR = r * 0.78f
        trackPaint.strokeWidth = r * 0.11f
        val trackRect = RectF(cx - trackR, cy - trackR, cx + trackR, cy + trackR)
        canvas.drawArc(trackRect, START_ANGLE, SWEEP, false, trackPaint)

        val v = value
        if (v != null) {
            valuePaint.color = zoneColor(v)
            valuePaint.strokeWidth = r * 0.05f
            canvas.drawArc(trackRect, START_ANGLE, angleFor(v) - START_ANGLE, false, valuePaint)

            // Needle
            needlePaint.strokeWidth = 3f * d
            val needleLen = trackR * 0.62f
            val a = Math.toRadians(angleFor(v).toDouble())
            canvas.drawLine(
                cx, cy,
                (cx + needleLen * Math.cos(a)).toFloat(),
                (cy + needleLen * Math.sin(a)).toFloat(),
                needlePaint,
            )
            canvas.drawCircle(cx, cy, 5f * d, hubPaint)
        }

        // Big numeric readout below the dial (always visible)
        val avail = h - (cy + r) - 8f * d
        val bigSize = min(r * 0.45f, avail * 0.85f).coerceAtLeast(1f)
        bigTextPaint.textSize = bigSize
        val readout = if (v != null) formatValue(v) else "--"
        val baseline = cy + r + 8f * d + bigSize * 0.82f
        canvas.drawText(readout, cx, baseline, bigTextPaint)
    }

    private fun drawZones(canvas: Canvas, rect: RectF) {
        val warn = warningFrom
        val crit = criticalFrom
        val lo = minValue
        val hi = maxValue
        // Green: min → warning (or full range when no zones are configured)
        val greenEnd = warn ?: hi
        if (greenEnd > lo) {
            zonePaint.color = GREEN
            canvas.drawArc(rect, angleFor(lo), angleFor(greenEnd) - angleFor(lo), false, zonePaint)
        }
        // Orange: warning → critical
        if (warn != null && crit != null && crit > warn) {
            zonePaint.color = ORANGE
            canvas.drawArc(rect, angleFor(warn), angleFor(crit) - angleFor(warn), false, zonePaint)
        }
        // Red: critical → max (also covers redline-only gauges like the tach)
        val redStart = crit ?: (warn ?: hi)
        if (redStart < hi) {
            zonePaint.color = RED
            canvas.drawArc(rect, angleFor(redStart), angleFor(hi) - angleFor(redStart), false, zonePaint)
        }
    }

    private fun formatValue(v: Float): String = v.toInt().toString()
}