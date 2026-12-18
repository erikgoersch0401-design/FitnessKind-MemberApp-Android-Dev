package com.example.fitnesskindv6.ai

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.fitnesskindv6.CheckInReceiver
import com.example.fitnesskindv6.CloudNotificationManager
import com.example.fitnesskindv6.R

object NotificationHelper {
    private const val CHANNEL_ID = "fitness_kind_notifications"
    private const val LIMIT_NOTIFICATION_ID = 1001
    const val CHECKIN_NOTIFICATION_ID = 1002
    const val APP_UPDATE_NOTIFICATION_ID = 1003
    const val PREF_NOTIFY_APP_UPDATES = "notify_app_updates"

    fun isAppUpdateNotificationEnabled(context: Context): Boolean {
        val sharedPrefs = context.getSharedPreferences("notification_prefs", Context.MODE_PRIVATE)
        return sharedPrefs.getBoolean(PREF_NOTIFY_APP_UPDATES, true)
    }

    fun cancelAppUpdateNotification(context: Context) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(APP_UPDATE_NOTIFICATION_ID)
        } catch (_: Exception) {}
    }

    fun showAppUpdateNotification(
        context: Context,
        versionLabel: String,
        updateCount: Int,
        releaseNotes: String = "",
        userUid: String = ""
    ) {
        if (!isAppUpdateNotificationEnabled(context)) return

        val countText = if (updateCount <= 1) "Ein neues Update" else "$updateCount neue Updates"
        val cleanVer = versionLabel.trim()
        val headerMsg = if (cleanVer.isNotEmpty()) {
            "$countText fuer FitnessKind ist verfuegbar ($cleanVer). Tippen zum Oeffnen des Updaters."
        } else {
            "$countText fuer FitnessKind ist verfuegbar. Tippen zum Oeffnen des Updaters."
        }
        val fullMsg = if (releaseNotes.isNotBlank()) {
            "$headerMsg\n${releaseNotes.trim().take(180)}"
        } else {
            headerMsg
        }

        val resolvedUid = userUid.ifBlank {
            context.getSharedPreferences("user_data", Context.MODE_PRIVATE).getString("uid", "") ?: ""
        }

        showNotification(
            context = context,
            title = "FitnessKind App-Update verfuegbar",
            message = fullMsg,
            notificationId = APP_UPDATE_NOTIFICATION_ID,
            type = "app_update",
            extras = mapOf(
                "UPDATE_VERSION" to cleanVer,
                "UPDATE_COUNT" to updateCount.toString()
            ),
            userUid = resolvedUid
        )
    }

    private fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "FitnessKind Benachrichtigungen",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Benachrichtigungen für Check-Ins, Chats, App-Updates und Cloud-Meldungen"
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
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .addAction(R.drawable.ic_notifications, "Ja", checkInPendingIntent)
            .addAction(0, "Nein", ignorePendingIntent)

        // Nur mit gültiger Nutzer-UID in Cloud & Room sichern (niemals mit leerer Broadcast-UID)
        CloudNotificationManager.saveOwnCloudNotification(
            context = context,
            title = "Studio erkannt",
            message = "Vorschlag für Check-In bei $studioName",
            type = "checkin",
            userUidOverride = userUid,
            senderName = "Studio GPS"
        )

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
            type = "ai_limit",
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

    fun showNotification(
        context: Context,
        title: String,
        message: String,
        notificationId: Int = 1001,
        type: String = "INFO",
        extras: Map<String, String>? = null,
        userUid: String = ""
    ) {
        CloudNotificationManager.saveOwnCloudNotification(
            context = context,
            title = title,
            message = message,
            type = type,
            userUidOverride = userUid,
            senderName = extras?.get("SENDER_USERNAME") ?: "FitnessKind System",
            extraData = extras ?: emptyMap()
        )
        showSystemPopupOnly(
            context = context,
            title = title,
            message = message,
            notificationId = notificationId,
            type = type,
            extras = extras
        )
    }

    fun showSystemPopupOnly(
        context: Context,
        title: String,
        message: String,
        notificationId: Int = 1001,
        type: String = "INFO",
        extras: Map<String, String>? = null
    ) {
        val sharedPrefs = context.getSharedPreferences("notification_prefs", Context.MODE_PRIVATE)
        when (type) {
            "friend_request" -> if (!sharedPrefs.getBoolean("notify_friend_requests", true)) return
            "friend_accepted" -> if (!sharedPrefs.getBoolean("notify_friend_accepted", true)) return
            "message_friend" -> if (!sharedPrefs.getBoolean("notify_messages_friends", true)) return
            "message_non_friend" -> if (!sharedPrefs.getBoolean("notify_messages_non_friends", true)) return
            "message_group" -> if (!sharedPrefs.getBoolean("notify_messages_groups", true)) return
            "message_admin", "direct_admin_message" -> if (!sharedPrefs.getBoolean("notify_messages_admin", true)) return
            "friend_checkin" -> if (!sharedPrefs.getBoolean("notify_friend_checkins", true)) return
            "app_update" -> if (!sharedPrefs.getBoolean(PREF_NOTIFY_APP_UPDATES, true)) return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        createNotificationChannel(context)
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
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        notificationManager.notify(notificationId, builder.build())
    }
}
