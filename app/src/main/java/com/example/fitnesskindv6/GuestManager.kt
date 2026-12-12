package com.example.fitnesskindv6

import android.content.Context
import android.provider.Settings
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

object GuestManager {
    private const val PREFS_NAME = "guest_prefs"
    private const val KEY_GUEST_ID = "guest_id"

    suspend fun getOrCreateIdentifier(context: Context): String {
        val db = AppDatabase.getDatabase(context)
        val currentUser = db.userDao().getCurrentUser()
        
        // Use real UID only for authenticated Members
        if (currentUser != null && !currentUser.isGuest) {
            return currentUser.uid
        }

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        var guestId = prefs.getString(KEY_GUEST_ID, null)

        if (guestId == null) {
            // Verknüpfung mit Gerät: Android ID nutzen oder UUID generieren
            val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            guestId = "guest_$androidId"
            
            prefs.edit().putString(KEY_GUEST_ID, guestId).apply()
            
            // Hier würde der Upload in die Online-Datenbank erfolgen
            uploadGuestIdToCloud(guestId)
        }

        return guestId
    }

    private suspend fun uploadGuestIdToCloud(guestId: String) {
        withContext(Dispatchers.IO) {
            // Platzhalter für Online-Datenbank Upload
            println("Uploading guest ID to cloud: $guestId")
        }
    }
}
