package com.example.fitnesskindv6

import androidx.room.*

@Entity(
    tableName = "direct_messages",
    indices = [Index(value = ["chatId"])]
)
data class DirectMessageEntity(
    @PrimaryKey val id: String, // Document ID from Firestore
    val chatId: String,
    val sender: String,
    val text: String,
    val timestamp: Long,
    val mediaUrls: String? = null // Stored as comma separated string
)

@Entity(
    tableName = "chat_sessions",
    indices = [Index(value = ["userId"])],
    foreignKeys = [ForeignKey(
        entity = User::class,
        parentColumns = arrayOf("id"),
        childColumns = arrayOf("userId"),
        onDelete = ForeignKey.CASCADE
    )]
)
data class ChatSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userId: Int,
    val title: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "chat_messages",
    indices = [Index(value = ["sessionId"])],
    foreignKeys = [ForeignKey(
        entity = ChatSessionEntity::class,
        parentColumns = arrayOf("id"),
        childColumns = arrayOf("sessionId"),
        onDelete = ForeignKey.CASCADE
    )]
)
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val text: String,
    val isUser: Boolean,
    val imageUris: String? = null,
    val options: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val audioUrl: String = "",
    val audioDurationMs: Long = 0L,
    val mediaMime: String = ""
)
