package com.example.fitnesskindv6

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "muscles") // Dieser Name muss mit dem DAO übereinstimmen
data class MuscleEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val category: String, // e.g. "Beine", "Matrix G3"
    val exercises: String, // Comma-separated list of names
    val exerciseConfigsJson: String? = null, // JSON mapping for machine settings range per exercise
    val studioName: String? = null // Verknüpfung zu einem spezifischen Studio
)