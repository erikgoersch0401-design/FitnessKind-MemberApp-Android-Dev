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
    private var groupDescription: String = ""
    private var groupPhotoUpdatedAt: Long = 0L
    private var groupAdminUids: Set<String> = emptySet()
    private var onlyAdminsEditInfo: Boolean = false
    private var onlyAdminsSendMessages: Boolean = false
    private var onlyAdminsAddMembers: Boolean = true
    private var currentMemberUids: List<String> = emptyList()
    private var activeGroupInfoPicView: ImageView? = null

    private val messages = mutableListOf<ChatMessage>()
    private val pendingUploads = mutableListOf<ChatMessage>()
    private val participantProfilesMap = mutableMapOf<String, UserProfile>()
    private var groupDocListener: com.google.firebase.firestore.ListenerRegistration? = null
    private var groupMessagesListener: com.google.firebase.firestore.ListenerRegistration? = null
    private lateinit var adapter: ChatAdapter
    private lateinit var interactionController: ChatInteractionController

    private val categoryPhotoObserver: () -> Unit = {
        if (!isFinishing && !isDestroyed && ::adapter.isInitialized) {
            adapter.notifyDataSetChanged()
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
        }, { /* Handled via ChatInteractionController */ }).apply {
            isGroupChat = true
            onSenderClick = { msg, cachedProfile ->
                openSenderProfile(msg, cachedProfile)
            }
        }
        UserUIHelper.addCategoryPhotoObserver(categoryPhotoObserver)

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
            onAudioRecorded = { file, durationMs ->
                if (canSendGroupMessages()) uploadAudioMessage(file, durationMs)
                else {
                    try { file.delete() } catch (_: Exception) {}
                    Toast.makeText(this, "Nur Gruppen-Admins können Nachrichten senden", Toast.LENGTH_SHORT).show()
                }
            }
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
            if (!canSendGroupMessages()) {
                Toast.makeText(this, "Nur Gruppen-Admins können Nachrichten senden", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*", "application/pdf"))
            }
            pickImageLauncher.launch(intent)
        }
    }

    private fun loadGroupAvatar(
        target: ImageView,
        picUrl: String?,
        photoUpdatedAt: Long,
        defaultPaddingDp: Int,
        placeholderRes: Int,
        circleCrop: Boolean
    ) {
        if (isFinishing || isDestroyed) return
        val isDefault = picUrl == "default_group" || picUrl == "default" || picUrl.isNullOrBlank()
        if (isDefault) {
            try { Glide.with(this).clear(target) } catch (_: Exception) {}
            target.setImageResource(placeholderRes)
            val padding = (defaultPaddingDp * resources.displayMetrics.density).toInt()
            target.setPadding(padding, padding, padding, padding)
            target.imageTintList = android.content.res.ColorStateList.valueOf(
                ThemeHelper.getColorFromAttr(this, R.attr.text_secondary)
            )
            target.colorFilter = null
        } else {
            val cleanUrl = picUrl!!.trim()
            target.imageTintList = null
            target.colorFilter = null
            target.setPadding(0, 0, 0, 0)
            var req = Glide.with(this)
                .load(cleanUrl)
                .placeholder(placeholderRes)
                .error(placeholderRes)
            if (circleCrop) req = req.circleCrop()
            if (photoUpdatedAt > 0L) {
                req = req.signature(com.bumptech.glide.signature.ObjectKey("${cleanUrl}_$photoUpdatedAt"))
            }
            req.into(target)
        }
    }

    private fun refreshParticipantProfiles(uids: List<String>) {
        val cleanUids = uids.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleanUids.isEmpty()) return
        lifecycleScope.launch {
            val fetched = UserUIHelper.fetchUsersByUids(db, cleanUids)
            if (fetched.isEmpty()) return@launch
            for (profile in fetched.values) {
                if (profile.uid.isNotBlank()) participantProfilesMap[profile.uid] = profile
                if (profile.save_username.isNotBlank()) {
                    participantProfilesMap[profile.save_username.trim().lowercase(Locale.ROOT)] = profile
                }
            }
            adapter.senderProfiles = HashMap(participantProfilesMap)
            adapter.notifyDataSetChanged()
        }
    }

    private fun openSenderProfile(message: ChatMessage, cachedProfile: UserProfile?) {
        if (cachedProfile != null) {
            MenuHelper.showOtherUserProfile(this, cachedProfile, this)
            return
        }
        val uid = message.senderUid.trim()
        val senderName = message.sender.trim().lowercase(Locale.ROOT)
        if (uid.isEmpty() && senderName.isEmpty()) return

        lifecycleScope.launch {
            try {
                var resolved: UserProfile? = null
                if (uid.isNotEmpty()) {
                    val doc = db.collection("users").document(uid).get().await()
                    resolved = UserUIHelper.parseUserProfileDoc(doc)
                }
                if (resolved == null && senderName.isNotEmpty()) {
                    val snap = db.collection("users")
                        .whereEqualTo("save_username", senderName)
                        .limit(1)
                        .get()
                        .await()
                    if (!snap.isEmpty) {
                        resolved = UserUIHelper.parseUserProfileDoc(snap.documents[0])
                    }
                }
                if (resolved != null) {
                    if (resolved.uid.isNotBlank()) participantProfilesMap[resolved.uid] = resolved
                    if (resolved.save_username.isNotBlank()) {
                        participantProfilesMap[resolved.save_username.trim().lowercase(Locale.ROOT)] = resolved
                    }
                    adapter.senderProfiles = HashMap(participantProfilesMap)
                    MenuHelper.showOtherUserProfile(this@GroupChatActivity, resolved, this@GroupChatActivity)
                } else {
                    Toast.makeText(this@GroupChatActivity, "Nutzerprofil nicht gefunden", Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {
                Toast.makeText(this@GroupChatActivity, "Nutzerprofil konnte nicht geladen werden", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun resolveEffectiveAdmins(doc: com.google.firebase.firestore.DocumentSnapshot): Set<String> {
        val out = linkedSetOf<String>()
        val owner = doc.getString("createdByUid")?.trim().orEmpty()
        if (owner.isNotEmpty()) out.add(owner)
        val stored = (doc.get("adminUids") as? List<*>)?.filterIsInstance<String>().orEmpty()
        stored.map { it.trim() }.filter { it.isNotEmpty() }.forEach { out.add(it) }
        return out
    }

    private fun isMeGroupAdmin(): Boolean = myUid.isNotBlank() && myUid in groupAdminUids

    private fun canEditGroupInfo(): Boolean = !onlyAdminsEditInfo || isMeGroupAdmin()

    private fun canSendGroupMessages(): Boolean = !onlyAdminsSendMessages || isMeGroupAdmin()

    private fun canAddGroupMembers(): Boolean = !onlyAdminsAddMembers || isMeGroupAdmin()

    private fun updateInputBarPermissionUI() {
        val layoutInput = findViewById<View>(R.id.layoutInput) ?: return
        val tvNote = findViewById<TextView>(R.id.tvGroupOnlyAdminsNote)
        if (canSendGroupMessages()) {
            layoutInput.visibility = View.VISIBLE
            tvNote?.visibility = View.GONE
        } else {
            layoutInput.visibility = View.GONE
            tvNote?.visibility = View.VISIBLE
            interactionController.voiceRecorder.cancelRecording()
        }
    }

    private fun setupGroupChat() {
        groupDocListener?.remove()
        groupDocListener = db.collection("groups").document(groupId).addSnapshotListener { doc, _ ->
            if (doc == null || !doc.exists()) return@addSnapshotListener
            
            groupName = doc.getString("name") ?: "Gruppe"
            groupDescription = doc.getString("description").orEmpty()
            groupPhotoUpdatedAt = doc.getLong("groupPhotoUpdatedAt") ?: 0L
            tvTitle.text = groupName
            groupOwnerUid = doc.getString("createdByUid") ?: ""
            groupAdminUids = resolveEffectiveAdmins(doc)
            onlyAdminsEditInfo = doc.getBoolean("onlyAdminsEditInfo") ?: false
            onlyAdminsSendMessages = doc.getBoolean("onlyAdminsSendMessages") ?: false
            onlyAdminsAddMembers = doc.getBoolean("onlyAdminsAddMembers") ?: true
            updateInputBarPermissionUI()

            val memberUids = (doc.get("memberUids") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
            currentMemberUids = memberUids
            tvMembers.text = "${memberUids.size} Mitglieder"
            refreshParticipantProfiles(memberUids)

            val picUrl = doc.getString("groupPicUrl") ?: "default_group"
            loadGroupAvatar(ivAvatar, picUrl, groupPhotoUpdatedAt, 10, R.drawable.ic_person, circleCrop = true)
        }

        groupMessagesListener?.remove()
        groupMessagesListener = db.collection("groups").document(groupId)
            .collection("messages")
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .addSnapshotListener { snapshot, e ->
                if (e != null) return@addSnapshotListener
                if (snapshot != null) {
                    messages.clear()
                    val missingSenderUids = linkedSetOf<String>()
                    for (doc in snapshot.documents) {
                        val d = doc.data ?: continue
                        val parsed = ChatMediaHelper.parseFirestoreMessage(doc.id, d)
                        messages.add(parsed)
                        if (parsed.senderUid.isNotBlank() && !participantProfilesMap.containsKey(parsed.senderUid)) {
                            missingSenderUids.add(parsed.senderUid)
                        }
                    }
                    messages.addAll(pendingUploads)
                    adapter.notifyDataSetChanged()
                    if (messages.isNotEmpty()) {
                        rvMessages.scrollToPosition(messages.size - 1)
                    }
                    if (missingSenderUids.isNotEmpty()) {
                        refreshParticipantProfiles(missingSenderUids.toList())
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
        if (!canSendGroupMessages()) {
            Toast.makeText(this, "Nur Gruppen-Admins können Nachrichten senden", Toast.LENGTH_SHORT).show()
            return
        }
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
            val groupName = doc.getString("groupName") ?: doc.getString("name") ?: "Gruppe"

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
                    FcmNotificationSender.sendNotification(
                        toUid = memberKey,
                        type = "message_group",
                        senderName = myUsername,
                        extraData = mapOf(
                            "groupName" to groupName,
                            "preview" to text.take(90)
                        ),
                        senderUid = myUid
                    )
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

    private fun openGroupPicPicker() {
        if (!canEditGroupInfo()) {
            Toast.makeText(this, "Nur Gruppen-Admins können das Gruppenfoto ändern", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        pickGroupPicLauncher.launch(intent)
    }

    private fun showGroupInfoMenu() {
        MenuFactory.createStandardMenu(this, R.layout.bottom_group_profile) { view, dialog ->
            val btnGroupAdminSettings = view.findViewById<ImageButton>(R.id.btnGroupAdminSettings)
            val flGroupPicContainer = view.findViewById<View>(R.id.flGroupPicContainer)
            val ivGroupPic = view.findViewById<ImageView>(R.id.ivGroupPic)
            val ivEditGroupPicBadge = view.findViewById<View>(R.id.ivEditGroupPicBadge)
            val llGroupNameRow = view.findViewById<View>(R.id.llGroupNameRow)
            val tvGroupName = view.findViewById<TextView>(R.id.tvGroupName)
            val btnEditGroupName = view.findViewById<ImageButton>(R.id.btnEditGroupName)
            val tvGroupCreated = view.findViewById<TextView>(R.id.tvGroupCreated)
            val cvGroupDescription = view.findViewById<View>(R.id.cvGroupDescription)
            val tvGroupDescription = view.findViewById<TextView>(R.id.tvGroupDescription)
            val btnEditGroupDescription = view.findViewById<ImageButton>(R.id.btnEditGroupDescription)
            val tvParticipantsHeader = view.findViewById<TextView>(R.id.tvParticipantsHeader)
            val btnSearchParticipants = view.findViewById<ImageButton>(R.id.btnSearchParticipants)
            val llParticipantSearch = view.findViewById<View>(R.id.llParticipantSearch)
            val etSearchParticipants = view.findViewById<EditText>(R.id.etSearchParticipants)
            val btnClearParticipantSearch = view.findViewById<ImageButton>(R.id.btnClearParticipantSearch)
            val tvNoParticipantsFound = view.findViewById<TextView>(R.id.tvNoParticipantsFound)
            val rvParticipants = view.findViewById<RecyclerView>(R.id.rvGroupParticipants)
            val btnLeave = view.findViewById<Button>(R.id.btnLeaveGroup)
            val btnBackInfo = view.findViewById<ImageButton>(R.id.btnBackGroupInfo)

            activeGroupInfoPicView = ivGroupPic

            val participantAdapter = GroupParticipantAdapter(emptyList(), groupAdminUids)
            rvParticipants.layoutManager = LinearLayoutManager(this@GroupChatActivity)
            rvParticipants.adapter = participantAdapter

            fun renderDescription(desc: String) {
                if (desc.isBlank()) {
                    tvGroupDescription.text = if (canEditGroupInfo()) {
                        "Gruppenbeschreibung hinzufügen (optional, max. 100 Zeichen)"
                    } else {
                        "Keine Gruppenbeschreibung vorhanden"
                    }
                    tvGroupDescription.setTypeface(null, android.graphics.Typeface.ITALIC)
                    tvGroupDescription.setTextColor(ThemeHelper.getColorFromAttr(this@GroupChatActivity, R.attr.text_secondary))
                } else {
                    tvGroupDescription.text = desc
                    tvGroupDescription.setTypeface(null, android.graphics.Typeface.NORMAL)
                    tvGroupDescription.setTextColor(ThemeHelper.getColorFromAttr(this@GroupChatActivity, R.attr.text_primary))
                }
            }

            fun syncEditControlsVisibility() {
                val editable = canEditGroupInfo()
                ivEditGroupPicBadge.visibility = if (editable) View.VISIBLE else View.GONE
                btnEditGroupName.visibility = if (editable) View.VISIBLE else View.GONE
                btnEditGroupDescription.visibility = if (editable) View.VISIBLE else View.GONE
                btnGroupAdminSettings.visibility = if (isMeGroupAdmin()) View.VISIBLE else View.GONE
            }

            fun hideKeyboard() {
                try {
                    val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                    imm?.hideSoftInputFromWindow(etSearchParticipants.windowToken, 0)
                } catch (_: Exception) {}
            }

            tvGroupName.text = groupName
            syncEditControlsVisibility()
            renderDescription(groupDescription)
            btnBackInfo.setOnClickListener { dialog.dismiss() }

            btnGroupAdminSettings.setOnClickListener {
                showGroupAdminSettingsMenu(dialog)
            }

            val pickPhotoClick = View.OnClickListener { openGroupPicPicker() }
            flGroupPicContainer.setOnClickListener(pickPhotoClick)
            ivGroupPic.setOnClickListener(pickPhotoClick)
            ivEditGroupPicBadge.setOnClickListener(pickPhotoClick)

            val editNameClick = View.OnClickListener {
                if (canEditGroupInfo()) showEditNameDialog()
                else Toast.makeText(this@GroupChatActivity, "Nur Gruppen-Admins können den Gruppennamen ändern", Toast.LENGTH_SHORT).show()
            }
            llGroupNameRow.setOnClickListener(editNameClick)
            tvGroupName.setOnClickListener(editNameClick)
            btnEditGroupName.setOnClickListener(editNameClick)

            val editDescClick = View.OnClickListener {
                if (canEditGroupInfo()) showEditDescriptionDialog()
                else Toast.makeText(this@GroupChatActivity, "Nur Gruppen-Admins können die Beschreibung ändern", Toast.LENGTH_SHORT).show()
            }
            cvGroupDescription.setOnClickListener(editDescClick)
            btnEditGroupDescription.setOnClickListener(editDescClick)

            btnSearchParticipants.setOnClickListener {
                if (llParticipantSearch.visibility == View.VISIBLE) {
                    etSearchParticipants.setText("")
                    llParticipantSearch.visibility = View.GONE
                    tvNoParticipantsFound.visibility = View.GONE
                    hideKeyboard()
                } else {
                    llParticipantSearch.visibility = View.VISIBLE
                    etSearchParticipants.requestFocus()
                    try {
                        val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                        imm?.showSoftInput(etSearchParticipants, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                    } catch (_: Exception) {}
                }
            }

            btnClearParticipantSearch.setOnClickListener {
                if (etSearchParticipants.text.isNotEmpty()) {
                    etSearchParticipants.setText("")
                } else {
                    llParticipantSearch.visibility = View.GONE
                    tvNoParticipantsFound.visibility = View.GONE
                    hideKeyboard()
                }
            }

            etSearchParticipants.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    val q = s?.toString().orEmpty()
                    val countFound = participantAdapter.filter(q)
                    tvNoParticipantsFound.visibility = if (q.isNotBlank() && countFound == 0) View.VISIBLE else View.GONE
                }
                override fun afterTextChanged(s: Editable?) {}
            })

            var lastLoadedUids: List<String> = emptyList()
            val infoListener = db.collection("groups").document(groupId).addSnapshotListener { doc, _ ->
                if (doc == null || !doc.exists() || !dialog.isShowing) return@addSnapshotListener
                val liveName = doc.getString("name") ?: "Gruppe"
                val liveDesc = doc.getString("description").orEmpty()
                val livePhotoTs = doc.getLong("groupPhotoUpdatedAt") ?: 0L
                val createdAt = doc.getLong("createdAt") ?: 0L
                val sdf = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMAN)

                groupName = liveName
                groupDescription = liveDesc
                groupPhotoUpdatedAt = livePhotoTs
                groupOwnerUid = doc.getString("createdByUid") ?: ""
                groupAdminUids = resolveEffectiveAdmins(doc)
                onlyAdminsEditInfo = doc.getBoolean("onlyAdminsEditInfo") ?: false
                onlyAdminsSendMessages = doc.getBoolean("onlyAdminsSendMessages") ?: false
                onlyAdminsAddMembers = doc.getBoolean("onlyAdminsAddMembers") ?: true
                updateInputBarPermissionUI()

                syncEditControlsVisibility()
                tvGroupName.text = liveName
                renderDescription(liveDesc)
                tvGroupCreated.text = if (createdAt > 0L) "Erstellt am ${sdf.format(Date(createdAt))}" else ""

                val picUrl = doc.getString("groupPicUrl") ?: "default_group"
                loadGroupAvatar(ivGroupPic, picUrl, livePhotoTs, 48, R.drawable.ic_community, circleCrop = false)

                val memberUids = (doc.get("memberUids") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
                currentMemberUids = memberUids
                tvParticipantsHeader.text = "Teilnehmer (${memberUids.size})"
                if (memberUids != lastLoadedUids) {
                    lastLoadedUids = memberUids
                    fetchAndDisplayParticipants(memberUids, participantAdapter, tvNoParticipantsFound, etSearchParticipants)
                } else {
                    participantAdapter.updateAdminUids(groupAdminUids)
                }
            }

            val infoCategoryObserver: () -> Unit = {
                if (dialog.isShowing) {
                    participantAdapter.notifyDataSetChanged()
                }
            }
            UserUIHelper.addCategoryPhotoObserver(infoCategoryObserver)

            dialog.setOnDismissListener {
                if (activeGroupInfoPicView === ivGroupPic) activeGroupInfoPicView = null
                infoListener.remove()
                UserUIHelper.removeCategoryPhotoObserver(infoCategoryObserver)
                hideKeyboard()
            }

            btnLeave.setOnClickListener {
                confirmLeaveGroup(dialog)
            }
        }.show()
    }

    private fun showGroupAdminSettingsMenu(parentInfoDialog: com.google.android.material.bottomsheet.BottomSheetDialog? = null) {
        if (!isMeGroupAdmin()) {
            Toast.makeText(this, "Nur für Gruppen-Admins verfügbar", Toast.LENGTH_SHORT).show()
            return
        }
        MenuFactory.createStandardMenu(this, R.layout.bottom_group_admin_settings) { view, adminDialog ->
            val btnClose = view.findViewById<ImageButton>(R.id.btnCloseGroupAdminSettings)
            val switchEditInfo = view.findViewById<androidx.appcompat.widget.SwitchCompat>(R.id.switchOnlyAdminsEditInfo)
            val switchSend = view.findViewById<androidx.appcompat.widget.SwitchCompat>(R.id.switchOnlyAdminsSend)
            val switchAdd = view.findViewById<androidx.appcompat.widget.SwitchCompat>(R.id.switchOnlyAdminsAdd)
            val btnAddMember = view.findViewById<Button>(R.id.btnAdminAddMember)
            val btnManageAdmins = view.findViewById<Button>(R.id.btnAdminManageAdmins)
            val btnRemoveMember = view.findViewById<Button>(R.id.btnAdminRemoveMember)
            val btnDeleteGroup = view.findViewById<Button>(R.id.btnAdminDeleteGroup)

            btnClose.setOnClickListener { adminDialog.dismiss() }

            var isBinding = true
            switchEditInfo.isChecked = onlyAdminsEditInfo
            switchSend.isChecked = onlyAdminsSendMessages
            switchAdd.isChecked = onlyAdminsAddMembers
            isBinding = false

            fun saveSetting(field: String, value: Boolean) {
                val updates = mapOf(
                    field to value,
                    "adminUids" to groupAdminUids.toList()
                )
                db.collection("groups").document(groupId)
                    .set(updates, SetOptions.merge())
                    .addOnFailureListener { e ->
                        Toast.makeText(this@GroupChatActivity, "Einstellung konnte nicht gespeichert werden: ${e.message ?: ""}", Toast.LENGTH_SHORT).show()
                    }
            }

            switchEditInfo.setOnCheckedChangeListener { _, isChecked ->
                if (isBinding) return@setOnCheckedChangeListener
                onlyAdminsEditInfo = isChecked
                saveSetting("onlyAdminsEditInfo", isChecked)
            }
            switchSend.setOnCheckedChangeListener { _, isChecked ->
                if (isBinding) return@setOnCheckedChangeListener
                onlyAdminsSendMessages = isChecked
                updateInputBarPermissionUI()
                saveSetting("onlyAdminsSendMessages", isChecked)
            }
            switchAdd.setOnCheckedChangeListener { _, isChecked ->
                if (isBinding) return@setOnCheckedChangeListener
                onlyAdminsAddMembers = isChecked
                saveSetting("onlyAdminsAddMembers", isChecked)
            }

            val settingsListener = db.collection("groups").document(groupId).addSnapshotListener { doc, _ ->
                if (doc == null || !doc.exists() || !adminDialog.isShowing) return@addSnapshotListener
                isBinding = true
                switchEditInfo.isChecked = doc.getBoolean("onlyAdminsEditInfo") ?: false
                switchSend.isChecked = doc.getBoolean("onlyAdminsSendMessages") ?: false
                switchAdd.isChecked = doc.getBoolean("onlyAdminsAddMembers") ?: true
                isBinding = false
            }

            adminDialog.setOnDismissListener {
                settingsListener.remove()
            }

            btnAddMember.setOnClickListener {
                showAddMembersDialog()
            }
            btnManageAdmins.setOnClickListener {
                showManageGroupAdminsDialog()
            }
            btnRemoveMember.setOnClickListener {
                showRemoveMemberDialog()
            }
            btnDeleteGroup.setOnClickListener {
                androidx.appcompat.app.AlertDialog.Builder(this@GroupChatActivity, R.style.CustomAlertDialog)
                    .setTitle("Gruppe löschen")
                    .setMessage("Möchtest du diese Gruppe für alle löschen?")
                    .setPositiveButton("Löschen") { _, _ ->
                        db.collection("groups").document(groupId).delete().addOnSuccessListener {
                            adminDialog.dismiss()
                            parentInfoDialog?.dismiss()
                            finish()
                        }
                    }
                    .setNegativeButton("Abbrechen", null)
                    .show()
            }
        }.show()
    }

    private fun showManageGroupAdminsDialog() {
        lifecycleScope.launch {
            val fetched = UserUIHelper.fetchUsersByUids(db, currentMemberUids)
            val candidates = fetched.values
                .distinctBy { it.uid }
                .filter { it.uid.isNotBlank() && it.uid != groupOwnerUid }
                .sortedBy { it.view_username.lowercase(Locale.ROOT) }

            if (candidates.isEmpty()) {
                Toast.makeText(this@GroupChatActivity, "Keine weiteren Mitglieder zum Verwalten vorhanden", Toast.LENGTH_SHORT).show()
                return@launch
            }

            val labels = candidates.map { p ->
                val name = p.view_username.ifBlank { "@${p.save_username}" }
                "$name (@${p.save_username})"
            }.toTypedArray()

            val checked = BooleanArray(candidates.size) { idx ->
                candidates[idx].uid in groupAdminUids
            }

            androidx.appcompat.app.AlertDialog.Builder(this@GroupChatActivity, R.style.CustomAlertDialog)
                .setTitle("Gruppen-Admins verwalten")
                .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                    checked[which] = isChecked
                }
                .setPositiveButton("Speichern") { _, _ ->
                    val nextAdmins = linkedSetOf<String>()
                    if (groupOwnerUid.isNotBlank()) nextAdmins.add(groupOwnerUid)
                    candidates.forEachIndexed { idx, user ->
                        if (checked[idx]) nextAdmins.add(user.uid)
                    }
                    if (nextAdmins.isEmpty() && myUid.isNotBlank()) nextAdmins.add(myUid)
                    db.collection("groups").document(groupId)
                        .update("adminUids", nextAdmins.toList())
                        .addOnSuccessListener {
                            groupAdminUids = nextAdmins
                            Toast.makeText(this@GroupChatActivity, "Gruppen-Admins aktualisiert", Toast.LENGTH_SHORT).show()
                        }
                        .addOnFailureListener { e ->
                            Toast.makeText(this@GroupChatActivity, "Fehler: ${e.message ?: ""}", Toast.LENGTH_SHORT).show()
                        }
                }
                .setNegativeButton("Abbrechen", null)
                .show()
        }
    }

    private fun showRemoveMemberDialog() {
        lifecycleScope.launch {
            val fetched = UserUIHelper.fetchUsersByUids(db, currentMemberUids)
            val removable = fetched.values
                .distinctBy { it.uid }
                .filter { it.uid.isNotBlank() && it.uid != myUid && it.uid != groupOwnerUid }
                .sortedBy { it.view_username.lowercase(Locale.ROOT) }

            if (removable.isEmpty()) {
                Toast.makeText(this@GroupChatActivity, "Keine entfernbaren Teilnehmer vorhanden", Toast.LENGTH_SHORT).show()
                return@launch
            }

            val labels = removable.map { p ->
                val roleSuffix = if (p.uid in groupAdminUids) " [Admin]" else ""
                "${p.view_username} (@${p.save_username})$roleSuffix"
            }.toTypedArray()

            androidx.appcompat.app.AlertDialog.Builder(this@GroupChatActivity, R.style.CustomAlertDialog)
                .setTitle("Teilnehmer entfernen")
                .setItems(labels) { _, which ->
                    val target = removable[which]
                    androidx.appcompat.app.AlertDialog.Builder(this@GroupChatActivity, R.style.CustomAlertDialog)
                        .setTitle("Teilnehmer entfernen")
                        .setMessage("Möchtest du ${target.view_username} aus der Gruppe entfernen?")
                        .setPositiveButton("Entfernen") { _, _ ->
                            removeMemberFromGroup(target)
                        }
                        .setNegativeButton("Abbrechen", null)
                        .show()
                }
                .setNegativeButton("Abbrechen", null)
                .show()
        }
    }

    private fun removeMemberFromGroup(target: UserProfile) {
        val groupRef = db.collection("groups").document(groupId)
        db.runTransaction { transaction ->
            val snapshot = transaction.get(groupRef)
            val members = (snapshot.get("members") as? List<*>)?.filterIsInstance<String>()?.toMutableList() ?: mutableListOf()
            val memberUids = (snapshot.get("memberUids") as? List<*>)?.filterIsInstance<String>()?.toMutableList() ?: mutableListOf()
            val adminUids = (snapshot.get("adminUids") as? List<*>)?.filterIsInstance<String>()?.toMutableList() ?: mutableListOf()

            members.remove(target.save_username.lowercase(Locale.ROOT).trim())
            memberUids.remove(target.uid)
            adminUids.remove(target.uid)

            transaction.update(groupRef, "members", members)
            transaction.update(groupRef, "memberUids", memberUids)
            transaction.update(groupRef, "adminUids", adminUids)
            null
        }.addOnSuccessListener {
            Toast.makeText(this, "${target.view_username} entfernt", Toast.LENGTH_SHORT).show()
        }.addOnFailureListener { e ->
            Toast.makeText(this, "Fehler beim Entfernen: ${e.message ?: ""}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun fetchAndDisplayParticipants(
        uids: List<String>,
        participantAdapter: GroupParticipantAdapter,
        tvNoFound: TextView,
        etSearch: EditText
    ) {
        if (uids.isEmpty()) {
            participantAdapter.updateParticipants(emptyList(), groupAdminUids)
            return
        }

        lifecycleScope.launch {
            val fetched = UserUIHelper.fetchUsersByUids(db, uids)
            val profiles = fetched.values
                .distinctBy { it.uid }
            participantAdapter.updateParticipants(profiles, groupAdminUids)
            val q = etSearch.text?.toString().orEmpty()
            val countFound = participantAdapter.filter(q)
            tvNoFound.visibility = if (q.isNotBlank() && countFound == 0) View.VISIBLE else View.GONE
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
            val adminUids = (snapshot.get("adminUids") as? List<*>)?.filterIsInstance<String>()?.toMutableList() ?: mutableListOf()
            
            members.remove(myUsername.lowercase().trim())
            memberUids.remove(myUid)
            adminUids.remove(myUid)
            
            if (memberUids.isEmpty()) {
                transaction.delete(docRef)
            } else {
                if (adminUids.isEmpty()) {
                    adminUids.add(memberUids.first())
                }
                transaction.update(docRef, "members", members)
                transaction.update(docRef, "memberUids", memberUids)
                transaction.update(docRef, "adminUids", adminUids)
                if (snapshot.getString("createdByUid") == myUid) {
                    transaction.update(docRef, "createdByUid", adminUids.first())
                }
            }
            null
        }.addOnSuccessListener {
            Toast.makeText(this, "Gruppe verlassen", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun compressGroupImageToJpegBytes(uri: Uri): ByteArray? {
        return try {
            // Pass 1: Nur Abmessungen lesen (kein OOM bei großen Smartphone-Fotos)
            val boundsOpts = android.graphics.BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, boundsOpts)
            }
            val srcW = boundsOpts.outWidth
            val srcH = boundsOpts.outHeight
            if (srcW <= 0 || srcH <= 0) return null

            val maxSide = 720
            var sampleSize = 1
            while ((srcW / sampleSize) > maxSide * 2 || (srcH / sampleSize) > maxSide * 2) {
                sampleSize *= 2
            }

            // Pass 2: Herunterskaliert dekodieren
            val decodeOpts = android.graphics.BitmapFactory.Options().apply {
                inSampleSize = sampleSize
            }
            val decoded = contentResolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null

            val w = decoded.width.coerceAtLeast(1)
            val h = decoded.height.coerceAtLeast(1)
            val scale = minOf(1f, maxSide.toFloat() / maxOf(w, h).toFloat())
            val scaled = if (scale < 1f) {
                android.graphics.Bitmap.createScaledBitmap(
                    decoded,
                    (w * scale).toInt().coerceAtLeast(1),
                    (h * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                decoded
            }
            val baos = java.io.ByteArrayOutputStream()
            scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, baos)
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
            baos.toByteArray()
        } catch (_: Exception) {
            null
        }
    }

    private fun uploadGroupPicture(uri: Uri) {
        Toast.makeText(this, "Gruppenbild wird hochgeladen...", Toast.LENGTH_SHORT).show()

        // Sofortige lokale Vorschau in Header & geöffneter Gruppen-Info
        try {
            ivAvatar.imageTintList = null
            ivAvatar.colorFilter = null
            ivAvatar.setPadding(0, 0, 0, 0)
            Glide.with(this).load(uri).circleCrop().into(ivAvatar)
            activeGroupInfoPicView?.let { infoIv ->
                infoIv.imageTintList = null
                infoIv.colorFilter = null
                infoIv.setPadding(0, 0, 0, 0)
                Glide.with(this).load(uri).into(infoIv)
            }
        } catch (_: Exception) {}

        lifecycleScope.launch {
            val jpegBytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                compressGroupImageToJpegBytes(uri)
            }

            // Nutzt profile_pics/group_<id>.jpg – greift zuverlässig mit bestehenden UND neuen storage.rules (< 5 MB, image/*)
            val ref = storage.reference.child("profile_pics/group_$groupId.jpg")
            val metadata = com.google.firebase.storage.StorageMetadata.Builder()
                .setContentType("image/jpeg")
                .setCacheControl("no-cache")
                .build()

            val uploadTask = if (jpegBytes != null && jpegBytes.isNotEmpty()) {
                ref.putBytes(jpegBytes, metadata)
            } else {
                ref.putFile(uri, metadata)
            }

            uploadTask.addOnSuccessListener {
                ref.downloadUrl.addOnSuccessListener { downloadUri ->
                    val now = System.currentTimeMillis()
                    db.collection("groups").document(groupId)
                        .update(
                            mapOf(
                                "groupPicUrl" to downloadUri.toString(),
                                "groupPhotoUpdatedAt" to now
                            )
                        )
                        .addOnSuccessListener {
                            Toast.makeText(this@GroupChatActivity, "Gruppenbild aktualisiert", Toast.LENGTH_SHORT).show()
                        }
                        .addOnFailureListener { e ->
                            Toast.makeText(this@GroupChatActivity, "Speichern fehlgeschlagen: ${e.message ?: ""}", Toast.LENGTH_LONG).show()
                        }
                }.addOnFailureListener { e ->
                    Toast.makeText(this@GroupChatActivity, "Download-Link fehlgeschlagen: ${e.message ?: ""}", Toast.LENGTH_LONG).show()
                }
            }.addOnFailureListener { e ->
                Toast.makeText(this@GroupChatActivity, "Upload fehlgeschlagen: ${e.message ?: ""}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showGroupOptionsMenu() {
        val optionsList = mutableListOf("Gruppen-Info")
        if (canEditGroupInfo()) {
            optionsList.add("Name ändern")
            optionsList.add("Bild ändern")
            optionsList.add("Beschreibung ändern")
        }
        if (canAddGroupMembers()) {
            optionsList.add("Teilnehmer hinzufügen")
        }
        if (isMeGroupAdmin()) {
            optionsList.add("Gruppen-Admin Einstellungen")
        }
        if (isMeGroupAdmin()) {
            optionsList.add("Gruppe löschen")
        } else {
            optionsList.add("Gruppe verlassen")
        }
        val options = optionsList.toTypedArray()

        androidx.appcompat.app.AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle("Gruppen-Optionen")
            .setItems(options) { _, which ->
                when (options[which]) {
                    "Gruppen-Info" -> showGroupInfoMenu()
                    "Name ändern" -> showEditNameDialog()
                    "Bild ändern" -> openGroupPicPicker()
                    "Beschreibung ändern" -> showEditDescriptionDialog()
                    "Teilnehmer hinzufügen" -> showAddMembersDialog()
                    "Gruppen-Admin Einstellungen" -> showGroupAdminSettingsMenu()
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
        val pad = (20 * resources.displayMetrics.density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (12 * resources.displayMetrics.density).toInt(), pad, 0)
        }
        val et = EditText(this).apply {
            setText(groupName)
            hint = "Gruppenname"
            isSingleLine = true
            setSelection(text.length)
        }
        container.addView(et)

        androidx.appcompat.app.AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle("Gruppenname ändern")
            .setView(container)
            .setPositiveButton("Speichern") { _, _ ->
                val newName = et.text.toString().trim()
                if (newName.isNotEmpty()) {
                    db.collection("groups").document(groupId)
                        .update("name", newName)
                        .addOnSuccessListener {
                            Toast.makeText(this, "Gruppenname gespeichert", Toast.LENGTH_SHORT).show()
                        }
                } else {
                    Toast.makeText(this, "Gruppenname darf nicht leer sein", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun showEditDescriptionDialog() {
        val maxLen = 100
        val pad = (20 * resources.displayMetrics.density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (12 * resources.displayMetrics.density).toInt(), pad, 0)
        }
        val et = EditText(this).apply {
            setText(groupDescription.take(maxLen))
            hint = "Gruppenbeschreibung (optional, max. 100 Zeichen)"
            maxLines = 4
            minLines = 2
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
            filters = arrayOf(android.text.InputFilter.LengthFilter(maxLen))
            setSelection(text.length)
        }
        val tvCounter = TextView(this).apply {
            text = "${et.text.length} / $maxLen Zeichen"
            textSize = 12f
            gravity = android.view.Gravity.END
            setPadding(0, (6 * resources.displayMetrics.density).toInt(), 0, 0)
            setTextColor(ThemeHelper.getColorFromAttr(this@GroupChatActivity, R.attr.text_secondary))
        }
        et.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val len = s?.length ?: 0
                tvCounter.text = "$len / $maxLen Zeichen"
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        container.addView(et)
        container.addView(tvCounter)

        androidx.appcompat.app.AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle("Gruppenbeschreibung")
            .setView(container)
            .setPositiveButton("Speichern") { _, _ ->
                val newDesc = et.text.toString().trim().take(maxLen)
                db.collection("groups").document(groupId)
                    .update("description", newDesc)
                    .addOnSuccessListener {
                        groupDescription = newDesc
                        Toast.makeText(
                            this,
                            if (newDesc.isEmpty()) "Gruppenbeschreibung geleert" else "Gruppenbeschreibung gespeichert",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    .addOnFailureListener { e ->
                        Toast.makeText(this, "Fehler: ${e.message ?: ""}", Toast.LENGTH_SHORT).show()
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
        UserUIHelper.removeCategoryPhotoObserver(categoryPhotoObserver)
        groupDocListener?.remove()
        groupMessagesListener?.remove()
        interactionController.voiceRecorder.cancelRecording()
        if (::adapter.isInitialized) adapter.release()
    }
}
