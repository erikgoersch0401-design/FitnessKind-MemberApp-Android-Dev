package com.example.fitnesskindv6

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.ImageView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.toColorInt
import androidx.lifecycle.lifecycleScope
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.toObject
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class MainActivity : AppCompatActivity() {

    private val firestore = Firebase.firestore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val notificationType = intent.getStringExtra("NOTIFICATION_TYPE")
        val targetUsername = intent.getStringExtra("TARGET_USERNAME")

        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN
        supportActionBar?.hide()
        setContentView(R.layout.activity_main)

        // Echtzeit-Cloud-Sync & gecachten Neustart-Effekt (Foto/GIF-Banner) sofort starten
        CloudContentSyncManager.startRealtimeSync(this)
        val ivStartupBanner = findViewById<ImageView>(R.id.ivStartupBanner)
        ivStartupBanner.alpha = 0f
        ivStartupBanner.animate().alpha(1f).setDuration(300L).start()

        val startupRoot = findViewById<View>(R.id.startupRoot)

        lifecycleScope.launch {
            CloudContentSyncManager.dashboardConfig.collectLatest { config ->
                if (config.startupBannerActive && config.startupBannerUrl.isNotBlank()) {
                    ivStartupBanner.visibility = View.VISIBLE

                    val isFill = config.startupBannerFit.equals("fill", ignoreCase = true) || config.startupBannerFit.equals("crop", ignoreCase = true)
                    ivStartupBanner.scaleType = if (isFill) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER

                    val bgHex = config.startupBannerBgColor.ifBlank { "#000000" }
                    runCatching {
                        startupRoot.setBackgroundColor(bgHex.toColorInt())
                    }.onFailure {
                        startupRoot.setBackgroundColor(android.graphics.Color.BLACK)
                    }

                    CloudMediaLoader.loadBanner(
                        imageView = ivStartupBanner,
                        rawUrl = config.startupBannerUrl,
                        centerCrop = isFill,
                        isStartupBanner = true
                    )
                } else {
                    ivStartupBanner.setImageDrawable(null)
                }
            }
        }

        lifecycleScope.launch {
            val db = AppDatabase.getDatabase(this@MainActivity)

            val sharedPref = getSharedPreferences("user_data", Context.MODE_PRIVATE)
            
            // 1. Wer war der letzte Nutzer laut SharedPreferences?
            val lastAppUid = sharedPref.getString("uid", null)
            val lastAppSaveUsername = sharedPref.getString("save_username", null)
            
            // 2. Suche diesen Nutzer in der DB oder den aktuell markierten
            var currentUser = db.userDao().getCurrentUser()
            
            if (currentUser == null) {
                if (lastAppUid != null) {
                    currentUser = db.userDao().getUserByUid(lastAppUid)
                } else if (lastAppSaveUsername != null) {
                    currentUser = db.userDao().getUserByUsername(lastAppSaveUsername)
                }
                
                if (currentUser != null) {
                    db.userDao().setCurrentUser(currentUser!!)
                }
            }

            // Cloud Sync & Status Update (Gäste haben kein Cloud-Dokument; Offline-Fallback behält lokalen accountStatus)
            if (currentUser != null && !currentUser!!.isGuestAccount && currentUser!!.uid.isNotBlank()) {
                val user = currentUser!!
                try {
                    val userDoc = firestore.collection("users").document(user.uid).get().await()
                    if (userDoc.exists()) {
                        val remoteProfile = userDoc.toObject<UserProfile>()
                        if (remoteProfile != null) {
                            val cloudAccountStatus = AccountStatus.fromFirestoreDocument(userDoc)
                            // Sync local DB with Cloud Truth (Status ausschließlich aus accountStatus)
                            val syncedUser = user.copy(
                                save_username = remoteProfile.save_username,
                                view_username = remoteProfile.view_username,
                                profileImageUri = remoteProfile.profilePicUrl,
                                accountStatus = cloudAccountStatus,
                                isMember = cloudAccountStatus == AccountStatus.MEMBER,
                                isGuest = cloudAccountStatus == AccountStatus.GUEST,
                                isAdmin = remoteProfile.rolesList.contains("admin") || remoteProfile.isAdmin || remoteProfile.save_username.lowercase() == "admin"
                            )
                            db.userDao().updateUser(syncedUser)
                            currentUser = syncedUser
                        }
                    }
                } catch (e: Exception) {
                    // Offline-Fallback: letzten bekannten accountStatus unverändert beibehalten
                    Log.e("MainActivity", "Cloud sync failed, keeping local accountStatus", e)
                }

                // Bereinigung alter Nachrichten (älter als 24 Stunden, falls nicht geschützt)
                val threshold = System.currentTimeMillis() - (24 * 60 * 60 * 1000)
                db.notificationDao().deleteOldNotifications(threshold, user.uid)

                // Status auf Online setzen
                db.userDao().updateOnlineStatus(user.id, true)
                firestore.collection("users").document(user.uid)
                    .update(
                        "isOnline", true,
                        "lastActive", System.currentTimeMillis()
                    )
                
                FcmHelper.updateToken(user.uid)
            }

            // 3. Soll der Login bestehen bleiben?
            // Priorität hat der verschlüsselte Pref-Key "stay_logged_in"
            val stayLoggedIn = PrefsHelper.getEncryptedPrefs(this@MainActivity).getBoolean("stay_logged_in", false)
            val currentCfg = CloudContentSyncManager.dashboardConfig.value
            val splashDelayMs = if (currentCfg.startupBannerActive && currentCfg.startupBannerUrl.isNotBlank()) {
                currentCfg.startupDurationMs.coerceIn(800L, 5000L)
            } else {
                1000L
            }

            Handler(Looper.getMainLooper()).postDelayed({
                if (stayLoggedIn && currentUser != null) {
                    // WICHTIG: SharedPreferences vor dem Start synchronisieren
                    sharedPref.edit().apply {
                        putString("uid", currentUser!!.uid)
                        putString("save_username", currentUser!!.save_username)
                        putString("view_username", currentUser!!.view_username)
                        putString("display_name", currentUser!!.view_username)
                        apply()
                    }

                    val intent = if (notificationType != null && targetUsername != null) {
                        Intent(this@MainActivity, OtherUserProfileActivity::class.java).apply {
                            putExtra("target_username", targetUsername)
                        }
                    } else {
                        Intent(this@MainActivity, ProfileActivity::class.java).apply {
                            putExtra("NOTIFICATION_TYPE", notificationType)
                        }
                    }
                    
                    val encPrefs = PrefsHelper.getEncryptedPrefs(this@MainActivity)
                    val useBiometric = encPrefs.getBoolean("use_biometric_${currentUser!!.uid}", false)

                    startActivity(intent)
                } else {
                    startActivity(Intent(this@MainActivity, LoginActivity::class.java))
                }
                finish()
            }, splashDelayMs)

        }
    }

}
