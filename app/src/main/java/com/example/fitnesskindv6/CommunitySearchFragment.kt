package com.example.fitnesskindv6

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
import androidx.activity.OnBackPressedCallback
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class CommunitySearchFragment : Fragment() {

    private val db = Firebase.firestore
    private lateinit var adapter: SearchAdapter
    private val userList = mutableListOf<UserProfile>()
    private val friendshipStatuses = mutableMapOf<String, String>() // uid -> status
    private lateinit var tvTitle: TextView
    private lateinit var tvNoResults: TextView
    private lateinit var tvSummary: TextView
    private var myUid: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requireActivity().onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                parentFragmentManager.popBackStack()
            }
        })
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.bottom_sheet_search_results, container, false)

        // Klicks abfangen, damit sie nicht auf das darunterliegende Fragment durchgehen
        view.isClickable = true
        view.isFocusable = true
        view.setOnClickListener { /* Consume touch */ }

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
                    putExtra("FROM_SEARCH", true)
                }
                startActivity(intent)
            }
        }
        rvResults.adapter = adapter

        // Load current user
        val localDb = AppDatabase.getDatabase(requireContext())
        lifecycleScope.launchWhenStarted {
            val current = localDb.userDao().getCurrentUser()
            current?.let { 
                myUid = it.uid
            }
        }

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

        btnClose.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        return view
    }

    private fun searchUsers(searchText: String) {
        lifecycleScope.launch {
            // Benutze den zentralen UserSearchManager für globale Suche
            val results = UserSearchManager.searchGlobal(searchText, myUid)
            
            userList.clear()
            userList.addAll(results)

            // Lade Freundschaftsstatus für alle gefundenen Nutzer
            fetchFriendshipStatuses(results.map { it.uid })

            tvNoResults.visibility = if (userList.isEmpty()) View.VISIBLE else View.GONE
            tvSummary.visibility = if (userList.isNotEmpty()) View.VISIBLE else View.GONE
            tvSummary.text = "${userList.size} Ergebnisse gefunden"
            
            adapter.notifyDataSetChanged()
        }
    }

    private suspend fun fetchFriendshipStatuses(uids: List<String>) {
        if (myUid.isEmpty() || uids.isEmpty()) return
        
        val normalizedMe = myUid
        
        try {
            val friendships = db.collection("friendships")
                .whereArrayContains("uids", normalizedMe)
                .get().await()

            friendshipStatuses.clear()
            
            friendships.forEach { doc ->
                val uidsList = doc.get("uids") as? List<String> ?: return@forEach
                val other = uidsList.find { it != normalizedMe } ?: return@forEach
                val status = doc.getString("status") ?: "none"
                val from = doc.getString("fromUid") ?: ""

                if (status == "accepted") {
                    friendshipStatuses[other] = "accepted"
                } else if (status == "pending") {
                    if (from == normalizedMe) {
                        friendshipStatuses[other] = "pending"
                    } else {
                        friendshipStatuses[other] = "incoming"
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun sendFriendRequest(targetUser: UserProfile) {
        val targetUid = targetUser.uid
        val targetSaveUsername = targetUser.save_username.lowercase().trim()
        
        lifecycleScope.launch {
            val localDb = AppDatabase.getDatabase(requireContext())
            val currentUser = localDb.userDao().getCurrentUser() ?: return@launch
            val myUid = currentUser.uid
            val mySaveUsername = currentUser.save_username

            val sortedUids = listOf(myUid, targetUid).sorted()
            val docId = "${sortedUids[0]}_${sortedUids[1]}"
            
            val data = hashMapOf(
                "fromUser" to mySaveUsername,
                "toUser" to targetSaveUsername,
                "fromUid" to myUid,
                "toUid" to targetUid,
                "uids" to sortedUids,
                "status" to "pending",
                "timestamp" to System.currentTimeMillis()
            )

            db.collection("friendships").document(docId).set(data)
                .addOnSuccessListener {
                    Toast.makeText(context, "Anfrage an @${targetUser.save_username} gesendet!", Toast.LENGTH_SHORT).show()
                    friendshipStatuses[targetUid] = "pending"
                    adapter.notifyDataSetChanged()
                    
                    FcmNotificationSender.sendNotification(
                        toUid = targetUid,
                        type = "friend_request",
                        senderName = mySaveUsername,
                        extraData = mapOf("senderSaveUsername" to mySaveUsername)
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
            holder.tvUsername.text = "@${user.save_username}"
            
            val tvLabel: TextView? = holder.itemView.findViewById(R.id.tvSearchLabel)
            UserUIHelper.applyFitnessKindIdentity(user, holder.tvProfileName, holder.ivVerified, tvLabel, null)
            
            val isDefault = user.profilePicUrl == "default" || user.profilePicUrl.isNullOrEmpty()
            if (isDefault) {
                holder.ivAvatar.setImageResource(R.drawable.ic_person)
                holder.ivAvatar.imageTintList = android.content.res.ColorStateList.valueOf(
                    ThemeHelper.getColorFromAttr(holder.itemView.context, R.attr.text_secondary)
                )
                holder.ivAvatar.colorFilter = null
                val density = holder.itemView.context.resources.displayMetrics.density
                val padding = (8 * density).toInt()
                holder.ivAvatar.setPadding(padding, padding, padding, padding)
            } else {
                holder.ivAvatar.imageTintList = null
                holder.ivAvatar.colorFilter = null
                holder.ivAvatar.setPadding(0, 0, 0, 0)
                Glide.with(holder.itemView.context)
                    .load(user.profilePicUrl)
                    .placeholder(R.drawable.ic_person)
                    .circleCrop()
                    .into(holder.ivAvatar)
            }

            // Freundschaftsstatus anzeigen
            val status = statuses[user.uid] ?: "none"
            holder.btnAction.visibility = View.VISIBLE
            UserUIHelper.applyFriendshipStatus(status, holder.btnAction)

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
