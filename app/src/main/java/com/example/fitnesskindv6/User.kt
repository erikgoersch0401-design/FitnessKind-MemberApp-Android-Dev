package com.example.fitnesskindv6

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "users",
    indices = [Index(value = ["uid"], unique = true)]
)
data class User(
    @PrimaryKey(autoGenerate = true) val id: Int = 0, // Zwingend Int für FK
    val uid: String = "",
    val save_username: String = "",
    val view_username: String = "",
    val bio: String? = null,
    val profileImageUri: String? = null,
    val tiktok: String = "",
    val xPlatform: String = "",
    val instagram: String = "",
    val isVerified: Boolean = false,
    val userLabel: String = "",
    val statusList: String = "", // Als JSON oder Komma-separierte Liste (Room unterstützt List<String> nicht direkt ohne TypeConverter)
    val rolesList: String = "",   // Als JSON oder Komma-separierte Liste
    val gender: String = "keine Angabe",
    val favoriteStudio: String = "",
    val isCurrent: Boolean = false,
    val isStayLoggedIn: Boolean = true,
    val isOnline: Boolean = false,
    val accountStatus: String = AccountStatus.PROSPECT,
    val isMember: Boolean = false,
    val isGuest: Boolean = false,
    val isAdmin: Boolean = false,
    val lastActive: Long = 0L,
    val lastUsernameChange: Long = 0L,
    val lastDisplayNameChange: Long = 0L,
    val account_since_date: Long = 0L,
    val referralCode: String = "",
    val referredBy: String? = null,
    val isVitalSynced: Boolean = false,
    val vitalSyncedApp: String? = null
)

val User.username: String get() = save_username
val User.effectiveAccountStatus: String get() = AccountStatus.normalize(accountStatus)
val User.isMemberAccount: Boolean get() = AccountStatus.isMember(accountStatus)
val User.isGuestAccount: Boolean get() = AccountStatus.isGuest(accountStatus)
val User.isProspectAccount: Boolean get() = AccountStatus.isProspect(accountStatus)
