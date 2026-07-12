package com.example.fitnesskindv6

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_direct_chat)

        targetUser = intent.getSerializableExtra("TARGET_USER") as? UserProfile ?: return finish()
        isServiceChat = targetUser.username == "FitnessKing"

        tvTitle = findViewById(R.id.tvChatTitle)
        ivAvatar = findViewById(R.id.ivChatAvatar)
        rvMessages = findViewById(R.id.rvDirectChat)
        etMessage = findViewById(R.id.etChatMessage)
        btnSend = findViewById(R.id.btnSendMessage)
        btnMedia = findViewById(R.id.btnMedia)
        btnBack = findViewById(R.id.btnBack)
        btnHistory = findViewById(R.id.btnHistory)

        tvTitle.text = targetUser.profileName.ifEmpty { "@${targetUser.username}" }
        
        // Verified badge for Admin or verified users
        findViewById<ImageView>(R.id.ivHeaderVerified).visibility = 
            if (isServiceChat || targetUser.isVerified) View.VISIBLE else View.GONE

        if (isServiceChat) {
            btnHistory.visibility = View.GONE
        }
        
        Glide.with(this)
            .load(if (targetUser.profilePicUrl == "default") R.drawable.ic_person else targetUser.profilePicUrl)
            .placeholder(R.drawable.ic_person)
            .circleCrop()
            .into(ivAvatar)

        ivAvatar.setOnClickListener {
            val profileBottomSheet = OtherUserProfileBottomSheet.newInstance(targetUser)
            profileBottomSheet.show(supportFragmentManager, "OtherUserProfile")
        }

        btnBack.setOnClickListener { finish() }

        adapter = ChatAdapter(messages, { option ->
            etMessage.setText(option)
            sendMessage()
        }, { /* Handle reaction or long click */ })
        
        rvMessages.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        rvMessages.adapter = adapter

        lifecycleScope.launch {
            val currentUser = localDb.userDao().getCurrentUser()
            myUsername = currentUser?.username ?: ""
            adapter.currentUsername = myUsername
            
            // Real-time online status
            db.collection("users").document(targetUser.username)
                .addSnapshotListener { doc, _ ->
                    val isOnline = doc?.getBoolean("isOnline") ?: false
                    findViewById<TextView>(R.id.tvUserStatus).apply {
                        visibility = if (isOnline) View.VISIBLE else View.GONE
                        text = "Online"
                    }
                }

            setupChat()
        }

        btnSend.setOnClickListener { sendMessage() }
        btnMedia.setOnClickListener {
            val intent = Intent(Intent.ACTION_PICK)
            intent.type = "image/*"
            pickImageLauncher.launch(intent)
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

        db.collection("direct_chats").document(chatId)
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
