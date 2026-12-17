package com.example.fitnesskindv6

import android.content.Context
import android.util.Log
import com.example.fitnesskindv6.ai.NotificationHelper
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Locale
import java.util.UUID

/**
 * Zentrale Cloud-Steuerung für benutzerbezogene Mitteilungen:
 * - Empfängerbezogene Zustellung ausschließlich unter users/{recipientDocId}/notifications
 * - Strikter Ausschluss von Broadcasts oder fremden/leeren UIDs
 * - Echtzeit-Sync mit Room (NotificationEntity) und System-Popups
 */
object CloudNotificationManager {
    private const val TAG = "CloudNotificationMgr"
    private const val EXPIRY_MS = 24L * 60L * 60L * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var activeListener: ListenerRegistration? = null

    @Volatile
    private var activeUid: String? = null

    @Volatile
    private var activeDocId: String? = null

    @Volatile
    private var initialSnapshotProcessed = false

    private val seenCloudIds = HashSet<String>()
    private val locallyShownCloudIds = HashSet<String>()

    data class ResolvedTarget(
        val docId: String,
        val uid: String,
        val username: String
    )

    fun markLocallyShown(cloudId: String) {
        if (cloudId.isNotBlank()) {
            synchronized(locallyShownCloudIds) {
                locallyShownCloudIds.add(cloudId)
                seenCloudIds.add(cloudId)
            }
        }
    }

    fun startListening(context: Context, uidOverride: String? = null, docIdOverride: String? = null) {
        val ctx = context.applicationContext ?: return
        scope.launch {
            val db = AppDatabase.getDatabase(ctx)
            // Schutz gegen ungezielte/leere Alt-Einträge
            try {
                db.notificationDao().deleteWhereUserUidBlank()
            } catch (_: Exception) {
            }

            val currentUser = db.userDao().getCurrentUser()
            val prefUid = ctx.getSharedPreferences("user_data", Context.MODE_PRIVATE).getString("uid", null)
            val resolvedUid = when {
                !uidOverride.isNullOrBlank() && !uidOverride.startsWith("T-Uid") -> uidOverride
                currentUser != null && !currentUser.isGuestAccount && currentUser.uid.isNotBlank() -> currentUser.uid
                currentUser == null && !prefUid.isNullOrBlank() && !prefUid.startsWith("T-Uid") -> prefUid
                else -> null
            }

            if (resolvedUid.isNullOrBlank()) {
                stopListening()
                return@launch
            }

            val resolvedDocId = docIdOverride?.takeIf { it.isNotBlank() }
                ?: resolveExactUserTarget(resolvedUid, isUsername = false)?.docId
                ?: resolvedUid

            if (activeUid == resolvedUid && activeDocId == resolvedDocId && activeListener != null) {
                return@launch
            }

            attachListenerInternal(ctx, resolvedUid, resolvedDocId)
        }
    }

    fun stopListening() {
        try {
            activeListener?.remove()
        } catch (_: Exception) {
        }
        activeListener = null
        activeUid = null
        activeDocId = null
        initialSnapshotProcessed = false
        synchronized(seenCloudIds) { seenCloudIds.clear() }
        synchronized(locallyShownCloudIds) { locallyShownCloudIds.clear() }
    }

    private fun attachListenerInternal(ctx: Context, targetUid: String, docId: String) {
        stopListening()
        activeUid = targetUid
        activeDocId = docId
        initialSnapshotProcessed = false

        val firestore = FirebaseFirestore.getInstance()
        activeListener = firestore.collection("users")
            .document(docId)
            .collection("notifications")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(120)
            .addSnapshotListener { snap, error ->
                if (error != null || snap == null) {
                    Log.w(TAG, "Notification listener error for $targetUid: ${error?.message}")
                    return@addSnapshotListener
                }
                scope.launch {
                    handleCloudSnapshot(ctx, targetUid, docId, snap.documents)
                }
            }
    }

