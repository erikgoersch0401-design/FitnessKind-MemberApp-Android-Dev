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
                    // Suche nach save_username: Wir normalisieren die Query (klein, keine Leerzeichen)
                    val normalizedLower = lowerQuery.replace(" ", "")
                    
                    val tasks = mutableListOf(
                        db.collection("users")
                            .whereGreaterThanOrEqualTo("save_username", normalizedLower)
                            .whereLessThanOrEqualTo("save_username", normalizedLower + "\uf8ff")
                            .limit(30)
                            .get(),
                        db.collection("users")
                            .whereGreaterThanOrEqualTo("view_username", normalizedQuery)
                            .whereLessThanOrEqualTo("view_username", normalizedQuery + "\uf8ff")
                            .limit(30)
                            .get()
                    )

                    // Falls die Query großgeschrieben ist, auch danach suchen im save_username
                    if (normalizedQuery != lowerQuery) {
                        tasks.add(
                            db.collection("users")
                                .whereGreaterThanOrEqualTo("save_username", normalizedQuery)
                                .whereLessThanOrEqualTo("save_username", normalizedQuery + "\uf8ff")
                                .limit(30)
                                .get()
                        )
                    }

                    val snapshots = tasks.map { it.await() }
                    val allResults = snapshots.flatMap { it.toObjects(UserProfile::class.java) }

                    allResults.distinctBy { it.uid }
                        .filter { user ->
                            val sName = user.save_username.lowercase().trim()
                            val vName = user.view_username.trim()
                            
                            val isNotMe = user.uid != myUid
                            val isNotSystem = sName != "fitnessking"
                            // Standardmäßig discoverable, wenn Feld fehlt (durch UserProfile default value)
                            val isVisible = user.isDiscoverable 
                            
                            // 2: Nur echte Profile mit Namen und Username
                            val isValid = sName.isNotEmpty() && vName.isNotEmpty()

                            // Zusätzliche client-seitige Filterung für höhere Genauigkeit
                            val matches = sName.contains(normalizedLower) || 
                                         vName.contains(lowerQuery, ignoreCase = true)

                            isNotMe && isNotSystem && isVisible && matches && isValid
                        }.sortedBy { it.save_username }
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

                    // 2. Profile dieser Freunde laden (Chunked wegen Firestore 'in' Limit von 10-30)
                    val profiles = mutableListOf<UserProfile>()
                    // Wir nutzen die UIDs für einen direkten Abruf
                    for (chunk in friendUids.toList().chunked(10)) {
                        val snap = db.collection("users")
                            .whereIn("uid", chunk)
                            .get().await()
                        profiles.addAll(snap.toObjects(UserProfile::class.java))
                    }

                    // 3. Nach Query filtern und ungültige Profile ausschließen
                    profiles.filter {
                        val sName = it.save_username.lowercase().trim()
                        val vName = it.view_username.trim()
                        val isValid = sName.isNotEmpty() && vName.isNotEmpty()

                        isValid && (it.save_username.contains(lowerQuery, ignoreCase = true) ||
                                    it.view_username.contains(lowerQuery, ignoreCase = true))
                    }.sortedBy { it.view_username.ifEmpty { it.save_username } }
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun searchGlobal(query: String, myUid: String) =
        searchUsers(query, myUid, SearchType.GLOBAL)

    suspend fun searchFriends(query: String, myUid: String) =
        searchUsers(query, myUid, SearchType.FRIENDS)
}
