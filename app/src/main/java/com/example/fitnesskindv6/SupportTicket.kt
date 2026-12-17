package com.example.fitnesskindv6

import android.graphics.Color
import com.google.firebase.firestore.DocumentSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

data class SupportTicket(
    val ticketId: String = "",
    val ticketNumber: String = "",
    val customerUid: String = "",
    val customerName: String = "",
    val customerUsername: String = "",
    val customerAvatar: String = "default",
    val chatId: String = "",
    val status: String = STATUS_OPEN,
    val assignedTo: String = "",
    val subject: String = "",
    val lastMessageText: String = "",
    val lastMessageSender: String = "",
    val lastMessageSenderUid: String = "",
    val lastMessageTimestamp: Long = 0L,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val closedAt: Long = 0L,
    val closedBy: String = "",
    val messageCount: Int = 0,
    val unreadByAdmin: Int = 0,
    val unreadByCustomer: Int = 0,
    val channel: String = "app_chat",
    val lastActivityAt: Long = 0L,
    val autoClosed: Boolean = false,
    val closedReason: String = "",
    val emailCopyEnabled: Boolean = false,
    val customerEmail: String = "",
    val isLegacyHistory: Boolean = false
) {
    val isClosed: Boolean
        get() = status.equals(STATUS_CLOSED, ignoreCase = true)

    fun statusLabel(): String = statusLabelFor(status)

    fun statusBadgeColor(): Int = statusColorFor(status)

    fun activityReferenceTimestamp(): Long {
        if (lastActivityAt > 0L) return lastActivityAt
        if (lastMessageTimestamp > 0L && !lastMessageSenderUid.equals("system", ignoreCase = true)) {
            return lastMessageTimestamp
        }
        return when {
            createdAt > 0L -> createdAt
            updatedAt > 0L -> updatedAt
            else -> 0L
        }
    }

    fun expiresAtMs(): Long {
        val base = activityReferenceTimestamp()
        return if (base > 0L) base + AUTO_CLOSE_INACTIVITY_MS else 0L
    }

    fun remainingMs(nowMs: Long = System.currentTimeMillis()): Long {
        if (isClosed || isLegacyHistory) return 0L
        val exp = expiresAtMs()
        return if (exp <= 0L) AUTO_CLOSE_INACTIVITY_MS else (exp - nowMs).coerceAtLeast(0L)
    }

    fun remainingSeconds(nowMs: Long = System.currentTimeMillis()): Int {
        if (isClosed || isLegacyHistory) return 0
        val rem = remainingMs(nowMs)
        if (rem <= 0L) return 0
        return ((rem + 999L) / 1000L).toInt().coerceIn(0, AUTO_CLOSE_SECONDS)
    }

    fun isExpiredByInactivity(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (isClosed || isLegacyHistory) return false
        val exp = expiresAtMs()
        return exp > 0L && nowMs >= exp
    }

    companion object {
        const val COLLECTION = "support_tickets"
        const val LEGACY_HISTORY_ID = "__legacy_history__"

        const val AUTO_CLOSE_INACTIVITY_MS = 48L * 60L * 60L * 1000L
        const val AUTO_CLOSE_SECONDS = 172_800
        const val AUTO_CLOSE_REASON = "auto_inactivity_48h"
        const val AUTO_CLOSE_ACTOR = "Auto-Schließung (48 Std. Inaktivität)"

        const val STATUS_OPEN = "offen"
        const val STATUS_IN_PROGRESS = "bearbeitung"
        const val STATUS_ANSWERED = "beantwortet"
        const val STATUS_CLOSED = "erledigt"

        fun normalizeStatus(raw: String?): String {
            val s = (raw ?: "").trim().lowercase(Locale.ROOT)
            return when (s) {
                "offen", "open", "neu", "new" -> STATUS_OPEN
                "bearbeitung", "in_bearbeitung", "in_progress", "progress" -> STATUS_IN_PROGRESS
                "beantwortet", "answered", "replied" -> STATUS_ANSWERED
                "erledigt", "geschlossen", "closed", "abgeschlossen", "done" -> STATUS_CLOSED
                else -> STATUS_OPEN
            }
        }

        fun statusLabelFor(status: String?): String = when (normalizeStatus(status)) {
            STATUS_OPEN -> "Offen"
            STATUS_IN_PROGRESS -> "In Bearbeitung"
            STATUS_ANSWERED -> "Beantwortet"
            STATUS_CLOSED -> "Erledigt"
            else -> "Offen"
        }

        fun statusColorFor(status: String?): Int = when (normalizeStatus(status)) {
            STATUS_OPEN -> Color.parseColor("#DC2626")
            STATUS_IN_PROGRESS -> Color.parseColor("#D97706")
            STATUS_ANSWERED -> Color.parseColor("#2563EB")
            STATUS_CLOSED -> Color.parseColor("#16A34A")
            else -> Color.parseColor("#DC2626")
        }

        fun formatRemainingCountdown(remainingMs: Long): String {
            if (remainingMs <= 0L) return "0 Std. 00 Min. 00 Sek."
            val totalSec = (remainingMs + 999L) / 1000L
            val hours = totalSec / 3600L
            val mins = (totalSec % 3600L) / 60L
            val secs = totalSec % 60L
            return String.format(Locale.GERMANY, "%d Std. %02d Min. %02d Sek.", hours, mins, secs)
        }

        fun formatExpiresAtFull(expiresAtMs: Long): String {
            if (expiresAtMs <= 0L) return "—"
            return SimpleDateFormat("dd.MM.yyyy 'um' HH:mm:ss 'Uhr'", Locale.GERMANY).format(Date(expiresAtMs))
        }

        fun formatExpiresAtCompact(expiresAtMs: Long): String {
            if (expiresAtMs <= 0L) return "—"
            return SimpleDateFormat("dd.MM., HH:mm 'Uhr'", Locale.GERMANY).format(Date(expiresAtMs))
        }

        fun generateTicketId(nowMs: Long = System.currentTimeMillis()): String {
            val rnd = Random.nextInt(1000, 9999)
            return "tk_${nowMs}_$rnd"
        }

        fun generateTicketNumber(nowMs: Long = System.currentTimeMillis()): String {
            val df = SimpleDateFormat("yyMMdd", Locale.GERMANY)
            val rnd = Random.nextInt(1000, 9999)
            return "TK-${df.format(Date(nowMs))}-$rnd"
        }

        fun fromDocument(doc: DocumentSnapshot): SupportTicket? {
            if (!doc.exists()) return null
            val d = doc.data ?: return null
            return SupportTicket(
                ticketId = doc.id,
                ticketNumber = d["ticketNumber"]?.toString()?.ifBlank { "TK-${doc.id.takeLast(6).uppercase(Locale.ROOT)}" }
                    ?: "TK-${doc.id.takeLast(6).uppercase(Locale.ROOT)}",
                customerUid = d["customerUid"]?.toString() ?: "",
                customerName = d["customerName"]?.toString() ?: "",
                customerUsername = d["customerUsername"]?.toString() ?: "",
                customerAvatar = d["customerAvatar"]?.toString() ?: "default",
                chatId = d["chatId"]?.toString() ?: "",
                status = normalizeStatus(d["status"]?.toString()),
                assignedTo = d["assignedTo"]?.toString() ?: "",
                subject = d["subject"]?.toString() ?: "",
                lastMessageText = d["lastMessageText"]?.toString() ?: "",
                lastMessageSender = d["lastMessageSender"]?.toString() ?: "",
                lastMessageSenderUid = d["lastMessageSenderUid"]?.toString() ?: "",
                lastMessageTimestamp = (d["lastMessageTimestamp"] as? Number)?.toLong() ?: 0L,
                createdAt = (d["createdAt"] as? Number)?.toLong() ?: 0L,
                updatedAt = (d["updatedAt"] as? Number)?.toLong() ?: 0L,
                closedAt = (d["closedAt"] as? Number)?.toLong() ?: 0L,
                closedBy = d["closedBy"]?.toString() ?: "",
                messageCount = (d["messageCount"] as? Number)?.toInt() ?: 0,
                unreadByAdmin = (d["unreadByAdmin"] as? Number)?.toInt() ?: 0,
                unreadByCustomer = (d["unreadByCustomer"] as? Number)?.toInt() ?: 0,
                channel = d["channel"]?.toString() ?: "app_chat",
                lastActivityAt = (d["lastActivityAt"] as? Number)?.toLong() ?: 0L,
                autoClosed = (d["autoClosed"] as? Boolean) ?: false,
                closedReason = d["closedReason"]?.toString() ?: "",
                emailCopyEnabled = (d["emailCopyEnabled"] as? Boolean) ?: false,
                customerEmail = d["customerEmail"]?.toString() ?: ""
            )
        }
    }
}
