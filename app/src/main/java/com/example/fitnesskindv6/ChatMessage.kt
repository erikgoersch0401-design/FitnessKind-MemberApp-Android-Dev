package com.example.fitnesskindv6

import android.net.Uri

data class ChatMessage(
    val text: String = "",
    var isUser: Boolean = false,
    val imageUris: List<Uri> = emptyList(),
    val options: List<String> = emptyList(),
    var id: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val status: Int = 0, // 0 = gesendet, 1 = zugestellt, 2 = gelesen
    val sender: String = "",
    val senderUid: String = "",
    val mediaUrls: List<String> = emptyList(),
    val audioUrl: String = "",
    val audioDurationMs: Long = 0L,
    val readBy: List<String> = emptyList(),
    val reactions: Map<String, String> = emptyMap(),
    val mediaOverlayJson: String = "",
    val mediaMime: String = "",
    val isHd: Boolean = false,
    val replyToId: String = "",
    val replyToSender: String = "",
    val replyToText: String = "",
    val isStarred: Boolean = false,
    val starredBy: List<String> = emptyList(),
    val isSystemMessage: Boolean = false,
    val staffName: String = "",
    val staffLastName: String = "",
    // Lokale Upload-Felder (nicht in Firestore gespeichert)
    @field:com.google.firebase.firestore.Exclude @get:com.google.firebase.firestore.Exclude
    var isUploading: Boolean = false,
    @field:com.google.firebase.firestore.Exclude @get:com.google.firebase.firestore.Exclude
    var uploadProgress: Int = 0,
    @field:com.google.firebase.firestore.Exclude @get:com.google.firebase.firestore.Exclude
    var uploadBytesTransferred: Long = 0L,
    @field:com.google.firebase.firestore.Exclude @get:com.google.firebase.firestore.Exclude
    var uploadTotalBytes: Long = 0L,
    @field:com.google.firebase.firestore.Exclude @get:com.google.firebase.firestore.Exclude
    var localMediaUri: String = "",
    @field:com.google.firebase.firestore.Exclude @get:com.google.firebase.firestore.Exclude
    var localTempId: String = ""
) {
    fun isNewDay(previousMessage: ChatMessage?): Boolean {
        if (previousMessage == null) return true

        val currentCal = java.util.Calendar.getInstance().apply { timeInMillis = timestamp }
        val prevCal = java.util.Calendar.getInstance().apply { timeInMillis = previousMessage.timestamp }

        return currentCal.get(java.util.Calendar.YEAR) != prevCal.get(java.util.Calendar.YEAR) ||
                currentCal.get(java.util.Calendar.DAY_OF_YEAR) != prevCal.get(java.util.Calendar.DAY_OF_YEAR)
    }
}
