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
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore

class CommunitySearchFragment : Fragment() {

    private val db = Firebase.firestore
    private lateinit var adapter: SearchAdapter
    private val userList = mutableListOf<UserProfile>()
    private lateinit var tvTitle: TextView
    private lateinit var tvNoResults: TextView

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
        // Wir nutzen das bestehende Layout, das bereits für die Suche optimiert wurde
        val view = inflater.inflate(R.layout.bottom_sheet_search_results, container, false)

        // Klicks abfangen, damit sie nicht auf das darunterliegende Fragment durchgehen
        view.isClickable = true
        view.isFocusable = true
        // Sicherstellen, dass Klicks nicht durchgereicht werden
        view.setOnClickListener { /* Consume touch */ }

        tvTitle = view.findViewById(R.id.tvSearchTitle)
        val rvResults = view.findViewById<RecyclerView>(R.id.rvSearchResults)
        tvNoResults = view.findViewById(R.id.tvNoResults)
        val btnClose = view.findViewById<ImageButton>(R.id.btn_close_results)
        val etSearch = view.findViewById<EditText>(R.id.etSearchUserInSheet)
        val btnSubmit = view.findViewById<ImageButton>(R.id.btnSubmitSearchInSheet)

        // Der Drag-Handle aus dem BottomSheet-Layout wird hier nicht benötigt,
        // aber wir lassen ihn für das visuelle Design (Slide-Up-Look) drin oder blenden ihn aus.
        // Falls er stört, könnte man ihm im XML eine ID geben.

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

        btnClose.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        return view
    }

    private fun searchUsers(searchText: String) {
        db.collection("users")
            .whereGreaterThanOrEqualTo("username", searchText)
            .whereLessThanOrEqualTo("username", searchText + "\uf8ff")
            .orderBy("username")
            .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .limit(10)
            .get()
            .addOnSuccessListener { querySnapshot ->
                if (!isAdded) return@addOnSuccessListener

                userList.clear()
                for (doc in querySnapshot.documents) {
                    val user = doc.toObject(UserProfile::class.java)
                    if (user != null) {
                        // Ausschließen des Staff-Accounts "FitnessKind" aus den normalen Suchergebnissen, 
                        // falls er nicht explizit gesucht wird oder als Filter dient.
                        if (!user.username.equals("FitnessKind", ignoreCase = true)) {
                            userList.add(user)
                        }
                    }
                }

                if (userList.isEmpty()) {
                    tvNoResults.visibility = View.VISIBLE
                } else {
                    tvNoResults.visibility = View.GONE
                }
                adapter.notifyDataSetChanged()
            }
            .addOnFailureListener { e ->
                if (isAdded) {
                    Toast.makeText(context, "Fehler: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
    }

    private fun mapDocumentToUserProfile(doc: com.google.firebase.firestore.DocumentSnapshot): UserProfile? {
        return try {
            doc.toObject(UserProfile::class.java)
        } catch (e: Exception) {
            null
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
            val btnAction: ImageButton = view.findViewById(R.id.btnAction)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_user_search, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val user = users[position]
            holder.tvUsername.text = "@${user.username}"
            
            UserUIHelper.applyFitnessKindIdentity(user, holder.tvProfileName, holder.ivVerified)
            
            Glide.with(holder.itemView.context)
                .load(if (user.profilePicUrl == "default") R.drawable.ic_person else user.profilePicUrl)
                .placeholder(R.drawable.ic_person)
                .circleCrop()
                .into(holder.ivAvatar)

            holder.itemView.setOnClickListener { onUserClick(user) }
            
            // Optional: Klick-Event für den Add-Button (könnte man später implementieren)
            holder.btnAction.setOnClickListener {
                // Hier könnte man direkt eine Anfrage senden
            }
        }

        override fun getItemCount() = users.size
    }
}
