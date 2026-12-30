package com.example.fitnesskindv6

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Vordergrund-Benachrichtigung (ohne ACCESS_BACKGROUND_LOCATION fuer Store-Konformitaet):
 * Prueft bei ausgeloggten Nutzern, Gaesten oder Interessenten mit erteilter Standort-Erlaubnis,
 * ob sich die Person in einer Stadt / im 10-km-Umkreis eines FitnessKind-Studios befindet.
 * Max. 1 Benachrichtigung pro Stadt innerhalb von 24 Stunden.
 */
object StudioCityProximityNotifier {

    private const val CHANNEL_ID = "fitnesskind_studio_nearby"
    private const val PREFS_NAME = "studio_city_proximity_prefs"
    private const val COOLDOWN_MS = 24L * 60L * 60L * 1000L
    private const val CITY_RADIUS_METERS = 10_000f

    suspend fun checkAndNotifyIfNearStudio(context: Context) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext

        // Nur fuer ausgeloggte Nutzer, Gaeste oder Interessenten (keine aktiven Mitglieder)
        val user = try {
            AppDatabase.getDatabase(appCtx).userDao().getCurrentUser()
        } catch (_: Exception) {
            null
        }
        if (user != null && user.isMember && !user.isGuest) return@withContext

        if (!hasLocationPermission(appCtx)) return@withContext
        if (!hasNotificationPermission(appCtx)) return@withContext

        val userLoc = getCurrentLocationSafe(appCtx) ?: return@withContext
        val geocoder = try {
            Geocoder(appCtx, Locale.getDefault())
        } catch (_: Exception) {
            null
        }

        val userCity = try {
            @Suppress("DEPRECATION")
            geocoder?.getFromLocation(userLoc.latitude, userLoc.longitude, 1)
                ?.firstOrNull()?.locality?.trim()?.lowercase(Locale.GERMAN).orEmpty()
        } catch (_: Exception) {
            ""
        }

        val snapshot = try {
            FirebaseFirestore.getInstance().collection("studios").get().await()
        } catch (_: Exception) {
            return@withContext
        }

        val distResult = FloatArray(1)
        var matchedStudioName: String? = null
        var matchedCity: String? = null

        for (doc in snapshot.documents) {
            val studioName = doc.getString("name")?.trim().orEmpty()
                .ifBlank { doc.getString("studioName")?.trim().orEmpty() }
                .ifBlank { doc.id }
            val studioCity = doc.getString("city")?.trim().orEmpty()
            val address = doc.getString("address")?.trim().orEmpty()

            var lat = (doc.get("lat") as? Number)?.toDouble()
                ?: (doc.get("latitude") as? Number)?.toDouble()
            var lng = (doc.get("lng") as? Number)?.toDouble()
                ?: (doc.get("longitude") as? Number)?.toDouble()

            if ((lat == null || lng == null) && address.isNotBlank() && geocoder != null) {
                try {
                    @Suppress("DEPRECATION")
                    val first = geocoder.getFromLocationName(address, 1)?.firstOrNull()
                    if (first != null) {
                        lat = first.latitude
                        lng = first.longitude
                    }
                } catch (_: Exception) {
                }
            }

            val cityMatch = userCity.isNotBlank() && (
                studioCity.lowercase(Locale.GERMAN) == userCity ||
                    address.lowercase(Locale.GERMAN).contains(userCity)
                )

            val radiusMatch = if (lat != null && lng != null) {
                Location.distanceBetween(userLoc.latitude, userLoc.longitude, lat, lng, distResult)
                distResult[0] <= CITY_RADIUS_METERS
            } else {
                false
            }

            if (cityMatch || radiusMatch) {
                matchedStudioName = studioName
                matchedCity = studioCity.ifBlank {
                    if (userCity.isNotBlank()) userCity.replaceFirstChar { it.titlecase(Locale.GERMAN) }
                    else "deiner Nähe"
                }
                break
            }
        }

        if (matchedStudioName == null || matchedCity == null) return@withContext

        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val cooldownKey = "notified_${matchedCity.lowercase(Locale.GERMAN)}"
        val lastSent = prefs.getLong(cooldownKey, 0L)
        val now = System.currentTimeMillis()
        if (lastSent > 0L && (now - lastSent) < COOLDOWN_MS) return@withContext

        prefs.edit().putLong(cooldownKey, now).apply()
        sendNotification(appCtx, matchedStudioName, matchedCity)
    }

    private fun hasLocationPermission(ctx: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private fun hasNotificationPermission(ctx: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun getCurrentLocationSafe(ctx: Context): Location? {
        val fused = LocationServices.getFusedLocationProviderClient(ctx)
        return try {
            fused.lastLocation.await()
                ?: fused.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null).await()
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    private fun sendNotification(ctx: Context, studioName: String, city: String) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Studios in deiner Nähe",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Informiert dich, wenn ein FitnessKind-Studio in deiner Stadt verfügbar ist."
            }
            nm.createNotificationChannel(channel)
        }

        val mapIntent = Intent(ctx, CommunityMapActivity::class.java).apply {
            putExtra(CommunityMapActivity.EXTRA_MAP_MODE, CommunityMapActivity.MODE_STUDIOS)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            ctx,
            city.hashCode(),
            mapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_home)
            .setContentTitle("FitnessKind in $city")
            .setContentText("Studio $studioName ist in deiner Nähe. Tippe für die Karte & Navigation.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(ctx).notify(4200 + (city.hashCode() and 0xFF), notif)
    }
}