    private suspend fun handleCloudSnapshot(
        ctx: Context,
        expectedUid: String,
        docId: String,
        docs: List<DocumentSnapshot>
    ) {
        val db = AppDatabase.getDatabase(ctx)
        val currentUser = db.userDao().getCurrentUser()
        val liveUid = currentUser?.uid
            ?: ctx.getSharedPreferences("user_data", Context.MODE_PRIVATE).getString("uid", "")
            ?: ""

        if (liveUid.isBlank() || liveUid != expectedUid || currentUser?.isGuestAccount == true) {
            return
        }

        val dao = db.notificationDao()
        val now = System.currentTimeMillis()
        val expiryThreshold = now - EXPIRY_MS
        val activeCloudIds = HashSet<String>()
        val firestore = FirebaseFirestore.getInstance()
        val isFirstBatch = !initialSnapshotProcessed
        initialSnapshotProcessed = true

        for (doc in docs) {
            val cloudId = doc.id
            val recUid = doc.getString("recipientUid")?.trim().orEmpty()
            // Strikter Ausschluss: fremde Empfänger niemals übernehmen
            if (recUid.isNotEmpty() && recUid != expectedUid) continue

            val timestamp = (doc.get("timestamp") as? Number)?.toLong() ?: now
            val isProtected = doc.getBoolean("isProtected") ?: false
            val isRead = doc.getBoolean("isRead") ?: false
            val title = doc.getString("title")?.takeIf { it.isNotBlank() } ?: "Mitteilung"
            val message = doc.getString("message") ?: ""
            val type = doc.getString("type")?.takeIf { it.isNotBlank() } ?: "INFO"
            val recUsername = doc.getString("recipientUsername") ?: (currentUser?.save_username ?: "")
            val senderUid = doc.getString("senderUid") ?: ""
            val senderName = doc.getString("senderName")?.takeIf { it.isNotBlank() } ?: "FitnessKind Cloud"

            if (!isProtected && timestamp < expiryThreshold) {
                try {
                    firestore.collection("users").document(docId)
                        .collection("notifications").document(cloudId).delete()
                    dao.deleteByCloudId(cloudId)
                } catch (_: Exception) {
                }
                continue
            }

            activeCloudIds.add(cloudId)

            val existing = dao.getByCloudId(cloudId)
            val entity = if (existing != null) {
                existing.copy(
                    userUid = expectedUid,
                    cloudId = cloudId,
                    recipientUsername = recUsername,
                    senderUid = senderUid,
                    senderName = senderName,
                    title = title,
                    message = message,
                    timestamp = timestamp,
                    isRead = isRead,
                    isProtected = isProtected,
                    type = type
                )
            } else {
                NotificationEntity(
                    userUid = expectedUid,
                    cloudId = cloudId,
                    recipientUsername = recUsername,
                    senderUid = senderUid,
                    senderName = senderName,
                    title = title,
                    message = message,
                    timestamp = timestamp,
                    isRead = isRead,
                    isProtected = isProtected,
                    type = type
                )
            }

            if (existing != null) {
                dao.update(entity)
            } else {
                dao.insert(entity)
            }

            val alreadySeen = synchronized(seenCloudIds) {
                val had = seenCloudIds.contains(cloudId)
                seenCloudIds.add(cloudId)
                had
            }
            val alreadyShownLocal = synchronized(locallyShownCloudIds) {
                locallyShownCloudIds.contains(cloudId)
            }

            if (!isFirstBatch && !alreadySeen && !alreadyShownLocal && !isRead && message.isNotBlank()) {
                NotificationHelper.showSystemPopupOnly(
                    context = ctx,
                    title = title,
                    message = message,
                    notificationId = cloudId.hashCode(),
                    type = type,
                    extras = buildMap {
                        if (senderUid.isNotBlank()) put("SENDER_UID", senderUid)
                        if (senderName.isNotBlank()) put("SENDER_USERNAME", senderName)
                    }
                )
            }
        }

        // Gelöschte Cloud-Mitteilungen lokal abräumen
        val localAll = dao.getNotificationsList(expectedUid)
        for (item in localAll) {
            if (item.cloudId.isNotBlank() && !activeCloudIds.contains(item.cloudId)) {
                dao.delete(item)
            }
        }
    }

