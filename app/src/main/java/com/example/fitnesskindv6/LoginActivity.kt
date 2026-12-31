package com.example.fitnesskindv6

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LoginActivity : AppCompatActivity() {

    // private lateinit var btnQuickLogin: Button // Nicht mehr benötigt da CardView
    private val db by lazy { AppDatabase.getDatabase(this) }
    private var giveawayAnimator: ValueAnimator? = null

    private val locationPermissionLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) {}
    private val mapPermissionLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_login)

        CloudContentSyncManager.startRealtimeSync(this)
        observeLoginBanner()

        checkUserSession()

        val loginRoot = findViewById<View>(R.id.loginRoot)
        ViewCompat.setOnApplyWindowInsetsListener(loginRoot) { view, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
            windowInsets
        }

        val cardAnmelden = findViewById<View>(R.id.cardAnmelden)
        val cardRegistrieren = findViewById<View>(R.id.cardRegistrieren)
        val cardJoin = findViewById<View>(R.id.cardJoin)
        val cardQuickLogin = findViewById<View>(R.id.cardQuickLogin)
        val tvHilfe = findViewById<TextView>(R.id.tvHilfe)
        val btnMenu = findViewById<ImageButton>(R.id.btnMenu)
        val tvAppVersion = findViewById<TextView>(R.id.tvAppVersion)

        setupAppVersionInfo(tvAppVersion)

        cardAnmelden.setOnClickListener {
            startActivity(Intent(this, LoginFormActivity::class.java))
        }

        cardRegistrieren.setOnClickListener {
            startActivity(Intent(this, RegisterActivity::class.java))
        }

        cardJoin.setOnClickListener {
            startActivity(Intent(this, JoinActivity::class.java))
        }

        cardQuickLogin.setOnClickListener {
            handleGuestLogin()
        }

        findViewById<View>(R.id.cardGewinnspiel).setOnClickListener {
            startActivity(Intent(this, ContestActivity::class.java))
        }

        tvHilfe.setOnClickListener { showHelpBottomSheet() }
        btnMenu.setOnClickListener { showGlobalMenu() }

        val tvMenuUpdateBadge = findViewById<TextView>(R.id.tvMenuUpdateBadge)
        lifecycleScope.launch {
            AppUpdateHelper.updateState.collectLatest { st ->
                if (tvMenuUpdateBadge != null) {
                    if (st.hasUpdate && st.updateCount > 0) {
                        tvMenuUpdateBadge.text = if (st.updateCount > 99) "99+" else st.updateCount.toString()
                        tvMenuUpdateBadge.visibility = View.VISIBLE
                    } else {
                        tvMenuUpdateBadge.visibility = View.GONE
                    }
                }
            }
        }

        AppUpdateCheckWorker.syncSchedule(applicationContext)
        lifecycleScope.launch {
            AppUpdateHelper.checkForUpdatesIfStale(this@LoginActivity)
        }
        if (intent.getStringExtra("NOTIFICATION_TYPE") == "app_update") {
            AppUpdateHelper.showUpdaterDialog(this)
        }
    }

    private fun observeLoginBanner() {
        val cardLoginBanner = findViewById<View>(R.id.cardLoginBanner) ?: return
        val miniMap = findViewById<CommunityMapCanvasView>(R.id.loginMiniMap) ?: return
        val tapOverlay = findViewById<View>(R.id.loginMiniMapTapOverlay)
        val tvTitle = findViewById<TextView>(R.id.tvLoginMiniMapTitle)
        val tvNavigation = findViewById<View>(R.id.tvLoginMiniMapNavigation)
        var primaryStudioPin: CommunityMapCanvasView.MapStudioPin? = null

        miniMap.showStudios = true
        miniMap.showFriends = false
        miniMap.showHeatmap = false
        miniMap.showWeather = false
        // Standardansicht auf Deutschland / Studio-Region bis Cloud-Studios geladen sind
        miniMap.setCamera(50.85, 7.20, 11.0, notify = false)

        val openStudiosMap = View.OnClickListener {
            val intent = Intent(this, CommunityMapActivity::class.java).apply {
                putExtra(CommunityMapActivity.EXTRA_MAP_MODE, CommunityMapActivity.MODE_STUDIOS)
            }
            startActivity(intent)
        }
        cardLoginBanner.setOnClickListener(openStudiosMap)
        tapOverlay?.setOnClickListener(openStudiosMap)
        tvNavigation?.setOnClickListener(openStudiosMap)
        tvNavigation?.setOnLongClickListener {
            showGoogleMapsRedirectSheet(primaryStudioPin)
            true
        }

        lifecycleScope.launch {
            CloudContentSyncManager.mapConfig.collectLatest { cfg ->
                miniMap.setMapApiKey(cfg.apiKey)
            }
        }

        // Studios live aus Firestore laden (oeffentlich lesbar fuer Login- & Gast-Karte)
        com.google.firebase.firestore.FirebaseFirestore.getInstance()
            .collection("studios")
            .get()
            .addOnSuccessListener { snap ->
                val pins = snap.documents.mapNotNull { doc ->
                    val name = (doc.getString("name") ?: doc.id).trim()
                    if (name.isBlank()) return@mapNotNull null
                    val lat = doc.getDouble("latitude") ?: doc.getDouble("lat") ?: 0.0
                    val lng = doc.getDouble("longitude") ?: doc.getDouble("lng") ?: 0.0
                    if (lat == 0.0 && lng == 0.0) return@mapNotNull null
                    CommunityMapCanvasView.MapStudioPin(
                        key = name.lowercase(java.util.Locale.GERMAN),
                        displayName = name,
                        shortName = name.removePrefix("FitnessKind ").removePrefix("FitnessKing ").ifBlank { name },
                        address = doc.getString("address").orEmpty().trim(),
                        lat = lat,
                        lng = lng,
                        occupancy = doc.getString("occupancy").orEmpty().trim(),
                        openingHours = doc.getString("openingHours").orEmpty().trim(),
                        phone = doc.getString("phone").orEmpty().trim(),
                        googleMapsUrl = doc.getString("googleMapsUrl").orEmpty().trim(),
                        reviewUrl = doc.getString("reviewUrl").orEmpty().trim(),
                        bannerImageUrl = doc.getString("bannerImageUrl").orEmpty().trim(),
                        isFavorite = false,
                        isSelected = false,
                        updatedAt = doc.getLong("updatedAt") ?: System.currentTimeMillis()
                    )
                }
                if (pins.isNotEmpty()) {
                    primaryStudioPin = pins.first()
                    miniMap.setData(pins, emptyList(), emptyList(), "")
                    miniMap.setCamera(pins.first().lat, pins.first().lng, 12.0, notify = false)
                    tvTitle?.text = if (pins.size == 1) {
                        "${pins.first().displayName} · Karte öffnen"
                    } else {
                        "${pins.size} Studios in deiner Nähe · Karte öffnen"
                    }
                }
            }
    }

    private fun showGoogleMapsRedirectSheet(studioPin: CommunityMapCanvasView.MapStudioPin?) {
        val d = resources.displayMetrics.density
        val dialog = BottomSheetDialog(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_bottom_sheet)
            setPadding((20 * d).toInt(), (14 * d).toInt(), (20 * d).toInt(), (22 * d).toInt())
        }
        root.addView(View(this).apply {
            setBackgroundResource(R.drawable.bg_bottom_sheet_handle)
            layoutParams = LinearLayout.LayoutParams((40 * d).toInt(), (4 * d).toInt()).apply {
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                bottomMargin = (14 * d).toInt()
            }
        })
        root.addView(TextView(this).apply {
            text = "Weiterleitung zu Google Maps"
            setTextColor(Color.WHITE)
            textSize = 19f
            paint.isFakeBoldText = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (10 * d).toInt() }
        })
        val detailLine = when {
            studioPin != null && studioPin.address.isNotBlank() ->
                "Du verlässt FitnessKind und wirst zu Google Maps weitergeleitet.\n\nZiel: ${studioPin.displayName}\n${studioPin.address}"
            studioPin != null ->
                "Du verlässt FitnessKind und wirst zu Google Maps weitergeleitet.\n\nZiel: ${studioPin.displayName}"
            else ->
                "Du verlässt FitnessKind und wirst zu Google Maps weitergeleitet."
        }
        root.addView(TextView(this).apply {
            text = detailLine
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (18 * d).toInt() }
        })

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        btnRow.addView(Button(this).apply {
            text = "Abbrechen"
            isAllCaps = false
            textSize = 13.5f
            setTextColor(Color.WHITE)
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#334155"))
            minHeight = (40 * d).toInt()
            setPadding((16 * d).toInt(), (8 * d).toInt(), (16 * d).toInt(), (8 * d).toInt())
            setOnClickListener { dialog.dismiss() }
        })
        btnRow.addView(Button(this).apply {
            text = "Zu Google Maps"
            isAllCaps = false
            textSize = 13.5f
            paint.isFakeBoldText = true
            setTextColor(Color.WHITE)
            backgroundTintList = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(this@LoginActivity, R.color.selected_red))
            minHeight = (40 * d).toInt()
            setPadding((18 * d).toInt(), (8 * d).toInt(), (18 * d).toInt(), (8 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = (10 * d).toInt() }
            setOnClickListener {
                dialog.dismiss()
                val targetUrl = when {
                    studioPin != null && studioPin.googleMapsUrl.startsWith("https://", ignoreCase = true) ->
                        studioPin.googleMapsUrl
                    studioPin != null && studioPin.address.isNotBlank() ->
                        "https://www.google.com/maps/search/?api=1&query=${Uri.encode(studioPin.address)}"
                    studioPin != null ->
                        "https://www.google.com/maps/search/?api=1&query=${studioPin.lat},${studioPin.lng}"
                    else ->
                        "https://www.google.com/maps"
                }
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
                } catch (_: Exception) {
                    Toast.makeText(this@LoginActivity, "Google Maps konnte nicht geöffnet werden.", Toast.LENGTH_SHORT).show()
                }
            }
        })
        root.addView(btnRow)

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            v.setPadding((20 * d).toInt(), (14 * d).toInt(), (20 * d).toInt(), (22 * d).toInt() + navBars.bottom)
            insets
        }
        dialog.setContentView(root)
        dialog.setOnShowListener {
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            if (sheet != null) {
                sheet.setBackgroundColor(Color.TRANSPARENT)
                com.google.android.material.bottomsheet.BottomSheetBehavior.from(sheet).apply {
                    state = com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
                    skipCollapsed = true
                }
            }
        }
        dialog.show()
    }

    override fun onResume() {
        super.onResume()
        checkContestParticipation()
        lifecycleScope.launch {
            StudioCityProximityNotifier.checkAndNotifyIfNearStudio(this@LoginActivity)
        }
    }

    private fun checkContestParticipation() {
        lifecycleScope.launch {
            val db = AppDatabase.getDatabase(this@LoginActivity)
            
            // 1. Android ID (Gast-ID) prüfen
            val androidId = android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.ANDROID_ID)
            val guestIdentifier = "guest_$androidId"
            
            // 2. Aktuellen User prüfen
            val currentUser = db.userDao().getCurrentUser()
            val userIdentifier = currentUser?.uid
            
            // Prüfen ob mit dieser Android ID ODER diesem User bereits teilgenommen wurde
            val guestEntry = db.contestDao().getEntryByIdentifierAndCategory(guestIdentifier, "Your Luckynumber-Voucher")
            val userEntry = if (userIdentifier != null) {
                db.contestDao().getEntryByIdentifierAndCategory(userIdentifier, "Your Luckynumber-Voucher")
            } else null
            
            if (guestEntry != null || userEntry != null) {
                // Animation stoppen falls sie läuft
                giveawayAnimator?.cancel()
                giveawayAnimator = null
                
                // Giveaway Circle ausblenden
                findViewById<View>(R.id.cardGewinnspiel).visibility = View.GONE
                
                // Positionen der anderen Karten zurücksetzen
                val cards = listOf(
                    R.id.cardAnmelden, R.id.cardQuickLogin, 
                    R.id.cardRegistrieren, R.id.cardJoin
                )
                cards.forEach { id ->
                    val view = findViewById<View>(id)
                    view.translationX = 0f
                    view.translationY = 0f
                    view.scaleX = 1f
                    view.scaleY = 1f
                }
            } else {
                findViewById<View>(R.id.cardGewinnspiel).visibility = View.VISIBLE
                if (giveawayAnimator == null) {
                    startGiveawayPulseAnimation()
                }
            }
        }
    }

    private fun setupAppVersionInfo(textView: TextView) {
        try {
            val packageInfo = packageManager.getPackageInfo(packageName, 0)
            val installDate = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault())
                .format(java.util.Date(packageInfo.firstInstallTime))
            textView.text = "App Version: Beta $installDate"
        } catch (e: Exception) {
            textView.text = "App Version: Beta"
        }
    }

    private fun handleGuestLogin() {
        lifecycleScope.launch {
            // Lösche vorherige Gäste
            db.userDao().deleteGuests()
            
            val guestUser = User(
                uid = "T-Uid ${System.currentTimeMillis()}",
                save_username = "gast_${System.currentTimeMillis()}",
                view_username = "Gast",
                accountStatus = AccountStatus.GUEST,
                isGuest = true,
                isAdmin = false,
                userLabel = "temporary User",
                isCurrent = true,
                isMember = false
            )
            db.userDao().insertUser(guestUser)
            
            // Markiere als eingeloggt aber ohne StayLoggedIn (da temporär, rein lokal, kein Cloud-Dokument)
            // Wir nutzen hier false, damit beim nächsten App-Start checkUserSession den Gast löscht
            PrefsHelper.getEncryptedPrefs(this@LoginActivity).edit().putBoolean("stay_logged_in", false).apply()
            
            startActivity(Intent(this@LoginActivity, ProfileActivity::class.java))
            finish()
        }
    }

    private fun checkUserSession() {
        val forcedReason = intent.getStringExtra(AccountSessionMonitor.EXTRA_FORCED_LOGOUT_REASON)
        if (!forcedReason.isNullOrBlank()) {
            lifecycleScope.launch {
                db.userDao().resetCurrentUsers()
            }
            return
        }
        lifecycleScope.launch {
            val user = db.userDao().getCurrentUser()
            if (user != null) {
                if (user.isGuestAccount) {
                    // Gast beim Start immer löschen, wenn er noch da ist
                    db.userDao().deleteGuests()
                    db.userDao().resetCurrentUsers()
                } else if (user.isStayLoggedIn) {
                    startActivity(Intent(this@LoginActivity, ProfileActivity::class.java))
                    finish()
                }
            }
        }
    }



    private fun showGlobalMenu() {
        MenuHelper.showSettingsMenu(this, locationPermissionLauncher, mapPermissionLauncher)
    }

    private fun startGiveawayPulseAnimation() {
        val cardAnmelden = findViewById<View>(R.id.cardAnmelden)
        val cardQuickLogin = findViewById<View>(R.id.cardQuickLogin)
        val cardRegistrieren = findViewById<View>(R.id.cardRegistrieren)
        val cardJoin = findViewById<View>(R.id.cardJoin)
        val cardGewinnspiel = findViewById<View>(R.id.cardGewinnspiel)

        // Maximaler Ausweich-Weg der 4 Kacheln in Pixeln (entspricht ca. 6dp)
        val maxPushPx = 6f * resources.displayMetrics.density

        giveawayAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1200L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()

            addUpdateListener { animator ->
                val progress = animator.animatedValue as Float // 0.0 -> 1.0

                // 1. Mitte pulsiert von 1.0 auf 1.25 + leichte Rotation
                val centerScale = 1.0f + (0.25f * progress)
                cardGewinnspiel.scaleX = centerScale
                cardGewinnspiel.scaleY = centerScale
                cardGewinnspiel.rotation = (progress * 10f) - 5f // Rotiert zwischen -5 und +5 Grad

                // 2. Äußere 4 Karten weichen diagonal nach außen aus & federn minimal mit
                val push = maxPushPx * progress
                val cardScale = 1.0f - (0.025f * progress)

                // Oben Links (-X, -Y)
                cardAnmelden.translationX = -push
                cardAnmelden.translationY = -push
                cardAnmelden.scaleX = cardScale
                cardAnmelden.scaleY = cardScale

                // Oben Rechts (+X, -Y)
                cardQuickLogin.translationX = push
                cardQuickLogin.translationY = -push
                cardQuickLogin.scaleX = cardScale
                cardQuickLogin.scaleY = cardScale

                // Unten Links (-X, +Y)
                cardRegistrieren.translationX = -push
                cardRegistrieren.translationY = push
                cardRegistrieren.scaleX = cardScale
                cardRegistrieren.scaleY = cardScale

                // Unten Rechts (+X, +Y)
                cardJoin.translationX = push
                cardJoin.translationY = push
                cardJoin.scaleX = cardScale
                cardJoin.scaleY = cardScale
            }
            start()
        }
    }

    override fun onDestroy() {
        giveawayAnimator?.cancel()
        super.onDestroy()
    }


    private fun showHelpBottomSheet() {
        MenuFactory.createStandardMenu(this, R.layout.bottom_sheet_info_support) { view, dialog ->
            LegalTextsHelper.bindInfoSupportSheet(this, view)
            val btnClose = view.findViewById<ImageButton>(R.id.btn_close_info)
            val containerStudioCards = view.findViewById<LinearLayout>(R.id.containerStudioCards)

            val items = listOf(
                Triple(view.findViewById<LinearLayout>(R.id.headerAgb), view.findViewById<View>(R.id.contentAgb), view.findViewById<ImageView>(R.id.ivArrowAgb)),
                Triple(view.findViewById<LinearLayout>(R.id.headerPrivacy), view.findViewById<View>(R.id.contentPrivacy), view.findViewById<ImageView>(R.id.ivArrowPrivacy)),
                Triple(view.findViewById<LinearLayout>(R.id.headerHouseRules), view.findViewById<View>(R.id.contentHouseRules), view.findViewById<ImageView>(R.id.ivArrowHouseRules)),
                Triple(view.findViewById<LinearLayout>(R.id.headerImprint), view.findViewById<View>(R.id.contentImprint), view.findViewById<ImageView>(R.id.ivArrowImprint)),
                Triple(view.findViewById<LinearLayout>(R.id.headerContact), view.findViewById<View>(R.id.contentContact), view.findViewById<ImageView>(R.id.ivArrowContact))
            )

            items.forEach { (header, content, arrow) ->
                header?.setOnClickListener {
                    if (content?.visibility == View.VISIBLE) {
                        content.visibility = View.GONE
                        arrow?.setImageResource(R.drawable.ic_plus)
                    } else {
                        items.forEach {
                            it.second?.visibility = View.GONE
                            it.third?.setImageResource(R.drawable.ic_plus)
                        }
                        content?.visibility = View.VISIBLE
                        arrow?.setImageResource(R.drawable.ic_minus)

                        if (header.id == R.id.headerContact) {
                            setupContactCategory(view)
                            loadStudioContactCards(containerStudioCards)
                        }
                    }
                }
            }

            btnClose?.setOnClickListener { dialog.dismiss() }
        }.show()
    }

    private fun setupContactCategory(view: View) {
        val brand = CloudContentSyncManager.brandProfile.value
        val brandName = brand.shortName.ifBlank { "Studio" }
        val tvEmail = view.findViewById<TextView>(R.id.tvContactEmail)
        val tvWeb = view.findViewById<TextView>(R.id.tvContactWeb)

        tvEmail?.setOnClickListener {
            if (brand.email.isBlank()) {
                Toast.makeText(this, "Kontakt-E-Mail liegt noch nicht vor – bitte an das Studio wenden.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            showExitConfirmation(getString(R.string.topic_email)) {
                val intent = Intent(Intent.ACTION_SENDTO).apply {
                    data = Uri.parse("mailto:${brand.email}")
                    putExtra(Intent.EXTRA_SUBJECT, "Support Anfrage - $brandName App")
                }
                startActivity(intent)
            }
        }

        tvWeb?.setOnClickListener {
            if (brand.website.isBlank()) {
                Toast.makeText(this, "Studio-Webseite liegt noch nicht vor – bitte an das Studio wenden.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val safeUrl = if (brand.website.startsWith("http", ignoreCase = true)) brand.website else "https://${brand.website}"
            showExitConfirmation(getString(R.string.topic_web)) {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl))
                startActivity(intent)
            }
        }
    }

    private fun showExitConfirmation(topic: String, onConfirm: () -> Unit) {
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.exit_confirmation_title)
            .setMessage(getString(R.string.exit_confirmation_message, topic))
            .setPositiveButton(R.string.exit_confirmation_yes) { _, _ -> onConfirm() }
            .setNegativeButton(R.string.exit_confirmation_no, null)
            .show()
    }

    private fun loadStudioContactCards(container: LinearLayout?) {
        container?.removeAllViews()
        lifecycleScope.launch(Dispatchers.IO) {
            val studios = db.studioDao().getAllStudios()
            // In LoginActivity sind wir Gast -> A-Z Sortierung
            val sortedStudios = studios.sortedBy { it.name }

            withContext(Dispatchers.Main) {
                sortedStudios.forEach { studio ->
                    val cardView = layoutInflater.inflate(R.layout.item_studio_contact_card, container, false)
                    cardView.findViewById<TextView>(R.id.tvStudioName).text = studio.name
                    cardView.findViewById<TextView>(R.id.tvStudioAddress).text = studio.address

                    val phoneTv = cardView.findViewById<TextView>(R.id.tvPhoneNumber)
                    if (studio.phone.isNotEmpty()) {
                        phoneTv.text = getString(R.string.info_contact_phone, studio.phone)
                        phoneTv.setOnClickListener {
                            showExitConfirmation(getString(R.string.topic_call)) {
                                val intent = Intent(Intent.ACTION_DIAL).apply {
                                    data = Uri.parse("tel:${studio.phone}")
                                }
                                startActivity(intent)
                            }
                        }
                    } else {
                        phoneTv.visibility = View.GONE
                    }

                    cardView.findViewById<TextView>(R.id.btnViewOnMap).setOnClickListener {
                        showExitConfirmation(getString(R.string.topic_map)) {
                            val gmmIntentUri = Uri.parse("geo:0,0?q=${Uri.encode(studio.address)}")
                            val mapIntent = Intent(Intent.ACTION_VIEW, gmmIntentUri)
                            mapIntent.setPackage("com.google.android.apps.maps")
                            startActivity(mapIntent)
                        }
                    }

                    val reviewsBtn = cardView.findViewById<TextView>(R.id.btnReviews)
                    if (studio.reviewUrl.isNotEmpty()) {
                        reviewsBtn.setOnClickListener {
                            showExitConfirmation(getString(R.string.topic_reviews)) {
                                val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(studio.reviewUrl))
                                startActivity(browserIntent)
                            }
                        }
                    } else {
                        reviewsBtn.visibility = View.GONE
                    }
                    container?.addView(cardView)
                }
            }
        }
    }
}
