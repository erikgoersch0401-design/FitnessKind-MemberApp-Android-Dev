package com.example.fitnesskindv6

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.firebase.Firebase
import com.google.firebase.storage.storage
import java.util.UUID
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class DirectChatActivity : AppCompatActivity() {

    private val db = Firebase.firestore
    private val localDb by lazy { AppDatabase.getDatabase(this) }
    
    private lateinit var targetUser: UserProfile
    private var myUsername: String = ""
    private var myUid: String = ""
    private var myDisplayName: String = ""
    private var myAvatarUrl: String = ""
    private var chatId: String = ""
    private var myKey: String = ""
    private var targetKey: String = ""

    private fun getSafeKey(uid: String, username: String): String {
        return uid.ifEmpty { username.lowercase().trim() }
    }

    private lateinit var rvMessages: RecyclerView
    private lateinit var etMessage: EditText
    private lateinit var btnSend: ImageButton
    private lateinit var btnMedia: ImageButton
    private lateinit var tvTitle: TextView
    private lateinit var ivAvatar: ImageView
    private lateinit var btnBack: ImageButton
    private lateinit var btnOptions: ImageButton

    private val messages = mutableListOf<ChatMessage>()
    private val pendingUploads = mutableListOf<ChatMessage>()
    private lateinit var adapter: ChatAdapter
    private lateinit var interactionController: ChatInteractionController

    private val categoryPhotoObserver: () -> Unit = {
        if (!isFinishing && !isDestroyed && ::targetUser.isInitialized && ::ivAvatar.isInitialized) {
            UserUIHelper.loadProfileAvatar(ivAvatar, targetUser, 8)
        }
    }

    private val micPermissionLauncher: androidx.activity.result.ActivityResultLauncher<String> =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) {
            val permanentlyDenied = !androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(
                this,
                android.Manifest.permission.RECORD_AUDIO
            )
            ChatMediaHelper.showMicPermissionDeniedDialog(this, permanentlyDenied) {
                micPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
            }
        } else {
            Toast.makeText(this, "Mikrofon freigegeben – tippen oder gedrückt halten zum Aufnehmen", Toast.LENGTH_SHORT).show()
        }
    }

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val imageUri: Uri? = result.data?.data ?: result.data?.getStringExtra("MEDIA_URI")?.let { Uri.parse(it) }
            imageUri?.let { uri ->
                val intent = Intent(this, MediaPreviewActivity::class.java).apply {
                    putExtra("MEDIA_URI", uri.toString())
                    putExtra("RECIPIENT_NAME", targetUser.view_username)
                }
                previewLauncher.launch(intent)
            }
        }
    }

    private val previewLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uriStr = result.data?.getStringExtra("MEDIA_URI") ?: return@registerForActivityResult
            val caption = result.data?.getStringExtra("CAPTION") ?: ""
            val isHd = result.data?.getBooleanExtra("IS_HD", false) ?: false
            val preferredMime = result.data?.getStringExtra("MEDIA_MIME") ?: ""
            val overlayJson = result.data?.getStringExtra("MEDIA_OVERLAY_JSON") ?: ""
            uploadImageMessage(Uri.parse(uriStr), caption, isHd, preferredMime, overlayJson)
        }
    }

    private var isServiceChat = false
    private lateinit var btnHistory: ImageButton

    private var typingHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var typingRunnable: Runnable? = null
    private var isCurrentlyTyping = false
    private var isRemoteTyping = false
    private var statusListener: com.google.firebase.firestore.ListenerRegistration? = null

    private lateinit var tvStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_direct_chat)

        targetUser = try {
            intent.getSerializableExtra("TARGET_USER") as? UserProfile ?: return finish()
        } catch (e: Exception) {
            return finish()
        }
        isServiceChat = targetUser.save_username.equals("FitnessKing", ignoreCase = true)

        tvTitle = findViewById(R.id.tvChatTitle)
        ivAvatar = findViewById(R.id.ivChatAvatar)
        rvMessages = findViewById(R.id.rvDirectChat)
        etMessage = findViewById(R.id.etChatMessage)
        btnSend = findViewById(R.id.btnSendMessage)
        btnMedia = findViewById(R.id.btnMedia)
        btnBack = findViewById(R.id.btnBack)
        btnOptions = findViewById(R.id.btnChatOptions)
        btnHistory = findViewById(R.id.btnHistory)
        tvStatus = findViewById(R.id.tvUserStatus)

        tvTitle.text = targetUser.view_username
        
        // Verified badge for Admin or verified users
        findViewById<ImageView>(R.id.ivHeaderVerified).visibility = 
            if (targetUser.isVerified) View.VISIBLE else View.GONE

        if (isServiceChat) {
            btnHistory.visibility = View.GONE
        }

        UserUIHelper.addCategoryPhotoObserver(categoryPhotoObserver)
        UserUIHelper.loadProfileAvatar(ivAvatar, targetUser, 8)

        ivAvatar.setOnClickListener {
            MenuHelper.showOtherUserProfile(this, targetUser, this)
        }

        btnBack.setOnClickListener { finish() }
        
        btnOptions.setOnClickListener {
            MenuHelper.showOtherUserOptionsMenu(this, targetUser, this)
        }

        adapter = ChatAdapter(messages, { option ->
            etMessage.setText(option)
            sendMessage()
        }, { /* Handled via ChatInteractionController */ })

        interactionController = ChatInteractionController(
            activity = this,
            adapter = adapter,
            messages = messages,
            etMessage = etMessage,
            btnSendOrMic = btnSend,
            micPermissionLauncher = micPermissionLauncher,
            getMyUid = { myKey },
            getMyUsername = { myUsername },
            getMessagesCollection = {
                if (isServiceChat) db.collection("service_requests").document(myUid).collection("messages")
                else if (chatId.isNotEmpty()) db.collection("direct_chats").document(chatId).collection("messages")
                else null
            },
            onSendText = { sendMessage() },
            onReaction = { msg, emoji -> toggleMessageReaction(msg, emoji) },
            onAudioRecorded = { file, durationMs -> uploadAudioMessage(file, durationMs) }
        )
        interactionController.attach()
        
        rvMessages.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        rvMessages.adapter = adapter

        lifecycleScope.launch {
            try {
                val currentUser = localDb.userDao().getCurrentUser()
                myUsername = currentUser?.save_username ?: ""
                myUid = currentUser?.uid ?: ""
                myDisplayName = currentUser?.view_username ?: myUsername
                myAvatarUrl = currentUser?.profileImageUri ?: "default"
                myKey = myUid // UID ist jetzt der primäre Schlüssel
                targetKey = targetUser.uid
                
                adapter.currentUsername = myUsername
                adapter.currentUserUid = myKey
                
                setupTypingListener()
                
                // Real-time online status, typing status, and live profile avatar sync
                val targetDocId = targetUser.uid // Nutze die UID als Dokument-ID
                if (targetDocId.isBlank()) {
                    Log.e("DirectChatActivity", "Target UID is blank")
                    tvStatus.visibility = View.GONE
                } else {
                    statusListener = db.collection("users").document(targetDocId)
                        .addSnapshotListener { doc, error ->
                            if (error != null || doc == null || !doc.exists()) {
                                tvStatus.visibility = View.GONE
                                return@addSnapshotListener
                            }

                            UserUIHelper.parseUserProfileDoc(doc)?.let { updated ->
                                targetUser = updated
                                targetKey = updated.uid
                                tvTitle.text = updated.view_username
                                findViewById<ImageView>(R.id.ivHeaderVerified).visibility =
                                    if (updated.isVerified) View.VISIBLE else View.GONE
                                UserUIHelper.loadProfileAvatar(ivAvatar, updated, 8)
                            }
                            
                            val isOnline = doc.getBoolean("isOnline") ?: false
                            val typingTo = doc.getString("isTyping")
                            val showStatusSetting = doc.getBoolean("showStatus") ?: false

                            // Check friendship status via UID-based docId
                            val sortedUids = listOf(myUid, targetUser.uid).sorted()
                            val friendshipDocId = "${sortedUids[0]}_${sortedUids[1]}"
                            
                            db.collection("friendships").document(friendshipDocId).get()
                                .addOnSuccessListener { fDoc ->
                                    val isFriend = fDoc.exists() && fDoc.getString("status") == "accepted"
                                    val isKundenservice = targetUser.uid == "kundenservice"

                                    // 1. Update Input UI based on friendship status (Kundenservice & Service Chat immer offen)
                                    if (!isServiceChat && !isKundenservice) {
                                        if (isFriend) {
                                            findViewById<View>(R.id.layoutInput).visibility = View.VISIBLE
                                            findViewById<View>(R.id.tvPrivacyNote).visibility = View.GONE
                                        } else {
                                            findViewById<View>(R.id.layoutInput).visibility = View.GONE
                                            findViewById<View>(R.id.tvPrivacyNote).visibility = View.VISIBLE
                                        }
                                    } else {
                                        findViewById<View>(R.id.layoutInput).visibility = View.VISIBLE
                                        findViewById<View>(R.id.tvPrivacyNote).visibility = View.GONE
                                    }

                                    // Typing indicator ALWAYS has priority and ignores privacy/friendship for UX
                                    if (typingTo != null && typingTo == myUid) {
                                        tvStatus.visibility = View.VISIBLE
                                        if (!isRemoteTyping) {
                                            isRemoteTyping = true
                                            startTypingAnimation(tvStatus)
                                        }
                                    } else {
                                        if (isRemoteTyping) {
                                            isRemoteTyping = false
                                            stopTypingAnimation()
                                        }
                                        
                                        // Online status only if permitted by user settings AND they are friends
                                        if (showStatusSetting && isFriend && isOnline) {
                                            tvStatus.visibility = View.VISIBLE
                                            tvStatus.text = "Online"
                                            tvStatus.setTextColor(android.graphics.Color.parseColor("#4CAF50"))
                                        } else {
                                            // If status is hidden, not friends, or user is offline, show Offline
                                            tvStatus.visibility = View.VISIBLE
                                            tvStatus.text = "Offline"
                                            tvStatus.setTextColor(android.graphics.Color.GRAY)
                                        }
                                    }
                                }
                        }
                }

                // Set myself online when entering chat via UID
                if (myUid.isNotBlank()) {
                    db.collection("users").document(myUid)
                        .update("isOnline", true)
                }

                setupChat()
                markChatAsRead()
            } catch (e: Exception) {
                Log.e("DirectChatActivity", "Error in lifecycleScope: ${e.message}")
            }
        }

        btnMedia.setOnClickListener {
            val intent = Intent(Intent.ACTION_GET_CONTENT)
            intent.type = "*/*"
            intent.putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*", "application/pdf"))
            pickImageLauncher.launch(intent)
        }
    }

    private var animationHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var animationRunnable: Runnable? = null

    private fun startTypingAnimation(textView: TextView) {
        animationHandler.removeCallbacksAndMessages(null)
        var dotCount = 0
        textView.setTextColor(android.graphics.Color.parseColor("#4CAF50"))
        animationRunnable = object : Runnable {
            override fun run() {
                val dots = when (dotCount % 4) {
                    0 -> ""
                    1 -> "."
                    2 -> ".."
                    else -> "..."
                }
                textView.text = "schreibt$dots"
                dotCount++
                animationHandler.postDelayed(this, 500)
            }
        }
        animationHandler.post(animationRunnable!!)
    }

    private fun stopTypingAnimation() {
        animationHandler.removeCallbacksAndMessages(null)
    }

    private fun setupTypingListener() {
        etMessage.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (!isCurrentlyTyping && s?.isNotEmpty() == true) {
                    updateTypingStatus(myUid, targetUser.uid)
                } else if (isCurrentlyTyping && s?.isEmpty() == true) {
                    updateTypingStatus(myUid, null)
                }
            }
            override fun afterTextChanged(s: android.text.Editable?) {
                typingRunnable?.let { typingHandler.removeCallbacks(it) }
                typingRunnable = Runnable {
                    updateTypingStatus(myUid, null)
                }
                typingHandler.postDelayed(typingRunnable!!, 3000)
            }
        })
    }

    private fun updateTypingStatus(uid: String, targetUid: String?) {
        if (uid.isBlank()) return
        isCurrentlyTyping = targetUid != null
        val docRef = db.collection("users").document(uid)
        docRef.update("isTyping", targetUid)
            .addOnFailureListener {
                docRef.set(mapOf("isTyping" to targetUid, "isOnline" to true), com.google.firebase.firestore.SetOptions.merge())
            }
    }

    override fun onDestroy() {
        super.onDestroy()
        UserUIHelper.removeCategoryPhotoObserver(categoryPhotoObserver)
        interactionController.voiceRecorder.cancelRecording()
        if (::adapter.isInitialized) adapter.release()
        statusListener?.remove()
        stopTypingAnimation()
        typingHandler.removeCallbacksAndMessages(null)
        if (myUid.isNotEmpty()) {
            updateTypingStatus(myUid, null)
            db.collection("users").document(myUid)
                .update("isOnline", false, "lastActive", System.currentTimeMillis())
        }
    }

    private fun setupChat() {
        if (isServiceChat) {
            db.collection("service_requests")
                .document(myUid)
                .collection("messages")
                .orderBy("timestamp", Query.Direction.ASCENDING)
                .addSnapshotListener { snapshot, e ->
                    if (e != null) return@addSnapshotListener
                    if (snapshot != null) {
                        messages.clear()
                        for (doc in snapshot.documents) {
                            val d = doc.data ?: continue
                            messages.add(ChatMediaHelper.parseFirestoreMessage(doc.id, d))
                        }
                        messages.addAll(pendingUploads)
                        adapter.notifyDataSetChanged()
                        if (messages.isNotEmpty()) {
                            rvMessages.scrollToPosition(messages.size - 1)
                        }
                    }
                }
            return
        }

        val sortedUids = listOf(myUid, targetUser.uid).sorted()
        chatId = "${sortedUids[0]}_${sortedUids[1]}"

        // Update targetUser for the UI (might have different casing or category photo in Firestore)
        if (targetUser.uid.isNotBlank()) {
            db.collection("users").document(targetUser.uid).get()
                .addOnSuccessListener { doc ->
                    val profile = doc?.let { UserUIHelper.parseUserProfileDoc(it) }
                    if (profile != null) {
                        targetUser = profile
                        targetKey = targetUser.uid
                        tvTitle.text = targetUser.view_username
                        findViewById<ImageView>(R.id.ivHeaderVerified).visibility = 
                            if (targetUser.isVerified) View.VISIBLE else View.GONE
                        UserUIHelper.loadProfileAvatar(ivAvatar, targetUser, 8)
                    }
                }
        }

        db.collection("direct_chats").document(chatId)
            .collection("messages")
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, e ->
                if (e != null) return@addSnapshotListener
                if (snapshot != null) {
                    val newMessages = mutableListOf<ChatMessage>()
                    var hasNewIncoming = false
                    for (doc in snapshot.documents) {
                        val d = doc.data
                        val msg = if (d == null) null else ChatMediaHelper.parseFirestoreMessage(doc.id, d)
                        if (msg != null) {
                            newMessages.add(msg)
                            if (msg.sender != myUsername) hasNewIncoming = true
                            // Save to local cache
                            lifecycleScope.launch {
                                localDb.chatDao().insertDirectMessage(
                                    DirectMessageEntity(
                                        id = doc.id,
                                        chatId = chatId,
                                        sender = msg.sender,
                                        text = msg.text,
                                        timestamp = msg.timestamp,
                                        mediaUrls = msg.mediaUrls.joinToString(",")
                                    )
                                )
                            }
                        }
                    }
                    messages.clear()
                    messages.addAll(newMessages)
                    messages.addAll(pendingUploads)
                    adapter.notifyDataSetChanged()
                    if (messages.isNotEmpty()) {
                        rvMessages.scrollToPosition(messages.size - 1)
                    }
                    
                    if (hasNewIncoming) markChatAsRead()
                }
            }
    }

    private fun markChatAsRead() {
        if (isServiceChat || myKey.isEmpty() || chatId.isEmpty()) return
        
        // 1. Update summary doc
        db.collection("direct_chats").document(chatId)
            .update(
                "readBy_$myKey", true,
                "unreadCount_$myKey", 0
            )

        // 2. Mark incoming messages as read (status = 2)
        db.collection("direct_chats").document(chatId)
            .collection("messages")
            .whereNotEqualTo("senderUid", myUid)
            .whereLessThan("status", 2)
            .get()
            .addOnSuccessListener { snap ->
                for (doc in snap.documents) {
                    doc.reference.update("status", 2)
                }
            }
    }

    private fun sendMessage() {
        val text = etMessage.text.toString().trim()
        if (text.isEmpty()) return

        val reply = interactionController.replyTarget
        val msg = ChatMessage(
            sender = myUsername,
            senderUid = myKey,
            text = text,
            timestamp = System.currentTimeMillis(),
            status = 0,
            replyToId = reply?.id ?: "",
            replyToSender = reply?.sender ?: "",
            replyToText = reply?.text?.takeIf { it.isNotBlank() } ?: if (reply?.audioUrl?.isNotEmpty() == true) "🎤 Sprachnachricht" else if (reply?.mediaUrls?.isNotEmpty() == true) "📎 Medien" else ""
        )

        etMessage.setText("")
        interactionController.clearReplyTarget()

        if (isServiceChat) {
            // Speicherung unter der UID, damit bei Neu-Erstellung des Accounts (gleicher Name, neue UID)
            // keine alten Support-Anfragen auftauchen.
            db.collection("service_requests")
                .document(myUid)
                .collection("messages")
                .add(msg)
                .addOnSuccessListener {
                    // Snapshots listener will handle updating the list
                }
                .addOnFailureListener {
                    Toast.makeText(this, "Fehler beim Senden", Toast.LENGTH_SHORT).show()
                }
            return
        }

        db.collection("direct_chats").document(chatId)
            .collection("messages")
            .add(msg)
            .addOnSuccessListener { docRef ->
                // Update to Status 1 (Delivered/Sent to Server)
                docRef.update("status", 1)
                
                // Benachrichtigung senden
                FcmNotificationSender.sendNotification(
                    toUid = targetUser.uid,
                    type = "message_friend",
                    senderName = myUsername,
                    extraData = mapOf("senderUsername" to myUsername)
                )
            }
            .addOnFailureListener {
                Toast.makeText(this, "Fehler beim Senden", Toast.LENGTH_SHORT).show()
            }

        // Update direct_chats main doc for summary
        val summaryData = mutableMapOf<String, Any>(
            "lastUpdate" to FieldValue.serverTimestamp(),
            "uids" to listOf(myUid, targetUser.uid), // Neu: Suche über UIDs
            "users" to listOf(myUsername, targetUser.save_username),
            "lastMessageText" to text,
            "lastMessageSender" to myUsername,
            "lastMessageSenderUid" to myKey,
            "lastMessageTimestamp" to msg.timestamp,
            "readBy_$myKey" to true,
            "unreadCount_$myKey" to 0,
            "readBy_$targetKey" to false,
            "unreadCount_$targetKey" to FieldValue.increment(1),
            "userNames" to mapOf(
                myUid to myDisplayName,
                targetUser.uid to targetUser.view_username
            ),
            "userAvatars" to mapOf(
                myUid to myAvatarUrl,
                targetUser.uid to UserUIHelper.resolveProfilePhoto(targetUser).first.ifBlank { targetUser.profilePicUrl.ifBlank { "default" } }
            )
        )
        db.collection("direct_chats").document(chatId).set(summaryData, SetOptions.merge())
    }

    private val storage = Firebase.storage

    private fun toggleMessageReaction(msg: ChatMessage, emoji: String) {
        if (msg.id.isEmpty() || myKey.isEmpty()) return
        val colRef = if (isServiceChat) {
            db.collection("service_requests").document(myUid).collection("messages")
        } else {
            db.collection("direct_chats").document(chatId).collection("messages")
        }
        ChatMediaHelper.toggleReaction(colRef.document(msg.id), myKey, msg.reactions[myKey], emoji)
    }

    private fun uploadImageMessage(
        uri: Uri,
        caption: String = "",
        isHd: Boolean = false,
        preferredMime: String = "",
        overlayJson: String = ""
    ) {
        val fileName = UUID.randomUUID().toString()
        val (mime, ext) = ChatMediaHelper.resolveMimeAndExt(this, uri, preferredMime)
        val totalSize = ChatMediaHelper.queryFileSize(this, uri)
        val tempId = "pending_${System.nanoTime()}"

        val pendingMsg = ChatMessage(
            localTempId = tempId,
            text = caption,
            isUser = true,
            sender = myUsername,
            senderUid = myKey,
            timestamp = System.currentTimeMillis(),
            status = 0,
            mediaMime = mime,
            isHd = isHd,
            mediaOverlayJson = overlayJson,
            isUploading = true,
            uploadProgress = 0,
            uploadBytesTransferred = 0L,
            uploadTotalBytes = totalSize,
            localMediaUri = uri.toString()
        )
        pendingUploads.add(pendingMsg)
        messages.add(pendingMsg)
        adapter.notifyItemInserted(messages.size - 1)
        rvMessages.scrollToPosition(messages.size - 1)

        val path = "chat_images/${chatId.ifEmpty { myUid }}/$fileName.$ext"
        val ref = storage.reference.child(path)
        val metadata = com.google.firebase.storage.StorageMetadata.Builder()
            .setContentType(mime.ifEmpty { "image/jpeg" }).build()

        ref.putFile(uri, metadata)
            .addOnProgressListener { taskSnap ->
                val total = if (taskSnap.totalByteCount > 0L) taskSnap.totalByteCount else totalSize
                val transferred = taskSnap.bytesTransferred
                val pct = if (total > 0L) ((100L * transferred) / total).toInt().coerceIn(0, 100) else 0
                pendingMsg.uploadProgress = pct
                pendingMsg.uploadBytesTransferred = transferred
                pendingMsg.uploadTotalBytes = total
                val idx = messages.indexOfFirst { it.localTempId == tempId }
                if (idx >= 0) adapter.notifyItemChanged(idx, "UPLOAD_PROGRESS")
            }
            .addOnSuccessListener {
                pendingMsg.uploadProgress = 100
                pendingMsg.uploadBytesTransferred = pendingMsg.uploadTotalBytes
                val idxDone = messages.indexOfFirst { it.localTempId == tempId }
                if (idxDone >= 0) adapter.notifyItemChanged(idxDone, "UPLOAD_PROGRESS")

                ref.downloadUrl.addOnSuccessListener { downloadUri ->
                    pendingUploads.removeAll { it.localTempId == tempId }
                    messages.removeAll { it.localTempId == tempId }
                    adapter.notifyDataSetChanged()
                    sendMediaMessage(downloadUri.toString(), caption, isHd, mime, overlayJson)
                }
            }
            .addOnFailureListener { e ->
                pendingUploads.removeAll { it.localTempId == tempId }
                messages.removeAll { it.localTempId == tempId }
                adapter.notifyDataSetChanged()
                Toast.makeText(this, "Upload fehlgeschlagen: " + (e.message ?: e.javaClass.simpleName), Toast.LENGTH_LONG).show()
            }
    }

    private fun uploadAudioMessage(file: java.io.File, durationMs: Long = 0L) {
        val uri = Uri.fromFile(file)
        val fileName = "audio_${UUID.randomUUID()}.m4a"
        val totalSize = file.length().coerceAtLeast(0L)
        val tempId = "pending_${System.nanoTime()}"
        val reply = interactionController.replyTarget
        val replyFallbackText = reply?.text?.takeIf { it.isNotBlank() }
            ?: if (reply?.audioUrl?.isNotEmpty() == true) "🎤 Sprachnachricht"
            else if (reply?.mediaUrls?.isNotEmpty() == true) "📎 Medien" else ""
        interactionController.clearReplyTarget()

        val pendingMsg = ChatMessage(
            localTempId = tempId,
            text = "",
            isUser = true,
            sender = myUsername,
            senderUid = myKey,
            timestamp = System.currentTimeMillis(),
            status = 0,
            audioUrl = uri.toString(),
            audioDurationMs = durationMs,
            mediaMime = "audio/mp4",
            isUploading = true,
            uploadProgress = 0,
            uploadBytesTransferred = 0L,
            uploadTotalBytes = totalSize,
            replyToId = reply?.id ?: "",
            replyToSender = reply?.sender ?: "",
            replyToText = replyFallbackText
        )
        pendingUploads.add(pendingMsg)
        messages.add(pendingMsg)
        adapter.notifyItemInserted(messages.size - 1)
        rvMessages.scrollToPosition(messages.size - 1)

        val path = if (isServiceChat) {
            "service_media/${myUid.ifEmpty { "guest" }}/$fileName"
        } else {
            "chat_images/${chatId.ifEmpty { myUid }}/$fileName"
        }
        val ref = storage.reference.child(path)
        val metadata = com.google.firebase.storage.StorageMetadata.Builder()
            .setContentType("audio/mp4").build()

        ref.putFile(uri, metadata)
            .addOnProgressListener { taskSnap ->
                val total = if (taskSnap.totalByteCount > 0L) taskSnap.totalByteCount else totalSize
                val transferred = taskSnap.bytesTransferred
                val pct = if (total > 0L) ((100L * transferred) / total).toInt().coerceIn(0, 100) else 0
                pendingMsg.uploadProgress = pct
                pendingMsg.uploadBytesTransferred = transferred
                pendingMsg.uploadTotalBytes = total
                val idx = messages.indexOfFirst { it.localTempId == tempId }
                if (idx >= 0) adapter.notifyItemChanged(idx, "UPLOAD_PROGRESS")
            }
            .addOnSuccessListener {
                ref.downloadUrl.addOnSuccessListener { downloadUri ->
                    pendingUploads.removeAll { it.localTempId == tempId }
                    messages.removeAll { it.localTempId == tempId }
                    adapter.notifyDataSetChanged()
                    val msg = ChatMessage(
                        sender = myUsername,
                        senderUid = myKey,
                        text = "",
                        audioUrl = downloadUri.toString(),
                        audioDurationMs = durationMs,
                        mediaMime = "audio/mp4",
                        timestamp = System.currentTimeMillis(),
                        status = 0,
                        replyToId = reply?.id ?: "",
                        replyToSender = reply?.sender ?: "",
                        replyToText = replyFallbackText
                    )
                    if (isServiceChat) {
                        db.collection("service_requests").document(myUid).collection("messages").add(msg)
                    } else {
                        db.collection("direct_chats").document(chatId).collection("messages").add(msg)
                            .addOnSuccessListener {
                                it.update("status", 1)
                                FcmNotificationSender.sendNotification(
                                    toUid = targetUser.uid,
                                    type = "message_friend",
                                    senderName = myUsername,
                                    extraData = mapOf("senderUsername" to myUsername)
                                )
                            }
                        db.collection("direct_chats").document(chatId).set(
                            mapOf(
                                "lastUpdate" to FieldValue.serverTimestamp(),
                                "uids" to listOf(myUid, targetUser.uid),
                                "users" to listOf(myUsername, targetUser.save_username),
                                "lastMessageText" to "🎤 Sprachnachricht",
                                "lastMessageSender" to myUsername,
                                "lastMessageSenderUid" to myKey,
                                "lastMessageTimestamp" to msg.timestamp,
                                "readBy_$myKey" to true,
                                "unreadCount_$myKey" to 0,
                                "readBy_$targetKey" to false,
                                "unreadCount_$targetKey" to FieldValue.increment(1),
                                "userNames" to mapOf(
                                    myUid to myDisplayName,
                                    targetUser.uid to targetUser.view_username
                                ),
                                "userAvatars" to mapOf(
                                    myUid to myAvatarUrl,
                                    targetUser.uid to UserUIHelper.resolveProfilePhoto(targetUser).first.ifBlank { targetUser.profilePicUrl.ifBlank { "default" } }
                                )
                            ),
                            SetOptions.merge()
                        )
                    }
                    try { file.delete() } catch (_: Exception) {}
                }
            }
            .addOnFailureListener { e ->
                pendingUploads.removeAll { it.localTempId == tempId }
                messages.removeAll { it.localTempId == tempId }
                adapter.notifyDataSetChanged()
                Toast.makeText(this, "Audio-Upload fehlgeschlagen: " + (e.message ?: ""), Toast.LENGTH_LONG).show()
            }
    }

    private fun sendMediaMessage(
        url: String,
        caption: String = "",
        isHd: Boolean = false,
        mediaMime: String = "",
        overlayJson: String = ""
    ) {
        val reply = interactionController.replyTarget
        interactionController.clearReplyTarget()
        val msg = ChatMessage(
            sender = myUsername,
            senderUid = myKey,
            text = caption,
            mediaUrls = listOf(url),
            timestamp = System.currentTimeMillis(),
            status = 0,
            isHd = isHd,
            mediaMime = mediaMime,
            mediaOverlayJson = overlayJson,
            replyToId = reply?.id ?: "",
            replyToSender = reply?.sender ?: "",
            replyToText = reply?.text ?: ""
        )

        if (isServiceChat) {
             db.collection("service_requests")
                .document(myUid)
                .collection("messages")
                .add(msg)
            return
        }

        db.collection("direct_chats").document(chatId)
            .collection("messages")
            .add(msg)
            .addOnSuccessListener { docRef ->
                docRef.update("status", 1)
            }

        val summaryData = mutableMapOf<String, Any>(
            "lastUpdate" to FieldValue.serverTimestamp(),
            "uids" to listOf(myUid, targetUser.uid), // Neu: Suche über UIDs
            "users" to listOf(myUsername, targetUser.save_username),
            "lastMessageText" to "Medien",
            "lastMessageSender" to myUsername,
            "lastMessageSenderUid" to myKey,
            "lastMessageTimestamp" to msg.timestamp,
            "readBy_$myKey" to true,
            "unreadCount_$myKey" to 0,
            "readBy_$targetKey" to false,
            "unreadCount_$targetKey" to FieldValue.increment(1),
            "userNames" to mapOf(
                myUid to myDisplayName,
                targetUser.uid to targetUser.view_username
            ),
            "userAvatars" to mapOf(
                myUid to myAvatarUrl,
                targetUser.uid to UserUIHelper.resolveProfilePhoto(targetUser).first.ifBlank { targetUser.profilePicUrl.ifBlank { "default" } }
            )
        )
        db.collection("direct_chats").document(chatId).set(summaryData, SetOptions.merge())
    }
}
