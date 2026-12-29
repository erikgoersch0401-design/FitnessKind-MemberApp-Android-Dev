package com.example.fitnesskindv6

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.firebase.Firebase
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MessagesActivity : AppCompatActivity() {

    private val db = Firebase.firestore
    private val localDb by lazy { AppDatabase.getDatabase(this) }
    
    private lateinit var rvMessages: RecyclerView
    private lateinit var tvEmptyGroups: TextView
    private lateinit var btnTabChats: Button
    private lateinit var btnTabGroups: Button
    private lateinit var btnNewChat: ImageButton
    private lateinit var btnBack: ImageButton
    
    private val selectedTab = MutableStateFlow("Chats")
    private var chatListener: com.google.firebase.firestore.ListenerRegistration? = null
    private val chatSummaries = mutableListOf<DirectMessagesAdapter.DirectChatSummary>()
    private lateinit var adapter: DirectMessagesAdapter
    private val groupSummaries = mutableListOf<GroupSummary>()
    private lateinit var groupAdapter: GroupAdapter
    private var isGroupsTab = false
    private val categoryPhotoObserver: () -> Unit = {
        if (!isFinishing && !isDestroyed && ::adapter.isInitialized) {
            adapter.notifyDataSetChanged()
        }
    }

    data class GroupSummary(
        val id: String,
        val name: String,
        val lastMessage: String,
        val timestamp: Long,
        val picUrl: String,
        val unreadCount: Int = 0,
        val isRead: Boolean = true,
        val photoUpdatedAt: Long = 0L
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_messages)

        val topHotbar = findViewById<View>(R.id.topHotbar)
        ViewCompat.setOnApplyWindowInsetsListener(topHotbar) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(v.paddingLeft, systemBars.top, v.paddingRight, v.paddingBottom)
            val lp = v.layoutParams
            lp.height = (64 * resources.displayMetrics.density).toInt() + systemBars.top
            v.layoutParams = lp
            insets
        }

        rvMessages = findViewById(R.id.rvMessages)
        tvEmptyGroups = findViewById(R.id.tvEmptyGroups)
        btnTabChats = findViewById(R.id.btnTabChats)
        btnTabGroups = findViewById(R.id.btnTabGroups)
        btnNewChat = findViewById(R.id.btnNewChat)
        btnBack = findViewById(R.id.btnBack)

        btnBack.setOnClickListener { finish() }

        adapter = DirectMessagesAdapter(chatSummaries) { summary ->
            val isKs = summary.targetUser.uid == "kundenservice" ||
                summary.targetUser.save_username.equals("kundenservice", ignoreCase = true) ||
                summary.chatId.contains("kundenservice")
            if (summary.isDeletedAccount && !isKs) {
                // Remove chat from list and Firestore
                lifecycleScope.launch {
                    try {
                        if (summary.chatId.isNotEmpty()) {
                            db.collection("direct_chats").document(summary.chatId).delete().await()
                        }
                        chatSummaries.remove(summary)
                        adapter.notifyDataSetChanged()
                        android.widget.Toast.makeText(this@MessagesActivity, "Chat entfernt", android.widget.Toast.LENGTH_SHORT).show()
                    } catch (e: Exception) {
                        chatSummaries.remove(summary)
                        adapter.notifyDataSetChanged()
                        android.widget.Toast.makeText(this@MessagesActivity, "Chat entfernt", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
                return@DirectMessagesAdapter
            }

            val openTarget = if (isKs) {
                summary.targetUser.copy(
                    uid = "kundenservice",
                    view_username = "Kundenservice",
                    save_username = "kundenservice",
                    isVerified = true,
                    isOnline = true,
                    showStatus = true
                )
            } else {
                summary.targetUser
            }
            val intent = Intent(this@MessagesActivity, DirectChatActivity::class.java).apply {
                putExtra("TARGET_USER", openTarget)
            }
            startActivity(intent)
        }

        groupAdapter = GroupAdapter(groupSummaries) { summary ->
            val intent = Intent(this, GroupChatActivity::class.java).apply {
                putExtra("GROUP_ID", summary.id)
                putExtra("GROUP_NAME", summary.name)
            }
            startActivity(intent)
        }

        rvMessages.layoutManager = LinearLayoutManager(this)
        rvMessages.adapter = adapter

        btnTabChats.setOnClickListener { selectedTab.value = "Chats" }
        btnTabGroups.setOnClickListener { selectedTab.value = "Gruppen" }
        
        lifecycleScope.launch {
            selectedTab.collect { tab ->
                val isGroups = tab == "Gruppen"
                isGroupsTab = isGroups
                
                val activeTabColor = ThemeHelper.getColorFromAttr(this@MessagesActivity, R.attr.text_primary)
                val inactiveTabColor = ThemeHelper.getColorFromAttr(this@MessagesActivity, R.attr.text_secondary)
                val tabs = listOf(btnTabChats, btnTabGroups)
                tabs.forEach { btn ->
                    val isSelected = btn.text.toString() == tab
                    btn.isSelected = isSelected
                    btn.setTextColor(if (isSelected) activeTabColor else inactiveTabColor)
                    btn.setTypeface(null, if (isSelected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
                }

                if (isGroupsTab) {
                    rvMessages.adapter = groupAdapter
                    updateGroupVisibility()
                } else {
                    rvMessages.adapter = adapter
                    updateChatVisibility()
                    loadChats()
                }
            }
        }

        btnNewChat.setOnClickListener {
            MenuHelper.showNewChatMenu(this@MessagesActivity)
        }

        loadChats()
        loadGroups()
    }

    private fun updateGroupVisibility() {
        if (groupSummaries.isEmpty()) {
            rvMessages.visibility = View.GONE
            tvEmptyGroups.text = "Keine Gruppen verfügbar"
            tvEmptyGroups.visibility = View.VISIBLE
        } else {
            rvMessages.visibility = View.VISIBLE
            tvEmptyGroups.visibility = View.GONE
        }
    }

    private fun updateChatVisibility() {
        if (chatSummaries.isEmpty()) {
            rvMessages.visibility = View.GONE
            tvEmptyGroups.text = "Keine Chats verfügbar"
            tvEmptyGroups.visibility = View.VISIBLE
        } else {
            rvMessages.visibility = View.VISIBLE
            tvEmptyGroups.visibility = View.GONE
        }
    }

    private fun loadGroups() {
        lifecycleScope.launch {
            val currentUser = localDb.userDao().getCurrentUser() ?: return@launch
            val myUid = currentUser.uid
            if (myUid.isEmpty()) return@launch

            db.collection("groups").whereArrayContains("memberUids", myUid)
                .addSnapshotListener { snapshot, e ->
                    if (e != null || snapshot == null) return@addSnapshotListener
                    
                    val summaries = mutableListOf<GroupSummary>()
                    
                    lifecycleScope.launch {
                        for (doc in snapshot.documents) {
                            val isRead = doc.getBoolean("readBy_$myUid") ?: true
                            val unreadCount = if (isRead) 0 else (doc.getLong("unreadCount_$myUid")?.toInt() ?: 1)

                            summaries.add(GroupSummary(
                                id = doc.id,
                                name = doc.getString("name") ?: "Gruppe",
                                lastMessage = doc.getString("lastMessageText") ?: "Keine Nachrichten",
                                timestamp = doc.getLong("lastMessageTimestamp") ?: doc.getLong("createdAt") ?: 0L,
                                picUrl = doc.getString("groupPicUrl") ?: "default",
                                unreadCount = unreadCount,
                                isRead = isRead,
                                photoUpdatedAt = doc.getLong("groupPhotoUpdatedAt") ?: 0L
                            ))
                        }
                        
                        groupSummaries.clear()
                        groupSummaries.addAll(summaries.sortedByDescending { it.timestamp })
                        groupAdapter.notifyDataSetChanged()
                        if (isGroupsTab) updateGroupVisibility()
                    }
                }
        }
    }

    inner class GroupAdapter(
        private val list: List<GroupSummary>,
        private val onClick: (GroupSummary) -> Unit
    ) : RecyclerView.Adapter<GroupAdapter.GVH>() {
        inner class GVH(v: View) : RecyclerView.ViewHolder(v) {
            val iv: ImageView = v.findViewById(R.id.ivChatListAvatar)
            val tvN: TextView = v.findViewById(R.id.tvChatListName)
            val tvL: TextView = v.findViewById(R.id.tvChatListLastMessage)
            val tvT: TextView = v.findViewById(R.id.tvChatListTime)
            val tvUnread: TextView = v.findViewById(R.id.tvUnreadCounter)
        }
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = 
            GVH(LayoutInflater.from(parent.context).inflate(R.layout.item_direct_chat_list, parent, false))
        override fun onBindViewHolder(holder: GVH, position: Int) {
            val g = list[position]
            holder.tvN.text = g.name
            holder.tvL.text = g.lastMessage
            holder.tvT.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(g.timestamp))
            
            if (!g.isRead) {
                holder.tvL.setTypeface(null, android.graphics.Typeface.BOLD)
                holder.tvL.setTextColor(android.graphics.Color.WHITE)
            } else {
                holder.tvL.setTypeface(null, android.graphics.Typeface.NORMAL)
                holder.tvL.setTextColor(android.graphics.Color.parseColor("#AAAAAA"))
            }

            if (g.unreadCount > 0) {
                holder.tvUnread.visibility = View.VISIBLE
                holder.tvUnread.text = if (g.unreadCount > 99) "99+" else g.unreadCount.toString()
            } else {
                holder.tvUnread.visibility = View.GONE
            }

            val isDefault = g.picUrl == "default" || g.picUrl == "default_group" || g.picUrl.isNullOrEmpty()
            if (isDefault) {
                holder.iv.setImageResource(R.drawable.ic_person)
                holder.iv.imageTintList = android.content.res.ColorStateList.valueOf(
                    ThemeHelper.getColorFromAttr(holder.itemView.context, R.attr.text_secondary)
                )
                holder.iv.colorFilter = null
                val padding = (8 * holder.itemView.resources.displayMetrics.density).toInt()
                holder.iv.setPadding(padding, padding, padding, padding)
            } else {
                holder.iv.imageTintList = null
                holder.iv.colorFilter = null
                holder.iv.setPadding(0, 0, 0, 0)
                val req = Glide.with(holder.iv.context)
                    .load(g.picUrl)
                    .placeholder(R.drawable.ic_person)
                    .circleCrop()
                val finalReq = if (g.photoUpdatedAt > 0L) {
                    req.signature(com.bumptech.glide.signature.ObjectKey("${g.picUrl}_${g.photoUpdatedAt}"))
                } else req
                finalReq.into(holder.iv)
            }
            holder.itemView.setOnClickListener { onClick(g) }
        }
        override fun getItemCount() = list.size
    }

    private fun loadChats() {
        lifecycleScope.launch {
            UserUIHelper.addCategoryPhotoObserver(categoryPhotoObserver)
            val currentUser = localDb.userDao().getCurrentUser() ?: return@launch
            val myUsername = currentUser.save_username.lowercase().trim()
            val myUid = currentUser.uid
            val myKey = myUid.ifEmpty { myUsername }
            adapter.currentUsername = myUsername
            adapter.currentUserUid = myKey
            ensureKundenservice(myUid)

            // Alte Listener entfernen, falls vorhanden
            chatListener?.remove()

            // 1. SnapshotListener für Echtzeit-Updates der Chat-Liste via UID
            chatListener = db.collection("direct_chats")
                .whereArrayContains("uids", myUid)
                .addSnapshotListener { snapshot, e ->
                    if (e != null || snapshot == null) return@addSnapshotListener
                    
                    lifecycleScope.launch {
                        // 2. Lade alle akzeptierten Freundschaften via UID
                        val friendshipSnap = db.collection("friendships")
                            .whereArrayContains("uids", myUid)
                            .whereEqualTo("status", "accepted")
                            .get().await()

                        val friendshipMap = friendshipSnap.documents.associate { doc ->
                            val uids = doc.get("uids") as? List<String> ?: emptyList()
                            val otherUid = uids.firstOrNull { it != myUid } ?: ""
                            
                            val users = doc.get("users") as? List<String> ?: emptyList()
                            val otherName = users.firstOrNull { it.lowercase().trim() != myUsername } ?: ""
                            
                            otherUid to (doc.getLong("timestamp") ?: 0L)
                        }

                        // 3. Profile laden (sicher ueber Dokument-ID + Fallback auf uid)
                        val otherUids = snapshot.documents.mapNotNull { doc ->
                            val uids = doc.get("uids") as? List<String> ?: return@mapNotNull null
                            uids.firstOrNull { it != myUid }
                        }.distinct()

                        val allRelevantUids = (otherUids + friendshipMap.keys).distinct()
                        val profileMap = UserUIHelper.fetchUsersByUids(db, allRelevantUids)
                        
                        val finalSummariesMap = mutableMapOf<String, DirectMessagesAdapter.DirectChatSummary>()

                        for (doc in snapshot.documents) {
                            val uids = doc.get("uids") as? List<String> ?: continue
                            val otherUid = uids.firstOrNull { it != myUid } ?: continue
                            val isKsDoc = otherUid == "kundenservice" || doc.getBoolean("isKundenservice") == true

                            val foundProfile = profileMap[otherUid]
                            val isDeleted = !isKsDoc && foundProfile == null

                            val otherProfile = when {
                                isKsDoc -> (foundProfile ?: UserProfile(
                                    uid = "kundenservice",
                                    view_username = "Kundenservice",
                                    save_username = "kundenservice",
                                    profilePicUrl = (doc.get("userAvatars") as? Map<*, *>)?.get("kundenservice")?.toString().orEmpty().ifBlank { "default" },
                                    bio = "Dein Kundenservice. Schreib uns, wir helfen dir."
                                )).copy(
                                    uid = "kundenservice",
                                    view_username = "Kundenservice",
                                    save_username = "kundenservice",
                                    isVerified = true,
                                    isOnline = true,
                                    showStatus = true
                                )
                                foundProfile != null -> foundProfile
                                else -> UserProfile(
                                    uid = otherUid,
                                    view_username = "Konto gelöscht"
                                )
                            }

                            val friendshipTimestamp = friendshipMap[otherUid] ?: 0L
                            val chatId = doc.id
                            
                            val cachedText = doc.getString("lastMessageText")
                            val cachedSender = doc.getString("lastMessageSender")
                            val cachedSenderUid = doc.getString("lastMessageSenderUid")
                            val cachedTimestamp = doc.getLong("lastMessageTimestamp")
                            
                            val isReadByMe = doc.getBoolean("readBy_$myKey") ?: true
                            val unreadCount = if (isReadByMe) 0 else (doc.getLong("unreadCount_$myKey")?.toInt() ?: 1)
                            
                            var sender = ""
                            var content = ""
                            var timestamp = 0L
                            var hasMessages = false

                            if (cachedTimestamp != null && cachedTimestamp > 0) {
                                hasMessages = true
                                timestamp = cachedTimestamp
                                sender = cachedSenderUid ?: cachedSender ?: ""
                                content = if (cachedText.isNullOrEmpty()) "Medien" else cachedText
                            } else {
                                // Fallback: Letzte Nachricht aus Subcollection laden
                                val lastMsgDoc = db.collection("direct_chats").document(chatId)
                                    .collection("messages")
                                    .orderBy("timestamp", Query.Direction.DESCENDING)
                                    .limit(1)
                                    .get().await()
                                
                                hasMessages = !lastMsgDoc.isEmpty
                                if (hasMessages) {
                                    val docMsg = lastMsgDoc.documents[0]
                                    sender = docMsg.getString("senderUid") ?: docMsg.getString("sender") ?: ""
                                    val text = docMsg.getString("text")
                                    val audio = docMsg.getString("audioUrl")
                                    content = when {
                                        !text.isNullOrEmpty() -> text
                                        !audio.isNullOrEmpty() -> "🎤 Sprachnachricht"
                                        else -> "Medien"
                                    }
                                    timestamp = docMsg.getLong("timestamp") ?: 0L
                                }
                            }
                            
                            if (!isKsDoc && !hasMessages && friendshipTimestamp == 0L) continue

                            val finalLastMsgText = when {
                                isDeleted -> "Dieser Account wurde gelöscht."
                                isKsDoc && !hasMessages -> "Schreib uns, wir helfen dir."
                                !hasMessages && friendshipTimestamp > 0 -> "Jetzt Chat beginnen"
                                else -> content
                            }
                            val displayTimestamp = if (isDeleted || !hasMessages) 0L else timestamp

                            finalSummariesMap[if (isKsDoc) "kundenservice" else otherUid] = DirectMessagesAdapter.DirectChatSummary(
                                chatId, otherProfile, finalLastMsgText, displayTimestamp, isDeleted, friendshipTimestamp, sender, isReadByMe, unreadCount
                            )
                        }

                        // Freunde ohne Chat-Dokument hinzufügen
                        for ((friendUid, fTimestamp) in friendshipMap) {
                            if (!finalSummariesMap.containsKey(friendUid)) {
                                val isKsFriend = friendUid == "kundenservice"
                                val otherProfile = if (isKsFriend) {
                                    (profileMap[friendUid] ?: UserProfile(
                                        uid = "kundenservice",
                                        view_username = "Kundenservice",
                                        save_username = "kundenservice",
                                        bio = "Dein Kundenservice. Schreib uns, wir helfen dir."
                                    )).copy(
                                        uid = "kundenservice",
                                        view_username = "Kundenservice",
                                        save_username = "kundenservice",
                                        isVerified = true,
                                        isOnline = true,
                                        showStatus = true
                                    )
                                } else {
                                    profileMap[friendUid] ?: UserProfile(
                                        uid = friendUid,
                                        view_username = "Nutzer"
                                    )
                                }
                                val sortedUids = listOf(myUid, friendUid).sorted()
                                val chatId = "${sortedUids[0]}_${sortedUids[1]}"

                                finalSummariesMap[friendUid] = DirectMessagesAdapter.DirectChatSummary(
                                    chatId,
                                    otherProfile,
                                    if (isKsFriend) "Schreib uns, wir helfen dir." else "Jetzt Chat beginnen",
                                    0L,
                                    false,
                                    fTimestamp,
                                    "",
                                    true
                                )
                            }
                        }

                        // Kundenservice ist ein virtuelles Team-Postfach (alle Mitarbeiter mit Kategorie Kundenservice + Admin als Backup):
                        // Immer oben in der Chatliste erreichbar, auch ohne eigenes users/kundenservice Konto.
                        if (myUid.isNotEmpty() && myUid != "kundenservice" && !myUid.startsWith("WT-") && !finalSummariesMap.containsKey("kundenservice")) {
                            val ksProfile = (profileMap["kundenservice"] ?: UserProfile(
                                uid = "kundenservice",
                                view_username = "Kundenservice",
                                save_username = "kundenservice",
                                bio = "Dein Kundenservice. Schreib uns, wir helfen dir."
                            )).copy(
                                uid = "kundenservice",
                                view_username = "Kundenservice",
                                save_username = "kundenservice",
                                isVerified = true,
                                isOnline = true,
                                showStatus = true
                            )
                            val ksChatId = listOf(myUid, "kundenservice").sorted().joinToString("_")
                            finalSummariesMap["kundenservice"] = DirectMessagesAdapter.DirectChatSummary(
                                ksChatId, ksProfile, "Schreib uns, wir helfen dir.", 0L, false, 0L, "", true
                            )
                        }

                        chatSummaries.clear()
                        // Kundenservice immer ganz oben in der Chatliste
                        chatSummaries.addAll(finalSummariesMap.values.sortedWith(
                            compareBy<DirectMessagesAdapter.DirectChatSummary> { if (it.targetUser.uid == "kundenservice") 0 else 1 }
                                .thenByDescending { it.timestamp }
                                .thenBy { it.friendshipTimestamp }
                        ))
                        
                        adapter.notifyDataSetChanged()
                        if (!isGroupsTab) updateChatVisibility()
                    }
                }
        }
    }

    // Kundenservice als virtuelles Team-Postfach sicherstellen (kein Schreibversuch auf users/kundenservice für normale Mitglieder)
    private suspend fun ensureKundenservice(myUid: String) {
        if (myUid.isEmpty() || myUid == "kundenservice" || myUid.startsWith("WT-")) return
        try {
            val ksPic = try {
                val ksSnap = db.collection("users").document("kundenservice").get().await()
                ksSnap.getString("profilePicUrl")?.takeIf { it.isNotBlank() } ?: "default"
            } catch (_: Exception) {
                "default"
            }
            val sortedKs = listOf(myUid, "kundenservice").sorted()
            val chatRef = db.collection("direct_chats").document("${sortedKs[0]}_${sortedKs[1]}")
            if (!chatRef.get().await().exists()) {
                chatRef.set(
                    mapOf(
                        "uids" to listOf(myUid, "kundenservice"),
                        "users" to listOf(myUid, "kundenservice"),
                        "userNames" to mapOf("kundenservice" to "Kundenservice"),
                        "userAvatars" to mapOf("kundenservice" to ksPic),
                        "lastMessageText" to "Schreib uns, wir helfen dir.",
                        "lastMessageTimestamp" to System.currentTimeMillis(),
                        "isKundenservice" to true,
                        "createdAt" to System.currentTimeMillis()
                    )
                ).await()
            }
        } catch (e: Exception) {
            android.util.Log.e("MessagesActivity", "ensureKundenservice: ${e.message}")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        UserUIHelper.removeCategoryPhotoObserver(categoryPhotoObserver)
        chatListener?.remove()
    }
}
