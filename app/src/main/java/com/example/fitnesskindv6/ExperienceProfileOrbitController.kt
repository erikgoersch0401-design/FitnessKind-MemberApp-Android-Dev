package com.example.fitnesskindv6

import android.animation.ValueAnimator
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import kotlin.math.cos
import kotlin.math.sin

/**
 * Wiederverwendbarer Controller für rotierende Name-/Nutzername-Blasen rund um ein Profilbild.
 * Vorgesehen für „Mein Bereich“ sowie künftige „Experience Other Profiles“.
 *
 * Ablauf:
 * 1) 3 Sekunden Verweilzeit ->
 * 2) obere Blase rotiert von Mitte-links (180°) nach oben (270°),
 *    untere Blase rotiert von Mitte-rechts (0°) nach unten (90°), stets waagerecht lesbar ->
 * 3) 5 Sekunden Haltezeit ->
 * 4) Weiterrotation in gleicher Richtung (oben 270°→360° / unten 90°→180°) & Ausblenden ->
 * 5) Wiederholung nach spätestens 15 Sekunden.
 */
class ExperienceProfileOrbitController(
    private val topBubble: View,
    private val bottomBubble: View,
    private val orbitRadiusXPx: Float,
    private val orbitRadiusYPx: Float
) {
    companion object {
        private const val INITIAL_DELAY_MS = 3000L
        private const val ENTER_DURATION_MS = 650L
        private const val HOLD_DURATION_MS = 5000L
        private const val EXIT_DURATION_MS = 650L
        private const val REPEAT_INTERVAL_MS = 15000L
    }

    private val handler = Handler(Looper.getMainLooper())
    private var enterAnimator: ValueAnimator? = null
    private var exitAnimator: ValueAnimator? = null
    private var isActiveSession: Boolean = false

    val isRunning: Boolean
        get() = isActiveSession

    private val cycleRunnable = Runnable {
        if (!isActiveSession) return@Runnable
        runCycle()
    }

    private val exitRunnable = Runnable {
        if (!isActiveSession) return@Runnable
        runExitPhase()
    }

    fun start() {
        if (isActiveSession) return
        isActiveSession = true
        resetBubblesHidden()
        handler.postDelayed(cycleRunnable, INITIAL_DELAY_MS)
    }

    fun stop() {
        isActiveSession = false
        handler.removeCallbacks(cycleRunnable)
        handler.removeCallbacks(exitRunnable)
        enterAnimator?.cancel()
        enterAnimator = null
        exitAnimator?.cancel()
        exitAnimator = null
        resetBubblesHidden()
    }

    private fun runCycle() {
        if (!isActiveSession) return
        handler.removeCallbacks(exitRunnable)
        handler.removeCallbacks(cycleRunnable)
        enterAnimator?.cancel()
        exitAnimator?.cancel()

        // Nächsten Durchlauf nach 15 Sekunden planen, solange die Ansicht offen bleibt
        handler.postDelayed(cycleRunnable, REPEAT_INTERVAL_MS)

        topBubble.visibility = View.VISIBLE
        bottomBubble.visibility = View.VISIBLE
        topBubble.rotation = 0f
        bottomBubble.rotation = 0f

        val interp = DecelerateInterpolator()
        enterAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ENTER_DURATION_MS
            interpolator = interp
            addUpdateListener { anim ->
                if (!isActiveSession) return@addUpdateListener
                val p = anim.animatedValue as Float
                val topAngle = 180f + 90f * p
                val bottomAngle = 0f + 90f * p
                val scale = 0.55f + 0.45f * p
                applyBubbleState(topBubble, topAngle, scale, p)
                applyBubbleState(bottomBubble, bottomAngle, scale, p)
            }
            start()
        }

        handler.postDelayed(exitRunnable, ENTER_DURATION_MS + HOLD_DURATION_MS)
    }

    private fun runExitPhase() {
        if (!isActiveSession) return
        enterAnimator?.cancel()
        exitAnimator?.cancel()

        val interp = AccelerateInterpolator()
        exitAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = EXIT_DURATION_MS
            interpolator = interp
            addUpdateListener { anim ->
                if (!isActiveSession) return@addUpdateListener
                val p = anim.animatedValue as Float
                val topAngle = 270f + 90f * p
                val bottomAngle = 90f + 90f * p
                val scale = 1f - 0.45f * p
                val alpha = 1f - p
                applyBubbleState(topBubble, topAngle, scale, alpha)
                applyBubbleState(bottomBubble, bottomAngle, scale, alpha)
                if (p >= 1f) {
                    resetBubblesHidden()
                }
            }
            start()
        }
    }

    private fun applyBubbleState(view: View, angleDeg: Float, scale: Float, alpha: Float) {
        val rad = Math.toRadians(angleDeg.toDouble())
        view.translationX = (cos(rad) * orbitRadiusXPx).toFloat()
        view.translationY = (sin(rad) * orbitRadiusYPx).toFloat()
        view.scaleX = scale
        view.scaleY = scale
        view.alpha = alpha
        view.rotation = 0f
    }

    private fun resetBubblesHidden() {
        topBubble.visibility = View.INVISIBLE
        topBubble.alpha = 0f
        topBubble.translationX = 0f
        topBubble.translationY = 0f
        topBubble.scaleX = 1f
        topBubble.scaleY = 1f
        topBubble.rotation = 0f

        bottomBubble.visibility = View.INVISIBLE
        bottomBubble.alpha = 0f
        bottomBubble.translationX = 0f
        bottomBubble.translationY = 0f
        bottomBubble.scaleX = 1f
        bottomBubble.scaleY = 1f
        bottomBubble.rotation = 0f
    }
}
