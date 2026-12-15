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

import android.widget.SeekBar
import com.bumptech.glide.Glide
import android.media.MediaPlayer

class ChatAdapter(
    private val messages: List<ChatMessage>,
    private val onOptionClick: (String) -> Unit,
    private val onLongClick: (ChatMessage) -> Unit,
    var currentUsername: String = "",
    var currentUserUid: String = ""
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val VIEW_TYPE_USER = 1
    private val VIEW_TYPE_AI = 2
    
    override fun getItemViewType(position: Int): Int {
        val msg = messages[position]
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

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return if (viewType == VIEW_TYPE_USER) {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_chat_user, parent, false)
            UserViewHolder(view)
        } else {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_chat_ai, parent, false)
            AiViewHolder(view)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val message = messages[position]
        val prevMessage = if (position > 0) messages[position - 1] else null
        
        // Long Click auf das gesamte Item
        holder.itemView.setOnLongClickListener {
            onLongClick(message)
            true
        }

        val dateSeparator = holder.itemView.findViewById<TextView>(R.id.tvDateSeparator)
        if (message.isNewDay(prevMessage)) {
            dateSeparator.visibility = View.VISIBLE
            dateSeparator.text = dateFormat.format(Date(message.timestamp))
        } else {
            dateSeparator.visibility = View.GONE
        }

        if (holder is UserViewHolder) {
            holder.llChatBubble.setOnLongClickListener {
                onLongClick(message)
                true
            }
            
            holder.tvMessage.text = message.text
            holder.tvMessage.visibility = if (message.text.trim().isEmpty() || message.mediaUrls.isNotEmpty()) View.GONE else View.VISIBLE
            
            if (message.audioUrl.isNotEmpty()) {
                holder.llAudioPlayer.visibility = View.VISIBLE
                setupAudioPlayer(holder, message.audioUrl)
            } else {
                holder.llAudioPlayer.visibility = View.GONE
            }
            
            Linkify.addLinks(holder.tvMessage, Linkify.WEB_URLS)
            holder.tvMessage.setLinkTextColor(Color.BLUE)
            
            if (message.mediaUrls.isNotEmpty() || message.imageUris.isNotEmpty()) {
                holder.flImageContainer.visibility = View.VISIBLE
                val mediaCount = message.mediaUrls.size + message.imageUris.size
                holder.tvImageCount.text = mediaCount.toString()
                holder.tvImageCount.visibility = if (mediaCount > 1) View.VISIBLE else View.GONE
                val previewUrl = message.mediaUrls.firstOrNull()
                if (!previewUrl.isNullOrEmpty() && !previewUrl.contains(".pdf", true)) {
                    holder.ivChatImage.setPadding(0, 0, 0, 0)
                    holder.ivChatImage.scaleType = ImageView.ScaleType.CENTER_CROP
                    if (previewUrl.contains(".gif", true)) {
                        Glide.with(holder.itemView.context).asGif().load(previewUrl)
                            .centerCrop().into(holder.ivChatImage)
                    } else {
                        Glide.with(holder.itemView.context).load(previewUrl)
                            .centerCrop().into(holder.ivChatImage)
                    }
                }
                
                // Klick auf das Kisten-Icon öffnet den Viewer
                holder.flImageContainer.setOnClickListener {
                    val context = holder.itemView.context
                    val intent = Intent(context, ChatImageViewerActivity::class.java).apply {
                        putParcelableArrayListExtra("imageUris", ArrayList(message.imageUris))
                        putStringArrayListExtra("mediaUrls", ArrayList(message.mediaUrls))
                    }
                    context.startActivity(intent)
                }
            } else {
                holder.flImageContainer.visibility = View.GONE
            }

            holder.tvTime.text = timeFormat.format(Date(message.timestamp))
            
            val context = holder.itemView.context
            if (context is DirectChatActivity) {
                holder.ivStatus.visibility = View.VISIBLE
                when (message.status) {
                    2 -> { // Gelesen (Blauer Doppelhaken)
                        holder.ivStatus.setImageResource(R.drawable.ic_msg_read)
                    }
                    1 -> { // Zugestellt (Grauer Doppelhaken)
                        holder.ivStatus.setImageResource(R.drawable.ic_msg_delivered)
                    }
                    else -> { // Gesendet (Status 0 - ein Haken)
                        holder.ivStatus.setImageResource(R.drawable.ic_tick)
                    }
                }
            } else if (context is GroupChatActivity) {
                // In Gruppen zeigen wir den Status basierend auf den drei Stufen
                holder.ivStatus.visibility = View.VISIBLE
                when (message.status) {
                    2 -> holder.ivStatus.setImageResource(R.drawable.ic_msg_read)
                    1 -> holder.ivStatus.setImageResource(R.drawable.ic_msg_delivered)
                    else -> holder.ivStatus.setImageResource(R.drawable.ic_tick)
                }
            } else {
                holder.ivStatus.visibility = View.GONE
            }
        } else if (holder is AiViewHolder) {
            holder.llAiContainer.setOnLongClickListener {
                onLongClick(message)
                true
            }

            holder.tvMessage.text = message.text
            holder.tvMessage.visibility = if (message.text.trim().isEmpty() || message.mediaUrls.isNotEmpty()) View.GONE else View.VISIBLE
            
            if (message.audioUrl.isNotEmpty()) {
                holder.llAudioPlayer.visibility = View.VISIBLE
                setupAudioPlayer(holder, message.audioUrl)
            } else {
                holder.llAudioPlayer.visibility = View.GONE
            }
            
            Linkify.addLinks(holder.tvMessage, Linkify.WEB_URLS)
            holder.tvMessage.setLinkTextColor(Color.BLUE)

            if (message.mediaUrls.isNotEmpty() || message.imageUris.isNotEmpty()) {
                holder.flImageContainer.visibility = View.VISIBLE
                val mediaCount = message.mediaUrls.size + message.imageUris.size
                holder.tvImageCount.text = mediaCount.toString()
                holder.tvImageCount.visibility = if (mediaCount > 1) View.VISIBLE else View.GONE
                val previewUrl = message.mediaUrls.firstOrNull()
                if (!previewUrl.isNullOrEmpty() && !previewUrl.contains(".pdf", true)) {
                    holder.ivChatImage.setPadding(0, 0, 0, 0)
                    holder.ivChatImage.scaleType = ImageView.ScaleType.CENTER_CROP
                    if (previewUrl.contains(".gif", true)) {
                        Glide.with(holder.itemView.context).asGif().load(previewUrl)
                            .centerCrop().into(holder.ivChatImage)
                    } else {
                        Glide.with(holder.itemView.context).load(previewUrl)
                            .centerCrop().into(holder.ivChatImage)
                    }
                }
                holder.flImageContainer.setOnClickListener {
                    val context = holder.itemView.context
                    val intent = Intent(context, ChatImageViewerActivity::class.java).apply {
                        putParcelableArrayListExtra("imageUris", ArrayList(message.imageUris))
                        putStringArrayListExtra("mediaUrls", ArrayList(message.mediaUrls))
                    }
                    context.startActivity(intent)
                }
            } else {
                holder.flImageContainer.visibility = View.GONE
            }
            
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
            
            if (message.sender.isNotEmpty() && message.sender != "AI" && message.sender != "CrownBot") {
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

    fun release() {
        mediaPlayer?.stop()
        mediaPlayer?.release()
        mediaPlayer = null
        currentlyPlayingUrl = null
        playingHolder = null
    }

    override fun getItemCount() = messages.size

    class UserViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvMessage: TextView = view.findViewById(R.id.tvChatMessage)
        val flImageContainer: View = view.findViewById(R.id.flChatImageContainer)
        val tvImageCount: TextView = view.findViewById(R.id.tvChatImageCount)
        val ivChatImage: ImageView = view.findViewById(R.id.ivChatImage)
        val llChatBubble: LinearLayout = view.findViewById(R.id.llChatBubble)
        val tvTime: TextView = view.findViewById(R.id.tvChatTime)
        val ivStatus: ImageView = view.findViewById(R.id.ivChatStatus)
        val llAudioPlayer: LinearLayout = view.findViewById(R.id.llAudioPlayer)
        val btnPlayAudio: ImageButton = view.findViewById(R.id.btnPlayAudio)
        val audioSeekBar: SeekBar = view.findViewById(R.id.audioSeekBar)
    }

    class AiViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvMessage: TextView = view.findViewById(R.id.tvChatMessage)
        val flImageContainer: View = view.findViewById(R.id.flChatImageContainer)
        val tvImageCount: TextView = view.findViewById(R.id.tvChatImageCount)
        val ivChatImage: ImageView = view.findViewById(R.id.ivChatImage)
        val llOptions: LinearLayout = view.findViewById(R.id.llOptions)
        val llAiContainer: LinearLayout = view.findViewById(R.id.llAiContainer)
        val tvTime: TextView = view.findViewById(R.id.tvChatTime)
        val llAudioPlayer: LinearLayout = view.findViewById(R.id.llAudioPlayer)
        val btnPlayAudio: ImageButton = view.findViewById(R.id.btnPlayAudio)
        val audioSeekBar: SeekBar = view.findViewById(R.id.audioSeekBar)
        val tvSender: TextView? = view.findViewById(R.id.tvChatSender)
    }

    private fun setupAudioPlayer(holder: RecyclerView.ViewHolder, audioUrl: String) {
        val btnPlay = if (holder is UserViewHolder) holder.btnPlayAudio else (holder as AiViewHolder).btnPlayAudio
        val seekBar = if (holder is UserViewHolder) holder.audioSeekBar else (holder as AiViewHolder).audioSeekBar

        btnPlay.setOnClickListener {
            if (currentlyPlayingUrl == audioUrl && mediaPlayer?.isPlaying == true) {
                mediaPlayer?.pause()
                btnPlay.setImageResource(android.R.drawable.ic_media_play)
            } else {
                playAudio(audioUrl, holder, btnPlay, seekBar)
            }
        }
    }

    private fun playAudio(url: String, holder: RecyclerView.ViewHolder, btnPlay: ImageButton, seekBar: SeekBar) {
        resetPlayingUI()

        mediaPlayer?.stop()
        mediaPlayer?.release()
        
        mediaPlayer = MediaPlayer().apply {
            setDataSource(url)
            prepareAsync()
            setOnPreparedListener {
                start()
                btnPlay.setImageResource(android.R.drawable.ic_media_pause)
                currentlyPlayingUrl = url
                playingHolder = holder
                seekBar.max = duration
                updateSeekBar(seekBar, url)
            }
            setOnCompletionListener {
                btnPlay.setImageResource(android.R.drawable.ic_media_play)
                currentlyPlayingUrl = null
                playingHolder = null
                seekBar.progress = 0
            }
            setOnErrorListener { _, _, _ ->
                btnPlay.setImageResource(android.R.drawable.ic_media_play)
                currentlyPlayingUrl = null
                playingHolder = null
                false
            }
        }
    }

    private fun resetPlayingUI() {
        playingHolder?.let { holder ->
            val btn = if (holder is UserViewHolder) holder.btnPlayAudio else (holder as AiViewHolder).btnPlayAudio
            val sb = if (holder is UserViewHolder) holder.audioSeekBar else (holder as AiViewHolder).audioSeekBar
            btn.setImageResource(android.R.drawable.ic_media_play)
            sb.progress = 0
        }
    }

    private fun updateSeekBar(seekBar: SeekBar, url: String) {
        if (currentlyPlayingUrl == url && mediaPlayer?.isPlaying == true) {
            seekBar.progress = mediaPlayer?.currentPosition ?: 0
            seekBar.postDelayed({ updateSeekBar(seekBar, url) }, 100)
        }
    }
}