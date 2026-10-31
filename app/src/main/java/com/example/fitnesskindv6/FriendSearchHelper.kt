package com.example.fitnesskindv6

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Erweiterter Helper für Freundes-Interaktionen.
 * Nutzt eine normalisierte Datenbankstruktur (sortierte IDs) um Dubletten zu vermeiden.
 */
object FriendSearchHelper {

    private fun getDb() = Firebase.firestore

    fun showFriendSearch(activity: AppCompatActivity, onlyAccepted: Boolean = true) {
        val dialog = BottomSheetDialog(activity)
        val view = activity.layoutInflater.inflate(R.layout.bottom_sheet_search_results, null)
        dialog.setContentView(view)

        val etSearch = view.findViewById<EditText>(R.id.etSearchUserInSheet)
        val btnSubmit = view.findViewById<ImageButton>(R.id.btnSubmitSearchInSheet)
        val rvResults = view.findViewById<RecyclerView>(R.id.rvSearchResults)
        val tvNoResults = view.findViewById<TextView>(R.id.tvNoResults)
        val tvTitle = view.findViewById<TextView>(R.id.tvSearchTitle)
        val btnClose = view.findViewById<ImageButton>(R.id.btn_close_results)
        val tvSummary = view.findViewById<TextView>(R.id.tvSearchResultsSummary)

        tvTitle.text = if (onlyAccepted) "Meine Freunde durchsuchen" else "Nutzer suchen"
        etSearch.hint = "@Nutzername eingeben..."

        rvResults.layoutManager = LinearLayoutManager(activity)
        val adapter = FriendSearchAdapter(activity) { user, action ->
            if (action == "request") {
                sendFriendRequest(activity, user) {
                    dialog.dismiss()
                    showFriendSearch(activity, onlyAccepted)
                }
            }
        }
        rvResults.adapter = adapter

        btnClose.setOnClickListener { dialog.dismiss() }

        fun performSearch() {
            val query = etSearch.text.toString().trim().removePrefix("@")
            activity.lifecycleScope.launch {
                val results = if (onlyAccepted) {
                    searchOnlyAcceptedFriends(activity, query)
                } else {
                    searchGlobalUsers(activity, query)
                }
                
                val statuses = fetchFriendshipStatuses(activity, results)
                adapter.submitList(results, statuses)
                
                tvNoResults.visibility = if (results.isEmpty()) View.VISIBLE else View.GONE
                tvSummary.visibility = if (results.isNotEmpty()) View.VISIBLE else View.GONE
                tvSummary.text = "${results.size} Ergebnisse gefunden"
            }
        }

        btnSubmit.setOnClickListener { performSearch() }
        performSearch()
        dialog.show()
    }

    private suspend fun searchGlobalUsers(context: Context, query: String): List<UserProfile> {
        if (query.isEmpty()) return emptyList()
        val queryLower = query.lowercase()
        
        val snap = getDb().collection("users")
            .whereGreaterThanOrEqualTo("save_username", queryLower)
            .whereLessThanOrEqualTo("save_username", queryLower + "\uf8ff")
            .limit(20)
            .get().await()
            
        return snap.toObjects(UserProfile::class.java)
    }

    private suspend fun searchOnlyAcceptedFriends(context: Context, query: String): List<UserProfile> {
        val localDb = AppDatabase.getDatabase(context)
        val currentUser = localDb.userDao().getCurrentUser() ?: return emptyList()
        val myUid = currentUser.uid

        // Suche nach allen akzeptierten Freundschaften, bei denen ich dabei bin
        val friendships = getDb().collection("friendships")
            .whereArrayContains("uids", myUid)
            .whereEqualTo("status", "accepted")
            .get().await()

        val friendUids = friendships.documents.mapNotNull { doc ->
            val uids = doc.get("uids") as? List<String>
            uids?.firstOrNull { it != myUid }
        }.toSet()

        if (friendUids.isEmpty()) return emptyList()

        val profiles = mutableListOf<UserProfile>()
        for (chunk in friendUids.toList().chunked(10)) {
            val snap = getDb().collection("users")
                .whereIn("uid", chunk)
                .get().await()
            profiles.addAll(snap.toObjects(UserProfile::class.java))
        }

        return if (query.isEmpty()) {
            profiles.sortedBy { it.save_username.lowercase() }
        } else {
            profiles.filter { it.save_username.contains(query, ignoreCase = true) || it.view_username.contains(query, ignoreCase = true) }
                    .sortedBy { it.save_username.lowercase() }
        }
    }

