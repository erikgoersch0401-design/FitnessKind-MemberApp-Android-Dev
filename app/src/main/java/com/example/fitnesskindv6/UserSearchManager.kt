package com.example.fitnesskindv6

import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.tasks.await

/**
 * Definiert die Such-Kontexte für FitnessKind.
 */
enum class SearchType {
    GLOBAL,  // Find Friends: Durchsucht alle öffentlichen Nutzer
    FRIENDS  // New Chat: Durchsucht nur die eigene Freundesliste
}

/**
 * Zentraler Manager für die Nutzersuche.
 * Trennt strikt zwischen globaler Entdeckung und Freundes-Filterung.
 */
object UserSearchManager {

    /**
     * Führt eine Suche basierend auf dem Typ und der Query aus.
     */
    suspend fun searchUsers(
        query: String,
        myUid: String,
        type: SearchType
    ): List<UserProfile> {
        val db = Firebase.firestore
        val normalizedQuery = query.trim()
        val lowerQuery = normalizedQuery.lowercase()

        if (lowerQuery.isEmpty() && type == SearchType.GLOBAL) return emptyList()

        return try {
            when (type) {
                SearchType.GLOBAL -> {
                    // Single-Field-Query ohne Composite-Index-Abhängigkeit (erfüllt firestore.rules list-Bedingung)
                    val normalizedLower = lowerQuery.replace(" ", "")
                    val snapshot = db.collection("public_profiles")
                        .whereEqualTo("isDiscoverable", true)
                        .limit(200)
                        .get()
                        .await()

                    val allResults = snapshot.toObjects(UserProfile::class.java)

                    allResults.distinctBy { it.uid }
                        .filter { user ->
                            val sName = user.save_username.lowercase().trim()
                            val vName = user.view_username.trim()
                            val pName = user.profileName.trim()

                            val isNotMe = user.uid != myUid
                            val isNotSystem = sName != "fitnessking" && sName != "kundenservice"
                            val isVisible = user.isDiscoverable
                            val isValid = sName.isNotEmpty() || vName.isNotEmpty() || pName.isNotEmpty()

                            val matches = sName.contains(normalizedLower) ||
                                vName.contains(lowerQuery, ignoreCase = true) ||
                                pName.contains(lowerQuery, ignoreCase = true)

                            isNotMe && isNotSystem && isVisible && matches && isValid
                        }.sortedBy { it.save_username.ifEmpty { it.view_username.lowercase() } }
                }

                SearchType.FRIENDS -> {
                    // 1. Alle bestätigten Freundschaften abrufen
                    val friendsSnapshot = db.collection("friendships")
                        .whereArrayContains("uids", myUid)
                        .whereEqualTo("status", "accepted")
                        .get().await()

                    val friendUids = friendsSnapshot.documents.flatMap { doc ->
                        val uids = doc.get("uids") as? List<String> ?: emptyList()
                        uids.filter { it != myUid }
                    }.toSet()

                    if (friendUids.isEmpty()) return emptyList()

                    // 2. Profile dieser Freunde laden (primär aus public_profiles + Fallback)
                    val profiles = UserUIHelper.fetchUsersByUids(db, friendUids.toList()).values.distinctBy { it.uid }

                    // 3. Nach Query filtern und ungültige Profile ausschließen
                    profiles.filter {
                        val sName = it.save_username.lowercase().trim()
                        val vName = it.view_username.trim()
                        val isValid = sName.isNotEmpty() || vName.isNotEmpty()

                        isValid && (it.save_username.contains(lowerQuery, ignoreCase = true) ||
                                    it.view_username.contains(lowerQuery, ignoreCase = true))
                    }.sortedBy { it.view_username.ifEmpty { it.save_username } }
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("UserSearchManager", "Search failed ($type): ${e.message}", e)
            emptyList()
        }
    }

    suspend fun searchGlobal(query: String, myUid: String) =
        searchUsers(query, myUid, SearchType.GLOBAL)

    suspend fun searchFriends(query: String, myUid: String) =
        searchUsers(query, myUid, SearchType.FRIENDS)
}
