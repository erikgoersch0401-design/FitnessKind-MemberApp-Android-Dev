package com.example.fitnesskindv6

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.firebase.Firebase
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.launch

class CommunityFragment : Fragment() {

    private val db = Firebase.firestore

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.fragment_community, container, false)

        val etSearchUser = view.findViewById<EditText>(R.id.etSearchUser)
        val btnSubmitSearch = view.findViewById<ImageButton>(R.id.btnSubmitSearch)
        val btnFriends = view.findViewById<Button>(R.id.btnFriends)
        val btnMessages = view.findViewById<Button>(R.id.btnMessages)
        val btnAddUserAdmin = view.findViewById<ImageButton>(R.id.btnAddUserAdmin)

        lifecycleScope.launch {
            val dbLocal = AppDatabase.getDatabase(requireContext())
            val currentUser = dbLocal.userDao().getCurrentUser()
            
            if (currentUser != null) {
                if (currentUser.userLabel == "Admin") {
                    btnAddUserAdmin.visibility = View.VISIBLE
                    btnAddUserAdmin.setOnClickListener {
                        startActivity(Intent(requireContext(), RegisterActivity::class.java))
                    }
                }
                
                if (!currentUser.isMember) {
                    etSearchUser.isEnabled = false
                    etSearchUser.hint = "Suche (Nur für Mitglieder)"
                    etSearchUser.alpha = 0.5f
                    btnSubmitSearch.isEnabled = false
                    btnSubmitSearch.alpha = 0.5f
                }
            }
        }

        etSearchUser.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus && etSearchUser.text.isEmpty()) {
                fetchRecentUsers()
            }
        }

        etSearchUser.setOnClickListener {
            if (etSearchUser.text.isEmpty()) {
                fetchRecentUsers()
            }
        }

        etSearchUser.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performSearch(etSearchUser)
                true
            } else false
        }

        btnSubmitSearch.setOnClickListener {
            performSearch(etSearchUser)
        }

        // Freunde Button öffnet das neue FriendsBottomSheet
        btnFriends.setOnClickListener {
            FriendsBottomSheet().show(parentFragmentManager, "FriendsBottomSheet")
        }

        btnMessages.setOnClickListener {
            val intent = Intent(requireContext(), DirectMessagesListActivity::class.java)
            startActivity(intent)
        }

        return view
    }

    private fun performSearch(etSearchUser: EditText) {
        val query = etSearchUser.text.toString().trim()
        
        if (query.isEmpty()) {
            fetchRecentUsers()
            return
        }

        val imm = context?.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(etSearchUser.windowToken, 0)
        etSearchUser.clearFocus()

        searchUsersInFirebase(query)
    }

    private fun fetchRecentUsers() {
        lifecycleScope.launch {
            val dbLocal = AppDatabase.getDatabase(requireContext())
            val currentUserLocal = dbLocal.userDao().getCurrentUser()
            val currentUsername = currentUserLocal?.username

            db.collection("users")
                .limit(20)
                .get()
                .addOnSuccessListener { querySnapshot ->
                    if (!isAdded) return@addOnSuccessListener

                    val allResults = mutableListOf<UserProfile>()
                    for (doc in querySnapshot.documents) {
                        try {
                            val user = doc.toObject(UserProfile::class.java)
                            if (user != null && (user.isMember || user.username == "FitnessKind" || user.username == "Support" || user.username == "Admin")) {
                                allResults.add(user)
                            } else {
                                val fallback = mapDocumentToUserProfile(doc)
                                if (fallback != null && (fallback.isMember || fallback.username == "FitnessKind" || fallback.username == "Support" || fallback.username == "Admin")) {
                                    allResults.add(fallback)
                                }
                            }
                        } catch (e: Exception) {
                            val fallback = mapDocumentToUserProfile(doc)
                            if (fallback != null && (fallback.isMember || fallback.username == "FitnessKind" || fallback.username == "Support" || fallback.username == "Admin")) {
                                allResults.add(fallback)
                            }
                        }
                    }

                    val filteredResults = allResults
                        .filter { it.username.isNotEmpty() && it.username != currentUsername }
                        .sortedByDescending { it.createdAt }
                        .take(5)

                    showSearchResults("Vorschläge", filteredResults)
                }
                .addOnFailureListener { e ->
                    if (isAdded) {
                        Toast.makeText(context, "Fehler beim Laden: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
        }
    }

    private fun searchUsersInFirebase(searchText: String) {
        lifecycleScope.launch {
            val dbLocal = AppDatabase.getDatabase(requireContext())
            val currentUserLocal = dbLocal.userDao().getCurrentUser()
            val currentUsername = currentUserLocal?.username

            if (searchText.isEmpty()) return@launch

            db.collection("users")
                .whereGreaterThanOrEqualTo("username", searchText)
                .whereLessThanOrEqualTo("username", searchText + "\uf8ff")
                .get()
                .addOnSuccessListener { querySnapshot ->
                    if (!isAdded) return@addOnSuccessListener

                    val allResults = mutableListOf<UserProfile>()
                    for (doc in querySnapshot.documents) {
                        try {
                            val user = doc.toObject(UserProfile::class.java)
                            if (user != null && (user.isMember || user.username == "FitnessKind" || user.username == "Support" || user.username == "Admin")) {
                                allResults.add(user)
                            } else {
                                val fallback = mapDocumentToUserProfile(doc)
                                if (fallback != null && (fallback.isMember || fallback.username == "FitnessKind" || fallback.username == "Support" || fallback.username == "Admin")) {
                                    allResults.add(fallback)
                                }
                            }
                        } catch (e: Exception) {
                            val fallback = mapDocumentToUserProfile(doc)
                            if (fallback != null && (fallback.isMember || fallback.username == "FitnessKind" || fallback.username == "Support" || fallback.username == "Admin")) {
                                allResults.add(fallback)
                            }
                        }
                    }

                    val filteredResults = allResults.filter { it.username.isNotEmpty() && it.username != currentUsername }
                    showSearchResults(searchText, filteredResults)
                }
                .addOnFailureListener { e ->
                    if (isAdded) {
                        Toast.makeText(context, "Fehler bei der Suche: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
        }
    }

    private fun mapDocumentToUserProfile(doc: com.google.firebase.firestore.DocumentSnapshot): UserProfile? {
        return try {
            val username = doc.getString("username") ?: ""
            if (username.isEmpty()) return null
            
            UserProfile(
                username = username,
                profileName = doc.getString("profileName") ?: username,
                profilePicUrl = doc.getString("profilePicUrl") ?: "default",
                bio = doc.getString("bio") ?: "",
                createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis(),
                isVerified = doc.getBoolean("isVerified") ?: false,
                userLabel = doc.getString("userLabel") ?: "",
                studios = doc.get("studios") as? List<String> ?: emptyList(),
                favoriteStudio = doc.getString("favoriteStudio") ?: ""
            )
        } catch (e: Exception) {
            null
        }
    }

    private fun showSearchResults(query: String, results: List<UserProfile>) {
        val bottomSheet = SearchResultBottomSheet(query, results)
        bottomSheet.show(parentFragmentManager, "search_results")
    }
}
