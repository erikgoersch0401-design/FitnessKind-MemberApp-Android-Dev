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
    val readBy: List<String> = emptyList()
) {
    fun isNewDay(previousMessage: ChatMessage?): Boolean {
        if (previousMessage == null) return true
        
        val currentCal = java.util.Calendar.getInstance().apply { timeInMillis = timestamp }
        val prevCal = java.util.Calendar.getInstance().apply { timeInMillis = previousMessage.timestamp }
        
        return currentCal.get(java.util.Calendar.YEAR) != prevCal.get(java.util.Calendar.YEAR) ||
                currentCal.get(java.util.Calendar.DAY_OF_YEAR) != prevCal.get(java.util.Calendar.DAY_OF_YEAR)
    }
}