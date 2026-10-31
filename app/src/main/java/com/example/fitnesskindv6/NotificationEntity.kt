package com.example.fitnesskindv6

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "notifications")
data class NotificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val userUid: String = "", // UID of the user this notification belongs to
    val title: String,
    val message: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isRead: Boolean = false,
    val isProtected: Boolean = false, // If true, do not delete automatically
    val type: String = "INFO" // INFO, SUCCESS, WARNING, ERROR
)
