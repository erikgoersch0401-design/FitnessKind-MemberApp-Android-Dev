package com.example.fitnesskindv6

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.bumptech.glide.Glide
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.storage.FirebaseStorage
import java.io.File
import java.text.Collator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Einheitliche Kommentar-Übersicht pro Community-Beitrag (1:1 zur WebApp & Windows-App):
 * - Live-Verlauf per Firestore-Listener + sofortige lokale optimistische Anzeige
 * - Zeitstempel in Europe/Berlin bei jedem Kommentar
 * - 7 Filter in exakter Reihenfolge:
 *   1. Neueste, 2. Von Freunden, 3. Von internen Nutzern, 4. Meiste Likes,
 *   5. Meiste Antworten, 6. Meiste Reaktionen, 7. Alphabetisch
 * - Text, Emojis (EmojiPickerDialog), Sticker & GIFs, Bilder, Audio (leer = Audio-Knopf, Text/Anhang = Senden)
 * - Likes am Beitrag & an jedem Kommentar (Live-Counter), Reaktionen (ChatMediaHelper),
 *   eingerückte Antworten und Melde-Funktion (experience_comment_reports -> Warnungen im Studiomanager)
 */
object ExperienceCommentsController {

    enum class CommentFilter(val id: String, val label: String) {
        NEWEST("newest", "Neueste"),
        FRIENDS("friends", "Von Freunden"),
        INTERNAL("internal", "Von internen Nutzern"),
        MOST_LIKES("most_likes", "Meiste Likes"),
        MOST_REPLIES("most_replies", "Meiste Antworten"),
        MOST_REACTIONS("most_reactions", "Meiste Reaktionen"),
        ALPHABETICAL("alphabetical", "Alphabetisch")
    }

    data class StickerItem(
        val id: String,
        val label: String,
        val sub: String,
        val bgHex: String,
        val fgHex: String
    )

    data class GifItem(
        val id: String,
        val label: String,
        val tags: String,
        val url: String
    )

    data class CommentItem(
        val id: String,
        val authorUid: String,
        val authorName: String,
        val authorIsInternal: Boolean,
        val text: String,
        val mediaType: String, // none | image | gif | sticker | audio
        val mediaUrl: String,
        val stickerId: String,
        val stickerLabel: String,
        val audioDurationSec: Int,
        val parentCommentId: String,
        val replyToName: String,
        val likedBy: List<String>,
        val likesCount: Long,
        val reactions: Map<String, String>,
        val reactionsCount: Long,
        val repliesCount: Long,
        val reportedCount: Long,
        val timestamp: Long,
        val isOptimistic: Boolean = false
    )

    data class CommentThread(
        val root: CommentItem,
        val replies: List<CommentItem>,
        val replyCount: Int
    )

    private data class PendingAttachment(
        val mediaType: String, // image | gif | sticker | audio
        val localUri: Uri? = null,
        val localFile: File? = null,
        val remoteUrl: String = "",
        val stickerId: String = "",
        val stickerLabel: String = "",
        val audioDurationSec: Int = 0
    )

    val REPORT_REASONS = listOf(
        "Beleidigung / Hassrede",
        "Spam / Werbung",
        "Unangemessener Inhalt",
        "Belästigung / Mobbing",
        "Falschinformationen",
        "Sonstiges"
    )

    val STICKERS = listOf(
        StickerItem("fk_beast", "BEAST MODE", "Volle Power", "#dc2626", "#ffffff"),
        StickerItem("fk_pr", "NEUER PR", "Bestleistung", "#111827", "#facc15"),
        StickerItem("fk_legday", "LEG DAY", "Keine Ausreden", "#7c2d12", "#fef3c7"),
        StickerItem("fk_done", "TRAINING DONE", "Geschafft", "#065f46", "#ecfdf5"),
        StickerItem("fk_king", "KING FAMILY", "Zusammen stark", "#991b1b", "#ffffff"),
        StickerItem("fk_respect", "STARK!", "Respekt", "#1d4ed8", "#ffffff"),
        StickerItem("fk_focus", "FOKUS", "Dranbleiben", "#312e81", "#e0e7ff"),
        StickerItem("fk_pump", "PUMP ON", "Studio-Zeit", "#b91c1c", "#ffffff"),
        StickerItem("fk_cardio", "CARDIO", "Ausdauer pur", "#0f766e", "#f0fdfa"),
        StickerItem("fk_rest", "REGENERATION", "Wichtig", "#374151", "#f9fafb"),
        StickerItem("fk_welcome", "WILLKOMMEN", "Im Team", "#4338ca", "#ffffff"),
        StickerItem("fk_fire", "ON FIRE", "Weiter so", "#ea580c", "#ffffff")
    )

    val GIFS = listOf(
        GifItem("gif_applause", "Applaus", "applaus klatschen super respekt", "https://media.giphy.com/media/l3q2XhfQ8oCkm1Ts4/giphy.gif"),
        GifItem("gif_strong", "Stark / Training", "stark workout training gym bizeps", "https://media.giphy.com/media/3o7abKhOpu0NwenH3O/giphy.gif"),
        GifItem("gif_fire", "Feuer / Motivation", "feuer motivation krass", "https://media.giphy.com/media/xT0xeJpnrWC4XWblEk/giphy.gif"),
        GifItem("gif_yes", "Yes / Geschafft", "yes geschafft jubel erfolg", "https://media.giphy.com/media/Is1O1TWV0LEJi/giphy.gif"),
        GifItem("gif_highfive", "High Five", "high five team freundschaft", "https://media.giphy.com/media/l0MYt5jPR6QX5pnqM/giphy.gif"),
        GifItem("gif_laugh", "Lachen", "lachen lustig haha", "https://media.giphy.com/media/10JhviFuU2gWD6/giphy.gif"),
        GifItem("gif_thumbsup", "Daumen hoch", "daumen hoch ok gut top", "https://media.giphy.com/media/111ebonMs90YLu/giphy.gif"),
        GifItem("gif_party", "Feiern", "party feiern konfetti sieg", "https://media.giphy.com/media/g9582DNuQppxC/giphy.gif")
    )

    private val berlinTz: TimeZone = TimeZone.getTimeZone("Europe/Berlin")
    private val germanCollator: Collator = Collator.getInstance(Locale.GERMAN).apply {
        strength = Collator.PRIMARY
    }

    fun formatBerlinDateTime(ts: Long): String {
        if (ts <= 0L) return "gerade eben"
        val fmt = SimpleDateFormat("dd.MM.yyyy, HH:mm", Locale.GERMANY)
        fmt.timeZone = berlinTz
        return fmt.format(Date(ts))
    }

