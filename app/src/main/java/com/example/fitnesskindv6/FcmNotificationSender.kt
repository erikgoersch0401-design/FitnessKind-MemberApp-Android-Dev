package com.example.fitnesskindv6

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException

object FcmNotificationSender {
    private const val TAG = "FcmNotificationSender"
    private val client = OkHttpClient()

    // ERIK: Füge hier deinen Schlüssel aus der Google Cloud Console (Schritt 2 oben) ein
    private const val SERVER_KEY = "AQ.Ab8RN6J-Ed9nRyY_AcmsjRkD-Pzepg0WMZduyqj-max5dmgyWw"

    fun sendNotification(toUid: String, type: String, senderName: String, extraData: Map<String, String> = emptyMap()) {
        if (toUid.isBlank()) {
            Log.e(TAG, "Cannot send notification: target UID is blank")
            return
        }
        val db = FirebaseFirestore.getInstance()
        
        db.collection("users").document(toUid).get()
            .addOnSuccessListener { doc ->
                val token = doc.getString("fcmToken")
                val username = doc.getString("view_username") ?: doc.getString("username") ?: "Nutzer"
                if (!token.isNullOrEmpty()) {
                    sendToToken(token, type, senderName, username, extraData)
                } else {
                    Log.w(TAG, "Kein FCM Token für $toUid gefunden. Nutzer ist evtl. nicht eingeloggt.")
                }
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "Fehler beim Abrufen des Ziel-Profils via UID", e)
            }
    }

    @Deprecated("Use sendNotification(toUid, ...) instead", ReplaceWith("sendNotification(toUid, type, senderName, extraData)"))
    fun sendNotificationByUsername(toUsername: String, type: String, senderName: String, extraData: Map<String, String> = emptyMap()) {
        val db = FirebaseFirestore.getInstance()
        val targetPath = toUsername.lowercase().trim()
        
        db.collection("users").whereEqualTo("usernameLower", targetPath).limit(1).get()
            .addOnSuccessListener { snap ->
                val doc = snap.documents.firstOrNull()
                val token = doc?.getString("fcmToken")
                if (!token.isNullOrEmpty()) {
                    sendToToken(token, type, senderName, targetPath, extraData)
                } else {
                    Log.w(TAG, "Kein FCM Token für $targetPath gefunden.")
                }
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "Fehler beim Abrufen des Ziel-Profils", e)
            }
    }

    private fun sendToToken(token: String, type: String, senderName: String, toUsername: String, extraData: Map<String, String>) {
        val json = JSONObject()
        val data = JSONObject()
        
        data.put("type", type)
        data.put("senderName", senderName)
        extraData.forEach { (k, v) -> data.put(k, v) }
        
        val (title, body) = when(type) {
            "friend_request" -> "Freundschaftsanfrage" to "Du hast eine Anfrage von @$senderName erhalten"
            "friend_accepted" -> "Anfrage angenommen" to "@$senderName hat deine Freundschaftsanfrage angenommen!"
            "message_friend" -> "Neue Nachricht" to "Von @$senderName"
            else -> "FitnessKind" to "Neue Benachrichtigung"
        }
        
        data.put("title", title)
        data.put("body", body)

        json.put("to", token)
        json.put("data", data)
        json.put("priority", "high")

        val mediaType = "application/json; charset=utf-8".toMediaType()
        val bodyRequest = json.toString().toRequestBody(mediaType)
        
        Log.d(TAG, "Sende $type Notification an $toUsername...")
        
        val request = Request.Builder()
            .url("https://fcm.googleapis.com/fcm/send")
            .post(bodyRequest)
            .addHeader("Authorization", "key=$SERVER_KEY")
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                Log.e(TAG, "Netzwerkfehler beim Senden", e)
            }
            override fun onResponse(call: Call, response: Response) {
                val resBody = response.body?.string()
                Log.d(TAG, "FCM Server Antwort: $resBody")
            }
        })
    }
}
