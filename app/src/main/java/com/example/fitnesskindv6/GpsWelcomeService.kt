package com.example.fitnesskindv6

import android.app.*
import android.content.Context
import android.content.Intent
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.util.Log
import java.util.Locale
import androidx.core.app.NotificationCompat
import com.example.fitnesskindv6.ai.NotificationHelper
import com.google.android.gms.location.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class GpsWelcomeService : Service() {

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var locationCallback: LocationCallback
    private val serviceScope = CoroutineScope(Dispatchers.IO)

    private var cachedStudios: List<StudioEntity> = emptyList()
    private var lastNotifiedStudio: String? = null
    private var lastNotificationTime: Long = 0

    companion object {
        private const val NOTIFICATION_ID = 888
        private const val CHANNEL_ID = "gps_service_channel"
        private const val GEOFENCE_RADIUS_METERS = 200f
        private const val NOTIFICATION_THROTTLE_MS = 3600000L // 1 hour buffer
    }

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        loadStudios()

        locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                locationResult.lastLocation?.let { location ->
                    checkProximityToStudios(location)
                }
            }
        }

        createNotificationChannel()
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("FitnessKind GPS")
            .setContentText("Suche nach Studios in der Nähe...")
            .setSmallIcon(R.drawable.ic_notifications)
            .build()

        startForeground(NOTIFICATION_ID, notification)
        startLocationUpdates()
    }

    private fun loadStudios() {
        serviceScope.launch {
            val db = AppDatabase.getDatabase(applicationContext)
            cachedStudios = db.studioDao().getAllStudios()
        }
    }

    private fun startLocationUpdates() {
        // High accuracy only when necessary, otherwise balanced to save battery
        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 60000)
            .setMinUpdateIntervalMillis(30000)
            .setWaitForAccurateLocation(false)
            .build()

        try {
            fusedLocationClient.requestLocationUpdates(
                locationRequest,
                locationCallback,
                Looper.getMainLooper()
            )
        } catch (unlikely: SecurityException) {
            Log.e("GpsWelcomeService", "Lost location permission. Could not request updates. $unlikely")
        }
    }

    private fun checkProximityToStudios(location: Location) {
        serviceScope.launch {
            val db = AppDatabase.getDatabase(applicationContext)
            val activeCheckIn = db.checkInDao().getActiveCheckIn()

            // Refresh studios if cache is empty
            if (cachedStudios.isEmpty()) {
                cachedStudios = db.studioDao().getAllStudios()
            }

            if (activeCheckIn != null) {
                // Check if user has left the gym
                val currentStudio = cachedStudios.find { it.name == activeCheckIn.studioName }
                if (currentStudio != null) {
                    val studioLocation = try {
                        Location("").apply {
                            val addr = android.location.Geocoder(applicationContext, Locale.getDefault())
                                .getFromLocationName(currentStudio.address, 1)
                            if (addr != null && addr.isNotEmpty()) {
                                latitude = addr[0].latitude
                                longitude = addr[0].longitude
                            } else {
                                latitude = currentStudio.latitude
                                longitude = currentStudio.longitude
                            }
                        }
                    } catch (e: Exception) {
                        Location("").apply {
                            latitude = currentStudio.latitude
                            longitude = currentStudio.longitude
                        }
                    }
                    
                    val distance = location.distanceTo(studioLocation)
                    
                    // Add buffer for check-out (250m) to avoid flickering
                    if (distance > GEOFENCE_RADIUS_METERS + 50) { 
                        val updated = activeCheckIn.copy(timestampOut = System.currentTimeMillis())
                        db.checkInDao().update(updated)
                        
                        // Reset notification state when leaving
                        lastNotifiedStudio = null
                        
                        val activeUserUid = db.userDao().getCurrentUser()?.uid ?: ""
                        NotificationHelper.showNotification(
                            applicationContext,
                            "Check-Out",
                            "Du hast ${activeCheckIn.studioName} verlassen. Workout beendet!",
                            type = "checkin",
                            userUid = activeUserUid
                        )
                    }
                }
            } else {
                // Check if user entered a gym
                for (studio in cachedStudios) {
                    val studioLocation = try {
                        Location("").apply {
                            val addr = android.location.Geocoder(applicationContext, java.util.Locale.getDefault())
                                .getFromLocationName(studio.address, 1)
                            if (addr != null && addr.isNotEmpty()) {
                                latitude = addr[0].latitude
                                longitude = addr[0].longitude
                            } else {
                                latitude = studio.latitude
                                longitude = studio.longitude
                            }
                        }
                    } catch (e: Exception) {
                        Location("").apply {
                            latitude = studio.latitude
                            longitude = studio.longitude
                        }
                    }

                    if (location.distanceTo(studioLocation) < GEOFENCE_RADIUS_METERS) {
                        // Prevent notification spam (once per hour or until they leave)
                        val currentTime = System.currentTimeMillis()
                        if (lastNotifiedStudio != studio.name || (currentTime - lastNotificationTime > NOTIFICATION_THROTTLE_MS)) {
                            val currentUser = db.userDao().getCurrentUser()
                            val nameToUse = currentUser?.view_username ?: "Athlet"
                            val uidToUse = currentUser?.uid ?: ""
                            
                            NotificationHelper.showCheckInNotification(
                                applicationContext, 
                                studio.name, 
                                nameToUse,
                                uidToUse
                            )
                            lastNotifiedStudio = studio.name
                            lastNotificationTime = currentTime
                        }
                        break
                    }
                }
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                "GPS Background Service",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(serviceChannel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        fusedLocationClient.removeLocationUpdates(locationCallback)
    }
}
