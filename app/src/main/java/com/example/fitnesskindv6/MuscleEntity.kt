package com.example.fitnesskindv6

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "muscles") // Dieser Name muss mit dem DAO übereinstimmen
data class MuscleEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val category: String, // z.B. "Beine", "Oberkörper"
    val exercises: String // Kommagetrennte Liste von Übungen, z.B. "Kniebeugen, Ausfallschritte"
)