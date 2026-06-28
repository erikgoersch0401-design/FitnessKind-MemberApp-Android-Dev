package com.example.fitnesskindv6

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "users")
data class User(
    @PrimaryKey(autoGenerate = true) val id: Int = 0, // Zwingend Int für FK
    val username: String,
    val displayName: String,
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
    val isMember: Boolean = false,
    val isGuest: Boolean = false,
    val isAdmin: Boolean = false,
    val lastActive: Long = 0L,
    val lastUsernameChange: Long = 0L,
    val lastDisplayNameChange: Long = 0L
)