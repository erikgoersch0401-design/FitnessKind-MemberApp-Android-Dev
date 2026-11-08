package com.example.fitnesskindv6

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "training_calendar")
data class CalendarEntity(
    @PrimaryKey val dateString: String, // Format: yyyy-MM-dd
    val planId: Long,
    val planName: String,
    val isWeekly: Boolean = false
)
