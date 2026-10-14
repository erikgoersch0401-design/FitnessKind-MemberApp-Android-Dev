package com.example.fitnesskindv6

import android.app.Dialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await

class SearchResultBottomSheet : BottomSheetDialogFragment() {

    private val db = Firebase.firestore
    private lateinit var adapter: SearchAdapter
    private val userList = mutableListOf<UserProfile>()
    private val friendshipStatuses = mutableMapOf<String, String>() // username -> status
    private var myUsername: String = ""
    private lateinit var tvTitle: TextView
    private lateinit var tvNoResults: TextView
    private lateinit var tvSummary: TextView

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        dialog.setOnShowListener {
            val bottomSheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            if (bottomSheet != null) {
                val behavior = BottomSheetBehavior.from(bottomSheet)
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.isHideable = true
                behavior.skipCollapsed = true
                bottomSheet.layoutParams.height = ViewGroup.LayoutParams.MATCH_PARENT
            }
        }
        return dialog
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.bottom_sheet_search_results, container, false)

        tvTitle = view.findViewById(R.id.tvSearchTitle)
        tvSummary = view.findViewById(R.id.tvSearchResultsSummary)
        val rvResults = view.findViewById<RecyclerView>(R.id.rvSearchResults)
        tvNoResults = view.findViewById(R.id.tvNoResults)
        val btnClose = view.findViewById<ImageButton>(R.id.btn_close_results)
        val etSearch = view.findViewById<EditText>(R.id.etSearchUserInSheet)
        val btnSubmit = view.findViewById<ImageButton>(R.id.btnSubmitSearchInSheet)

        adapter = SearchAdapter(userList, friendshipStatuses) { userProfile, isAction ->
            if (isAction) {
                sendFriendRequest(userProfile)
            } else {
                val intent = android.content.Intent(requireContext(), OtherUserProfileActivity::class.java).apply {
                    putExtra("TARGET_USER", userProfile)
                    putExtra("FROM_SEARCH", true) // Hilft beim Status-Abgleich falls nötig
                }
                startActivity(intent)
            }
        }
        rvResults.adapter = adapter

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val query = s.toString().trim()
                if (query.isEmpty()) {
                    tvTitle.text = "Freunde finden"
                    userList.clear()
                    friendshipStatuses.clear()
                    adapter.notifyDataSetChanged()
                    tvNoResults.visibility = View.GONE
                    tvSummary.visibility = View.GONE
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        btnSubmit.setOnClickListener {
            val query = etSearch.text.toString().trim()
            if (query.isNotEmpty()) {
                tvTitle.text = "Freunde finden"
                searchUsers(query)
            } else {
                Toast.makeText(context, "Bitte Suchbegriff eingeben", Toast.LENGTH_SHORT).show()
            }
        }

        btnClose.setOnClickListener { dismiss() }

        return view
    }

    private fun searchUsers(searchText: String) {
        val activity = activity as? androidx.appcompat.app.AppCompatActivity ?: return
        activity.lifecycleScope.launch {
            val localDb = AppDatabase.getDatabase(requireContext())
            val currentUser = localDb.userDao().getCurrentUser()
            myUsername = currentUser?.username ?: ""

            // Benutze den zentralen UserSearchManager für globale Suche
            val results = UserSearchManager.searchUsers(searchText, myUsername, SearchType.GLOBAL)
            
            userList.clear()
            userList.addAll(results)

            // Lade Freundschaftsstatus für alle gefundenen Nutzer
            fetchFriendshipStatuses(results.map { it.username })

            tvNoResults.visibility = if (userList.isEmpty()) View.VISIBLE else View.GONE
            tvSummary.visibility = if (userList.isNotEmpty()) View.VISIBLE else View.GONE
            tvSummary.text = "${userList.size} Ergebnisse gefunden"
            
            adapter.notifyDataSetChanged()
        }
    }

    private suspend fun fetchFriendshipStatuses(usernames: List<String>) {
        if (myUsername.isEmpty() || usernames.isEmpty()) return
        
        val normalizedMe = myUsername.lowercase().trim()
        
        try {
            // Wir laden alle relevanten Freundschaften für den aktuellen Nutzer
            val fromMe = db.collection("friendships")
                .whereEqualTo("fromUser", normalizedMe)
                .get().await()

            val toMe = db.collection("friendships")
                .whereEqualTo("toUser", normalizedMe)
                .get().await()

            friendshipStatuses.clear()
            
            // Verarbeite ausgehende Anfragen
            fromMe.forEach { doc ->
                val to = doc.getString("toUser") ?: return@forEach
                val status = doc.getString("status") ?: "none"
                friendshipStatuses[to] = status
            }
            
            // Verarbeite eingehende Anfragen
            toMe.forEach { doc ->
                val from = doc.getString("fromUser") ?: return@forEach
                val status = doc.getString("status") ?: "none"
                // Wenn wir schon eine ausgehende haben (sollte nicht sein, aber sicherheitshalber), 
                // überschreibt accepted alles andere.
                if (status == "accepted") {
                    friendshipStatuses[from] = "accepted"
                } else if (friendshipStatuses[from] != "accepted") {
                    friendshipStatuses[from] = "incoming" // Markiere als eingehend
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun sendFriendRequest(targetUser: UserProfile) {
        val targetUsername = targetUser.username.lowercase().trim()
        if (targetUsername == "fitnesskind") {
            Toast.makeText(context, "Du bist bereits mit @FitnessKind befreundet!", Toast.LENGTH_SHORT).show()
            return
        }
        
        lifecycleScope.launch {
            val normalizedMe = myUsername.lowercase().trim()
            val docId = "${normalizedMe}_${targetUsername}"
            
            val data = hashMapOf(
                "fromUser" to normalizedMe,
                "toUser" to targetUsername,
                "status" to "pending",
                "timestamp" to System.currentTimeMillis()
            )

            db.collection("friendships").document(docId).set(data)
                .addOnSuccessListener {
                    Toast.makeText(context, "Anfrage an @${targetUser.username} gesendet!", Toast.LENGTH_SHORT).show()
                    friendshipStatuses[targetUsername] = "pending"
                    adapter.notifyDataSetChanged()
                    
                    // Benachrichtigung senden
                    FcmNotificationSender.sendNotification(
                        toUsername = targetUsername,
                        type = "friend_request",
                        senderName = myUsername,
                        extraData = mapOf("senderUsername" to myUsername)
                    )
                }
                .addOnFailureListener {
                    Toast.makeText(context, "Fehler beim Senden der Anfrage", Toast.LENGTH_SHORT).show()
                }
        }
    }

    class SearchAdapter(
        private val users: List<UserProfile>,
        private val statuses: Map<String, String>,
        private val onUserClick: (UserProfile, Boolean) -> Unit
    ) : RecyclerView.Adapter<SearchAdapter.ViewHolder>() {
        
        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val ivAvatar: ImageView = view.findViewById(R.id.ivSearchAvatar)
            val tvUsername: TextView = view.findViewById(R.id.tvSearchUsername)
            val tvProfileName: TextView = view.findViewById(R.id.tvSearchProfileName)
            val ivVerified: ImageView = view.findViewById(R.id.ivSearchVerified)
            val btnAction: ImageButton = view.findViewById(R.id.btnAction)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_user_search, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val user = users[position]
            holder.tvUsername.text = "@${user.username}"
            
            val tvLabel: TextView? = holder.itemView.findViewById(R.id.tvSearchLabel)
            UserUIHelper.applyFitnessKindIdentity(user, holder.tvProfileName, holder.ivVerified, tvLabel, null)
            
            Glide.with(holder.itemView.context)
                .load(if (user.profilePicUrl == "default") R.drawable.ic_person else user.profilePicUrl)
                .placeholder(R.drawable.ic_person)
                .circleCrop()
                .into(holder.ivAvatar)

            holder.itemView.setOnClickListener { onUserClick(user, false) }
            
            // Freundschaftsstatus anzeigen
            val status = statuses[user.username.lowercase().trim()] ?: "none"
            holder.btnAction.visibility = View.VISIBLE
            
            when (status) {
                "none" -> {
                    holder.btnAction.setImageResource(R.drawable.ic_add_friend)
                    holder.btnAction.isEnabled = true
                    holder.btnAction.alpha = 1.0f
                }
                "accepted" -> {
                    holder.btnAction.setImageResource(R.drawable.ic_friend_added)
                    holder.btnAction.isEnabled = false
                    holder.btnAction.alpha = 1.0f
                }
                "pending", "incoming" -> {
                    holder.btnAction.setImageResource(R.drawable.ic_friend_pending)
                    holder.btnAction.isEnabled = false
                    holder.btnAction.alpha = 1.0f
                }
            }

            // Klick-Logik: Nur Profilbild/Name öffnen das Profil
            val openProfileListener = View.OnClickListener { 
                onUserClick(user, false) 
            }
            holder.ivAvatar.setOnClickListener(openProfileListener)
            holder.tvUsername.setOnClickListener(openProfileListener)
            holder.tvProfileName.setOnClickListener(openProfileListener)
            
            // ItemView selbst reagiert nicht mehr
            holder.itemView.setOnClickListener(null)
            holder.itemView.isClickable = false

            // Button führt NUR die Freundschaftsanfrage aus
            holder.btnAction.setOnClickListener {
                if (status == "none") {
                    onUserClick(user, true)
                }
            }
        }

        override fun getItemCount() = users.size
    }
}