    fun formatBerlinTime(ts: Long): String {
        val safe = if (ts > 0L) ts else System.currentTimeMillis()
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.GERMANY)
        fmt.timeZone = berlinTz
        return fmt.format(Date(safe))
    }

    fun filterAndSortThreads(
        comments: List<CommentItem>,
        filter: CommentFilter,
        friendUids: Set<String>,
        internalUids: Set<String>
    ): List<CommentThread> {
        val byId = comments.associateBy { it.id }
        val roots = mutableListOf<CommentItem>()
        val replyMap = mutableMapOf<String, MutableList<CommentItem>>()

        for (c in comments) {
            if (c.parentCommentId.isNotBlank() && byId.containsKey(c.parentCommentId)) {
                replyMap.getOrPut(c.parentCommentId) { mutableListOf() }.add(c)
            } else {
                roots.add(c)
            }
        }

        val threads = roots.map { root ->
            val reps = (replyMap[root.id] ?: mutableListOf()).sortedBy { it.timestamp }
            CommentThread(root = root, replies = reps, replyCount = maxOf(reps.size, root.repliesCount.toInt()))
        }

        val isInternal: (CommentItem) -> Boolean = { it.authorIsInternal || it.authorUid in internalUids }
        val isFriend: (CommentItem) -> Boolean = { it.authorUid in friendUids }

        val filtered = when (filter) {
            CommentFilter.FRIENDS -> threads.filter { th -> isFriend(th.root) || th.replies.any(isFriend) }
            CommentFilter.INTERNAL -> threads.filter { th -> isInternal(th.root) || th.replies.any(isInternal) }
            else -> threads
        }

        return when (filter) {
            CommentFilter.NEWEST, CommentFilter.FRIENDS, CommentFilter.INTERNAL ->
                filtered.sortedByDescending { it.root.timestamp }
            CommentFilter.MOST_LIKES ->
                filtered.sortedWith(
                    compareByDescending<CommentThread> { it.root.likesCount }
                        .thenByDescending { it.root.timestamp }
                )
            CommentFilter.MOST_REPLIES ->
                filtered.sortedWith(
                    compareByDescending<CommentThread> { it.replyCount }
                        .thenByDescending { it.root.timestamp }
                )
            CommentFilter.MOST_REACTIONS ->
                filtered.sortedWith(
                    compareByDescending<CommentThread> { it.root.reactionsCount }
                        .thenByDescending { it.root.timestamp }
                )
            CommentFilter.ALPHABETICAL ->
                filtered.sortedWith { a, b ->
                    val ta = (a.root.text.ifBlank { a.root.stickerLabel.ifBlank { a.root.authorName } }).trim()
                    val tb = (b.root.text.ifBlank { b.root.stickerLabel.ifBlank { b.root.authorName } }).trim()
                    val cmp = germanCollator.compare(ta, tb)
                    if (cmp != 0) cmp else b.root.timestamp.compareTo(a.root.timestamp)
                }
        }
    }

    fun show(
        activity: AppCompatActivity,
        firestore: FirebaseFirestore,
        initialPost: ExperienceActivity.ExperiencePost,
        currentUid: String,
        currentUserName: String,
        friendUids: Set<String> = emptySet()
    ) {
        if (initialPost.id.isBlank() || activity.isFinishing || activity.isDestroyed) return

        var currentPost = initialPost
        var activeFilter = CommentFilter.NEWEST
        var cloudComments: List<CommentItem> = emptyList()
        val optimisticComments = mutableListOf<CommentItem>()
        val internalUids = mutableSetOf<String>()
        var currentUserIsInternal = false
        var commentsSyncedAt = System.currentTimeMillis()
        var commentsError = ""
        var replyTarget: Pair<String, String>? = null // parentId to authorName
        var pendingAttachment: PendingAttachment? = null

        var postListener: ListenerRegistration? = null
        var commentsListener: ListenerRegistration? = null

        // Audio Recording State
        var mediaRecorder: MediaRecorder? = null
        var recordingFile: File? = null
        var isRecording = false
        var recordingStartMs = 0L
        val mainHandler = Handler(Looper.getMainLooper())
        var recTimerRunnable: Runnable? = null

        // Audio Playback State
        var activeMediaPlayer: MediaPlayer? = null
        var playingCommentId: String? = null

        var imagePickerLauncher: ActivityResultLauncher<String>? = null
        var audioPermLauncher: ActivityResultLauncher<String>? = null

        val density = activity.resources.displayMetrics.density
        val primaryColor = resolveAttrColor(activity, R.attr.text_primary, Color.WHITE)
        val secondaryColor = resolveAttrColor(activity, R.attr.text_secondary, Color.LTGRAY)
        val redColor = resolveAttrColor(activity, R.attr.selected_red, Color.parseColor("#DC2626"))

        fun stopPlayback() {
            try { activeMediaPlayer?.stop() } catch (_: Exception) {}
            try { activeMediaPlayer?.release() } catch (_: Exception) {}
            activeMediaPlayer = null
            playingCommentId = null
        }

        val dialog = MenuFactory.createStandardMenu(activity, R.layout.bottom_sheet_experience_comments) { view, d ->
            val tvPostCounters = view.findViewById<TextView>(R.id.tvExpCommentsPostCounters)
            val llPostLikeBtn = view.findViewById<LinearLayout>(R.id.llExpPostLikeBtn)
            val ivPostLikeIcon = view.findViewById<ImageView>(R.id.ivExpPostLikeIcon)
            val tvPostLikeCount = view.findViewById<TextView>(R.id.tvExpPostLikeCount)
            val btnClose = view.findViewById<ImageButton>(R.id.btnCloseExpComments)
            val tvMeta = view.findViewById<TextView>(R.id.tvExpCommentsMeta)
            val tvError = view.findViewById<TextView>(R.id.tvExpCommentsError)
            val spFilter = view.findViewById<Spinner>(R.id.spExpCommentsFilter)
            val tvEmpty = view.findViewById<TextView>(R.id.tvExpCommentsEmpty)
            val llList = view.findViewById<LinearLayout>(R.id.llExpCommentsList)
            val llReplyBar = view.findViewById<LinearLayout>(R.id.llExpCommentReplyBar)
            val tvReplyTarget = view.findViewById<TextView>(R.id.tvExpCommentReplyTarget)
            val btnReplyCancel = view.findViewById<TextView>(R.id.btnExpCommentReplyCancel)
            val llAttachBar = view.findViewById<LinearLayout>(R.id.llExpCommentAttachBar)
            val ivAttachThumb = view.findViewById<ImageView>(R.id.ivExpCommentAttachThumb)
            val tvAttachLabel = view.findViewById<TextView>(R.id.tvExpCommentAttachLabel)
            val btnAttachClear = view.findViewById<TextView>(R.id.btnExpCommentAttachClear)
            val llRecBar = view.findViewById<LinearLayout>(R.id.llExpCommentRecBar)
            val tvRecTimer = view.findViewById<TextView>(R.id.tvExpCommentRecTimer)
            val btnRecCancel = view.findViewById<TextView>(R.id.btnExpCommentRecCancel)
            val btnRecSend = view.findViewById<TextView>(R.id.btnExpCommentRecSend)
            val btnEmoji = view.findViewById<TextView>(R.id.btnExpCommentEmoji)
            val btnStickerGif = view.findViewById<TextView>(R.id.btnExpCommentStickerGif)
            val btnImage = view.findViewById<ImageButton>(R.id.btnExpCommentImage)
            val etInput = view.findViewById<EditText>(R.id.etExpCommentInput)
            val btnAction = view.findViewById<ImageButton>(R.id.btnExpCommentSend)

            btnClose.setOnClickListener { d.dismiss() }

            // 7 Filter exakt in vorgegebener Reihenfolge
            val filterValues = CommentFilter.values()
            val filterAdapter = ArrayAdapter(
                activity,
                android.R.layout.simple_spinner_item,
                filterValues.map { it.label }
            ).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            spFilter.adapter = filterAdapter

            fun updatePrimaryActionButton() {
                val hasTextOrAttachment = etInput.text.toString().trim().isNotEmpty() || pendingAttachment != null
                if (hasTextOrAttachment) {
                    btnAction.setImageResource(R.drawable.ic_send)
                    btnAction.contentDescription = "Kommentar senden"
                    btnAction.tag = "send"
                } else {
                    btnAction.setImageResource(R.drawable.ic_mic)
                    btnAction.contentDescription = if (isRecording) "Aufnahme stoppen & senden" else "Audio aufnehmen"
                    btnAction.tag = "audio"
                }
            }

            fun updateReplyAndAttachBars() {
                val rt = replyTarget
                if (rt != null) {
                    llReplyBar.visibility = View.VISIBLE
                    tvReplyTarget.text = "Antwort an ${rt.second}"
                } else {
                    llReplyBar.visibility = View.GONE
                }
                val att = pendingAttachment
                if (att != null) {
                    llAttachBar.visibility = View.VISIBLE
                    when (att.mediaType) {
                        "image", "gif" -> {
                            ivAttachThumb.visibility = View.VISIBLE
                            val src: Any? = att.localUri ?: att.remoteUrl.takeIf { it.isNotBlank() }
                            if (src != null) Glide.with(activity).load(src).centerCrop().into(ivAttachThumb)
                            tvAttachLabel.text = if (att.mediaType == "gif") "GIF ausgewählt" else "Bild angehängt"
                        }
                        "sticker" -> {
                            ivAttachThumb.visibility = View.GONE
                            tvAttachLabel.text = "Sticker: ${att.stickerLabel}"
                        }
                        "audio" -> {
                            ivAttachThumb.visibility = View.GONE
                            tvAttachLabel.text = "Audio aufgenommen (${att.audioDurationSec} Sek.)"
                        }
                    }
                } else {
                    llAttachBar.visibility = View.GONE
                }
                updatePrimaryActionButton()
            }

            fun stopAudioRecording(deleteFile: Boolean): Pair<File?, Int> {
                isRecording = false
                recTimerRunnable?.let { mainHandler.removeCallbacks(it) }
                recTimerRunnable = null
                val durSec = (((System.currentTimeMillis() - recordingStartMs) + 500L) / 1000L).toInt().coerceAtLeast(1)
                try { mediaRecorder?.stop() } catch (_: Exception) {}
                try { mediaRecorder?.release() } catch (_: Exception) {}
                mediaRecorder = null
                val f = recordingFile
                if (deleteFile) {
                    try { f?.delete() } catch (_: Exception) {}
                    recordingFile = null
                }
                llRecBar.visibility = View.GONE
                updatePrimaryActionButton()
                return (if (deleteFile) null else f) to durSec
            }

            fun mergedComments(): List<CommentItem> {
                val merged = cloudComments.toMutableList()
                for (opt in optimisticComments) {
                    val existsInCloud = cloudComments.any { c ->
                        c.id == opt.id || (
                            c.authorUid == opt.authorUid &&
                                c.text == opt.text &&
                                c.mediaType == opt.mediaType &&
                                kotlin.math.abs(c.timestamp - opt.timestamp) < 15000L
                            )
                    }
                    if (!existsInCloud) merged.add(opt)
                }
                return merged
            }

            val postRef = firestore.collection("experience_posts").document(currentPost.id)
            val commentsRef = postRef.collection("comments")

            lateinit var renderUi: () -> Unit

            fun showReportCommentDialog(comment: CommentItem) {
                val pad = (16 * density).toInt()
                val container = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(pad, pad, pad, pad)
                }
                container.addView(TextView(activity).apply {
                    text = "${comment.authorName} · ${formatBerlinDateTime(comment.timestamp)}\n${comment.text.ifBlank { "Medien-Kommentar (${comment.mediaType})" }}"
                    textSize = 12.5f
                    setTextColor(secondaryColor)
                    setPadding(0, 0, 0, (12 * density).toInt())
                })
                container.addView(TextView(activity).apply {
                    text = "Grund auswählen *"
                    textSize = 13f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(primaryColor)
                })
                val rg = RadioGroup(activity).apply {
                    orientation = RadioGroup.VERTICAL
                    setPadding(0, (6 * density).toInt(), 0, (10 * density).toInt())
                }
                REPORT_REASONS.forEachIndexed { idx, reason ->
                    val rb = RadioButton(activity).apply {
                        id = View.generateViewId()
                        text = reason
                        setTextColor(primaryColor)
                        textSize = 13.5f
                    }
                    rg.addView(rb)
                    if (idx == 0) rg.check(rb.id)
                }
                container.addView(rg)
                val etNote = EditText(activity).apply {
                    hint = "Zusätzlicher Hinweis (optional)…"
                    setTextColor(primaryColor)
                    setHintTextColor(secondaryColor)
                    maxLines = 3
                }
                container.addView(etNote)

                val scroll = ScrollView(activity).apply {
                    addView(container)
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        (380 * density).toInt()
                    )
                }

                AlertDialog.Builder(activity, R.style.CustomAlertDialog)
                    .setTitle("Kommentar melden")
                    .setView(scroll)
                    .setNegativeButton("Abbrechen", null)
                    .setPositiveButton("Meldung absenden") { _, _ ->
                        if (currentUid.isBlank()) {
                            Toast.makeText(activity, "Bitte anmelden, um Kommentare zu melden.", Toast.LENGTH_SHORT).show()
                            return@setPositiveButton
                        }
                        val checkedId = rg.checkedRadioButtonId
                        val reason = rg.findViewById<RadioButton>(checkedId)?.text?.toString()
                            .orEmpty().ifBlank { REPORT_REASONS.first() }
                        val note = etNote.text.toString().trim()
                        val reportData = hashMapOf(
                            "postId" to currentPost.id,
                            "postAuthorName" to currentPost.authorName,
                            "postCaption" to currentPost.caption,
                            "commentId" to comment.id,
                            "commentAuthorUid" to comment.authorUid,
                            "commentAuthorName" to comment.authorName,
                            "commentText" to comment.text.ifBlank { comment.stickerLabel },
                            "commentMediaType" to comment.mediaType,
                            "commentMediaUrl" to comment.mediaUrl,
                            "reporterUid" to currentUid,
                            "reporterName" to currentUserName,
                            "reason" to reason,
                            "note" to note,
                            "status" to "open",
                            "timestamp" to System.currentTimeMillis()
                        )
                        firestore.collection("experience_comment_reports").add(reportData)
                            .addOnSuccessListener {
                                commentsRef.document(comment.id)
                                    .update("reportedCount", FieldValue.increment(1))
                                Toast.makeText(
                                    activity,
                                    "Kommentar gemeldet. Erscheint in den Warnungen im Studiomanager.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                            .addOnFailureListener { e ->
                                Toast.makeText(activity, "Meldung fehlgeschlagen: ${e.message}", Toast.LENGTH_SHORT).show()
                            }
                    }
                    .show()
            }

            fun showStickerGifDialog() {
                val pad = (14 * density).toInt()
                val root = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(pad, pad, pad, pad)
                }
                val tabRow = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, 0, 0, (10 * density).toInt())
                }
                val contentHost = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                }
                val scroll = ScrollView(activity).apply {
                    addView(contentHost)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        (380 * density).toInt()
                    )
                }
                root.addView(tabRow)
                root.addView(scroll)

                var pickerDialog: AlertDialog? = null
                var showGifs = false

                fun renderTabContent() {
                    contentHost.removeAllViews()
                    if (!showGifs) {
                        var row: LinearLayout? = null
                        STICKERS.forEachIndexed { idx, stk ->
                            if (idx % 2 == 0) {
                                row = LinearLayout(activity).apply {
                                    orientation = LinearLayout.HORIZONTAL
                                    layoutParams = LinearLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.WRAP_CONTENT
                                    ).apply { bottomMargin = (8 * density).toInt() }
                                }
                                contentHost.addView(row)
                            }
                            val card = LinearLayout(activity).apply {
                                orientation = LinearLayout.VERTICAL
                                gravity = Gravity.CENTER
                                setPadding((10 * density).toInt(), (10 * density).toInt(), (10 * density).toInt(), (10 * density).toInt())
                                background = GradientDrawable().apply {
                                    setColor(Color.parseColor(stk.bgHex))
                                    cornerRadius = 12f * density
                                }
                                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                                    if (idx % 2 == 0) marginEnd = (8 * density).toInt()
                                }
                                addView(TextView(activity).apply {
                                    text = stk.label
                                    textSize = 13f
                                    setTypeface(null, Typeface.BOLD)
                                    setTextColor(Color.parseColor(stk.fgHex))
                                    gravity = Gravity.CENTER
                                })
                                addView(TextView(activity).apply {
                                    text = stk.sub
                                    textSize = 10.5f
                                    setTextColor(Color.parseColor(stk.fgHex))
                                    gravity = Gravity.CENTER
                                })
                                setOnClickListener {
                                    pendingAttachment = PendingAttachment(
                                        mediaType = "sticker",
                                        stickerId = stk.id,
                                        stickerLabel = stk.label
                                    )
                                    updateReplyAndAttachBars()
                                    pickerDialog?.dismiss()
                                }
                            }
                            row?.addView(card)
                        }
                    } else {
                        val urlRow = LinearLayout(activity).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(0, 0, 0, (10 * density).toInt())
                        }
                        val etGifUrl = EditText(activity).apply {
                            hint = "Eigene GIF-URL (https://…)"
                            setTextColor(primaryColor)
                            setHintTextColor(secondaryColor)
                            textSize = 12.5f
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        }
                        val btnUseUrl = TextView(activity).apply {
                            text = "Übernehmen"
                            setTextColor(redColor)
                            textSize = 12f
                            setTypeface(null, Typeface.BOLD)
                            setPadding((8 * density).toInt(), (6 * density).toInt(), (4 * density).toInt(), (6 * density).toInt())
                            setOnClickListener {
                                val u = etGifUrl.text.toString().trim()
                                if (!u.startsWith("http://") && !u.startsWith("https://")) {
                                    Toast.makeText(activity, "Bitte gültige https:// GIF-URL eingeben.", Toast.LENGTH_SHORT).show()
                                    return@setOnClickListener
                                }
                                pendingAttachment = PendingAttachment(mediaType = "gif", remoteUrl = u)
                                updateReplyAndAttachBars()
                                pickerDialog?.dismiss()
                            }
                        }
                        urlRow.addView(etGifUrl)
                        urlRow.addView(btnUseUrl)
                        contentHost.addView(urlRow)

                        var row: LinearLayout? = null
                        GIFS.forEachIndexed { idx, gif ->
                            if (idx % 2 == 0) {
                                row = LinearLayout(activity).apply {
                                    orientation = LinearLayout.HORIZONTAL
                                    layoutParams = LinearLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.WRAP_CONTENT
                                    ).apply { bottomMargin = (8 * density).toInt() }
                                }
                                contentHost.addView(row)
                            }
                            val card = LinearLayout(activity).apply {
                                orientation = LinearLayout.VERTICAL
                                background = GradientDrawable().apply {
                                    setColor(Color.parseColor("#1F2937"))
                                    cornerRadius = 10f * density
                                }
                                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                                    if (idx % 2 == 0) marginEnd = (8 * density).toInt()
                                }
                                val iv = ImageView(activity).apply {
                                    layoutParams = LinearLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        (86 * density).toInt()
                                    )
                                    scaleType = ImageView.ScaleType.CENTER_CROP
                                }
                                Glide.with(activity).asGif().load(gif.url).centerCrop().into(iv)
                                addView(iv)
                                addView(TextView(activity).apply {
                                    text = gif.label
                                    textSize = 11.5f
                                    setTextColor(Color.WHITE)
                                    setTypeface(null, Typeface.BOLD)
                                    setPadding((8 * density).toInt(), (5 * density).toInt(), (8 * density).toInt(), (6 * density).toInt())
                                })
                                setOnClickListener {
                                    pendingAttachment = PendingAttachment(mediaType = "gif", remoteUrl = gif.url)
                                    updateReplyAndAttachBars()
                                    pickerDialog?.dismiss()
                                }
                            }
                            row?.addView(card)
                        }
                    }
                }

                val btnTabStickers = TextView(activity).apply {
                    text = "Sticker (${STICKERS.size})"
                    textSize = 13f
                    setTypeface(null, Typeface.BOLD)
                    setPadding((12 * density).toInt(), (7 * density).toInt(), (12 * density).toInt(), (7 * density).toInt())
                }
                val btnTabGifs = TextView(activity).apply {
                    text = "GIFs (${GIFS.size})"
                    textSize = 13f
                    setTypeface(null, Typeface.BOLD)
                    setPadding((12 * density).toInt(), (7 * density).toInt(), (12 * density).toInt(), (7 * density).toInt())
                }
                fun styleTabs() {
                    btnTabStickers.setTextColor(if (!showGifs) Color.WHITE else secondaryColor)
                    btnTabStickers.background = GradientDrawable().apply {
                        setColor(if (!showGifs) redColor else Color.TRANSPARENT)
                        cornerRadius = 16f * density
                    }
                    btnTabGifs.setTextColor(if (showGifs) Color.WHITE else secondaryColor)
                    btnTabGifs.background = GradientDrawable().apply {
                        setColor(if (showGifs) redColor else Color.TRANSPARENT)
                        cornerRadius = 16f * density
                    }
                }
                btnTabStickers.setOnClickListener { showGifs = false; styleTabs(); renderTabContent() }
                btnTabGifs.setOnClickListener { showGifs = true; styleTabs(); renderTabContent() }
                tabRow.addView(btnTabStickers)
                tabRow.addView(btnTabGifs)
                styleTabs()
                renderTabContent()

                pickerDialog = AlertDialog.Builder(activity, R.style.CustomAlertDialog)
                    .setTitle("Sticker & GIFs")
                    .setView(root)
                    .setNegativeButton("Schließen", null)
                    .create()
                pickerDialog?.show()
            }

            fun buildCommentRowView(c: CommentItem, isReply: Boolean, replyCountForRoot: Int): View {
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(
                        if (isReply) (12 * density).toInt() else 0,
                        (8 * density).toInt(),
                        0,
                        (8 * density).toInt()
                    )
                    if (isReply) {
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { marginStart = (18 * density).toInt() }
                        background = GradientDrawable().apply {
                            setColor(Color.parseColor("#14FFFFFF"))
                            cornerRadius = 10f * density
                            setStroke((1 * density).toInt(), Color.parseColor("#44DC2626"))
                        }
                    }
                    alpha = if (c.isOptimistic) 0.72f else 1f
                }

                // Meta line: Name · Badges · Europe/Berlin Timestamp
                val badges = mutableListOf<String>()
                if (c.authorIsInternal || c.authorUid in internalUids) badges.add("Intern")
                if (c.authorUid in friendUids) badges.add("Freund")
                val badgeStr = if (badges.isNotEmpty()) " [${badges.joinToString(" · ")}]" else ""
                val syncSuffix = if (c.isOptimistic) " · Wird gespeichert…" else ""
                row.addView(TextView(activity).apply {
                    text = "${c.authorName}$badgeStr · ${formatBerlinDateTime(c.timestamp)}$syncSuffix"
                    textSize = 11.5f
                    setTextColor(secondaryColor)
                })

                if (isReply && c.replyToName.isNotBlank()) {
                    row.addView(TextView(activity).apply {
                        text = "Antwort an ${c.replyToName}"
                        textSize = 11f
                        setTextColor(redColor)
                        setTypeface(null, Typeface.BOLD)
                    })
                }

                if (c.text.isNotBlank()) {
                    row.addView(TextView(activity).apply {
                        text = c.text
                        textSize = 14f
                        setTextColor(primaryColor)
                        setPadding(0, (3 * density).toInt(), 0, (4 * density).toInt())
                    })
                }

                // Medien: Sticker / Bild / GIF / Audio
                when (c.mediaType) {
                    "sticker" -> {
                        val def = STICKERS.firstOrNull { it.id == c.stickerId }
                            ?: StickerItem(c.stickerId, c.stickerLabel.ifBlank { "STICKER" }, "FitnessKind", "#dc2626", "#ffffff")
                        val card = LinearLayout(activity).apply {
                            orientation = LinearLayout.VERTICAL
                            setPadding((12 * density).toInt(), (8 * density).toInt(), (12 * density).toInt(), (8 * density).toInt())
                            background = GradientDrawable().apply {
                                setColor(Color.parseColor(def.bgHex))
                                cornerRadius = 12f * density
                            }
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { topMargin = (4 * density).toInt(); bottomMargin = (4 * density).toInt() }
                            addView(TextView(activity).apply {
                                text = def.label
                                textSize = 14f
                                setTypeface(null, Typeface.BOLD)
                                setTextColor(Color.parseColor(def.fgHex))
                            })
                            addView(TextView(activity).apply {
                                text = def.sub
                                textSize = 10.5f
                                setTextColor(Color.parseColor(def.fgHex))
                            })
                        }
                        row.addView(card)
                    }
                    "image", "gif" -> if (c.mediaUrl.isNotBlank()) {
                        val iv = ImageView(activity).apply {
                            layoutParams = LinearLayout.LayoutParams(
                                (210 * density).toInt(),
                                (165 * density).toInt()
                            ).apply { topMargin = (4 * density).toInt(); bottomMargin = (4 * density).toInt() }
                            scaleType = ImageView.ScaleType.CENTER_CROP
                        }
                        if (c.mediaType == "gif") {
                            Glide.with(activity).asGif().load(c.mediaUrl).centerCrop().into(iv)
                        } else {
                            Glide.with(activity).load(c.mediaUrl).centerCrop().into(iv)
                        }
                        row.addView(iv)
                    }
                    "audio" -> if (c.mediaUrl.isNotBlank()) {
                        val isPlayingThis = playingCommentId == c.id
                        val audioBtn = TextView(activity).apply {
                            val durLabel = if (c.audioDurationSec > 0) " (${c.audioDurationSec} Sek.)" else ""
                            text = if (isPlayingThis) "Stoppen · Sprachnachricht$durLabel" else "Abspielen · Sprachnachricht$durLabel"
                            textSize = 12.5f
                            setTypeface(null, Typeface.BOLD)
                            setTextColor(Color.WHITE)
                            setPadding((12 * density).toInt(), (8 * density).toInt(), (12 * density).toInt(), (8 * density).toInt())
                            background = GradientDrawable().apply {
                                setColor(if (isPlayingThis) redColor else Color.parseColor("#374151"))
                                cornerRadius = 18f * density
                            }
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { topMargin = (4 * density).toInt(); bottomMargin = (4 * density).toInt() }
                            setOnClickListener {
                                if (playingCommentId == c.id) {
                                    stopPlayback()
                                    renderUi()
                                    return@setOnClickListener
                                }
                                stopPlayback()
                                try {
                                    val mp = MediaPlayer().apply {
                                        setDataSource(c.mediaUrl)
                                        setOnPreparedListener { it.start() }
                                        setOnCompletionListener {
                                            stopPlayback()
                                            renderUi()
                                        }
                                        setOnErrorListener { _, _, _ ->
                                            stopPlayback()
                                            Toast.makeText(activity, "Audio konnte nicht abgespielt werden.", Toast.LENGTH_SHORT).show()
                                            renderUi()
                                            true
                                        }
                                        prepareAsync()
                                    }
                                    activeMediaPlayer = mp
                                    playingCommentId = c.id
                                    renderUi()
                                } catch (e: Exception) {
                                    stopPlayback()
                                    Toast.makeText(activity, "Audio-Fehler: ${e.message}", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                        row.addView(audioBtn)
                    }
                }

                // Reaktions-Pills
                if (c.reactions.isNotEmpty()) {
                    val grouped = linkedMapOf<String, Int>()
                    c.reactions.values.forEach { em ->
                        if (em.isNotBlank()) grouped[em] = (grouped[em] ?: 0) + 1
                    }
                    val pillRow = LinearLayout(activity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        setPadding(0, (2 * density).toInt(), 0, (4 * density).toInt())
                    }
                    val myReact = c.reactions[currentUid]
                    grouped.forEach { (em, cnt) ->
                        val pill = TextView(activity).apply {
                            text = "$em $cnt"
                            textSize = 12f
                            setTextColor(primaryColor)
                            setPadding((8 * density).toInt(), (3 * density).toInt(), (8 * density).toInt(), (3 * density).toInt())
                            background = GradientDrawable().apply {
                                setColor(if (myReact == em) Color.parseColor("#33DC2626") else Color.parseColor("#22FFFFFF"))
                                cornerRadius = 14f * density
                                if (myReact == em) setStroke((1 * density).toInt(), redColor)
                            }
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { marginEnd = (6 * density).toInt() }
                            setOnClickListener {
                                if (currentUid.isBlank() || c.isOptimistic) return@setOnClickListener
                                val nextMap = c.reactions.toMutableMap()
                                if (nextMap[currentUid] == em) nextMap.remove(currentUid) else nextMap[currentUid] = em
                                ChatMediaHelper.toggleReaction(commentsRef.document(c.id), currentUid, myReact, em)
                                commentsRef.document(c.id).update("reactionsCount", nextMap.size.toLong())
                            }
                        }
                        pillRow.addView(pill)
                    }
                    row.addView(pillRow)
                }

                // Aktionszeile: Likes, Reaktion, Antworten, Melden
                val actRow = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, (2 * density).toInt(), 0, (2 * density).toInt())
                }
                val isLiked = currentUid.isNotBlank() && c.likedBy.contains(currentUid)

                fun makeActionChip(label: String, highlight: Boolean = false, onClick: (View) -> Unit): TextView {
                    return TextView(activity).apply {
                        text = label
                        textSize = 11.5f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(if (highlight) redColor else secondaryColor)
                        setPadding((8 * density).toInt(), (4 * density).toInt(), (8 * density).toInt(), (4 * density).toInt())
                        background = GradientDrawable().apply {
                            setColor(if (highlight) Color.parseColor("#26DC2626") else Color.parseColor("#1AFFFFFF"))
                            cornerRadius = 14f * density
                        }
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { marginEnd = (6 * density).toInt() }
                        setOnClickListener(onClick)
                    }
                }

                actRow.addView(makeActionChip("Likes (${c.likesCount})", isLiked) {
                    if (currentUid.isBlank() || c.isOptimistic) return@makeActionChip
                    val update = if (isLiked) {
                        mapOf("likedBy" to FieldValue.arrayRemove(currentUid), "likesCount" to FieldValue.increment(-1))
                    } else {
                        mapOf("likedBy" to FieldValue.arrayUnion(currentUid), "likesCount" to FieldValue.increment(1))
                    }
                    commentsRef.document(c.id).update(update)
                })

                actRow.addView(makeActionChip("Reaktion (${c.reactionsCount})") { anchor ->
                    if (currentUid.isBlank() || c.isOptimistic) return@makeActionChip
                    val myReact = c.reactions[currentUid]
                    ChatMediaHelper.showReactionPicker(activity, anchor, myReact) { chosenEmoji ->
                        val nextMap = c.reactions.toMutableMap()
                        if (nextMap[currentUid] == chosenEmoji) nextMap.remove(currentUid) else nextMap[currentUid] = chosenEmoji
                        ChatMediaHelper.toggleReaction(commentsRef.document(c.id), currentUid, myReact, chosenEmoji)
                        commentsRef.document(c.id).update("reactionsCount", nextMap.size.toLong())
                    }
                })

                val replyLabel = if (!isReply) "Antworten ($replyCountForRoot)" else "Antworten"
                actRow.addView(makeActionChip(replyLabel) {
                    val parentId = if (isReply && c.parentCommentId.isNotBlank()) c.parentCommentId else c.id
                    replyTarget = parentId to c.authorName
                    updateReplyAndAttachBars()
                    etInput.requestFocus()
                })

                actRow.addView(makeActionChip("Melden") {
                    if (c.isOptimistic) return@makeActionChip
                    showReportCommentDialog(c)
                })

                row.addView(actRow)
                return row
            }

            renderUi = {
                if (!activity.isFinishing && !activity.isDestroyed) {
                    val all = mergedComments()
                    val threads = filterAndSortThreads(all, activeFilter, friendUids, internalUids)
                    val timeLbl = formatBerlinTime(commentsSyncedAt)
                    val totalComments = maxOf(all.size.toLong(), currentPost.commentsCount)
                    tvPostCounters.text = "Beitrags-Likes: ${currentPost.likesCount} · Kommentare: $totalComments · Stand: $timeLbl Uhr"

                    val postLiked = currentUid.isNotBlank() && currentPost.likedBy.contains(currentUid)
                    ivPostLikeIcon.imageTintList = ColorStateList.valueOf(if (postLiked) redColor else primaryColor)
                    tvPostLikeCount.text = currentPost.likesCount.toString()
                    tvPostLikeCount.setTextColor(if (postLiked) redColor else primaryColor)

                    tvMeta.text = "Filter „${activeFilter.label}“: ${threads.size} Hauptkommentare (${all.size} gesamt) · Quelle: Cloud (experience_posts/comments) · Stand: $timeLbl Uhr"

                    if (commentsError.isNotBlank()) {
                        tvError.visibility = View.VISIBLE
                        tvError.text = "Listener-Fehler (experience_posts/comments): $commentsError · Stand: $timeLbl Uhr"
                    } else {
                        tvError.visibility = View.GONE
                    }

                    llList.removeAllViews()
                    if (threads.isEmpty()) {
                        tvEmpty.visibility = View.VISIBLE
                        tvEmpty.text = when (activeFilter) {
                            CommentFilter.FRIENDS -> "Keine Kommentare von Freunden für diesen Beitrag vorhanden."
                            CommentFilter.INTERNAL -> "Keine Kommentare von internen Nutzern für diesen Beitrag vorhanden."
                            else -> "Noch keine Kommentare vorhanden. Schreibe den ersten Kommentar!"
                        }
                    } else {
                        tvEmpty.visibility = View.GONE
                        for (th in threads) {
                            llList.addView(buildCommentRowView(th.root, isReply = false, replyCountForRoot = th.replyCount))
                            for (rep in th.replies) {
                                llList.addView(buildCommentRowView(rep, isReply = true, replyCountForRoot = 0))
                            }
                            llList.addView(View(activity).apply {
                                layoutParams = LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    (1 * density).toInt()
                                ).apply { topMargin = (6 * density).toInt(); bottomMargin = (4 * density).toInt() }
                                setBackgroundColor(Color.parseColor("#2A888888"))
                            })
                        }
                    }
                }
            }

            fun submitComment(overrideAttachment: PendingAttachment? = null) {
                if (currentUid.isBlank()) {
                    Toast.makeText(activity, "Profil wird noch geladen, bitte kurz warten.", Toast.LENGTH_SHORT).show()
                    return
                }
                val text = etInput.text.toString().trim()
                val att = overrideAttachment ?: pendingAttachment
                if (text.isBlank() && att == null) return

                val replySnap = replyTarget
                val nowMs = System.currentTimeMillis()
                val tempId = "opt_${nowMs}_${(1000..9999).random()}"
                val optItem = CommentItem(
                    id = tempId,
                    authorUid = currentUid,
                    authorName = currentUserName.ifBlank { "Mitglied" },
                    authorIsInternal = currentUserIsInternal,
                    text = text,
                    mediaType = att?.mediaType ?: "none",
                    mediaUrl = att?.remoteUrl?.ifBlank { att.localUri?.toString().orEmpty() }.orEmpty(),
                    stickerId = att?.stickerId.orEmpty(),
                    stickerLabel = att?.stickerLabel.orEmpty(),
                    audioDurationSec = att?.audioDurationSec ?: 0,
                    parentCommentId = replySnap?.first.orEmpty(),
                    replyToName = replySnap?.second.orEmpty(),
                    likedBy = emptyList(),
                    likesCount = 0L,
                    reactions = emptyMap(),
                    reactionsCount = 0L,
                    repliesCount = 0L,
                    reportedCount = 0L,
                    timestamp = nowMs,
                    isOptimistic = true
                )
                optimisticComments.add(optItem)
                etInput.setText("")
                pendingAttachment = null
                replyTarget = null
                updateReplyAndAttachBars()
                renderUi()

                fun writeCommentToFirestore(finalMediaUrl: String) {
                    val data = hashMapOf<String, Any>(
                        "authorUid" to currentUid,
                        "authorName" to currentUserName.ifBlank { "Mitglied" },
                        "authorIsInternal" to currentUserIsInternal,
                        "text" to text,
                        "mediaType" to (att?.mediaType ?: "none"),
                        "mediaUrl" to finalMediaUrl,
                        "stickerId" to (att?.stickerId.orEmpty()),
                        "stickerLabel" to (att?.stickerLabel.orEmpty()),
                        "audioDurationSec" to (att?.audioDurationSec ?: 0),
                        "parentCommentId" to (replySnap?.first.orEmpty()),
                        "replyToName" to (replySnap?.second.orEmpty()),
                        "likedBy" to emptyList<String>(),
                        "likesCount" to 0L,
                        "reactions" to emptyMap<String, String>(),
                        "reactionsCount" to 0L,
                        "repliesCount" to 0L,
                        "reportedCount" to 0L,
                        "timestamp" to nowMs
                    )
                    commentsRef.add(data)
                        .addOnSuccessListener { docRef ->
                            postRef.update("commentsCount", FieldValue.increment(1))
                            if (!replySnap?.first.isNullOrBlank()) {
                                commentsRef.document(replySnap!!.first)
                                    .update("repliesCount", FieldValue.increment(1))
                            }
                            val idx = optimisticComments.indexOfFirst { it.id == tempId }
                            if (idx >= 0) {
                                optimisticComments[idx] = optItem.copy(
                                    id = docRef.id,
                                    mediaUrl = finalMediaUrl.ifBlank { optItem.mediaUrl },
                                    isOptimistic = false
                                )
                            }
                            commentsSyncedAt = System.currentTimeMillis()
                            renderUi()
                        }
                        .addOnFailureListener { e ->
                            optimisticComments.removeAll { it.id == tempId }
                            renderUi()
                            Toast.makeText(activity, "Kommentar fehlgeschlagen: ${e.message}", Toast.LENGTH_SHORT).show()
                        }
                }

                // Upload Bild oder Audio nach Firebase Storage (experience_comments/{postId}/...)
                val uploadUri: Uri? = when {
                    att?.localUri != null -> att.localUri
                    att?.localFile != null -> Uri.fromFile(att.localFile)
                    else -> null
                }
                if (att != null && uploadUri != null && (att.mediaType == "image" || att.mediaType == "audio")) {
                    val isAudio = att.mediaType == "audio"
                    val ext = if (isAudio) "m4a" else ChatMediaHelper.resolveMimeAndExt(activity, uploadUri).second
                    val storagePath = "experience_comments/${currentPost.id}/${currentUid}_${nowMs}.$ext"
                    val ref = FirebaseStorage.getInstance().reference.child(storagePath)
                    ref.putFile(uploadUri)
                        .continueWithTask { task ->
                            if (!task.isSuccessful) throw (task.exception ?: Exception("Upload fehlgeschlagen"))
                            ref.downloadUrl
                        }
                        .addOnSuccessListener { dlUri ->
                            writeCommentToFirestore(dlUri.toString())
                        }
                        .addOnFailureListener { e ->
                            optimisticComments.removeAll { it.id == tempId }
                            renderUi()
                            Toast.makeText(activity, "Medien-Upload fehlgeschlagen: ${e.message}", Toast.LENGTH_SHORT).show()
                        }
                } else {
                    writeCommentToFirestore(att?.remoteUrl.orEmpty())
                }
            }

            fun startAudioRecording() {
                if (isRecording) return
                val hasPerm = ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                if (!hasPerm) {
                    audioPermLauncher?.launch(Manifest.permission.RECORD_AUDIO)
                    return
                }
                try {
                    val outFile = File(activity.cacheDir, "fk_exp_comm_${System.currentTimeMillis()}.m4a")
                    val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        MediaRecorder(activity)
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

                    mediaRecorder = mr
                    recordingFile = outFile
                    isRecording = true
                    recordingStartMs = System.currentTimeMillis()
                    llRecBar.visibility = View.VISIBLE
                    tvRecTimer.text = "Aufnahme: 00:00"
                    recTimerRunnable = object : Runnable {
                        override fun run() {
                            if (!isRecording) return
                            val sec = ((System.currentTimeMillis() - recordingStartMs) / 1000L).coerceAtLeast(0L)
                            val mm = (sec / 60L).toString().padStart(2, '0')
                            val ss = (sec % 60L).toString().padStart(2, '0')
                            tvRecTimer.text = "Aufnahme: $mm:$ss"
                            mainHandler.postDelayed(this, 400L)
                        }
                    }
                    mainHandler.post(recTimerRunnable!!)
                    updatePrimaryActionButton()
                } catch (e: Exception) {
                    stopAudioRecording(deleteFile = true)
                    Toast.makeText(activity, "Mikrofon-Fehler: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }

            // Dynamische ActivityResultLauncher (Bild + Mikrofon-Berechtigung)
            val keySuffix = System.currentTimeMillis().toString()
            imagePickerLauncher = activity.activityResultRegistry.register(
                "fk_comm_img_$keySuffix",
                ActivityResultContracts.GetContent()
            ) { uri ->
                if (uri != null) {
                    pendingAttachment = PendingAttachment(mediaType = "image", localUri = uri)
                    updateReplyAndAttachBars()
                }
            }
            audioPermLauncher = activity.activityResultRegistry.register(
                "fk_comm_audio_$keySuffix",
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                if (granted) startAudioRecording()
                else Toast.makeText(activity, "Mikrofon-Berechtigung für Sprachkommentare benötigt.", Toast.LENGTH_SHORT).show()
            }

            llPostLikeBtn.setOnClickListener {
                if (currentUid.isBlank()) return@setOnClickListener
                val alreadyLiked = currentPost.likedBy.contains(currentUid)
                val update = if (alreadyLiked) {
                    mapOf("likedBy" to FieldValue.arrayRemove(currentUid), "likesCount" to FieldValue.increment(-1))
                } else {
                    mapOf("likedBy" to FieldValue.arrayUnion(currentUid), "likesCount" to FieldValue.increment(1))
                }
                postRef.update(update)
            }

            spFilter.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, v: View?, position: Int, id: Long) {
                    activeFilter = filterValues.getOrElse(position) { CommentFilter.NEWEST }
                    renderUi()
                }
                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }

            btnReplyCancel.setOnClickListener { replyTarget = null; updateReplyAndAttachBars() }
            btnAttachClear.setOnClickListener { pendingAttachment = null; updateReplyAndAttachBars() }
            btnRecCancel.setOnClickListener { stopAudioRecording(deleteFile = true) }
            btnRecSend.setOnClickListener {
                val (file, dur) = stopAudioRecording(deleteFile = false)
                if (file != null && file.exists() && file.length() > 0L) {
                    submitComment(PendingAttachment(mediaType = "audio", localFile = file, audioDurationSec = dur))
                }
            }

            btnEmoji.setOnClickListener {
                EmojiPickerDialog.show(activity, "Emoji auswählen") { chosen ->
                    val start = etInput.selectionStart.coerceAtLeast(0)
                    etInput.text.insert(start, chosen)
                    updatePrimaryActionButton()
                }
            }
            btnStickerGif.setOnClickListener { showStickerGifDialog() }
            btnImage.setOnClickListener { imagePickerLauncher?.launch("image/*") }

            etInput.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    updatePrimaryActionButton()
                }
                override fun afterTextChanged(s: Editable?) {}
            })

            btnAction.setOnClickListener {
                if (btnAction.tag == "send") {
                    submitComment()
                } else if (isRecording) {
                    btnRecSend.performClick()
                } else {
                    startAudioRecording()
                }
            }

            // Interne Nutzer laden (für Filter "Von internen Nutzern")
            firestore.collection("webtool_admins").get().addOnSuccessListener { snap ->
                snap.documents.forEach { doc ->
                    internalUids.add(doc.id)
                    doc.getString("uid")?.takeIf { it.isNotBlank() }?.let { internalUids.add(it) }
                }
                if (currentUid in internalUids) currentUserIsInternal = true
                renderUi()
            }
            firestore.collection("users").whereEqualTo("isWebToolAdmin", true).get().addOnSuccessListener { snap ->
                snap.documents.forEach { doc ->
                    internalUids.add(doc.id)
                    doc.getString("uid")?.takeIf { it.isNotBlank() }?.let { internalUids.add(it) }
                }
                if (currentUid in internalUids) currentUserIsInternal = true
                renderUi()
            }

            // Live-Listener für den Beitrag (Likes & Kommentar-Counter)
            postListener = postRef.addSnapshotListener { snap, _ ->
                if (snap != null && snap.exists()) {
                    currentPost = ExperienceProfileHelper.parsePost(snap)
                    renderUi()
                }
            }

            // Live-Listener für Kommentare
            commentsListener = commentsRef
                .orderBy("timestamp", Query.Direction.ASCENDING)
                .limit(250)
                .addSnapshotListener { snap, err ->
                    if (err != null) {
                        commentsError = err.message ?: "Unbekannter Listener-Fehler"
                        commentsSyncedAt = System.currentTimeMillis()
                        renderUi()
                        return@addSnapshotListener
                    }
                    if (snap == null) return@addSnapshotListener
                    commentsError = ""
                    commentsSyncedAt = System.currentTimeMillis()
                    cloudComments = snap.documents.map { doc ->
                        val rawLiked = (doc.get("likedBy") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                        val rawReactions = (doc.get("reactions") as? Map<*, *>)?.entries
                            ?.mapNotNull { (k, v) ->
                                val ks = k?.toString()?.takeIf { it.isNotBlank() }
                                val vs = v?.toString()?.takeIf { it.isNotBlank() }
                                if (ks != null && vs != null) ks to vs else null
                            }?.toMap() ?: emptyMap()
                        CommentItem(
                            id = doc.id,
                            authorUid = doc.getString("authorUid").orEmpty(),
                            authorName = doc.getString("authorName")?.ifBlank { "Mitglied" } ?: "Mitglied",
                            authorIsInternal = doc.getBoolean("authorIsInternal") == true,
                            text = doc.getString("text").orEmpty().trim(),
                            mediaType = doc.getString("mediaType")?.ifBlank { "none" } ?: "none",
                            mediaUrl = doc.getString("mediaUrl").orEmpty(),
                            stickerId = doc.getString("stickerId").orEmpty(),
                            stickerLabel = doc.getString("stickerLabel").orEmpty(),
                            audioDurationSec = (doc.get("audioDurationSec") as? Number)?.toInt() ?: 0,
                            parentCommentId = doc.getString("parentCommentId").orEmpty(),
                            replyToName = doc.getString("replyToName").orEmpty(),
                            likedBy = rawLiked,
                            likesCount = (doc.get("likesCount") as? Number)?.toLong() ?: rawLiked.size.toLong(),
                            reactions = rawReactions,
                            reactionsCount = (doc.get("reactionsCount") as? Number)?.toLong() ?: rawReactions.size.toLong(),
                            repliesCount = (doc.get("repliesCount") as? Number)?.toLong() ?: 0L,
                            reportedCount = (doc.get("reportedCount") as? Number)?.toLong() ?: 0L,
                            timestamp = (doc.get("timestamp") as? Number)?.toLong() ?: 0L
                        )
                    }
                    renderUi()
                }

            updateReplyAndAttachBars()
            renderUi()
        }

        dialog.setOnDismissListener {
            postListener?.remove()
            commentsListener?.remove()
            recTimerRunnable?.let { mainHandler.removeCallbacks(it) }
            try { mediaRecorder?.stop() } catch (_: Exception) {}
            try { mediaRecorder?.release() } catch (_: Exception) {}
            stopPlayback()
            try { imagePickerLauncher?.unregister() } catch (_: Exception) {}
            try { audioPermLauncher?.unregister() } catch (_: Exception) {}
        }
        dialog.show()
    }

    private fun resolveAttrColor(context: Context, attrRes: Int, fallback: Int): Int {
        val tv = TypedValue()
        return if (context.theme.resolveAttribute(attrRes, tv, true)) tv.data else fallback
    }
}
