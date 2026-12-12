package com.example.fitnesskindv6

import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.google.android.material.slider.Slider
import com.google.android.material.snackbar.Snackbar
import androidx.health.connect.client.records.*
import kotlinx.coroutines.launch
import java.util.Locale
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

class VitalwerteActivity : AppCompatActivity() {

    private lateinit var healthConnectManager: HealthConnectManager
    private var selectedDate: ZonedDateTime = ZonedDateTime.now()
    private val dateFormatter = DateTimeFormatter.ofPattern("dd. MMMM yyyy", Locale.GERMAN)
    
    // Korrigierter Methodenname für Health Connect 1.1.0
    private val requestPermissions = registerForActivityResult<Set<String>, Set<String>>(
        PermissionController.createRequestPermissionResultContract()
    ) { granted: Set<String> ->
        // Loader ausblenden, falls noch sichtbar
        findViewById<View>(R.id.syncLoader)?.visibility = View.GONE
        findViewById<Button>(R.id.btnStartSync)?.visibility = View.VISIBLE
        findViewById<TextView>(R.id.tvSyncHint)?.visibility = View.VISIBLE

        if (granted.isNotEmpty()) {
            completeSync(pendingSyncAppName)
            isSyncingWithHealthConnect = false
            if (!granted.containsAll(healthConnectManager.permissions)) {
                Toast.makeText(this, "Synchronisierung teilweise aktiv (einige Berechtigungen fehlen).", Toast.LENGTH_SHORT).show()
            }
        } else {
            isSyncingWithHealthConnect = true
            Snackbar.make(findViewById(android.R.id.content),
                "Health Connect Zugriff erforderlich. Bitte aktiviere die Berechtigungen für 'FitnessKind'.",
                Snackbar.LENGTH_LONG)
                .setAction("Einstellungen") {
                    try {
                        val intent = Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
                        startActivity(intent)
                    } catch (e: Exception) {
                        Toast.makeText(this, "Einstellungen konnten nicht geöffnet werden", Toast.LENGTH_SHORT).show()
                    }
                }.show()
            showSyncOverlay()
        }
    }

    private var currentWeight = 85f
    private var targetWeight = 75f
    private var weightMode = "Abnehmen"
    private var startWeight = 90f

    private var isDataSynced = false
    private var syncedAppName = ""
    private var isSyncingWithHealthConnect = false
    private var pendingSyncAppName = "Health Connect"
    private var grantedPermissions: Set<String> = emptySet()

    private var primaryHeartRate = 0
    private var primarySteps = 0
    private var primaryCalories = 0
    private var primarySleep = 0f
    private var primaryDrink = 0f

    private var targetHeartRate = 75
    private var targetSteps = 10000
    private var targetCalories = 2500
    private var targetSleep = 8.0f
    private var targetDrink = 3.0f

    private lateinit var vitalElements: Map<String, VitalUI>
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

