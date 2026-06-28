package com.example.fitnesskindv6

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.firebase.Firebase
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class DirectMessagesListActivity : AppCompatActivity() {

    private val db = Firebase.firestore
    private val localDb by lazy { AppDatabase.getDatabase(this) }

    private lateinit var rvMessages: RecyclerView
    private lateinit var tvEmptyGroups: TextView
    private lateinit var pbLoading: android.widget.ProgressBar
    private lateinit var btnTabChats: Button
    private lateinit var btnTabGroups: Button
    private lateinit var fabNewChat: FloatingActionButton

    private val chatSummaries = mutableListOf<DirectMessagesAdapter.DirectChatSummary>()
    private lateinit var adapter: DirectMessagesAdapter
    private var isGroupsTab = false
    private var loadJob: kotlinx.coroutines.Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 1. Edge-to-Edge aktivieren
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_messages_list)

        // UI-Komponenten initialisieren
        rvMessages = findViewById(R.id.rvMessages)
        tvEmptyGroups = findViewById(R.id.tvEmptyGroups)
        pbLoading = findViewById(R.id.pbLoading)
        btnTabChats = findViewById(R.id.btnTabChats)
        btnTabGroups = findViewById(R.id.btnTabGroups)
        fabNewChat = findViewById(R.id.fabNewChat)

        val messagesHeader = findViewById<android.view.View>(R.id.messagesHeader)
        val bottomNavigation = findViewById<android.view.View>(R.id.bottomNavigation)
        val root = findViewById<android.view.View>(R.id.messagesRoot)

        // 2. Android-Systemleisten Padding abfangen
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root) { _, windowInsets ->
            val statusBarInsets = windowInsets.getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars())
            val navigationBarInsets = windowInsets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars())

            messagesHeader.setPadding(0, statusBarInsets.top, 0, 0)
            
            // Die Höhe der Hotbar anpassen, damit sie nicht gequetscht wird
            val baseHeight = (70 * resources.displayMetrics.density).toInt()
            bottomNavigation.layoutParams.height = baseHeight + navigationBarInsets.bottom
            bottomNavigation.setPadding(0, 0, 0, navigationBarInsets.bottom)

            windowInsets
        }

        // Adapter aufsetzen mit Unterscheidung für Einzelchat und Gruppe
        adapter = DirectMessagesAdapter(chatSummaries) { summary ->
            val intent = Intent(this, DirectChatActivity::class.java).apply {
                putExtra("targetUsername", summary.targetUsername)
                putExtra("targetProfileName", summary.targetProfileName)
                putExtra("chatId", summary.chatId)
                putExtra("isGroup", summary.targetUsername == "GROUP_CHAT")
            }
            startActivity(intent)
        }
        rvMessages.layoutManager = LinearLayoutManager(this)
        rvMessages.adapter = adapter

        btnTabChats.setOnClickListener { switchTab(false) }
        btnTabGroups.setOnClickListener { switchTab(true) }

        // Slide-In-Menü über Plus-Button öffnen
        fabNewChat.setOnClickListener {
            val bottomSheet = NewChatBottomSheet()
            bottomSheet.show(supportFragmentManager, "NewChatBottomSheet")
        }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        setupBottomNavigation()
        loadChats()
    }

    private fun setupBottomNavigation() {
        findViewById<android.widget.LinearLayout>(R.id.btnNavHome).setOnClickListener {
            val intent = Intent(this, ProfileActivity::class.java).apply {
                putExtra("NAVIGATE_TO", "HOME")
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            startActivity(intent)
        }
        findViewById<android.widget.LinearLayout>(R.id.btnNavTraining).setOnClickListener {
            val intent = Intent(this, ProfileActivity::class.java).apply {
                putExtra("NAVIGATE_TO", "TRAINING")
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            startActivity(intent)
        }
        findViewById<android.widget.LinearLayout>(R.id.btnNavCommunity).setOnClickListener {
            // Bereits hier
        }
        findViewById<android.widget.LinearLayout>(R.id.btnNavKiCoach).setOnClickListener {
            val intent = Intent(this, ProfileActivity::class.java).apply {
                putExtra("NAVIGATE_TO", "CROWNBOT")
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            startActivity(intent)
        }
    }

    private fun switchTab(groups: Boolean) {
        isGroupsTab = groups
        
        btnTabChats.isSelected = !groups
        btnTabGroups.isSelected = groups

        if (groups) {
            btnTabGroups.setTextColor(ContextCompat.getColor(this, android.R.color.white))
            btnTabGroups.paint.isFakeBoldText = true
            btnTabChats.setTextColor(ContextCompat.getColor(this, android.R.color.darker_gray))
            btnTabChats.paint.isFakeBoldText = false
        } else {
            btnTabChats.setTextColor(ContextCompat.getColor(this, android.R.color.white))
            btnTabChats.paint.isFakeBoldText = true
            btnTabGroups.setTextColor(ContextCompat.getColor(this, android.R.color.darker_gray))
            btnTabGroups.paint.isFakeBoldText = false
        }
        
        // Clear summaries and notify so the list empties while loading new tab
        chatSummaries.clear()
        adapter.notifyDataSetChanged()

        loadChats()
    }

    private fun loadChats() {
        loadJob?.cancel()
        pbLoading.visibility = View.VISIBLE
        tvEmptyGroups.visibility = View.GONE

        loadJob = lifecycleScope.launch {
            val currentUser = localDb.userDao().getCurrentUser() ?: return@launch
            val myUsername = currentUser.username
            val favStudio = currentUser.favoriteStudio ?: ""
            val isMember = currentUser.isMember

            val loadedSummaries = mutableListOf<DirectMessagesAdapter.DirectChatSummary>()

            if (!isMember) {
                // Interessenten sehen nur FitnessKind Support und FAB ausblenden
                fabNewChat.visibility = View.GONE
                btnTabGroups.visibility = View.GONE
                
                loadedSummaries.add(DirectMessagesAdapter.DirectChatSummary("", "FitnessKing Admin", "FitnessKing Admin", "default", "Schreib uns bei Fragen!", System.currentTimeMillis()))
                
                chatSummaries.clear()
                chatSummaries.addAll(loadedSummaries)
                pbLoading.visibility = View.GONE
                rvMessages.visibility = View.VISIBLE
                adapter.notifyDataSetChanged()
                return@launch
            }

            // Normaler Ablauf für Mitglieder
            fabNewChat.visibility = View.VISIBLE
            btnTabGroups.visibility = View.VISIBLE

            if (isGroupsTab) {
                // --- GRUPPEN AUS FIRESTORE LADEN ---
                val snapshot = db.collection("groups")
                    .whereArrayContains("members", myUsername)
                    .get().await()

                for (doc in snapshot.documents) {
                    val groupId = doc.id
                    val groupName = doc.getString("name") ?: "Gruppe"
                    val groupPic = doc.getString("groupPicUrl") ?: "default_group"
                    val createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis()

                    val lastMsgDoc = db.collection("groups").document(groupId)
                        .collection("messages")
                        .orderBy("timestamp", Query.Direction.DESCENDING)
                        .limit(1)
                        .get().await()

                    val lastMsgText = if (!lastMsgDoc.isEmpty) {
                        lastMsgDoc.documents[0].getString("text") ?: "Medien"
                    } else {
                        "Gruppe wurde erstellt"
                    }

                    val timestamp = if (!lastMsgDoc.isEmpty) {
                        lastMsgDoc.documents[0].getLong("timestamp") ?: createdAt
                    } else {
                        createdAt
                    }

                    loadedSummaries.add(DirectMessagesAdapter.DirectChatSummary(
                        groupId, "GROUP_CHAT", groupName, groupPic, lastMsgText, timestamp
                    ))
                }
            } else {
                // --- NORMALE DIRECT CHATS LADEN ---
                val snapshot = db.collection("direct_chats").get().await()
                val activeDocs = snapshot.documents.filter { it.id.contains(myUsername) }
                val handledUsers = mutableSetOf<String>()

                for (doc in activeDocs) {
                    val chatId = doc.id
                    val otherUsername = chatId.split("_").firstOrNull { it != myUsername } ?: continue

                    val lastMsgDoc = db.collection("direct_chats").document(chatId)
                        .collection("messages")
                        .orderBy("timestamp", Query.Direction.DESCENDING)
                        .limit(1)
                        .get().await()

                    var lastMsgText = if (!lastMsgDoc.isEmpty) lastMsgDoc.documents[0].getString("text") ?: "Medien" else "Keine Nachrichten"
                    val timestamp = if (!lastMsgDoc.isEmpty) lastMsgDoc.documents[0].getLong("timestamp") ?: 0L else 0L
                    val lastSender = if (!lastMsgDoc.isEmpty) lastMsgDoc.documents[0].getString("sender") ?: "" else ""

                    if (lastSender != myUsername && lastSender.isNotEmpty()) {
                        val myMsgs = db.collection("direct_chats").document(chatId)
                            .collection("messages")
                            .whereEqualTo("sender", myUsername)
                            .limit(1).get().await()

                        if (myMsgs.isEmpty) {
                            lastMsgText = "📩 Neue Chat-Anfrage!"
                        }
                    }

                    val otherProfile = db.collection("users").document(otherUsername).get().await()
                    val profileName = otherProfile.getString("profileName") ?: otherUsername
                    val profilePic = otherProfile.getString("profilePicUrl") ?: "default"

                    loadedSummaries.add(DirectMessagesAdapter.DirectChatSummary(
                        chatId, otherUsername, profileName, profilePic, lastMsgText, timestamp
                    ))
                    handledUsers.add(otherUsername)
                }

                if (!handledUsers.contains("FitnessKing Admin")) {
                    loadedSummaries.add(DirectMessagesAdapter.DirectChatSummary("", "FitnessKing Admin", "FitnessKing Admin", "default", "Offizieller Support", System.currentTimeMillis()))
                }
                if (favStudio.isNotEmpty()) {
                    val leiterQuery = db.collection("users").whereEqualTo("favoriteStudio", favStudio).get().await()
                    val leiter = leiterQuery.documents.firstOrNull { (it.get("statusList") as? List<*>)?.contains("Studioleitung") == true }
                    leiter?.let {
                        val lUsername = it.getString("username") ?: ""
                        if (lUsername.isNotEmpty() && !handledUsers.contains(lUsername)) {
                            loadedSummaries.add(DirectMessagesAdapter.DirectChatSummary("", lUsername, it.getString("profileName") ?: lUsername, it.getString("profilePicUrl") ?: "default", "Dein Studioleiter", System.currentTimeMillis()))
                        }
                    }
                }
            }

            chatSummaries.clear()
            chatSummaries.addAll(loadedSummaries.sortedByDescending { it.timestamp })

            pbLoading.visibility = View.GONE

            if (isGroupsTab && chatSummaries.isEmpty()) {
                tvEmptyGroups.visibility = View.VISIBLE
                rvMessages.visibility = View.GONE
            } else {
                tvEmptyGroups.visibility = View.GONE
                rvMessages.visibility = View.VISIBLE
            }

            adapter.notifyDataSetChanged()
        }
    }
}