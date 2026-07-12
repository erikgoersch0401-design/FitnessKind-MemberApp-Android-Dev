package com.example.fitnesskindv6

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.launch

data class SearchUser(val username: String, val profileName: String, var isChecked: Boolean = false)

class NewChatBottomSheet : BottomSheetDialogFragment() {

    private val db = Firebase.firestore
    private val localDb by lazy { AppDatabase.getDatabase(requireContext()) }

    private val userList = mutableListOf<SearchUser>()
    private val selectedUsers = mutableListOf<SearchUser>()

    private lateinit var adapter: SearchUserAdapter
    private lateinit var btnConfirm: Button
    private lateinit var etSearch: EditText
    private var myUsername: String = ""

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.layout_bottom_sheet_new_chat, container, false)
    }

    override fun onViewCreated(view: View, companion: Bundle?) {
        super.onViewCreated(view, companion)

        etSearch = view.findViewById(R.id.etUserSearch)
        btnConfirm = view.findViewById(R.id.btnConfirmSelection)
        val rvResults = view.findViewById<RecyclerView>(R.id.rvUserSearchResults)

        lifecycleScope.launch {
            localDb.userDao().getCurrentUser()?.let { myUsername = it.username }
        }

        adapter = SearchUserAdapter(userList) { user, isChecked ->
            user.isChecked = isChecked
            if (isChecked) {
                if (!selectedUsers.contains(user)) selectedUsers.add(user)
            } else {
                selectedUsers.remove(user)
            }
            updateButtonState()
        }

        rvResults.layoutManager = LinearLayoutManager(requireContext())
        rvResults.adapter = adapter

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchUsersFromFirebase(s.toString().trim())
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        btnConfirm.setOnClickListener {
            if (selectedUsers.isEmpty()) {
                Toast.makeText(context, "Bitte wähle mindestens einen Nutzer aus.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (selectedUsers.size == 1) {
                val searchUser = selectedUsers.first()
                // Fetch full UserProfile for DirectChatActivity
                db.collection("users").document(searchUser.username).get()
                    .addOnSuccessListener { doc ->
                        val profile = doc.toObject(UserProfile::class.java)
                        if (profile != null) {
                            val intent = Intent(requireContext(), DirectChatActivity::class.java).apply {
                                putExtra("TARGET_USER", profile)
                            }
                            startActivity(intent)
                            dismiss()
                        } else {
                            Toast.makeText(context, "Profil konnte nicht geladen werden.", Toast.LENGTH_SHORT).show()
                        }
                    }
                    .addOnFailureListener {
                        Toast.makeText(context, "Fehler beim Laden des Profils.", Toast.LENGTH_SHORT).show()
                    }
            } else {
                createNewGroupChat(selectedUsers)
            }
        }

        searchUsersFromFirebase("")
    }

    private fun searchUsersFromFirebase(query: String) {
        var firebaseQuery = db.collection("users").orderBy("username")
        if (query.isNotEmpty()) {
            firebaseQuery = firebaseQuery.startAt(query).endAt(query + "\uf8ff")
        }

        firebaseQuery.limit(20).get().addOnSuccessListener { snapshot ->
            userList.clear()
            snapshot.documents.forEach { doc ->
                val username = doc.getString("username") ?: ""
                val profileName = doc.getString("profileName") ?: username

                if (username != myUsername) {
                    val alreadySelected = selectedUsers.any { it.username == username }
                    userList.add(SearchUser(username, profileName, alreadySelected))
                }
            }
            adapter.notifyDataSetChanged()
        }
    }

    private fun updateButtonState() {
        btnConfirm.text = if (selectedUsers.size >= 2) "Gruppe erstellen (${selectedUsers.size})" else "Chat starten"
    }

    private fun createNewGroupChat(users: List<SearchUser>) {
        val memberUsernames = users.map { it.username }.toMutableList()
        if (myUsername.isNotEmpty()) memberUsernames.add(myUsername)

        val firstUser = users.first().profileName
        val remainingCount = users.size - 1
        val dynamicGroupName = if (remainingCount > 0) "$firstUser +$remainingCount weitere" else "$firstUser & ich"

        val groupData = hashMapOf(
            "name" to dynamicGroupName,
            "isGroup" to true,
            "members" to memberUsernames,
            "groupPicUrl" to "default_group",
            "createdAt" to System.currentTimeMillis()
        )

        try {
            db.collection("groups").add(groupData)
                .addOnSuccessListener { docRef ->
                    lifecycleScope.launch {
                        users.forEach { user ->
                            val notificationData = hashMapOf(
                                "title" to "Neue Gruppe",
                                "message" to "Du wurdest der Gruppe '$dynamicGroupName' hinzugefügt.",
                                "type" to "GROUP_INVITE",
                                "targetUser" to user.username,
                                "timestamp" to System.currentTimeMillis()
                            )
                            db.collection("notifications").add(notificationData)
                        }
                    }
                    val intent = Intent(requireContext(), GroupChatActivity::class.java).apply {
                        putExtra("GROUP_ID", docRef.id)
                        putExtra("GROUP_NAME", dynamicGroupName)
                    }
                    startActivity(intent)
                    dismiss()
                }
        } catch (e: Exception) {
            Log.e("NewChatBottomSheet", "Crash averted", e)
        }
    }

    class SearchUserAdapter(
        private val users: List<SearchUser>,
        private val onCheckChanged: (SearchUser, Boolean) -> Unit
    ) : RecyclerView.Adapter<SearchUserAdapter.VH>() {

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val tvProfile: TextView = v.findViewById(R.id.tvSearchProfileName)
            val tvUser: TextView = v.findViewById(R.id.tvSearchUsername)
            val cb: CheckBox = v.findViewById(R.id.cbSelectUser)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_user_search_result, parent, false))

        override fun onBindViewHolder(holder: VH, position: Int) {
            val user = users[position]
            holder.tvProfile.text = user.profileName
            holder.tvUser.text = "@${user.username}"

            holder.cb.setOnCheckedChangeListener(null)
            holder.cb.isChecked = user.isChecked
            holder.cb.setOnCheckedChangeListener { _, isChecked -> onCheckChanged(user, isChecked) }
            holder.itemView.setOnClickListener { holder.cb.isChecked = !holder.cb.isChecked }
        }

        override fun getItemCount() = users.size
    }
}