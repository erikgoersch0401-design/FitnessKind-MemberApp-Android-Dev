package com.example.fitnesskindv6

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.firebase.Firebase
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.storage.storage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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
    private var myEmail: String = ""
    private var myAvatarUrl: String = ""
    private var ksEmailCopyEnabled: Boolean = false
    private var ksEmailPrefListener: ListenerRegistration? = null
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
    private var isKundenserviceChat = false
    private lateinit var btnHistory: ImageButton
    private lateinit var layoutTicketBanner: View
    private lateinit var tvTicketBadge: TextView
    private lateinit var tvTicketBannerText: TextView
    private lateinit var btnTicketBannerAction: TextView
    private lateinit var layoutTicketBannerCountdown: View
    private lateinit var tvTicketBannerCountdownTime: TextView
    private lateinit var pbTicketBannerCountdown: ProgressBar
    private lateinit var layoutClosedTicketBar: View
    private lateinit var tvClosedTicketInfo: TextView
    private lateinit var btnStartNewTicketFromHistory: Button

    private var customerTickets = mutableListOf<SupportTicket>()
    private var activeOpenTicket: SupportTicket? = null
    private var viewingHistoryTicketId: String? = null
    private var subscribedTicketId: String? = null
    private var hasLegacyMessages = false
    private var ticketListListener: ListenerRegistration? = null
    private var ticketMessagesListener: ListenerRegistration? = null
    private val autoClosingTicketIds = mutableSetOf<String>()
    private val ticketCountdownHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var ticketCountdownRunnable: Runnable? = null
    private var activeMenuCountdownUpdater: (() -> Unit)? = null
    private var activeHistoryAdapter: SupportTicketHistoryAdapter? = null
    private var activeHistoryRefresh: (() -> Unit)? = null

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
        isKundenserviceChat = isServiceChat ||
            targetUser.uid.equals("kundenservice", ignoreCase = true) ||
            targetUser.save_username.equals("kundenservice", ignoreCase = true)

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
        layoutTicketBanner = findViewById(R.id.layoutTicketBanner)
        tvTicketBadge = findViewById(R.id.tvTicketBadge)
        tvTicketBannerText = findViewById(R.id.tvTicketBannerText)
        btnTicketBannerAction = findViewById(R.id.btnTicketBannerAction)
        layoutTicketBannerCountdown = findViewById(R.id.layoutTicketBannerCountdown)
        tvTicketBannerCountdownTime = findViewById(R.id.tvTicketBannerCountdownTime)
        pbTicketBannerCountdown = findViewById(R.id.pbTicketBannerCountdown)
        layoutClosedTicketBar = findViewById(R.id.layoutClosedTicketBar)
        tvClosedTicketInfo = findViewById(R.id.tvClosedTicketInfo)
        btnStartNewTicketFromHistory = findViewById(R.id.btnStartNewTicketFromHistory)

        tvTitle.text = if (isKundenserviceChat && targetUser.view_username.isBlank()) "Kundenservice" else targetUser.view_username
        
        // Verified badge for Admin or verified users
        findViewById<ImageView>(R.id.ivHeaderVerified).visibility = 
            if (targetUser.isVerified || isKundenserviceChat) View.VISIBLE else View.GONE

        if (isKundenserviceChat) {
            btnHistory.visibility = View.GONE
            layoutTicketBanner.visibility = View.VISIBLE
            btnTicketBannerAction.setOnClickListener {
                if (viewingHistoryTicketId != null) {
                    exitHistoryViewToActiveTicket()
                } else {
                    showTicketHistorySheet()
                }
            }
            layoutTicketBanner.setOnClickListener {
                showKundenserviceTicketMenu()
            }
            btnStartNewTicketFromHistory.setOnClickListener {
                exitHistoryViewToActiveTicket()
            }
            updateTicketBannerUi()
            startTicketCountdownTicker()
        }

        UserUIHelper.addCategoryPhotoObserver(categoryPhotoObserver)
        UserUIHelper.loadProfileAvatar(ivAvatar, targetUser, 8)

        ivAvatar.setOnClickListener {
            MenuHelper.showOtherUserProfile(this, targetUser, this)
        }

        btnBack.setOnClickListener { finish() }
        
        btnOptions.setOnClickListener {
            if (isKundenserviceChat) {
                showKundenserviceTicketMenu()
            } else {
                MenuHelper.showOtherUserOptionsMenu(this, targetUser, this)
            }
        }

        adapter = ChatAdapter(messages, { option ->
            etMessage.setText(option)
            sendMessage()
        }, { /* Handled via ChatInteractionController */ })
        adapter.isTicketChat = isKundenserviceChat
        adapter.activeTicketAssignedTo = activeOpenTicket?.assignedTo?.trim() ?: ""

        interactionController = ChatInteractionController(
            activity = this,
            adapter = adapter,
            messages = messages,
            etMessage = etMessage,
            btnSendOrMic = btnSend,
            micPermissionLauncher = micPermissionLauncher,
            getMyUid = { myKey },
            getMyUsername = { myUsername },
            getMessagesCollection = { getCurrentMessagesCollection() },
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
                val authUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
                myUid = if (!authUid.isNullOrBlank()) authUid else (currentUser?.uid ?: "")
                myDisplayName = currentUser?.view_username ?: myUsername
                myAvatarUrl = currentUser?.profileImageUri ?: "default"
                if (myUid.isNotBlank()) {
                    val userPrefs = getSharedPreferences("user_data", Context.MODE_PRIVATE)
                    myEmail = userPrefs.getString("ks_email_addr_$myUid", "")?.trim().orEmpty()
                    ksEmailCopyEnabled = userPrefs.getBoolean("ks_email_copy_$myUid", false)
                    db.collection("users").document(myUid).get()
                        .addOnSuccessListener { uDoc ->
                            val fetchedEmail = uDoc?.getString("email")?.trim().orEmpty()
                            if (fetchedEmail.isNotBlank()) {
                                myEmail = fetchedEmail
                                userPrefs.edit().putString("ks_email_addr_$myUid", fetchedEmail).apply()
                            }
                            val cloudCopy = uDoc?.getBoolean("kundenserviceEmailCopy")
                            if (cloudCopy != null) {
                                ksEmailCopyEnabled = cloudCopy
                                userPrefs.edit().putBoolean("ks_email_copy_$myUid", cloudCopy).apply()
                            }
                        }
                }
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
                                if (isKundenserviceChat || targetDocId == "kundenservice") {
                                    tvTitle.text = "Kundenservice"
                                    findViewById<ImageView>(R.id.ivHeaderVerified).visibility = View.VISIBLE
                                    tvStatus.visibility = View.VISIBLE
                                    tvStatus.text = "Erreichbar"
                                    tvStatus.setTextColor(android.graphics.Color.parseColor("#4CAF50"))
                                    val inClosedHistory = isViewingClosedHistory()
                                    findViewById<View>(R.id.layoutInput).visibility = if (inClosedHistory) View.GONE else View.VISIBLE
                                    layoutClosedTicketBar.visibility = if (inClosedHistory) View.VISIBLE else View.GONE
                                    findViewById<View>(R.id.tvPrivacyNote).visibility = View.GONE
                                } else {
                                    tvStatus.visibility = View.GONE
                                }
                                return@addSnapshotListener
                            }

                            UserUIHelper.parseUserProfileDoc(doc)?.let { updated ->
                                targetUser = updated
                                targetKey = updated.uid
                                tvTitle.text = if (isKundenserviceChat) "Kundenservice" else updated.view_username
                                findViewById<ImageView>(R.id.ivHeaderVerified).visibility =
                                    if (updated.isVerified || isKundenserviceChat) View.VISIBLE else View.GONE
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

                                    // 1. Update Input UI based on friendship status (Kundenservice & Service Chat immer offen, außer bei geschlossener Ticket-Historie)
                                    if (!isKundenserviceChat && !isKundenservice) {
                                        if (isFriend) {
                                            findViewById<View>(R.id.layoutInput).visibility = View.VISIBLE
                                            findViewById<View>(R.id.tvPrivacyNote).visibility = View.GONE
                                        } else {
                                            findViewById<View>(R.id.layoutInput).visibility = View.GONE
                                            findViewById<View>(R.id.tvPrivacyNote).visibility = View.VISIBLE
                                        }
                                    } else {
                                        val inClosedHistory = isViewingClosedHistory()
                                        findViewById<View>(R.id.layoutInput).visibility = if (inClosedHistory) View.GONE else View.VISIBLE
                                        layoutClosedTicketBar.visibility = if (inClosedHistory) View.VISIBLE else View.GONE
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
                                        
                                        if (showStatusSetting && (isFriend || isKundenserviceChat) && isOnline) {
                                            // Online status only if permitted by user settings AND they are friends (or Kundenservice)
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
        ksEmailPrefListener?.remove()
        ticketListListener?.remove()
        ticketMessagesListener?.remove()
        stopTypingAnimation()
        typingHandler.removeCallbacksAndMessages(null)
        ticketCountdownHandler.removeCallbacksAndMessages(null)
        ticketCountdownRunnable = null
        activeMenuCountdownUpdater = null
        activeHistoryAdapter = null
        activeHistoryRefresh = null
        if (myUid.isNotEmpty()) {
            updateTypingStatus(myUid, null)
            db.collection("users").document(myUid)
                .update("isOnline", false, "lastActive", System.currentTimeMillis())
        }
    }

    private fun getCurrentMessagesCollection(): CollectionReference? {
        if (isKundenserviceChat) {
            val activeTid = viewingHistoryTicketId ?: activeOpenTicket?.ticketId
            if (!activeTid.isNullOrBlank() && activeTid != SupportTicket.LEGACY_HISTORY_ID) {
                return db.collection(SupportTicket.COLLECTION).document(activeTid).collection("messages")
            }
            if (isServiceChat && myUid.isNotBlank()) {
                return db.collection("service_requests").document(myUid).collection("messages")
            }
            if (chatId.isNotBlank()) {
                return db.collection("direct_chats").document(chatId).collection("messages")
            }
            return null
        }
        return if (chatId.isNotEmpty()) db.collection("direct_chats").document(chatId).collection("messages") else null
    }

    private fun isViewingClosedHistory(): Boolean {
        val histId = viewingHistoryTicketId ?: return false
        if (histId == SupportTicket.LEGACY_HISTORY_ID) return true
        val t = customerTickets.find { it.ticketId == histId }
        return t == null || t.isClosed
    }

    private fun setupChat() {
        if (isKundenserviceChat) {
            val ksTargetUid = if (targetUser.uid.isNotBlank()) targetUser.uid else "kundenservice"
            chatId = listOf(myUid, ksTargetUid).sorted().joinToString("_")
            setupKundenserviceTicketSystem()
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
        if (myKey.isEmpty()) return
        if (isKundenserviceChat) {
            val activeTid = activeOpenTicket?.ticketId
            if (!activeTid.isNullOrBlank()) {
                db.collection(SupportTicket.COLLECTION).document(activeTid)
                    .update("unreadByCustomer", 0)
            }
            if (chatId.isNotEmpty()) {
                db.collection("direct_chats").document(chatId)
                    .update("readBy_$myKey", true, "unreadCount_$myKey", 0)
            }
            return
        }
        if (isServiceChat || chatId.isEmpty()) return
        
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

        if (isKundenserviceChat) {
            sendKundenserviceTicketMessage(msg, text)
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
                    senderName = myDisplayName.ifBlank { myUsername },
                    extraData = mapOf(
                        "senderUsername" to myUsername,
                        "preview" to text.take(90)
                    ),
                    senderUid = myUid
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
        val colRef = getCurrentMessagesCollection() ?: return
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

        val uploadUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid?.takeIf { it.isNotBlank() } ?: myUid
        val path = if (isKundenserviceChat) {
            "service_media/${uploadUid.ifEmpty { "guest" }}/$fileName.$ext"
        } else {
            "chat_images/${chatId.ifEmpty { uploadUid }}/$fileName.$ext"
        }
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

        val uploadUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid?.takeIf { it.isNotBlank() } ?: myUid
        val path = if (isKundenserviceChat) {
            "service_media/${uploadUid.ifEmpty { "guest" }}/$fileName"
        } else {
            "chat_images/${chatId.ifEmpty { uploadUid }}/$fileName"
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
                    if (isKundenserviceChat) {
                        sendKundenserviceTicketMessage(msg, "🎤 Sprachnachricht")
                    } else {
                        db.collection("direct_chats").document(chatId).collection("messages").add(msg)
                            .addOnSuccessListener {
                                it.update("status", 1)
                                FcmNotificationSender.sendNotification(
                                    toUid = targetUser.uid,
                                    type = "message_friend",
                                    senderName = myDisplayName.ifBlank { myUsername },
                                    extraData = mapOf(
                                        "senderUsername" to myUsername,
                                        "preview" to "🎤 Sprachnachricht"
                                    ),
                                    senderUid = myUid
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

        if (isKundenserviceChat) {
            val preview = caption.ifBlank {
                when {
                    mediaMime == "application/pdf" -> "📄 PDF-Anhang"
                    mediaMime.startsWith("video/") -> "🎬 Video"
                    else -> "📷 Foto"
                }
            }
            sendKundenserviceTicketMessage(msg, preview)
            return
        }

        db.collection("direct_chats").document(chatId)
            .collection("messages")
            .add(msg)
            .addOnSuccessListener { docRef ->
                docRef.update("status", 1)
                FcmNotificationSender.sendNotification(
                    toUid = targetUser.uid,
                    type = "message_friend",
                    senderName = myDisplayName.ifBlank { myUsername },
                    extraData = mapOf(
                        "senderUsername" to myUsername,
                        "preview" to "📎 Medienanhang"
                    ),
                    senderUid = myUid
                )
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

    // ==================== KUNDENSERVICE TICKET-SYSTEM ====================

    private fun setupKundenserviceTicketSystem() {
        if (myUid.isBlank()) return

        ksEmailPrefListener?.remove()
        ksEmailPrefListener = db.collection("users").document(myUid)
            .addSnapshotListener { userDoc, _ ->
                if (userDoc == null || !userDoc.exists()) return@addSnapshotListener
                val docEmail = userDoc.getString("email")?.trim().orEmpty()
                if (docEmail.isNotBlank()) {
                    myEmail = docEmail
                    getSharedPreferences("user_data", Context.MODE_PRIVATE)
                        .edit().putString("ks_email_addr_$myUid", docEmail).apply()
                }
                val cloudCopy = userDoc.getBoolean("kundenserviceEmailCopy")
                if (cloudCopy != null) {
                    ksEmailCopyEnabled = cloudCopy
                    getSharedPreferences("user_data", Context.MODE_PRIVATE)
                        .edit().putBoolean("ks_email_copy_$myUid", cloudCopy).apply()
                }
            }

        // Einmal prüfen, ob es vor dem Ticketsystem ältere Nachrichten gab (für die Historie)
        lifecycleScope.launch {
            try {
                val hasDirectLegacy = if (chatId.isNotBlank()) {
                    !db.collection("direct_chats").document(chatId).collection("messages").limit(1).get().await().isEmpty
                } else false
                val hasServiceLegacy = !db.collection("service_requests").document(myUid).collection("messages").limit(1).get().await().isEmpty
                hasLegacyMessages = hasDirectLegacy || hasServiceLegacy
            } catch (_: Exception) {}
        }

        ticketListListener?.remove()
        ticketListListener = db.collection(SupportTicket.COLLECTION)
            .whereEqualTo("customerUid", myUid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.e("DirectChatActivity", "Ticket-Listener Fehler: ${err.message}")
                    return@addSnapshotListener
                }
                val parsed = snap?.documents?.mapNotNull { SupportTicket.fromDocument(it) } ?: emptyList()
                val now = System.currentTimeMillis()
                customerTickets.clear()
                customerTickets.addAll(
                    parsed.sortedByDescending { maxOf(it.updatedAt, it.lastMessageTimestamp, it.createdAt) }
                )

                for (tk in customerTickets) {
                    if (!tk.isClosed && !tk.isLegacyHistory && tk.isExpiredByInactivity(now)) {
                        autoCloseExpiredTicket(tk)
                    }
                }

                val latestOpen = customerTickets.firstOrNull { !it.isClosed && !it.isExpiredByInactivity(now) }
                activeOpenTicket = latestOpen

                val histId = viewingHistoryTicketId
                if (histId == null) {
                    if (latestOpen != null) {
                        if (subscribedTicketId != latestOpen.ticketId) {
                            subscribeToTicketMessages(latestOpen.ticketId)
                        }
                        if (latestOpen.unreadByCustomer > 0) {
                            db.collection(SupportTicket.COLLECTION).document(latestOpen.ticketId)
                                .update("unreadByCustomer", 0)
                        }
                    } else {
                        // Kein offenes Ticket -> sauberer Start für neues Ticket
                        ticketMessagesListener?.remove()
                        ticketMessagesListener = null
                        subscribedTicketId = null
                        messages.clear()
                        messages.addAll(pendingUploads)
                        adapter.notifyDataSetChanged()
                    }
                } else if (histId != SupportTicket.LEGACY_HISTORY_ID) {
                    val viewed = customerTickets.find { it.ticketId == histId }
                    if (viewed != null && !viewed.isClosed) {
                        // Ticket wurde z. B. im WebTool wieder geöffnet -> live weiterführen
                        viewingHistoryTicketId = null
                        activeOpenTicket = viewed
                        if (subscribedTicketId != viewed.ticketId) {
                            subscribeToTicketMessages(viewed.ticketId)
                        }
                    }
                }

                updateTicketBannerUi()
                activeMenuCountdownUpdater?.invoke()
                activeHistoryRefresh?.invoke()
            }
    }

    private fun startTicketCountdownTicker() {
        ticketCountdownRunnable?.let { ticketCountdownHandler.removeCallbacks(it) }
        ticketCountdownRunnable = object : Runnable {
            override fun run() {
                if (isFinishing || isDestroyed) return
                val now = System.currentTimeMillis()
                var activeExpired = false
                for (tk in customerTickets) {
                    if (!tk.isClosed && !tk.isLegacyHistory && tk.isExpiredByInactivity(now)) {
                        autoCloseExpiredTicket(tk)
                        if (activeOpenTicket?.ticketId == tk.ticketId) {
                            activeOpenTicket = null
                            activeExpired = true
                        }
                    }
                }
                if (activeExpired && viewingHistoryTicketId == null) {
                    ticketMessagesListener?.remove()
                    ticketMessagesListener = null
                    subscribedTicketId = null
                    messages.clear()
                    messages.addAll(pendingUploads)
                    adapter.notifyDataSetChanged()
                }
                updateTicketBannerUi()
                activeMenuCountdownUpdater?.invoke()
                activeHistoryAdapter?.notifyCountdownTick()
                ticketCountdownHandler.postDelayed(this, 1000L)
            }
        }
        ticketCountdownHandler.postDelayed(ticketCountdownRunnable!!, 1000L)
    }

    private fun autoCloseExpiredTicket(ticket: SupportTicket) {
        if (ticket.ticketId.isBlank() || ticket.isLegacyHistory) return
        if (!autoClosingTicketIds.add(ticket.ticketId)) return

        val ticketRef = db.collection(SupportTicket.COLLECTION).document(ticket.ticketId)
        db.runTransaction { tx ->
            val snap = tx.get(ticketRef)
            val fresh = SupportTicket.fromDocument(snap) ?: return@runTransaction null
            val now = System.currentTimeMillis()
            if (fresh.isClosed || !fresh.isExpiredByInactivity(now)) {
                return@runTransaction null
            }
            val refTs = fresh.activityReferenceTimestamp()
            val sysMsgId = "sys_autoclose_$refTs"
            val updates = hashMapOf<String, Any>(
                "status" to SupportTicket.STATUS_CLOSED,
                "closedAt" to now,
                "closedBy" to SupportTicket.AUTO_CLOSE_ACTOR,
                "closedReason" to SupportTicket.AUTO_CLOSE_REASON,
                "autoClosed" to true,
                "updatedAt" to now,
                "lastMessageText" to "🔒 Automatisch geschlossen (48 Std. Inaktivität)",
                "lastMessageSender" to "Ticket-System",
                "lastMessageSenderUid" to "system",
                "lastMessageTimestamp" to now,
                "unreadByCustomer" to 0,
                "unreadByAdmin" to 0
            )
            tx.set(ticketRef, updates, SetOptions.merge())

            val sysMsg = hashMapOf<String, Any>(
                "sender" to "Ticket-System",
                "senderUid" to "system",
                "isSystemMessage" to true,
                "text" to "🔒 Ticket #${fresh.ticketNumber} wurde automatisch nach 48 Stunden ohne neue Nachricht geschlossen.",
                "timestamp" to now,
                "status" to 1,
                "ticketId" to fresh.ticketId,
                "ticketNumber" to fresh.ticketNumber
            )
            tx.set(ticketRef.collection("messages").document(sysMsgId), sysMsg)
            fresh to now
        }.addOnSuccessListener { res ->
            if (res == null) return@addOnSuccessListener
            val (closedTk, closedAtMs) = res
            val targetChatId = closedTk.chatId.ifBlank {
                if (closedTk.customerUid.isNotBlank()) listOf(closedTk.customerUid, "kundenservice").sorted().joinToString("_") else chatId
            }
            if (targetChatId.isNotBlank()) {
                val chatRef = db.collection("direct_chats").document(targetChatId)
                chatRef.get().addOnSuccessListener { cDoc ->
                    if (cDoc.exists() && cDoc.getString("activeTicketId") == closedTk.ticketId) {
                        chatRef.set(
                            mapOf(
                                "activeTicketId" to "",
                                "activeTicketStatus" to SupportTicket.STATUS_CLOSED,
                                "lastMessageText" to "Ticket #${closedTk.ticketNumber} automatisch geschlossen",
                                "lastMessageTimestamp" to closedAtMs
                            ),
                            SetOptions.merge()
                        )
                    }
                }
            }
        }.addOnCompleteListener {
            autoClosingTicketIds.remove(ticket.ticketId)
        }
    }

    private fun subscribeToTicketMessages(ticketId: String) {
        ticketMessagesListener?.remove()
        subscribedTicketId = ticketId
        ticketMessagesListener = db.collection(SupportTicket.COLLECTION)
            .document(ticketId)
            .collection("messages")
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, e ->
                if (e != null || snapshot == null) return@addSnapshotListener
                val newMessages = mutableListOf<ChatMessage>()
                var hasNewIncoming = false
                for (doc in snapshot.documents) {
                    val d = doc.data ?: continue
                    val msg = ChatMediaHelper.parseFirestoreMessage(doc.id, d)
                    newMessages.add(msg)
                    if (msg.senderUid != myKey && msg.sender != myUsername && msg.senderUid != "system" && !msg.isSystemMessage) {
                        hasNewIncoming = true
                    }
                }
                messages.clear()
                messages.addAll(newMessages)
                messages.addAll(pendingUploads)
                adapter.notifyDataSetChanged()
                if (messages.isNotEmpty()) {
                    rvMessages.scrollToPosition(messages.size - 1)
                }
                if (hasNewIncoming && viewingHistoryTicketId == null) {
                    markChatAsRead()
                }
            }
    }

    private fun loadLegacyHistoryMessages() {
        ticketMessagesListener?.remove()
        ticketMessagesListener = null
        subscribedTicketId = SupportTicket.LEGACY_HISTORY_ID
        lifecycleScope.launch {
            try {
                val combined = mutableListOf<ChatMessage>()
                if (chatId.isNotBlank()) {
                    val dSnap = db.collection("direct_chats").document(chatId)
                        .collection("messages").orderBy("timestamp", Query.Direction.ASCENDING).get().await()
                    dSnap.documents.forEach { doc ->
                        doc.data?.let { combined.add(ChatMediaHelper.parseFirestoreMessage(doc.id, it)) }
                    }
                }
                val sSnap = db.collection("service_requests").document(myUid)
                    .collection("messages").orderBy("timestamp", Query.Direction.ASCENDING).get().await()
                sSnap.documents.forEach { doc ->
                    doc.data?.let { combined.add(ChatMediaHelper.parseFirestoreMessage(doc.id, it)) }
                }
                combined.sortBy { it.timestamp }
                messages.clear()
                messages.addAll(combined)
                adapter.notifyDataSetChanged()
                if (messages.isNotEmpty()) rvMessages.scrollToPosition(messages.size - 1)
            } catch (e: Exception) {
                Toast.makeText(this@DirectChatActivity, "Älterer Verlauf konnte nicht geladen werden", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun sendKundenserviceTicketMessage(msg: ChatMessage, previewText: String) {
        if (myUid.isBlank()) {
            Toast.makeText(this, "Bitte melde dich an, um ein Ticket zu erstellen.", Toast.LENGTH_SHORT).show()
            return
        }
        // Falls gerade eine alte geschlossene Historie angesehen wird, sofort verlassen
        if (viewingHistoryTicketId != null && isViewingClosedHistory()) {
            viewingHistoryTicketId = null
        }

        val now = msg.timestamp.takeIf { it > 0L } ?: System.currentTimeMillis()
        val safePreview = previewText.trim().ifBlank { "Nachricht" }.take(120)
        val ksChatId = chatId.ifBlank { listOf(myUid, "kundenservice").sorted().joinToString("_") }
        chatId = ksChatId

        val candidate = activeOpenTicket?.takeIf { !it.isClosed }
        val existing = if (candidate != null && candidate.isExpiredByInactivity(now)) {
            autoCloseExpiredTicket(candidate)
            activeOpenTicket = null
            null
        } else {
            candidate
        }
        if (existing == null) {
            // Erste Nachricht -> Neues Ticket automatisch eröffnen (egal was der Nutzer schreibt)
            val newId = SupportTicket.generateTicketId(now)
            val newNumber = SupportTicket.generateTicketNumber(now)
            val newTicket = SupportTicket(
                ticketId = newId,
                ticketNumber = newNumber,
                customerUid = myUid,
                customerName = myDisplayName.ifBlank { myUsername.ifBlank { "Kunde" } },
                customerUsername = myUsername,
                customerAvatar = myAvatarUrl.ifBlank { "default" },
                chatId = ksChatId,
                status = SupportTicket.STATUS_OPEN,
                subject = safePreview.take(80),
                lastMessageText = safePreview,
                lastMessageSender = myDisplayName.ifBlank { myUsername },
                lastMessageSenderUid = myKey,
                lastMessageTimestamp = now,
                createdAt = now,
                updatedAt = now,
                lastActivityAt = now,
                autoClosed = false,
                closedReason = "",
                messageCount = 1,
                unreadByAdmin = 1,
                unreadByCustomer = 0,
                channel = "app_chat",
                emailCopyEnabled = ksEmailCopyEnabled,
                customerEmail = myEmail
            )
            // Optimistisch setzen, damit direkt folgende Nachrichten (z. B. Bild + Text) im selben Ticket landen
            activeOpenTicket = newTicket
            updateTicketBannerUi()

            val ticketPayload = hashMapOf<String, Any>(
                "ticketId" to newId,
                "ticketNumber" to newNumber,
                "customerUid" to myUid,
                "uid" to myUid,
                "customerName" to newTicket.customerName,
                "customerUsername" to myUsername,
                "customerAvatar" to newTicket.customerAvatar,
                "chatId" to ksChatId,
                "status" to SupportTicket.STATUS_OPEN,
                "assignedTo" to "",
                "subject" to newTicket.subject,
                "lastMessageText" to safePreview,
                "lastMessageSender" to newTicket.lastMessageSender,
                "lastMessageSenderUid" to myUid,
                "lastMessageTimestamp" to now,
                "createdAt" to now,
                "updatedAt" to now,
                "lastActivityAt" to now,
                "closedBy" to "",
                "autoClosed" to false,
                "messageCount" to 1,
                "unreadByAdmin" to 1,
                "unreadByCustomer" to 0,
                "channel" to "app_chat",
                "medium" to "app_chat",
                "lastMedium" to "app_chat",
                "emailCopyEnabled" to ksEmailCopyEnabled,
                "customerEmail" to myEmail
            )

            db.collection(SupportTicket.COLLECTION).document(newId).set(ticketPayload)
                .addOnSuccessListener {
                    subscribeToTicketMessages(newId)
                    writeMessageIntoTicket(newId, newNumber, ksChatId, msg, safePreview, now, isNewTicket = true)
                    Toast.makeText(this, "Ticket #$newNumber eröffnet", Toast.LENGTH_SHORT).show()
                }
                .addOnFailureListener { e ->
                    activeOpenTicket = null
                    updateTicketBannerUi()
                    Toast.makeText(this, "Ticket konnte nicht erstellt werden: ${e.message}", Toast.LENGTH_LONG).show()
                }
        } else {
            writeMessageIntoTicket(existing.ticketId, existing.ticketNumber, ksChatId, msg, safePreview, now, isNewTicket = false)
        }
    }

    private fun writeMessageIntoTicket(
        ticketId: String,
        ticketNumber: String,
        ksChatId: String,
        msg: ChatMessage,
        previewText: String,
        now: Long,
        isNewTicket: Boolean
    ) {
        val msgPayload = hashMapOf<String, Any>(
            "sender" to msg.sender,
            "senderUid" to myUid,
            "senderRole" to "customer",
            "medium" to "app_chat",
            "internalOnly" to false,
            "isSystemMessage" to false,
            "text" to msg.text,
            "timestamp" to now,
            "status" to 1,
            "mediaUrls" to msg.mediaUrls,
            "audioUrl" to msg.audioUrl,
            "mediaMime" to msg.mediaMime,
            "mediaOverlayJson" to msg.mediaOverlayJson,
            "isHd" to msg.isHd,
            "replyToId" to msg.replyToId,
            "replyToSender" to msg.replyToSender,
            "replyToText" to msg.replyToText,
            "reactions" to msg.reactions,
            "ticketId" to ticketId,
            "ticketNumber" to ticketNumber
        )

        db.collection(SupportTicket.COLLECTION).document(ticketId)
            .collection("messages")
            .add(msgPayload)
            .addOnFailureListener { e ->
                Log.e("DirectChatActivity", "support_tickets/$ticketId/messages write failed: ${e.message}", e)
                Toast.makeText(this, "Nachricht fehlgeschlagen (ticket/messages): ${e.localizedMessage ?: "Unbekannt"}", Toast.LENGTH_LONG).show()
            }

        if (!isNewTicket) {
            val ticketUpdate = hashMapOf<String, Any>(
                "lastMessageText" to previewText,
                "lastMessageSender" to myDisplayName.ifBlank { myUsername },
                "lastMessageSenderUid" to myKey,
                "lastMessageTimestamp" to now,
                "updatedAt" to now,
                "lastActivityAt" to now,
                "messageCount" to FieldValue.increment(1),
                "unreadByAdmin" to FieldValue.increment(1)
            )
            db.collection(SupportTicket.COLLECTION).document(ticketId).set(ticketUpdate, SetOptions.merge())
                .addOnFailureListener { e ->
                    Log.e("DirectChatActivity", "support_tickets/$ticketId update failed: ${e.message}", e)
                }
            activeOpenTicket = activeOpenTicket?.let { cur ->
                if (cur.ticketId == ticketId) cur.copy(
                    lastActivityAt = now,
                    lastMessageTimestamp = now,
                    updatedAt = now
                ) else cur
            }
            updateTicketBannerUi()
        }

        // direct_chats Summary aktualisieren, damit Chat-Liste & Unread-Zähler synchron bleiben
        // Wichtig: uids/users nur beim Anlegen setzen, damit immutable-Regel auf Bestandsdokumenten mit anderer Reihenfolge nicht fehlschlägt!
        val summaryUpdateData = mutableMapOf<String, Any>(
            "lastUpdate" to FieldValue.serverTimestamp(),
            "isKundenservice" to true,
            "activeTicketId" to ticketId,
            "activeTicketNumber" to ticketNumber,
            "lastMessageText" to previewText,
            "lastMessageSender" to myUsername,
            "lastMessageSenderUid" to myKey,
            "lastMessageTimestamp" to now,
            "readBy_$myKey" to true,
            "unreadCount_$myKey" to 0,
            "readBy_kundenservice" to false,
            "unreadCount_kundenservice" to FieldValue.increment(1),
            "userNames" to mapOf(
                myUid to myDisplayName.ifBlank { myUsername },
                "kundenservice" to "Kundenservice"
            ),
            "userAvatars" to mapOf(
                myUid to myAvatarUrl.ifBlank { "default" },
                "kundenservice" to UserUIHelper.resolveProfilePhoto(targetUser).first.ifBlank { targetUser.profilePicUrl.ifBlank { "default" } }
            )
        )
        if (isNewTicket) {
            summaryUpdateData["activeTicketStatus"] = SupportTicket.STATUS_OPEN
        }
        val ksChatRef = db.collection("direct_chats").document(ksChatId)
        ksChatRef.get()
            .addOnSuccessListener { existingSnap ->
                if (existingSnap != null && existingSnap.exists()) {
                    ksChatRef.set(summaryUpdateData, SetOptions.merge())
                        .addOnFailureListener { e ->
                            Log.e("DirectChatActivity", "direct_chats/$ksChatId update failed: ${e.message}", e)
                        }
                } else {
                    summaryUpdateData["uids"] = listOf(myUid, "kundenservice")
                    summaryUpdateData["users"] = listOf(myUsername, "kundenservice")
                    ksChatRef.set(summaryUpdateData, SetOptions.merge())
                        .addOnFailureListener { e ->
                            Log.e("DirectChatActivity", "direct_chats/$ksChatId create failed: ${e.message}", e)
                        }
                }
            }
            .addOnFailureListener {
                // Fallback: direkt ohne uids-Mutation versuchen
                ksChatRef.set(summaryUpdateData, SetOptions.merge())
                    .addOnFailureListener { e ->
                        Log.e("DirectChatActivity", "direct_chats/$ksChatId fallback failed: ${e.message}", e)
                    }
            }
    }

    private fun closeCurrentTicket() {
        val ticket = activeOpenTicket?.takeIf { !it.isClosed } ?: run {
            Toast.makeText(this, "Es ist aktuell kein offenes Ticket vorhanden.", Toast.LENGTH_SHORT).show()
            return
        }

        AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle("Ticket #${ticket.ticketNumber} schließen?")
            .setMessage("Möchtest du dein aktuelles Ticket wirklich schließen? Es bleibt jederzeit in deiner Ticket-Historie abrufbar. Mit deiner nächsten Nachricht öffnet sich automatisch ein neues Ticket.")
            .setPositiveButton("Ticket schließen") { _, _ ->
                val now = System.currentTimeMillis()
                val actorName = myDisplayName.ifBlank { myUsername.ifBlank { "Kunde" } }
                val sysMsg = hashMapOf<String, Any>(
                    "sender" to "Ticket-System",
                    "senderUid" to "system",
                    "isSystemMessage" to true,
                    "text" to "🔒 Ticket #${ticket.ticketNumber} wurde von $actorName geschlossen.",
                    "timestamp" to now,
                    "status" to 1,
                    "ticketId" to ticket.ticketId,
                    "ticketNumber" to ticket.ticketNumber
                )
                db.collection(SupportTicket.COLLECTION).document(ticket.ticketId)
                    .collection("messages").add(sysMsg)

                val updates = hashMapOf<String, Any>(
                    "status" to SupportTicket.STATUS_CLOSED,
                    "closedAt" to now,
                    "closedBy" to actorName,
                    "closedReason" to "manual_customer",
                    "autoClosed" to false,
                    "updatedAt" to now,
                    "lastMessageText" to "🔒 Ticket geschlossen",
                    "lastMessageSender" to "Ticket-System",
                    "lastMessageSenderUid" to "system",
                    "lastMessageTimestamp" to now,
                    "unreadByCustomer" to 0,
                    "unreadByAdmin" to 0
                )
                db.collection(SupportTicket.COLLECTION).document(ticket.ticketId)
                    .set(updates, SetOptions.merge())
                    .addOnSuccessListener {
                        if (chatId.isNotBlank()) {
                            db.collection("direct_chats").document(chatId).set(
                                mapOf(
                                    "activeTicketId" to "",
                                    "activeTicketStatus" to SupportTicket.STATUS_CLOSED,
                                    "lastMessageText" to "Ticket #${ticket.ticketNumber} geschlossen",
                                    "lastMessageTimestamp" to now
                                ),
                                SetOptions.merge()
                            )
                        }
                        viewingHistoryTicketId = null
                        activeOpenTicket = null
                        ticketMessagesListener?.remove()
                        ticketMessagesListener = null
                        subscribedTicketId = null
                        messages.clear()
                        adapter.notifyDataSetChanged()
                        updateTicketBannerUi()
                        Toast.makeText(this, "Ticket #${ticket.ticketNumber} geschlossen", Toast.LENGTH_SHORT).show()
                    }
                    .addOnFailureListener { e ->
                        Toast.makeText(this, "Ticket konnte nicht geschlossen werden: ${e.message}", Toast.LENGTH_LONG).show()
                    }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun exitHistoryViewToActiveTicket() {
        viewingHistoryTicketId = null
        val openTicket = activeOpenTicket?.takeIf { !it.isClosed }
        if (openTicket != null) {
            subscribeToTicketMessages(openTicket.ticketId)
        } else {
            ticketMessagesListener?.remove()
            ticketMessagesListener = null
            subscribedTicketId = null
            messages.clear()
            messages.addAll(pendingUploads)
            adapter.notifyDataSetChanged()
        }
        updateTicketBannerUi()
    }

    private fun updateTicketBannerUi() {
        if (!isKundenserviceChat) return
        val now = System.currentTimeMillis()
        val density = resources.displayMetrics.density
        val histId = viewingHistoryTicketId
        val displayedTicket = when {
            histId == SupportTicket.LEGACY_HISTORY_ID -> null
            histId != null -> customerTickets.find { it.ticketId == histId }
            else -> activeOpenTicket
        }
        if (::adapter.isInitialized) {
            val nextAssigned = displayedTicket?.assignedTo?.trim() ?: ""
            if (adapter.activeTicketAssignedTo != nextAssigned) {
                adapter.activeTicketAssignedTo = nextAssigned
                adapter.notifyDataSetChanged()
            }
        }

        val inClosedHistory = isViewingClosedHistory()
        findViewById<View>(R.id.layoutInput).visibility = if (inClosedHistory) View.GONE else View.VISIBLE
        layoutClosedTicketBar.visibility = if (inClosedHistory) View.VISIBLE else View.GONE

        val badgeBg = GradientDrawable().apply {
            cornerRadius = 10f * density
        }

        when {
            histId == SupportTicket.LEGACY_HISTORY_ID -> {
                badgeBg.setColor(android.graphics.Color.parseColor("#6B7280"))
                tvTicketBadge.background = badgeBg
                tvTicketBadge.text = "ARCHIV"
                tvTicketBannerText.text = "Älterer Chat-Verlauf (vor Ticketsystem)"
                btnTicketBannerAction.text = "Neues Ticket"
                tvClosedTicketInfo.text = "Älterer Chat-Verlauf (Nur Ansicht)"
                btnStartNewTicketFromHistory.text = if (activeOpenTicket != null) "Aktives Ticket" else "Neues Ticket"
                layoutTicketBannerCountdown.visibility = View.GONE
            }
            histId != null && displayedTicket != null -> {
                badgeBg.setColor(displayedTicket.statusBadgeColor())
                tvTicketBadge.background = badgeBg
                tvTicketBadge.text = displayedTicket.statusLabel().uppercase(Locale.GERMANY)
                tvTicketBannerText.text = "Historie: #${displayedTicket.ticketNumber}"
                btnTicketBannerAction.text = if (activeOpenTicket != null) "Aktives Ticket" else "Neues Ticket"
                tvClosedTicketInfo.text = if (displayedTicket.autoClosed || displayedTicket.closedReason == SupportTicket.AUTO_CLOSE_REASON) {
                    "Ticket #${displayedTicket.ticketNumber} automatisch nach 48 Std. geschlossen (Nur Ansicht)"
                } else {
                    "Ticket #${displayedTicket.ticketNumber} ist geschlossen (Nur Ansicht)"
                }
                btnStartNewTicketFromHistory.text = if (activeOpenTicket != null) "Aktives Ticket" else "Neues Ticket"
                layoutTicketBannerCountdown.visibility = View.GONE
            }
            displayedTicket != null -> {
                badgeBg.setColor(displayedTicket.statusBadgeColor())
                tvTicketBadge.background = badgeBg
                tvTicketBadge.text = displayedTicket.statusLabel().uppercase(Locale.GERMANY)
                tvTicketBannerText.text = if (displayedTicket.assignedTo.isNotBlank()) {
                    "Ticket #${displayedTicket.ticketNumber} · ${displayedTicket.assignedTo}"
                } else {
                    "Ticket #${displayedTicket.ticketNumber}"
                }
                btnTicketBannerAction.text = "Historie (${customerTickets.size})"
                if (!displayedTicket.isClosed && !displayedTicket.isExpiredByInactivity(now)) {
                    layoutTicketBannerCountdown.visibility = View.VISIBLE
                    pbTicketBannerCountdown.max = SupportTicket.AUTO_CLOSE_SECONDS
                    pbTicketBannerCountdown.progress = displayedTicket.remainingSeconds(now)
                    tvTicketBannerCountdownTime.text = SupportTicket.formatRemainingCountdown(displayedTicket.remainingMs(now))
                } else {
                    layoutTicketBannerCountdown.visibility = View.GONE
                }
            }
            else -> {
                badgeBg.setColor(android.graphics.Color.parseColor("#DC2626"))
                tvTicketBadge.background = badgeBg
                tvTicketBadge.text = "NEU"
                tvTicketBannerText.text = "Neues Ticket – startet ab deiner 1. Nachricht"
                btnTicketBannerAction.text = if (customerTickets.isNotEmpty() || hasLegacyMessages) "Historie (${customerTickets.size})" else "Menü"
                layoutTicketBannerCountdown.visibility = View.GONE
            }
        }
    }

    private fun showKundenserviceTicketMenu() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_kundenservice_ticket_menu, null)

        val tvNum = view.findViewById<TextView>(R.id.tvTicketMenuNumber)
        val tvBadge = view.findViewById<TextView>(R.id.tvTicketMenuStatusBadge)
        val tvSubj = view.findViewById<TextView>(R.id.tvTicketMenuSubject)
        val layoutMenuCountdown = view.findViewById<View>(R.id.layoutTicketMenuCountdown)
        val tvMenuRemaining = view.findViewById<TextView>(R.id.tvTicketMenuCountdownRemaining)
        val tvMenuExpiresAt = view.findViewById<TextView>(R.id.tvTicketMenuExpiresAt)
        val pbMenuCountdown = view.findViewById<ProgressBar>(R.id.pbTicketMenuCountdown)
        val tvMenuExact = view.findViewById<TextView>(R.id.tvTicketMenuCountdownExact)
        val tvMenuHint = view.findViewById<TextView>(R.id.tvTicketMenuCountdownHint)
        val optClose = view.findViewById<TextView>(R.id.optionCloseTicket)
        val divClose = view.findViewById<View>(R.id.dividerCloseTicket)
        val optHistory = view.findViewById<TextView>(R.id.optionLoadTicketHistory)
        val optBackActive = view.findViewById<TextView>(R.id.optionBackToActiveTicket)
        val divBackActive = view.findViewById<View>(R.id.dividerBackToActive)
        val optProfile = view.findViewById<TextView>(R.id.optionViewKsProfile)
        val switchEmailCopy = view.findViewById<SwitchCompat>(R.id.switchTicketEmailCopy)
        val tvEmailCopySub = view.findViewById<TextView>(R.id.tvTicketEmailCopySubtitle)
        val btnCloseSheet = view.findViewById<ImageButton>(R.id.btnCloseTicketMenu)

        val updateEmailSub: () -> Unit = {
            tvEmailCopySub?.text = if (myEmail.isNotBlank()) {
                "Jede Kundenservice-Nachricht wird automatisch zusätzlich an $myEmail gesendet."
            } else {
                "Keine E-Mail-Adresse im Konto hinterlegt."
            }
        }
        updateEmailSub()
        switchEmailCopy?.let { sw ->
            sw.setOnCheckedChangeListener(null)
            sw.isChecked = ksEmailCopyEnabled
            sw.setOnCheckedChangeListener { _, isChecked ->
                if (isChecked && myEmail.isBlank()) {
                    sw.setOnCheckedChangeListener(null)
                    sw.isChecked = false
                    sw.setOnCheckedChangeListener(null)
                    Toast.makeText(this, "Bitte zuerst eine E-Mail-Adresse im Konto hinterlegen.", Toast.LENGTH_LONG).show()
                    dialog.dismiss()
                    return@setOnCheckedChangeListener
                }
                ksEmailCopyEnabled = isChecked
                if (myUid.isNotBlank()) {
                    getSharedPreferences("user_data", Context.MODE_PRIVATE)
                        .edit().putBoolean("ks_email_copy_$myUid", isChecked).apply()
                    db.collection("users").document(myUid)
                        .set(
                            mapOf(
                                "kundenserviceEmailCopy" to isChecked,
                                "kundenserviceEmailCopyUpdatedAt" to System.currentTimeMillis()
                            ),
                            SetOptions.merge()
                        )
                }
                val openTk = activeOpenTicket?.takeIf { !it.isClosed }
                if (openTk != null) {
                    db.collection(SupportTicket.COLLECTION).document(openTk.ticketId)
                        .set(
                            mapOf(
                                "emailCopyEnabled" to isChecked,
                                "customerEmail" to myEmail
                            ),
                            SetOptions.merge()
                        )
                }
                Toast.makeText(
                    this,
                    if (isChecked) "E-Mail-Kopie aktiviert: Antworten gehen auch an $myEmail."
                    else "Automatische E-Mail-Kopie deaktiviert.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        val renderMenuState: () -> Unit = {
            val now = System.currentTimeMillis()
            val current = activeOpenTicket?.takeIf { !it.isClosed && !it.isExpiredByInactivity(now) }
            val badgeBg = GradientDrawable().apply { cornerRadius = 10f * resources.displayMetrics.density }

            if (current != null) {
                tvNum.text = "Aktives Ticket #${current.ticketNumber}"
                tvBadge.text = current.statusLabel()
                badgeBg.setColor(current.statusBadgeColor())
                tvBadge.background = badgeBg
                tvSubj.text = current.subject.ifBlank { current.lastMessageText.ifBlank { "Offene Kundenservice-Anfrage" } }
                optClose.visibility = View.VISIBLE
                divClose.visibility = View.VISIBLE

                val remMs = current.remainingMs(now)
                val expMs = current.expiresAtMs()
                layoutMenuCountdown.visibility = View.VISIBLE
                pbMenuCountdown.max = SupportTicket.AUTO_CLOSE_SECONDS
                pbMenuCountdown.progress = current.remainingSeconds(now)
                tvMenuRemaining.text = "Noch ${SupportTicket.formatRemainingCountdown(remMs)}"
                tvMenuExpiresAt.text = "bis ${SupportTicket.formatExpiresAtCompact(expMs)}"
                tvMenuExact.text = "Ablauf der 48 Stunden: ${SupportTicket.formatExpiresAtFull(expMs)}"
                tvMenuHint.text = "Schreibst du oder der Kundenservice eine neue Nachricht, startet der 48-Stunden-Countdown wieder von vorn."
            } else {
                tvNum.text = "Kein offenes Ticket"
                tvBadge.text = "Bereit"
                badgeBg.setColor(android.graphics.Color.parseColor("#6B7280"))
                tvBadge.background = badgeBg
                tvSubj.text = "Sobald du eine Nachricht schreibst, wird automatisch ein neues Ticket eröffnet."
                optClose.visibility = View.GONE
                divClose.visibility = View.GONE
                layoutMenuCountdown.visibility = View.GONE
            }
        }
        renderMenuState()
        activeMenuCountdownUpdater = renderMenuState
        dialog.setOnDismissListener {
            if (activeMenuCountdownUpdater === renderMenuState) {
                activeMenuCountdownUpdater = null
            }
        }

        val current = activeOpenTicket?.takeIf { !it.isClosed }
        val totalHist = customerTickets.size + if (hasLegacyMessages) 1 else 0
        optHistory.text = if (totalHist > 0) "Ticket-Historie laden ($totalHist)" else "Ticket-Historie laden"

        if (viewingHistoryTicketId != null) {
            optBackActive.visibility = View.VISIBLE
            divBackActive.visibility = View.VISIBLE
            optBackActive.text = if (current != null) "Zurück zu Ticket #${current.ticketNumber}" else "Neues Ticket starten"
        }

        optClose.setOnClickListener {
            dialog.dismiss()
            closeCurrentTicket()
        }
        optHistory.setOnClickListener {
            dialog.dismiss()
            showTicketHistorySheet()
        }
        optBackActive.setOnClickListener {
            dialog.dismiss()
            exitHistoryViewToActiveTicket()
        }
        val optServiceBot = view.findViewById<TextView>(R.id.optionOpenServiceBotAndSurveys)
        val tvBuildStand = view.findViewById<TextView>(R.id.tvTicketMenuBuildStand)
        tvBuildStand?.text = UnifiedSupportBotManager.APP_STAND_LABEL
        optServiceBot?.setOnClickListener {
            dialog.dismiss()
            val prefs = getSharedPreferences("user_data", Context.MODE_PRIVATE)
            val displayName = prefs.getString("username", "") ?: ""
            UnifiedSupportBotManager.showBotAndSurveysSheet(
                activity = this,
                db = db,
                myUid = myUid,
                myName = displayName,
                activeTicket = activeOpenTicket
            ) { msgText ->
                etMessage.setText(msgText)
                sendMessage()
            }
        }
        optProfile.setOnClickListener {
            dialog.dismiss()
            MenuHelper.showOtherUserProfile(this, targetUser, this)
        }
        btnCloseSheet.setOnClickListener { dialog.dismiss() }

        dialog.setContentView(view)
        dialog.show()
    }

    private fun showTicketHistorySheet() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_ticket_history_list, null)
        val rv = view.findViewById<RecyclerView>(R.id.rvTicketHistory)
        val tvEmpty = view.findViewById<TextView>(R.id.tvNoTickets)
        view.findViewById<ImageButton>(R.id.btnCloseTicketHistory).setOnClickListener { dialog.dismiss() }

        val displayList = mutableListOf<SupportTicket>()
        val rebuildList: () -> Unit = {
            displayList.clear()
            displayList.addAll(customerTickets)
            if (hasLegacyMessages) {
                displayList.add(
                    SupportTicket(
                        ticketId = SupportTicket.LEGACY_HISTORY_ID,
                        ticketNumber = "Älterer Verlauf",
                        status = SupportTicket.STATUS_CLOSED,
                        subject = "Nachrichten vor Einführung des Ticket-Systems",
                        isLegacyHistory = true
                    )
                )
            }
            if (displayList.isEmpty()) {
                tvEmpty.visibility = View.VISIBLE
                rv.visibility = View.GONE
            } else {
                tvEmpty.visibility = View.GONE
                rv.visibility = View.VISIBLE
            }
        }
        rebuildList()

        rv.layoutManager = LinearLayoutManager(this)
        val currentShownId = viewingHistoryTicketId ?: activeOpenTicket?.ticketId
        val histAdapter = SupportTicketHistoryAdapter(displayList, currentShownId) { chosen ->
            dialog.dismiss()
            if (chosen.isLegacyHistory) {
                viewingHistoryTicketId = SupportTicket.LEGACY_HISTORY_ID
                loadLegacyHistoryMessages()
                updateTicketBannerUi()
            } else if (!chosen.isClosed && chosen.ticketId == activeOpenTicket?.ticketId) {
                viewingHistoryTicketId = null
                subscribeToTicketMessages(chosen.ticketId)
                updateTicketBannerUi()
            } else {
                viewingHistoryTicketId = chosen.ticketId
                subscribeToTicketMessages(chosen.ticketId)
                updateTicketBannerUi()
                Toast.makeText(this, "Ticket #${chosen.ticketNumber} geladen", Toast.LENGTH_SHORT).show()
            }
        }
        rv.adapter = histAdapter
        activeHistoryAdapter = histAdapter
        val refreshHist: () -> Unit = {
            rebuildList()
            histAdapter.notifyDataSetChanged()
        }
        activeHistoryRefresh = refreshHist
        dialog.setOnDismissListener {
            if (activeHistoryAdapter === histAdapter) activeHistoryAdapter = null
            if (activeHistoryRefresh === refreshHist) activeHistoryRefresh = null
        }

        dialog.setContentView(view)
        dialog.show()
    }

    private class SupportTicketHistoryAdapter(
        private val items: List<SupportTicket>,
        private val activeDisplayedId: String?,
        private val onClick: (SupportTicket) -> Unit
    ) : RecyclerView.Adapter<SupportTicketHistoryAdapter.VH>() {

        private val dateFmt = SimpleDateFormat("dd.MM.yyyy · HH:mm", Locale.GERMANY)

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val tvNumber: TextView = v.findViewById(R.id.tvItemTicketNumber)
            val tvStatus: TextView = v.findViewById(R.id.tvItemTicketStatus)
            val tvSubject: TextView = v.findViewById(R.id.tvItemTicketSubject)
            val tvMeta: TextView = v.findViewById(R.id.tvItemTicketMeta)
            val tvActiveHint: TextView = v.findViewById(R.id.tvItemTicketActiveHint)
            val layoutCountdown: View = v.findViewById(R.id.layoutItemTicketCountdown)
            val tvCountdownText: TextView = v.findViewById(R.id.tvItemTicketCountdownText)
            val tvExpiresAt: TextView = v.findViewById(R.id.tvItemTicketExpiresAt)
            val pbCountdown: ProgressBar = v.findViewById(R.id.pbItemTicketCountdown)
        }

        fun notifyCountdownTick() {
            if (items.isNotEmpty()) {
                notifyItemRangeChanged(0, items.size, "TICK_COUNTDOWN")
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_support_ticket, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int, payloads: MutableList<Any>) {
            if (payloads.contains("TICK_COUNTDOWN")) {
                bindCountdown(holder, items[position], System.currentTimeMillis())
                return
            }
            super.onBindViewHolder(holder, position, payloads)
        }

        private fun bindCountdown(holder: VH, t: SupportTicket, now: Long) {
            if (!t.isClosed && !t.isLegacyHistory && !t.isExpiredByInactivity(now)) {
                holder.layoutCountdown.visibility = View.VISIBLE
                holder.pbCountdown.max = SupportTicket.AUTO_CLOSE_SECONDS
                holder.pbCountdown.progress = t.remainingSeconds(now)
                holder.tvCountdownText.text = "⏱ Noch ${SupportTicket.formatRemainingCountdown(t.remainingMs(now))}"
                holder.tvExpiresAt.text = "bis ${SupportTicket.formatExpiresAtCompact(t.expiresAtMs())}"
            } else {
                holder.layoutCountdown.visibility = View.GONE
            }
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val t = items[position]
            val now = System.currentTimeMillis()
            val density = holder.itemView.resources.displayMetrics.density
            holder.tvNumber.text = if (t.isLegacyHistory) t.ticketNumber else "#${t.ticketNumber}"
            holder.tvSubject.text = t.subject.ifBlank { t.lastMessageText.ifBlank { "Kundenservice-Anfrage" } }

            val badgeBg = GradientDrawable().apply {
                cornerRadius = 10f * density
                setColor(if (t.isLegacyHistory) android.graphics.Color.parseColor("#6B7280") else t.statusBadgeColor())
            }
            holder.tvStatus.background = badgeBg
            holder.tvStatus.text = if (t.isLegacyHistory) "Archiv" else t.statusLabel()

            val ts = if (t.updatedAt > 0L) t.updatedAt else t.createdAt
            val metaParts = mutableListOf<String>()
            if (ts > 0L) metaParts.add(dateFmt.format(Date(ts)))
            if (t.messageCount > 0) metaParts.add("${t.messageCount} Nachr.")
            if (t.isClosed) {
                if (t.autoClosed || t.closedReason == SupportTicket.AUTO_CLOSE_REASON) {
                    metaParts.add("automatisch geschlossen (48 Std.)")
                } else if (t.closedBy.isNotBlank()) {
                    metaParts.add("geschlossen von ${t.closedBy}")
                }
            }
            holder.tvMeta.text = metaParts.joinToString(" • ").ifBlank { "Tippen zum Laden" }

            holder.tvActiveHint.visibility = if (t.ticketId == activeDisplayedId) View.VISIBLE else View.GONE
            bindCountdown(holder, t, now)
            holder.itemView.setOnClickListener { onClick(t) }
        }

        override fun getItemCount(): Int = items.size
    }
}
