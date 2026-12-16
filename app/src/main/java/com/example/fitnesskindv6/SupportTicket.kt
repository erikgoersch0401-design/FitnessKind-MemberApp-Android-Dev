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
    val isLegacyHistory: Boolean = false
) {
    val isClosed: Boolean
        get() = status.equals(STATUS_CLOSED, ignoreCase = true)

    fun statusLabel(): String = statusLabelFor(status)

    fun statusBadgeColor(): Int = statusColorFor(status)

    companion object {
        const val COLLECTION = "support_tickets"
        const val LEGACY_HISTORY_ID = "__legacy_history__"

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
                channel = d["channel"]?.toString() ?: "app_chat"
            )
        }
    }
}
