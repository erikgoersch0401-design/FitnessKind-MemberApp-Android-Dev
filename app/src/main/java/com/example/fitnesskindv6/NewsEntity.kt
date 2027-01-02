package com.example.fitnesskindv6

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "news")
data class NewsEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val title: String,
    val content: String,
    val imageUrl: String? = null,
    val startTime: Long = 0L,
    val endTime: Long = 0L,
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val cloudId: String = "",
    val bgColor: String = "#1A1A1A",
    val theme: String = "Gym",
    val language: String = ""
)