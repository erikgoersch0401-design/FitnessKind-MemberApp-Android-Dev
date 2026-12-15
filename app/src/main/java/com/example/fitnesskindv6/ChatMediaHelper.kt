package com.example.fitnesskindv6

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import java.io.File
import java.util.Locale

/**
 * Shared utilities for chat media uploads (MIME/size detection, progress formatting),
 * Firestore ChatMessage parsing, and WhatsApp/Telegram/Instagram-style reactions.
 */
object ChatMediaHelper {

    val CLASSIC_REACTIONS = listOf("👍", "❤️", "😂", "😮", "😢", "🙏", "🔥")

    fun resolveMimeAndExt(context: Context, uri: Uri, preferredMime: String = ""): Pair<String, String> {
        var mime = preferredMime.ifBlank { context.contentResolver.getType(uri) ?: "" }
        if (mime.isEmpty()) {
            val lower = uri.toString().lowercase(Locale.ROOT)
            mime = when {
                lower.endsWith(".pdf") -> "application/pdf"
                lower.endsWith(".mp4") || lower.endsWith(".mov") || lower.endsWith(".webm") -> "video/mp4"
                lower.endsWith(".gif") -> "image/gif"
                lower.endsWith(".png") -> "image/png"
                else -> "image/jpeg"
            }
        }
        val ext = when {
            mime == "application/pdf" -> "pdf"
            mime.startsWith("video/") -> "mp4"
            mime == "image/gif" -> "gif"
            mime == "image/png" -> "png"
            else -> "jpg"
        }
        return mime to ext
    }

    fun queryFileSize(context: Context, uri: Uri): Long {
        if (uri.scheme == "file") {
            val path = uri.path
            if (path != null) return File(path).length().coerceAtLeast(0L)
        }
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !c.isNull(idx)) return c.getLong(idx).coerceAtLeast(0L)
                }
            }
        } catch (_: Exception) {}
        return 0L
    }

    fun formatMbProgress(transferred: Long, total: Long, percent: Int): String {
        val mbDiv = 1024.0 * 1024.0
        val trMb = transferred / mbDiv
        val totMb = if (total > 0L) total / mbDiv else trMb
        return String.format(Locale.GERMANY, "%.2f MB von %.2f MB (%d %%)", trMb, totMb, percent.coerceIn(0, 100))
    }

    fun parseFirestoreMessage(docId: String, d: Map<String, Any>): ChatMessage {
        val urls = (d["mediaUrls"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
        val rawReactions = d["reactions"] as? Map<*, *>
        val reactions = mutableMapOf<String, String>()
        rawReactions?.forEach { (k, v) ->
            val key = k?.toString()
            val valStr = v?.toString()
            if (!key.isNullOrBlank() && !valStr.isNullOrBlank()) {
                reactions[key] = valStr
            }
        }
        return ChatMessage(
            id = docId,
            text = d["text"]?.toString() ?: "",
            timestamp = (d["timestamp"] as? Number)?.toLong() ?: 0L,
            status = (d["status"] as? Number)?.toInt() ?: 0,
            sender = d["sender"]?.toString() ?: "",
            senderUid = d["senderUid"]?.toString() ?: "",
            mediaUrls = urls,
            audioUrl = d["audioUrl"]?.toString() ?: "",
            reactions = reactions,
            mediaOverlayJson = d["mediaOverlayJson"]?.toString() ?: "",
            mediaMime = d["mediaMime"]?.toString() ?: "",
            isHd = (d["isHd"] as? Boolean) ?: false
        )
    }

    fun showReactionPicker(
        context: Context,
        anchor: View,
        currentReaction: String?,
        onSelect: (String) -> Unit
    ) {
        val density = context.resources.displayMetrics.density
        val padH = (10 * density).toInt()
        val padV = (6 * density).toInt()

        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1F2937"))
                cornerRadius = 28f * density
                setStroke((1 * density).toInt(), Color.parseColor("#374151"))
            }
            elevation = 10f * density
        }

        var popup: PopupWindow? = null
        for (emoji in CLASSIC_REACTIONS) {
            val isMine = currentReaction == emoji
            val tv = TextView(context).apply {
                text = emoji
                textSize = 22f
                setPadding((8 * density).toInt(), (4 * density).toInt(), (8 * density).toInt(), (4 * density).toInt())
                if (isMine) {
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#DC2626"))
                        cornerRadius = 18f * density
                    }
                }
                setOnClickListener {
                    popup?.dismiss()
                    onSelect(emoji)
                }
            }
            bar.addView(tv)
        }

        val moreBtn = TextView(context).apply {
            text = "＋"
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding((9 * density).toInt(), (3 * density).toInt(), (9 * density).toInt(), (3 * density).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#374151"))
                cornerRadius = 16f * density
            }
            setOnClickListener {
                popup?.dismiss()
                EmojiPickerDialog.show(context, "Reaktion wählen") { chosen ->
                    onSelect(chosen)
                }
            }
        }
        bar.addView(moreBtn)

        if (!currentReaction.isNullOrBlank()) {
            val removeBtn = TextView(context).apply {
                text = "✕"
                textSize = 15f
                setTextColor(Color.parseColor("#FCA5A5"))
                setPadding((10 * density).toInt(), (4 * density).toInt(), (8 * density).toInt(), (4 * density).toInt())
                setOnClickListener {
                    popup?.dismiss()
                    onSelect(currentReaction)
                }
            }
            bar.addView(removeBtn)
        }

        popup = PopupWindow(
            bar,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            isOutsideTouchable = true
            elevation = 12f * density
        }
        popup.showAsDropDown(anchor, 0, -(anchor.height + (54 * density).toInt()))
    }

    fun toggleReaction(docRef: DocumentReference, myUid: String, currentMine: String?, emoji: String) {
        if (myUid.isBlank()) return
        val field = "reactions.$myUid"
        val value: Any = if (currentMine == emoji) FieldValue.delete() else emoji
        docRef.update(field, value)
    }
}
