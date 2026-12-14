package com.example.fitnesskindv6

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.firebase.Firebase
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.toObject
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Calendar

class ProfileActivity : AppCompatActivity() {

    companion object {
        const val TAB_HOME = 0
        const val TAB_TRAINING = 1
        const val TAB_COMMUNITY = 2
        const val TAB_KICOACH = 3
    }

    private var currentActiveTabId: Int = TAB_HOME
    private lateinit var btnProfileUser: ImageButton
    private val db by lazy { AppDatabase.getDatabase(this) }
    private var accountListener: com.google.firebase.firestore.ListenerRegistration? = null

    private val pickMedia = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            MenuHelper.handleProfilePicUpload(this, uri)
        }
    }

    private val locationPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
        // Handle location permissions result if needed
    }

    private val mapPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
        // Handle map permissions result if needed
    }

    // --- VARIABLEN FÜR DAS MENÜ ---
    private fun showMainMenuBottomSheet() {
        MenuHelper.showMainMenu(this, locationPermissionLauncher, mapPermissionLauncher)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        overridePendingTransition(R.anim.no_animation, R.anim.no_animation)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_profile)

        // Sicherstellen, dass Echtzeit-Cloud-Sync aktiv ist
        CloudContentSyncManager.startRealtimeSync(this)

        // Foto/GIF-Banner in der oberen Taskleiste live aus der Cloud beobachten
        val cardTopHotbarBanner = findViewById<View>(R.id.cardTopHotbarBanner)
        val ivTopHotbarBanner = findViewById<ImageView>(R.id.ivTopHotbarBanner)
        lifecycleScope.launch {
            CloudContentSyncManager.dashboardConfig.collectLatest { config ->
                if (cardTopHotbarBanner != null && ivTopHotbarBanner != null) {
                    if (config.topHotbarBannerActive) {
                        cardTopHotbarBanner.visibility = View.VISIBLE
                        CloudMediaLoader.loadBanner(
                            imageView = ivTopHotbarBanner,
                            rawUrl = config.topHotbarBannerUrl,
                            centerCrop = true,
                            isStartupBanner = false
                        )
                    } else {
                        cardTopHotbarBanner.visibility = View.GONE
                    }
                }
            }
        }

        val notificationType = intent.getStringExtra("NOTIFICATION_TYPE")
        if (notificationType == "friend_request" || notificationType == "friend_accepted" || 
            notificationType == "FRIEND_REQUEST" || notificationType == "FRIEND_ACCEPTED") {
            showNotificationsBottomSheet()
        }

        val profileRoot = findViewById<View>(R.id.profileRoot)
        ViewCompat.setOnApplyWindowInsetsListener(profileRoot) { view, windowInsets ->
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime())
            
            view.setPadding(
                systemBars.left,
                systemBars.top,
                systemBars.right,
                kotlin.math.max(systemBars.bottom, ime.bottom)
            )
            WindowInsetsCompat.CONSUMED
        }

        btnProfileUser = findViewById(R.id.btnProfileUser)

        updateGreeting()
        setDefaultTopBarIcon()
        setupTopHotbar()
        setupBottomNavigation()
        syncCheckInHistory()
        listenForAccountDeletion()

        // Handle navigation routing from intent
        handleNavigationIntent(intent)

        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (currentActiveTabId != TAB_HOME) {
                    replaceFragment(HomeFragment(), TAB_HOME)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        })

        if (savedInstanceState == null) {
            replaceFragment(HomeFragment(), TAB_HOME)
        }

        // Remove the listener that causes infinite recursion
        // supportFragmentManager.setFragmentResultListener("profile_updated", this) { _, _ ->
        //     updateGreeting()
        // }
    }

    private fun setupTopHotbar() {
        val btnMenu = findViewById<ImageButton>(R.id.btnMenu)
        btnMenu.setImageResource(R.drawable.ic_menu)

        // Admin Simulation Check
        val sharedPref = getSharedPreferences("user_data", Context.MODE_PRIVATE)
        val simulatedUser = sharedPref.getString("simulated_user", null)
        if (simulatedUser != null) {
            // Update fragment if it's HomeFragment
            val fragment = supportFragmentManager.findFragmentById(R.id.fragment_container)
            if (fragment is HomeFragment) {
                val tvGreeting = fragment.view?.findViewById<TextView>(R.id.tvGreeting)
                tvGreeting?.text = "ANSICHT: @$simulatedUser"
                tvGreeting?.setTextColor(Color.parseColor("#FFD700"))
            }
            
            // Rückkehr-Button für Admin hinzufügen
            btnMenu.setImageResource(R.drawable.ic_close)
            btnMenu.setOnClickListener {
                sharedPref.edit().remove("simulated_user").apply()
                val intent = Intent(this, ProfileActivity::class.java)
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                startActivity(intent)
            }
        } else {
            btnMenu.setOnClickListener {
                showMainMenuBottomSheet()
            }
        }

        btnProfileUser.setOnClickListener { showProfileSettingsDialog() }
    }

    private fun setupBottomNavigation() {
        val navHome = findViewById<View>(R.id.navHome)
        val navTraining = findViewById<View>(R.id.navTraining)
        val navCommunity = findViewById<View>(R.id.navCommunity)
        val navKiCoach = findViewById<View>(R.id.navKiCoach)

        navHome?.setOnClickListener {
            if (currentActiveTabId != TAB_HOME) replaceFragment(HomeFragment(), TAB_HOME)
        }
        navTraining?.setOnClickListener {
            if (currentActiveTabId != TAB_TRAINING) replaceFragment(TrainingFragment(), TAB_TRAINING)
        }
        navCommunity?.setOnClickListener {
            if (currentActiveTabId != TAB_COMMUNITY) replaceFragment(CommunityFragment(), TAB_COMMUNITY)
        }
        navKiCoach?.setOnClickListener {
            if (currentActiveTabId != TAB_KICOACH) replaceFragment(KiCoachFragment(), TAB_KICOACH)
        }

        updateNavUI()
    }

    private fun updateNavUI() {
        val navItems = listOf(
            Triple(R.id.ivNavHome, R.id.tvNavHome, TAB_HOME),
            Triple(R.id.ivNavTraining, R.id.tvNavTraining, TAB_TRAINING),
            Triple(R.id.ivNavCommunity, R.id.tvNavCommunity, TAB_COMMUNITY),
            Triple(R.id.ivNavKiCoach, R.id.tvNavKiCoach, TAB_KICOACH)
        )

        val selectedColor = ThemeHelper.getColorFromAttr(this, R.attr.selected_red)
        val unselectedColor = ThemeHelper.getColorFromAttr(this, R.attr.text_secondary)

        for ((ivId, tvId, tabId) in navItems) {
            val iv = findViewById<ImageView>(ivId)
            val tv = findViewById<TextView>(tvId)
            val isSelected = (tabId == currentActiveTabId)

            val color = if (isSelected) selectedColor else unselectedColor
            iv?.setColorFilter(color)
            tv?.setTextColor(color)
        }
    }



    // --- BENACHRICHTIGUNGEN ÜBER MENU-WÄCHTER ---
    private fun showNotificationsBottomSheet() {
        MenuFactory.createStandardMenu(this, R.layout.bottom_sheet_notifications) { view, dialog ->
            val tvNoNotifications = view.findViewById<TextView>(R.id.tvNoNotifications)
            val rvNotifications = view.findViewById<RecyclerView>(R.id.rvNotifications)

            val adapter = NotificationAdapter { notification, isProtected ->
                lifecycleScope.launch {
                    db.notificationDao().updateProtection(notification.id, isProtected)
                }
            }
            rvNotifications.layoutManager = LinearLayoutManager(this)
            rvNotifications.adapter = adapter

            lifecycleScope.launch {
                val currentUser = db.userDao().getCurrentUser() ?: return@launch
                val myUid = currentUser.uid

                // Bereinigung alter Nachrichten (älter als 24 Stunden, falls nicht geschützt)
                val threshold = System.currentTimeMillis() - (24 * 60 * 60 * 1000)
                db.notificationDao().deleteOldNotifications(threshold, myUid)

                db.notificationDao().getAllNotifications(myUid).collectLatest { notifications ->
                    if (notifications.isEmpty()) {
                        tvNoNotifications.visibility = View.VISIBLE
                        rvNotifications.visibility = View.GONE
                    } else {
                        tvNoNotifications.visibility = View.GONE
                        rvNotifications.visibility = View.VISIBLE
                        adapter.submitList(notifications)
                    }
                }
            }

            view.findViewById<ImageButton>(R.id.btnCloseNotifications).setOnClickListener {
                dialog.dismiss()
            }
        }.show()
    }

    // --- PROFIL-EINSTELLUNGEN ÜBER MENU-WÄCHTER ---
    fun showProfileSettingsDialog() {
        MenuFactory.createStandardMenu(this, R.layout.bottom_profile_settings_hub) { view, dialog ->
            
            view.findViewById<LinearLayout>(R.id.btnMenuPersonalInfo).setOnClickListener {
                showPersonalInfoDialog()
                dialog.dismiss()
            }

            view.findViewById<LinearLayout>(R.id.btnMenuAccountSecurity).setOnClickListener {
                showAccountSecurityDialog()
                dialog.dismiss()
            }

            val btnMembership = view.findViewById<LinearLayout>(R.id.btnMenuMembership)
            lifecycleScope.launch {
                val user = db.userDao().getCurrentUser()
                if (user != null && user.isGuestAccount) {
                    btnMembership.alpha = 0.5f
                    btnMembership.setOnClickListener {
                        Toast.makeText(this@ProfileActivity, "Für Gäste nicht verfügbar.", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    btnMembership.alpha = 1.0f
                    btnMembership.setOnClickListener {
                        startActivity(Intent(this@ProfileActivity, OwnMembershipDetailsActivity::class.java))
                        dialog.dismiss()
                    }
                }
            }

            view.findViewById<Button>(R.id.btnLogoutHub).setOnClickListener {
                showLogoutConfirmationDialog()
                dialog.dismiss()
            }

            view.findViewById<ImageButton>(R.id.btnCloseProfHub).setOnClickListener {
                dialog.dismiss()
            }
        }.show()
    }

    private fun showPersonalInfoDialog() {
        MenuFactory.createStandardMenu(this, R.layout.bottom_profile_personal_info) { view, dialog ->
            lifecycleScope.launch {
                val user = db.userDao().getCurrentUser() ?: return@launch
                if (user.isGuestAccount) {
                    val opts = listOf(R.id.profOptionPicture, R.id.profOptionName, R.id.profOptionSteckbrief, R.id.profOptionBitMe)
                    opts.forEach { id ->
                        view.findViewById<View>(id)?.alpha = 0.5f
                        view.findViewById<View>(id)?.setOnClickListener {
                            Toast.makeText(this@ProfileActivity, "Für Gäste nicht verfügbar.", Toast.LENGTH_SHORT).show()
                        }
                    }
                } else {
                    view.findViewById<View>(R.id.profOptionPicture).setOnClickListener {
                        MenuHelper.showImageMenu(this@ProfileActivity, pickMedia)
                        dialog.dismiss()
                    }
                    view.findViewById<View>(R.id.profOptionName).setOnClickListener {
                        MenuHelper.showNameChangeMenu(this@ProfileActivity)
                        dialog.dismiss()
                    }
                    view.findViewById<View>(R.id.profOptionSteckbrief).setOnClickListener {
                        MenuHelper.showSteckbriefMenu(this@ProfileActivity)
                        dialog.dismiss()
                    }
                    view.findViewById<View>(R.id.profOptionBitMe).setOnClickListener {
                        startActivity(Intent(this@ProfileActivity, BitMeChatAssistantActivity::class.java))
                        dialog.dismiss()
                    }
                }
            }
            view.findViewById<ImageButton>(R.id.btnClosePersonalInfo).setOnClickListener { dialog.dismiss() }
            view.findViewById<Button>(R.id.btnDonePersonalInfo).setOnClickListener { dialog.dismiss() }
        }.show()
    }

    private fun showAccountSecurityDialog() {
        MenuFactory.createStandardMenu(this, R.layout.bottom_profile_security_hub) { view, dialog ->
            val switchStayIn = view.findViewById<SwitchCompat>(R.id.switchStayLoggedIn)
            
            lifecycleScope.launch {
                val user = db.userDao().getCurrentUser() ?: return@launch
                switchStayIn.isChecked = user.isStayLoggedIn
                
                if (user.isGuestAccount) {
                    switchStayIn.isEnabled = false
                    view.findViewById<View>(R.id.profOptionAuth).alpha = 0.5f
                    view.findViewById<View>(R.id.profOptionDelete).alpha = 0.5f
                } else {
                    switchStayIn.setOnCheckedChangeListener { _, isChecked ->
                        lifecycleScope.launch {
                            val u = db.userDao().getCurrentUser() ?: return@launch
                            db.userDao().updateUser(u.copy(isStayLoggedIn = isChecked))
                            PrefsHelper.getEncryptedPrefs(this@ProfileActivity).edit().putBoolean("stay_logged_in", isChecked).apply()
                        }
                    }
                    view.findViewById<View>(R.id.profOptionAuth).setOnClickListener {
                        MenuHelper.showAuthSettings(this@ProfileActivity)
                        dialog.dismiss()
                    }
                    view.findViewById<View>(R.id.profOptionDelete).setOnClickListener {
                        showDeleteProfileConfirmation()
                        dialog.dismiss()
                    }
                }
                view.findViewById<View>(R.id.profOptionSecuritySettings).setOnClickListener {
                    showSecuritySettingsDialog()
                    dialog.dismiss()
                }
            }
            view.findViewById<ImageButton>(R.id.btnCloseSecurityHub).setOnClickListener { dialog.dismiss() }
            view.findViewById<Button>(R.id.btnDoneSecurityHub).setOnClickListener { dialog.dismiss() }
        }.show()
    }

    // --- RESTLICHE LOGIK (GREETING, NAV, ETC.) ---

    private fun updateGreeting() {
        // Greeting and profile pic are now reactive via Room/Flow in HomeFragment
        // This activity no longer needs to manually trigger an update here.
    }

    private fun setDefaultTopBarIcon() {
        btnProfileUser.setImageResource(R.drawable.ic_person)
        btnProfileUser.imageTintList = android.content.res.ColorStateList.valueOf(
            Color.parseColor("#888888")
        )
        btnProfileUser.colorFilter = null
        val padding = (8 * resources.displayMetrics.density).toInt()
        btnProfileUser.setPadding(padding, padding, padding, padding)
        btnProfileUser.scaleType = ImageView.ScaleType.FIT_CENTER
    }

    private fun replaceFragment(fragment: Fragment, tabId: Int) {
        currentActiveTabId = tabId
        supportFragmentManager.beginTransaction().replace(R.id.fragment_container, fragment).commit()
        updateNavUI()
    }

    private fun showDeleteProfileConfirmation() {
        AlertDialog.Builder(this)
            .setTitle("Profil löschen")
            .setMessage("Möchtest du dein Profil wirklich unwiderruflich löschen?")
            .setPositiveButton("Löschen") { _, _ -> deleteCurrentProfile() }
            .setNegativeButton("Abbrechen", null).show()
    }

    private fun deleteCurrentProfile() {
        lifecycleScope.launch {
            val user = db.userDao().getCurrentUser() ?: return@launch
            val uid = user.uid

            // Fortschritt anzeigen (optional, hier einfach via Toast/Dialog)
            val progressDialog = AlertDialog.Builder(this@ProfileActivity)
                .setMessage("Profil wird gelöscht...")
                .setCancelable(false)
                .show()

            val docId = uid
            val firestore = Firebase.firestore

            try {
                // 1. Mark as deleted or remove from friends in Firestore
                // We'll delete the main document, but also clean up friendships
                val friendships = firestore.collection("friendships")
                    .whereArrayContains("uids", uid)
                    .get().await()
                
                for (friendDoc in friendships.documents) {
                    friendDoc.reference.delete()
                }

                // 2. Delete user document
                firestore.collection("users").document(docId).delete().await()

                // 3. Local cleanup
                db.userDao().deleteUser(user)
                
                progressDialog.dismiss()
                Toast.makeText(this@ProfileActivity, "Dein Account wurde erfolgreich gelöscht.", Toast.LENGTH_SHORT).show()
                
                // Session bereinigen
                PrefsHelper.logout(this@ProfileActivity)

                startActivity(Intent(this@ProfileActivity, LoginActivity::class.java))
                finishAffinity()
            } catch (e: Exception) {
                progressDialog.dismiss()
                AlertDialog.Builder(this@ProfileActivity)
                    .setTitle("Löschen fehlgeschlagen")
                    .setMessage("Die Cloud-Daten konnten nicht vollständig gelöscht werden (${e.message}). Möchtest du dein Profil trotzdem lokal vom Gerät entfernen?")
                    .setPositiveButton("Ja, lokal löschen") { _, _ ->
                        lifecycleScope.launch {
                            db.userDao().deleteUser(user)
                            startActivity(Intent(this@ProfileActivity, LoginActivity::class.java))
                            finishAffinity()
                        }
                    }
                    .setNegativeButton("Abbrechen", null)
                    .show()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNavigationIntent(intent)
    }

    private fun handleNavigationIntent(intent: Intent?) {
        val target = intent?.getStringExtra("NAVIGATE_TO")
        val notificationType = intent?.getStringExtra("NOTIFICATION_TYPE")

        if (notificationType == "friend_request" || notificationType == "friend_accepted" || 
            notificationType == "FRIEND_REQUEST" || notificationType == "FRIEND_ACCEPTED") {
            showNotificationsBottomSheet()
        } else if (notificationType == "message_friend" || notificationType == "message_non_friend") {
            val senderUsername = intent?.getStringExtra("SENDER_USERNAME")
            val senderUid = intent?.getStringExtra("SENDER_UID")
            if (senderUid != null) {
                FirebaseFirestore.getInstance().collection("users")
                    .document(senderUid)
                    .get()
                    .addOnSuccessListener { doc ->
                        val user = doc.toObject(UserProfile::class.java)
                        if (user != null) {
                            val chatIntent = Intent(this, DirectChatActivity::class.java).apply {
                                putExtra("TARGET_USER", user)
                            }
                            startActivity(chatIntent)
                        }
                    }
            } else if (senderUsername != null) {
                FirebaseFirestore.getInstance().collection("users")
                    .whereEqualTo("save_username", senderUsername.lowercase().trim())
                    .limit(1)
                    .get()
                    .addOnSuccessListener { query ->
                        if (!query.isEmpty) {
                            val user = query.documents[0].toObject(UserProfile::class.java)
                            if (user != null) {
                                val chatIntent = Intent(this, DirectChatActivity::class.java).apply {
                                    putExtra("TARGET_USER", user)
                                }
                                startActivity(chatIntent)
                            }
                        }
                    }
            }
        }

        when (target) {
            "HOME" -> replaceFragment(HomeFragment(), TAB_HOME)
            "TRAINING" -> replaceFragment(TrainingFragment(), TAB_TRAINING)
            "COMMUNITY" -> replaceFragment(CommunityFragment(), TAB_COMMUNITY)
            "CROWNBOT" -> replaceFragment(KiCoachFragment(), TAB_KICOACH)
        }
    }

    fun showLogoutConfirmationDialog() {
        AlertDialog.Builder(this)
            .setMessage("Möchtest du dich wirklich ausloggen?")
            .setPositiveButton("Ja") { _, _ ->
                lifecycleScope.launch {
                    val currentUser = db.userDao().getCurrentUser()
                    if (currentUser != null) {
                        // FCM Token in Firestore löschen via UID
                        FcmHelper.removeToken(currentUser.uid)

                        // Deaktiviere isStayLoggedIn permanent beim Logout für diesen User
                        val updatedUser = currentUser.copy(isStayLoggedIn = false, isCurrent = false)
                        db.userDao().updateUser(updatedUser)
                    }
                    
                    // Session vollständig bereinigen
                    PrefsHelper.logout(this@ProfileActivity)

                    startActivity(Intent(this@ProfileActivity, LoginActivity::class.java))
                    finishAffinity()
                }
            }
            .setNegativeButton("Noch nicht", null).show()
    }

    private fun showSecuritySettingsDialog() {
        MenuFactory.createStandardMenu(this, R.layout.bottom_sheet_security_settings) { view, dialog ->
            val sharedPrefs = getSharedPreferences("security_prefs", Context.MODE_PRIVATE)

            val sShowStatus = view.findViewById<SwitchCompat>(R.id.switch_show_status)
            val sFriendRequests = view.findViewById<SwitchCompat>(R.id.switch_friend_requests)
            val sMessages = view.findViewById<SwitchCompat>(R.id.switch_messages)
            val sTrainingReminder = view.findViewById<SwitchCompat>(R.id.switch_training_reminder)
            val sTrainingInvites = view.findViewById<SwitchCompat>(R.id.switch_training_invites)
            val sLimitReached = view.findViewById<SwitchCompat>(R.id.switch_limit_reached)
            val sShowOnMap = view.findViewById<SwitchCompat>(R.id.switch_show_on_map)

            sShowStatus?.isChecked = sharedPrefs.getBoolean("security_show_status", true)
            sFriendRequests?.isChecked = sharedPrefs.getBoolean("security_friend_requests", true)
            sMessages?.isChecked = sharedPrefs.getBoolean("security_messages", true)
            sTrainingReminder?.isChecked = sharedPrefs.getBoolean("security_training_reminder", true)
            sTrainingInvites?.isChecked = sharedPrefs.getBoolean("security_training_invites", true)
            sLimitReached?.isChecked = sharedPrefs.getBoolean("security_limit_reached", true)
            sShowOnMap?.isChecked = sharedPrefs.getBoolean("security_show_on_map", false)

            val listener = CompoundButton.OnCheckedChangeListener { buttonView, isChecked ->
                val key = when(buttonView.id) {
                    R.id.switch_show_status -> "security_show_status"
                    R.id.switch_friend_requests -> "security_friend_requests"
                    R.id.switch_messages -> "security_messages"
                    R.id.switch_training_reminder -> "security_training_reminder"
                    R.id.switch_training_invites -> "security_training_invites"
                    R.id.switch_limit_reached -> "security_limit_reached"
                    R.id.switch_show_on_map -> "security_show_on_map"
                    else -> ""
                }
                if (key.isNotEmpty()) {
                    sharedPrefs.edit().putBoolean(key, isChecked).apply()
                    
                    if (key == "security_show_on_map") {
                        updateMapVisibility(isChecked)
                    }
                    if (key == "security_show_status") {
                        val userData = getSharedPreferences("user_data", Context.MODE_PRIVATE)
                        val uid = userData.getString("uid", null)
                        if (uid != null) {
                            Firebase.firestore.collection("users").document(uid).update("showStatus", isChecked)
                        }
                    }
                }
            }

            sShowStatus?.setOnCheckedChangeListener(listener)
            sFriendRequests?.setOnCheckedChangeListener(listener)
            sMessages?.setOnCheckedChangeListener(listener)
            sTrainingReminder?.setOnCheckedChangeListener(listener)
            sTrainingInvites?.setOnCheckedChangeListener(listener)
            sLimitReached?.setOnCheckedChangeListener(listener)
            sShowOnMap?.setOnCheckedChangeListener(listener)

            view.findViewById<View>(R.id.btn_close_security).setOnClickListener {
                dialog.dismiss()
            }
        }.show()
    }

    internal fun showCommunicationSettingsDialog() {
        MenuFactory.createStandardMenu(this, R.layout.bottom_sheet_communication) { view, dialog ->
            val sharedPrefs = getSharedPreferences("notification_prefs", Context.MODE_PRIVATE)

            val sShowStatus = view.findViewById<SwitchCompat>(R.id.switch_show_status)
            val sFriendRequests = view.findViewById<SwitchCompat>(R.id.switch_friend_requests)
            val sMessages = view.findViewById<SwitchCompat>(R.id.switch_messages)
            val sTrainingReminder = view.findViewById<SwitchCompat>(R.id.switch_training_reminder)
            val sTrainingInvites = view.findViewById<SwitchCompat>(R.id.switch_training_invites)
            val sLimitReached = view.findViewById<SwitchCompat>(R.id.switch_limit_reached)

            sFriendRequests?.isChecked = sharedPrefs.getBoolean("notify_friend_requests", true)
            sMessages?.isChecked = sharedPrefs.getBoolean("notify_messages", true)
            sTrainingReminder?.isChecked = sharedPrefs.getBoolean("notify_training_reminder", true)
            sTrainingInvites?.isChecked = sharedPrefs.getBoolean("notify_training_invites", true)
            sLimitReached?.isChecked = sharedPrefs.getBoolean("notify_limit_reached", true)

            val listener = CompoundButton.OnCheckedChangeListener { buttonView, isChecked ->
                val key = when(buttonView.id) {
                    R.id.switch_friend_requests -> "notify_friend_requests"
                    R.id.switch_messages -> "notify_messages"
                    R.id.switch_training_reminder -> "notify_training_reminder"
                    R.id.switch_training_invites -> "notify_training_invites"
                    R.id.switch_limit_reached -> "notify_limit_reached"
                    else -> ""
                }
                if (key.isNotEmpty()) {
                    sharedPrefs.edit().putBoolean(key, isChecked).apply()
                }
            }

            sShowStatus?.setOnCheckedChangeListener(listener)
            sFriendRequests?.setOnCheckedChangeListener(listener)
            sMessages?.setOnCheckedChangeListener(listener)
            sTrainingReminder?.setOnCheckedChangeListener(listener)
            sTrainingInvites?.setOnCheckedChangeListener(listener)
            sLimitReached?.setOnCheckedChangeListener(listener)

            view.findViewById<ImageButton>(R.id.btnCloseNotificationsSheet).setOnClickListener {
                dialog.dismiss()
            }
        }.show()
    }

    fun callUpdateMapVisibility(show: Boolean) {
        updateMapVisibility(show)
    }

    private fun updateMapVisibility(show: Boolean) {
        lifecycleScope.launch {
            val user = db.userDao().getCurrentUser() ?: return@launch
            val uid = user.uid
            if (uid.isEmpty()) return@launch

            val updates = mutableMapOf<String, Any>("showOnMap" to show)
            if (show) {
                if (androidx.core.content.ContextCompat.checkSelfPermission(this@ProfileActivity, android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    val fusedLocationClient = com.google.android.gms.location.LocationServices.getFusedLocationProviderClient(this@ProfileActivity)
                    fusedLocationClient.lastLocation.addOnSuccessListener { location ->
                        if (location != null) {
                            updates["latitude"] = location.latitude
                            updates["longitude"] = location.longitude
                        }
                        saveUpdatesToFirestore(uid, updates)
                    }
                } else {
                    saveUpdatesToFirestore(uid, updates)
                }
            } else {
                saveUpdatesToFirestore(uid, updates)
            }
        }
    }

    private fun saveUpdatesToFirestore(uid: String, updates: Map<String, Any>) {
        com.google.firebase.Firebase.firestore.collection("users").document(uid)
            .update(updates)
            .addOnFailureListener {
                Toast.makeText(this, "Fehler beim Aktualisieren der Map-Einstellungen", Toast.LENGTH_SHORT).show()
            }
    }

    private fun syncCheckInHistory() {
        lifecycleScope.launch {
            val user = db.userDao().getCurrentUser() ?: return@launch
            val uid = user.uid
            if (uid.isEmpty()) return@launch

            com.google.firebase.firestore.FirebaseFirestore.getInstance()
                .collection("users")
                .document(uid)
                .collection("check_ins")
                .addSnapshotListener { snapshots, e ->
                    if (e != null || snapshots == null) return@addSnapshotListener
                    
                    lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        val localDao = db.checkInDao()
                        val localCheckIns = localDao.getAllCheckIns()
                        
                        for (doc in snapshots.documents) {
                            val studio = doc.getString("studioName") ?: "Unbekanntes Studio"
                            val timeIn = doc.getLong("timestampIn") ?: continue
                            val timeOut = doc.getLong("timestampOut")
                            
                            // Simple duplicate check based on timestampIn
                            if (localCheckIns.none { it.timestampIn == timeIn }) {
                                localDao.insertCheckIn(CheckInEntity(
                                    studioName = studio,
                                    timestampIn = timeIn,
                                    timestampOut = timeOut
                                ))
                            } else if (timeOut != null) {
                                // Update timeout if it was previously null
                                val existing = localCheckIns.find { it.timestampIn == timeIn && it.timestampOut == null }
                                if (existing != null) {
                                    localDao.updateCheckIn(existing.copy(timestampOut = timeOut))
                                }
                            }
                        }
                    }
                }
        }
    }

    private fun listenForAccountDeletion() {
        lifecycleScope.launch {
            val user = db.userDao().getCurrentUser() ?: return@launch
            
            // GOLDENE REGEL: Gäste haben kein Cloud-Dokument, daher kein Listener nötig
            if (user.isGuestAccount) return@launch
            
            val uid = user.uid
            if (uid.isEmpty()) return@launch

            accountListener?.remove()
            accountListener = Firebase.firestore.collection("users")
                .document(uid)
                .addSnapshotListener { snapshot, error ->
                    // Offline-Fallback: Bei Cloud-Fehlern lokalen accountStatus niemals zurücksetzen
                    if (error != null || snapshot == null) return@addSnapshotListener

                    // Wenn das Dokument auf dem Server nicht mehr existiert, wurde der Account gelöscht
                    if (!snapshot.exists()) {
                        if (!snapshot.metadata.isFromCache) {
                            handleRemoteDeletion()
                        }
                        return@addSnapshotListener
                    }

                    // Live-Sync: Status-Korrekturen aus dem WebTool kommen ohne Neustart sofort an
                    val remoteProfile = snapshot.toObject(UserProfile::class.java) ?: return@addSnapshotListener
                    val cloudStatus = AccountStatus.fromFirestoreDocument(snapshot)
                    val derivedIsMember = cloudStatus == AccountStatus.MEMBER
                    val derivedIsGuest = cloudStatus == AccountStatus.GUEST

                    lifecycleScope.launch {
                        val localUser = db.userDao().getCurrentUser() ?: return@launch
                        if (localUser.uid != uid) return@launch

                        val derivedIsAdmin = if (snapshot.contains("rolesList") || snapshot.contains("isAdmin")) {
                            remoteProfile.rolesList.contains("admin") ||
                                remoteProfile.isAdmin ||
                                remoteProfile.save_username.lowercase() == "admin"
                        } else {
                            localUser.isAdmin
                        }

                        val updatedUser = localUser.copy(
                            save_username = remoteProfile.save_username.ifBlank { localUser.save_username },
                            view_username = remoteProfile.view_username.ifBlank { localUser.view_username },
                            profileImageUri = remoteProfile.profilePicUrl.ifBlank { localUser.profileImageUri },
                            accountStatus = cloudStatus,
                            isMember = derivedIsMember,
                            isGuest = derivedIsGuest,
                            isAdmin = derivedIsAdmin,
                            userLabel = remoteProfile.userLabel,
                            isVerified = remoteProfile.isVerified,
                            gender = remoteProfile.gender.ifBlank { localUser.gender },
                            favoriteStudio = remoteProfile.favoriteStudio,
                            account_since_date = if (remoteProfile.account_since_date > 0L) {
                                remoteProfile.account_since_date
                            } else {
                                localUser.account_since_date
                            }
                        )

                        if (updatedUser != localUser) {
                            db.userDao().updateUser(updatedUser)
                            getSharedPreferences("user_data", Context.MODE_PRIVATE).edit().apply {
                                putString("save_username", updatedUser.save_username)
                                putString("view_username", updatedUser.view_username)
                                putString("display_name", updatedUser.view_username)
                                putString("profile_image_uri", updatedUser.profileImageUri)
                                apply()
                            }
                            updateGreeting()
                        }
                    }
                }
        }
    }

    private fun handleRemoteDeletion() {
        accountListener?.remove()
        accountListener = null

        lifecycleScope.launch {
            val user = db.userDao().getCurrentUser()
            if (user != null) {
                db.userDao().deleteUser(user)
            }
            // Session bereinigen
            PrefsHelper.logout(this@ProfileActivity)

            AlertDialog.Builder(this@ProfileActivity)
                .setTitle("Account gelöscht")
                .setMessage("Dein Account wurde von einem anderen Gerät oder durch einen Administrator gelöscht.")
                .setCancelable(false)
                .setPositiveButton("OK") { _, _ ->
                    startActivity(Intent(this@ProfileActivity, LoginActivity::class.java))
                    finishAffinity()
                }
                .show()
        }
    }

    override fun onDestroy() {
        accountListener?.remove()
        super.onDestroy()
    }
}
