package com.example.fitnesskindv6

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.location.Geocoder
import android.location.Location
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.card.MaterialCardView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Locale

class TrainingFragment : Fragment() {

    private lateinit var db: AppDatabase
    private var btnTrainerSupportCall: View? = null
    private var cvTrainerSupportCard: MaterialCardView? = null
    private var vTrainerSupportStatusDot: View? = null

    private var lastKnownCheckedIn = false
    private var lastKnownStudioName = "Studio"
    private var pendingProximityCallback: (() -> Unit)? = null

    private val supportLocationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        pendingProximityCallback?.invoke()
    }

    companion object {
        private const val CHECKIN_ACTIVE_WINDOW_MS = 4L * 60L * 60L * 1000L
        private const val STUDIO_PROXIMITY_RADIUS_METERS = 300f
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.fragment_training, container, false)
        db = AppDatabase.getDatabase(requireContext())

        // --- Systemleisten Anpassung (Padding entfernt für Angleichung an CommunityFragment) ---
        // Wir entfernen das programmatische Padding, damit die Überschrift 
        // auf der gleichen Höhe wie im CommunityFragment (XML-basiert) startet.
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(view) { _, windowInsets ->
            windowInsets
        }

        // --- Support-Icon oben links neben „Dein Training“ (Trainer anklingeln via QR-Scan) ---
        btnTrainerSupportCall = view.findViewById(R.id.btnTrainerSupportCall)
        cvTrainerSupportCard = view.findViewById(R.id.cvTrainerSupportCard)
        vTrainerSupportStatusDot = view.findViewById(R.id.vTrainerSupportStatusDot)
        btnTrainerSupportCall?.setOnClickListener { handleTrainerSupportClick() }
        updateSupportStatusUi(isCheckedIn = false)

        // --- Klick-Listener für das neue 2x2 Grid ---
        val btnVital = view.findViewById<View>(R.id.btnVitalwerte)
        btnVital.setOnClickListener {
            val intent = Intent(requireContext(), VitalwerteActivity::class.java)
            startActivity(intent)
        }

        // Führt jetzt zu "Wettkämpfe und Kurse"
        view.findViewById<View>(R.id.btnWettkampf).setOnClickListener {
            val intent = Intent(requireContext(), WettkampfActivity::class.java)
            startActivity(intent)
        }

        view.findViewById<View>(R.id.btnTrainingsplaene).setOnClickListener {
            val intent = Intent(requireContext(), TrainingsplaeneActivity::class.java)
            startActivity(intent)
        }

        // Der Historie-Button steuert den Workout-Verlauf an (Check-In wurde hier integriert)
        val btnHistory = view.findViewById<View>(R.id.btnWorkoutHistory)
        btnHistory.setOnClickListener {
            val intent = Intent(requireContext(), WorkoutHistoryActivity::class.java)
            startActivity(intent)
        }

        lifecycleScope.launch {
            val user = db.userDao().getCurrentUser()
            if (user != null) {
                if (user.isGuest) {
                    val guestOverlay = view.findViewById<View>(R.id.guestOverlay)
                    guestOverlay.visibility = View.VISIBLE
                    view.findViewById<View>(R.id.btnOverlayLogin).setOnClickListener {
                        val intent = Intent(requireContext(), JoinActivity::class.java)
                        startActivity(intent)
                    }
                } else if (!user.isMember) {
                    btnHistory.isEnabled = false
                    btnHistory.alpha = 0.5f
                    // Vitalwerte-Sperre entfernt, damit der Screen sich ohne Störung öffnen lässt
                    btnVital.isEnabled = true
                    btnVital.alpha = 1.0f
                }
            }
            refreshCheckInStatus()
        }

        // Cloud Training-Banner live aus admin_config/global_dashboard beobachten
        val cardTrainingBanner = view.findViewById<View>(R.id.cardTrainingBanner)
        val ivTrainingBanner = view.findViewById<ImageView>(R.id.ivTrainingBanner)
        val tvTrainingBannerText = view.findViewById<TextView>(R.id.tvTrainingBannerText)
        viewLifecycleOwner.lifecycleScope.launch {
            CloudContentSyncManager.dashboardConfig.collectLatest { config ->
                val isOffline = !CloudMediaLoader.isNetworkConnected(requireContext())
                val resolvedTr = AppLanguageManager.resolveLocalizedSlotBanner(
                    config = config,
                    slotKey = "training",
                    defaultUrl = config.trainingBannerUrl,
                    defaultActive = config.trainingBannerActive,
                    defaultText = config.trainingBannerText
                )
                if (resolvedTr.active && (resolvedTr.url.isNotBlank() || resolvedTr.text.isNotBlank() || isOffline)) {
                    cardTrainingBanner.visibility = View.VISIBLE
                    if (resolvedTr.url.isNotBlank() || isOffline) {
                        ivTrainingBanner.visibility = View.VISIBLE
                        CloudMediaLoader.loadBanner(
                            imageView = ivTrainingBanner,
                            rawUrl = resolvedTr.url,
                            fallbackDrawableRes = R.drawable.logo_fitness_kind,
                            centerCrop = true
                        )
                    } else {
                        ivTrainingBanner.visibility = View.GONE
                    }
                    if (resolvedTr.text.isNotBlank()) {
                        tvTrainingBannerText.text = resolvedTr.text
                        ScriptBidiHelper.applyToTextView(tvTrainingBannerText, AppLanguageManager.getActiveLanguage())
                        tvTrainingBannerText.visibility = View.VISIBLE
                    } else {
                        tvTrainingBannerText.visibility = View.GONE
                    }
                } else {
                    cardTrainingBanner.visibility = View.GONE
                }
            }
        }

        return view
    }

    override fun onResume() {
        super.onResume()
        if (::db.isInitialized && view != null) {
            viewLifecycleOwner.lifecycleScope.launch {
                refreshCheckInStatus()
            }
        }
    }

    private fun updateSupportStatusUi(isCheckedIn: Boolean) {
        if (!isAdded) return
        val dotColor = if (isCheckedIn) Color.parseColor("#16A34A") else Color.parseColor("#6B7280")
        val strokeColor = if (isCheckedIn) Color.parseColor("#16A34A") else Color.parseColor("#4D888888")
        vTrainerSupportStatusDot?.backgroundTintList = ColorStateList.valueOf(dotColor)
        cvTrainerSupportCard?.strokeColor = strokeColor
        btnTrainerSupportCall?.contentDescription = if (isCheckedIn) {
            "Trainer rufen – QR-Code scannen (eingecheckt in $lastKnownStudioName)"
        } else {
            "Trainer rufen – bitte zuerst im Studio einchecken"
        }
    }

    private suspend fun resolveActiveCheckIn(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        // 1. Lokaler aktiver Check-In (Room)
        try {
            val active = db.checkInDao().getActiveCheckIn()
            if (active != null) {
                return@withContext true to active.studioName.ifBlank { "Studio" }
            }
        } catch (_: Exception) {}

        // 2. Cloud-Check (users/{uid}: lastCheckIn / lastCheckInTime innerhalb der letzten 4 Std.)
        try {
            val ctx = context ?: return@withContext false to "Studio"
            val sp = ctx.getSharedPreferences("user_data", Context.MODE_PRIVATE)
            val uid = FirebaseAuth.getInstance().currentUser?.uid
                ?: sp.getString("uid", null)
                ?: return@withContext false to "Studio"
            val doc = FirebaseFirestore.getInstance()
                .collection("users")
                .document(uid)
                .get()
                .await()
            if (doc.exists()) {
                val now = System.currentTimeMillis()
                val lastCheckIn = (doc.getLong("lastCheckIn") ?: 0L)
                    .coerceAtLeast(doc.getLong("lastCheckInTime") ?: 0L)
                val studio = doc.getString("lastCheckInStudio")?.trim().orEmpty()
                    .ifBlank { doc.getString("currentStudio")?.trim().orEmpty() }
                    .ifBlank { "Studio" }
                if (lastCheckIn > 0L && (now - lastCheckIn) < CHECKIN_ACTIVE_WINDOW_MS) {
                    return@withContext true to studio
                }
            }
        } catch (_: Exception) {}

        return@withContext false to "Studio"
    }

    private suspend fun refreshCheckInStatus() {
        val (checkedIn, studio) = resolveActiveCheckIn()
        lastKnownCheckedIn = checkedIn
        lastKnownStudioName = studio
        updateSupportStatusUi(checkedIn)
    }

    private fun handleTrainerSupportClick() {
        val ctx = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val user = withContext(Dispatchers.IO) { db.userDao().getCurrentUser() }
            if (user?.isGuest == true) {
                startActivity(Intent(ctx, JoinActivity::class.java))
                return@launch
            }
            val (checkedIn, studio) = resolveActiveCheckIn()
            lastKnownCheckedIn = checkedIn
            lastKnownStudioName = studio
            updateSupportStatusUi(checkedIn)

            if (!isAdded) return@launch
            if (checkedIn) {
                val intent = Intent(ctx, TrainerSupportQrScannerActivity::class.java).apply {
                    putExtra(TrainerSupportQrScannerActivity.EXTRA_STUDIO_NAME, studio)
                }
                startActivity(intent)
            } else {
                showWeHelpYouBottomSheet(ctx)
            }
        }
    }

    private fun hasLocationPermission(ctx: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    private suspend fun resolveNearbyStudioWithin300m(ctx: Context): Pair<String, Float>? = withContext(Dispatchers.IO) {
        if (!hasLocationPermission(ctx)) return@withContext null

        val fusedClient = LocationServices.getFusedLocationProviderClient(ctx)
        val userLocation: Location = (try {
            fusedClient.lastLocation.await()
                ?: fusedClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null).await()
        } catch (_: Exception) {
            null
        }) ?: return@withContext null

        val snapshot = try {
            FirebaseFirestore.getInstance().collection("studios").get().await()
        } catch (_: Exception) {
            return@withContext null
        }

        val geocoder = try {
            Geocoder(ctx, Locale.getDefault())
        } catch (_: Exception) {
            null
        }

        var bestStudio: String? = null
        var bestDistance = Float.MAX_VALUE
        val distResult = FloatArray(1)

        for (doc in snapshot.documents) {
            val name = doc.getString("name")?.trim().orEmpty()
                .ifBlank { doc.getString("studioName")?.trim().orEmpty() }
                .ifBlank { doc.id }

            var lat = (doc.get("lat") as? Number)?.toDouble()
                ?: (doc.get("latitude") as? Number)?.toDouble()
            var lng = (doc.get("lng") as? Number)?.toDouble()
                ?: (doc.get("longitude") as? Number)?.toDouble()

            if (lat == null || lng == null) {
                val address = doc.getString("address")?.trim().orEmpty()
                    .ifBlank {
                        listOfNotNull(
                            doc.getString("street")?.trim()?.takeIf { it.isNotBlank() },
                            doc.getString("zip")?.trim()?.takeIf { it.isNotBlank() },
                            doc.getString("city")?.trim()?.takeIf { it.isNotBlank() }
                        ).joinToString(" ")
                    }
                if (address.isNotBlank() && geocoder != null) {
                    try {
                        val matches = geocoder.getFromLocationName(address, 1)
                        val first = matches?.firstOrNull()
                        if (first != null) {
                            lat = first.latitude
                            lng = first.longitude
                        }
                    } catch (_: Exception) {
                    }
                }
            }

            if (lat == null || lng == null) continue

            Location.distanceBetween(userLocation.latitude, userLocation.longitude, lat, lng, distResult)
            val d = distResult[0]
            if (d <= STUDIO_PROXIMITY_RADIUS_METERS && d < bestDistance) {
                bestDistance = d
                bestStudio = name
            }
        }

        return@withContext if (bestStudio != null) bestStudio to bestDistance else null
    }

    private fun showWeHelpYouBottomSheet(ctx: Context) {
        val density = ctx.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val dialog = BottomSheetDialog(ctx)
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_bottom_sheet)
            setPadding(dp(20), dp(16), dp(20), dp(24))
        }

        // Drag handle
        val handle = View(ctx).apply {
            setBackgroundResource(R.drawable.bg_bottom_sheet_handle)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(4)
                bottomMargin = dp(18)
            }
        }
        root.addView(handle)

        val titleTv = TextView(ctx).apply {
            text = "Wir helfen Dir"
            textSize = 20f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(ctx, android.R.color.white))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
        }
        // Adjust title text color to theme primary if available
        val tvPrimary = android.util.TypedValue()
        if (ctx.theme.resolveAttribute(android.R.attr.textColorPrimary, tvPrimary, true)) {
            if (tvPrimary.resourceId != 0) {
                titleTv.setTextColor(ContextCompat.getColor(ctx, tvPrimary.resourceId))
            } else {
                titleTv.setTextColor(tvPrimary.data)
            }
        }
        root.addView(titleTv)

        // Small status item card showing recognized studio or exact fallback message
        val statusCard = MaterialCardView(ctx).apply {
            radius = dp(14).toFloat()
            cardElevation = 0f
            setCardBackgroundColor(Color.parseColor("#1A888888"))
            strokeColor = Color.parseColor("#4D888888")
            strokeWidth = dp(1)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(18) }
        }
        val statusRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        val statusDot = View(ctx).apply {
            val dotDrawable = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(Color.parseColor("#6B7280"))
            }
            background = dotDrawable
            layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply {
                marginEnd = dp(12)
            }
        }
        val statusText = TextView(ctx).apply {
            text = "Standort wird geprüft…"
            textSize = 14f
            setTextColor(titleTv.currentTextColor)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        statusRow.addView(statusDot)
        statusRow.addView(statusText)
        statusCard.addView(statusRow)
        root.addView(statusCard)

        // QR scanner button (only visible when a studio within 300 m is detected)
        val btnScanBellQr = Button(ctx).apply {
            text = "Klingel-QR scannen"
            isAllCaps = false
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.selected_red))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(48)
            ).apply { bottomMargin = dp(10) }
        }
        root.addView(btnScanBellQr)

        val btnClose = Button(ctx).apply {
            text = "Schließen"
            isAllCaps = false
            textSize = 14f
            setTextColor(titleTv.currentTextColor)
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#26888888"))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(44)
            )
            setOnClickListener { dialog.dismiss() }
        }
        root.addView(btnClose)

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val navBars = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            v.setPadding(dp(20), dp(16), dp(20), dp(24) + navBars.bottom)
            insets
        }

        dialog.setContentView(root)
        dialog.setOnShowListener {
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            if (sheet != null) {
                sheet.setBackgroundColor(Color.TRANSPARENT)
                BottomSheetBehavior.from(sheet).apply {
                    state = BottomSheetBehavior.STATE_EXPANDED
                    skipCollapsed = true
                }
            }
        }
        dialog.setOnDismissListener {
            pendingProximityCallback = null
        }
        dialog.show()

        fun showNoStudioState() {
            (statusDot.background as? android.graphics.drawable.GradientDrawable)
                ?.setColor(Color.parseColor("#6B7280"))
            statusCard.strokeColor = Color.parseColor("#4D888888")
            statusText.text = "Kein aktueller Check-In und auch nicht in der Nähe eines Studios"
            btnScanBellQr.visibility = View.GONE
        }

        fun runProximityCheck() {
            if (!isAdded || !dialog.isShowing) return
            if (!hasLocationPermission(ctx)) {
                showNoStudioState()
                return
            }
            statusText.text = "Standort wird geprüft…"
            btnScanBellQr.visibility = View.GONE

            viewLifecycleOwner.lifecycleScope.launch {
                val match = resolveNearbyStudioWithin300m(ctx)
                if (!isAdded || !dialog.isShowing) return@launch
                if (match != null) {
                    val (studioName, distanceMeters) = match
                    (statusDot.background as? android.graphics.drawable.GradientDrawable)
                        ?.setColor(Color.parseColor("#16A34A"))
                    statusCard.strokeColor = Color.parseColor("#16A34A")
                    statusText.text = "Studio erkannt: $studioName (${distanceMeters.toInt()} m)"
                    btnScanBellQr.visibility = View.VISIBLE
                    btnScanBellQr.setOnClickListener {
                        dialog.dismiss()
                        val intent = Intent(ctx, TrainerSupportQrScannerActivity::class.java).apply {
                            putExtra(TrainerSupportQrScannerActivity.EXTRA_STUDIO_NAME, studioName)
                        }
                        startActivity(intent)
                    }
                } else {
                    showNoStudioState()
                }
            }
        }

        if (hasLocationPermission(ctx)) {
            runProximityCheck()
        } else {
            pendingProximityCallback = { runProximityCheck() }
            supportLocationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }
}