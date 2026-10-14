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
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class DirectChatActivity : AppCompatActivity() {

    private val db = Firebase.firestore
    private val localDb by lazy { AppDatabase.getDatabase(this) }
    
    private lateinit var targetUser: UserProfile
    private var myUsername: String = ""
    private var chatId: String = ""

    private lateinit var rvMessages: RecyclerView
    private lateinit var etMessage: EditText
    private lateinit var btnSend: ImageButton
    private lateinit var btnMedia: ImageButton
    private lateinit var tvTitle: TextView
    private lateinit var ivAvatar: ImageView
    private lateinit var btnBack: ImageButton
    private lateinit var btnOptions: ImageButton

    private val messages = mutableListOf<ChatMessage>()
    private lateinit var adapter: ChatAdapter

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val imageUri: Uri? = result.data?.data
            imageUri?.let { uploadImageMessage(it) }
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
        isServiceChat = targetUser.username.equals("FitnessKing", ignoreCase = true)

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

        tvTitle.text = targetUser.profileName.ifEmpty { "@${targetUser.username}" }
        
        // Verified badge for Admin or verified users
        findViewById<ImageView>(R.id.ivHeaderVerified).visibility = 
            if (targetUser.isVerified) View.VISIBLE else View.GONE

        if (isServiceChat) {
            btnHistory.visibility = View.GONE
        }
        
        Glide.with(this)
            .load(if (targetUser.profilePicUrl == "default") R.drawable.ic_person else targetUser.profilePicUrl)
            .placeholder(R.drawable.ic_person)
            .circleCrop()
            .into(ivAvatar)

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
        }, { /* Handle reaction or long click */ })
        
        rvMessages.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        rvMessages.adapter = adapter

        lifecycleScope.launch {
            try {
                val currentUser = localDb.userDao().getCurrentUser()
                myUsername = currentUser?.username?.lowercase()?.trim() ?: ""
                adapter.currentUsername = myUsername
                
                setupTypingListener()
                
                // Real-time online status and typing status
                statusListener = db.collection("users").document(targetUser.username.lowercase().trim())
                    .addSnapshotListener { doc, error ->
                        if (error != null || doc == null || !doc.exists()) {
                            tvStatus.visibility = View.GONE
                            return@addSnapshotListener
                        }
                        
                        val isOnline = doc.getBoolean("isOnline") ?: false
                        val typingTo = doc.getString("isTyping")
                        val showStatusSetting = doc.getBoolean("showStatus") ?: false

                        // Check friendship status to show Online/Offline
                        db.collection("friendships")
                            .whereIn("fromUser", listOf(myUsername, targetUser.username))
                            .get()
                            .addOnSuccessListener { friendshipSnapshot ->
                                val isFriend = friendshipSnapshot.documents.any { fDoc ->
                                    val from = fDoc.getString("fromUser")
                                    val to = fDoc.getString("toUser")
                                    val s = fDoc.getString("status")
                                    ((from == myUsername && to == targetUser.username) || (from == targetUser.username && to == myUsername)) && s == "accepted"
                                }

                                // 1. Update Input UI based on friendship status (unless it's Service Chat)
                                if (!isServiceChat) {
                                    if (isFriend) {
                                        findViewById<View>(R.id.layoutInput).visibility = View.VISIBLE
                                        findViewById<View>(R.id.tvPrivacyNote).visibility = View.GONE
                                    } else {
                                        findViewById<View>(R.id.layoutInput).visibility = View.GONE
                                        findViewById<View>(R.id.tvPrivacyNote).visibility = View.VISIBLE
                                    }
                                }

                                // Typing indicator ALWAYS has priority and ignores privacy/friendship for UX
                                if (typingTo != null && typingTo.lowercase().trim() == myUsername.lowercase().trim()) {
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

                // Set myself online when entering chat
                if (myUsername.isNotEmpty()) {
                    db.collection("users").document(myUsername.lowercase().trim())
                        .update("isOnline", true)
                }

                setupChat()
            } catch (e: Exception) {
                Log.e("DirectChatActivity", "Error in lifecycleScope: ${e.message}")
            }
        }

        btnSend.setOnClickListener { sendMessage() }
        btnMedia.setOnClickListener {
            val intent = Intent(Intent.ACTION_PICK)
            intent.type = "image/*"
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
                    updateTypingStatus(myUsername, targetUser.username)
                } else if (isCurrentlyTyping && s?.isEmpty() == true) {
                    updateTypingStatus(myUsername, null)
                }
            }
            override fun afterTextChanged(s: android.text.Editable?) {
                typingRunnable?.let { typingHandler.removeCallbacks(it) }
                typingRunnable = Runnable {
                    updateTypingStatus(myUsername, null)
                }
                typingHandler.postDelayed(typingRunnable!!, 3000)
            }
        })
    }

    private fun updateTypingStatus(myUser: String, target: String?) {
        if (myUser.isEmpty()) return
        isCurrentlyTyping = target != null
        val docRef = db.collection("users").document(myUser.lowercase().trim())
        docRef.update("isTyping", target)
            .addOnFailureListener {
                docRef.set(mapOf("isTyping" to target, "isOnline" to true), com.google.firebase.firestore.SetOptions.merge())
            }
    }

    override fun onDestroy() {
        super.onDestroy()
        statusListener?.remove()
        stopTypingAnimation()
        typingHandler.removeCallbacksAndMessages(null)
        if (myUsername.isNotEmpty()) {
            updateTypingStatus(myUsername, null)
            db.collection("users").document(myUsername.lowercase().trim())
                .update("isOnline", false, "lastActive", System.currentTimeMillis())
        }
    }

    private fun setupChat() {
        if (isServiceChat) {
            db.collection("service_requests")
                .document(myUsername)
                .collection("messages")
                .orderBy("timestamp", Query.Direction.ASCENDING)
                .addSnapshotListener { snapshot, e ->
                    if (e != null) return@addSnapshotListener
                    if (snapshot != null) {
                        messages.clear()
                        for (doc in snapshot.documents) {
                            val msg = doc.toObject(ChatMessage::class.java)
                            if (msg != null) messages.add(msg)
                        }
                        adapter.notifyDataSetChanged()
                        if (messages.isNotEmpty()) {
                            rvMessages.scrollToPosition(messages.size - 1)
                        }
                    }
                }
            return
        }

        chatId = if (myUsername < targetUser.username) "${myUsername}_${targetUser.username}" else "${targetUser.username}_$myUsername"

        // Load local cache first
        lifecycleScope.launch {
            localDb.chatDao().getDirectMessages(chatId).collect { cachedMsgs ->
                if (messages.isEmpty() && cachedMsgs.isNotEmpty()) {
                    messages.clear()
                    messages.addAll(cachedMsgs.map {
                        ChatMessage(
                            text = it.text,
                            sender = it.sender,
                            isUser = (it.sender == myUsername),
                            timestamp = it.timestamp,
                            mediaUrls = it.mediaUrls?.split(",") ?: emptyList()
                        )
                    })
                    adapter.notifyDataSetChanged()
                    rvMessages.scrollToPosition(messages.size - 1)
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
                    for (doc in snapshot.documents) {
                        val msg = doc.toObject(ChatMessage::class.java)
                        if (msg != null) {
                            newMessages.add(msg)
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
                    adapter.notifyDataSetChanged()
                    rvMessages.scrollToPosition(messages.size - 1)
                }
            }
    }

    private fun sendMessage() {
        val text = etMessage.text.toString().trim()
        if (text.isEmpty()) return

        val msg = ChatMessage(
            sender = myUsername,
            text = text,
            timestamp = System.currentTimeMillis()
        )

        etMessage.setText("")

        if (isServiceChat) {
            // Upload to service_requests in the cloud
            db.collection("service_requests")
                .document(myUsername)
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
            .addOnSuccessListener {
                // Benachrichtigung senden
                FcmNotificationSender.sendNotification(
                    toUsername = targetUser.username.lowercase().trim(),
                    type = "message_friend",
                    senderName = myUsername,
                    extraData = mapOf("senderUsername" to myUsername)
                )
            }
            .addOnFailureListener {
                Toast.makeText(this, "Fehler beim Senden", Toast.LENGTH_SHORT).show()
            }
        
        // Update direct_chats main doc for summary
        db.collection("direct_chats").document(chatId).set(mapOf("lastUpdate" to FieldValue.serverTimestamp()))
    }

    private val storage = Firebase.storage

    private fun uploadImageMessage(uri: Uri) {
        val fileName = UUID.randomUUID().toString()
        val path = if (isServiceChat) "service_media/$myUsername/$fileName.jpg" else "chat_media/$chatId/$fileName.jpg"
        val ref = storage.reference.child(path)

        Toast.makeText(this, "Bild wird hochgeladen...", Toast.LENGTH_SHORT).show()

        ref.putFile(uri)
            .addOnSuccessListener {
                ref.downloadUrl.addOnSuccessListener { downloadUri ->
                    sendMediaMessage(downloadUri.toString())
                }
            }
            .addOnFailureListener {
                Toast.makeText(this, "Upload fehlgeschlagen", Toast.LENGTH_SHORT).show()
            }
    }

    private fun sendMediaMessage(url: String) {
        val msg = ChatMessage(
            sender = myUsername,
            text = "",
            mediaUrls = listOf(url),
            timestamp = System.currentTimeMillis()
        )

        if (isServiceChat) {
             db.collection("service_requests")
                .document(myUsername)
                .collection("messages")
                .add(msg)
                .addOnSuccessListener {
                    // Handled by snapshot listener
                }
            return
        }

        db.collection("direct_chats").document(chatId)
            .collection("messages")
            .add(msg)
    }
}
