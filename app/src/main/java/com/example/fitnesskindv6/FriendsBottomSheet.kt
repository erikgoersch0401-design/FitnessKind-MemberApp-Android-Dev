package com.example.fitnesskindv6

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class FriendsBottomSheet : BottomSheetDialogFragment() {

    private val db = Firebase.firestore
    private val localDb by lazy { AppDatabase.getDatabase(requireContext()) }
    private lateinit var tvRequestsTitle: TextView
    private lateinit var tvFriendsTitle: TextView
    private lateinit var rvFriendRequests: RecyclerView
    private lateinit var rvFriendsList: RecyclerView

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.bottom_friends_menu, container, false)

        tvRequestsTitle = view.findViewById(R.id.tvRequestsTitle)
        tvFriendsTitle = view.findViewById(R.id.tvFriendsTitle)
        rvFriendRequests = view.findViewById(R.id.rvFriendRequests)
        rvFriendsList = view.findViewById(R.id.rvFriendsList)

        rvFriendRequests.layoutManager = LinearLayoutManager(context)
        rvFriendsList.layoutManager = LinearLayoutManager(context)

        loadFriendsData()

        view.findViewById<Button>(R.id.btnCloseFriends).setOnClickListener { dismiss() }

        return view
    }

    private fun loadFriendsData() {
        lifecycleScope.launch {
            val currentUser = localDb.userDao().getCurrentUser() ?: return@launch
            val myUsername = currentUser.username
            val isMember = currentUser.isMember

            // 1. Lade Anfragen (an mich)
            if (isMember) {
                db.collection("friendships")
                    .whereEqualTo("toUser", myUsername)
                    .whereEqualTo("status", "pending")
                    .addSnapshotListener { snapshot, _ ->
                        val requests = snapshot?.documents?.mapNotNull { doc ->
                            val req = doc.toObject(FriendRequest::class.java)
                            req?.copy(docId = doc.id)
                        } ?: emptyList()

                        tvRequestsTitle.text = "Freundschaftsanfragen (${requests.size})"
                        rvFriendRequests.adapter = FriendRequestAdapter(requests) { request, accept ->
                            handleRequest(request, accept)
                        }
                    }
            } else {
                tvRequestsTitle.visibility = View.GONE
                rvFriendRequests.visibility = View.GONE
            }

            // 2. Lade Freunde (beidseitig)
            if (isMember) {
                db.collection("friendships")
                    .whereEqualTo("status", "accepted")
                    .addSnapshotListener { snapshot, _ ->
                        val allFriendships = snapshot?.documents?.mapNotNull { it.toObject(FriendRequest::class.java) } ?: emptyList()
                        val myFriendsUsernames = allFriendships.mapNotNull {
                            if (it.fromUser == myUsername) it.toUser else if (it.toUser == myUsername) it.fromUser else null
                        }.toMutableList()

                        // FitnessKind Admin immer als Freund anzeigen (außer man ist es selbst)
                        if (!myUsername.equals("FitnessKind", ignoreCase = true) &&
                            !myFriendsUsernames.any { it.equals("FitnessKind", ignoreCase = true) }) {
                            myFriendsUsernames.add(0, "FitnessKind")
                        }

                        tvFriendsTitle.text = "Freunde (${myFriendsUsernames.size})"
                        fetchFriendProfiles(myFriendsUsernames)
                    }
            } else {
                // Interessent sieht nur den Admin
                tvRequestsTitle.visibility = View.GONE
                rvFriendRequests.visibility = View.GONE
                tvFriendsTitle.text = "Deine Kontakte"
                fetchFriendProfiles(listOf("FitnessKind"))
            }
        }
    }

    private fun fetchFriendProfiles(usernames: List<String>) {
        val finalProfiles = mutableListOf<UserProfile>()
        
        // FitnessKind Admin manuell hinzufügen, falls in der Liste
        if (usernames.any { it.equals("FitnessKind", ignoreCase = true) }) {
            finalProfiles.add(UserProfile(
                username = "FitnessKind",
                profileName = "FitnessKind Admin",
                bio = "Offizieller FitnessKind Account",
                isVerified = true
            ))
        }

        val otherUsernames = usernames.filter { !it.equals("FitnessKind", ignoreCase = true) }
        
        if (otherUsernames.isEmpty()) {
            rvFriendsList.adapter = FriendsAdapter(finalProfiles)
            return
        }

        // Andere Freunde aus Firestore laden
        db.collection("users").whereIn("username", otherUsernames).get()
            .addOnSuccessListener {
                finalProfiles.addAll(it.toObjects(UserProfile::class.java))
                rvFriendsList.adapter = FriendsAdapter(finalProfiles)
            }
            .addOnFailureListener {
                rvFriendsList.adapter = FriendsAdapter(finalProfiles)
            }
    }

    private fun handleRequest(request: FriendRequest, accept: Boolean) {
        val docId = request.docId ?: "${request.fromUser}_${request.toUser}"
        if (accept) {
            db.collection("friendships").document(docId).update("status", "accepted")
                .addOnSuccessListener { Toast.makeText(context, "Anfrage angenommen!", Toast.LENGTH_SHORT).show() }
        } else {
            db.collection("friendships").document(docId).delete()
                .addOnSuccessListener { Toast.makeText(context, "Anfrage abgelehnt", Toast.LENGTH_SHORT).show() }
        }
    }

    // --- HELPER CLASSES ---

    data class FriendRequest(
        val fromUser: String = "", 
        val toUser: String = "", 
        val status: String = "",
        val docId: String? = null
    )

    inner class FriendRequestAdapter(
        private val list: List<FriendRequest>,
        private val onAction: (FriendRequest, Boolean) -> Unit
    ) : RecyclerView.Adapter<FriendRequestAdapter.VH>() {
        
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val ivAvatar: ImageView = v.findViewById(R.id.ivRequestAvatar)
            val tvName: TextView = v.findViewById(R.id.tvRequestUsername)
            val btnAccept: ImageButton = v.findViewById(R.id.btnAcceptRequest)
            val btnDecline: ImageButton = v.findViewById(R.id.btnDeclineRequest)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_friend_request, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val req = list[position]
            holder.tvName.text = "@${req.fromUser}"
            
            // Profilbild laden (Optional, hier erst mal default)
            holder.ivAvatar.setImageResource(R.drawable.ic_person)

            holder.btnAccept.setOnClickListener { onAction(req, true) }
            holder.btnDecline.setOnClickListener { onAction(req, false) }
        }

        override fun getItemCount() = list.size
    }

    inner class FriendsAdapter(private val profiles: List<UserProfile>) : RecyclerView.Adapter<FriendsAdapter.VH>() {
        
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val ivAvatar: ImageView = v.findViewById(R.id.ivUserAvatar)
            val tvUsername: TextView = v.findViewById(R.id.tvUsername)
            val tvProfileName: TextView = v.findViewById(R.id.tvProfileName)
            val ivVerified: ImageView = v.findViewById(R.id.ivVerified)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_user_search, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val p = profiles[position]
            holder.tvUsername.text = "@${p.username}"
            
            UserUIHelper.applyFitnessKindIdentity(p, holder.tvProfileName, holder.ivVerified)
            
            Glide.with(holder.itemView.context)
                .load(if (p.profilePicUrl == "default") R.drawable.ic_person else p.profilePicUrl)
                .placeholder(R.drawable.ic_person)
                .circleCrop()
                .into(holder.ivAvatar)

            holder.itemView.setOnClickListener {
                val intent = android.content.Intent(requireContext(), OtherUserProfileActivity::class.java).apply {
                    putExtra("user_profile_json", com.google.gson.Gson().toJson(p))
                }
                startActivity(intent)
            }
        }

        override fun getItemCount() = profiles.size
    }
}
