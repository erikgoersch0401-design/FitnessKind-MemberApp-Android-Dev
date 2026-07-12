package com.example.fitnesskindv6

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.firebase.Firebase
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class MessagesBottomSheet : BottomSheetDialogFragment() {

    private val db = Firebase.firestore
    private val localDb by lazy { AppDatabase.getDatabase(requireContext()) }
    
    private lateinit var rvMessages: RecyclerView
    private lateinit var tvEmptyGroups: TextView
    private lateinit var btnTabChats: Button
    private lateinit var btnTabGroups: Button
    private lateinit var fabNewChat: FloatingActionButton
    
    private val chatSummaries = mutableListOf<DirectMessagesAdapter.DirectChatSummary>()
    private lateinit var adapter: DirectMessagesAdapter
    private var isGroupsTab = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NORMAL, R.style.CustomBottomSheetDialogTheme)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.bottom_messages_list, container, false)

        rvMessages = view.findViewById(R.id.rvMessages)
        tvEmptyGroups = view.findViewById(R.id.tvEmptyGroups)
        btnTabChats = view.findViewById(R.id.btnTabChats)
        btnTabGroups = view.findViewById(R.id.btnTabGroups)
        fabNewChat = view.findViewById(R.id.fabNewChat)
        val btnClose = view.findViewById<Button>(R.id.btnMessagesClose)

        btnClose.setOnClickListener { dismiss() }

        adapter = DirectMessagesAdapter(chatSummaries) { summary ->
            // Fetch full UserProfile for DirectChatBottomSheet
            db.collection("users").document(summary.targetUsername).get()
                .addOnSuccessListener { doc ->
                    val profile = doc.toObject(UserProfile::class.java)
                        ?: UserProfile(
                            username = summary.targetUsername,
                            profileName = summary.targetProfileName,
                            profilePicUrl = summary.targetProfilePic
                        )
                    DirectChatBottomSheet(profile).show(parentFragmentManager, "DirectChat")
                }
        }
        rvMessages.layoutManager = LinearLayoutManager(context)
        rvMessages.adapter = adapter

        btnTabChats.setOnClickListener { switchTab(false) }
        btnTabGroups.setOnClickListener { switchTab(true) }
        
        fabNewChat.setOnClickListener {
            NewChatBottomSheet().show(parentFragmentManager, "NewChat")
        }

        loadChats()

        return view
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val dialog = dialog as? BottomSheetDialog
        val bottomSheet = dialog?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
        if (bottomSheet != null) {
            val behavior = BottomSheetBehavior.from(bottomSheet)
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
        }
    }

    private fun switchTab(groups: Boolean) {
        isGroupsTab = groups
        if (groups) {
            btnTabGroups.setTextColor(ContextCompat.getColor(requireContext(), R.color.white)) // Angenommen weiß ist aktiv
            btnTabGroups.paint.isFakeBoldText = true
            btnTabChats.setTextColor(ContextCompat.getColor(requireContext(), android.R.color.darker_gray))
            btnTabChats.paint.isFakeBoldText = false
            
            rvMessages.visibility = View.GONE
            tvEmptyGroups.visibility = View.VISIBLE
        } else {
            btnTabChats.setTextColor(ContextCompat.getColor(requireContext(), R.color.white))
            btnTabChats.paint.isFakeBoldText = true
            btnTabGroups.setTextColor(ContextCompat.getColor(requireContext(), android.R.color.darker_gray))
            btnTabGroups.paint.isFakeBoldText = false
            
            rvMessages.visibility = View.VISIBLE
            tvEmptyGroups.visibility = View.GONE
            loadChats()
        }
    }

    private fun loadChats() {
        lifecycleScope.launch {
            val currentUser = localDb.userDao().getCurrentUser() ?: return@launch
            val myUsername = currentUser.username
            val favStudio = currentUser.favoriteStudio ?: ""

            // 1. Lade aktive Chats aus Firestore
            val snapshot = db.collection("direct_chats")
                .get().await()
            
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

            // 2. Pflicht-Chats hinzufügen falls nicht vorhanden
            // a) FitnessKind
            if (!handledUsers.contains("FitnessKind")) {
                loadedSummaries.add(DirectMessagesAdapter.DirectChatSummary(
                    "", "FitnessKind", "FitnessKind Support", "default", "Offizieller Support", System.currentTimeMillis()
                ))
            }

            // b) Studioleiter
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
                    if (lUsername.isNotEmpty() && !handledUsers.contains(lUsername)) {
                        loadedSummaries.add(DirectMessagesAdapter.DirectChatSummary(
                            "", lUsername, it.getString("profileName") ?: lUsername, 
                            it.getString("profilePicUrl") ?: "default", "Dein Studioleiter", System.currentTimeMillis()
                        ))
                    }
                }
            }

            chatSummaries.clear()
            chatSummaries.addAll(loadedSummaries.sortedByDescending { it.timestamp })
            adapter.notifyDataSetChanged()
        }
    }
}