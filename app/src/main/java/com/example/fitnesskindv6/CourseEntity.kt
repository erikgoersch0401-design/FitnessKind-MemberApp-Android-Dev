package com.example.fitnesskindv6

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "courses")
data class CourseEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val title: String,
    val instructor: String,
    val date: String = "01.10.2024",
    val time: String,
    val duration: String,
    val description: String,
    val bannerImageUrl: String = "",
    val bannerColor: String = "#4444FF",
    val participants: Int = 0,
    val maxParticipants: Int = 20,
    val isSubscribed: Boolean = false,
    val detailsJson: String = "",
    val cloudId: String = "",
    val studio: String = "Alle Studios",
    val language: String = ""
)
