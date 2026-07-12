package com.example.fitnesskindv6

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.firebase.Firebase
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.firestore
import com.google.firebase.storage.storage
import kotlinx.coroutines.launch
import java.util.*

class GroupChatActivity : AppCompatActivity() {

    private val db = Firebase.firestore
    private val storage = Firebase.storage
    private val localDb by lazy { AppDatabase.getDatabase(this) }

    private lateinit var groupId: String
    private lateinit var groupName: String
    private var myUsername: String = ""

    private lateinit var rvMessages: RecyclerView
    private lateinit var etMessage: EditText
    private lateinit var btnSend: ImageButton
    private lateinit var btnMedia: ImageButton
    private lateinit var tvTitle: TextView
    private lateinit var tvMembers: TextView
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_group_chat)

        groupId = intent.getStringExtra("GROUP_ID") ?: return finish()
        groupName = intent.getStringExtra("GROUP_NAME") ?: "Gruppe"

        tvTitle = findViewById(R.id.tvGroupTitle)
        tvMembers = findViewById(R.id.tvGroupMembers)
        ivAvatar = findViewById(R.id.ivGroupAvatar)
        rvMessages = findViewById(R.id.rvGroupChat)
        etMessage = findViewById(R.id.etChatMessage)
        btnSend = findViewById(R.id.btnSendMessage)
        btnMedia = findViewById(R.id.btnMedia)
        btnBack = findViewById(R.id.btnBack)

        tvTitle.text = groupName
        
        btnBack.setOnClickListener { finish() }

        adapter = ChatAdapter(messages, { option ->
            etMessage.setText(option)
            sendMessage()
        }, { /* Reaction */ })

        rvMessages.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        rvMessages.adapter = adapter

        lifecycleScope.launch {
            val currentUser = localDb.userDao().getCurrentUser()
            myUsername = currentUser?.username ?: ""
            adapter.currentUsername = myUsername
            setupGroupChat()
        }

        btnSend.setOnClickListener { sendMessage() }
        btnMedia.setOnClickListener {
            val intent = Intent(Intent.ACTION_PICK)
            intent.type = "image/*"
            pickImageLauncher.launch(intent)
        }
    }

    private fun setupGroupChat() {
        db.collection("groups").document(groupId).get().addOnSuccessListener { doc ->
            val members = doc.get("members") as? List<*>
            tvMembers.text = "${members?.size ?: 0} Mitglieder"
            val picUrl = doc.getString("groupPicUrl") ?: "default_group"
            Glide.with(this)
                .load(if (picUrl == "default_group") R.drawable.ic_person else picUrl)
                .placeholder(R.drawable.ic_person)
                .circleCrop()
                .into(ivAvatar)
        }

        db.collection("groups").document(groupId)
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

        db.collection("groups").document(groupId)
            .collection("messages")
            .add(msg)
    }

    private fun uploadImageMessage(uri: Uri) {
        val fileName = UUID.randomUUID().toString()
        val ref = storage.reference.child("group_media/$groupId/$fileName.jpg")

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

        db.collection("groups").document(groupId)
            .collection("messages")
            .add(msg)
    }
}