    private suspend fun fetchFriendshipStatuses(context: Context, users: List<UserProfile>): Map<String, String> {
        val localDb = AppDatabase.getDatabase(context)
        val myUid = localDb.userDao().getCurrentUser()?.uid ?: return emptyMap()
        val statuses = mutableMapOf<String, String>()

        for (u in users) {
            val targetUid = u.uid
            if (targetUid == myUid) continue

            // Nutze die sortierte ID
            val sortedList = listOf(myUid, targetUid).sorted()
            val docId = "${sortedList[0]}_${sortedList[1]}"
            
            val doc = getDb().collection("friendships").document(docId).get().await()
            if (doc.exists()) {
                val status = doc.getString("status") ?: "none"
                val fromUid = doc.getString("fromUid") ?: ""
                
                if (status == "pending") {
                    // Unterscheidung zwischen "ich habe gefragt" und "ich wurde gefragt"
                    if (fromUid == myUid) {
                        statuses[targetUid] = "pending_sent"
                    } else {
                        statuses[targetUid] = "pending_received"
                    }
                } else {
                    statuses[targetUid] = status
                }
            } else {
                statuses[targetUid] = "none"
            }
        }
        return statuses
    }

    fun sendFriendRequest(activity: AppCompatActivity, target: UserProfile, onComplete: () -> Unit) {
        activity.lifecycleScope.launch {
            val localDb = AppDatabase.getDatabase(activity)
            val currentUser = localDb.userDao().getCurrentUser() ?: return@launch
            val myUid = currentUser.uid
            val myUsername = currentUser.save_username
            val targetUid = target.uid
            val targetUsername = target.save_username
            
            // Sortierte ID erstellen
            val sortedList = listOf(myUid, targetUid).sorted()
            val docId = "${sortedList[0]}_${sortedList[1]}"
            
            val data = hashMapOf(
                "uids" to sortedList,
                "users" to listOf(myUsername.lowercase().trim(), targetUsername.lowercase().trim()),
                "fromUid" to myUid,
                "toUid" to targetUid,
                "status" to "pending",
                "timestamp" to System.currentTimeMillis()
            )
            
            getDb().collection("friendships").document(docId).set(data).await()
            Toast.makeText(activity, "Anfrage an @${target.save_username} gesendet", Toast.LENGTH_SHORT).show()
            onComplete()
        }
    }

    class FriendSearchAdapter(
        private val activity: AppCompatActivity,
        private val onAction: (UserProfile, String) -> Unit
    ) : RecyclerView.Adapter<FriendSearchAdapter.VH>() {
        
        private var items = listOf<UserProfile>()
        private var statuses = mapOf<String, String>()

        fun submitList(newList: List<UserProfile>, newStatuses: Map<String, String>) {
            items = newList
            statuses = newStatuses
            notifyDataSetChanged()
        }

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val ivAvatar: ImageView = v.findViewById(R.id.ivSearchAvatar)
            val tvProfileName: TextView = v.findViewById(R.id.tvSearchProfileName)
            val tvUsername: TextView = v.findViewById(R.id.tvSearchUsername)
            val ivVerified: ImageView = v.findViewById(R.id.ivSearchVerified)
            val tvLabel: TextView = v.findViewById(R.id.tvSearchLabel)
            val btnChat: ImageButton = v.findViewById(R.id.btnChat)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_friendlist_search, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val p = items[position]
            val status = statuses[p.uid] ?: "none"
            
            holder.tvUsername.text = p.view_username // Jetzt getauscht: tvUsername zeigt Anzeigenamen
            UserUIHelper.applyFitnessKindIdentity(p, holder.tvProfileName, holder.ivVerified, holder.tvLabel, useUsernameAsPrimary = true)

            Glide.with(holder.itemView.context)
                .load(if (p.profilePicUrl == "default") R.drawable.ic_person else p.profilePicUrl)
                .placeholder(R.drawable.ic_person)
                .circleCrop()
                .into(holder.ivAvatar)

            // Icon Logik basierend auf dem normalisierten Status
            UserUIHelper.applyFriendshipStatus(status.replace("_sent", "").replace("_received", "incoming"), holder.btnChat)
            
            if (status == "accepted") {
                holder.btnChat.setImageResource(R.drawable.ic_chat)
                holder.btnChat.setOnClickListener { MenuHelper.showDirectChatMenu(activity, p) }
                holder.btnChat.isEnabled = true
                holder.btnChat.setColorFilter(Color.WHITE)
            } else if (status == "none") {
                holder.btnChat.setImageResource(R.drawable.ic_add_friend)
                holder.btnChat.setOnClickListener { onAction(p, "request") }
                holder.btnChat.isEnabled = true
                holder.btnChat.setColorFilter(Color.WHITE)
            } else {
                holder.btnChat.setOnClickListener(null)
            }

            holder.itemView.setOnClickListener {
                val intent = Intent(activity, OtherUserProfileActivity::class.java).apply {
                    putExtra("user_profile", p)
                }
                activity.startActivity(intent)
            }
        }

        override fun getItemCount() = items.size
    }
}
