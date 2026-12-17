package com.example.fitnesskindv6

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.example.fitnesskindv6.ai.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class CheckInReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        val studioName = intent.getStringExtra("STUDIO_NAME") ?: "Studio"
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager

        if (action == "com.example.fitnesskindv6.ACTION_CHECK_IN") {
            val db = AppDatabase.getDatabase(context)
            CoroutineScope(Dispatchers.IO).launch {
                // Check if already checked in
                val active = db.checkInDao().getActiveCheckIn()
                if (active == null) {
                    val timestamp = System.currentTimeMillis()
                    db.checkInDao().insert(
                        CheckInEntity(
                            studioName = studioName,
                            timestampIn = timestamp
                        )
                    )
                    
                    // Firestore Update für Freunde (Real-Time Notification Trigger)
                    val currentUser = db.userDao().getCurrentUser()
                    if (currentUser != null) {
                        val docId = currentUser.uid
                        com.google.firebase.firestore.FirebaseFirestore.getInstance()
                            .collection("users").document(docId)
                            .update(
                                "lastCheckInStudio", studioName,
                                "lastCheckInTime", timestamp,
                                "checkInsTotal", com.google.firebase.firestore.FieldValue.increment(1)
                            )
                    }

                    // Dismiss the prompt and show success
                    notificationManager.cancel(NotificationHelper.CHECKIN_NOTIFICATION_ID)
                    
                    NotificationHelper.showNotification(
                        context,
                        "Check-In erfolgreich",
                        "Du bist jetzt bei $studioName eingecheckt.",
                        type = "checkin",
                        userUid = currentUser?.uid ?: ""
                    )
                }
            }
        } else if (action == "com.example.fitnesskindv6.ACTION_IGNORE") {
            notificationManager.cancel(NotificationHelper.CHECKIN_NOTIFICATION_ID)
        }
    }
}
