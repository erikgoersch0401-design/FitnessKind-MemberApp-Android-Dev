package com.example.fitnesskindv6

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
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
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.firestore
import com.google.firebase.storage.storage
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.*

class GroupChatActivity : AppCompatActivity() {

    private val db = Firebase.firestore
    private val storage = Firebase.storage
    private val localDb by lazy { AppDatabase.getDatabase(this) }

    private lateinit var groupId: String
    private lateinit var groupName: String
    private var myUsername: String = ""
    private var myUid: String = ""
    private var myKey: String = ""

    private fun getSafeKey(uid: String, username: String): String {
        return uid.ifEmpty { username.lowercase().trim() }
    }

    private lateinit var rvMessages: RecyclerView
    private lateinit var etMessage: EditText
    private lateinit var btnSend: ImageButton
    private lateinit var btnMedia: ImageButton
    private lateinit var tvTitle: TextView
    private lateinit var tvMembers: TextView
    private lateinit var ivAvatar: ImageView
    private lateinit var btnBack: ImageButton
    private lateinit var btnGroupInfo: ImageButton

    private var groupOwnerUid: String = ""

    private val messages = mutableListOf<ChatMessage>()
    private val pendingUploads = mutableListOf<ChatMessage>()
    private lateinit var adapter: ChatAdapter
    private lateinit var interactionController: ChatInteractionController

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
        if (result.resultCode == RESULT_OK) {
            val imageUri: Uri? = result.data?.data ?: result.data?.getStringExtra("MEDIA_URI")?.let { Uri.parse(it) }
            imageUri?.let { uri ->
                val intent = Intent(this, MediaPreviewActivity::class.java).apply {
                    putExtra("MEDIA_URI", uri.toString())
                    putExtra("RECIPIENT_NAME", groupName)
                }
                previewLauncher.launch(intent)
            }
        }
    }

    private val previewLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val uriStr = result.data?.getStringExtra("MEDIA_URI") ?: return@registerForActivityResult
            val caption = result.data?.getStringExtra("CAPTION") ?: ""
            val isHd = result.data?.getBooleanExtra("IS_HD", false) ?: false
            val preferredMime = result.data?.getStringExtra("MEDIA_MIME") ?: ""
            val overlayJson = result.data?.getStringExtra("MEDIA_OVERLAY_JSON") ?: ""
            uploadImageMessage(Uri.parse(uriStr), caption, isHd, preferredMime, overlayJson)
        }
    }

    private val pickGroupPicLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val imageUri: Uri? = result.data?.data
            imageUri?.let { uploadGroupPicture(it) }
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
        btnGroupInfo = findViewById(R.id.btnGroupInfo)

        tvTitle.text = groupName
        
        btnBack.setOnClickListener { finish() }

        findViewById<View>(R.id.layoutGroupHeader).setOnClickListener {
            showGroupInfoMenu()
        }

        btnGroupInfo.setOnClickListener {
            showGroupOptionsMenu()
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
                if (groupId.isNotEmpty()) db.collection("groups").document(groupId).collection("messages") else null
            },
            onSendText = { sendMessage() },
            onReaction = { msg, emoji -> toggleMessageReaction(msg, emoji) },
            onAudioRecorded = { file, durationMs -> uploadAudioMessage(file, durationMs) }
        )
        interactionController.attach()

        rvMessages.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        rvMessages.adapter = adapter

        lifecycleScope.launch {
            val currentUser = localDb.userDao().getCurrentUser()
            myUsername = currentUser?.save_username ?: ""
            myUid = currentUser?.uid ?: ""
            myKey = myUid
            adapter.currentUsername = myUsername
            adapter.currentUserUid = myKey
            setupGroupChat()
            markChatAsRead()
        }

        btnMedia.setOnClickListener {
            val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*", "application/pdf"))
            }
            pickImageLauncher.launch(intent)
        }
    }

    private fun setupGroupChat() {
        db.collection("groups").document(groupId).addSnapshotListener { doc, _ ->
            if (doc == null || !doc.exists()) return@addSnapshotListener
            
            groupName = doc.getString("name") ?: "Gruppe"
            tvTitle.text = groupName
            groupOwnerUid = doc.getString("createdByUid") ?: ""

            val members = doc.get("memberUids") as? List<*>
            tvMembers.text = "${members?.size ?: 0} Mitglieder"
            
            val picUrl = doc.getString("groupPicUrl") ?: "default_group"
            val isDefault = picUrl == "default_group" || picUrl == "default" || picUrl.isNullOrEmpty()
            if (isDefault) {
                ivAvatar.setImageResource(R.drawable.ic_person)
                val padding = (10 * resources.displayMetrics.density).toInt()
                ivAvatar.setPadding(padding, padding, padding, padding)
                ivAvatar.imageTintList = android.content.res.ColorStateList.valueOf(ThemeHelper.getColorFromAttr(this@GroupChatActivity, R.attr.text_secondary))
            } else {
                ivAvatar.imageTintList = null
                ivAvatar.colorFilter = null
                ivAvatar.setPadding(0, 0, 0, 0)
                Glide.with(this@GroupChatActivity)
                    .load(picUrl)
                    .placeholder(R.drawable.ic_person)
                    .circleCrop()
                    .into(ivAvatar)
            }
        }

        db.collection("groups").document(groupId)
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
                    markChatAsRead()
                }
            }
    }

    private fun markChatAsRead() {
        if (myKey.isEmpty() || groupId.isEmpty()) return
        db.collection("groups").document(groupId)
            .update(
                "readBy_$myKey", true,
                "unreadCount_$myKey", 0
            )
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
            status = 0, // Sent
            replyToId = reply?.id ?: "",
            replyToSender = reply?.sender ?: "",
            replyToText = reply?.text?.takeIf { it.isNotBlank() } ?: if (reply?.audioUrl?.isNotEmpty() == true) "🎤 Sprachnachricht" else if (reply?.mediaUrls?.isNotEmpty() == true) "📎 Medien" else ""
        )

        etMessage.setText("")
        interactionController.clearReplyTarget()

        db.collection("groups").document(groupId)
            .collection("messages")
            .add(msg)
            .addOnSuccessListener { docRef ->
                // Optionally update status to 1 (Delivered) after Firestore success
                docRef.update("status", 1)
            }

        updateGroupSummary(text, msg.timestamp)
    }

    private fun updateGroupSummary(text: String, timestamp: Long) {
        db.collection("groups").document(groupId).get().addOnSuccessListener { doc ->
            val members = doc.get("memberUids") as? List<*> ?: return@addOnSuccessListener
            
            val summaryData = mutableMapOf<String, Any>(
                "lastUpdate" to FieldValue.serverTimestamp(),
                "lastMessageText" to text,
                "lastMessageSender" to myUsername,
                "lastMessageSenderUid" to myKey,
                "lastMessageTimestamp" to timestamp,
                "readBy_$myKey" to true,
                "unreadCount_$myKey" to 0
            )

            for (member in members) {
                val memberKey = member?.toString() ?: continue
                if (memberKey != myKey) {
                    summaryData["readBy_$memberKey"] = false
                    summaryData["unreadCount_$memberKey"] = FieldValue.increment(1)
                }
            }

            db.collection("groups").document(groupId).set(summaryData, SetOptions.merge())
        }
    }

    private fun toggleMessageReaction(msg: ChatMessage, emoji: String) {
        if (msg.id.isEmpty() || myKey.isEmpty()) return
        val docRef = db.collection("groups").document(groupId).collection("messages").document(msg.id)
        ChatMediaHelper.toggleReaction(docRef, myKey, msg.reactions[myKey], emoji)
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

        // Verwendet chat_images/group_$groupId, damit bestehende Storage-Regeln (Bild/Video/PDF bis 50MB) direkt greifen
        val ref = storage.reference.child("chat_images/group_$groupId/$fileName.$ext")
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

        val ref = storage.reference.child("chat_images/group_$groupId/$fileName")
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
                    db.collection("groups").document(groupId).collection("messages").add(msg)
                        .addOnSuccessListener { it.update("status", 1) }
                    updateGroupSummary("🎤 Sprachnachricht", msg.timestamp)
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

        db.collection("groups").document(groupId)
            .collection("messages")
            .add(msg)
            .addOnSuccessListener { docRef ->
                docRef.update("status", 1)
            }
        
        updateGroupSummary("Medien", msg.timestamp)
    }

    private fun showGroupInfoMenu() {
        MenuFactory.createStandardMenu(this, R.layout.bottom_group_profile) { view, dialog ->
            val ivGroupPic = view.findViewById<ImageView>(R.id.ivGroupPic)
            val tvGroupName = view.findViewById<TextView>(R.id.tvGroupName)
            val tvGroupCreated = view.findViewById<TextView>(R.id.tvGroupCreated)
            val rvParticipants = view.findViewById<RecyclerView>(R.id.rvGroupParticipants)
            val btnLeave = view.findViewById<Button>(R.id.btnLeaveGroup)
            val btnBackInfo = view.findViewById<ImageButton>(R.id.btnBackGroupInfo)

            tvGroupName.text = groupName
            btnBackInfo.setOnClickListener { dialog.dismiss() }

            db.collection("groups").document(groupId).get().addOnSuccessListener { doc ->
                val createdAt = doc.getLong("createdAt") ?: 0L
                val sdf = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMAN)
                tvGroupCreated.text = "Erstellt am ${sdf.format(Date(createdAt))}"
                
                val picUrl = doc.getString("groupPicUrl") ?: "default_group"
                val isDefault = picUrl == "default_group" || picUrl == "default" || picUrl.isNullOrEmpty()
                if (isDefault) {
                    ivGroupPic.setImageResource(R.drawable.ic_community)
                    val padding = (48 * resources.displayMetrics.density).toInt()
                    ivGroupPic.setPadding(padding, padding, padding, padding)
                    ivGroupPic.imageTintList = android.content.res.ColorStateList.valueOf(ThemeHelper.getColorFromAttr(this@GroupChatActivity, R.attr.text_secondary))
                } else {
                    ivGroupPic.imageTintList = null
                    ivGroupPic.colorFilter = null
                    ivGroupPic.setPadding(0, 0, 0, 0)
                    Glide.with(this@GroupChatActivity)
                        .load(picUrl)
                        .placeholder(R.drawable.ic_community)
                        .into(ivGroupPic)
                }

                val memberUids = (doc.get("memberUids") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
                fetchAndDisplayParticipants(memberUids, rvParticipants)
            }

            btnLeave.setOnClickListener {
                confirmLeaveGroup(dialog)
            }
        }.show()
    }

    private fun fetchAndDisplayParticipants(uids: List<String>, rv: RecyclerView) {
        if (uids.isEmpty()) return
        
        lifecycleScope.launch {
            val profiles = mutableListOf<UserProfile>()
            val chunks = uids.chunked(10)
            for (chunk in chunks) {
                val snap = db.collection("users").whereIn("uid", chunk).get().await()
                profiles.addAll(snap.toObjects(UserProfile::class.java))
            }
            rv.layoutManager = LinearLayoutManager(this@GroupChatActivity)
            rv.adapter = GroupParticipantAdapter(profiles)
        }
    }

    private fun confirmLeaveGroup(dialog: com.google.android.material.bottomsheet.BottomSheetDialog? = null) {
        androidx.appcompat.app.AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle("Gruppe verlassen")
            .setMessage("Möchtest du diese Gruppe wirklich verlassen?")
            .setPositiveButton("Verlassen") { _, _ ->
                leaveGroup()
                dialog?.dismiss()
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun leaveGroup() {
        db.runTransaction { transaction ->
            val docRef = db.collection("groups").document(groupId)
            val snapshot = transaction.get(docRef)
            
            val members = (snapshot.get("members") as? List<*>)?.filterIsInstance<String>()?.toMutableList() ?: mutableListOf()
            val memberUids = (snapshot.get("memberUids") as? List<*>)?.filterIsInstance<String>()?.toMutableList() ?: mutableListOf()
            
            members.remove(myUsername.lowercase().trim())
            memberUids.remove(myUid)
            
            if (memberUids.isEmpty()) {
                transaction.delete(docRef)
            } else {
                transaction.update(docRef, "members", members)
                transaction.update(docRef, "memberUids", memberUids)
            }
            null
        }.addOnSuccessListener {
            Toast.makeText(this, "Gruppe verlassen", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun uploadGroupPicture(uri: Uri) {
        val ref = storage.reference.child("group_profiles/$groupId/avatar.jpg")
        Toast.makeText(this, "Profilbild wird aktualisiert...", Toast.LENGTH_SHORT).show()

        ref.putFile(uri).addOnSuccessListener {
            ref.downloadUrl.addOnSuccessListener { downloadUri ->
                db.collection("groups").document(groupId)
                    .update("groupPicUrl", downloadUri.toString())
                    .addOnSuccessListener {
                        Toast.makeText(this, "Gruppenbild aktualisiert", Toast.LENGTH_SHORT).show()
                    }
            }
        }.addOnFailureListener {
            Toast.makeText(this, "Upload fehlgeschlagen", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showGroupOptionsMenu() {
        val options = if (myUid == groupOwnerUid) {
            arrayOf("Name ändern", "Bild ändern", "Teilnehmer hinzufügen", "Gruppe löschen")
        } else {
            arrayOf("Gruppe verlassen")
        }

        androidx.appcompat.app.AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle("Gruppen-Optionen")
            .setItems(options) { _, which ->
                when (options[which]) {
                    "Name ändern" -> showEditNameDialog()
                    "Bild ändern" -> {
                        val intent = Intent(Intent.ACTION_PICK)
                        intent.type = "image/*"
                        pickGroupPicLauncher.launch(intent)
                    }
                    "Teilnehmer hinzufügen" -> showAddMembersDialog()
                    "Gruppe löschen" -> confirmDeleteGroup()
                    "Gruppe verlassen" -> confirmLeaveGroup()
                }
            }
            .show()
    }

    private fun showAddMembersDialog() {
        MenuFactory.createStandardMenu(this, R.layout.bottom_add_participants) { view, dialog ->
            val etSearch = view.findViewById<EditText>(R.id.etSearchFriend)
            val rvFriends = view.findViewById<RecyclerView>(R.id.rvFriendsToAdd)
            val btnClose = view.findViewById<ImageButton>(R.id.btnCloseAdd)

            btnClose.setOnClickListener { dialog.dismiss() }

            rvFriends.layoutManager = LinearLayoutManager(this)
            
            val friendsList = mutableListOf<UserProfile>()
            val searchAdapter = FriendSearchAdapter(friendsList) { selectedUser ->
                addMemberToGroup(selectedUser, dialog)
            }
            rvFriends.adapter = searchAdapter

            etSearch.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val q = s.toString()
                    lifecycleScope.launch {
                        val results = UserSearchManager.searchFriends(q, myUid)
                        friendsList.clear()
                        friendsList.addAll(results)
                        searchAdapter.notifyDataSetChanged()
                    }
                }
                override fun afterTextChanged(s: Editable?) {}
            })

            // Initial load
            lifecycleScope.launch {
                val results = UserSearchManager.searchFriends("", myUid)
                friendsList.clear()
                friendsList.addAll(results)
                searchAdapter.notifyDataSetChanged()
            }
        }.show()
    }

    private fun addMemberToGroup(user: UserProfile, dialog: com.google.android.material.bottomsheet.BottomSheetDialog) {
        val groupRef = db.collection("groups").document(groupId)
        
        db.runTransaction { transaction ->
            val snapshot = transaction.get(groupRef)
            val members = (snapshot.get("members") as? List<*>)?.filterIsInstance<String>()?.toMutableList() ?: mutableListOf()
            val memberUids = (snapshot.get("memberUids") as? List<*>)?.filterIsInstance<String>()?.toMutableList() ?: mutableListOf()

            if (!memberUids.contains(user.uid)) {
                memberUids.add(user.uid)
                members.add(user.save_username.lowercase().trim())
                transaction.update(groupRef, "members", members)
                transaction.update(groupRef, "memberUids", memberUids)
                
                // Also initialize read/unread fields for the new member
                transaction.update(groupRef, "readBy_${user.uid}", false)
                transaction.update(groupRef, "unreadCount_${user.uid}", 0)
            }
            null
        }.addOnSuccessListener {
            Toast.makeText(this, "${user.view_username} hinzugefügt", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }.addOnFailureListener {
            Toast.makeText(this, "Fehler beim Hinzufügen", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showEditNameDialog() {
        val et = EditText(this)
        et.setText(groupName)
        androidx.appcompat.app.AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle("Gruppenname ändern")
            .setView(et)
            .setPositiveButton("Speichern") { _, _ ->
                val newName = et.text.toString().trim()
                if (newName.isNotEmpty()) {
                    db.collection("groups").document(groupId).update("name", newName)
                }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun confirmDeleteGroup() {
        androidx.appcompat.app.AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle("Gruppe löschen")
            .setMessage("Möchtest du diese Gruppe für alle löschen?")
            .setPositiveButton("Löschen") { _, _ ->
                db.collection("groups").document(groupId).delete().addOnSuccessListener {
                    finish()
                }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    override fun onDestroy() {
        super.onDestroy()
        interactionController.voiceRecorder.cancelRecording()
        adapter.release()
    }
}
