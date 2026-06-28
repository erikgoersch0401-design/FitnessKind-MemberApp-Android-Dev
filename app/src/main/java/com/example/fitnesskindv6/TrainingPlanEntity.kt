package com.example.fitnesskindv6

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "training_plans")
data class TrainingPlanEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val category: String,
    val description: String = "",
    val creatorName: String = "",
    val publishDate: String = "",
    val exercisesJson: String,
    val musclesJson: String = "",
    val warmupMinutes: Int = 5,
    val cooldownMinutes: Int = 5,
    val restSeconds: Int = 45,
    val originalJson: String? = null,
    val isSubscribed: Boolean = false,
    val isCustom: Boolean = false
)