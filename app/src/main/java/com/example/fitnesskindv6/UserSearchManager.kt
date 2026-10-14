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
        myUsername: String,
        type: SearchType
    ): List<UserProfile> {
        val db = Firebase.firestore
        val normalizedQuery = query.trim()
        val lowerQuery = normalizedQuery.lowercase()
        val normalizedMe = myUsername.lowercase().trim()

        if (lowerQuery.isEmpty() && type == SearchType.GLOBAL) return emptyList()

        return try {
            when (type) {
                SearchType.GLOBAL -> {
                    // Da Firestore case-sensitive ist, versuchen wir mehrere Varianten
                    val tasks = mutableListOf(
                        db.collection("users")
                            .whereGreaterThanOrEqualTo("username", lowerQuery)
                            .whereLessThanOrEqualTo("username", lowerQuery + "\uf8ff")
                            .limit(30)
                            .get(),
                        db.collection("users")
                            .whereGreaterThanOrEqualTo("profileName", normalizedQuery)
                            .whereLessThanOrEqualTo("profileName", normalizedQuery + "\uf8ff")
                            .limit(30)
                            .get()
                    )

                    // Falls die Query großgeschrieben ist, auch danach suchen im Username
                    if (normalizedQuery != lowerQuery) {
                        tasks.add(
                            db.collection("users")
                                .whereGreaterThanOrEqualTo("username", normalizedQuery)
                                .whereLessThanOrEqualTo("username", normalizedQuery + "\uf8ff")
                                .limit(30)
                                .get()
                        )
                    }

                    val snapshots = tasks.map { it.await() }
                    val allResults = snapshots.flatMap { it.toObjects(UserProfile::class.java) }

                    allResults.distinctBy { it.username }
                        .filter { user ->
                            val uname = user.username.lowercase().trim()
                            val isNotMe = uname != normalizedMe
                            val isNotSystem = uname != "fitnesskind"
                            // Standardmäßig discoverable, wenn Feld fehlt (durch UserProfile default value)
                            val isVisible = user.isDiscoverable 
                            
                            // Zusätzliche client-seitige Filterung für höhere Genauigkeit
                            val matches = user.username.contains(lowerQuery, ignoreCase = true) || 
                                         user.profileName.contains(lowerQuery, ignoreCase = true)

                            isNotMe && isNotSystem && isVisible && matches
                        }.sortedBy { it.username }
                }

                SearchType.FRIENDS -> {
                    // 1. Alle bestätigten Freundschaften abrufen
                    val fromMe = db.collection("friendships")
                        .whereEqualTo("fromUser", normalizedMe)
                        .whereEqualTo("status", "accepted")
                        .get().await()

                    val toMe = db.collection("friendships")
                        .whereEqualTo("toUser", normalizedMe)
                        .whereEqualTo("status", "accepted")
                        .get().await()

                    val friendNames = (fromMe.documents.mapNotNull { it.getString("toUser") } +
                                      toMe.documents.mapNotNull { it.getString("fromUser") })
                                     .map { it.lowercase().trim() }.toSet()

                    if (friendNames.isEmpty()) return emptyList()

                    // 2. Profile dieser Freunde laden (Chunked wegen Firestore 'in' Limit von 10-30)
                    val profiles = mutableListOf<UserProfile>()
                    // chunked(10) ist sicherer für ältere Firestore SDKs, 30 ist modern.
                    for (chunk in friendNames.toList().chunked(10)) {
                        // Da firestore case-sensitive ist, versuchen wir sowohl Original als auch Lowercase
                        val chunkVariations = (chunk + chunk.map { it.replaceFirstChar { c -> if (c.isLowerCase()) c.titlecase(java.util.Locale.ROOT) else c.toString() } }).distinct()
                        
                        for (subChunk in chunkVariations.chunked(10)) {
                            val snap = db.collection("users")
                                .whereIn("username", subChunk)
                                .get().await()
                            profiles.addAll(snap.toObjects(UserProfile::class.java))
                        }
                    }

                    // 3. Nach Query filtern
                    if (lowerQuery.isEmpty()) {
                        profiles.sortedBy { it.profileName.ifEmpty { it.username } }
                    } else {
                        profiles.filter {
                            it.username.contains(lowerQuery, ignoreCase = true) ||
                            it.profileName.contains(lowerQuery, ignoreCase = true)
                        }.sortedBy { it.profileName.ifEmpty { it.username } }
                    }
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun searchGlobal(query: String, myUsername: String) =
        searchUsers(query, myUsername, SearchType.GLOBAL)

    suspend fun searchFriends(query: String, myUsername: String) =
        searchUsers(query, myUsername, SearchType.FRIENDS)
}
