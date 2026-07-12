package com.example.fitnesskindv6

import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.firestore.FirebaseFirestore

object FcmHelper {
    fun updateToken(username: String) {
        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            if (task.isSuccessful) {
                val token = task.result
                FirebaseFirestore.getInstance().collection("users")
                    .document(username)
                    .update("fcmToken", token)
            }
        }
    }
}
