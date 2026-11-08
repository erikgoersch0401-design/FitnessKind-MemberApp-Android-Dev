package com.example.fitnesskindv6

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "workout_logs")
data class WorkoutLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val planId: Long,
    val planName: String,
    val date: Long, // Timestamp
    val durationMinutes: Int,
    val totalVolume: Double = 0.0, // Total weight moved in kg
    val exercisesCompletedJson: String // JSON string of completed exercises and their stats
)
