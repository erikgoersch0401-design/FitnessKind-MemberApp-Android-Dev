package com.example.fitnesskindv6

import android.content.res.ColorStateList
import android.graphics.Color
import android.text.util.Linkify
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.graphics.PorterDuff
import android.content.Intent
import java.util.ArrayList
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import android.widget.ProgressBar
import android.widget.SeekBar
import com.bumptech.glide.Glide
import android.media.MediaPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.URL

class ChatAdapter(
    private val messages: List<ChatMessage>,
    private val onOptionClick: (String) -> Unit,
    private val onLongClick: (ChatMessage) -> Unit,
    var currentUsername: String = "",
    var currentUserUid: String = "",
    var onReactionToggle: ((ChatMessage, String) -> Unit)? = null,
    var onBubbleLongClick: ((ChatMessage, View) -> Unit)? = null,
    var onMessageTap: ((ChatMessage, View) -> Boolean)? = null,
    var isGroupChat: Boolean = false,
    var isTicketChat: Boolean = false,
    var activeTicketAssignedTo: String = "",
    var senderProfiles: Map<String, UserProfile> = emptyMap(),
    var onSenderClick: ((ChatMessage, UserProfile?) -> Unit)? = null
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    val selectedMessageIds = linkedSetOf<String>()

    private val groupSenderColors = intArrayOf(
        Color.parseColor("#60A5FA"),
        Color.parseColor("#34D399"),
        Color.parseColor("#FBBF24"),
        Color.parseColor("#F472B6"),
        Color.parseColor("#A78BFA"),
        Color.parseColor("#2DD4BF"),
        Color.parseColor("#FB923C"),
        Color.parseColor("#FCA5A5")
    )

    private fun resolveGroupSenderColor(key: String): Int {
        val hash = key.lowercase(Locale.ROOT).hashCode()
        val idx = ((hash % groupSenderColors.size) + groupSenderColors.size) % groupSenderColors.size
        return groupSenderColors[idx]
    }

    private fun extractStaffLastName(fullName: String): String {
        val clean = fullName.trim()
        if (clean.isBlank() || clean.equals("Kundenservice", ignoreCase = true)) return ""
        val parts = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
        return parts.lastOrNull() ?: ""
    }

    private fun resolveSenderProfile(message: ChatMessage): UserProfile? {
        if (message.senderUid.isNotBlank()) {
            senderProfiles[message.senderUid]?.let { return it }
        }
        val lowerSender = message.sender.trim().lowercase(Locale.ROOT)
        if (lowerSender.isNotBlank()) {
            senderProfiles[lowerSender]?.let { return it }
        }
        return null
    }

    private val VIEW_TYPE_USER = 1
    private val VIEW_TYPE_AI = 2
    private val VIEW_TYPE_SYSTEM = 3

    override fun getItemViewType(position: Int): Int {
        val msg = messages[position]
        if (msg.isSystemMessage ||
            msg.senderUid.equals("system", ignoreCase = true) ||
            msg.sender.equals("Ticket-System", ignoreCase = true)
        ) {
            return VIEW_TYPE_SYSTEM
        }
        val isMe = msg.isUser ||
                (currentUserUid.isNotEmpty() && msg.senderUid == currentUserUid) ||
                (currentUsername.isNotEmpty() && msg.sender.lowercase().trim() == currentUsername.lowercase().trim())
        return if (isMe) VIEW_TYPE_USER else VIEW_TYPE_AI
    }

    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dateFormat = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())

    private var mediaPlayer: MediaPlayer? = null
    private var currentlyPlayingUrl: String? = null
    private var playingHolder: RecyclerView.ViewHolder? = null
    private val pdfThumbCache = object : LruCache<String, Bitmap>(24) {}

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (viewType) {
            VIEW_TYPE_USER -> {
                val view = LayoutInflater.from(parent.context).inflate(R.layout.item_chat_user, parent, false)
                UserViewHolder(view)
            }
            VIEW_TYPE_SYSTEM -> {
                val view = LayoutInflater.from(parent.context).inflate(R.layout.item_chat_system, parent, false)
                SystemViewHolder(view)
            }
            else -> {
                val view = LayoutInflater.from(parent.context).inflate(R.layout.item_chat_ai, parent, false)
                AiViewHolder(view)
            }
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.contains("UPLOAD_PROGRESS") && holder is UserViewHolder) {
            bindUploadProgress(holder, messages[position])
            return
        }
        super.onBindViewHolder(holder, position, payloads)
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val message = messages[position]
        val prevMessage = if (position > 0) messages[position - 1] else null

        val dateSeparator = holder.itemView.findViewById<TextView>(R.id.tvDateSeparator)
        if (message.isNewDay(prevMessage)) {
            dateSeparator.visibility = View.VISIBLE
            dateSeparator.text = dateFormat.format(Date(message.timestamp))
        } else {
            dateSeparator.visibility = View.GONE
        }

        if (holder is SystemViewHolder) {
            holder.itemView.setBackgroundColor(Color.TRANSPARENT)
            holder.itemView.setOnClickListener(null)
            holder.itemView.setOnLongClickListener(null)
            val timeStr = if (message.timestamp > 0L) timeFormat.format(Date(message.timestamp)) else ""
            holder.tvBanner.text = if (timeStr.isNotEmpty()) "${message.text} · $timeStr" else message.text
            return
        }

        val triggerLongClick: (View) -> Unit = { anchor ->
            val custom = onBubbleLongClick
            if (custom != null) custom(message, anchor) else onLongClick(message)
        }

        val isSelected = message.id.isNotEmpty() && selectedMessageIds.contains(message.id)
        holder.itemView.setBackgroundColor(
            if (isSelected) Color.argb(65, 220, 38, 38) else Color.TRANSPARENT
        )

        val handleTap: (View) -> Unit = { anchor ->
            onMessageTap?.invoke(message, anchor)
        }
        holder.itemView.setOnClickListener { handleTap(holder.itemView) }

        // Long Click auf das gesamte Item
        holder.itemView.setOnLongClickListener {
            triggerLongClick(holder.itemView)
            true
        }

        if (holder is UserViewHolder) {
            holder.llChatBubble.setOnClickListener { handleTap(holder.llChatBubble) }
            holder.llChatBubble.setOnLongClickListener {
                triggerLongClick(holder.llChatBubble)
                true
            }
            bindReplyQuote(holder.llReplyQuote, holder.tvReplySender, holder.tvReplyText, message)
            holder.tvStarBadge?.visibility = if (message.isStarred || (currentUserUid.isNotEmpty() && message.starredBy.contains(currentUserUid))) View.VISIBLE else View.GONE

            holder.tvMessage.text = message.text
            holder.tvMessage.visibility = if (message.text.trim().isEmpty()) View.GONE else View.VISIBLE

            if (message.audioUrl.isNotEmpty()) {
                holder.llAudioPlayer.visibility = View.VISIBLE
                setupAudioPlayer(holder, message)
            } else {
                holder.llAudioPlayer.visibility = View.GONE
            }

            Linkify.addLinks(holder.tvMessage, Linkify.WEB_URLS)
            holder.tvMessage.setLinkTextColor(Color.BLUE)

            bindMediaContainer(
                holder.itemView.context,
                holder.flImageContainer,
                holder.ivChatImage,
                holder.mvChatOverlay,
                holder.tvImageCount,
                holder.tvMediaBadge,
                message
            )
            bindUploadProgress(holder, message)
            bindReactions(holder.itemView.context, holder.llReactions, message)

            holder.tvTime.text = timeFormat.format(Date(message.timestamp))

            val context = holder.itemView.context
            if (context is DirectChatActivity || context is GroupChatActivity) {
                holder.ivStatus.visibility = if (message.isUploading) View.GONE else View.VISIBLE
                when (message.status) {
                    2 -> holder.ivStatus.setImageResource(R.drawable.ic_msg_read)
                    1 -> holder.ivStatus.setImageResource(R.drawable.ic_msg_delivered)
                    else -> holder.ivStatus.setImageResource(R.drawable.ic_tick)
                }
            } else {
                holder.ivStatus.visibility = View.GONE
            }
        } else if (holder is AiViewHolder) {
            holder.llAiContainer.setOnClickListener { handleTap(holder.llAiContainer) }
            holder.llAiContainer.setOnLongClickListener {
                triggerLongClick(holder.llAiContainer)
                true
            }
            bindReplyQuote(holder.llReplyQuote, holder.tvReplySender, holder.tvReplyText, message)
            holder.tvStarBadge?.visibility = if (message.isStarred || (currentUserUid.isNotEmpty() && message.starredBy.contains(currentUserUid))) View.VISIBLE else View.GONE

            holder.tvMessage.text = message.text
            holder.tvMessage.visibility = if (message.text.trim().isEmpty()) View.GONE else View.VISIBLE

            if (message.audioUrl.isNotEmpty()) {
                holder.llAudioPlayer.visibility = View.VISIBLE
                setupAudioPlayer(holder, message)
            } else {
                holder.llAudioPlayer.visibility = View.GONE
            }

            Linkify.addLinks(holder.tvMessage, Linkify.WEB_URLS)
            holder.tvMessage.setLinkTextColor(Color.BLUE)

            bindMediaContainer(
                holder.itemView.context,
                holder.flImageContainer,
                holder.ivChatImage,
                holder.mvChatOverlay,
                holder.tvImageCount,
                holder.tvMediaBadge,
                message
            )
            bindReactions(holder.itemView.context, holder.llReactions, message)
            
            val llOptions = holder.itemView.findViewById<LinearLayout>(R.id.llOptions)
            val nsvOptions = holder.itemView.findViewById<View>(R.id.nsvOptions)
            
            llOptions.removeAllViews()
            if (message.options.isNotEmpty()) {
                nsvOptions.visibility = View.VISIBLE
                for (option in message.options) {
                    val density = holder.itemView.context.resources.displayMetrics.density
                    
                    val btn = com.google.android.material.button.MaterialButton(holder.itemView.context).apply {
                        text = option
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            (40 * density).toInt()
                        ).apply { 
                            setMargins(0, 4, 0, 4)
                        }
                        isAllCaps = false
                        textSize = 14f
                        cornerRadius = (20 * density).toInt()
                        backgroundTintList = ColorStateList.valueOf(0xFF1A1A1A.toInt())
                        setTextColor(Color.WHITE)
                        strokeColor = ColorStateList.valueOf(0xFF333333.toInt())
                        strokeWidth = (1 * density).toInt()
                        insetTop = 0
                        insetBottom = 0
                        setPadding((16 * density).toInt(), 0, (16 * density).toInt(), 0)
                        setOnClickListener { onOptionClick(option) }
                    }
                    llOptions.addView(btn)
                }
            } else {
                nsvOptions.visibility = View.GONE
            }

            holder.tvTime.text = timeFormat.format(Date(message.timestamp))

            val isSystemSender = message.sender == "AI" || message.sender == "CrownBot"
            if (isGroupChat && !isSystemSender && (message.sender.isNotEmpty() || message.senderUid.isNotEmpty())) {
                val senderProfile = resolveSenderProfile(message)
                val displayName = senderProfile?.view_username?.takeIf { it.isNotBlank() }
                    ?: message.sender.ifBlank { "Mitglied" }
                val colorKey = message.senderUid.ifBlank { message.sender }

                holder.cvSenderAvatar?.visibility = View.VISIBLE
                holder.ivSenderAvatar?.let { iv ->
                    UserUIHelper.loadProfileAvatar(iv, senderProfile, 6)
                }

                holder.tvSender?.visibility = View.VISIBLE
                holder.tvSender?.text = displayName
                holder.tvSender?.setTextColor(resolveGroupSenderColor(colorKey))

                val openSenderProfile = View.OnClickListener { view ->
                    if (selectedMessageIds.isNotEmpty()) {
                        handleTap(view)
                    } else {
                        onSenderClick?.invoke(message, senderProfile)
                    }
                }
                holder.tvSender?.setOnClickListener(openSenderProfile)
                holder.cvSenderAvatar?.setOnClickListener(openSenderProfile)
                holder.ivSenderAvatar?.setOnClickListener(openSenderProfile)
            } else {
                holder.cvSenderAvatar?.visibility = View.GONE
                holder.cvSenderAvatar?.setOnClickListener(null)
                holder.ivSenderAvatar?.setOnClickListener(null)
                holder.tvSender?.setOnClickListener(null)
                val hasStaffSenderInfo = message.staffLastName.isNotBlank() || message.staffName.isNotBlank()
                val isTicketStaffReply = isTicketChat && (
                    hasStaffSenderInfo ||
                        (activeTicketAssignedTo.isNotBlank() && (
                            message.senderUid.equals("kundenservice", ignoreCase = true) ||
                                message.sender.equals("Kundenservice", ignoreCase = true)
                            ))
                    )
                if (isTicketStaffReply && !isSystemSender) {
                    val staffLast = message.staffLastName.trim()
                        .ifBlank { extractStaffLastName(message.staffName) }
                        .ifBlank { extractStaffLastName(activeTicketAssignedTo) }
                    if (staffLast.isNotBlank()) {
                        holder.tvSender?.visibility = View.VISIBLE
                        holder.tvSender?.text = staffLast
                        holder.tvSender?.setTextColor(resolveGroupSenderColor(staffLast))
                    } else {
                        holder.tvSender?.visibility = View.GONE
                    }
                } else if (message.sender.isNotEmpty() && !isSystemSender) {
                    val context = holder.itemView.context
                    if (context is DirectChatActivity) {
                        holder.tvSender?.visibility = View.GONE
                    } else {
                        holder.tvSender?.visibility = View.VISIBLE
                        holder.tvSender?.text = message.sender
                    }
                } else {
                    holder.tvSender?.visibility = View.GONE
                }
            }
        }
    }

    fun release() {
        try { mediaPlayer?.stop() } catch (_: Exception) {}
        try { mediaPlayer?.release() } catch (_: Exception) {}
        mediaPlayer = null
        isAudioPaused = false
        currentlyPlayingUrl = null
        playingHolder = null
    }

    override fun getItemCount() = messages.size

    private fun bindMediaContainer(
        context: android.content.Context,
        flContainer: View,
        ivImage: ImageView,
        mvOverlay: MediaOverlayView?,
        tvCount: TextView,
        tvBadge: TextView?,
        message: ChatMessage
    ) {
        val hasLocal = message.localMediaUri.isNotEmpty()
        val hasRemote = message.mediaUrls.isNotEmpty() || message.imageUris.isNotEmpty()
        if (!hasLocal && !hasRemote) {
            flContainer.visibility = View.GONE
            return
        }
        flContainer.visibility = View.VISIBLE
        val mediaCount = if (hasRemote) message.mediaUrls.size + message.imageUris.size else 1
        tvCount.text = mediaCount.toString()
        tvCount.visibility = if (mediaCount > 1) View.VISIBLE else View.GONE

        val sourceStr = message.mediaUrls.firstOrNull() ?: message.localMediaUri
        val isPdf = message.mediaMime == "application/pdf" || sourceStr.contains(".pdf", true)
        val isVideo = !isPdf && (message.mediaMime.startsWith("video/") ||
                sourceStr.contains(".mp4", true) || sourceStr.contains(".mov", true) || sourceStr.contains(".webm", true))

        val badgeParts = mutableListOf<String>()
        if (isPdf) badgeParts.add("📄 PDF")
        else if (isVideo) badgeParts.add("▶ Video")
        if (message.isHd) badgeParts.add("HD")
        if (badgeParts.isNotEmpty()) {
            tvBadge?.visibility = View.VISIBLE
            tvBadge?.text = badgeParts.joinToString(" • ")
        } else {
            tvBadge?.visibility = View.GONE
        }

        if (isPdf) {
            ivImage.setPadding(0, 0, 0, 0)
            ivImage.scaleType = ImageView.ScaleType.CENTER_CROP
            ivImage.setBackgroundColor(Color.WHITE)
            ivImage.setImageResource(R.drawable.ic_image_placeholder)
            loadPdfThumbnail(context, sourceStr, ivImage)
        } else if (sourceStr.isNotEmpty()) {
            ivImage.setBackgroundColor(Color.TRANSPARENT)
            ivImage.setPadding(0, 0, 0, 0)
            ivImage.scaleType = ImageView.ScaleType.CENTER_CROP
            val model: Any = if (sourceStr.startsWith("content://") || sourceStr.startsWith("file://")) {
                android.net.Uri.parse(sourceStr)
            } else sourceStr
            if (sourceStr.contains(".gif", true)) {
                Glide.with(context).asGif().load(model).centerCrop().into(ivImage)
            } else if (isVideo) {
                Glide.with(context).load(model).centerCrop()
                    .placeholder(R.drawable.ic_play_arrow)
                    .error(R.drawable.ic_play_arrow)
                    .into(ivImage)
            } else {
                Glide.with(context).load(model).centerCrop()
                    .error(R.drawable.ic_image_placeholder)
                    .into(ivImage)
            }
        }

        if (mvOverlay != null) {
            if (message.mediaOverlayJson.isNotEmpty()) {
                mvOverlay.visibility = View.VISIBLE
                mvOverlay.isEnabled = false
                mvOverlay.loadFromJson(message.mediaOverlayJson)
            } else {
                mvOverlay.visibility = View.GONE
            }
        }

        flContainer.setOnClickListener {
            if (selectedMessageIds.isNotEmpty() && onMessageTap != null) {
                onMessageTap?.invoke(message, flContainer)
                return@setOnClickListener
            }
            val urls = ArrayList(message.mediaUrls)
            if (urls.isEmpty() && message.localMediaUri.isNotEmpty()) {
                urls.add(message.localMediaUri)
            }
            val intent = Intent(context, ChatImageViewerActivity::class.java).apply {
                putParcelableArrayListExtra("imageUris", ArrayList(message.imageUris))
                putStringArrayListExtra("mediaUrls", urls)
                putExtra("mediaOverlayJson", message.mediaOverlayJson)
                putExtra("mediaMime", message.mediaMime)
            }
            context.startActivity(intent)
        }
    }

    private fun loadPdfThumbnail(context: android.content.Context, sourceStr: String, target: ImageView) {
        if (sourceStr.isBlank()) return
        target.tag = sourceStr
        pdfThumbCache.get(sourceStr)?.let { cached ->
            if (!cached.isRecycled) {
                target.setImageBitmap(cached)
                return
            }
        }
        CoroutineScope(Dispatchers.IO).launch {
            val bmp = try {
                val pfd: ParcelFileDescriptor? = if (sourceStr.startsWith("content://") || sourceStr.startsWith("file://")) {
                    context.contentResolver.openFileDescriptor(Uri.parse(sourceStr), "r")
                } else {
                    val cacheFile = File(context.cacheDir, "thumb_pdf_${sourceStr.hashCode()}.pdf")
                    if (!cacheFile.exists() || cacheFile.length() == 0L) {
                        URL(sourceStr).openStream().use { input ->
                            FileOutputStream(cacheFile).use { output -> input.copyTo(output) }
                        }
                    }
                    ParcelFileDescriptor.open(cacheFile, ParcelFileDescriptor.MODE_READ_ONLY)
                }
                pfd?.use { fd ->
                    PdfRenderer(fd).use { renderer ->
                        if (renderer.pageCount > 0) {
                            val page = renderer.openPage(0)
                            val w = 480
                            val h = (page.height.toFloat() / page.width.coerceAtLeast(1) * w).toInt().coerceAtLeast(1)
                            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            out.eraseColor(Color.WHITE)
                            page.render(out, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            page.close()
                            out
                        } else null
                    }
                }
            } catch (_: Exception) {
                null
            }
            if (bmp != null) {
                pdfThumbCache.put(sourceStr, bmp)
                withContext(Dispatchers.Main) {
                    if (target.tag == sourceStr) {
                        target.setImageBitmap(bmp)
                    }
                }
            }
        }
    }

    private fun bindUploadProgress(holder: UserViewHolder, message: ChatMessage) {
        if (message.isUploading) {
            holder.llUploadProgress.visibility = View.VISIBLE
            holder.pbUpload.progress = message.uploadProgress.coerceIn(0, 100)
            holder.tvUploadStatus.text = ChatMediaHelper.formatMbProgress(
                message.uploadBytesTransferred,
                message.uploadTotalBytes,
                message.uploadProgress
            )
        } else {
            holder.llUploadProgress.visibility = View.GONE
        }
    }

    private fun bindReplyQuote(llQuote: LinearLayout?, tvSender: TextView?, tvText: TextView?, message: ChatMessage) {
        if (llQuote == null) return
        if (message.replyToSender.isNotBlank() || message.replyToText.isNotBlank()) {
            llQuote.visibility = View.VISIBLE
            tvSender?.text = message.replyToSender.ifBlank { "Nachricht" }
            tvText?.text = message.replyToText.ifBlank { "Medien" }
        } else {
            llQuote.visibility = View.GONE
        }
    }

    private fun bindReactions(context: android.content.Context, llReactions: LinearLayout?, message: ChatMessage) {
        if (llReactions == null) return
        llReactions.removeAllViews()
        if (message.reactions.isEmpty()) {
            llReactions.visibility = View.GONE
            return
        }
        llReactions.visibility = View.VISIBLE
        val density = context.resources.displayMetrics.density
        val grouped = linkedMapOf<String, Int>()
        message.reactions.values.forEach { emoji ->
            if (emoji.isNotBlank()) grouped[emoji] = (grouped[emoji] ?: 0) + 1
        }
        val myReaction = if (currentUserUid.isNotEmpty()) message.reactions[currentUserUid] else null
        grouped.forEach { (emoji, count) ->
            val isMine = emoji == myReaction
            val pill = TextView(context).apply {
                text = when {
                    isMine && count > 1 -> "$emoji $count ✕"
                    isMine -> "$emoji ✕"
                    count > 1 -> "$emoji $count"
                    else -> emoji
                }
                textSize = 12f
                setTextColor(Color.WHITE)
                setPadding((8 * density).toInt(), (3 * density).toInt(), (8 * density).toInt(), (3 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (4 * density).toInt() }
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(if (isMine) Color.parseColor("#DC2626") else Color.parseColor("#374151"))
                    cornerRadius = 14f * density
                }
                setOnClickListener {
                    onReactionToggle?.invoke(message, emoji)
                }
            }
            llReactions.addView(pill)
        }
    }

    class UserViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvMessage: TextView = view.findViewById(R.id.tvChatMessage)
        val llReplyQuote: LinearLayout? = view.findViewById(R.id.llChatReplyQuote)
        val tvReplySender: TextView? = view.findViewById(R.id.tvChatReplySender)
        val tvReplyText: TextView? = view.findViewById(R.id.tvChatReplyText)
        val flImageContainer: View = view.findViewById(R.id.flChatImageContainer)
        val tvImageCount: TextView = view.findViewById(R.id.tvChatImageCount)
        val tvMediaBadge: TextView? = view.findViewById(R.id.tvChatMediaBadge)
        val ivChatImage: ImageView = view.findViewById(R.id.ivChatImage)
        val mvChatOverlay: MediaOverlayView? = view.findViewById(R.id.mvChatOverlay)
        val llChatBubble: LinearLayout = view.findViewById(R.id.llChatBubble)
        val tvTime: TextView = view.findViewById(R.id.tvChatTime)
        val tvStarBadge: TextView? = view.findViewById(R.id.tvChatStarBadge)
        val ivStatus: ImageView = view.findViewById(R.id.ivChatStatus)
        val llAudioPlayer: LinearLayout = view.findViewById(R.id.llAudioPlayer)
        val btnPlayAudio: ImageButton = view.findViewById(R.id.btnPlayAudio)
        val audioSeekBar: SeekBar = view.findViewById(R.id.audioSeekBar)
        val tvAudioDuration: TextView? = view.findViewById(R.id.tvAudioDuration)
        val llUploadProgress: LinearLayout = view.findViewById(R.id.llChatUploadProgress)
        val tvUploadStatus: TextView = view.findViewById(R.id.tvChatUploadStatus)
        val pbUpload: ProgressBar = view.findViewById(R.id.pbChatUpload)
        val llReactions: LinearLayout? = view.findViewById(R.id.llChatReactions)
    }

    class AiViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvMessage: TextView = view.findViewById(R.id.tvChatMessage)
        val llReplyQuote: LinearLayout? = view.findViewById(R.id.llChatReplyQuote)
        val tvReplySender: TextView? = view.findViewById(R.id.tvChatReplySender)
        val tvReplyText: TextView? = view.findViewById(R.id.tvChatReplyText)
        val flImageContainer: View = view.findViewById(R.id.flChatImageContainer)
        val tvImageCount: TextView = view.findViewById(R.id.tvChatImageCount)
        val tvMediaBadge: TextView? = view.findViewById(R.id.tvChatMediaBadge)
        val ivChatImage: ImageView = view.findViewById(R.id.ivChatImage)
        val mvChatOverlay: MediaOverlayView? = view.findViewById(R.id.mvChatOverlay)
        val llOptions: LinearLayout = view.findViewById(R.id.llOptions)
        val llAiContainer: LinearLayout = view.findViewById(R.id.llAiContainer)
        val tvTime: TextView = view.findViewById(R.id.tvChatTime)
        val tvStarBadge: TextView? = view.findViewById(R.id.tvChatStarBadge)
        val llAudioPlayer: LinearLayout = view.findViewById(R.id.llAudioPlayer)
        val btnPlayAudio: ImageButton = view.findViewById(R.id.btnPlayAudio)
        val audioSeekBar: SeekBar = view.findViewById(R.id.audioSeekBar)
        val tvAudioDuration: TextView? = view.findViewById(R.id.tvAudioDuration)
        val tvSender: TextView? = view.findViewById(R.id.tvChatSender)
        val cvSenderAvatar: View? = view.findViewById(R.id.cvChatSenderAvatar)
        val ivSenderAvatar: ImageView? = view.findViewById(R.id.ivChatSenderAvatar)
        val llReactions: LinearLayout? = view.findViewById(R.id.llChatReactions)
    }

    class SystemViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvBanner: TextView = view.findViewById(R.id.tvSystemMessageBanner)
    }

    private var isAudioPaused = false
    private val knownDurationsMs = mutableMapOf<String, Int>()

    private fun formatAudioMs(ms: Int): String {
        val sec = (ms / 1000).coerceAtLeast(0)
        return String.format(Locale.GERMANY, "%d:%02d", sec / 60, sec % 60)
    }

    private fun setupAudioPlayer(holder: RecyclerView.ViewHolder, message: ChatMessage) {
        val audioUrl = message.audioUrl
        val btnPlay = if (holder is UserViewHolder) holder.btnPlayAudio else (holder as AiViewHolder).btnPlayAudio
        val seekBar = if (holder is UserViewHolder) holder.audioSeekBar else (holder as AiViewHolder).audioSeekBar
        val tvDuration = if (holder is UserViewHolder) holder.tvAudioDuration else (holder as AiViewHolder).tvAudioDuration

        if (message.audioDurationMs > 0L && !knownDurationsMs.containsKey(audioUrl)) {
            knownDurationsMs[audioUrl] = message.audioDurationMs.toInt()
        }
        val knownDur = knownDurationsMs[audioUrl] ?: message.audioDurationMs.toInt()
        seekBar.tag = audioUrl

        val isCurrent = currentlyPlayingUrl == audioUrl && mediaPlayer != null
        if (isCurrent) {
            playingHolder = holder
            val total = (try { mediaPlayer?.duration ?: knownDur } catch (_: Exception) { knownDur }).coerceAtLeast(1)
            val pos = try { mediaPlayer?.currentPosition ?: 0 } catch (_: Exception) { 0 }
            seekBar.max = total
            seekBar.progress = pos.coerceIn(0, total)
            btnPlay.setImageResource(
                if (mediaPlayer?.isPlaying == true) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            )
            tvDuration?.text = "${formatAudioMs(pos)} / ${formatAudioMs(total)}"
        } else {
            btnPlay.setImageResource(android.R.drawable.ic_media_play)
            seekBar.max = knownDur.coerceAtLeast(100)
            seekBar.progress = 0
            tvDuration?.text = if (knownDur > 0) formatAudioMs(knownDur) else "0:00"
        }

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && currentlyPlayingUrl == audioUrl && mediaPlayer != null) {
                    val total = (try { mediaPlayer?.duration ?: knownDur } catch (_: Exception) { knownDur }).coerceAtLeast(1)
                    tvDuration?.text = "${formatAudioMs(progress)} / ${formatAudioMs(total)}"
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {
                if (currentlyPlayingUrl == audioUrl && mediaPlayer != null && sb != null) {
                    try { mediaPlayer?.seekTo(sb.progress) } catch (_: Exception) {}
                }
            }
        })

        btnPlay.setOnClickListener {
            if (currentlyPlayingUrl == audioUrl && mediaPlayer != null) {
                if (mediaPlayer?.isPlaying == true) {
                    try { mediaPlayer?.pause() } catch (_: Exception) {}
                    isAudioPaused = true
                    btnPlay.setImageResource(android.R.drawable.ic_media_play)
                } else if (isAudioPaused) {
                    try {
                        mediaPlayer?.start()
                        isAudioPaused = false
                        btnPlay.setImageResource(android.R.drawable.ic_media_pause)
                        updateSeekBar(seekBar, tvDuration, audioUrl)
                    } catch (_: Exception) {
                        playAudio(audioUrl, holder, btnPlay, seekBar, tvDuration)
                    }
                } else {
                    playAudio(audioUrl, holder, btnPlay, seekBar, tvDuration)
                }
            } else {
                playAudio(audioUrl, holder, btnPlay, seekBar, tvDuration)
            }
        }
    }

    private fun playAudio(
        url: String,
        holder: RecyclerView.ViewHolder,
        btnPlay: ImageButton,
        seekBar: SeekBar,
        tvDuration: TextView?
    ) {
        resetPlayingUI()

        try { mediaPlayer?.stop() } catch (_: Exception) {}
        try { mediaPlayer?.release() } catch (_: Exception) {}
        mediaPlayer = null
        isAudioPaused = false

        val context = holder.itemView.context
        try {
            mediaPlayer = MediaPlayer().apply {
                if (url.startsWith("file://") || url.startsWith("content://")) {
                    setDataSource(context, Uri.parse(url))
                } else {
                    setDataSource(url)
                }
                prepareAsync()
                setOnPreparedListener { mp ->
                    val dur = mp.duration.coerceAtLeast(1)
                    knownDurationsMs[url] = dur
                    mp.start()
                    isAudioPaused = false
                    currentlyPlayingUrl = url
                    playingHolder = holder
                    if (seekBar.tag == url) {
                        btnPlay.setImageResource(android.R.drawable.ic_media_pause)
                        seekBar.max = dur
                        seekBar.progress = 0
                        tvDuration?.text = "0:00 / ${formatAudioMs(dur)}"
                        updateSeekBar(seekBar, tvDuration, url)
                    }
                }
                setOnCompletionListener {
                    val dur = knownDurationsMs[url] ?: 0
                    isAudioPaused = false
                    currentlyPlayingUrl = null
                    playingHolder = null
                    if (seekBar.tag == url) {
                        btnPlay.setImageResource(android.R.drawable.ic_media_play)
                        seekBar.progress = 0
                        tvDuration?.text = if (dur > 0) formatAudioMs(dur) else "0:00"
                    }
                }
                setOnErrorListener { _, _, _ ->
                    isAudioPaused = false
                    currentlyPlayingUrl = null
                    playingHolder = null
                    if (seekBar.tag == url) {
                        btnPlay.setImageResource(android.R.drawable.ic_media_play)
                    }
                    android.widget.Toast.makeText(context, "Sprachnachricht konnte nicht abgespielt werden", android.widget.Toast.LENGTH_SHORT).show()
                    true
                }
            }
        } catch (_: Exception) {
            isAudioPaused = false
            currentlyPlayingUrl = null
            playingHolder = null
            btnPlay.setImageResource(android.R.drawable.ic_media_play)
            android.widget.Toast.makeText(context, "Sprachnachricht konnte nicht geladen werden", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private fun resetPlayingUI() {
        val prevUrl = currentlyPlayingUrl
        playingHolder?.let { holder ->
            val btn = if (holder is UserViewHolder) holder.btnPlayAudio else (holder as AiViewHolder).btnPlayAudio
            val sb = if (holder is UserViewHolder) holder.audioSeekBar else (holder as AiViewHolder).audioSeekBar
            val tv = if (holder is UserViewHolder) holder.tvAudioDuration else (holder as AiViewHolder).tvAudioDuration
            btn.setImageResource(android.R.drawable.ic_media_play)
            sb.progress = 0
            val dur = prevUrl?.let { knownDurationsMs[it] } ?: 0
            tv?.text = if (dur > 0) formatAudioMs(dur) else "0:00"
        }
    }

    private fun updateSeekBar(seekBar: SeekBar, tvDuration: TextView?, url: String) {
        val mp = mediaPlayer ?: return
        if (currentlyPlayingUrl == url && mp.isPlaying && seekBar.tag == url) {
            val pos = try { mp.currentPosition } catch (_: Exception) { 0 }
            val dur = (try { mp.duration } catch (_: Exception) { knownDurationsMs[url] ?: 0 }).coerceAtLeast(1)
            seekBar.max = dur
            seekBar.progress = pos.coerceIn(0, dur)
            tvDuration?.text = "${formatAudioMs(pos)} / ${formatAudioMs(dur)}"
            seekBar.postDelayed({ updateSeekBar(seekBar, tvDuration, url) }, 100)
        }
    }
}