    fun sendNotificationToUser(
        targetUidOrUsername: String,
        type: String,
        senderName: String,
        extraData: Map<String, String> = emptyMap(),
        senderUid: String = "",
        explicitTitle: String? = null,
        explicitMessage: String? = null,
        isUsernameLookup: Boolean = false
    ) {
        val rawTarget = targetUidOrUsername.trim()
        if (rawTarget.isBlank() || rawTarget.startsWith("T-Uid")) {
            Log.w(TAG, "Abbruch: Ungültiger Empfänger ($rawTarget) — kein Broadcast erlaubt.")
            return
        }

        scope.launch {
            val target = resolveExactUserTarget(rawTarget, isUsername = isUsernameLookup) ?: run {
                Log.w(TAG, "Empfänger $rawTarget nicht in Firestore gefunden (oder Gastkonto).")
                return@launch
            }

            val safeSender = senderName.trim().ifBlank { "FitnessKind" }
            val (defaultTitle, defaultBody) = buildNotificationContent(type, safeSender, extraData)
            val finalTitle = explicitTitle?.takeIf { it.isNotBlank() } ?: defaultTitle
            val finalBody = explicitMessage?.takeIf { it.isNotBlank() } ?: defaultBody
            if (finalBody.isBlank()) return@launch

            val cloudId = "notif_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}"
            val payload = hashMapOf<String, Any>(
                "cloudId" to cloudId,
                "recipientUid" to target.uid,
                "recipientDocId" to target.docId,
                "recipientUsername" to target.username,
                "senderUid" to senderUid,
                "senderName" to safeSender,
                "title" to finalTitle,
                "message" to finalBody,
                "type" to type,
                "timestamp" to System.currentTimeMillis(),
                "isRead" to false,
                "isProtected" to false,
                "source" to "android_app",
                "extraData" to extraData
            )

            try {
                FirebaseFirestore.getInstance()
                    .collection("users").document(target.docId)
                    .collection("notifications").document(cloudId)
                    .set(payload, SetOptions.merge())
                    .await()
            } catch (e: Exception) {
                Log.e(TAG, "Cloud-Mitteilung konnte nicht zugestellt werden an ${target.docId}: ${e.message}")
            }
        }
    }

