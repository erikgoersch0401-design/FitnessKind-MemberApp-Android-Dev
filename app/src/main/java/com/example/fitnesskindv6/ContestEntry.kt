package com.example.fitnesskindv6

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "contest_entries")
data class ContestEntry(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val email: String,
    val phone: String,
    val luckyNumber: Int,
    val winningNumber: Int,
    val prizeName: String,
    val identifier: String, // Guest ID or User ID
    val prizeCategory: String, // Category for "one prize per category" rule
    val timestamp: Long = System.currentTimeMillis(),
    val isWinner: Boolean = true,
    val whatsappConsent: Boolean = false,
    val smsConsent: Boolean = false
)
