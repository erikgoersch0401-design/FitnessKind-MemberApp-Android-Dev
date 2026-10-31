package com.example.fitnesskindv6

import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.firestore.FirebaseFirestore

object FcmHelper {
    fun updateToken(uid: String, token: String? = null) {
        if (token != null) {
            saveTokenToFirestore(uid, token)
        } else {
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val refreshedToken = task.result
                    saveTokenToFirestore(uid, refreshedToken)
                }
            }
        }
    }

    private fun saveTokenToFirestore(uid: String, token: String?) {
        if (uid.isBlank()) return

        FirebaseFirestore.getInstance().collection("users")
            .document(uid)
            .update("fcmToken", token)
            .addOnFailureListener {
                // If update fails (e.g. document doesn't exist yet, though unlikely here), 
                // we could use set with merge, but update is generally safer for existing users.
            }
    }

    fun removeToken(uid: String) {
        saveTokenToFirestore(uid, null)
    }
}
