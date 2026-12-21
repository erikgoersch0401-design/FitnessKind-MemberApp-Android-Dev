package com.example.fitnesskindv6

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.fitnesskindv6.ai.CrownBotConnectionDialogHelper
import com.example.fitnesskindv6.ai.CrownBotConnectionMode
import com.example.fitnesskindv6.ai.CrownBotConnectionStore
import com.example.fitnesskindv6.ai.CrownBotVitalAdvisor
import com.example.fitnesskindv6.ai.CrownbotClient
import com.example.fitnesskindv6.ai.VitalTargets
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.google.android.material.slider.Slider
import com.google.android.material.snackbar.Snackbar
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

class VitalwerteActivity : AppCompatActivity() {

    private lateinit var healthConnectManager: HealthConnectManager
    private lateinit var crownBotClient: CrownbotClient
    private var selectedDate: ZonedDateTime = ZonedDateTime.now(ZoneId.of("Europe/Berlin"))
    private val dateFormatter = DateTimeFormatter.ofPattern("dd. MMMM yyyy", Locale.GERMAN)
    private val berlinZone: ZoneId = ZoneId.of("Europe/Berlin")

    private val vitalPrefs by lazy {
        getSharedPreferences("vital_targets_prefs", Context.MODE_PRIVATE)
    }

    private val requestPermissions = registerForActivityResult<Set<String>, Set<String>>(
        PermissionController.createRequestPermissionResultContract()
    ) { granted: Set<String> ->
        findViewById<View>(R.id.syncLoader)?.visibility = View.GONE
        findViewById<Button>(R.id.btnStartSync)?.visibility = View.VISIBLE
        findViewById<TextView>(R.id.tvSyncHint)?.visibility = View.VISIBLE

        if (granted.isNotEmpty()) {
            completeSync(pendingSyncAppName)
            isSyncingWithHealthConnect = false
            if (!granted.containsAll(healthConnectManager.permissions)) {
                Toast.makeText(this, "Health Connect verbunden (teilweise Berechtigungen aktiv).", Toast.LENGTH_SHORT).show()
            }
        } else {
            isSyncingWithHealthConnect = true
            Snackbar.make(
                findViewById(android.R.id.content),
                "Health Connect Zugriff erforderlich. Bitte aktiviere die Berechtigungen fuer 'FitnessKind'.",
                Snackbar.LENGTH_LONG
            )
                .setAction("Einstellungen") { openHealthConnectSettings() }
                .show()
            showSyncOverlay()
        }
    }

    // Nutzer-Ziele (lokal gespeichert, KEINE simulierten Messwerte!)
    private var targetHeartRate = 75
    private var targetSteps = 10000
    private var targetCalories = 2500
    private var targetSleep = 8.0f
    private var targetDrink = 2.5f
    private var targetWeight = 75f
    private var weightMode = "Halten"

    // Echter Health-Connect-Stand (null = keine Daten, niemals Platzhalter)
    private var latestSnapshot: RealHealthSnapshot? = null
    private var isDataSynced = false
    private var syncedAppName = "Health Connect"
    private var isSyncingWithHealthConnect = false
    private var pendingSyncAppName = "Health Connect"

