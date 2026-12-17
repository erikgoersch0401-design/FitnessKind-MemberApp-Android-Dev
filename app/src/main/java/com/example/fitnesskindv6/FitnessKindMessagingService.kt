package com.example.fitnesskindv6

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class FitnessKindMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        // If user is already logged in, update the token in Firestore immediately
        val sharedPref = getSharedPreferences("user_data", Context.MODE_PRIVATE)
        val uid = sharedPref.getString("uid", null)
        if (uid != null) {
            FcmHelper.updateToken(uid, token)
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)

        val data = remoteMessage.data
        val type = data["type"] ?: ""
        val senderName = data["senderName"] ?: "Jemand"
        val location = data["location"] ?: "einem Studio"
        val recipientUid = data["recipientUid"] ?: ""

        val sharedPref = getSharedPreferences("user_data", Context.MODE_PRIVATE)
        val myUid = sharedPref.getString("uid", "") ?: ""

        // Strikt empfängerbezogen: Keine Push-Anzeige für Gäste, Abgemeldete oder ohne exakt passende Empfänger-UID
        if (myUid.isBlank() || myUid.startsWith("T-Uid") || recipientUid.isBlank() || recipientUid != myUid) {
            return
        }

        val (title, body) = when (type) {
            "friend_request" -> 
                "Freundschaftsanfrage" to "Du hast eine Anfrage von @$senderName erhalten"
            
            "friend_accepted" -> 
                getString(R.string.notification_friend_accepted_title) to 
                getString(R.string.notification_friend_accepted_body, senderName)
            
            "message_friend" -> 
                "Neue Nachricht" to "Du hast eine neue Nachricht von @$senderName"
            
            "message_non_friend" -> 
                "Neue Nachricht" to "Du hast eine neue Nachricht von @$senderName. Ihr seid nicht befreundet!"
            
            "message_admin" -> 
                "Wichtige Mitteilung" to "Du hast eine wichtige Mitteilung vom Admin erhalten!"
            
            "friend_checkin" -> 
                "Studio Check-In" to "@$senderName hat soeben in $location das Studio betreten"
            
            else -> {
                val t = remoteMessage.notification?.title ?: data["title"] ?: "FitnessKind"
                val b = remoteMessage.notification?.body ?: data["body"] ?: ""
                t to b
            }
        }

        if (body.isNotEmpty()) {
            val extras = mutableMapOf<String, String>()
            data["senderUsername"]?.let { extras["SENDER_USERNAME"] = it }
            
            com.example.fitnesskindv6.ai.NotificationHelper.showNotification(
                applicationContext,
                title,
                body,
                System.currentTimeMillis().toInt(),
                type,
                extras,
                userUid = myUid
            )
        }
    }
}
