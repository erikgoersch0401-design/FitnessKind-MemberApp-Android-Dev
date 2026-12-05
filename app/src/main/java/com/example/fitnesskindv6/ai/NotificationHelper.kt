package com.example.fitnesskindv6.ai

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.fitnesskindv6.AppDatabase
import com.example.fitnesskindv6.CheckInReceiver
import com.example.fitnesskindv6.NotificationEntity
import com.example.fitnesskindv6.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object NotificationHelper {
    private const val CHANNEL_ID = "fitness_kind_notifications"
    private const val LIMIT_NOTIFICATION_ID = 1001
    const val CHECKIN_NOTIFICATION_ID = 1002

    private fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "FitnessKind Benachrichtigungen",
                NotificationManager.IMPORTANCE_HIGH // HIGH sorgt für das "Aufpoppen" (Heads-up)
            ).apply {
                description = "Benachrichtigungen für Check-Ins und KI-Status"
                enableLights(true)
                enableVibration(true)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    fun showCheckInNotification(context: Context, studioName: String, username: String = "Athlet", userUid: String = "") {
        createNotificationChannel(context)
        
        val checkInIntent = Intent(context, CheckInReceiver::class.java).apply {
            action = "com.example.fitnesskindv6.ACTION_CHECK_IN"
            putExtra("STUDIO_NAME", studioName)
        }
        val checkInPendingIntent = PendingIntent.getBroadcast(
            context, 0, checkInIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val ignoreIntent = Intent(context, CheckInReceiver::class.java).apply {
            action = "com.example.fitnesskindv6.ACTION_IGNORE"
        }
        val ignorePendingIntent = PendingIntent.getBroadcast(
            context, 1, ignoreIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notifications)
            .setContentTitle("Training bereit?")
            .setContentText("Hallo $username, es wurde erkannt das du dich am $studioName befindest. Bist du bereit zu trainieren?")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Hallo $username,\nes wurde erkannt das du dich am $studioName befindest.\n\nBist du bereit zu trainieren?"))
            .setPriority(NotificationCompat.PRIORITY_HIGH) // Wichtig für Heads-up
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .addAction(R.drawable.ic_notifications, "Ja", checkInPendingIntent)
            .addAction(0, "Nein", ignorePendingIntent)

        // Save to Database
        val db = AppDatabase.getDatabase(context)
        CoroutineScope(Dispatchers.IO).launch {
            db.notificationDao().insert(
                NotificationEntity(
                    userUid = userUid,
                    title = "Studio erkannt",
                    message = "Vorschlag für Check-In bei $studioName"
                )
            )
        }

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(CHECKIN_NOTIFICATION_ID, builder.build())
    }

    fun showLimitReachedNotification(context: Context, userUid: String = "") {
        val sharedPrefs = context.getSharedPreferences("notification_prefs", Context.MODE_PRIVATE)
        if (!sharedPrefs.getBoolean("notify_limit_reached", true)) return
        
        showNotification(
            context,
            "🔋 CrownBot macht Pause!",
            "Limit für heute erreicht. Ruh dich aus, morgen geht's weiter!",
            LIMIT_NOTIFICATION_ID,
            userUid = userUid
        )
    }

    fun showFriendAcceptedNotification(context: Context, friendName: String, userUid: String = "") {
        val title = context.getString(R.string.notification_friend_accepted_title)
        val message = context.getString(R.string.notification_friend_accepted_body, friendName)
        showNotification(
            context,
            title,
            message,
            System.currentTimeMillis().toInt(),
            type = "friend_accepted",
            extras = mapOf("SENDER_USERNAME" to friendName),
            userUid = userUid
        )
    }

    fun showNotification(context: Context, title: String, message: String, notificationId: Int = 1001, type: String = "INFO", extras: Map<String, String>? = null, userUid: String = "") {
        createNotificationChannel(context)
        
        // Save to Database
        val db = AppDatabase.getDatabase(context)
        CoroutineScope(Dispatchers.IO).launch {
            db.notificationDao().insert(
                NotificationEntity(
                    userUid = userUid,
                    title = title,
                    message = message,
                    type = type
                )
            )
        }

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val intent = Intent(context, com.example.fitnesskindv6.MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra("NOTIFICATION_TYPE", type)
            extras?.forEach { (key, value) ->
                putExtra(key, value)
            }
            if (type == "friend_request" || type == "friend_accepted" || type == "message_friend") {
                extras?.get("SENDER_USERNAME")?.let {
                    putExtra("TARGET_USERNAME", it)
                }
            }
        }

        val pendingIntent = PendingIntent.getActivity(
            context, notificationId, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notifications)
            .setContentTitle(title)
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        notificationManager.notify(notificationId, builder.build())
    }
}
