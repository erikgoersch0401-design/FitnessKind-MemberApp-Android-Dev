package com.example.fitnesskindv6

import com.google.firebase.firestore.IgnoreExtraProperties
import java.io.Serializable

@IgnoreExtraProperties
data class UserProfile(
    val uid: String = "", // Eindeutige ID (sequenzielle Nummer)
    val save_username: String = "", // Normalisiert: kleingeschrieben, ohne Leerzeichen
    val view_username: String = "", // Sichtbarer Name (aus Vor-/Nachname)
    val firstName: String = "",
    val lastName: String = "",
    val birthDate: String = "",
    val isMinor: Boolean = false,
    val guardianFirstName: String = "",
    val guardianLastName: String = "",
    val guardianGender: String = "keine Angabe",
    val age: Int = 0,
    val height: Int = 0,
    val weight: Double = 0.0,
    val profilePicUrl: String = "default",
    val photoUpdatedAt: Long = 0L,
    val updatedAt: Long = 0L,
    val isServiceAccount: Boolean = false,
    val categories: List<String> = emptyList(),
    val bio: String = "",
    val tiktok: String = "",
    val instagram: String = "",
    val xPlatform: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val isDiscoverable: Boolean = true,
    val lastGymVisit: Long = 0L,
    val trainingPlanToday: String = "Kein Plan",
    val gymVisitsThisWeek: Int = 0,
    val studios: List<String> = emptyList(),
    val favoriteStudio: String = "",
    val currentStudio: String = "",
    val isVerified: Boolean = false,
    val userLabel: String = "",
    val statusList: List<String> = emptyList(),
    val rolesList: List<String> = emptyList(),
    val gender: String = "keine Angabe",

    // Membership data
    val city: String = "",
    val zipCode: String = "",
    val street: String = "",
    val houseNumber: String = "",
    val email: String = "",
    val phoneMobile: String = "",
    val phoneLandline: String = "",
    val accountHolder: String = "",
    val iban: String = "",
    val bic: String = "",
    val accountStatus: String = AccountStatus.PROSPECT,
    val accountStatusUpdatedAt: Long = 0L,
    val accountStatusUpdatedBy: String = "",
    val isMember: Boolean = false,
    val isGuest: Boolean = false,
    val isAdmin: Boolean = false,
    val membershipTier: String = "",
    val membershipPrice: Double = 0.0,
    val starterPackagePrice: Double = 0.0,
    val discountedMonthsCount: Int = 0,
    val discountedPrice: Double = 0.0,
    val isDiscountAtStart: Boolean = true,
    val contractAcceptedAt: Long = 0L,
    val membershipServices: String = "",
    val membershipDates: Map<String, Any> = emptyMap(),

    // NEU: Mindestlaufzeit in Monaten (wird über etDuration im Admin-Panel gesetzt)
    val contractDurationMonths: Int? = null,

    // NEW: Additional fields for Admin Web Tool
    val openPayments: Double = 0.0,
    val lastCheckIn: Long = 0L,

    // AI Context
    val aiMemory: String = "",

    // GPS & Map visibility
    val latitude: Double? = null,
    val longitude: Double? = null,
    val showOnMap: Boolean = false,

    // Status settings
    val isOnline: Boolean = false,
    val showStatus: Boolean = false,
    val isTyping: String? = null, // Holds the username of who they are typing to or null

    // QR Check-In & Backup-Chip (Stammdaten / Zugangskontrolle)
    val checkInQrCode: String = "",
    val checkInQrUpdatedAt: Long = 0L,
    val internalPhotoUrl: String = "",
    val chipUid: String = "",
    val chipType: String = "card",
    val chipStatus: String = "none",
    val isBlocked: Boolean = false,

    // BitMe Cloud Avatar (getrennt von profilePicUrl, Foto bleibt unveraendert)
    val bitMeProfile: Map<String, Any>? = null,
    val bitMeImageUrl: String = "",
    val bitMeImagePath: String = "",
    val useBitMeAvatar: Boolean = false,
    val bitMeUpdatedAt: Long = 0L,
    val profileDisplayMode: String = "",
    val profileDisplayModeUpdatedAt: Long = 0L,
    val fcmToken: String? = null,

    // Authentication (encrypted or hashed in production, but following user plan)
    val password: String = "",

    // New Fields
    val account_since_date: Long = System.currentTimeMillis(),

    // --- NEUE CLOUD-DATEN FELDER ---

    // Training & CrownBot
    val savedTrainingPlans: List<String> = emptyList(),
    val ownTrainingPlans: List<String> = emptyList(),
    val subscribedTrainingPlans: List<String> = emptyList(),
    val crownBotSessionsTotal: Int = 0,
    val crownBotSessionsCurrent: Int = 0,
    val crownBotSessionsDeleted: Int = 0,

    // Check-In / Check-Out
    val checkInsTotal: Int = 0,
    val checkOutsTotal: Int = 0,
    val lastCheckOut: Long = 0L,

    // Profil & Social
    val profileName: String = "",
    val friendCount: Int = 0,
    val friendRequestsReceivedCount: Int = 0,
    val friendRequestsPendingCount: Int = 0,
    val friendRequestsRejectedCount: Int = 0,
    val referralCode: String = "",
    val referredBy: String? = null,

    // --- WEBTOOL FK FELDER ---
    val startDate: String = "",
    val earliestTermination: String = "",
    val termReason: String = "",
    val webtoolBookings: List<Map<String, Any>> = emptyList(),
    val webtoolPayments: List<Map<String, Any>> = emptyList()
) : Serializable

val UserProfile.username: String get() = save_username
val UserProfile.effectiveAccountStatus: String get() = AccountStatus.normalize(accountStatus)
val UserProfile.isMemberAccount: Boolean get() = AccountStatus.isMember(accountStatus)
val UserProfile.isGuestAccount: Boolean get() = AccountStatus.isGuest(accountStatus)
val UserProfile.isProspectAccount: Boolean get() = AccountStatus.isProspect(accountStatus)

