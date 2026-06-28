package com.example.fitnesskindv6

import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.firebase.Firebase
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.firestore
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.storage
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.io.File
import java.io.IOException

import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class DirectChatActivity : AppCompatActivity() {

    private val db: FirebaseFirestore = Firebase.firestore
    private val storage: FirebaseStorage = Firebase.storage
    private val localDb by lazy { AppDatabase.getDatabase(this) }

    private var myUsername: String = ""
    private var targetUsername: String = ""
    private var targetProfileName: String = ""
    private var chatId: String = ""
    private var isGroup: Boolean = false

    private var mediaRecorder: MediaRecorder? = null
    private var audioFilePath: String = ""
    private var isRecording = false

    private lateinit var rvChat: RecyclerView
    private lateinit var rvReactions: RecyclerView
    private lateinit var etMessage: android.widget.EditText
    private lateinit var btnSend: ImageButton
    private lateinit var btnMic: ImageButton
    private lateinit var btnAttach: ImageButton
    private lateinit var llMediaPreview: LinearLayout
    private lateinit var svMediaPreview: View
    private lateinit var tvTitle: TextView
    private lateinit var tvChatStatusHint: TextView

    private val messages: MutableList<ChatMessage> = mutableListOf()
    private lateinit var adapter: ChatAdapter
    private val selectedMedia: MutableList<Uri> = mutableListOf()

    private val pickMediaLauncher: ActivityResultLauncher<Intent> = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val data = result.data
            if (data?.clipData != null) {
                for (i in 0 until data.clipData!!.itemCount) {
                    addMediaToPreview(data.clipData!!.getItemAt(i).uri)
                }
            } else if (data?.data != null) {
                addMediaToPreview(data.data!!)
            }
        }
    }

    private val speechLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val spokenText = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.get(0)
            spokenText?.let {
                etMessage.setText(it)
            }
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            // Permission granted, you can start recording if needed or just wait for the next tap
        } else {
            Toast.makeText(this, "Mikrofon-Berechtigung wird für Audio-Nachrichten benötigt", Toast.LENGTH_SHORT).show()
        }
    }

    private fun startAudioRecording() {
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
            return
        }

        audioFilePath = "${externalCacheDir?.absolutePath}/audio_msg_${System.currentTimeMillis()}.mp3"
        mediaRecorder = (if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            MediaRecorder(this)
        } else {
            MediaRecorder()
        }).apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setOutputFile(audioFilePath)
            try {
                prepare()
                start()
                isRecording = true
                tvChatStatusHint.apply {
                    text = "Aufnahme läuft..."
                    visibility = View.VISIBLE
                }
                btnMic.setColorFilter(ContextCompat.getColor(this@DirectChatActivity, R.color.selected_red))
            } catch (e: IOException) {
                e.printStackTrace()
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (isRecording) {
            stopAudioRecording(shouldSend = false)
        }
    }

    private fun stopAudioRecording(shouldSend: Boolean) {
        if (!isRecording) return
        try {
            mediaRecorder?.apply {
                stop()
                release()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        mediaRecorder = null
        isRecording = false
        btnMic.clearColorFilter()
        tvChatStatusHint.visibility = View.GONE

        if (shouldSend) {
            uploadAudioMessage(audioFilePath)
        } else {
            File(audioFilePath).delete()
            Toast.makeText(this, "Aufnahme abgebrochen", Toast.LENGTH_SHORT).show()
        }
    }

    private fun uploadAudioMessage(filePath: String) {
        val file = File(filePath)
        if (!file.exists()) return

        val uri = Uri.fromFile(file)
        val storageFolder = if (isGroup) "group_audio" else "chat_audio"
        val ref = storage.reference.child("$storageFolder/$chatId/${file.name}")

        lifecycleScope.launch {
            try {
                ref.putFile(uri).await()
                val downloadUrl = ref.downloadUrl.await().toString()
                sendDirectMessage("", audioUrl = downloadUrl)
            } catch (e: Exception) {
                Toast.makeText(this@DirectChatActivity, "Fehler beim Hochladen des Audios: ${e.message}", Toast.LENGTH_SHORT).show()
                file.delete()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        adapter.release()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_direct_chat)
        enableEdgeToEdge()
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.directChatRoot)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val imeInsets = insets.getInsets(WindowInsetsCompat.Type.ime())
            
            findViewById<View>(R.id.chatHeader).setPadding(0, systemBars.top, 0, 0)
            
            val bottomPadding = if (imeInsets.bottom > 0) imeInsets.bottom else systemBars.bottom
            findViewById<View>(R.id.directInputArea).setPadding(0, 0, 0, bottomPadding)

            insets
        }

        targetUsername = intent.getStringExtra("targetUsername") ?: ""
        targetProfileName = intent.getStringExtra("targetProfileName") ?: "Chat"
        val passedChatId = intent.getStringExtra("chatId") ?: ""
        isGroup = intent.getBooleanExtra("isGroup", false)

        rvChat = findViewById(R.id.rvDirectChat)
        rvReactions = findViewById(R.id.rvChatWelcomeReactions)
        etMessage = findViewById(R.id.etDirectMessage)
        btnSend = findViewById(R.id.btnDirectSend)
        btnMic = findViewById(R.id.btnDirectMic)
        btnAttach = findViewById(R.id.btnDirectAttach)
        llMediaPreview = findViewById(R.id.llDirectMediaPreview)
        svMediaPreview = findViewById(R.id.svDirectMediaPreview)
        tvTitle = findViewById(R.id.tvChatTitle)
        tvChatStatusHint = findViewById(R.id.tvChatStatusHint)

        tvTitle.text = targetProfileName

        adapter = ChatAdapter(messages, {}, { /* handle long click for reactions */ })
        rvChat.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        rvChat.adapter = adapter

        findViewById<ImageButton>(R.id.btnBackChat).setOnClickListener { finish() }

        lifecycleScope.launch {
            val currentUser = localDb.userDao().getCurrentUser()
            if (currentUser != null) {
                myUsername = currentUser.username
                chatId = if (isGroup && passedChatId.isNotEmpty()) passedChatId
                else (if (myUsername < targetUsername) "${myUsername}_$targetUsername" else "${targetUsername}_$myUsername")
                
                if (!currentUser.isMember && targetUsername != "FitnessKind") {
                    findViewById<View>(R.id.directInputArea).visibility = View.GONE
                    Toast.makeText(this@DirectChatActivity, "Nur für Mitglieder verfügbar", Toast.LENGTH_SHORT).show()
                }

                loadMessages()
            }
        }

        btnSend.setOnClickListener {
            val text = etMessage.text.toString().trim()
            if (text.isNotEmpty() || selectedMedia.isNotEmpty()) {
                if (selectedMedia.isNotEmpty()) {
                    try {
                        for (uri in selectedMedia) {
                            contentResolver.openInputStream(uri)?.close() ?: throw Exception("Bild nicht lesbar")
                        }
                    } catch (e: Exception) {
                        Toast.makeText(this, "Fehler beim Laden der Bilder: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                        return@setOnClickListener
                    }
                }
                sendDirectMessage(text)
            }
        }

        btnMic.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startAudioRecording()
                    btnMic.performClick()
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val wasRecording = isRecording
                    stopAudioRecording(shouldSend = true)
                    if (wasRecording) {
                        Toast.makeText(this, "Audio gesendet", Toast.LENGTH_SHORT).show()
                    }
                    true
                }
                else -> false
            }
        }

        etMessage.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (s.isNullOrEmpty()) {
                    btnSend.visibility = View.GONE
                    btnMic.visibility = View.VISIBLE
                } else {
                    btnSend.visibility = View.VISIBLE
                    btnMic.visibility = View.GONE
                }
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })

        tvTitle.setOnClickListener {
            showChatInfoMenu()
        }

        btnAttach.setOnClickListener {
            val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
            pickMediaLauncher.launch(intent)
        }
    }

    private fun addMediaToPreview(uri: Uri) {
        selectedMedia.add(uri)
        svMediaPreview.visibility = View.VISIBLE
        val size = (80 * resources.displayMetrics.density).toInt()
        val iv = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(size, size).apply { 
                marginEnd = (8 * resources.displayMetrics.density).toInt()
            }
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageURI(uri)
            setOnClickListener {
                selectedMedia.remove(uri)
                llMediaPreview.removeView(this)
                if (selectedMedia.isEmpty()) svMediaPreview.visibility = View.GONE
            }
        }
        llMediaPreview.addView(iv)
    }

    private fun loadMessages() {
        val collection = if (isGroup) db.collection("groups").document(chatId).collection("messages")
        else db.collection("direct_chats").document(chatId).collection("messages")

        collection.orderBy("timestamp", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, e ->
                if (e != null || snapshot == null) return@addSnapshotListener
                messages.clear()
                for (doc in snapshot.documents) {
                    val msg = doc.toObject(ChatMessage::class.java)
                    if (msg != null) {
                        msg.id = doc.id
                        msg.isUser = (msg.sender == myUsername)
                        messages.add(msg)
                    }
                }
                adapter.notifyDataSetChanged()
                rvChat.scrollToPosition(messages.size - 1)
                
                if (messages.isEmpty() && !isGroup) {
                    showWelcomeReactions()
                } else {
                    rvReactions.visibility = View.GONE
                }
                
                markMessagesAsRead()
            }
    }

    private fun showWelcomeReactions() {
        rvReactions.visibility = View.VISIBLE
        val reactions = listOf("👋", "🔥", "💪", "🚀", "🏋️")
        rvReactions.layoutManager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        rvReactions.adapter = object : RecyclerView.Adapter<ReactionVH>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ReactionVH =
                ReactionVH(layoutInflater.inflate(R.layout.item_chat_welcome_reaction, parent, false))
            override fun onBindViewHolder(holder: ReactionVH, position: Int) {
                holder.tvEmoji.text = reactions[position]
                holder.itemView.setOnClickListener { sendDirectMessage(reactions[position]) }
            }
            override fun getItemCount() = reactions.size
        }
    }

    class ReactionVH(view: View) : RecyclerView.ViewHolder(view) {
        val tvEmoji: TextView = view.findViewById(R.id.tvReactionEmoji)
    }

    private fun showChatInfoMenu() {
        if (isGroup) {
            showGroupInfoMenu()
        } else {
            lifecycleScope.launch {
                try {
                    val userDoc = db.collection("users").document(targetUsername).get().await()
                    val profile = userDoc.toObject(UserProfile::class.java)
                    if (profile != null) {
                        val bottomSheet = OtherUserProfileBottomSheet(profile)
                        bottomSheet.show(supportFragmentManager, "OtherUserProfileBottomSheet")
                    } else {
                        Toast.makeText(this@DirectChatActivity, "Profil nicht gefunden", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(this@DirectChatActivity, "Fehler beim Laden des Profils", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showGroupInfoMenu() {
        MenuFactory.createStandardMenu(this, R.layout.bottom_group_profile) { view, dialog ->
            val ivGroupPic = view.findViewById<ImageView>(R.id.ivGroupPic)
            val tvGroupName = view.findViewById<TextView>(R.id.tvGroupName)
            val tvGroupCreated = view.findViewById<TextView>(R.id.tvGroupCreated)
            val rvParticipants = view.findViewById<RecyclerView>(R.id.rvGroupParticipants)
            val btnLeave = view.findViewById<Button>(R.id.btnLeaveGroup)
            val btnClose = view.findViewById<Button>(R.id.btnGroupProfileClose)

            tvGroupName.text = targetProfileName
            
            lifecycleScope.launch {
                try {
                    val groupDoc = db.collection("groups").document(chatId).get().await()
                    val members = groupDoc.get("members") as? List<String> ?: emptyList()
                    val created = groupDoc.getLong("createdAt") ?: 0L
                    val groupPic = groupDoc.getString("groupPicUrl") ?: "default_group"

                    val sdf = java.text.SimpleDateFormat("dd. MMMM yyyy", java.util.Locale.GERMAN)
                    tvGroupCreated.text = "Erstellt am ${sdf.format(java.util.Date(created))}"
                    
                    if (groupPic != "default_group") {
                        Glide.with(this@DirectChatActivity)
                            .load(groupPic)
                            .placeholder(R.drawable.ic_community)
                            .circleCrop()
                            .into(ivGroupPic)
                    }

                    val participantProfiles = mutableListOf<UserProfile>()
                    for (username in members) {
                        val userDoc = db.collection("users").document(username).get().await()
                        userDoc.toObject(UserProfile::class.java)?.let { participantProfiles.add(it) }
                    }

                    rvParticipants.layoutManager = LinearLayoutManager(this@DirectChatActivity)
                    rvParticipants.adapter = GroupParticipantAdapter(participantProfiles) { selectedProfile ->
                        dialog.dismiss()
                        val profileSheet = OtherUserProfileBottomSheet(selectedProfile)
                        profileSheet.show(supportFragmentManager, "OtherUserProfileBottomSheet")
                    }
                } catch (e: Exception) {
                    Toast.makeText(this@DirectChatActivity, "Gruppen-Info konnte nicht geladen werden", Toast.LENGTH_SHORT).show()
                }
            }

            btnLeave.setOnClickListener {
                leaveGroup(dialog)
            }
            btnClose.setOnClickListener { dialog.dismiss() }
        }.show()
    }

    private fun leaveGroup(dialog: android.app.Dialog) {
        AlertDialog.Builder(this)
            .setTitle("Gruppe verlassen?")
            .setMessage("Möchtest du wirklich die Gruppe verlassen?")
            .setPositiveButton("Verlassen") { _, _ ->
                lifecycleScope.launch {
                    db.collection("groups").document(chatId)
                        .update("members", FieldValue.arrayRemove(myUsername))
                        .await()
                    dialog.dismiss()
                    finish()
                }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private class GroupParticipantAdapter(
        private val participants: List<UserProfile>,
        private val onClick: (UserProfile) -> Unit
    ) : RecyclerView.Adapter<GroupParticipantAdapter.VH>() {
        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val ivPic: ImageView = v.findViewById(R.id.ivParticipantPic)
            val tvName: TextView = v.findViewById(R.id.tvParticipantName)
            val tvUser: TextView = v.findViewById(R.id.tvParticipantUsername)
        }
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_group_participant, parent, false))
        override fun onBindViewHolder(holder: VH, position: Int) {
            val p = participants[position]
            holder.tvName.text = p.profileName
            holder.tvUser.text = "@${p.username}"
            Glide.with(holder.itemView.context)
                .load(if(p.profilePicUrl == "default") R.drawable.ic_person else p.profilePicUrl)
                .placeholder(R.drawable.ic_person)
                .circleCrop()
                .into(holder.ivPic)
            holder.itemView.setOnClickListener { onClick(p) }
        }
        override fun getItemCount() = participants.size
    }

    private fun markMessagesAsRead() {
        if (isGroup) return
        val unreadMessages = messages.filter { !it.isUser && it.status < 2 }
        if (unreadMessages.isNotEmpty()) {
            val batch = db.batch()
            unreadMessages.forEach { msg ->
                val ref = db.collection("direct_chats").document(chatId).collection("messages").document(msg.id)
                batch.update(ref, "status", 2)
            }
            batch.commit()
        }
    }

    private fun sendDirectMessage(text: String, audioUrl: String? = null) {
        val currentMedia = ArrayList(selectedMedia)
        selectedMedia.clear()
        llMediaPreview.removeAllViews()
        svMediaPreview.isVisible = false
        etMessage.setText("")

        lifecycleScope.launch {
            val uploadedUrls = mutableListOf<String>()
            var anyUploadFailed = false
            val storageFolder = if (isGroup) "group_media" else "chat_media"

            for (uri in currentMedia) {
                try {
                    val ref = storage.reference.child("$storageFolder/$chatId/${System.currentTimeMillis()}_${uri.lastPathSegment}")
                    ref.putFile(uri).await()
                    uploadedUrls.add(ref.downloadUrl.await().toString())
                } catch (e: Exception) {
                    anyUploadFailed = true
                }
            }

            if (anyUploadFailed && uploadedUrls.isEmpty() && text.isEmpty() && audioUrl == null) return@launch

            val messageData = hashMapOf(
                "text" to text,
                "sender" to myUsername,
                "mediaUrls" to uploadedUrls,
                "audioUrl" to (audioUrl ?: ""),
                "timestamp" to System.currentTimeMillis(),
                "status" to 1
            )

            // Delete local audio file after upload if it was an audio message
            if (audioUrl != null) {
                try {
                    val file = File(audioFilePath)
                    if (file.exists()) file.delete()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            val messageCollection = if (isGroup) db.collection("groups").document(chatId).collection("messages")
            else db.collection("direct_chats").document(chatId).collection("messages")

            messageCollection.add(messageData)
                .addOnSuccessListener {
                    if (isGroup) {
                        db.collection("groups").document(chatId)
                            .update("acceptedMembers", FieldValue.arrayUnion(myUsername))
                    } else {
                        lifecycleScope.launch {
                            val otherMsgs = db.collection("direct_chats").document(chatId).collection("messages").whereEqualTo("sender", targetUsername).get().await()
                            val myMsgs = db.collection("direct_chats").document(chatId).collection("messages").whereEqualTo("sender", myUsername).get().await()
                            if (myMsgs.size() == 1 && otherMsgs.size() >= 1) {
                                localDb.notificationDao().insert(
                                    NotificationEntity(
                                        title = "Chat akzeptiert",
                                        message = "Du hast die Chat-Anfrage von $targetProfileName angenommen.",
                                        type = "SUCCESS"
                                    )
                                )
                            }
                        }
                    }
                }
        }
    }
}
