package com.example.fitnesskindv6

import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.firestore.FirebaseFirestore

object FcmHelper {
    fun updateToken(username: String, token: String? = null) {
        if (token != null) {
            saveTokenToFirestore(username, token)
        } else {
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val refreshedToken = task.result
                    saveTokenToFirestore(username, refreshedToken)
                }
            }
        }
    }

    private fun saveTokenToFirestore(username: String, token: String?) {
        val normalizedUsername = username.lowercase().trim()
        FirebaseFirestore.getInstance().collection("users")
            .document(normalizedUsername)
            .update("fcmToken", token)
            .addOnFailureListener {
                // If update fails (e.g. document doesn't exist yet, though unlikely here), 
                // we could use set with merge, but update is generally safer for existing users.
            }
    }

    fun removeToken(username: String) {
        saveTokenToFirestore(username, null)
    }
}
