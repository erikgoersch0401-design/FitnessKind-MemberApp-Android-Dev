package com.example.fitnesskindv6

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.max
import kotlin.math.min

/**
 * Live WhatsApp-style audio waveform visualizer showing amplitude history bars over time.
 */
class VoiceWaveformView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val amplitudes = mutableListOf<Float>()
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#EF4444")
        style = Paint.Style.FILL
    }
    private val barRect = RectF()

    fun clear() {
        amplitudes.clear()
        invalidate()
    }

    fun addAmplitude(rawAmp: Int) {
        // MediaRecorder.maxAmplitude ranges 0..32767; normalize with mild boost for speech
        val norm = min(1f, max(0.08f, (rawAmp / 16000f)))
        amplitudes.add(norm)
        if (amplitudes.size > 80) {
            amplitudes.removeAt(0)
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val density = resources.displayMetrics.density
        val barWidth = 3f * density
        val gap = 2.5f * density
        val step = barWidth + gap
        val maxBars = (w / step).toInt().coerceAtLeast(1)
        val startIdx = max(0, amplitudes.size - maxBars)
        val centerY = h / 2f

        var x = w - barWidth
        for (i in amplitudes.size - 1 downTo startIdx) {
            val amp = amplitudes[i]
            val barH = max(4f * density, amp * (h * 0.85f))
            barRect.set(x, centerY - barH / 2f, x + barWidth, centerY + barH / 2f)
            canvas.drawRoundRect(barRect, barWidth / 2f, barWidth / 2f, barPaint)
            x -= step
            if (x < 0f) break
        }
    }
}
