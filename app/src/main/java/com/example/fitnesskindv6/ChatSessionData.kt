package com.example.fitnesskindv6

data class ChatSessionData(
    val id: Long = 0,
    val title: String,
    val messages: List<ChatMessage>,
    val createdAt: Long = System.currentTimeMillis()
)