    fun saveOwnCloudNotification(
        context: Context,
        title: String,
        message: String,
        type: String = "INFO",
        userUidOverride: String = "",
        senderName: String = "FitnessKind System",
        extraData: Map<String, String> = emptyMap()
    ): String {
        val ctx = context.applicationContext
        val cloudId = "notif_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}"
        markLocallyShown(cloudId)

        scope.launch {
            val db = AppDatabase.getDatabase(ctx)
            val currentUser = db.userDao().getCurrentUser()
            val prefUid = ctx.getSharedPreferences("user_data", Context.MODE_PRIVATE).getString("uid", null)
            val targetUid = when {
                userUidOverride.isNotBlank() && !userUidOverride.startsWith("T-Uid") -> userUidOverride
                currentUser != null && !currentUser.isGuestAccount && currentUser.uid.isNotBlank() -> currentUser.uid
                currentUser == null && !prefUid.isNullOrBlank() && !prefUid.startsWith("T-Uid") -> prefUid
                else -> ""
            }

            if (targetUid.isBlank()) {
                Log.d(TAG, "Überspringe eigene Mitteilung ohne angemeldetes Profil.")
                return@launch
            }

            val recUsername = currentUser?.save_username ?: ""
            db.notificationDao().insert(
                NotificationEntity(
                    userUid = targetUid,
                    cloudId = cloudId,
                    recipientUsername = recUsername,
                    senderUid = targetUid,
                    senderName = senderName,
                    title = title,
                    message = message,
                    timestamp = System.currentTimeMillis(),
                    isRead = false,
                    isProtected = false,
                    type = type
                )
            )

            val resolvedDocId = activeDocId?.takeIf { activeUid == targetUid && it.isNotBlank() }
                ?: resolveExactUserTarget(targetUid, isUsername = false)?.docId
                ?: return@launch

            val payload = hashMapOf<String, Any>(
                "cloudId" to cloudId,
                "recipientUid" to targetUid,
                "recipientDocId" to resolvedDocId,
                "recipientUsername" to recUsername,
                "senderUid" to targetUid,
                "senderName" to senderName,
                "title" to title,
                "message" to message,
                "type" to type,
                "timestamp" to System.currentTimeMillis(),
                "isRead" to false,
                "isProtected" to false,
                "source" to "android_app",
                "extraData" to extraData
            )

            try {
                FirebaseFirestore.getInstance()
                    .collection("users").document(resolvedDocId)
                    .collection("notifications").document(cloudId)
                    .set(payload, SetOptions.merge())
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "Konnte eigene Mitteilung nicht in Cloud spiegeln: ${e.message}")
            }
        }
        return cloudId
    }

    fun markAllAsRead(context: Context, userUid: String) {
        if (userUid.isBlank() || userUid.startsWith("T-Uid")) return
        val ctx = context.applicationContext
        scope.launch {
            val db = AppDatabase.getDatabase(ctx)
            db.notificationDao().markAllAsRead(userUid)
            val docId = activeDocId?.takeIf { activeUid == userUid }
                ?: resolveExactUserTarget(userUid, isUsername = false)?.docId
                ?: return@launch

            try {
                val firestore = FirebaseFirestore.getInstance()
                val snap = firestore.collection("users").document(docId)
                    .collection("notifications")
                    .whereEqualTo("isRead", false)
                    .get()
                    .await()
                if (!snap.isEmpty) {
                    val batch = firestore.batch()
                    snap.documents.forEach { d ->
                        batch.update(d.reference, "isRead", true)
                    }
                    batch.commit().await()
                }
            } catch (_: Exception) {
            }
        }
    }

    fun updateProtection(context: Context, notification: NotificationEntity, isProtected: Boolean) {
        val ctx = context.applicationContext
        scope.launch {
            val db = AppDatabase.getDatabase(ctx)
            db.notificationDao().updateProtection(notification.id, isProtected)
            if (notification.cloudId.isBlank() || notification.userUid.isBlank()) return@launch

            val docId = activeDocId?.takeIf { activeUid == notification.userUid }
                ?: resolveExactUserTarget(notification.userUid, isUsername = false)?.docId
                ?: return@launch

            try {
                FirebaseFirestore.getInstance()
                    .collection("users").document(docId)
                    .collection("notifications").document(notification.cloudId)
                    .update("isProtected", isProtected)
                    .await()
            } catch (_: Exception) {
            }
        }
    }

    fun deleteNotification(context: Context, notification: NotificationEntity) {
        val ctx = context.applicationContext
        scope.launch {
            val db = AppDatabase.getDatabase(ctx)
            db.notificationDao().delete(notification)
            if (notification.cloudId.isBlank() || notification.userUid.isBlank()) return@launch

            val docId = activeDocId?.takeIf { activeUid == notification.userUid }
                ?: resolveExactUserTarget(notification.userUid, isUsername = false)?.docId
                ?: return@launch

            try {
                FirebaseFirestore.getInstance()
                    .collection("users").document(docId)
                    .collection("notifications").document(notification.cloudId)
                    .delete()
                    .await()
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun resolveExactUserTarget(rawKey: String, isUsername: Boolean): ResolvedTarget? {
        val clean = rawKey.trim()
        if (clean.isBlank() || clean.startsWith("T-Uid")) return null
        val firestore = FirebaseFirestore.getInstance()

        if (!isUsername) {
            try {
                val direct = firestore.collection("users").document(clean).get().await()
                if (direct.exists() && direct.getBoolean("isGuest") != true) {
                    val uid = direct.getString("uid")?.takeIf { it.isNotBlank() } ?: direct.id
                    if (!uid.startsWith("T-Uid")) {
                        val uname = direct.getString("save_username")
                            ?: direct.getString("view_username")
                            ?: ""
                        return ResolvedTarget(direct.id, uid, uname)
                    }
                }
            } catch (_: Exception) {
            }
            try {
                val qUid = firestore.collection("users").whereEqualTo("uid", clean).limit(1).get().await()
                val d = qUid.documents.firstOrNull()
                if (d != null && d.exists() && d.getBoolean("isGuest") != true) {
                    val uid = d.getString("uid")?.takeIf { it.isNotBlank() } ?: d.id
                    if (!uid.startsWith("T-Uid")) {
                        val uname = d.getString("save_username")
                            ?: d.getString("view_username")
                            ?: ""
                        return ResolvedTarget(d.id, uid, uname)
                    }
                }
            } catch (_: Exception) {
            }
        }

        val lower = clean.lowercase(Locale.ROOT)
        return try {
            val qName = firestore.collection("users")
                .whereEqualTo("save_username", lower)
                .limit(1)
                .get()
                .await()
            val d = qName.documents.firstOrNull() ?: return null
            if (d.getBoolean("isGuest") == true) return null
            val uid = d.getString("uid")?.takeIf { it.isNotBlank() } ?: d.id
            if (uid.startsWith("T-Uid")) return null
            val uname = d.getString("save_username") ?: lower
            ResolvedTarget(d.id, uid, uname)
        } catch (_: Exception) {
            null
        }
    }

    private fun buildNotificationContent(
        type: String,
        senderName: String,
        extraData: Map<String, String>
    ): Pair<String, String> {
        val location = extraData["location"] ?: "einem Studio"
        val preview = extraData["preview"] ?: extraData["messagePreview"] ?: ""
        val ticketNum = extraData["ticketNumber"] ?: ""
        val groupName = extraData["groupName"] ?: "Gruppe"
        val handle = if (senderName.startsWith("@")) senderName else "@$senderName"

        return when (type) {
            "friend_request" ->
                "Freundschaftsanfrage" to "Du hast eine Freundschaftsanfrage von $handle erhalten."
            "friend_accepted" ->
                "Anfrage angenommen" to "$handle hat deine Freundschaftsanfrage angenommen!"
            "message_friend" ->
                "Neue Nachricht" to if (preview.isNotBlank()) "$senderName: $preview" else "Du hast eine neue Nachricht von $handle."
            "message_non_friend" ->
                "Neue Nachricht" to "Du hast eine neue Nachricht von $handle. Ihr seid noch nicht befreundet."
            "message_group" ->
                groupName to if (preview.isNotBlank()) "$senderName: $preview" else "$senderName hat in $groupName geschrieben."
            "message_admin", "direct_admin_message" ->
                (extraData["title"]?.takeIf { it.isNotBlank() } ?: "Admin-Mitteilung") to
                    (extraData["message"]?.takeIf { it.isNotBlank() } ?: "Du hast eine wichtige Mitteilung vom Admin erhalten.")
            "support_reply" ->
                (if (ticketNum.isNotBlank()) "Kundenservice · Ticket #$ticketNum" else "Kundenservice-Antwort") to
                    (if (preview.isNotBlank()) "$senderName: $preview" else "Der Kundenservice hat auf dein Ticket geantwortet.")
            "support_status" ->
                (if (ticketNum.isNotBlank()) "Ticket #$ticketNum aktualisiert" else "Ticket-Status") to
                    (preview.ifBlank { "Der Status deines Tickets wurde aktualisiert." })
            "friend_checkin" ->
                "Studio Check-In" to "$handle trainiert jetzt in $location."
            else ->
                (extraData["title"]?.takeIf { it.isNotBlank() } ?: "FitnessKind") to
                    (extraData["body"]?.takeIf { it.isNotBlank() } ?: extraData["message"]?.takeIf { it.isNotBlank() } ?: "Neue Mitteilung von $senderName.")
        }
    }
}
