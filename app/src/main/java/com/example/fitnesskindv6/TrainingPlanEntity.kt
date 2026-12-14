package com.example.fitnesskindv6

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "training_plans")
data class TrainingPlanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val category: String,
    val description: String = "",
    val creatorUid: String = "",
    val creatorName: String = "",
    val publishDate: String = "",
    val location: String = "",
    val exercisesJson: String,
    val musclesJson: String = "",
    val warmupMinutes: Int = 5,
    val cooldownMinutes: Int = 5,
    val restBasicSeconds: Int = 120,
    val restIsoSeconds: Int = 60,
    val restSeconds: Int = 60,
    val originalJson: String? = null,
    val isSubscribed: Boolean = false,
    val isCustom: Boolean = false,
    val metricsGoal: String = "",
    val averageSetDurationMs: Long = 0L,
    val autoAdvanceEnabled: Boolean = false,
    val isAutoAdvanceCalibrationActive: Boolean = false,
    val weekdaysJson: String = "[]",
    val cloudId: String = "",
    val isOfficial: Boolean = false
)
