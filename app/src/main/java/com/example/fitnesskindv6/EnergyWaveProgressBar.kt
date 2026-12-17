package com.example.fitnesskindv6

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Animierter roter Energie-Wellen-Fortschrittsbalken ohne Zeit-/Restzeitlogik.
 */
class EnergyWaveProgressBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var targetPercent = 0f
    private var displayPercent = 0f
    private var waveActive = false
    private var phase = 0f
    private var progressAnimator: ValueAnimator? = null
    private var waveAnimator: ValueAnimator? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#191924")
        style = Paint.Style.FILL
    }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(105, 255, 65, 78)
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(235, 255, 200, 205)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 3.5f
    }
    private val tipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val wavePath = Path()
    private val trackRect = RectF()
    private val fillRect = RectF()

    fun setProgressState(percent: Int, active: Boolean) {
        val clamped = percent.coerceIn(0, 100).toFloat()
        waveActive = active && clamped < 100f
        if (clamped != targetPercent) {
            targetPercent = clamped
            progressAnimator?.cancel()
            progressAnimator = ValueAnimator.ofFloat(displayPercent, targetPercent).apply {
                duration = 280L
                interpolator = DecelerateInterpolator()
                addUpdateListener { anim ->
                    displayPercent = anim.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
        if (waveActive) {
            ensureWaveLoop()
        } else {
            invalidate()
        }
    }

    private fun ensureWaveLoop() {
        if (waveAnimator?.isRunning == true) return
        waveAnimator = ValueAnimator.ofFloat(0f, (Math.PI * 2.0).toFloat()).apply {
            duration = 950L
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                phase += 0.22f
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        progressAnimator?.cancel()
        waveAnimator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val padV = h * 0.22f
        val barTop = padV
        val barBottom = h - padV
        val barH = max(6f, barBottom - barTop)
        val radius = barH * 0.5f

        trackRect.set(2f, barTop, w - 2f, barBottom)
        canvas.drawRoundRect(trackRect, radius, radius, trackPaint)
        canvas.drawRoundRect(trackRect, radius, radius, borderPaint)

        val fillW = ((displayPercent / 100f) * (w - 4f)).coerceIn(0f, w - 4f)
        if (fillW > 2f) {
            fillRect.set(2f, barTop, 2f + fillW, barBottom)
            fillPaint.shader = LinearGradient(
                2f, 0f, 2f + fillW, 0f,
                intArrayOf(
                    Color.parseColor("#8B0008"),
                    Color.parseColor("#E50914"),
                    Color.parseColor("#FF4D58"),
                    Color.parseColor("#FFD6D9")
                ),
                floatArrayOf(0f, 0.65f, 0.94f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(fillRect, radius, radius, fillPaint)

            if (fillW > 12f) {
                val midY = h * 0.5f
                val ampScale = if (waveActive) 1f else 0.35f
                wavePath.reset()
                var x = 2f
                val maxX = 2f + fillW
                while (x <= maxX) {
                    val edgeFade = min(1f, min((x - 2f) / 18f, max(0f, (maxX - x) / 14f)))
                    val wave = (sin((x * 0.065f - phase * 1.9f).toDouble()) * (barH * 0.38f)
                        + sin((x * 0.16f + phase * 2.5f).toDouble()) * (barH * 0.2f)).toFloat()
                    val spike = (max(0.0, sin((x * 0.028f - phase * 1.4f).toDouble())).pow(6.0) * (barH * 0.42f)).toFloat()
                    val y = midY + (wave + spike) * edgeFade * ampScale
                    if (x == 2f) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
                    x += 4f
                }
                canvas.drawPath(wavePath, wavePaint)

                val tipR = barH * 0.72f
                tipPaint.shader = RadialGradient(
                    maxX, midY, tipR,
                    intArrayOf(Color.WHITE, Color.argb(210, 255, 65, 78), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(maxX, midY, tipR, tipPaint)
            }
        }
    }
}
