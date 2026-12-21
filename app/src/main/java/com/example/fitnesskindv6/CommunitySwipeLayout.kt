package com.example.fitnesskindv6

import android.content.Context
import android.graphics.Rect
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import kotlin.math.abs

/**
 * Horizontaler Wisch-Container fuer die Community-Ansichten (Feed <-> Moments <-> Mein Bereich).
 *
 * - Laesst vertikales Scrollen (Feed, Moments-Mosaik, Mein-Bereich-Grid) komplett unangetastet.
 * - Ignoriert horizontale Scroll-Bereiche (Stories-Leiste, Highlights-Leiste) sowie die aeusseren
 *   Android-System-Zurueck-Kanten (24 dp links/rechts).
 * - Meldet Live-Fortschritt (fuer fluessige Navigation-Anpassung) und committed ab 60 dp oder
 *   ausreichender Wisch-Geschwindigkeit.
 */
class CommunitySwipeLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    interface SwipeCallbacks {
        fun canSwipeNext(): Boolean
        fun canSwipePrev(): Boolean
        fun onSwipeDrag(deltaX: Float, widthPx: Int)
        fun onSwipeRelease(commitDir: Int) // +1 = naechste Ansicht (nach links gewischt), -1 = vorherige, 0 = abbrechen
    }

    var swipeCallbacks: SwipeCallbacks? = null
    var swipeEnabled: Boolean = true

    private val touchSlop: Int = ViewConfiguration.get(context).scaledTouchSlop
    private val density: Float = resources.displayMetrics.density
    private val edgeGuardPx: Float = 24f * density
    private val commitDistancePx: Float = 60f * density
    private val commitVelocityPxPerSec: Float = 420f * density

    private var downX: Float = 0f
    private var downY: Float = 0f
    private var isDraggingHorizontally: Boolean = false
    private var ignoreGesture: Boolean = false
    private var velocityTracker: VelocityTracker? = null
    private val tmpRect = Rect()

    private fun isInsideHorizontalScrollable(root: View, rawX: Float, rawY: Float): Boolean {
        if (root.visibility != View.VISIBLE) return false
        val isHorizontalContainer = (root is HorizontalScrollView) ||
            (root is androidx.recyclerview.widget.RecyclerView &&
                root.layoutManager?.canScrollHorizontally() == true)
        if (isHorizontalContainer) {
            root.getGlobalVisibleRect(tmpRect)
            if (tmpRect.contains(rawX.toInt(), rawY.toInt())) {
                return true
            }
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                if (isInsideHorizontalScrollable(root.getChildAt(i), rawX, rawY)) {
                    return true
                }
            }
        }
        return false
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!swipeEnabled || swipeCallbacks == null) return super.onInterceptTouchEvent(ev)

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                isDraggingHorizontally = false
                val screenW = resources.displayMetrics.widthPixels.toFloat()
                val nearSystemEdge = ev.rawX < edgeGuardPx || ev.rawX > (screenW - edgeGuardPx)
                ignoreGesture = nearSystemEdge || isInsideHorizontalScrollable(this, ev.rawX, ev.rawY)
                recycleVelocityTracker()
                if (!ignoreGesture) {
                    velocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (ignoreGesture) return false
                velocityTracker?.addMovement(ev)
                val dx = ev.rawX - downX
                val dy = ev.rawY - downY
                if (abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.35f) {
                    isDraggingHorizontally = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
                if (abs(dy) > touchSlop * 1.15f && abs(dy) > abs(dx)) {
                    ignoreGesture = true
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isDraggingHorizontally = false
                ignoreGesture = false
                recycleVelocityTracker()
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!swipeEnabled || swipeCallbacks == null) return super.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                isDraggingHorizontally = false
                val screenW = resources.displayMetrics.widthPixels.toFloat()
                val nearSystemEdge = event.rawX < edgeGuardPx || event.rawX > (screenW - edgeGuardPx)
                ignoreGesture = nearSystemEdge || isInsideHorizontalScrollable(this, event.rawX, event.rawY)
                recycleVelocityTracker()
                if (!ignoreGesture) {
                    velocityTracker = VelocityTracker.obtain().apply { addMovement(event) }
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (ignoreGesture) return false
                velocityTracker?.addMovement(event)
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                if (!isDraggingHorizontally) {
                    if (abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.35f) {
                        isDraggingHorizontally = true
                        parent?.requestDisallowInterceptTouchEvent(true)
                    } else if (abs(dy) > touchSlop * 1.15f && abs(dy) > abs(dx)) {
                        ignoreGesture = true
                        return false
                    }
                }
                if (isDraggingHorizontally) {
                    swipeCallbacks?.onSwipeDrag(dx, width.coerceAtLeast(1))
                    return true
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isDraggingHorizontally) {
                    val dx = event.rawX - downX
                    velocityTracker?.addMovement(event)
                    velocityTracker?.computeCurrentVelocity(1000)
                    val vx = velocityTracker?.xVelocity ?: 0f
                    val cb = swipeCallbacks
                    val commitDir = when {
                        event.actionMasked == MotionEvent.ACTION_CANCEL -> 0
                        (dx <= -commitDistancePx || vx <= -commitVelocityPxPerSec) && (cb?.canSwipeNext() == true) -> +1
                        (dx >= commitDistancePx || vx >= commitVelocityPxPerSec) && (cb?.canSwipePrev() == true) -> -1
                        else -> 0
                    }
                    isDraggingHorizontally = false
                    ignoreGesture = false
                    recycleVelocityTracker()
                    cb?.onSwipeRelease(commitDir)
                    return true
                }
                isDraggingHorizontally = false
                ignoreGesture = false
                recycleVelocityTracker()
            }
        }
        return super.onTouchEvent(event)
    }

    private fun recycleVelocityTracker() {
        velocityTracker?.recycle()
        velocityTracker = null
    }
}
