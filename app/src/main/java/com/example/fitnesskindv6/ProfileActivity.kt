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
import com.google.firebase.firestore.firestore
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Calendar

class ProfileActivity : AppCompatActivity() {

    private var currentActiveTabId: Int = R.id.btnNavHome
    private lateinit var btnProfileUser: ImageButton
    private lateinit var btnNotifications: ImageButton
    private val db by lazy { AppDatabase.getDatabase(this) }

    // --- VARIABLEN FÜR DAS MENÜ ---
    private fun showMainMenuBottomSheet() {
        SettingsBottomSheet().show(supportFragmentManager, "SettingsBottomSheet")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        overridePendingTransition(R.anim.no_animation, R.anim.no_animation)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_profile)

        val profileRoot = findViewById<View>(R.id.profileRoot)
        ViewCompat.setOnApplyWindowInsetsListener(profileRoot) { view, windowInsets ->
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime())
            
            // We pad the bottom by the max of system navigation bar or the keyboard
            view.setPadding(
                systemBars.left,
                systemBars.top,
                systemBars.right,
                kotlin.math.max(systemBars.bottom, ime.bottom)
            )
            windowInsets
        }

        btnProfileUser = findViewById(R.id.btnProfileUser)
        btnNotifications = findViewById(R.id.btnNotifications)

        updateGreeting()
        setDefaultTopBarIcon()
        setupNavigation()
        setupTopHotbar()

        // Handle navigation routing from intent
        handleNavigationIntent(intent)

        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (currentActiveTabId != R.id.btnNavHome) {
                    replaceFragment(HomeFragment(), R.id.btnNavHome)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        })

        if (savedInstanceState == null) {
            replaceFragment(HomeFragment(), R.id.btnNavHome)
        }

        supportFragmentManager.setFragmentResultListener("profile_updated", this) { _, _ ->
            updateGreeting()
        }
    }

    private fun setupTopHotbar() {
        val btnMenu = findViewById<ImageButton>(R.id.btnMenu)
        btnMenu.setImageResource(R.drawable.ic_menu)

        // Admin Simulation Check
        val sharedPref = getSharedPreferences("user_data", Context.MODE_PRIVATE)
        val simulatedUser = sharedPref.getString("simulated_user", null)
        if (simulatedUser != null) {
            val tvGreeting = findViewById<TextView>(R.id.tvGreeting)
            tvGreeting.text = "ANSICHT: @$simulatedUser"
            tvGreeting.setTextColor(Color.parseColor("#FFD700"))
            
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
        btnNotifications.setOnClickListener { showNotificationsBottomSheet() }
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
                // Bereinigung alter Nachrichten (älter als 24 Stunden, falls nicht geschützt)
                val threshold = System.currentTimeMillis() - (24 * 60 * 60 * 1000)
                db.notificationDao().deleteOldNotifications(threshold)

                db.notificationDao().getAllNotifications().collectLatest { notifications ->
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
        MenuFactory.createStandardMenu(this, R.layout.bottom_profile_settings_menu) { view, dialog ->
            val switchStayIn = view.findViewById<SwitchCompat>(R.id.switchStayLoggedIn)
            val tvUsernameDisplay = view.findViewById<TextView>(R.id.tvCurrentProfileName)

            switchStayIn?.setOnCheckedChangeListener(null)

            lifecycleScope.launch {
                val currentUser = db.userDao().getCurrentUser()
                if (currentUser != null) {
                    tvUsernameDisplay?.text = "@${currentUser.username}"
                    switchStayIn?.isChecked = currentUser.isStayLoggedIn

                    switchStayIn?.setOnCheckedChangeListener { _, isChecked ->
                        lifecycleScope.launch {
                            val user = db.userDao().getCurrentUser()
                            if (user != null) {
                                val updatedUser = user.copy(isStayLoggedIn = isChecked)
                                db.userDao().updateUser(updatedUser)
                                
                                // Update globally relevant preference for next startup check
                                PrefsHelper.getEncryptedPrefs(this@ProfileActivity).edit()
                                    .putBoolean("stay_logged_in", isChecked)
                                    .apply()

                                val status = if (isChecked) "aktiviert" else "deaktiviert"
                                Toast.makeText(this@ProfileActivity, "Automatisch anmelden $status", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            }

            view.findViewById<TextView>(R.id.profOptionAuth).setOnClickListener {
                AuthSettingsBottomSheet().show(supportFragmentManager, "AuthSettingsBottomSheet")
                dialog.dismiss()
            }
            view.findViewById<TextView>(R.id.profOptionName).setOnClickListener {
                NameChangeBottomSheet().show(supportFragmentManager, "NameChangeBottomSheet")
                dialog.dismiss()
            }
            view.findViewById<TextView>(R.id.profOptionSteckbrief).setOnClickListener {
                SteckbriefBottomSheet().show(supportFragmentManager, "SteckbriefBottomSheet")
                dialog.dismiss()
            }
            view.findViewById<TextView>(R.id.profOptionPicture).setOnClickListener {
                ImageBottomSheet().show(supportFragmentManager, "ImageBottomSheet")
                dialog.dismiss()
            }
            view.findViewById<TextView>(R.id.profOptionMembership).setOnClickListener {
                startActivity(Intent(this@ProfileActivity, OwnMembershipDetailsActivity::class.java))
                dialog.dismiss()
            }
            view.findViewById<TextView>(R.id.profOptionDelete).setOnClickListener {
                showDeleteProfileConfirmation()
                dialog.dismiss()
            }
            view.findViewById<TextView>(R.id.profOptionLogout).setOnClickListener {
                showLogoutConfirmationDialog()
                dialog.dismiss()
            }
            view.findViewById<Button>(R.id.btnCloseProfSettings).setOnClickListener {
                dialog.dismiss()
            }
        }.show()
    }

    // --- RESTLICHE LOGIK (GREETING, NAV, ETC.) ---

    private fun updateGreeting() {
        val tvGreeting = findViewById<TextView>(R.id.tvGreeting)
        val sharedPref = getSharedPreferences("user_data", Context.MODE_PRIVATE)
        val fastName = sharedPref.getString("display_name", "Sportler")
        tvGreeting.text = "${getGreetingTimeText()}, $fastName"

        lifecycleScope.launch {
            val user = db.userDao().getCurrentUser()
            if (user != null) {
                tvGreeting.text = "${getGreetingTimeText()}, ${user.displayName}"
                sharedPref.edit().putString("display_name", user.displayName).apply()
            }
        }
    }

    private fun setDefaultTopBarIcon() {
        btnProfileUser.setImageResource(R.drawable.ic_person)
        btnProfileUser.setColorFilter(Color.parseColor("#888888"))
        val padding = (8 * resources.displayMetrics.density).toInt()
        btnProfileUser.setPadding(padding, padding, padding, padding)
        btnProfileUser.scaleType = ImageView.ScaleType.FIT_CENTER
    }

    private fun setupNavigation() {
        findViewById<LinearLayout>(R.id.btnNavHome).setOnClickListener { 
            if (currentActiveTabId != R.id.btnNavHome) {
                replaceFragment(HomeFragment(), R.id.btnNavHome)
            }
        }
        findViewById<LinearLayout>(R.id.btnNavTraining).setOnClickListener { 
            if (currentActiveTabId != R.id.btnNavTraining) {
                replaceFragment(TrainingFragment(), R.id.btnNavTraining)
            }
        }
        findViewById<LinearLayout>(R.id.btnNavCommunity).setOnClickListener { 
            if (currentActiveTabId != R.id.btnNavCommunity) {
                replaceFragment(CommunityFragment(), R.id.btnNavCommunity)
            }
        }
        findViewById<LinearLayout>(R.id.btnNavKiCoach).setOnClickListener { 
            if (currentActiveTabId != R.id.btnNavKiCoach) {
                replaceFragment(KiCoachFragment(), R.id.btnNavKiCoach)
            }
        }
    }

    private fun replaceFragment(fragment: Fragment, tabId: Int) {
        currentActiveTabId = tabId
        updateBottomNavigationUI()
        btnNotifications.visibility = if (tabId == R.id.btnNavHome) View.VISIBLE else View.GONE
        supportFragmentManager.beginTransaction().replace(R.id.fragment_container, fragment).commit()
    }

    private fun updateBottomNavigationUI() {
        val tabs = listOf(
            Triple(R.id.btnNavHome, R.id.ivNavHome, R.id.tvNavHome),
            Triple(R.id.btnNavTraining, R.id.ivNavTraining, R.id.tvNavTraining),
            Triple(R.id.btnNavCommunity, R.id.ivNavCommunity, R.id.tvNavCommunity),
            Triple(R.id.btnNavKiCoach, R.id.ivNavKiCoach, R.id.tvNavKiCoach)
        )
        val activeColor = ThemeHelper.getColorFromAttr(this, R.attr.selected_red)
        val inactiveColor = ThemeHelper.getColorFromAttr(this, R.attr.text_secondary)

        for (tab in tabs) {
            val iconView = findViewById<ImageView>(tab.second)
            val textView = findViewById<TextView>(tab.third)
            val color = if (tab.first == currentActiveTabId) activeColor else inactiveColor
            iconView.setColorFilter(color)
            textView.setTextColor(color)
        }
    }

    private fun getGreetingTimeText(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 6..11 -> "Guten Morgen"
            in 12..16 -> "Guten Mittag"
            in 17..21 -> "Guten Abend"
            else -> "Gute Nacht"
        }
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
            val user = db.userDao().getCurrentUser()
            if (user != null) {
                val username = user.username
                Firebase.firestore.collection("users").document(username).delete()
                    .addOnSuccessListener {
                        lifecycleScope.launch {
                            db.userDao().deleteUser(user)
                            startActivity(Intent(this@ProfileActivity, LoginActivity::class.java))
                            finishAffinity()
                        }
                    }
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
        when (target) {
            "HOME" -> replaceFragment(HomeFragment(), R.id.btnNavHome)
            "TRAINING" -> replaceFragment(TrainingFragment(), R.id.btnNavTraining)
            "COMMUNITY" -> replaceFragment(CommunityFragment(), R.id.btnNavCommunity)
            "CROWNBOT" -> replaceFragment(KiCoachFragment(), R.id.btnNavKiCoach)
        }
    }

    fun showLogoutConfirmationDialog() {
        AlertDialog.Builder(this)
            .setMessage("Möchtest du dich wirklich ausloggen?")
            .setPositiveButton("Ja") { _, _ ->
                lifecycleScope.launch {
                    val currentUser = db.userDao().getCurrentUser()
                    if (currentUser != null) {
                        // Deaktiviere isStayLoggedIn permanent beim Logout für diesen User
                        val updatedUser = currentUser.copy(isStayLoggedIn = false, isCurrent = false)
                        db.userDao().updateUser(updatedUser)
                    }
                    
                    // Auch die globale Einstellung in Prefs zurücksetzen
                    PrefsHelper.getEncryptedPrefs(this@ProfileActivity).edit().putBoolean("stay_logged_in", false).apply()

                    startActivity(Intent(this@ProfileActivity, LoginActivity::class.java))
                    finishAffinity()
                }
            }
            .setNegativeButton("Noch nicht", null).show()
    }
}