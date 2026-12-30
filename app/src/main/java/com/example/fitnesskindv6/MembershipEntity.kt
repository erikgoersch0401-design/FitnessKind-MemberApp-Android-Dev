package com.example.fitnesskindv6

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "memberships")
data class MembershipEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val price: Double, // Monatlicher Preis
    val starterPackagePrice: Double = 0.0,
    val discountedMonthsCount: Int = 0,
    val discountedPrice: Double = 0.0,
    val isDiscountAtStart: Boolean = true, // true: 1. bis X. Monat, false: ab X. Monat
    val minDuration: Int, // 1-24
    val services: String, // String mit Bullets oder JSON
    val validFrom: String, // tt.mm.jjjj
    val validUntil: String? = null, // tt.mm.jjjj oder null für Unbegrenzt
    val promotionName: String? = null,
    val orderIndex: Int = 0,
    val isActive: Boolean = true,
    val cloudId: String = "",
    val baseContractName: String? = null,
    val category: String = "Mitglieder",
    val scope: String = "global", // "global" (alle Studios) oder "studio" (nur ein Studio)
    val studioId: String = ""
)
