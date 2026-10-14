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
            if (summary.isDeletedAccount) {
                // Remove chat from list and Firestore
                lifecycleScope.launch {
                    try {
                        if (summary.chatId.isNotEmpty()) {
                            db.collection("direct_chats").document(summary.chatId).delete().await()
                            // Also delete messages subcollection (optional, but good for cleanup)
                            // Firestore doesn't delete subcollections automatically, but for simplicity we just delete the doc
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
        
        // Initialer Zustand
        btnTabChats.isSelected = true

        btnNewChat.setOnClickListener {
            MenuHelper.showNewChatMenu(this@MessagesActivity)
        }

        loadChats()
        loadGroups()
    }

    private fun switchTab(groups: Boolean) {
        isGroupsTab = groups
        if (groups) {
            btnTabGroups.isSelected = true
            btnTabGroups.setTextColor(android.graphics.Color.WHITE)
            btnTabGroups.setTypeface(null, android.graphics.Typeface.BOLD)

            btnTabChats.isSelected = false
            btnTabChats.setTextColor(android.graphics.Color.parseColor("#AAAAAA"))
            btnTabChats.setTypeface(null, android.graphics.Typeface.NORMAL)

            rvMessages.adapter = groupAdapter
            updateGroupVisibility()
        } else {
            btnTabChats.isSelected = true
            btnTabChats.setTextColor(android.graphics.Color.WHITE)
            btnTabChats.setTypeface(null, android.graphics.Typeface.BOLD)

            btnTabGroups.isSelected = false
            btnTabGroups.setTextColor(android.graphics.Color.parseColor("#AAAAAA"))
            btnTabGroups.setTypeface(null, android.graphics.Typeface.NORMAL)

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
                    
                    val summaries = mutableListOf<GroupSummary>()
                    
                    lifecycleScope.launch {
                        for (doc in snapshot.documents) {
                            val members = doc.get("members") as? List<String> ?: emptyList()
                            
                            // Check if members still exist
                            val existingMembers = mutableListOf<String>()
                            for (member in members) {
                                val userDoc = db.collection("users").document(member).get().await()
                                if (userDoc.exists()) {
                                    existingMembers.add(member)
                                }
                            }

                            if (existingMembers.size <= 1) {
                                // Delete group if only one or zero members left
                                db.collection("groups").document(doc.id).delete()
                                continue
                            }

                            if (existingMembers.size != members.size) {
                                // Update members list if someone was deleted
                                db.collection("groups").document(doc.id).update("members", existingMembers)
                            }

                            if (existingMembers.contains(myUsername)) {
                                summaries.add(GroupSummary(
                                    id = doc.id,
                                    name = doc.getString("name") ?: "Gruppe",
                                    lastMessage = "Keine Nachrichten",
                                    timestamp = doc.getLong("createdAt") ?: 0L,
                                    picUrl = doc.getString("groupPicUrl") ?: "default"
                                ))
                            }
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

                val otherProfileDoc = db.collection("users").document(otherUsername).get().await()
                val isDeleted = !otherProfileDoc.exists()
                
                val profileName = if (isDeleted) "Konto gelöscht" else (otherProfileDoc.getString("profileName") ?: otherUsername)
                val profilePic = if (isDeleted) "default" else (otherProfileDoc.getString("profilePicUrl") ?: "default")
                val finalLastMsg = if (isDeleted) "" else lastMsgText

                loadedSummaries.add(DirectMessagesAdapter.DirectChatSummary(
                    chatId, otherUsername, profileName, profilePic, finalLastMsg, timestamp, isDeleted
                ))
                handledUsers.add(otherUsername)
            }

            // 2. Load Service Request (FitnessKing) if it exists
            val serviceLastMsgDoc = db.collection("service_requests")
                .document(myUsername)
                .collection("messages")
                .orderBy("timestamp", Query.Direction.DESCENDING)
                .limit(1)
                .get().await()

            chatSummaries.clear()
            if (!serviceLastMsgDoc.isEmpty) {
                val serviceLastMsgText = serviceLastMsgDoc.documents[0].getString("text") ?: "Medien"
                val serviceTimestamp = serviceLastMsgDoc.documents[0].getLong("timestamp") ?: 0L

                val adminSummary = DirectMessagesAdapter.DirectChatSummary(
                    "", "FitnessKing", "FitnessKing Admin", "default", serviceLastMsgText, serviceTimestamp, false
                )
                chatSummaries.add(adminSummary)
            }

            chatSummaries.addAll(loadedSummaries.sortedByDescending { it.timestamp })
            
            adapter.notifyDataSetChanged()
        }
    }
}
