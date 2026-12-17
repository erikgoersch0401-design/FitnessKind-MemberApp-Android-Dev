package com.example.fitnesskindv6

import android.util.Log

/**
 * Benutzerbezogener Cloud-Mitteilungs-Dispatcher.
 * Schreibt jede Mitteilung exakt an das Zielprofil in Firestore (users/{recipientDocId}/notifications),
 * sodass keine unadressierten Broadcasts entstehen und keine veralteten Legacy-FCM-Keys nötig sind.
 */
object FcmNotificationSender {
    private const val TAG = "FcmNotificationSender"

    fun sendNotification(
        toUid: String,
        type: String,
        senderName: String,
        extraData: Map<String, String> = emptyMap(),
        senderUid: String = ""
    ) {
        if (toUid.isBlank()) {
            Log.w(TAG, "Abbruch: Ziel-UID für Mitteilung ist leer.")
            return
        }
        CloudNotificationManager.sendNotificationToUser(
            targetUidOrUsername = toUid,
            type = type,
            senderName = senderName,
            extraData = extraData,
            senderUid = senderUid,
            isUsernameLookup = false
        )
    }

    @Deprecated(
        "Use sendNotification(toUid, ...) instead",
        ReplaceWith("sendNotification(toUid, type, senderName, extraData)")
    )
    fun sendNotificationByUsername(
        toUsername: String,
        type: String,
        senderName: String,
        extraData: Map<String, String> = emptyMap()
    ) {
        if (toUsername.isBlank()) {
            Log.w(TAG, "Abbruch: Ziel-Benutzername für Mitteilung ist leer.")
            return
        }
        CloudNotificationManager.sendNotificationToUser(
            targetUidOrUsername = toUsername,
            type = type,
            senderName = senderName,
            extraData = extraData,
            senderUid = "",
            isUsernameLookup = true
        )
    }
}
