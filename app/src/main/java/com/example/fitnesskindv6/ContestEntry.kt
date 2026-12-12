package com.example.fitnesskindv6

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "contest_entries")
data class ContestEntry(
    @PrimaryKey(autoGenerate = true) var id: Int = 0,
    var name: String = "",
    var email: String = "",
    var phone: String = "",
    var luckyNumber: Int = 0,
    var winningNumber: Int = 0,
    var prizeName: String = "",
    var identifier: String = "", // Guest ID or User ID
    var prizeCategory: String = "", // Category for "one prize per category" rule
    var timestamp: Long = System.currentTimeMillis(),
    var isWinner: Boolean = true,
    var whatsappConsent: Boolean = false,
    var smsConsent: Boolean = false,
    var isV2: Boolean = false
)
