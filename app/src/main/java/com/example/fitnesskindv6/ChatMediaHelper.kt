package com.example.fitnesskindv6

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.firestore
import java.io.File
import java.util.Locale
import kotlin.math.abs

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
        val rawStarredBy = (d["starredBy"] as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
        val senderStr = d["sender"]?.toString() ?: ""
        val senderUidStr = d["senderUid"]?.toString() ?: ""
        val isSys = ((d["isSystemMessage"] as? Boolean) ?: false) ||
            senderUidStr.equals("system", ignoreCase = true) ||
            senderStr.equals("Ticket-System", ignoreCase = true)
        return ChatMessage(
            id = docId,
            text = d["text"]?.toString() ?: "",
            timestamp = (d["timestamp"] as? Number)?.toLong() ?: 0L,
            status = (d["status"] as? Number)?.toInt() ?: 0,
            sender = senderStr,
            senderUid = senderUidStr,
            mediaUrls = urls,
            audioUrl = d["audioUrl"]?.toString() ?: "",
            audioDurationMs = (d["audioDurationMs"] as? Number)?.toLong() ?: 0L,
            reactions = reactions,
            mediaOverlayJson = d["mediaOverlayJson"]?.toString() ?: "",
            mediaMime = d["mediaMime"]?.toString() ?: "",
            isHd = (d["isHd"] as? Boolean) ?: false,
            replyToId = d["replyToId"]?.toString() ?: "",
            replyToSender = d["replyToSender"]?.toString() ?: "",
            replyToText = d["replyToText"]?.toString() ?: "",
            isStarred = (d["isStarred"] as? Boolean) ?: false,
            starredBy = rawStarredBy,
            isSystemMessage = isSys,
            staffName = d["staffName"]?.toString() ?: "",
            staffLastName = d["staffLastName"]?.toString() ?: ""
        )
    }

    fun copyToClipboard(context: Context, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("Nachricht", text))
        Toast.makeText(context, "In Zwischenablage kopiert", Toast.LENGTH_SHORT).show()
    }

    fun getQuickReactions(context: Context): List<String> {
        val prefs = context.getSharedPreferences("fk_chat_prefs", Context.MODE_PRIVATE)
        val saved = prefs.getString("recent_reactions", "") ?: ""
        val custom = saved.split("|").filter { it.isNotBlank() }
        val merged = linkedSetOf<String>()
        merged.addAll(custom)
        merged.addAll(CLASSIC_REACTIONS)
        return merged.take(7)
    }

    private fun saveRecentReaction(context: Context, emoji: String) {
        val prefs = context.getSharedPreferences("fk_chat_prefs", Context.MODE_PRIVATE)
        val cur = (prefs.getString("recent_reactions", "") ?: "").split("|").filter { it.isNotBlank() }.toMutableList()
        cur.remove(emoji)
        cur.add(0, emoji)
        prefs.edit().putString("recent_reactions", cur.take(5).joinToString("|")).apply()
    }

    fun showReactionPicker(
        context: Context,
        anchor: View,
        currentReaction: String?,
        onDismissed: (() -> Unit)? = null,
        onSelect: (String) -> Unit
    ): PopupWindow {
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
        for (emoji in getQuickReactions(context)) {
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
                    saveRecentReaction(context, emoji)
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
                    saveRecentReaction(context, chosen)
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
            setOnDismissListener { onDismissed?.invoke() }
        }
        popup.showAsDropDown(anchor, 0, -(anchor.height + (54 * density).toInt()))
        return popup
    }

    fun toggleReaction(docRef: DocumentReference, myUid: String, currentMine: String?, emoji: String) {
        if (myUid.isBlank()) return
        val field = "reactions.$myUid"
        val value: Any = if (currentMine == emoji) FieldValue.delete() else emoji
        docRef.update(field, value)
    }

    fun showForwardDialog(
        context: Context,
        myUid: String,
        myUsername: String,
        messagesToForward: List<ChatMessage>,
        onDone: () -> Unit
    ) {
        if (messagesToForward.isEmpty() || myUid.isBlank()) return
        val db = Firebase.firestore
        db.collection("direct_chats").whereArrayContains("uids", myUid).get()
            .addOnSuccessListener { directSnap ->
                db.collection("groups").whereArrayContains("memberUids", myUid).get()
                    .addOnSuccessListener { groupSnap ->
                        data class Target(val label: String, val isGroup: Boolean, val id: String, val otherUid: String)
                        val targets = mutableListOf<Target>()
                        for (doc in directSnap.documents) {
                            val uids = (doc.get("uids") as? List<*>)?.mapNotNull { it?.toString() } ?: continue
                            val otherUid = uids.firstOrNull { it != myUid } ?: continue
                            val names = doc.get("userNames") as? Map<*, *>
                            val label = names?.get(otherUid)?.toString()?.takeIf { it.isNotBlank() }
                                ?: if (otherUid == "kundenservice") "Kundenservice" else "Chat"
                            targets.add(Target("💬 $label", false, doc.id, otherUid))
                        }
                        for (doc in groupSnap.documents) {
                            val gName = doc.getString("name") ?: "Gruppe"
                            targets.add(Target("👥 $gName", true, doc.id, ""))
                        }
                        if (targets.isEmpty()) {
                            Toast.makeText(context, "Keine Chats zum Weiterleiten gefunden", Toast.LENGTH_SHORT).show()
                            return@addOnSuccessListener
                        }
                        val labels = targets.map { it.label }.toTypedArray()
                        AlertDialog.Builder(context)
                            .setTitle("Weiterleiten an...")
                            .setItems(labels) { _, which ->
                                val t = targets[which]
                                val now = System.currentTimeMillis()
                                for ((idx, m) in messagesToForward.withIndex()) {
                                    val payload = hashMapOf<String, Any>(
                                        "sender" to myUsername,
                                        "senderUid" to myUid,
                                        "text" to m.text,
                                        "mediaUrls" to m.mediaUrls,
                                        "audioUrl" to m.audioUrl,
                                        "audioDurationMs" to m.audioDurationMs,
                                        "mediaMime" to m.mediaMime,
                                        "mediaOverlayJson" to m.mediaOverlayJson,
                                        "isHd" to m.isHd,
                                        "timestamp" to (now + idx),
                                        "status" to 1
                                    )
                                    val col = if (t.isGroup) "groups" else "direct_chats"
                                    db.collection(col).document(t.id).collection("messages").add(payload)
                                }
                                val last = messagesToForward.lastOrNull()
                                val preview = when {
                                    !last?.text.isNullOrBlank() -> last!!.text
                                    !last?.audioUrl.isNullOrBlank() -> "🎤 Sprachnachricht"
                                    else -> "Medien"
                                }
                                val col = if (t.isGroup) "groups" else "direct_chats"
                                db.collection(col).document(t.id).set(
                                    mapOf(
                                        "lastUpdate" to FieldValue.serverTimestamp(),
                                        "lastMessageText" to preview,
                                        "lastMessageTimestamp" to now
                                    ),
                                    SetOptions.merge()
                                )
                                Toast.makeText(context, "Weitergeleitet an ${t.label}", Toast.LENGTH_SHORT).show()
                                onDone()
                            }
                            .setNegativeButton("Abbrechen", null)
                            .show()
                    }
            }
    }

    fun showMicPermissionDeniedDialog(
        activity: androidx.appcompat.app.AppCompatActivity,
        permanentlyDenied: Boolean,
        onRetryPermission: () -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val builder = AlertDialog.Builder(activity)
            .setTitle("Mikrofon-Berechtigung benötigt")
        if (permanentlyDenied) {
            builder.setMessage(
                "Der Mikrofon-Zugriff wurde abgelehnt. Um Sprachnachrichten aufnehmen und senden zu können, aktiviere bitte das Mikrofon in den App-Einstellungen."
            )
            builder.setPositiveButton("Einstellungen öffnen") { _, _ ->
                try {
                    val intent = android.content.Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", activity.packageName, null)
                    )
                    activity.startActivity(intent)
                } catch (_: Exception) {
                    Toast.makeText(activity, "Bitte Mikrofon in den Android-Einstellungen erlauben", Toast.LENGTH_LONG).show()
                }
            }
            builder.setNegativeButton("Abbrechen", null)
        } else {
            builder.setMessage(
                "Ohne Mikrofon-Berechtigung können keine Sprachnachrichten aufgenommen werden. Möchtest du den Zugriff jetzt erlauben?"
            )
            builder.setPositiveButton("Erlauben") { _, _ -> onRetryPermission() }
            builder.setNegativeButton("Abbrechen", null)
        }
        builder.show()
    }

    /**
     * WhatsApp-style Tap-to-Lock / Hold-and-Slide-Up-to-Lock / Cancel audio recorder controller
     * with live waveform and duration counter.
     */
    class VoiceRecorderController(
        private val context: Context,
        private val inputRow: View,
        private val recorderBar: View,
        private val waveformView: VoiceWaveformView,
        private val tvDuration: TextView,
        private val tvHint: TextView,
        private val btnTrash: View,
        private val btnSendLocked: View,
        private val hasRecordPermission: () -> Boolean,
        private val requestRecordPermission: () -> Unit,
        private val onAudioRecorded: (File, Long) -> Unit
    ) {
        private var recorder: MediaRecorder? = null
        private var currentFile: File? = null
        private var isRecording = false
        private var isLocked = false
        private var startTimeMs = 0L
        private var startRawX = 0f
        private var startRawY = 0f
        private var maxMovePx = 0f
        private val handler = Handler(Looper.getMainLooper())
        private val density = context.resources.displayMetrics.density

        private val tickRunnable = object : Runnable {
            override fun run() {
                if (!isRecording) return
                val elapsedSec = ((System.currentTimeMillis() - startTimeMs) / 1000L).coerceAtLeast(0L)
                tvDuration.text = String.format(Locale.GERMANY, "%02d:%02d", elapsedSec / 60L, elapsedSec % 60L)
                val amp = try { recorder?.maxAmplitude ?: 0 } catch (_: Exception) { 0 }
                waveformView.addAmplitude(amp)
                handler.postDelayed(this, 60L)
            }
        }

        fun attachToMicButton(btnAction: ImageView, isInputEmpty: () -> Boolean) {
            btnAction.setOnTouchListener { view, ev ->
                if (!isInputEmpty() || isLocked) return@setOnTouchListener false
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        if (!hasRecordPermission()) {
                            requestRecordPermission()
                            return@setOnTouchListener true
                        }
                        startRawX = ev.rawX
                        startRawY = ev.rawY
                        maxMovePx = 0f
                        view.parent?.requestDisallowInterceptTouchEvent(true)
                        startRecording(lockedImmediately = false)
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (!isRecording || isLocked) return@setOnTouchListener true
                        val dy = ev.rawY - startRawY
                        val dx = ev.rawX - startRawX
                        val dist = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
                        if (dist > maxMovePx) maxMovePx = dist
                        if (dy < -48f * density) {
                            lockRecording()
                        } else if (dx < -90f * density) {
                            cancelRecording()
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        view.parent?.requestDisallowInterceptTouchEvent(false)
                        if (isRecording && !isLocked) {
                            val elapsed = System.currentTimeMillis() - startTimeMs
                            // Antippen (kurzer Tap ohne starkes Ziehen) rastet direkt ein!
                            if (elapsed < 450L && maxMovePx < 28f * density) {
                                lockRecording()
                            } else {
                                stopAndSendRecording()
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        view.parent?.requestDisallowInterceptTouchEvent(false)
                        if (isRecording && !isLocked) {
                            val elapsed = System.currentTimeMillis() - startTimeMs
                            if (elapsed < 450L) {
                                // Schutz gegen unerwartetes System-Cancel beim Antippen: einrasten statt verwerfen
                                lockRecording()
                            } else {
                                cancelRecording()
                            }
                        }
                        true
                    }
                    else -> false
                }
            }

            btnTrash.setOnClickListener { cancelRecording() }
            btnSendLocked.setOnClickListener { stopAndSendRecording() }
        }

        fun startLockedRecording() {
            if (isRecording) return
            if (!hasRecordPermission()) {
                requestRecordPermission()
                return
            }
            startRecording(lockedImmediately = true)
        }

        private fun startRecording(lockedImmediately: Boolean) {
            try {
                val outFile = File(context.cacheDir, "fk_voice_${System.currentTimeMillis()}.m4a")
                val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    MediaRecorder(context)
                } else {
                    @Suppress("DEPRECATION")
                    MediaRecorder()
                }
                mr.setAudioSource(MediaRecorder.AudioSource.MIC)
                mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                mr.setAudioEncodingBitRate(96000)
                mr.setAudioSamplingRate(44100)
                mr.setOutputFile(outFile.absolutePath)
                mr.prepare()
                mr.start()

                recorder = mr
                currentFile = outFile
                isRecording = true
                isLocked = lockedImmediately
                startTimeMs = System.currentTimeMillis()

                waveformView.clear()
                tvDuration.text = "00:00"
                // WICHTIG: inputRow bleibt beim Gedrueckthalten VISIBLE hinter recorderBar,
                // damit Android keinen ACTION_CANCEL an den Mikrofon-Button feuert!
                recorderBar.visibility = View.VISIBLE
                recorderBar.bringToFront()
                if (lockedImmediately) {
                    applyLockedUi()
                } else {
                    tvHint.visibility = View.VISIBLE
                    tvHint.text = "↑ Einrasten · ← Abbruch"
                    btnTrash.visibility = View.GONE
                    btnSendLocked.visibility = View.GONE
                }
                handler.post(tickRunnable)
            } catch (e: Exception) {
                cleanupRecorder(deleteFile = true)
                Toast.makeText(context, "Mikrofon-Fehler: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }

        private fun lockRecording() {
            if (isLocked) return
            isLocked = true
            try {
                recorderBar.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            } catch (_: Exception) {}
            applyLockedUi()
        }

        private fun applyLockedUi() {
            tvHint.visibility = View.GONE
            btnTrash.visibility = View.VISIBLE
            btnSendLocked.visibility = View.VISIBLE
        }

        fun cancelRecording() {
            if (!isRecording && currentFile == null) return
            cleanupRecorder(deleteFile = true)
            Toast.makeText(context, "Aufnahme abgebrochen", Toast.LENGTH_SHORT).show()
        }

        private fun stopAndSendRecording() {
            val elapsed = (System.currentTimeMillis() - startTimeMs).coerceAtLeast(0L)
            val file = currentFile
            val tooShort = elapsed < 400L
            cleanupRecorder(deleteFile = tooShort)
            if (tooShort) {
                Toast.makeText(context, "Aufnahme zu kurz", Toast.LENGTH_SHORT).show()
                return
            }
            if (file != null && file.exists() && file.length() > 0L) {
                onAudioRecorded(file, elapsed)
            }
        }

        private fun cleanupRecorder(deleteFile: Boolean) {
            isRecording = false
            isLocked = false
            handler.removeCallbacks(tickRunnable)
            try { recorder?.stop() } catch (_: Exception) {}
            try { recorder?.release() } catch (_: Exception) {}
            recorder = null
            if (deleteFile) {
                try { currentFile?.delete() } catch (_: Exception) {}
                currentFile = null
            }
            recorderBar.visibility = View.GONE
            inputRow.visibility = View.VISIBLE
        }
    }
}