    private lateinit var vitalElements: Map<String, VitalUI>
    private lateinit var vitalCardsByKey: Map<String, LinearLayout>
    private lateinit var db: AppDatabase
    private var currentUser: User? = null
    private var minDate: ZonedDateTime? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_vitalwerte)

        db = AppDatabase.getDatabase(this)
        healthConnectManager = HealthConnectManager(this)
        crownBotClient = CrownbotClient(getString(R.string.gemini_api_key), db, applicationContext)

        loadSavedTargets()

        val topHotbar = findViewById<View>(R.id.topHotbar)
        ViewCompat.setOnApplyWindowInsetsListener(topHotbar) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(v.paddingLeft, systemBars.top, v.paddingRight, v.paddingBottom)
            val lp = v.layoutParams
            lp.height = (64 * resources.displayMetrics.density).toInt() + systemBars.top
            v.layoutParams = lp
            insets
        }

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<ImageButton>(R.id.btnVitalInfo).setOnClickListener { showLegendDialog() }

        setupVitals()
        setupCrownBotControls()
        checkSyncStatus()

        val timestamp = intent.getLongExtra("selected_timestamp", -1L)
        if (timestamp != -1L) {
            selectedDate = ZonedDateTime.ofInstant(Instant.ofEpochMilli(timestamp), berlinZone)
                .truncatedTo(ChronoUnit.DAYS)
        }

        setupDateSelection()

        findViewById<Button>(R.id.btnStartSync).setOnClickListener { startHealthSyncProcess() }
        findViewById<TextView>(R.id.tvSyncHint).setOnClickListener { startHealthSyncProcess() }
        findViewById<Button>(R.id.btnOpenHealthConnectEmpty).setOnClickListener { openHealthConnectSettings() }
        findViewById<Button>(R.id.btnRefreshVitalsEmpty).setOnClickListener { refreshDataForSelectedDate() }
    }

    override fun onResume() {
        super.onResume()
        crownBotClient.reloadConnectionSettings()
        updateCrownBotModeBadge()

        if (isSyncingWithHealthConnect) {
            lifecycleScope.launch {
                val granted = healthConnectManager.getGrantedPermissions()
                if (granted.isNotEmpty()) {
                    completeSync(pendingSyncAppName)
                    isSyncingWithHealthConnect = false
                }
            }
        } else if (isDataSynced) {
            lifecycleScope.launch {
                fetchRealHealthDataAndRender()
            }
        }
    }

    private fun loadSavedTargets() {
        targetHeartRate = vitalPrefs.getInt("target_hr", 75)
        targetSteps = vitalPrefs.getInt("target_steps", 10000)
        targetCalories = vitalPrefs.getInt("target_cal", 2500)
        targetSleep = vitalPrefs.getFloat("target_sleep", 8.0f)
        targetDrink = vitalPrefs.getFloat("target_drink", 2.5f)
        targetWeight = vitalPrefs.getFloat("target_weight", 75f)
        weightMode = vitalPrefs.getString("weight_mode", "Halten") ?: "Halten"
    }

    private fun saveTargets() {
        vitalPrefs.edit()
            .putInt("target_hr", targetHeartRate)
            .putInt("target_steps", targetSteps)
            .putInt("target_cal", targetCalories)
            .putFloat("target_sleep", targetSleep)
            .putFloat("target_drink", targetDrink)
            .putFloat("target_weight", targetWeight)
            .putString("weight_mode", weightMode)
            .apply()
    }

    private fun currentTargets(): VitalTargets = VitalTargets(
        heartRateBpm = targetHeartRate,
        steps = targetSteps,
        caloriesKcal = targetCalories,
        sleepHours = targetSleep,
        hydrationLiters = targetDrink,
        weightKg = targetWeight,
        weightMode = weightMode
    )

    private fun setupCrownBotControls() {
        updateCrownBotModeBadge()

        findViewById<Button>(R.id.btnCrownBotConnectConfig).setOnClickListener {
            CrownBotConnectionDialogHelper.show(
                context = this,
                lifecycleScope = lifecycleScope,
                crownbotClient = crownBotClient
            ) { updated ->
                updateCrownBotModeBadge()
                Toast.makeText(this, "CrownBot Modus aktiv: ${updated.mode.displayName}", Toast.LENGTH_SHORT).show()
                latestSnapshot?.let { renderCrownBotVitalSection(it, triggerLiveAi = false) }
            }
        }

        findViewById<Button>(R.id.btnCrownBotRefreshTips).setOnClickListener {
            val snap = latestSnapshot
            if (snap == null || !snap.hasAnyRealData) {
                Toast.makeText(this, "Noch keine echten Health-Connect-Werte fuer diesen Tag vorhanden.", Toast.LENGTH_SHORT).show()
            } else {
                renderCrownBotVitalSection(snap, triggerLiveAi = true)
            }
        }

        findViewById<Button>(R.id.btnAskCrownBotVitals).setOnClickListener {
            val snap = latestSnapshot
            val prompt = if (snap != null) {
                CrownBotVitalAdvisor.buildChatPrompt(snap, currentTargets())
            } else {
                "Erklaere mir bitte, welche Vitalwerte fuer einen gesunden Lebensstil wichtig sind."
            }
            val intent = Intent(this, ProfileActivity::class.java).apply {
                putExtra("NAVIGATE_TO", "CROWNBOT")
                putExtra("EXTRA_CROWNBOT_PROMPT", prompt)
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            startActivity(intent)
        }
    }

    private fun updateCrownBotModeBadge() {
        val cfg = CrownBotConnectionStore.load(this)
        val badge = findViewById<TextView>(R.id.tvCrownBotModeBadge)
        badge.text = when (cfg.mode) {
            CrownBotConnectionMode.INTERN_CLOUD -> "Modus: InternCloud (FitnessKind)"
            CrownBotConnectionMode.CLOUD_API_KEY -> {
                val keyState = if (cfg.apiKey.isBlank()) "kein Key" else cfg.effectiveModel
                "Modus: Cloud API-Key (${cfg.provider.displayName} · $keyState)"
            }
            CrownBotConnectionMode.LOCAL_DEVICE -> "Modus: Lokal (nur dieses Geraet)"
        }
    }

    private fun checkSyncStatus() {
        lifecycleScope.launch {
            currentUser = db.userDao().getCurrentUser()
            val granted = healthConnectManager.getGrantedPermissions()
            val userSynced = currentUser?.isVitalSynced == true

            if (userSynced && granted.isNotEmpty()) {
                isDataSynced = true
                syncedAppName = currentUser?.vitalSyncedApp ?: "Health Connect"
                showVitalsUI()
                fetchRealHealthDataAndRender()
            } else if (granted.isNotEmpty() && currentUser != null) {
                completeSync("Health Connect")
            } else {
                isDataSynced = false
                showSyncOverlay()
            }
        }
    }

    private fun setupDateSelection() {
        val btnPrev = findViewById<ImageButton>(R.id.btnPrevDay)
        val btnNext = findViewById<ImageButton>(R.id.btnNextDay)

        updateDateDisplay()

        btnPrev.setOnClickListener {
            val newDate = selectedDate.minusDays(1)
            if (minDate == null || !newDate.isBefore(minDate)) {
                selectedDate = newDate
                updateDateDisplay()
                refreshDataForSelectedDate()
            }
        }

        btnNext.setOnClickListener {
            val newDate = selectedDate.plusDays(1)
            if (!newDate.isAfter(ZonedDateTime.now(berlinZone).truncatedTo(ChronoUnit.DAYS))) {
                selectedDate = newDate
                updateDateDisplay()
                refreshDataForSelectedDate()
            }
        }
    }

    private fun updateDateDisplay() {
        val tvSelectedDate = findViewById<TextView>(R.id.tvSelectedDate)
        val btnPrev = findViewById<ImageButton>(R.id.btnPrevDay)
        val btnNext = findViewById<ImageButton>(R.id.btnNextDay)
        val today = ZonedDateTime.now(berlinZone).truncatedTo(ChronoUnit.DAYS)
        val target = selectedDate.truncatedTo(ChronoUnit.DAYS)

        tvSelectedDate.text = when {
            target.isEqual(today) -> "Heute"
            target.isEqual(today.minusDays(1)) -> "Gestern"
            else -> selectedDate.format(dateFormatter)
        }

        btnNext.isEnabled = !target.isEqual(today)
        btnNext.alpha = if (btnNext.isEnabled) 1.0f else 0.3f

        btnPrev.isEnabled = minDate == null || !target.isEqual(minDate!!.truncatedTo(ChronoUnit.DAYS))
        btnPrev.alpha = if (btnPrev.isEnabled) 1.0f else 0.3f
    }

    private fun refreshDataForSelectedDate() {
        lifecycleScope.launch {
            if (isDataSynced) {
                fetchRealHealthDataAndRender()
            }
        }
    }

    private suspend fun fetchRealHealthDataAndRender() {
        if (minDate == null) {
            minDate = healthConnectManager.getHealthConnectStartDate()
            updateDateDisplay()
        }

        val snapshot = healthConnectManager.readRealSnapshotForDay(selectedDate)
        latestSnapshot = snapshot

        if (snapshot.grantedPermissions.isEmpty()) {
            isDataSynced = false
            showSyncOverlay()
            return
        }

        if (snapshot.detectedSources.isNotEmpty()) {
            syncedAppName = snapshot.detectedSources.joinToString(", ")
        }

        renderRealSnapshotUI(snapshot)
        renderCrownBotVitalSection(snapshot, triggerLiveAi = false)
        syncSnapshotToCloudIfAllowed(snapshot)
    }

    /**
     * Synchronisiert den echten Health-Connect-Stand (ohne Simulationen) in den Nutzer-Account,
     * sofern CrownBot nicht im reinen Lokal-Modus läuft. So sehen WebApp & Windows Member App
     * dieselben echten Werte.
     */
    private fun syncSnapshotToCloudIfAllowed(snapshot: RealHealthSnapshot) {
        val cfg = CrownBotConnectionStore.load(this)
        if (cfg.mode == CrownBotConnectionMode.LOCAL_DEVICE) return
        val uid = currentUser?.uid?.takeIf { it.isNotBlank() } ?: return
        val isToday = selectedDate.truncatedTo(ChronoUnit.DAYS)
            .isEqual(ZonedDateTime.now(berlinZone).truncatedTo(ChronoUnit.DAYS))
        if (!isToday) return

        val metricsPayload = hashMapOf<String, Any>()
        snapshot.metrics.forEach { (key, reading) ->
            metricsPayload[key] = hashMapOf(
                "key" to reading.key,
                "label" to reading.label,
                "value" to reading.value,
                "formattedValue" to reading.formattedValue,
                "unit" to reading.unit,
                "sourceApp" to reading.sourceApp,
                "measuredAtMillis" to reading.measuredAtMillis,
                "windowStartMillis" to reading.windowStartMillis,
                "sourceBreakdown" to reading.sourceBreakdown,
                "isFallbackLatest" to reading.isFallbackLatest
            )
        }

        val docPayload = hashMapOf(
            "dateIso" to snapshot.dateIso,
            "syncedAtMillis" to snapshot.syncedAtMillis,
            "deviceModel" to "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
            "detectedSources" to snapshot.detectedSources,
            "metrics" to metricsPayload,
            "metricCount" to snapshot.metrics.size
        )

        Firebase.firestore
            .collection("users")
            .document(uid)
            .collection("vital_snapshots")
            .document("latest")
            .set(docPayload)
    }

    private fun renderRealSnapshotUI(snapshot: RealHealthSnapshot) {
        val tvStatus = findViewById<TextView>(R.id.tvVitalDataStatus)
        val tvError = findViewById<TextView>(R.id.tvVitalErrorBanner)
        val emptyCard = findViewById<LinearLayout>(R.id.llNoRealVitalsCard)
        val dynamicGrid = findViewById<LinearLayout>(R.id.llDynamicVitalsGrid)
        val pool = findViewById<LinearLayout>(R.id.llVitalCardPool)
        val extraContainer = findViewById<LinearLayout>(R.id.llExtraRealMetrics)

        val syncTime = CrownBotConnectionStore.formatBerlinTimestamp(snapshot.syncedAtMillis)
        val sourceStr = if (snapshot.detectedSources.isNotEmpty()) snapshot.detectedSources.joinToString(", ") else "Health Connect"
        tvStatus.text = "Quelle: $sourceStr · Abruf: $syncTime · ${snapshot.metrics.size} echte Messwerte"

        if (!snapshot.errorMessage.isNullOrBlank()) {
            tvError.visibility = View.VISIBLE
            tvError.text = "Hinweis / Lesefehler: ${snapshot.errorMessage}"
        } else {
            tvError.visibility = View.GONE
        }

        // Alle 6 Kreis-Karten sauber zurück in den Pool lösen
        vitalCardsByKey.values.forEach { card ->
            (card.parent as? ViewGroup)?.removeView(card)
            card.visibility = View.GONE
            pool.addView(card)
        }
        dynamicGrid.removeAllViews()
        extraContainer.removeAllViews()

        // Nur tatsächlich vorliegende echte Kreis-Werte befüllen & sichtbar machen
        val visibleCircleCards = mutableListOf<Pair<String, LinearLayout>>()
        val circleKeys = listOf(
            HealthConnectManager.KEY_HEART_RATE,
            HealthConnectManager.KEY_WEIGHT,
            HealthConnectManager.KEY_CALORIES,
            HealthConnectManager.KEY_SLEEP,
            HealthConnectManager.KEY_STEPS,
            HealthConnectManager.KEY_HYDRATION
        )

        for (key in circleKeys) {
            val reading = snapshot.metrics[key] ?: continue
            val card = vitalCardsByKey[key] ?: continue
            bindCircleCard(key, reading)
            (card.parent as? ViewGroup)?.removeView(card)
            card.visibility = View.VISIBLE
            visibleCircleCards.add(key to card)
        }

        // Sichtbare Karten lückenlos in 2-Spalten-Reihen anordnen
        val density = resources.displayMetrics.density
        var index = 0
        while (index < visibleCircleCards.size) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    if (index > 0) topMargin = (12 * density).toInt()
                }
                weightSum = if (index + 1 < visibleCircleCards.size) 2f else 1f
            }

            val firstCard = visibleCircleCards[index].second
            firstCard.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            row.addView(firstCard)

            if (index + 1 < visibleCircleCards.size) {
                val secondCard = visibleCircleCards[index + 1].second
                secondCard.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                row.addView(secondCard)
            }

            dynamicGrid.addView(row)
            index += 2
        }

        // Zusätzliche echte Messwerte (Ruhepuls, Blutsauerstoff, Distanz – nur wenn real vorhanden)
        val extraKeys = listOf(
            HealthConnectManager.KEY_RESTING_HEART_RATE,
            HealthConnectManager.KEY_SPO2,
            HealthConnectManager.KEY_DISTANCE
        )
        val extraReadings = extraKeys.mapNotNull { snapshot.metrics[it] }
        if (extraReadings.isNotEmpty()) {
            extraContainer.visibility = View.VISIBLE
            for (reading in extraReadings) {
                extraContainer.addView(buildExtraMetricRow(reading))
            }
        } else {
            extraContainer.visibility = View.GONE
        }

        emptyCard.visibility = if (snapshot.hasAnyRealData) View.GONE else View.VISIBLE
    }

    private fun bindCircleCard(key: String, reading: VitalMetricReading) {
        when (key) {
            HealthConnectManager.KEY_HEART_RATE -> {
                val ui = vitalElements["Herzschlag"] ?: return
                val bpm = reading.value.toInt()
                val progress = ((bpm.toFloat() / targetHeartRate.toFloat()) * 100f).toInt().coerceIn(0, 100)
                ui.valueText.text = "$bpm BPM"
                ui.targetText?.text = "Ziel: $targetHeartRate BPM"
                updateCircleColor(ui.progress, progress)
                animateSingleIndicator(ui.progress, progress)
            }
            HealthConnectManager.KEY_STEPS -> {
                val ui = vitalElements["Schritte"] ?: return
                val steps = reading.value.toInt()
                val progress = ((steps.toFloat() / targetSteps.toFloat()) * 100f).toInt().coerceIn(0, 100)
                ui.valueText.text = String.format(Locale.GERMAN, "%,d", steps)
                ui.targetText?.text = "Ziel: $targetSteps"
                updateCircleColor(ui.progress, progress)
                animateSingleIndicator(ui.progress, progress)
            }
            HealthConnectManager.KEY_CALORIES -> {
                val ui = vitalElements["Kalorien"] ?: return
                val kcal = reading.value.toInt()
                val progress = ((kcal.toFloat() / targetCalories.toFloat()) * 100f).toInt().coerceIn(0, 100)
                ui.valueText.text = "$kcal kcal"
                ui.targetText?.text = "Ziel: $targetCalories kcal"
                updateCircleColor(ui.progress, progress)
                animateSingleIndicator(ui.progress, progress)
            }
            HealthConnectManager.KEY_SLEEP -> {
                val ui = vitalElements["Schlaf"] ?: return
                val hours = reading.value.toFloat()
                val progress = ((hours / targetSleep) * 100f).toInt().coerceIn(0, 100)
                ui.valueText.text = String.format(Locale.GERMAN, "%.1f h", hours)
                ui.targetText?.text = String.format(Locale.GERMAN, "Ziel: %.1f h", targetSleep)
                updateCircleColor(ui.progress, progress)
                animateSingleIndicator(ui.progress, progress)
            }
            HealthConnectManager.KEY_HYDRATION -> {
                val ui = vitalElements["Trinken"] ?: return
                val liters = reading.value.toFloat()
                val progress = ((liters / targetDrink) * 100f).toInt().coerceIn(0, 100)
                ui.valueText.text = String.format(Locale.GERMAN, "%.2f L", liters)
                ui.targetText?.text = String.format(Locale.GERMAN, "Ziel: %.1f L", targetDrink)
                updateCircleColor(ui.progress, progress)
                animateSingleIndicator(ui.progress, progress)
            }
            HealthConnectManager.KEY_WEIGHT -> {
                val ui = vitalElements["Gewicht"] ?: return
                val kg = reading.value.toFloat()
                ui.valueText.text = String.format(Locale.GERMAN, "%.1f kg", kg)
                ui.targetText?.text = String.format(Locale.GERMAN, "Ziel: %.0f kg", targetWeight)
                ui.modeTagText?.visibility = View.VISIBLE
                ui.modeTagText?.text = "| $weightMode"
                when (weightMode) {
                    "Abnehmen" -> ui.modeTagText?.setTextColor(Color.parseColor("#4CAF50"))
                    "Aufbau" -> ui.modeTagText?.setTextColor(Color.parseColor("#2196F3"))
                    else -> ui.modeTagText?.setTextColor(Color.GRAY)
                }
                val diff = kotlin.math.abs(kg - targetWeight)
                val progress = (100 - (diff * 5f).toInt()).coerceIn(15, 100)
                updateCircleColor(ui.progress, progress)
                animateSingleIndicator(ui.progress, progress)
            }
        }
        updateCircleCardMetaTimestamp(key, reading)
    }

    private fun updateCircleCardMetaTimestamp(key: String, reading: VitalMetricReading) {
        val card = vitalCardsByKey[key] ?: return
        val density = resources.displayMetrics.density
        val tagName = "vital_card_meta_tv"
        val metaTv = (card.findViewWithTag<TextView>(tagName)) ?: TextView(this).apply {
            tag = tagName
            gravity = Gravity.CENTER_HORIZONTAL
            textSize = 10.5f
            setPadding((6 * density).toInt(), (4 * density).toInt(), (6 * density).toInt(), (2 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            card.addView(this)
        }

        val nowBerlin = ZonedDateTime.now(berlinZone)
        val snapDateIso = latestSnapshot?.dateIso ?: selectedDate.format(DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.GERMANY))
        val lagMin = CrownBotVitalAdvisor.computeSyncLagMinutes(reading, snapDateIso, nowBerlin)
        val timeLabel = if (reading.isFallbackLatest) {
            CrownBotConnectionStore.formatBerlinTimestamp(reading.measuredAtMillis)
        } else {
            CrownBotConnectionStore.formatBerlinTimeOnly(reading.measuredAtMillis)
        }
        val showLag = lagMin >= 45L && key in setOf(
            HealthConnectManager.KEY_STEPS,
            HealthConnectManager.KEY_CALORIES,
            HealthConnectManager.KEY_HEART_RATE
        )
        metaTv.text = if (showLag) {
            "Stand: $timeLabel · ${reading.sourceApp}\nSync vor ${CrownBotVitalAdvisor.formatLagDuration(lagMin)}"
        } else {
            "Stand: $timeLabel · ${reading.sourceApp}"
        }
        metaTv.setTextColor(Color.parseColor(if (showLag) "#F59E0B" else "#94A3B8"))
    }

    private fun buildExtraMetricRow(reading: VitalMetricReading): View {
        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#18202C"))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.parseColor("#334155"))
            }
        }

        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        left.addView(TextView(this).apply {
            text = reading.label
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
        })
        left.addView(TextView(this).apply {
            val timeStr = CrownBotConnectionStore.formatBerlinTimestamp(reading.measuredAtMillis)
            text = "Quelle: ${reading.sourceApp} · $timeStr"
            textSize = 11f
            setTextColor(Color.parseColor("#94A3B8"))
        })

        val rightVal = TextView(this).apply {
            text = reading.formattedValue
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.parseColor("#38BDF8"))
        }

        row.addView(left)
        row.addView(rightVal)
        return row
    }

    private fun renderCrownBotVitalSection(snapshot: RealHealthSnapshot, triggerLiveAi: Boolean) {
        updateCrownBotModeBadge()
        val tvSummary = findViewById<TextView>(R.id.tvCrownBotVitalSummary)
        val tvErr = findViewById<TextView>(R.id.tvCrownBotVitalError)
        val container = findViewById<LinearLayout>(R.id.llCrownBotInsightsContainer)
        val btnRefresh = findViewById<Button>(R.id.btnCrownBotRefreshTips)

        val report = CrownBotVitalAdvisor.buildReport(snapshot, currentTargets())
        tvSummary.text = "${report.headline}\n${report.summary}\n${report.sourceLabel}"
        tvErr.visibility = View.GONE
        container.removeAllViews()

        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        for (insight in report.insights) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#111827"))
                    cornerRadius = dp(10).toFloat()
                    setStroke(dp(1), Color.parseColor("#2A3446"))
                }
            }

            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            topRow.addView(TextView(this).apply {
                text = "${insight.metricLabel}: ${insight.measuredDisplay}"
                textSize = 14f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            topRow.addView(TextView(this).apply {
                text = insight.statusLabel
                textSize = 11f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(Color.parseColor(insight.statusColorHex))
                setPadding(dp(8), dp(3), dp(8), dp(3))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1E293B"))
                    cornerRadius = dp(6).toFloat()
                }
            })
            card.addView(topRow)

            card.addView(TextView(this).apply {
                text = insight.sourceAndTime
                textSize = 11f
                setTextColor(Color.parseColor("#94A3B8"))
                setPadding(0, dp(3), 0, dp(6))
            })

            card.addView(TextView(this).apply {
                text = "Bedeutung fuer deinen Lebensstil: ${insight.lifestyleMeaning}"
                textSize = 12.5f
                setTextColor(Color.parseColor("#CBD5E1"))
                setPadding(0, 0, 0, dp(5))
            })

            card.addView(TextView(this).apply {
                text = "CrownBot Tipp: ${insight.concreteTip}"
                textSize = 12.5f
                setTextColor(Color.parseColor("#E2E8F0"))
                setTypeface(null, android.graphics.Typeface.BOLD)
            })

            container.addView(card)
        }

        if (triggerLiveAi && snapshot.hasAnyRealData) {
            btnRefresh.isEnabled = false
            btnRefresh.text = "Analysiere..."
            lifecycleScope.launch {
                val (summaryText, warningText) = crownBotClient.generateVitalCoachingSummary(snapshot, currentTargets())
                tvSummary.text = summaryText
                if (!warningText.isNullOrBlank()) {
                    tvErr.visibility = View.VISIBLE
                    tvErr.text = warningText
                } else {
                    tvErr.visibility = View.GONE
                }
                btnRefresh.isEnabled = true
                btnRefresh.text = "Live-Analyse"
            }
        }
    }

    private fun openHealthConnectSettings() {
        try {
            startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
        } catch (_: Exception) {
            Toast.makeText(this, "Health Connect Einstellungen konnten nicht geoeffnet werden.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showVitalsUI() {
        findViewById<View>(R.id.syncOverlay).visibility = View.GONE
        findViewById<View>(R.id.scrollVitals).visibility = View.VISIBLE
    }

    private fun showSyncOverlay() {
        findViewById<View>(R.id.syncOverlay).visibility = View.VISIBLE
        findViewById<View>(R.id.scrollVitals).visibility = View.GONE

        val tvSyncHint = findViewById<TextView>(R.id.tvSyncHint)
        val btnStartSync = findViewById<Button>(R.id.btnStartSync)

        tvSyncHint.text = "Verbinde Health Connect, um ausschliesslich deine echten Vitalwerte zu sehen und persoenliche Lebensstil-Tipps von CrownBot zu erhalten."
        btnStartSync.visibility = View.VISIBLE
        btnStartSync.text = "Jetzt Verbinden"
        btnStartSync.setOnClickListener { startHealthSyncProcess() }
    }

    private fun startHealthSyncProcess(appName: String = "Health Connect") {
        pendingSyncAppName = appName
        val btnSync = findViewById<Button>(R.id.btnStartSync)
        val tvHint = findViewById<TextView>(R.id.tvSyncHint)
        val loader = findViewById<View>(R.id.syncLoader)

        tvHint.visibility = View.GONE
        btnSync.visibility = View.GONE
        loader.visibility = View.VISIBLE

        lifecycleScope.launch {
            val availabilityStatus = try {
                HealthConnectClient.getSdkStatus(this@VitalwerteActivity)
            } catch (_: Exception) {
                HealthConnectClient.SDK_UNAVAILABLE
            }

            when (availabilityStatus) {
                HealthConnectClient.SDK_UNAVAILABLE -> {
                    loader.visibility = View.GONE
                    btnSync.visibility = View.VISIBLE
                    tvHint.visibility = View.VISIBLE
                    showErrorDialog(
                        "Health Connect nicht verfuegbar",
                        "Health Connect ist auf diesem Geraet nicht verfuegbar. Bitte installiere die Health Connect App aus dem Play Store."
                    )
                    return@launch
                }
                HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> {
                    loader.visibility = View.GONE
                    btnSync.visibility = View.VISIBLE
                    tvHint.visibility = View.VISIBLE
                    showErrorDialog(
                        "Update erforderlich",
                        "Fuer Health Connect ist ein Update erforderlich. Bitte aktualisiere die App im Play Store.",
                        true
                    )
                    return@launch
                }
            }

            val currentGranted = healthConnectManager.getGrantedPermissions()
            if (currentGranted.isNotEmpty()) {
                completeSync(appName)
                loader.visibility = View.GONE
                btnSync.visibility = View.VISIBLE
                return@launch
            }

            AlertDialog.Builder(this@VitalwerteActivity)
                .setTitle("Health Connect Verbindung")
                .setMessage("1. Klicke auf 'Weiter'\n2. Waehle 'FitnessKind' in der Liste aus\n3. Aktiviere die gewuenschten Leseberechtigungen\n\nFitnessKind zeigt anschliessend nur echte vorhandene Messwerte ohne Simulationen an.")
                .setPositiveButton("Weiter") { _, _ ->
                    try {
                        requestPermissions.launch(healthConnectManager.permissions)
                    } catch (_: Exception) {
                        loader.visibility = View.GONE
                        btnSync.visibility = View.VISIBLE
                        tvHint.visibility = View.VISIBLE
                        Toast.makeText(this@VitalwerteActivity, "Fehler beim Starten der Anfrage", Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton("Abbrechen") { _, _ ->
                    loader.visibility = View.GONE
                    btnSync.visibility = View.VISIBLE
                    tvHint.visibility = View.VISIBLE
                }
                .setCancelable(false)
                .show()
        }
    }

    private fun showErrorDialog(title: String, message: String, isUpdate: Boolean = false) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(if (isUpdate) "Update" else "Installieren") { _, _ ->
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata"))
                try {
                    startActivity(intent)
                } catch (_: Exception) {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata")))
                }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun completeSync(appName: String) {
        lifecycleScope.launch {
            currentUser?.let { user ->
                val updatedUser = user.copy(
                    isVitalSynced = true,
                    vitalSyncedApp = appName
                )
                db.userDao().updateUser(updatedUser)
                currentUser = updatedUser
            }

            isDataSynced = true
            syncedAppName = appName
            showVitalsUI()
            fetchRealHealthDataAndRender()
            Toast.makeText(this@VitalwerteActivity, "Verbunden mit $appName – echte Werte geladen.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun triggerInitialSync(appName: String) {
        AlertDialog.Builder(this)
            .setTitle("$appName verbinden")
            .setMessage("FitnessKind nutzt Health Connect als sichere Schnittstelle fuer $appName.\n\n1. Stelle sicher, dass $appName Daten an Health Connect freigibt.\n2. Erlaube FitnessKind im naechsten Schritt den Lesezugriff.")
            .setPositiveButton("Weiter") { _, _ -> startHealthSyncProcess(appName) }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun setupVitals() {
        vitalElements = mapOf(
            "Herzschlag" to VitalUI(findViewById(R.id.progressHeart), findViewById(R.id.tvValHeart), findViewById(R.id.tvTargetHeart), null, targetHeartRate, "BPM"),
            "Gewicht" to VitalUI(findViewById(R.id.progressWeight), findViewById(R.id.tvValWeight), findViewById(R.id.tvTargetWeight), findViewById(R.id.tvWeightModeTag), targetWeight.toInt(), "kg"),
            "Kalorien" to VitalUI(findViewById(R.id.progressCalories), findViewById(R.id.tvValCalories), findViewById(R.id.tvTargetCalories), null, targetCalories, "kcal"),
            "Schlaf" to VitalUI(findViewById(R.id.progressSleep), findViewById(R.id.tvValSleep), findViewById(R.id.tvTargetSleep), null, targetSleep.toInt(), "h"),
            "Schritte" to VitalUI(findViewById(R.id.progressSteps), findViewById(R.id.tvValSteps), findViewById(R.id.tvTargetSteps), null, targetSteps, ""),
            "Trinken" to VitalUI(findViewById(R.id.progressDrink), findViewById(R.id.tvValDrink), findViewById(R.id.tvTargetDrink), null, targetDrink.toInt(), "L")
        )

        vitalCardsByKey = mapOf(
            HealthConnectManager.KEY_HEART_RATE to findViewById(R.id.btnVitalHeart),
            HealthConnectManager.KEY_WEIGHT to findViewById(R.id.btnVitalWeight),
            HealthConnectManager.KEY_CALORIES to findViewById(R.id.btnVitalCalories),
            HealthConnectManager.KEY_SLEEP to findViewById(R.id.btnVitalSleep),
            HealthConnectManager.KEY_STEPS to findViewById(R.id.btnVitalSteps),
            HealthConnectManager.KEY_HYDRATION to findViewById(R.id.btnVitalDrink)
        )

        val clickMap = mapOf(
            R.id.btnVitalHeart to ("Herzschlag" to HealthConnectManager.KEY_HEART_RATE),
            R.id.btnVitalSleep to ("Schlaf" to HealthConnectManager.KEY_SLEEP),
            R.id.btnVitalCalories to ("Kalorien" to HealthConnectManager.KEY_CALORIES),
            R.id.btnVitalWeight to ("Gewicht" to HealthConnectManager.KEY_WEIGHT),
            R.id.btnVitalSteps to ("Schritte" to HealthConnectManager.KEY_STEPS),
            R.id.btnVitalDrink to ("Trinken" to HealthConnectManager.KEY_HYDRATION)
        )

        for ((id, meta) in clickMap) {
            findViewById<LinearLayout>(id).setOnClickListener {
                vitalElements[meta.first]?.let { ui -> showDetailDialog(meta.first, meta.second, ui) }
            }
        }
    }

    private fun updateCircleColor(indicator: CircularProgressIndicator, progress: Int) {
        indicator.alpha = 1.0f
        val color = when {
            progress >= 100 -> Color.parseColor("#FFD700")
            progress >= 80 -> Color.parseColor("#4CAF50")
            progress > 0 -> Color.parseColor("#2196F3")
            else -> Color.parseColor("#BDBDBD")
        }
        indicator.setIndicatorColor(color)
    }

    private fun animateSingleIndicator(indicator: CircularProgressIndicator, targetProgress: Int) {
        val clamped = targetProgress.coerceIn(0, 100)
        val animator = ValueAnimator.ofInt(0, clamped)
        animator.duration = 700
        animator.addUpdateListener {
            indicator.setProgress(it.animatedValue as Int, true)
        }
        animator.start()
    }

    private fun showDetailDialog(title: String, metricKey: String, vitalUI: VitalUI) {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_vital_detail, null)

        val tvTitle = view.findViewById<TextView>(R.id.tvDetailTitle)
        val tvValueDisplay = view.findViewById<TextView>(R.id.tvTargetValueDisplay)
        val slider = view.findViewById<Slider>(R.id.sliderTarget)
        val rgWeightMode = view.findViewById<RadioGroup>(R.id.rgWeightMode)
        val llWeightMode = view.findViewById<LinearLayout>(R.id.llWeightMode)
        val btnClose = view.findViewById<ImageButton>(R.id.btnCloseDetailSheet)

        tvTitle.text = title

        val reading = latestSnapshot?.metrics?.get(metricKey)
        if (reading != null) {
            val winStr = CrownBotVitalAdvisor.formatMeasurementWindow(reading)
            val nowBerlin = ZonedDateTime.now(berlinZone)
            val snapDateIso = latestSnapshot?.dateIso ?: selectedDate.format(DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.GERMANY))
            val lagMin = CrownBotVitalAdvisor.computeSyncLagMinutes(reading, snapDateIso, nowBerlin)
            val breakdownPart = if (reading.sourceBreakdown.isNotBlank()) "\nAufschluesselung: ${reading.sourceBreakdown}" else ""
            val lagPart = if (lagMin >= 45L) "\nHinweis: Letzter Tracker-Sync vor ${CrownBotVitalAdvisor.formatLagDuration(lagMin)} – falls deine Uhr mehr anzeigt, oeffne kurz ${reading.sourceApp}." else ""
            val tvSourceHint = TextView(this).apply {
                text = "Echter Messwert: ${reading.formattedValue} · Quelle: ${reading.sourceApp} · $winStr$breakdownPart$lagPart"
                setTextColor(Color.parseColor(if (lagMin >= 45L) "#F59E0B" else "#38BDF8"))
                textSize = 12f
                setPadding(0, 0, 0, 16)
            }
            view.findViewById<LinearLayout>(R.id.llDetailContainer).addView(tvSourceHint, 2)
        }

        btnClose.setOnClickListener { dialog.dismiss() }

        if (title == "Gewicht") {
            llWeightMode.visibility = View.VISIBLE
            when (weightMode) {
                "Abnehmen" -> view.findViewById<RadioButton>(R.id.rbLose).isChecked = true
                "Aufbau" -> view.findViewById<RadioButton>(R.id.rbGain).isChecked = true
                else -> view.findViewById<RadioButton>(R.id.rbHold).isChecked = true
            }
            rgWeightMode.setOnCheckedChangeListener { _, checkedId ->
                weightMode = when (checkedId) {
                    R.id.rbLose -> "Abnehmen"
                    R.id.rbGain -> "Aufbau"
                    else -> "Halten"
                }
                saveTargets()
                latestSnapshot?.let {
                    renderRealSnapshotUI(it)
                    renderCrownBotVitalSection(it, triggerLiveAi = false)
                }
            }
        }

        when (title) {
            "Herzschlag" -> setupSlider(slider, 40f, 110f, 1f, targetHeartRate.toFloat())
            "Schlaf" -> setupSlider(slider, 3f, 12f, 0.5f, targetSleep)
            "Kalorien" -> setupSlider(slider, 1500f, 5300f, 10f, targetCalories.toFloat())
            "Schritte" -> setupSlider(slider, 1000f, 40000f, 100f, targetSteps.toFloat())
            "Trinken" -> setupSlider(slider, 1f, 6f, 0.25f, targetDrink)
            "Gewicht" -> setupSlider(slider, 40f, 200f, 1f, targetWeight)
        }

        fun formatValue(v: Float): String = when (title) {
            "Schritte" -> v.toInt().toString()
            "Trinken" -> String.format(Locale.GERMAN, "%.2f L", v)
            "Schlaf" -> String.format(Locale.GERMAN, "%.1f h", v)
            "Kalorien" -> "${v.toInt()} kcal"
            "Herzschlag" -> "${v.toInt()} BPM"
            "Gewicht" -> "${v.toInt()} kg"
            else -> v.toString()
        }

        tvValueDisplay.text = formatValue(slider.value)
        slider.addOnChangeListener { _, value, _ ->
            tvValueDisplay.text = formatValue(value)
            when (title) {
                "Gewicht" -> targetWeight = value
                "Herzschlag" -> targetHeartRate = value.toInt()
                "Schlaf" -> targetSleep = value
                "Kalorien" -> targetCalories = value.toInt()
                "Schritte" -> targetSteps = value.toInt()
                "Trinken" -> targetDrink = value
            }
            saveTargets()
            vitalUI.targetText?.text = "Ziel: ${formatValue(value)}"
            latestSnapshot?.metrics?.get(metricKey)?.let { r ->
                bindCircleCard(metricKey, r)
            }
            latestSnapshot?.let { renderCrownBotVitalSection(it, triggerLiveAi = false) }
        }

        view.findViewById<Button>(R.id.btnSaveTarget).setOnClickListener {
            saveTargets()
            dialog.dismiss()
        }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun setupSlider(slider: Slider, min: Float, max: Float, step: Float, start: Float) {
        slider.valueFrom = min
        slider.valueTo = max
        slider.stepSize = step
        slider.value = start.coerceIn(min, max)
    }

    private fun showLegendDialog() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_vital_settings_menu, null)

        val tvSyncSub = view.findViewById<TextView>(R.id.tvSyncStatusSubtext)
        tvSyncSub.text = if (isDataSynced) "Verbunden mit $syncedAppName" else "Nicht synchronisiert"

        view.findViewById<LinearLayout>(R.id.btnMenuSync).setOnClickListener {
            showSyncInfoDialog()
            dialog.dismiss()
        }

        view.findViewById<LinearLayout>(R.id.btnMenuLegend).setOnClickListener {
            showVitalLegendOnlyDialog()
            dialog.dismiss()
        }

        view.findViewById<LinearLayout>(R.id.btnMenuDevices).setOnClickListener {
            showDeviceManagerDialog()
            dialog.dismiss()
        }

        view.findViewById<ImageButton>(R.id.btnCloseSettings).setOnClickListener { dialog.dismiss() }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun showSyncInfoDialog() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_vital_sync_info, null)

        val tvAppTitle = view.findViewById<TextView>(R.id.tvSyncAppTitle)
        val tvLastTime = view.findViewById<TextView>(R.id.tvSyncLastTime)
        val btnRemove = view.findViewById<Button>(R.id.btnRemoveSyncSub)
        val ivIcon = view.findViewById<ImageView>(R.id.ivSyncIconLarge)

        if (isDataSynced) {
            val syncTime = latestSnapshot?.syncedAtMillis?.let {
                CrownBotConnectionStore.formatBerlinTimestamp(it)
            } ?: "Noch nicht synchronisiert"
            val count = latestSnapshot?.metrics?.size ?: 0
            tvAppTitle.text = syncedAppName
            tvLastTime.text = "Stand: $syncTime · $count echte Messwerte geladen"
            btnRemove.visibility = View.VISIBLE
        } else {
            tvAppTitle.text = "Nicht synchronisiert"
            tvLastTime.text = "Keine aktive Datenquelle"
            btnRemove.visibility = View.GONE
            ivIcon.setImageResource(android.R.drawable.ic_dialog_alert)
            ivIcon.setColorFilter(Color.GRAY)
        }

        btnRemove.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Synchronisierung aufheben?")
                .setMessage("Moechtest du die Verbindung zu $syncedAppName wirklich trennen?")
                .setPositiveButton("Aufheben") { _, _ ->
                    removeSync()
                    dialog.dismiss()
                }
                .setNegativeButton("Abbrechen", null)
                .show()
        }

        view.findViewById<ImageButton>(R.id.btnCloseSyncInfo).setOnClickListener { dialog.dismiss() }
        view.findViewById<Button>(R.id.btnDoneSync).setOnClickListener { dialog.dismiss() }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun showVitalLegendOnlyDialog() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_vital_legend, null)

        view.findViewById<View>(R.id.llSyncInfo)?.parent?.let { (it as View).visibility = View.GONE }
        view.findViewById<View>(R.id.btnAddNewDeviceInLegend)?.visibility = View.GONE

        val llContent = view.findViewById<LinearLayout>(R.id.llLegendContent)
        llContent.visibility = View.VISIBLE
        view.findViewById<Button>(R.id.btnToggleLegend).visibility = View.GONE

        view.findViewById<ImageButton>(R.id.btnCloseLegend).setOnClickListener { dialog.dismiss() }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun removeSync() {
        lifecycleScope.launch {
            currentUser?.let { user ->
                val updatedUser = user.copy(
                    isVitalSynced = false,
                    vitalSyncedApp = null
                )
                db.userDao().updateUser(updatedUser)
                currentUser = updatedUser
            }
            isDataSynced = false
            syncedAppName = ""
            latestSnapshot = null
            showSyncOverlay()
            Toast.makeText(this@VitalwerteActivity, "Synchronisierung aufgehoben.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showDeviceManagerDialog() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_device_manager, null)
        val rvDevices = view.findViewById<RecyclerView>(R.id.rvDevices)
        val items = mutableListOf<Any>()

        val realDeviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Dieses Android-Geraet" }
        val syncTime = latestSnapshot?.syncedAtMillis?.let {
            CrownBotConnectionStore.formatBerlinTimestamp(it)
        } ?: "Nicht synchronisiert"

        items.add("Aktuelles Geraet")
        items.add(
            DeviceData(
                name = realDeviceName,
                sourceApp = "Android Health Connect",
                lastSync = syncTime,
                status = if (isDataSynced) DeviceData.Status.CONNECTED else DeviceData.Status.STANDBY,
                type = DeviceData.Type.DEVICE
            )
        )

        items.add("Erkannte Health-Connect-Quellen")
        val realSources = latestSnapshot?.detectedSources.orEmpty()
        if (realSources.isNotEmpty()) {
            for (src in realSources) {
                items.add(DeviceData(src, "Health Connect", syncTime, DeviceData.Status.CONNECTED, DeviceData.Type.APP))
            }
        } else if (isDataSynced) {
            items.add(DeviceData("Health Connect (wartet auf Messdaten)", "Health Connect", syncTime, DeviceData.Status.STANDBY, DeviceData.Type.APP))
        }

        rvDevices.layoutManager = LinearLayoutManager(this)
        rvDevices.adapter = DeviceAdapter(items) { device ->
            if (device.status == DeviceData.Status.ERROR) {
                Toast.makeText(this, "Bitte oeffne ${device.sourceApp}, um die Verbindung zu erneuern.", Toast.LENGTH_LONG).show()
            }
        }
        view.findViewById<Button>(R.id.btnAddNewDevice).setOnClickListener { showScanPermissionDialog(dialog) }
        view.findViewById<ImageButton>(R.id.btnCloseDeviceManager).setOnClickListener { dialog.dismiss() }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun showScanPermissionDialog(parentDialog: BottomSheetDialog) {
        AlertDialog.Builder(this)
            .setTitle("Suche nach Fitness-Apps")
            .setMessage("FitnessKind prueft, welche Health-Connect-kompatiblen Fitness-Apps auf diesem Geraet installiert sind.")
            .setPositiveButton("Scan starten") { _, _ ->
                parentDialog.dismiss()
                showAddAppDialog()
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun showAddAppDialog() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_add_app_menu, null)
        val rvApps = view.findViewById<RecyclerView>(R.id.rvAppSuggestions)
        val appsToScan = listOf(
            AppSuggestion("Samsung Health", "com.sec.android.app.shealth", false),
            AppSuggestion("Google Fit", "com.google.android.apps.fitness", false),
            AppSuggestion("Fitbit", "com.fitbit.FitbitMobile", false),
            AppSuggestion("Strava", "com.strava", false),
            AppSuggestion("Garmin Connect", "com.garmin.android.apps.connectmobile", false)
        )
        val scannedApps = scanForInstalledApps(appsToScan)
        rvApps.layoutManager = LinearLayoutManager(this)
        rvApps.adapter = AppSuggestionAdapter(scannedApps) { app ->
            if (app.isInstalled) {
                dialog.dismiss()
                triggerInitialSync(app.name)
            } else {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=${app.packageName}"))
                startActivity(intent)
            }
        }
        view.findViewById<Button>(R.id.btnCloseAddApp).setOnClickListener { dialog.dismiss() }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun scanForInstalledApps(list: List<AppSuggestion>): List<AppSuggestion> {
        val pm = packageManager
        val installedPackages = pm.getInstalledPackages(0).map { it.packageName }.toSet()
        return list.map { app -> app.copy(isInstalled = installedPackages.contains(app.packageName)) }
    }
}
