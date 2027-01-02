package com.example.fitnesskindv6

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.toColorInt
import androidx.lifecycle.lifecycleScope
import com.google.firebase.Firebase
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.toObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : AppCompatActivity() {

    private val firestore = Firebase.firestore
    private var progressAnimator: ValueAnimator? = null
    private var currentProgressPermille: Int = 0

    private lateinit var pbStartupProgress: ProgressBar
    private lateinit var tvStartupStatus: TextView
    private lateinit var tvStartupPercent: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val notificationType = intent.getStringExtra("NOTIFICATION_TYPE")
        val targetUsername = intent.getStringExtra("TARGET_USERNAME")

        supportActionBar?.hide()
        setContentView(R.layout.activity_main)

        val startupStartMs = System.currentTimeMillis()

        val ivStartupBanner = findViewById<ImageView>(R.id.ivStartupBanner)
        val startupRoot = findViewById<View>(R.id.startupRoot)
        pbStartupProgress = findViewById(R.id.pbStartupProgress)
        tvStartupStatus = findViewById(R.id.tvStartupStatus)
        tvStartupPercent = findViewById(R.id.tvStartupPercent)

        ivStartupBanner.alpha = 0f
        ivStartupBanner.animate().alpha(1f).setDuration(300L).start()

        animateProgressTo(150, "Cloud-Sync wird gestartet…", 260L)

        // Echtzeit-Cloud-Sync & gecachten Neustart-Effekt (Foto/GIF-Banner) sofort starten
        CloudContentSyncManager.startRealtimeSync(this)
        UserUIHelper.ensureCategoryPhotoSync()

        lifecycleScope.launch {
            CloudContentSyncManager.dashboardConfig.collectLatest { config ->
                val resolvedStartup = AppLanguageManager.resolveLocalizedSlotBanner(
                    config = config,
                    slotKey = "startup",
                    defaultUrl = config.startupBannerUrl,
                    defaultActive = config.startupBannerActive,
                    defaultFit = config.startupBannerFit,
                    defaultBgColor = config.startupBannerBgColor
                )
                if (resolvedStartup.active && resolvedStartup.url.isNotBlank()) {
                    ivStartupBanner.visibility = View.VISIBLE

                    val effFit = resolvedStartup.fit.ifBlank { config.startupBannerFit }
                    val isFill = effFit.equals("fill", ignoreCase = true) ||
                        effFit.equals("crop", ignoreCase = true)
                    ivStartupBanner.scaleType = if (isFill) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER

                    val bgHex = resolvedStartup.bgColor.ifBlank { config.startupBannerBgColor }.ifBlank { "#000000" }
                    val resolvedBg = runCatching { bgHex.toColorInt() }.getOrDefault(Color.BLACK)
                    startupRoot.setBackgroundColor(resolvedBg)
                    applyLoaderTextContrast(resolvedBg)

                    CloudMediaLoader.loadBanner(
                        imageView = ivStartupBanner,
                        rawUrl = resolvedStartup.url,
                        centerCrop = isFill,
                        isStartupBanner = true
                    )
                } else {
                    ivStartupBanner.setImageDrawable(null)
                    startupRoot.setBackgroundColor(Color.BLACK)
                    applyLoaderTextContrast(Color.BLACK)
                }
            }
        }

        lifecycleScope.launch {
            animateProgressTo(320, "Lokale Daten werden geladen…", 320L)
            val db = withContext(Dispatchers.IO) { AppDatabase.getDatabase(this@MainActivity) }
            val sharedPref = getSharedPreferences("user_data", Context.MODE_PRIVATE)

            // 1. Wer war der letzte Nutzer laut SharedPreferences?
            val lastAppUid = sharedPref.getString("uid", null)
            val lastAppSaveUsername = sharedPref.getString("save_username", null)

            // 2. Suche diesen Nutzer in der DB oder den aktuell markierten
            var currentUser = withContext(Dispatchers.IO) {
                var found = db.userDao().getCurrentUser()
                if (found == null) {
                    found = when {
                        lastAppUid != null -> db.userDao().getUserByUid(lastAppUid)
                        lastAppSaveUsername != null -> db.userDao().getUserByUsername(lastAppSaveUsername)
                        else -> null
                    }
                    if (found != null) {
                        db.userDao().setCurrentUser(found)
                    }
                }
                found
            }

            animateProgressTo(540, "Profil & Status werden synchronisiert…", 360L)

            // Cloud Sync & Status Update (Gäste haben kein Cloud-Dokument; Offline-Fallback behält lokalen accountStatus)
            var deletedOrBlockedOnServer = false
            if (currentUser != null && !currentUser.isGuestAccount && currentUser.uid.isNotBlank()) {
                val user = currentUser
                try {
                    if (com.google.firebase.auth.FirebaseAuth.getInstance().currentUser == null) {
                        val encPrefs = PrefsHelper.getEncryptedPrefs(this@MainActivity)
                        val savedPass = encPrefs.getString("password_${user.uid}", null)?.trim().orEmpty()
                        if (savedPass.isNotEmpty() && user.save_username.isNotBlank()) {
                            val isSha = savedPass.length == 64 && savedPass.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
                            withTimeoutOrNull(5000L) {
                                FitnessKindAuthBridge.loginAndSignIn(
                                    username = user.save_username,
                                    password = savedPass,
                                    isAlreadyHashed = isSha
                                )
                            }
                        }
                    }
                    val userDoc = withTimeoutOrNull(3500L) {
                        val direct = firestore.collection("users").document(user.uid).get(Source.SERVER).await()
                        if (direct.exists()) {
                            direct
                        } else {
                            val byUid = firestore.collection("users").whereEqualTo("uid", user.uid).limit(1).get(Source.SERVER).await()
                            if (!byUid.isEmpty) byUid.documents[0] else direct
                        }
                    }
                    if (userDoc != null && !userDoc.exists()) {
                        deletedOrBlockedOnServer = true
                        withContext(Dispatchers.IO) {
                            db.userDao().deleteUser(user)
                            db.userDao().resetCurrentUsers()
                        }
                        PrefsHelper.logout(this@MainActivity)
                        currentUser = null
                        Toast.makeText(
                            this@MainActivity,
                            "Dein Konto ist nicht mehr in der Datenbank. Bitte neu anmelden.",
                            Toast.LENGTH_LONG
                        ).show()
                    } else if (userDoc != null && userDoc.exists() && userDoc.getBoolean("isBlocked") == true) {
                        deletedOrBlockedOnServer = true
                        withContext(Dispatchers.IO) {
                            db.userDao().deleteUser(user)
                            db.userDao().resetCurrentUsers()
                        }
                        PrefsHelper.logout(this@MainActivity)
                        currentUser = null
                        Toast.makeText(
                            this@MainActivity,
                            "Dein Konto wurde gesperrt.",
                            Toast.LENGTH_LONG
                        ).show()
                    } else if (userDoc != null && userDoc.exists()) {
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
                                isAdmin = remoteProfile.rolesList.contains("admin") ||
                                    remoteProfile.isAdmin ||
                                    remoteProfile.save_username.lowercase() == "admin"
                            )
                            withContext(Dispatchers.IO) {
                                db.userDao().updateUser(syncedUser)
                            }
                            currentUser = syncedUser
                        }
                    }
                } catch (e: Exception) {
                    // Offline-Fallback: letzten bekannten accountStatus unverändert beibehalten
                    Log.e("MainActivity", "Cloud sync failed, keeping local accountStatus", e)
                }

                if (!deletedOrBlockedOnServer && currentUser != null) {
                    val activeUser = currentUser!!
                    animateProgressTo(760, "Benachrichtigungen & Sitzung vorbereiten…", 300L)

                    // Bereinigung alter Nachrichten (älter als 24 Stunden, falls nicht geschützt)
                    withContext(Dispatchers.IO) {
                        val threshold = System.currentTimeMillis() - (24 * 60 * 60 * 1000)
                        db.notificationDao().deleteOldNotifications(threshold, activeUser.uid)
                        db.userDao().updateOnlineStatus(activeUser.id, true)
                    }

                    firestore.collection("users").document(activeUser.uid)
                        .update(
                            "isOnline", true,
                            "lastActive", System.currentTimeMillis()
                        )
                        .addOnFailureListener { }

                    // Bestehende Konten automatisch in PII-freies public_profiles spiegeln (für Mitgliedersuche)
                    val authUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
                    if (!authUid.isNullOrBlank() && authUid == activeUser.uid) {
                        val pubRef = firestore.collection("public_profiles").document(authUid)
                        pubRef.get()
                            .addOnSuccessListener { pubSnap ->
                                if (pubSnap != null && pubSnap.exists()) {
                                    // Unveränderliche Felder (uid, isVerified, isMember, userLabel) beim Update nicht anfassen
                                    pubRef.set(
                                        mapOf(
                                            "save_username" to activeUser.save_username.take(64),
                                            "view_username" to activeUser.view_username.take(80),
                                            "profilePicUrl" to (activeUser.profileImageUri?.takeIf { it.isNotBlank() } ?: "default"),
                                            "isOnline" to true,
                                            "updatedAt" to System.currentTimeMillis()
                                        ),
                                        com.google.firebase.firestore.SetOptions.merge()
                                    ).addOnFailureListener { e ->
                                        Log.w("MainActivity", "public_profiles update failed: ${e.message}")
                                    }
                                } else {
                                    pubRef.set(
                                        mapOf(
                                            "uid" to authUid,
                                            "save_username" to activeUser.save_username.take(64),
                                            "view_username" to activeUser.view_username.take(80),
                                            "profileName" to activeUser.view_username.take(80),
                                            "profilePicUrl" to (activeUser.profileImageUri?.takeIf { it.isNotBlank() } ?: "default"),
                                            "userLabel" to "",
                                            "bio" to "",
                                            "favStudio" to "",
                                            "isVerified" to false,
                                            "isMember" to false,
                                            "isDiscoverable" to true,
                                            "isOnline" to true,
                                            "showStatus" to false,
                                            "updatedAt" to System.currentTimeMillis()
                                        )
                                    ).addOnFailureListener { e ->
                                        Log.w("MainActivity", "public_profiles create failed: ${e.message}")
                                    }
                                }
                            }
                            .addOnFailureListener { e ->
                                Log.w("MainActivity", "public_profiles read failed: ${e.message}")
                            }
                    }

                    FcmHelper.updateToken(activeUser.uid)
                    AccountSessionMonitor.startMonitoring(this@MainActivity)
                } else {
                    animateProgressTo(760, "Anmeldung wird vorbereitet…", 280L)
                }
            } else {
                animateProgressTo(760, "Anmeldung wird vorbereitet…", 280L)
            }

            // 3. Soll der Login bestehen bleiben?
            val stayLoggedIn = !deletedOrBlockedOnServer && withContext(Dispatchers.IO) {
                PrefsHelper.getEncryptedPrefs(this@MainActivity).getBoolean("stay_logged_in", false)
            }

            val loggedInUser = currentUser
            if (stayLoggedIn && loggedInUser != null) {
                // WICHTIG: SharedPreferences vor dem Start synchronisieren
                sharedPref.edit().apply {
                    putString("uid", loggedInUser.uid)
                    putString("save_username", loggedInUser.save_username)
                    putString("view_username", loggedInUser.view_username)
                    putString("display_name", loggedInUser.view_username)
                    apply()
                }
            }

            val currentCfg = CloudContentSyncManager.dashboardConfig.value
            val resolvedSplash = AppLanguageManager.resolveLocalizedSlotBanner(
                config = currentCfg,
                slotKey = "startup",
                defaultUrl = currentCfg.startupBannerUrl,
                defaultActive = currentCfg.startupBannerActive,
                defaultFit = currentCfg.startupBannerFit,
                defaultBgColor = currentCfg.startupBannerBgColor
            )
            val minSplashMs = if (resolvedSplash.active && resolvedSplash.url.isNotBlank()) {
                currentCfg.startupDurationMs.coerceIn(800L, 5000L)
            } else {
                1000L
            }

            val elapsedMs = System.currentTimeMillis() - startupStartMs
            val remainingMs = (minSplashMs - elapsedMs).coerceAtLeast(260L)

            // Finales Auffüllen auf 100 % exakt bis zum Übergang
            animateProgressTo(1000, "Startbereit", remainingMs)
            delay(remainingMs + 90L)

            if (isFinishing || isDestroyed) return@launch

            if (stayLoggedIn && loggedInUser != null) {
                val nextIntent = if (notificationType != null && targetUsername != null) {
                    Intent(this@MainActivity, OtherUserProfileActivity::class.java).apply {
                        putExtra("target_username", targetUsername)
                    }
                } else {
                    Intent(this@MainActivity, ProfileActivity::class.java).apply {
                        putExtra("NOTIFICATION_TYPE", notificationType)
                    }
                }
                startActivity(nextIntent)
            } else {
                val loginIntent = Intent(this@MainActivity, LoginActivity::class.java).apply {
                    if (!notificationType.isNullOrBlank()) {
                        putExtra("NOTIFICATION_TYPE", notificationType)
                    }
                }
                startActivity(loginIntent)
            }
            AppUpdateCheckWorker.syncSchedule(applicationContext)
            finish()
        }
    }

    private fun applyLoaderTextContrast(bgColor: Int) {
        val isLightBg = ColorUtils.calculateLuminance(bgColor) > 0.55
        tvStartupStatus.setTextColor(if (isLightBg) Color.parseColor("#CC111827") else Color.parseColor("#CCFFFFFF"))
        tvStartupPercent.setTextColor(if (isLightBg) Color.parseColor("#111827") else Color.WHITE)
    }

    private fun animateProgressTo(targetPermille: Int, statusText: String, durationMs: Long) {
        val clamped = targetPermille.coerceIn(currentProgressPermille, 1000)
        tvStartupStatus.text = statusText
        progressAnimator?.cancel()
        progressAnimator = ValueAnimator.ofInt(currentProgressPermille, clamped).apply {
            duration = durationMs.coerceAtLeast(120L)
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                val v = anim.animatedValue as Int
                currentProgressPermille = v
                pbStartupProgress.progress = v
                tvStartupPercent.text = "${v / 10} %"
            }
            start()
        }
    }

    override fun onDestroy() {
        progressAnimator?.cancel()
        progressAnimator = null
        super.onDestroy()
    }
}
