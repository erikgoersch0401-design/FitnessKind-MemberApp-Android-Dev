package com.example.fitnesskindv6

import android.Manifest
import android.content.pm.PackageManager
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FieldValue
import java.io.File

/**
 * Shared WhatsApp-style selection action bar (Reply, Star, Copy, Delete, Forward),
 * long-press reaction banner, and Mic<->Send voice recorder controller
 * used by both DirectChatActivity and GroupChatActivity.
 */
class ChatInteractionController(
    private val activity: AppCompatActivity,
    private val adapter: ChatAdapter,
    private val messages: List<ChatMessage>,
    private val etMessage: EditText,
    private val btnSendOrMic: ImageButton,
    private val micPermissionLauncher: ActivityResultLauncher<String>,
    private val getMyUid: () -> String,
    private val getMyUsername: () -> String,
    private val getMessagesCollection: () -> CollectionReference?,
    private val onSendText: () -> Unit,
    private val onReaction: (ChatMessage, String) -> Unit,
    private val onAudioRecorded: (File, Long) -> Unit
) {
    private val layoutSelectionBar: View = activity.findViewById(R.id.layoutSelectionBar)
    private val tvSelCount: TextView = activity.findViewById(R.id.tvSelCount)
    private val btnSelClose: ImageButton = activity.findViewById(R.id.btnSelClose)
    private val btnSelReply: ImageButton = activity.findViewById(R.id.btnSelReply)
    private val btnSelStar: ImageButton = activity.findViewById(R.id.btnSelStar)
    private val btnSelCopy: ImageButton = activity.findViewById(R.id.btnSelCopy)
    private val btnSelDelete: ImageButton = activity.findViewById(R.id.btnSelDelete)
    private val btnSelForward: ImageButton = activity.findViewById(R.id.btnSelForward)

    private val layoutReplyPreview: View = activity.findViewById(R.id.layoutReplyPreview)
    private val tvReplySender: TextView = activity.findViewById(R.id.tvReplyPreviewSender)
    private val tvReplyText: TextView = activity.findViewById(R.id.tvReplyPreviewText)
    private val btnCancelReply: View = activity.findViewById(R.id.btnCancelReply)

    private val layoutInput: View = activity.findViewById(R.id.layoutInput)
    private val layoutVoiceRecorder: View = activity.findViewById(R.id.layoutVoiceRecorder)
    private val voiceWaveformView: VoiceWaveformView = activity.findViewById(R.id.voiceWaveformView)
    private val tvVoiceDuration: TextView = activity.findViewById(R.id.tvVoiceDuration)
    private val tvVoiceHint: TextView = activity.findViewById(R.id.tvVoiceHint)
    private val btnVoiceTrash: View = activity.findViewById(R.id.btnVoiceTrash)
    private val btnVoiceSendLocked: View = activity.findViewById(R.id.btnVoiceSendLocked)

    var replyTarget: ChatMessage? = null
        private set

    private var activeReactionPopup: PopupWindow? = null

    val voiceRecorder = ChatMediaHelper.VoiceRecorderController(
        context = activity,
        inputRow = layoutInput,
        recorderBar = layoutVoiceRecorder,
        waveformView = voiceWaveformView,
        tvDuration = tvVoiceDuration,
        tvHint = tvVoiceHint,
        btnTrash = btnVoiceTrash,
        btnSendLocked = btnVoiceSendLocked,
        hasRecordPermission = {
            ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        },
        requestRecordPermission = {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        },
        onAudioRecorded = onAudioRecorded
    )

    fun attach() {
        // 1. Selection & WhatsApp Reaction Banner
        adapter.onBubbleLongClick = { msg, anchor ->
            if (msg.id.isNotEmpty() && !msg.isUploading && !msg.isSystemMessage && !msg.senderUid.equals("system", ignoreCase = true)) {
                if (adapter.selectedMessageIds.contains(msg.id)) {
                    adapter.selectedMessageIds.remove(msg.id)
                } else {
                    adapter.selectedMessageIds.add(msg.id)
                }
                adapter.notifyDataSetChanged()
                updateSelectionBarUi()

                if (adapter.selectedMessageIds.size == 1 && adapter.selectedMessageIds.contains(msg.id)) {
                    activeReactionPopup?.dismiss()
                    val mine = msg.reactions[getMyUid()]
                    activeReactionPopup = ChatMediaHelper.showReactionPicker(activity, anchor, mine) { emoji ->
                        onReaction(msg, emoji)
                        clearSelection()
                    }
                } else {
                    activeReactionPopup?.dismiss()
                }
            }
        }

        adapter.onMessageTap = { msg, _ ->
            if (adapter.selectedMessageIds.isNotEmpty() && msg.id.isNotEmpty()) {
                activeReactionPopup?.dismiss()
                if (adapter.selectedMessageIds.contains(msg.id)) {
                    adapter.selectedMessageIds.remove(msg.id)
                } else {
                    adapter.selectedMessageIds.add(msg.id)
                }
                adapter.notifyDataSetChanged()
                updateSelectionBarUi()
                true
            } else {
                false
            }
        }

        adapter.onReactionToggle = { msg, emoji ->
            if (msg.id.isNotEmpty() && !msg.isUploading) {
                onReaction(msg, emoji)
            }
        }

        btnSelClose.setOnClickListener { clearSelection() }

        btnSelReply.setOnClickListener {
            val selected = getSelectedMessages()
            if (selected.size == 1) {
                setReplyTarget(selected.first())
                clearSelection()
            }
        }

        btnSelStar.setOnClickListener {
            val selected = getSelectedMessages()
            val col = getMessagesCollection() ?: return@setOnClickListener
            val uid = getMyUid()
            for (m in selected) {
                val currentlyStarred = m.isStarred || (uid.isNotEmpty() && m.starredBy.contains(uid))
                val updates = mutableMapOf<String, Any>("isStarred" to !currentlyStarred)
                if (uid.isNotEmpty()) {
                    updates["starredBy"] = if (currentlyStarred) FieldValue.arrayRemove(uid) else FieldValue.arrayUnion(uid)
                }
                col.document(m.id).update(updates)
            }
            Toast.makeText(activity, "Markierung aktualisiert", Toast.LENGTH_SHORT).show()
            clearSelection()
        }

        btnSelCopy.setOnClickListener {
            val txt = getSelectedMessages().mapNotNull { it.text.trim().takeIf { t -> t.isNotEmpty() } }.joinToString("\n")
            if (txt.isNotEmpty()) {
                ChatMediaHelper.copyToClipboard(activity, txt)
            }
            clearSelection()
        }

        btnSelDelete.setOnClickListener {
            val selected = getSelectedMessages()
            val col = getMessagesCollection() ?: return@setOnClickListener
            if (selected.isEmpty()) return@setOnClickListener
            AlertDialog.Builder(activity)
                .setTitle("Nachricht löschen?")
                .setMessage("${selected.size} ausgewählte Nachricht(en) wirklich löschen?")
                .setPositiveButton("Löschen") { _, _ ->
                    for (m in selected) {
                        col.document(m.id).delete()
                    }
                    clearSelection()
                }
                .setNegativeButton("Abbrechen", null)
                .show()
        }

        btnSelForward.setOnClickListener {
            val selected = getSelectedMessages()
            ChatMediaHelper.showForwardDialog(activity, getMyUid(), getMyUsername(), selected) {
                clearSelection()
            }
        }

        btnCancelReply.setOnClickListener { clearReplyTarget() }

        // 2. Mic <-> Send Button Switcher & Live Voice Recorder
        updateActionButtonIcon()
        etMessage.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                updateActionButtonIcon()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        btnSendOrMic.setOnClickListener {
            if (!etMessage.text.isNullOrBlank()) {
                onSendText()
            } else {
                // Accessibility/Keyboard-Klick startet ebenfalls direkt im eingerasteten Modus
                voiceRecorder.startLockedRecording()
            }
        }
        voiceRecorder.attachToMicButton(btnSendOrMic) { etMessage.text.isNullOrBlank() }
    }

    private fun updateActionButtonIcon() {
        val hasText = !etMessage.text.isNullOrBlank()
        btnSendOrMic.setImageResource(if (hasText) R.drawable.ic_send else R.drawable.ic_mic_white)
        btnSendOrMic.contentDescription = if (hasText) "Nachricht senden" else "Sprachnachricht aufnehmen"
    }

    private fun getSelectedMessages(): List<ChatMessage> {
        return messages.filter { it.id.isNotEmpty() && adapter.selectedMessageIds.contains(it.id) }
    }

    private fun updateSelectionBarUi() {
        val selected = getSelectedMessages()
        if (selected.isEmpty()) {
            layoutSelectionBar.visibility = View.GONE
            return
        }
        layoutSelectionBar.visibility = View.VISIBLE
        tvSelCount.text = selected.size.toString()
        btnSelReply.visibility = if (selected.size == 1) View.VISIBLE else View.GONE
        val hasAnyText = selected.any { it.text.trim().isNotEmpty() }
        btnSelCopy.visibility = if (hasAnyText) View.VISIBLE else View.GONE
    }

    fun clearSelection() {
        activeReactionPopup?.dismiss()
        adapter.selectedMessageIds.clear()
        adapter.notifyDataSetChanged()
        layoutSelectionBar.visibility = View.GONE
    }

    fun setReplyTarget(msg: ChatMessage) {
        replyTarget = msg
        layoutReplyPreview.visibility = View.VISIBLE
        tvReplySender.text = msg.sender.ifBlank { "Nachricht" }
        tvReplyText.text = msg.text.ifBlank {
            when {
                msg.audioUrl.isNotEmpty() -> "🎤 Sprachnachricht"
                msg.mediaUrls.isNotEmpty() -> "📎 Medien"
                else -> "Nachricht"
            }
        }
    }

    fun clearReplyTarget() {
        replyTarget = null
        layoutReplyPreview.visibility = View.GONE
    }
}
