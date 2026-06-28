package com.example.fitnesskindv6

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.firebase.Firebase
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.firestore
import com.google.firebase.storage.storage
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class DirectChatBottomSheet(private val targetUser: UserProfile) : BottomSheetDialogFragment() {

    private val db = Firebase.firestore
    private val storage = Firebase.storage
    private val localDb by lazy { AppDatabase.getDatabase(requireContext()) }
    
    private var myUsername: String = ""
    private var chatId: String = ""

    private lateinit var rvChat: RecyclerView
    private lateinit var etMessage: EditText
    private lateinit var btnSend: ImageButton
    private lateinit var btnAttach: ImageButton
    private lateinit var llMediaPreview: LinearLayout
    private lateinit var svMediaPreview: View
    
    private val messages = mutableListOf<ChatMessage>()
    private lateinit var adapter: ChatAdapter
    private val selectedMedia = mutableListOf<Uri>()

    private val pickMediaLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            if (data?.clipData != null) {
                val count = data.clipData!!.itemCount
                for (i in 0 until count) {
                    addMediaToPreview(data.clipData!!.getItemAt(i).uri)
                }
            } else if (data?.data != null) {
                addMediaToPreview(data.data!!)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NORMAL, R.style.CustomBottomSheetDialogTheme)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.bottom_sheet_direct_chat, container, false)

        view.findViewById<TextView>(R.id.tvChatTitle).text = "Chat mit ${targetUser.profileName}"
        rvChat = view.findViewById(R.id.rvDirectChat)
        etMessage = view.findViewById(R.id.etDirectMessage)
        btnSend = view.findViewById(R.id.btnDirectSend)
        btnAttach = view.findViewById(R.id.btnDirectAttach)
        llMediaPreview = view.findViewById(R.id.llDirectMediaPreview)
        svMediaPreview = view.findViewById(R.id.svDirectMediaPreview)

        adapter = ChatAdapter(messages, {}, {})
        rvChat.layoutManager = LinearLayoutManager(context)
        rvChat.adapter = adapter

        lifecycleScope.launch {
            val currentUser = localDb.userDao().getCurrentUser()
            if (currentUser != null) {
                myUsername = currentUser.username
                chatId = if (myUsername < targetUser.username) "${myUsername}_${targetUser.username}" 
                         else "${targetUser.username}_$myUsername"
                loadMessages()
            }
        }

        btnSend.setOnClickListener {
            val text = etMessage.text.toString().trim()
            if (text.isNotEmpty() || selectedMedia.isNotEmpty()) {
                sendDirectMessage(text)
            }
        }

        btnAttach.setOnClickListener {
            val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
            pickMediaLauncher.launch(intent)
        }

        view.findViewById<View>(R.id.btnCloseChat).setOnClickListener { dismiss() }

        return view
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val dialog = dialog as? BottomSheetDialog
        val bottomSheet = dialog?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
        if (bottomSheet != null) {
            val behavior = BottomSheetBehavior.from(bottomSheet)
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
            behavior.peekHeight = ViewGroup.LayoutParams.MATCH_PARENT
        }
    }

    private fun addMediaToPreview(uri: Uri) {
        selectedMedia.add(uri)
        svMediaPreview.isVisible = true
        val imageView = ImageView(requireContext()).apply {
            layoutParams = LinearLayout.LayoutParams(150, 150).apply { setMargins(8, 0, 8, 0) }
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageURI(uri)
        }
        llMediaPreview.addView(imageView)
    }

    private fun loadMessages() {
        db.collection("direct_chats").document(chatId).collection("messages")
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, e ->
                if (e != null) return@addSnapshotListener
                
                messages.clear()
                snapshot?.documents?.forEach { doc ->
                    val msg = doc.toObject(ChatMessage::class.java)
                    if (msg != null) {
                        msg.id = doc.id
                        msg.isUser = (msg.sender == myUsername)
                        messages.add(msg)
                    }
                }
                adapter.notifyDataSetChanged()
                if (messages.isNotEmpty()) rvChat.scrollToPosition(messages.size - 1)
            }
    }

    private fun sendDirectMessage(text: String) {
        val currentMedia = ArrayList(selectedMedia)
        selectedMedia.clear()
        llMediaPreview.removeAllViews()
        svMediaPreview.isVisible = false
        etMessage.setText("")

        lifecycleScope.launch {
            val uploadedUrls = mutableListOf<String>()
            for (uri in currentMedia) {
                val ref = storage.reference.child("chat_media/${chatId}/${System.currentTimeMillis()}_${uri.lastPathSegment}")
                ref.putFile(uri).await()
                uploadedUrls.add(ref.downloadUrl.await().toString())
            }

            val messageData = hashMapOf(
                "text" to text,
                "sender" to myUsername,
                "mediaUrls" to uploadedUrls,
                "timestamp" to System.currentTimeMillis()
            )
            db.collection("direct_chats").document(chatId).collection("messages").add(messageData)
        }
    }
}