        val topHotbar = findViewById<View>(R.id.topHotbar)
        ViewCompat.setOnApplyWindowInsetsListener(topHotbar) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(v.paddingLeft, systemBars.top, v.paddingRight, v.paddingBottom)
            val lp = v.layoutParams
            lp.height = (64 * resources.displayMetrics.density).toInt() + systemBars.top
            v.layoutParams = lp
            insets
        }

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<ImageButton>(R.id.btnVitalInfo).setOnClickListener { showLegendDialog() }
        
        setupVitals()
        checkSyncStatus()
        
        val timestamp = intent.getLongExtra("selected_timestamp", -1L)
        if (timestamp != -1L) {
            selectedDate = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(timestamp), java.time.ZoneId.systemDefault())
                .truncatedTo(ChronoUnit.DAYS)
        }

        setupDateSelection()

        findViewById<Button>(R.id.btnStartSync).setOnClickListener {
            startHealthSyncProcess()
        }
        findViewById<TextView>(R.id.tvSyncHint).setOnClickListener {
            startHealthSyncProcess()
        }
    }

    override fun onResume() {
        super.onResume()
        // Falls der User aus den Einstellungen zurückkehrt, prüfen wir ob Berechtigungen jetzt da sind
        if (isSyncingWithHealthConnect) {
            lifecycleScope.launch {
                val granted = healthConnectManager.getGrantedPermissions()
                if (granted.isNotEmpty()) {
                    completeSync(pendingSyncAppName)
                    isSyncingWithHealthConnect = false
                }
            }
        } else if (isDataSynced) {
            // Automatischer Refresh bei jedem Resume für Health Connect
            lifecycleScope.launch {
                fetchRealHealthData()
                updateValuesDisplay()
            }
        }
    }

    private fun checkSyncStatus() {
        lifecycleScope.launch {
            currentUser = db.userDao().getCurrentUser()
            currentUser?.let { user ->
                if (user.isVitalSynced) {
                    isDataSynced = true
                    syncedAppName = user.vitalSyncedApp ?: "Health Connect"
                    
                    // Wir zeigen die UI sofort, wenn die App als synchronisiert markiert ist
                    showVitalsUI()

                    fetchRealHealthData()
                    
                    updateValuesDisplay()
                    findViewById<View>(android.R.id.content).post {
                        animateVitals(vitalElements.values.toList())
                    }
                } else {
                    showSyncOverlay()
                }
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
            if (!newDate.isAfter(ZonedDateTime.now().truncatedTo(ChronoUnit.DAYS))) {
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
        val today = ZonedDateTime.now().truncatedTo(ChronoUnit.DAYS)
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
                fetchRealHealthData()
                updateValuesDisplay()
                animateVitals(vitalElements.values.toList())
            }
        }
    }

    private suspend fun fetchRealHealthData() {
        grantedPermissions = healthConnectManager.getGrantedPermissions()
        
        if (minDate == null) {
            minDate = healthConnectManager.getHealthConnectStartDate()
        }

        // Wir prüfen zuerst ob wir überhaupt Leserechte haben
        if (grantedPermissions.isEmpty()) return

        var dataFound = false

        if (isPermissionGranted(StepsRecord::class)) {
            primarySteps = healthConnectManager.getStepsForDay(selectedDate).toInt()
            if (primarySteps > 0) dataFound = true
        }
        if (isPermissionGranted(HeartRateRecord::class)) {
            primaryHeartRate = healthConnectManager.getHeartRateForDay(selectedDate)
            if (primaryHeartRate > 0) dataFound = true
        }
        if (isPermissionGranted(TotalCaloriesBurnedRecord::class) || isPermissionGranted(ActiveCaloriesBurnedRecord::class)) {
            primaryCalories = healthConnectManager.getCaloriesForDay(selectedDate)
            if (primaryCalories > 0) dataFound = true
        }
        if (isPermissionGranted(SleepSessionRecord::class)) {
            primarySleep = healthConnectManager.getSleepDurationForDay(selectedDate)
            if (primarySleep > 0) dataFound = true
        }
        if (isPermissionGranted(HydrationRecord::class)) {
            primaryDrink = healthConnectManager.getHydrationForDay(selectedDate)
            if (primaryDrink > 0) dataFound = true
        }
        if (isPermissionGranted(WeightRecord::class)) {
            primaryWeightForDay = healthConnectManager.getWeightForDay(selectedDate)
            if (primaryWeightForDay > 0) {
                currentWeight = primaryWeightForDay
                dataFound = true
            } else if (selectedDate.truncatedTo(ChronoUnit.DAYS).isEqual(ZonedDateTime.now().truncatedTo(ChronoUnit.DAYS))) {
                // Wenn für heute kein Gewicht da ist, nimm das letzte bekannte
                val latest = healthConnectManager.getLatestWeight()
                if (latest > 0) {
                    currentWeight = latest
                }
            }
        }

        // Falls wir verbunden sind aber NULL Daten finden
        // Wir zeigen einen kleinen Hinweis-Button auf dem Dashboard anstatt das ganze Dashboard zu sperren
        if (!dataFound && isDataSynced && selectedDate.truncatedTo(ChronoUnit.DAYS).isEqual(ZonedDateTime.now().truncatedTo(ChronoUnit.DAYS))) {
            runOnUiThread {
                showNoDataBanner()
            }
        } else {
            runOnUiThread {
                hideNoDataBanner()
            }
        }
    }

    private var activeNoDataSnackbar: Snackbar? = null

    private fun showNoDataBanner() {
        if (activeNoDataSnackbar?.isShownOrQueued == true) return

        activeNoDataSnackbar = Snackbar.make(findViewById(R.id.scrollVitals), 
            "Keine Daten von Health Connect erhalten. Export in Fitness-App aktiv?", 
            Snackbar.LENGTH_INDEFINITE)
            .setAction("Prüfen") {
                try {
                    val intent = Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS)
                    startActivity(intent)
                } catch (e: Exception) {
                    Toast.makeText(this, "Einstellungen nicht erreichbar", Toast.LENGTH_SHORT).show()
                }
            }
        activeNoDataSnackbar?.show()
    }

    private fun hideNoDataBanner() {
        activeNoDataSnackbar?.dismiss()
        activeNoDataSnackbar = null
    }

    private var primaryWeightForDay = 0f

    private fun isPermissionGranted(recordClass: kotlin.reflect.KClass<out Record>): Boolean {
        if (!isDataSynced) return false
        return grantedPermissions.contains(HealthPermission.getReadPermission(recordClass))
    }

    private fun showVitalsUI() {
        findViewById<View>(R.id.syncOverlay).visibility = View.GONE
        findViewById<View>(R.id.scrollVitals).visibility = View.VISIBLE
        // Falls wir im "Verbunden aber keine Daten" Zustand sind, Snackbars prüfen
    }

    private fun showSyncOverlay() {
        findViewById<View>(R.id.syncOverlay).visibility = View.VISIBLE
        findViewById<View>(R.id.scrollVitals).visibility = View.GONE
        
        val tvSyncHint = findViewById<TextView>(R.id.tvSyncHint)
        val btnStartSync = findViewById<Button>(R.id.btnStartSync)

        tvSyncHint.text = "Um deine Vitalwerte hier im Überblick haben zu können, muss Du eine Synchronisierung mit Health Connect durch führen."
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
            // Check if Health Connect is available
            val availabilityStatus = try {
                HealthConnectClient.getSdkStatus(this@VitalwerteActivity)
            } catch (e: Exception) {
                HealthConnectClient.SDK_UNAVAILABLE
            }
            
            when (availabilityStatus) {
                HealthConnectClient.SDK_UNAVAILABLE -> {
                    loader.visibility = View.GONE
                    btnSync.visibility = View.VISIBLE
                    tvHint.visibility = View.VISIBLE
                    showErrorDialog(
                        "Health Connect nicht verfügbar",
                        "Health Connect ist auf diesem Gerät nicht verfügbar. Bitte installiere die Health Connect App aus dem Play Store."
                    )
                    return@launch
                }
                HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> {
                    loader.visibility = View.GONE
                    btnSync.visibility = View.VISIBLE
                    tvHint.visibility = View.VISIBLE
                    showErrorDialog(
                        "Update erforderlich",
                        "Für Health Connect ist ein Update erforderlich. Bitte aktualisiere die App im Play Store.",
                        true
                    )
                    return@launch
                }
            }

            // Prüfen, ob bereits Berechtigungen vorhanden sind (mindestens eine reicht für den Start)
            val currentGranted = healthConnectManager.getGrantedPermissions()
            if (currentGranted.isNotEmpty()) {
                completeSync(appName)
                loader.visibility = View.GONE
                btnSync.visibility = View.VISIBLE
                return@launch
            }

            // Rationale Dialog anzeigen, bevor die Systemabfrage kommt
            AlertDialog.Builder(this@VitalwerteActivity)
                .setTitle("Health Connect Verbindung")
                .setMessage("1. Klicke auf 'Weiter'\n2. Wähle 'FitnessKind' in der Liste aus\n3. Aktiviere 'Alle erlauben'\n\nNur so können wir deine Schritte und Vitalwerte automatisch aktualisieren.")
                .setPositiveButton("Weiter") { _, _ ->
                    try {
                        requestPermissions.launch(healthConnectManager.permissions)
                    } catch (e: Exception) {
                        loader.visibility = View.GONE
                        btnSync.visibility = View.VISIBLE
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
                } catch (e: Exception) {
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
                
                isDataSynced = true
                syncedAppName = appName
                
                fetchRealHealthData()
                
                updateValuesDisplay()
                showVitalsUI()
                animateVitals(vitalElements.values.toList())
                
                Toast.makeText(this@VitalwerteActivity, "Synchronisierung mit $appName erfolgreich!", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun triggerInitialSync(appName: String) {
        // Bridge-Logik: Erkläre, dass Tracker via Health Connect kommen
        AlertDialog.Builder(this)
            .setTitle("$appName verbinden")
            .setMessage("FitnessKind nutzt Health Connect als sichere Schnittstelle für $appName.\n\n1. Stelle sicher, dass $appName seine Daten in den Health Connect Einstellungen freigibt.\n2. Erlaube FitnessKind im nächsten Schritt den Zugriff.")
            .setPositiveButton("Weiter") { _, _ ->
                startHealthSyncProcess(appName)
            }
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

        updateWeightUI()
        updateValuesDisplay()
        findViewById<View>(android.R.id.content).post { animateVitals(vitalElements.values.toList()) }

        val clickMap = mapOf(
            R.id.btnVitalHeart to "Herzschlag",
            R.id.btnVitalSleep to "Schlaf",
            R.id.btnVitalCalories to "Kalorien",
            R.id.btnVitalWeight to "Gewicht",
            R.id.btnVitalSteps to "Schritte",
            R.id.btnVitalDrink to "Trinken"
        )

        for ((id, name) in clickMap) {
            findViewById<LinearLayout>(id).setOnClickListener {
                vitalElements[name]?.let { ui -> showDetailDialog(name, ui) }
            }
        }
    }

    private fun updateValuesDisplay() {
        vitalElements["Herzschlag"]?.let { 
            val granted = isPermissionGranted(HeartRateRecord::class)
            val progress = ((primaryHeartRate.toFloat() / targetHeartRate.toFloat()) * 100).toInt()
            it.valueText.text = if (granted) "$primaryHeartRate BPM" else "N/A"
            it.targetText?.text = if (granted) "Ziel: $targetHeartRate BPM" else "Kein Zugriff"
            updateCircleColor(it.progress, progress, granted)
            it.progress.setProgress(if (granted) progress else 0, true)
        }
        vitalElements["Schritte"]?.let { 
            val granted = isPermissionGranted(StepsRecord::class)
            val progress = ((primarySteps.toFloat() / targetSteps.toFloat()) * 100).toInt()
            it.valueText.text = if (granted) primarySteps.toString() else "N/A"
            it.targetText?.text = if (granted) "Ziel: $targetSteps" else "Kein Zugriff"
            updateCircleColor(it.progress, progress, granted)
            it.progress.setProgress(if (granted) progress else 0, true)
        }
        vitalElements["Kalorien"]?.let { 
            val granted = isPermissionGranted(TotalCaloriesBurnedRecord::class)
            val progress = ((primaryCalories.toFloat() / targetCalories.toFloat()) * 100).toInt()
            it.valueText.text = if (granted) primaryCalories.toString() else "N/A"
            it.targetText?.text = if (granted) "Ziel: $targetCalories kcal" else "Kein Zugriff"
            updateCircleColor(it.progress, progress, granted)
            it.progress.setProgress(if (granted) progress else 0, true)
        }
        vitalElements["Schlaf"]?.let { 
            val granted = isPermissionGranted(SleepSessionRecord::class)
            val progress = ((primarySleep / targetSleep) * 100).toInt()
            it.valueText.text = if (granted) String.format(Locale.GERMAN, "%.1f", primarySleep) else "N/A"
            it.targetText?.text = if (granted) String.format(Locale.GERMAN, "Ziel: %.1f h", targetSleep) else "Kein Zugriff"
            updateCircleColor(it.progress, progress, granted)
            it.progress.setProgress(if (granted) progress else 0, true)
        }
        vitalElements["Trinken"]?.let { 
            val granted = isPermissionGranted(HydrationRecord::class)
            val progress = ((primaryDrink / targetDrink) * 100).toInt()
            it.valueText.text = if (granted) String.format(Locale.GERMAN, "%.1f", primaryDrink) else "N/A"
            it.targetText?.text = if (granted) String.format(Locale.GERMAN, "Ziel: %.1f L", targetDrink) else "Kein Zugriff"
            updateCircleColor(it.progress, progress, granted)
            it.progress.setProgress(if (granted) progress else 0, true)
        }
        updateWeightUI()
    }

    private fun updateCircleColor(indicator: CircularProgressIndicator, progress: Int, isGranted: Boolean = true) {
        if (!isGranted) {
            indicator.setIndicatorColor(Color.parseColor("#E0E0E0"))
            indicator.alpha = 0.4f
            return
        }
        indicator.alpha = 1.0f
        val color = when {
            progress >= 100 -> Color.parseColor("#FFD700") // Gold bei Erfolg
            progress >= 80 -> Color.parseColor("#4CAF50")  // Grün bei > 80%
            progress > 0 -> Color.parseColor("#2196F3")   // Blau bei Fortschritt
            else -> Color.parseColor("#BDBDBD")           // Grau bei 0%
        }
        indicator.setIndicatorColor(color)
    }

    private fun updateWeightUI() {
        val ui = vitalElements["Gewicht"] ?: return
        val granted = isPermissionGranted(WeightRecord::class)
        
        ui.valueText.text = if (granted) currentWeight.toInt().toString() + " kg" else "N/A"
        ui.targetText?.text = if (granted) String.format(Locale.GERMAN, "Ziel: %.0f kg", targetWeight) else "Kein Zugriff"
        ui.modeTagText?.visibility = if (granted) View.VISIBLE else View.GONE
        ui.modeTagText?.text = "| $weightMode"

        if (granted) {
            when(weightMode) {
                "Abnehmen" -> ui.modeTagText?.setTextColor(Color.parseColor("#4CAF50"))
                "Aufbau" -> ui.modeTagText?.setTextColor(Color.parseColor("#2196F3"))
                else -> ui.modeTagText?.setTextColor(Color.GRAY)
            }
        }

        val progress = if (!granted) 0 else when(weightMode) {
            "Aufbau" -> {
                if (currentWeight >= targetWeight) 100
                else if (currentWeight <= startWeight) 0
                else (((currentWeight - startWeight) / (targetWeight - startWeight)) * 100).toInt()
            }
            "Abnehmen" -> {
                if (currentWeight <= targetWeight) 100
                else if (currentWeight >= startWeight) 0
                else (((startWeight - currentWeight) / (startWeight - targetWeight)) * 100).toInt()
            }
            else -> 100
        }
        updateCircleColor(ui.progress, progress, granted)
        ui.progress.setProgress(progress, true)
    }

    private fun showDetailDialog(title: String, vitalUI: VitalUI) {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_vital_detail, null)

        val tvTitle = view.findViewById<TextView>(R.id.tvDetailTitle)
        val tvValueDisplay = view.findViewById<TextView>(R.id.tvTargetValueDisplay)
        val slider = view.findViewById<Slider>(R.id.sliderTarget)
        val rgWeightMode = view.findViewById<RadioGroup>(R.id.rgWeightMode)
        val llWeightMode = view.findViewById<LinearLayout>(R.id.llWeightMode)
        val btnClose = view.findViewById<ImageButton>(R.id.btnCloseDetailSheet)

        tvTitle.text = title

        if (isDataSynced && title != "Gewicht") {
            val tvSourceHint = TextView(this).apply {
                text = "Datenquelle: $syncedAppName (Primär)"
                setTextColor(Color.parseColor("#00BCD4"))
                textSize = 12f
                setPadding(0, 0, 0, 16)
            }
            view.findViewById<LinearLayout>(R.id.llDetailContainer).addView(tvSourceHint, 2)
        }

        btnClose.setOnClickListener { dialog.dismiss() }

        if (title == "Gewicht") {
            llWeightMode.visibility = View.VISIBLE
            when(weightMode) {
                "Abnehmen" -> view.findViewById<RadioButton>(R.id.rbLose).isChecked = true
                "Aufbau" -> view.findViewById<RadioButton>(R.id.rbGain).isChecked = true
                "Halten" -> view.findViewById<RadioButton>(R.id.rbHold).isChecked = true
            }
            rgWeightMode.setOnCheckedChangeListener { _, checkedId ->
                weightMode = when(checkedId) {
                    R.id.rbLose -> "Abnehmen"
                    R.id.rbGain -> "Aufbau"
                    else -> "Halten"
                }
                updateWeightUI()
            }
        }

        when (title) {
            "Herzschlag" -> setupSlider(slider, 40f, 110f, 1f, targetHeartRate.toFloat())
            "Schlaf" -> setupSlider(slider, 3f, 12f, 0.5f, targetSleep)
            "Kalorien" -> setupSlider(slider, 1800f, 5300f, 10f, targetCalories.toFloat())
            "Schritte" -> setupSlider(slider, 1000f, 40000f, 100f, targetSteps.toFloat())
            "Trinken" -> setupSlider(slider, 1f, 6f, 0.25f, targetDrink)
            "Gewicht" -> setupSlider(slider, 40f, 200f, 1f, targetWeight)
        }

        fun formatValue(v: Float): String {
            return when (title) {
                "Schritte" -> if (v <= 1000) "< 1000" else if (v >= 40000) "> 40000" else v.toInt().toString()
                "Trinken" -> if (v <= 1f) "< 1.0L" else if (v >= 6f) "> 6.0L" else String.format(Locale.GERMAN, "%.2fL", v)
                "Schlaf" -> String.format(Locale.GERMAN, "%.1fh", v)
                "Kalorien" -> "${v.toInt()} kcal"
                "Herzschlag" -> "${v.toInt()} BPM"
                "Gewicht" -> "${v.toInt()} kg"
                else -> v.toString()
            }
        }

        tvValueDisplay.text = formatValue(slider.value)
        slider.addOnChangeListener { _, value, _ ->
            tvValueDisplay.text = formatValue(value)
            when (title) {
                "Gewicht" -> {
                    targetWeight = value
                    updateWeightUI()
                }
                "Herzschlag" -> targetHeartRate = value.toInt()
                "Schlaf" -> targetSleep = value
                "Kalorien" -> targetCalories = value.toInt()
                "Schritte" -> targetSteps = value.toInt()
                "Trinken" -> targetDrink = value
            }
            if (title != "Gewicht") {
                vitalUI.targetText?.text = "Ziel: ${formatValue(value)}"
                // Sofortiges Update der Progressbar
                val current = when(title) {
                    "Herzschlag" -> primaryHeartRate.toFloat()
                    "Schlaf" -> primarySleep
                    "Kalorien" -> primaryCalories.toFloat()
                    "Schritte" -> primarySteps.toFloat()
                    "Trinken" -> primaryDrink
                    else -> 0f
                }
                vitalUI.progress.setProgress(((current / value) * 100).toInt(), true)
            }
        }

        view.findViewById<Button>(R.id.btnSaveTarget).setOnClickListener { dialog.dismiss() }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun setupSlider(slider: Slider, min: Float, max: Float, step: Float, start: Float) {
        slider.valueFrom = min
        slider.valueTo = max
        slider.stepSize = step
        slider.value = start
    }

    private fun animateVitals(elements: List<VitalUI>) {
        for (element in elements) {
            val title = vitalElements.filterValues { it == element }.keys.firstOrNull() ?: continue
            if (title == "Gewicht") continue

            val current = when(title) {
                "Herzschlag" -> primaryHeartRate.toFloat()
                "Schlaf" -> primarySleep
                "Kalorien" -> primaryCalories.toFloat()
                "Schritte" -> primarySteps.toFloat()
                "Trinken" -> primaryDrink
                else -> 0f
            }
            val target = when(title) {
                "Herzschlag" -> targetHeartRate.toFloat()
                "Schlaf" -> targetSleep
                "Kalorien" -> targetCalories.toFloat()
                "Schritte" -> targetSteps.toFloat()
                "Trinken" -> targetDrink
                else -> 100f
            }

            val targetProgress = ((current / target) * 100).toInt()
            val animator = ValueAnimator.ofInt(0, targetProgress)
            animator.duration = 1200
            animator.addUpdateListener {
                val value = it.animatedValue as Int
                element.progress.setProgress(value, true)
            }
            animator.start()
        }
    }

    private fun showLegendDialog() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_vital_settings_menu, null)
        
        val tvSyncSub = view.findViewById<TextView>(R.id.tvSyncStatusSubtext)
        if (isDataSynced) {
            tvSyncSub.text = "Verbunden mit $syncedAppName"
        } else {
            tvSyncSub.text = "Nicht synchronisiert"
        }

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
            tvAppTitle.text = syncedAppName
            tvLastTime.text = "Zuletzt synchronisiert: Gerade eben"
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
                .setMessage("Möchtest du die Verbindung zu $syncedAppName wirklich trennen?")
                .setPositiveButton("Aufheben") { _, _ ->
                    removeSync()
                    dialog.dismiss()
                }
                .setNegativeButton("Abbrechen", null)
                .show()
        }

        view.findViewById<ImageButton>(R.id.btnCloseSyncInfo).setOnClickListener {
            dialog.dismiss()
        }

        view.findViewById<Button>(R.id.btnDoneSync).setOnClickListener { dialog.dismiss() }
        
        dialog.setContentView(view)
        dialog.show()
    }

    private fun showVitalLegendOnlyDialog() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_vital_legend, null)
        
        // In der reinen Legende verstecken wir die Sync-Sektionen, die wir jetzt im Hauptmenü haben
        view.findViewById<View>(R.id.llSyncInfo)?.parent?.let { (it as View).visibility = View.GONE }
        view.findViewById<View>(R.id.btnAddNewDeviceInLegend)?.visibility = View.GONE
        
        // Wir lassen nur die eigentliche Legende (Sektion 1) sichtbar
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
                isDataSynced = false
                syncedAppName = ""
                
                showSyncOverlay()

                Toast.makeText(this@VitalwerteActivity, "Synchronisierung aufgehoben.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showDeviceManagerDialog() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_device_manager, null)
        val rvDevices = view.findViewById<RecyclerView>(R.id.rvDevices)
        val items = mutableListOf<Any>()
        items.add("Geräte")
        items.add(DeviceData("Pixel 8 Pro (Intern)", "System", "vor 5 Min", DeviceData.Status.STANDBY, DeviceData.Type.DEVICE))
        items.add("Apps")
        if (isDataSynced) {
            items.add(DeviceData(syncedAppName, syncedAppName, "Gerade eben", DeviceData.Status.CONNECTED, DeviceData.Type.APP))
        }
        rvDevices.layoutManager = LinearLayoutManager(this)
        rvDevices.adapter = DeviceAdapter(items) { device ->
            if (device.status == DeviceData.Status.ERROR) {
                Toast.makeText(this, "Bitte öffne ${device.sourceApp}, um die Verbindung zu erneuern.", Toast.LENGTH_LONG).show()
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
            .setMessage("FitnessKind scannt jetzt dein System nach installierten Apps (Samsung Health, Google Fit etc.), um deine Vitalwerte zu synchronisieren.")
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
        val installedPackages = pm.getInstalledPackages(0).map { it.packageName }
        return list.map { app ->
            val isInstalled = installedPackages.contains(app.packageName)
            app.copy(isInstalled = isInstalled)
        }
    }
}
