package com.example.fitnesskindv6

import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey

@Entity(tableName = "studios")
data class StudioEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val address: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val isFavorite: Boolean = false,
    val phone: String = "",
    val reviewUrl: String = "",
    val googleMapsUrl: String = "",
    val occupancy: String = "gut besucht",
    val openingHours: String = "",
    val bannerImageUrl: String = ""
)

