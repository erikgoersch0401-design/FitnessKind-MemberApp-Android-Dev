package com.example.fitnesskindv6

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private val firestore = Firebase.firestore

    private fun setupAdminInitial() {
        lifecycleScope.launch {
            val db = AppDatabase.getDatabase(this@MainActivity)
            // Lösche alte Support-Einträge falls vorhanden (Beispielhaft)
            db.chatDao().deleteMessagesContaining("AlterSupportName") 
            
            val existingAdmin = db.userDao().getUserByUsername("FitnessKing Admin")
            if (existingAdmin == null) {
                val adminUser = User(
                    username = "FitnessKing Admin",
                    displayName = "FitnessKing Admin",
                    isMember = true,
                    isAdmin = true,
                    userLabel = "Admin",
                    isVerified = true
                )
                db.userDao().insertUser(adminUser)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setupAdminInitial()
        super.onCreate(savedInstanceState)

        val notificationType = intent.getStringExtra("NOTIFICATION_TYPE")
        // logic for redirection can go here if needed later

        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN
        supportActionBar?.hide()
        setContentView(R.layout.activity_main)

        lifecycleScope.launch {
            val db = AppDatabase.getDatabase(this@MainActivity)

            // Bereinigung alter Nachrichten (älter als 24 Stunden, falls nicht geschützt)
            val threshold = System.currentTimeMillis() - (24 * 60 * 60 * 1000)
            db.notificationDao().deleteOldNotifications(threshold)

            val sharedPref = getSharedPreferences("user_data", Context.MODE_PRIVATE)
            
            // 1. Wer war der letzte Nutzer laut SharedPreferences?
            val lastAppUsername = sharedPref.getString("username", null)
            
            // 2. Suche diesen Nutzer in der DB oder den aktuell markierten
            var currentUser = db.userDao().getCurrentUser()
            
            if (currentUser == null && lastAppUsername != null) {
                currentUser = db.userDao().getUserByUsername(lastAppUsername)
                currentUser?.let { db.userDao().setCurrentUser(it) }
            }

            // Status auf Online setzen
            currentUser?.let {
                db.userDao().updateOnlineStatus(it.id, true)
                firestore.collection("users").document(it.username)
                    .update("isOnline", true, "lastActive", System.currentTimeMillis())
                
                FcmHelper.updateToken(it.username)

                // TEST-BENACHRICHTIGUNG: Einmalig für "FitnessKind Admin" auslösen
                val testKey = "test_notif_admin_${it.username}"
                if (!sharedPref.getBoolean(testKey, false)) {
                    com.example.fitnesskindv6.ai.NotificationHelper.showFriendAcceptedNotification(
                        this@MainActivity, 
                        "FitnessKind Admin"
                    )
                    sharedPref.edit().putBoolean(testKey, true).apply()
                }
            }

            // 3. Soll der Login bestehen bleiben?
            // Priorität hat der verschlüsselte Pref-Key "stay_logged_in"
            val stayLoggedIn = PrefsHelper.getEncryptedPrefs(this@MainActivity).getBoolean("stay_logged_in", false)

            Handler(Looper.getMainLooper()).postDelayed({
                if (stayLoggedIn && currentUser != null) {
                    // WICHTIG: SharedPreferences vor dem Start synchronisieren
                    sharedPref.edit().apply {
                        putString("username", currentUser!!.username)
                        putString("display_name", currentUser!!.displayName)
                        apply()
                    }

                    val encPrefs = PrefsHelper.getEncryptedPrefs(this@MainActivity)
                    val useBiometric = encPrefs.getBoolean("use_biometric_${currentUser!!.username}", false)

                    if (useBiometric) {
                        // For now, if biometric is enabled, we still go to ProfileActivity but could trigger bio check there
                        // or redirect to LoginActivity if validation is needed.
                        // Given the plan to check "use_biometric" flag:
                        startActivity(Intent(this@MainActivity, ProfileActivity::class.java))
                    } else {
                        startActivity(Intent(this@MainActivity, ProfileActivity::class.java))
                    }
                } else {
                    startActivity(Intent(this@MainActivity, LoginActivity::class.java))
                }
                finish()
            }, 1000)

        }
    }

}
