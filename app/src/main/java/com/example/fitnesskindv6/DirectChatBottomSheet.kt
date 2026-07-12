package com.example.fitnesskindv6

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.firebase.Firebase
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.launch

class DirectChatBottomSheet(private val targetUser: UserProfile) : BottomSheetDialogFragment() {

    private val db = Firebase.firestore
    private val localDb by lazy { AppDatabase.getDatabase(requireContext()) }
    private var myUsername: String = ""
    private var chatId: String = ""

    private lateinit var rvMessages: RecyclerView
    private lateinit var etMessage: EditText
    private lateinit var btnSend: ImageButton
    private lateinit var tvTitle: TextView
    private val messages = mutableListOf<ChatMessage>()
    private lateinit var adapter: ChatAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NORMAL, R.style.CustomBottomSheetDialogTheme)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.bottom_sheet_direct_chat, container, false)

        tvTitle = view.findViewById(R.id.tvChatTitle)
        rvMessages = view.findViewById(R.id.rvDirectChat)
        etMessage = view.findViewById(R.id.etChatMessage)
        btnSend = view.findViewById(R.id.btnSendMessage)
        val btnClose = view.findViewById<Button>(R.id.btnChatClose)

        tvTitle.text = targetUser.profileName.ifEmpty { "@${targetUser.username}" }
        
        // Initialer Adapter mit Dummy-Funktionen
        adapter = ChatAdapter(messages, {}, {}) 
        rvMessages.layoutManager = LinearLayoutManager(context).apply { stackFromEnd = true }
        rvMessages.adapter = adapter

        btnClose.setOnClickListener { dismiss() }

        lifecycleScope.launch {
            val currentUser = localDb.userDao().getCurrentUser()
            myUsername = currentUser?.username ?: ""
            
            // Adapter mit echten Funktionen aktualisieren
            adapter = ChatAdapter(messages, { option ->
                etMessage.setText(option)
                sendMessage()
            }, { /* Long click optional */ })
            rvMessages.adapter = adapter
            
            setupChat()
        }

        btnSend.setOnClickListener { sendMessage() }

        return view
    }

    private fun setupChat() {
        if (myUsername.isEmpty()) return
        
        val users = listOf(myUsername, targetUser.username).sorted()
        chatId = "${users[0]}_${users[1]}"

        db.collection("direct_chats").document(chatId)
            .collection("messages")
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, _ ->
                val newMessages = snapshot?.toObjects(ChatMessage::class.java) ?: emptyList()
                messages.clear()
                
                // Für DirectChat setzen wir isUser basierend auf dem sender Feld
                newMessages.forEach { msg ->
                    msg.isUser = (msg.sender == myUsername)
                    messages.add(msg)
                }
                
                adapter.notifyDataSetChanged()
                rvMessages.scrollToPosition(messages.size - 1)
            }
    }

    private fun sendMessage() {
        val text = etMessage.text.toString().trim()
        if (text.isEmpty() || myUsername.isEmpty()) return

        val msg = hashMapOf(
            "sender" to myUsername,
            "text" to text,
            "timestamp" to System.currentTimeMillis(),
            "status" to 0,
            "isUser" to true
        )

        db.collection("direct_chats").document(chatId)
            .collection("messages")
            .add(msg)
        
        etMessage.text.clear()
    }
}
