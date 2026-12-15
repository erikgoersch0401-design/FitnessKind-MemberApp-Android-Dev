package com.example.fitnesskindv6

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.hypot

/**
 * Transparent interactive overlay canvas over images, videos, or PDFs.
 * Stores all strokes, text boxes (Aa), and emoji stickers in normalized [0..1] coordinates
 * relative to [mediaRect] so edits map cleanly across preview, export, and WebTool.
 */
class MediaOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    enum class Mode { MOVE, DRAW }

    data class StrokePath(
        val color: Int,
        val widthRatio: Float,
        val points: MutableList<PointF>
    )

    data class OverlayItem(
        val id: Long,
        val kind: String, // "text" or "emoji"
        var content: String,
        var color: Int,
        var normX: Float,
        var normY: Float,
        var scale: Float = 1f
    )

    private val strokes = mutableListOf<StrokePath>()
    private val items = mutableListOf<OverlayItem>()
    private val historyOrder = mutableListOf<String>() // "stroke" or "item:<id>"

    private var mode: Mode = Mode.MOVE
    private var drawColor: Int = Color.RED
    private var currentStroke: StrokePath? = null
    private var activeItem: OverlayItem? = null
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var downTimeMs = 0L
    private var movedDistance = 0f

    var onItemTapped: ((OverlayItem) -> Unit)? = null
    var onEditsChanged: (() -> Unit)? = null

    /** Displayed media bounds inside this view (defaults to full view if unset). */
    val mediaRect: RectF = RectF()

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val textFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private val textBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(145, 0, 0, 0)
        style = Paint.Style.FILL
    }

    private val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (mediaRect.isEmpty && w > 0 && h > 0) {
            mediaRect.set(0f, 0f, w.toFloat(), h.toFloat())
        }
    }

    fun setMediaBounds(left: Float, top: Float, right: Float, bottom: Float) {
        if (right > left && bottom > top) {
            mediaRect.set(left, top, right, bottom)
            invalidate()
        }
    }

    fun setMode(newMode: Mode) {
        mode = newMode
    }

    fun setDrawColor(color: Int) {
        drawColor = color
    }

    fun addText(text: String, color: Int) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val item = OverlayItem(
            id = System.nanoTime(),
            kind = "text",
            content = clean,
            color = color,
            normX = 0.5f,
            normY = 0.45f
        )
        items.add(item)
        historyOrder.add("item:${item.id}")
        invalidate()
        onEditsChanged?.invoke()
    }

    fun addSticker(emoji: String) {
        if (emoji.isBlank()) return
        val offset = ((items.size % 5) - 2) * 0.05f
        val item = OverlayItem(
            id = System.nanoTime(),
            kind = "emoji",
            content = emoji,
            color = Color.WHITE,
            normX = (0.5f + offset).coerceIn(0.15f, 0.85f),
            normY = (0.45f + offset).coerceIn(0.15f, 0.85f)
        )
        items.add(item)
        historyOrder.add("item:${item.id}")
        invalidate()
        onEditsChanged?.invoke()
    }

    fun removeItem(id: Long) {
        items.removeAll { it.id == id }
        historyOrder.removeAll { it == "item:$id" }
        invalidate()
        onEditsChanged?.invoke()
    }

    fun undoLast() {
        val last = historyOrder.removeLastOrNull() ?: return
        if (last == "stroke") {
            strokes.removeLastOrNull()
        } else if (last.startsWith("item:")) {
            val id = last.removePrefix("item:").toLongOrNull()
            if (id != null) items.removeAll { it.id == id }
        }
        invalidate()
        onEditsChanged?.invoke()
    }

    fun clearAll() {
        strokes.clear()
        items.clear()
        historyOrder.clear()
        invalidate()
        onEditsChanged?.invoke()
    }

    fun hasEdits(): Boolean = strokes.isNotEmpty() || items.isNotEmpty()

    private fun activeRect(): RectF {
        return if (!mediaRect.isEmpty) mediaRect else RectF(0f, 0f, width.toFloat(), height.toFloat())
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        val rect = activeRect()
        if (rect.width() <= 0f || rect.height() <= 0f) return false

        val x = event.x
        val y = event.y
        val nx = ((x - rect.left) / rect.width()).coerceIn(0f, 1f)
        val ny = ((y - rect.top) / rect.height()).coerceIn(0f, 1f)

        if (mode == Mode.DRAW) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val stroke = StrokePath(drawColor, 0.011f, mutableListOf(PointF(nx, ny)))
                    currentStroke = stroke
                    strokes.add(stroke)
                    historyOrder.add("stroke")
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    currentStroke?.points?.add(PointF(nx, ny))
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    currentStroke = null
                    onEditsChanged?.invoke()
                    return true
                }
            }
            return true
        }

        // MOVE / tap items
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activeItem = findItemAt(x, y, rect)
                lastTouchX = x
                lastTouchY = y
                downTimeMs = System.currentTimeMillis()
                movedDistance = 0f
                return activeItem != null
            }
            MotionEvent.ACTION_MOVE -> {
                val item = activeItem ?: return false
                val dx = x - lastTouchX
                val dy = y - lastTouchY
                movedDistance += hypot(dx, dy)
                item.normX = (item.normX + dx / rect.width()).coerceIn(0.05f, 0.95f)
                item.normY = (item.normY + dy / rect.height()).coerceIn(0.05f, 0.95f)
                lastTouchX = x
                lastTouchY = y
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                val item = activeItem
                activeItem = null
                if (item != null && movedDistance < 14f && System.currentTimeMillis() - downTimeMs < 350L) {
                    onItemTapped?.invoke(item)
                } else if (item != null) {
                    onEditsChanged?.invoke()
                }
                return item != null
            }
            MotionEvent.ACTION_CANCEL -> {
                activeItem = null
                return false
            }
        }
        return false
    }

    private fun findItemAt(x: Float, y: Float, rect: RectF): OverlayItem? {
        val hitRadius = 48f * resources.displayMetrics.density
        for (i in items.indices.reversed()) {
            val item = items[i]
            val ix = rect.left + item.normX * rect.width()
            val iy = rect.top + item.normY * rect.height()
            if (hypot(x - ix, y - iy) <= hitRadius) {
                return item
            }
        }
        return null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val rect = activeRect()
        if (rect.width() <= 0f || rect.height() <= 0f) return
        drawContent(canvas, rect)
    }

    fun renderOntoBitmap(target: Bitmap) {
        val canvas = Canvas(target)
        val rect = RectF(0f, 0f, target.width.toFloat(), target.height.toFloat())
        drawContent(canvas, rect)
    }

    private fun drawContent(canvas: Canvas, rect: RectF) {
        val baseSize = minOf(rect.width(), rect.height()).coerceAtLeast(1f)

        // 1. Draw freehand lines
        val path = Path()
        for (s in strokes) {
            if (s.points.isEmpty()) continue
            strokePaint.color = s.color
            strokePaint.strokeWidth = (s.widthRatio * baseSize).coerceAtLeast(4f)
            path.reset()
            val first = s.points[0]
            path.moveTo(rect.left + first.x * rect.width(), rect.top + first.y * rect.height())
            if (s.points.size == 1) {
                canvas.drawPoint(rect.left + first.x * rect.width(), rect.top + first.y * rect.height(), strokePaint)
            } else {
                for (i in 1 until s.points.size) {
                    val p = s.points[i]
                    path.lineTo(rect.left + p.x * rect.width(), rect.top + p.y * rect.height())
                }
                canvas.drawPath(path, strokePaint)
            }
        }

        // 2. Draw text & emoji overlays
        for (item in items) {
            val cx = rect.left + item.normX * rect.width()
            val cy = rect.top + item.normY * rect.height()
            if (item.kind == "emoji") {
                emojiPaint.textSize = baseSize * 0.13f * item.scale
                val fm = emojiPaint.fontMetrics
                val baseline = cy - (fm.ascent + fm.descent) / 2f
                canvas.drawText(item.content, cx, baseline, emojiPaint)
            } else {
                textFillPaint.color = item.color
                textFillPaint.textSize = baseSize * 0.068f * item.scale
                val lines = item.content.split("\n")
                val fm = textFillPaint.fontMetrics
                val lineHeight = fm.descent - fm.ascent
                val padX = textFillPaint.textSize * 0.45f
                val padY = textFillPaint.textSize * 0.25f
                var maxW = 0f
                for (ln in lines) maxW = maxOf(maxW, textFillPaint.measureText(ln))
                val totalH = lineHeight * lines.size
                val box = RectF(
                    cx - maxW / 2f - padX,
                    cy - totalH / 2f - padY,
                    cx + maxW / 2f + padX,
                    cy + totalH / 2f + padY
                )
                val radius = textFillPaint.textSize * 0.3f
                canvas.drawRoundRect(box, radius, radius, textBgPaint)
                var yPos = cy - totalH / 2f - fm.ascent
                for (ln in lines) {
                    canvas.drawText(ln, cx, yPos, textFillPaint)
                    yPos += lineHeight
                }
            }
        }
    }

    fun toJson(): String {
        if (!hasEdits()) return ""
        val root = JSONObject()
        val strokeArr = JSONArray()
        for (s in strokes) {
            val obj = JSONObject()
            obj.put("color", String.format("#%06X", 0xFFFFFF and s.color))
            obj.put("w", s.widthRatio.toDouble())
            val pts = JSONArray()
            for (p in s.points) {
                pts.put(JSONArray().apply {
                    put(p.x.toDouble())
                    put(p.y.toDouble())
                })
            }
            obj.put("points", pts)
            strokeArr.put(obj)
        }
        val itemArr = JSONArray()
        for (it in items) {
            itemArr.put(JSONObject().apply {
                put("kind", it.kind)
                put("text", it.content)
                put("color", String.format("#%06X", 0xFFFFFF and it.color))
                put("x", it.normX.toDouble())
                put("y", it.normY.toDouble())
                put("scale", it.scale.toDouble())
            })
        }
        root.put("strokes", strokeArr)
        root.put("items", itemArr)
        return root.toString()
    }

    fun loadFromJson(json: String) {
        strokes.clear()
        items.clear()
        historyOrder.clear()
        if (json.isBlank()) {
            invalidate()
            return
        }
        try {
            val root = JSONObject(json)
            val strokeArr = root.optJSONArray("strokes") ?: JSONArray()
            for (i in 0 until strokeArr.length()) {
                val obj = strokeArr.getJSONObject(i)
                val col = Color.parseColor(obj.optString("color", "#FF0000"))
                val w = obj.optDouble("w", 0.011).toFloat()
                val ptsArr = obj.optJSONArray("points") ?: JSONArray()
                val pts = mutableListOf<PointF>()
                for (j in 0 until ptsArr.length()) {
                    val pt = ptsArr.getJSONArray(j)
                    pts.add(PointF(pt.optDouble(0, 0.0).toFloat(), pt.optDouble(1, 0.0).toFloat()))
                }
                strokes.add(StrokePath(col, w, pts))
            }
            val itemArr = root.optJSONArray("items") ?: JSONArray()
            for (i in 0 until itemArr.length()) {
                val obj = itemArr.getJSONObject(i)
                val kind = obj.optString("kind", "text")
                val txt = obj.optString("text", "")
                val col = Color.parseColor(obj.optString("color", "#FFFFFF"))
                val nx = obj.optDouble("x", 0.5).toFloat()
                val ny = obj.optDouble("y", 0.5).toFloat()
                val sc = obj.optDouble("scale", 1.0).toFloat()
                if (txt.isNotEmpty()) {
                    items.add(OverlayItem(i.toLong() + 1L, kind, txt, col, nx, ny, sc))
                }
            }
        } catch (_: Exception) {
        }
        invalidate()
    }
}
