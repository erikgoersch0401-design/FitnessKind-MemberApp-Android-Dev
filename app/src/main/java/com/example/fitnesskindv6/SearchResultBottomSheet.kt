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
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.Query

class SearchResultBottomSheet : BottomSheetDialogFragment() {

    private val db = Firebase.firestore
    private lateinit var adapter: SearchAdapter
    private val userList = mutableListOf<UserProfile>()
    private lateinit var tvTitle: TextView
    private lateinit var tvNoResults: TextView

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        dialog.setOnShowListener {
            val bottomSheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            if (bottomSheet != null) {
                val behavior = BottomSheetBehavior.from(bottomSheet)
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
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
        val rvResults = view.findViewById<RecyclerView>(R.id.rvSearchResults)
        tvNoResults = view.findViewById(R.id.tvNoResults)
        val btnClose = view.findViewById<ImageButton>(R.id.btn_close_results)
        val etSearch = view.findViewById<EditText>(R.id.etSearchUserInSheet)
        val btnSubmit = view.findViewById<ImageButton>(R.id.btnSubmitSearchInSheet)

        adapter = SearchAdapter(userList) { userProfile ->
            val intent = android.content.Intent(requireContext(), OtherUserProfileActivity::class.java).apply {
                putExtra("user_profile", userProfile)
            }
            startActivity(intent)
        }
        rvResults.adapter = adapter

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val query = s.toString().trim()
                if (query.isEmpty()) {
                    tvTitle.text = "Ergebnisse"
                    userList.clear()
                    adapter.notifyDataSetChanged()
                    tvNoResults.visibility = View.GONE
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        btnSubmit.setOnClickListener {
            val query = etSearch.text.toString().trim()
            if (query.isNotEmpty()) {
                tvTitle.text = "Suche nach '$query'..."
                searchUsers(query)
            } else {
                Toast.makeText(context, "Bitte Suchbegriff eingeben", Toast.LENGTH_SHORT).show()
            }
        }

        btnClose.setOnClickListener { dismiss() }

        return view
    }

    private fun searchUsers(searchText: String) {
        db.collection("users")
            .whereGreaterThanOrEqualTo("username", searchText)
            .whereLessThanOrEqualTo("username", searchText + "\uf8ff")
            .orderBy("username")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(40) // Genug laden, um Personal wegzufiltern
            .get()
            .addOnSuccessListener { querySnapshot ->
                if (!isAdded) return@addOnSuccessListener

                userList.clear()
                val staffLabels = listOf("Trainer", "Studioleitung", "Admin", "Privat", "Probleme/Objekt", "Aussen", "Arbeit", "Walk-In", "Probetraining")

                for (doc in querySnapshot.documents) {
                    if (userList.size >= 10) break
                    
                    val user = doc.toObject(UserProfile::class.java)
                    if (user != null) {
                        // Filter: Nur Mitglieder/Interessenten anzeigen (kein Staff)
                        val isStaff = user.userLabel in staffLabels || user.statusList.any { it in staffLabels }
                        
                        if (!isStaff) {
                            userList.add(user)
                        }
                    }
                }

                tvNoResults.visibility = if (userList.isEmpty()) View.VISIBLE else View.GONE
                adapter.notifyDataSetChanged()
            }
            .addOnFailureListener { e ->
                if (isAdded) {
                    Toast.makeText(context, "Suche fehlgeschlagen: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
    }

    class SearchAdapter(
        private val users: List<UserProfile>,
        private val onUserClick: (UserProfile) -> Unit
    ) : RecyclerView.Adapter<SearchAdapter.ViewHolder>() {
        
        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val ivAvatar: ImageView = view.findViewById(R.id.ivSearchAvatar)
            val tvUsername: TextView = view.findViewById(R.id.tvSearchUsername)
            val tvProfileName: TextView = view.findViewById(R.id.tvSearchProfileName)
            val ivVerified: ImageView = view.findViewById(R.id.ivSearchVerified)
            val btnAction: ImageButton? = view.findViewById(R.id.btnAction)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_user_search, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val user = users[position]
            holder.tvUsername.text = "@${user.username}"
            
            UserUIHelper.applyFitnessKindIdentity(user, holder.tvProfileName, holder.ivVerified, null, null)
            
            Glide.with(holder.itemView.context)
                .load(if (user.profilePicUrl == "default") R.drawable.ic_person else user.profilePicUrl)
                .placeholder(R.drawable.ic_person)
                .circleCrop()
                .into(holder.ivAvatar)

            holder.itemView.setOnClickListener { onUserClick(user) }
            
            // Freundschaftsanfrage nur im Profil möglich, daher hier Button ausblenden
            holder.btnAction?.visibility = View.GONE
        }

        override fun getItemCount() = users.size
    }
}
