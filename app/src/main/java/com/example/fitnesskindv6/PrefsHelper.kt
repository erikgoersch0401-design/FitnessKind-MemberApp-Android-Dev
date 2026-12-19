package com.example.fitnesskindv6

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File

import com.google.gson.Gson

object PrefsHelper {
    private const val PREFS_NAME = "secret_shared_prefs"
    private const val KEY_BITME_PROFILE = "bitme_profile_v2_local"

    fun saveBitMeProfile(context: Context, profile: BitMeProfileData) {
        val json = Gson().toJson(profile)
        getEncryptedPrefs(context).edit().putString(KEY_BITME_PROFILE, json).apply()
    }

    fun loadBitMeProfile(context: Context): BitMeProfileData? {
        val json = getEncryptedPrefs(context).getString(KEY_BITME_PROFILE, null)
        return if (json != null) {
            try {
                Gson().fromJson(json, BitMeProfileData::class.java)
            } catch (e: Exception) {
                null
            }
        } else null
    }

    fun clearBitMeProfile(context: Context) {
        getEncryptedPrefs(context).edit().remove(KEY_BITME_PROFILE).apply()
    }

    fun getEncryptedPrefs(context: Context): SharedPreferences {
        return try {
            createEncryptedPrefs(context)
        } catch (e: Exception) {
            Log.e("PrefsHelper", "Failed to create EncryptedSharedPreferences, clearing and retrying", e)
            clearEncryptedPrefs(context)
            createEncryptedPrefs(context)
        }
    }

    fun clearAll(context: Context) {
        // Clear encrypted prefs
        getEncryptedPrefs(context).edit().clear().apply()
        // Clear standard user data prefs
        context.getSharedPreferences("user_data", Context.MODE_PRIVATE).edit().clear().apply()
        // Clear security prefs
        context.getSharedPreferences("security_prefs", Context.MODE_PRIVATE).edit().clear().apply()
        // Clear notification prefs
        context.getSharedPreferences("notification_prefs", Context.MODE_PRIVATE).edit().clear().apply()
    }

    /**
     * Clears session data but preserves biometric settings for faster re-login.
     */
    fun logout(context: Context) {
        val encPrefs = getEncryptedPrefs(context)
        val allEntries = encPrefs.all
        val editor = encPrefs.edit()

        for (entry in allEntries) {
            val key = entry.key
            // Behalte nur die Biometrie-Einstellungen
            if (!key.startsWith("use_biometric_")) {
                editor.remove(key)
            }
        }
        editor.apply()

        // Andere Prefs können komplett geleert werden
        context.getSharedPreferences("user_data", Context.MODE_PRIVATE).edit().clear().apply()
        context.getSharedPreferences("security_prefs", Context.MODE_PRIVATE).edit().clear().apply()
        context.getSharedPreferences("notification_prefs", Context.MODE_PRIVATE).edit().clear().apply()

        try {
            com.google.firebase.auth.FirebaseAuth.getInstance().signOut()
        } catch (_: Exception) {
        }
    }

    private fun createEncryptedPrefs(context: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()

        return EncryptedSharedPreferences.create(
            context,
            PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    private fun clearEncryptedPrefs(context: Context) {
        try {
            // Clear the shared preferences file
            val parentPath = context.filesDir.parent
            if (parentPath != null) {
                val sharedPrefsFile = File(parentPath, "shared_prefs/$PREFS_NAME.xml")
                if (sharedPrefsFile.exists()) {
                    sharedPrefsFile.delete()
                }
            }
            
            // Also try to clear from the context if possible, though delete file is more reliable for AEAD errors
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply()
        } catch (e: Exception) {
            Log.e("PrefsHelper", "Error clearing corrupted SharedPreferences", e)
        }
    }
}
