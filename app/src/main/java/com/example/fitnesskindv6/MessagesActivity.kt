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
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.firebase.Firebase
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.firestore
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
    
    private val chatSummaries = mutableListOf<DirectMessagesAdapter.DirectChatSummary>()
    private lateinit var adapter: DirectMessagesAdapter
    private val groupSummaries = mutableListOf<GroupSummary>()
    private lateinit var groupAdapter: GroupAdapter
    private var isGroupsTab = false

    data class GroupSummary(
        val id: String,
        val name: String,
        val lastMessage: String,
        val timestamp: Long,
        val picUrl: String
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_messages)

        rvMessages = findViewById(R.id.rvMessages)
        tvEmptyGroups = findViewById(R.id.tvEmptyGroups)
        btnTabChats = findViewById(R.id.btnTabChats)
        btnTabGroups = findViewById(R.id.btnTabGroups)
        btnNewChat = findViewById(R.id.btnNewChat)
        btnBack = findViewById(R.id.btnBack)

        btnBack.setOnClickListener { finish() }

        adapter = DirectMessagesAdapter(chatSummaries) { summary ->
            db.collection("users").document(summary.targetUsername).get()
                .addOnSuccessListener { doc ->
                    val profile = doc.toObject(UserProfile::class.java)
                        ?: UserProfile(
                            username = summary.targetUsername,
                            profileName = summary.targetProfileName,
                            profilePicUrl = summary.targetProfilePic
                        )
                    val intent = Intent(this@MessagesActivity, DirectChatActivity::class.java).apply {
                        putExtra("TARGET_USER", profile)
                    }
                    startActivity(intent)
                }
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

        btnTabChats.setOnClickListener { switchTab(false) }
        btnTabGroups.setOnClickListener { switchTab(true) }
        
        btnNewChat.setOnClickListener {
            NewChatBottomSheet().show(supportFragmentManager, "NewChat")
        }

        loadChats()
        loadGroups()
    }

    private fun switchTab(groups: Boolean) {
        isGroupsTab = groups
        if (groups) {
            btnTabGroups.setBackgroundResource(R.drawable.bg_tab_bubble)
            btnTabGroups.setTextColor(ContextCompat.getColor(this, android.R.color.white))
            btnTabGroups.paint.isFakeBoldText = true
            
            btnTabChats.setBackgroundResource(R.drawable.bg_tab_bubble_grey)
            btnTabChats.setTextColor(ContextCompat.getColor(this, android.R.color.darker_gray))
            btnTabChats.paint.isFakeBoldText = false
            
            rvMessages.adapter = groupAdapter
            updateGroupVisibility()
        } else {
            btnTabChats.setBackgroundResource(R.drawable.bg_tab_bubble)
            btnTabChats.setTextColor(ContextCompat.getColor(this, android.R.color.white))
            btnTabChats.paint.isFakeBoldText = true
            
            btnTabGroups.setBackgroundResource(R.drawable.bg_tab_bubble_grey)
            btnTabGroups.setTextColor(ContextCompat.getColor(this, android.R.color.darker_gray))
            btnTabGroups.paint.isFakeBoldText = false
            
            rvMessages.adapter = adapter
            rvMessages.visibility = View.VISIBLE
            tvEmptyGroups.visibility = View.GONE
            loadChats()
        }
    }

    private fun updateGroupVisibility() {
        if (groupSummaries.isEmpty()) {
            rvMessages.visibility = View.GONE
            tvEmptyGroups.visibility = View.VISIBLE
        } else {
            rvMessages.visibility = View.VISIBLE
            tvEmptyGroups.visibility = View.GONE
        }
    }

    private fun loadGroups() {
        lifecycleScope.launch {
            val currentUser = localDb.userDao().getCurrentUser() ?: return@launch
            val myUsername = currentUser.username

            db.collection("groups")
                .whereArrayContains("members", myUsername)
                .addSnapshotListener { snapshot, e ->
                    if (e != null || snapshot == null) return@addSnapshotListener
                    
                    val summaries = snapshot.documents.map { doc ->
                        GroupSummary(
                            id = doc.id,
                            name = doc.getString("name") ?: "Gruppe",
                            lastMessage = "Keine Nachrichten",
                            timestamp = doc.getLong("createdAt") ?: 0L,
                            picUrl = doc.getString("groupPicUrl") ?: "default"
                        )
                    }
                    groupSummaries.clear()
                    groupSummaries.addAll(summaries.sortedByDescending { it.timestamp })
                    groupAdapter.notifyDataSetChanged()
                    if (isGroupsTab) updateGroupVisibility()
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
        }
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = 
            GVH(LayoutInflater.from(parent.context).inflate(R.layout.item_direct_chat_list, parent, false))
        override fun onBindViewHolder(holder: GVH, position: Int) {
            val g = list[position]
            holder.tvN.text = g.name
            holder.tvL.text = g.lastMessage
            holder.tvT.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(g.timestamp))
            Glide.with(holder.itemView).load(if(g.picUrl=="default") R.drawable.ic_person else g.picUrl).circleCrop().into(holder.iv)
            holder.itemView.setOnClickListener { onClick(g) }
        }
        override fun getItemCount() = list.size
    }

    private fun loadChats() {
        lifecycleScope.launch {
            val currentUser = localDb.userDao().getCurrentUser() ?: return@launch
            val myUsername = currentUser.username
            val favStudio = currentUser.favoriteStudio ?: ""

            // 1. Load regular chats
            val snapshot = db.collection("direct_chats").get().await()
            val activeDocs = snapshot.documents.filter { it.id.contains(myUsername) }
            val loadedSummaries = mutableListOf<DirectMessagesAdapter.DirectChatSummary>()
            val handledUsers = mutableSetOf<String>()

            for (doc in activeDocs) {
                val chatId = doc.id
                val otherUsername = chatId.split("_").firstOrNull { it != myUsername } ?: continue
                
                val lastMsgDoc = db.collection("direct_chats").document(chatId)
                    .collection("messages")
                    .orderBy("timestamp", Query.Direction.DESCENDING)
                    .limit(1)
                    .get().await()
                
                val lastMsgText = if (!lastMsgDoc.isEmpty) lastMsgDoc.documents[0].getString("text") ?: "Medien" else "Keine Nachrichten"
                val timestamp = if (!lastMsgDoc.isEmpty) lastMsgDoc.documents[0].getLong("timestamp") ?: 0L else 0L

                val otherProfile = db.collection("users").document(otherUsername).get().await()
                val profileName = otherProfile.getString("profileName") ?: otherUsername
                val profilePic = otherProfile.getString("profilePicUrl") ?: "default"

                loadedSummaries.add(DirectMessagesAdapter.DirectChatSummary(
                    chatId, otherUsername, profileName, profilePic, lastMsgText, timestamp
                ))
                handledUsers.add(otherUsername)
            }

            // 2. Load Service Request (FitnessKing) last message
            val serviceLastMsgDoc = db.collection("service_requests")
                .document(myUsername)
                .collection("messages")
                .orderBy("timestamp", Query.Direction.DESCENDING)
                .limit(1)
                .get().await()

            val serviceLastMsgText = if (!serviceLastMsgDoc.isEmpty) serviceLastMsgDoc.documents[0].getString("text") ?: "Medien" else "Offizieller Support"
            val serviceTimestamp = if (!serviceLastMsgDoc.isEmpty) serviceLastMsgDoc.documents[0].getLong("timestamp") ?: 0L else System.currentTimeMillis()

            val adminSummary = DirectMessagesAdapter.DirectChatSummary(
                "", "FitnessKing", "FitnessKing Admin", "default", serviceLastMsgText, serviceTimestamp
            )

            // 3. Load Studioleiter if applicable
            if (favStudio.isNotEmpty()) {
                val leiterQuery = db.collection("users")
                    .whereEqualTo("favoriteStudio", favStudio)
                    .get().await()
                
                val leiter = leiterQuery.documents.firstOrNull { 
                    val status = it.get("statusList") as? List<*>
                    status?.contains("Studioleitung") == true
                }
                
                leiter?.let {
                    val lUsername = it.getString("username") ?: ""
                    if (lUsername.isNotEmpty() && !handledUsers.contains(lUsername) && lUsername != "FitnessKing") {
                        loadedSummaries.add(DirectMessagesAdapter.DirectChatSummary(
                            "", lUsername, it.getString("profileName") ?: lUsername, 
                            it.getString("profilePicUrl") ?: "default", "Dein Studioleiter", System.currentTimeMillis()
                        ))
                    }
                }
            }

            chatSummaries.clear()
            // Add other chats sorted by timestamp
            chatSummaries.addAll(loadedSummaries.sortedByDescending { it.timestamp })
            // Prepend FitnessKing Admin to be always first
            chatSummaries.add(0, adminSummary)
            
            adapter.notifyDataSetChanged()
        }
    }
}
