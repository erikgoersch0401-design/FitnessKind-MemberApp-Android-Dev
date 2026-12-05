package com.example.fitnesskindv6

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import android.util.TypedValue
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.google.android.material.slider.Slider
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class TrainingFragment : Fragment() {

    private var currentWeight = 85f
    private var targetWeight = 75f
    private var weightMode = "Abnehmen"
    private var startWeight = 90f

    private var isDataSynced = false
    private var syncedAppName = ""

    private var primaryHeartRate = 72
    private var primarySteps = 6400
    private var primaryCalories = 1850
    private var primarySleep = 8f
    private var primaryDrink = 2f

    private lateinit var vitalElements: Map<String, VitalUI>
    private lateinit var db: AppDatabase

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.fragment_training, container, false)
        db = AppDatabase.getDatabase(requireContext())

        // --- Systemleisten Anpassung (Padding entfernt für Angleichung an CommunityFragment) ---
        val trainingTitle = view.findViewById<View>(R.id.tvTrainingTitle)
        
        // Wir entfernen das programmatische Padding, damit die Überschrift 
        // auf der gleichen Höhe wie im CommunityFragment (XML-basiert) startet.
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(view) { _, windowInsets ->
            windowInsets
        }

        // --- Klick-Listener für das neue 2x2 Grid ---
        view.findViewById<View>(R.id.btnVitalwerte).setOnClickListener {
            showVitalwerteDialog()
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

        val btnVital = view.findViewById<View>(R.id.btnVitalwerte)
        // Klick-Listener ist bereits oben gesetzt, wir entfernen das doppelte Setzen oder stellen sicher, dass es konsistent ist.
        btnVital.setOnClickListener {
            showVitalwerteDialog()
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
        }

        return view
    }

    private fun showVitalwerteDialog() {
        val dialog = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_vitalwerte_menu, null)

        vitalElements = mapOf(
            "Herzschlag" to VitalUI(view.findViewById(R.id.progressHeart), view.findViewById(R.id.tvValHeart), view.findViewById(R.id.tvTargetHeart), null, primaryHeartRate, "BPM"),
            "Gewicht" to VitalUI(view.findViewById(R.id.progressWeight), view.findViewById(R.id.tvValWeight), view.findViewById(R.id.tvTargetWeight), view.findViewById(R.id.tvWeightModeTag), currentWeight.toInt(), "kg"),
            "Kalorien" to VitalUI(view.findViewById(R.id.progressCalories), view.findViewById(R.id.tvValCalories), view.findViewById(R.id.tvTargetCalories), null, primaryCalories, "kcal"),
            "Schlaf" to VitalUI(view.findViewById(R.id.progressSleep), view.findViewById(R.id.tvValSleep), view.findViewById(R.id.tvTargetSleep), null, primarySleep.toInt(), "h"),
            "Schritte" to VitalUI(view.findViewById(R.id.progressSteps), view.findViewById(R.id.tvValSteps), view.findViewById(R.id.tvTargetSteps), null, primarySteps, ""),
            "Trinken" to VitalUI(view.findViewById(R.id.progressDrink), view.findViewById(R.id.tvValDrink), view.findViewById(R.id.tvTargetDrink), null, primaryDrink.toInt(), "L")
        )

        updateWeightUI()
        updateValuesDisplay()
        view.post { animateVitals(vitalElements.values.toList()) }

        view.findViewById<ImageButton>(R.id.btnVitalInfo).setOnClickListener { showLegendDialog() }

        val clickMap = mapOf(
            R.id.btnVitalHeart to "Herzschlag",
            R.id.btnVitalSleep to "Schlaf",
            R.id.btnVitalCalories to "Kalorien",
            R.id.btnVitalWeight to "Gewicht",
            R.id.btnVitalSteps to "Schritte",
            R.id.btnVitalDrink to "Trinken"
        )

        for ((id, name) in clickMap) {
            view.findViewById<LinearLayout>(id).setOnClickListener {
                vitalElements[name]?.let { ui -> showDetailDialog(name, ui) }
            }
        }

        view.findViewById<View>(R.id.btnCloseVitalwerte).setOnClickListener { dialog.dismiss() }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun updateValuesDisplay() {
        vitalElements["Herzschlag"]?.let { it.valueText.text = primaryHeartRate.toString() + " BPM" }
        vitalElements["Schritte"]?.let { it.valueText.text = primarySteps.toString() }
        vitalElements["Kalorien"]?.let { it.valueText.text = primaryCalories.toString() }
        vitalElements["Schlaf"]?.let { it.valueText.text = String.format(Locale.GERMAN, "%.1f", primarySleep) }
        vitalElements["Trinken"]?.let { it.valueText.text = String.format(Locale.GERMAN, "%.1f", primaryDrink) }
    }

    private fun triggerInitialSync(appName: String) {
        val loadingDialog = AlertDialog.Builder(requireContext())
            .setMessage("Synchronisiere Vitalwerte mit $appName...")
            .setCancelable(false)
            .show()

        view?.postDelayed({
            loadingDialog.dismiss()
            isDataSynced = true
            syncedAppName = appName
            primaryHeartRate = 68
            primarySteps = 12450
            primaryCalories = 2100
            primarySleep = 7.5f
            primaryDrink = 2.5f
            updateValuesDisplay()
            animateVitals(vitalElements.values.toList())
            Toast.makeText(context, "Verbindung erfolgreich! $syncedAppName ist jetzt die primäre Datenquelle.", Toast.LENGTH_LONG).show()
        }, 2000)
    }

    private fun showLegendDialog() {
        val dialog = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_vital_legend, null)

        val btnToggle = view.findViewById<Button>(R.id.btnToggleLegend)
        val llContent = view.findViewById<LinearLayout>(R.id.llLegendContent)

        btnToggle.setOnClickListener {
            if (llContent.visibility == View.VISIBLE) {
                llContent.visibility = View.GONE
                btnToggle.text = "Legende öffnen"
            } else {
                llContent.visibility = View.VISIBLE
                btnToggle.text = "Legende schließen"
            }
        }

        view.findViewById<Button>(R.id.btnAddNewDeviceInLegend).setOnClickListener {
            dialog.dismiss()
            showDeviceManagerDialog()
        }

        view.findViewById<ImageButton>(R.id.btnCloseLegend).setOnClickListener { dialog.dismiss() }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun showDeviceManagerDialog() {
        val dialog = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_device_manager, null)
        val rvDevices = view.findViewById<RecyclerView>(R.id.rvDevices)

        val items = mutableListOf<Any>()
        items.add("Geräte")
        items.add(DeviceData("Pixel 8 Pro (Intern)", "System", "vor 5 Min", DeviceData.Status.STANDBY, DeviceData.Type.DEVICE))
        items.add("Apps")
        if (isDataSynced) {
            items.add(DeviceData(syncedAppName, syncedAppName, "Gerade eben", DeviceData.Status.CONNECTED, DeviceData.Type.APP))
        }

        rvDevices.layoutManager = LinearLayoutManager(context)
        rvDevices.adapter = DeviceAdapter(items) { device ->
            if (device.status == DeviceData.Status.ERROR) {
                Toast.makeText(context, "Bitte öffne ${device.sourceApp}, um die Verbindung zu erneuern.", Toast.LENGTH_LONG).show()
            }
        }

        view.findViewById<Button>(R.id.btnAddNewDevice).setOnClickListener {
            showScanPermissionDialog(dialog)
        }

        view.findViewById<ImageButton>(R.id.btnCloseDeviceManager).setOnClickListener { dialog.dismiss() }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun showScanPermissionDialog(parentDialog: BottomSheetDialog) {
        AlertDialog.Builder(requireContext())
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
        val dialog = BottomSheetDialog(requireContext())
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

        rvApps.layoutManager = LinearLayoutManager(context)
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
        val pm = requireContext().packageManager
        val installedPackages = pm.getInstalledPackages(0).map { it.packageName }
        return list.map { app ->
            val isInstalled = installedPackages.contains(app.packageName)
            app.copy(isInstalled = isInstalled)
        }
    }

    private fun updateWeightUI() {
        val ui = vitalElements["Gewicht"] ?: return
        ui.valueText.text = currentWeight.toInt().toString() + " kg"
        ui.targetText?.text = String.format(Locale.GERMAN, "Ziel: %.0f kg", targetWeight)
        ui.modeTagText?.visibility = View.VISIBLE
        ui.modeTagText?.text = "| $weightMode"

        when(weightMode) {
            "Abnehmen" -> ui.modeTagText?.setTextColor(Color.parseColor("#4CAF50"))
            "Aufbau" -> ui.modeTagText?.setTextColor(Color.parseColor("#2196F3"))
            else -> ui.modeTagText?.setTextColor(Color.GRAY)
        }

        val progress = when(weightMode) {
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
        ui.progress.setProgress(progress, true)
    }

    private fun showDetailDialog(title: String, vitalUI: VitalUI) {
        val dialog = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_vital_detail, null)

        val tvTitle = view.findViewById<TextView>(R.id.tvDetailTitle)
        val tvValueDisplay = view.findViewById<TextView>(R.id.tvTargetValueDisplay)
        val slider = view.findViewById<Slider>(R.id.sliderTarget)
        val rgWeightMode = view.findViewById<RadioGroup>(R.id.rgWeightMode)
        val llWeightMode = view.findViewById<LinearLayout>(R.id.llWeightMode)
        val btnClose = view.findViewById<ImageButton>(R.id.btnCloseDetailSheet)

        tvTitle.text = title

        if (isDataSynced && title != "Gewicht") {
            val tvSourceHint = TextView(context).apply {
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
            "Herzschlag" -> setupSlider(slider, 40f, 110f, 1f, 75f)
            "Schlaf" -> setupSlider(slider, 3f, 12f, 0.5f, 7.5f)
            "Kalorien" -> setupSlider(slider, 1800f, 5300f, 10f, 3550f)
            "Schritte" -> setupSlider(slider, 1000f, 40000f, 100f, 20500f)
            "Trinken" -> setupSlider(slider, 1f, 6f, 0.25f, 3.5f)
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
            if (title == "Gewicht") {
                targetWeight = value
                updateWeightUI()
            } else {
                vitalUI.targetText?.text = "Ziel: ${formatValue(value)}"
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
            if (element.unit == "kg") continue
            val animator = ValueAnimator.ofInt(0, 70)
            animator.duration = 1000
            animator.addUpdateListener { 
                val value = it.animatedValue as Int
                element.progress.progress = value 
            }
            animator.start()
        }
    }

    data class VitalUI(
        val progress: CircularProgressIndicator,
        val valueText: TextView,
        val targetText: TextView?,
        val modeTagText: TextView?,
        val targetValue: Int,
        val unit: String
    )
}