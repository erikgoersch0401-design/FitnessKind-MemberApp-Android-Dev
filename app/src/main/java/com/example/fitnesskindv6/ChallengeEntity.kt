package com.example.fitnesskindv6

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "challenges")
data class ChallengeEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val title: String,
    val description: String,
    val category: String = "Wettkampf",
    val date: String = "01.10.2024",
    val bannerImageUrl: String = "",
    val bannerColor: String = "#FF4444",
    val duration: String = "",
    val difficulty: String = "",
    val participants: Int = 0,
    val isSubscribed: Boolean = false,
    val detailsJson: String = "",
    val cloudId: String = "",
    val studio: String = "Alle Studios",
    val language: String = ""
)
