package com.example.fitnesskindv6

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSnapHelper
import androidx.recyclerview.widget.RecyclerView
import android.os.Handler
import android.os.Looper
import java.text.SimpleDateFormat
import java.util.*
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.button.MaterialButton
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class TrainingsplaeneActivity : AppCompatActivity() {

    // FEHLERBEHEBUNG: Die Datenklasse muss hier ebenfalls existieren!
    data class EditableExercise(
        val originalName: String,
        var sets: String,
        var reps: String,
        var weight: String,
        var time: String,
        var machineSettings: String = "",
        var note: String = ""
    )

    private fun resolveColorAttr(attrId: Int): Int {
        val typedValue = android.util.TypedValue()
        theme.resolveAttribute(attrId, typedValue, true)
        return typedValue.data
    }

    private val machineConfigs = mapOf(
        "Beinstrecker" to mapOf("Rückenpolster" to (1..8), "Fußpolster" to (1..4)),
        "Latzug" to mapOf("Beinpolster" to (1..4)),
        "Rückenzug (Latzug)" to mapOf("Beinpolster" to (1..4)),
        "Beinbeuger, liegend" to mapOf("Fußpolster" to (1..5), "Armpolster" to (1..4), "Hüftradius" to (1..5)),
        "Rückenstrecker" to mapOf("Beinpolster" to (1..8), "Hüftradius" to (1..5), "Schulterpolster" to (1..5)),
        "Abduktionsmaschine" to mapOf("Fußpolster" to (1..6)),
        "Adduktionsmaschine" to mapOf("Fußpolster" to (1..6)),
        "Butterfly" to mapOf("Griffe" to (1..6), "Sitzpolster" to (1..8)),
        "Rotatory Torso" to mapOf("Winkel" to (0..70 step 10)),
        "Butterfly und Reverse" to mapOf("Sitzpolster" to (1..7), "Vorne" to (0..4), "Hinten" to (0..4)),
        "Rudern, sitzend" to mapOf("Sitzpolster" to (1..7), "Brustpolster" to (1..8)),
        "Rudern sitzend" to mapOf("Sitzpolster" to (1..7), "Brustpolster" to (1..8)),
        "Brustpresse" to mapOf("Sitzpolster" to (1..7)),
        "Bauchmuskelmaschine" to mapOf("Sitzpolster" to (1..7), "Brustpolster" to (-1..4)),
        "Bauchmuskelmaschine MX-S51" to mapOf("Sitzpolster" to (1..7)),
        "Wadenpresse" to mapOf("Sitzpolster" to (1..8)),
        "Trizepsstrecker" to mapOf("Sitzpolster" to (1..8)),
        "Trizepsmaschine" to mapOf("Sitzpolster" to (1..8)),
        "Bizepsmaschine" to mapOf("Sitzpolster" to (1..8)),
        "Schulterdrücken" to mapOf("Sitzpolster" to (1..7)),
        "Schulterpresse" to mapOf("Sitzpolster" to (1..7)),
        "Seitehebemaschine" to mapOf("Sitzpolster" to (1..8))
    )

    private lateinit var db: AppDatabase
    private lateinit var adapter: TrainingPlanAdapter
    private var isExerciseMode = true


    // Wheel-UI für Erstellen
    private lateinit var optionsContainer: RecyclerView
    private lateinit var optionsDimmer: View
    private lateinit var fabCreatePlanToggle: FloatingActionButton
    private val snapHelper = LinearSnapHelper()
    private var isOptionsVisible = false
    private var lastSnappedPosition = -1

    class Option(val label: String, val onSelect: () -> Unit)

    private val muscleGroups = mapOf(
        "Oberkörper" to listOf("Brust", "Rücken", "Schultern"),
        "Unterkörper" to listOf("Quads", "Po", "Beinbeuger"),
        "Arme" to listOf("Bizeps", "Trizeps"),
        "Beine" to listOf("Waden", "Quads"),
        "Bauch" to listOf("Bauchmuskeln")
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_trainingsplaene)
        
        val topHotbar = findViewById<View>(R.id.topHotbar)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            topHotbar.setPadding(topHotbar.paddingLeft, systemBars.top, topHotbar.paddingRight, topHotbar.paddingBottom)
            val baseHeight = (64 * resources.displayMetrics.density).toInt()
            val lp = topHotbar.layoutParams
            lp.height = baseHeight + systemBars.top
            topHotbar.layoutParams = lp
            
            // Padding für den Bottom-Bereich (FABs)
            val rv = findViewById<RecyclerView>(R.id.rvSubscribedPlans)
            rv.setPadding(rv.paddingLeft, rv.paddingTop, rv.paddingRight, (100 * resources.displayMetrics.density).toInt() + systemBars.bottom)
            
            findViewById<FloatingActionButton>(R.id.fabSearchPlans).let {
                val marginLp = it.layoutParams as androidx.constraintlayout.widget.ConstraintLayout.LayoutParams
                marginLp.bottomMargin = (48 * resources.displayMetrics.density).toInt() + systemBars.bottom
                it.layoutParams = marginLp
            }
            findViewById<FloatingActionButton>(R.id.fabCreatePlanToggle).let {
                val marginLp = it.layoutParams as androidx.constraintlayout.widget.ConstraintLayout.LayoutParams
                marginLp.bottomMargin = (48 * resources.displayMetrics.density).toInt() + systemBars.bottom
                it.layoutParams = marginLp
            }

            insets
        }

        db = AppDatabase.getDatabase(this)
        CloudContentSyncManager.startRealtimeSync(this)

        val rv = findViewById<RecyclerView>(R.id.rvSubscribedPlans)
        rv.layoutManager = LinearLayoutManager(this)
        adapter = TrainingPlanAdapter(emptyList())
        rv.adapter = adapter

        observeVisiblePlans()
        
        val editPlanId = intent.getLongExtra("OPEN_EDIT_PLAN_ID", -1L)
        if (editPlanId != -1L) {
            lifecycleScope.launch {
                val plan = db.trainingPlanDao().getPlanById(editPlanId)
                plan?.let { showEditMenu(it) }
            }
        }

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        findViewById<ImageButton>(R.id.btnCalendar).setOnClickListener {
            startActivity(Intent(this, TrainingCalendarActivity::class.java))
        }

        // Buttons für Erstellen und Suchen
        findViewById<FloatingActionButton>(R.id.fabSearchPlans).setOnClickListener {
            startActivity(Intent(this, SearchTrainingPlansActivity::class.java))
        }

        optionsContainer = findViewById(R.id.optionsContainer)
        optionsDimmer = findViewById(R.id.optionsDimmer)
        fabCreatePlanToggle = findViewById(R.id.fabCreatePlanToggle)

        snapHelper.attachToRecyclerView(optionsContainer)
        optionsDimmer.setOnClickListener { if (isOptionsVisible) toggleOptions(false) }

        fabCreatePlanToggle.setOnClickListener {
            if (!isOptionsVisible) {
                showCreateOptions()
            } else {
                toggleOptions(false)
            }
        }

    }

    override fun onResume() {
        super.onResume()
        loadSubscribedPlans()
    }

    private fun observeVisiblePlans() {
        lifecycleScope.launch {
            db.trainingPlanDao().getAllPlansFlow().collectLatest { allPlans ->
                val visible = allPlans
                    .filter { it.isSubscribed || it.isOfficial }
                    .sortedWith(compareByDescending<TrainingPlanEntity> { it.isSubscribed }.thenBy { it.name })
                renderPlanList(visible)
            }
        }
    }

    private fun loadSubscribedPlans() {
        lifecycleScope.launch {
            val allPlans = db.trainingPlanDao().getAllPlans()
            val visible = allPlans
                .filter { it.isSubscribed || it.isOfficial }
                .sortedWith(compareByDescending<TrainingPlanEntity> { it.isSubscribed }.thenBy { it.name })
            runOnUiThread {
                renderPlanList(visible)
            }
        }
    }

    private fun renderPlanList(plans: List<TrainingPlanEntity>) {
        val rv = findViewById<RecyclerView>(R.id.rvSubscribedPlans)
        val tvNoPlans = findViewById<TextView>(R.id.tvNoPlans)

        if (plans.isEmpty()) {
            rv.visibility = View.GONE
            tvNoPlans.visibility = View.VISIBLE
        } else {
            rv.visibility = View.VISIBLE
            tvNoPlans.visibility = View.GONE
            adapter.updatePlans(plans)
        }
    }

    // FEHLERBEHEBUNG: Diese Funktion hat komplett gefehlt!
    private fun parseExercises(json: String): MutableList<EditableExercise> {
        if (json.isBlank()) return mutableListOf()
        
        // Check if it's the old JSON format
        if (json.startsWith("[") && json.endsWith("]")) {
            try {
                val listType = object : com.google.gson.reflect.TypeToken<List<ExerciseEntry>>() {}.type
                val legacyList: List<ExerciseEntry> = com.google.gson.Gson().fromJson(json, listType)
                return legacyList.map { 
                    EditableExercise(
                        originalName = it.name,
                        sets = it.sets,
                        reps = it.reps,
                        weight = it.weight,
                        time = it.time,
                        machineSettings = it.machineSettings.replace("; ", "|"),
                        note = it.note
                    )
                }.toMutableList()
            } catch (e: Exception) {
                // Fallback to normal parsing if JSON parsing fails
            }
        }

        return json.split(";").filter { it.isNotBlank() }.map { part ->
            // Format: "Name|Sets x Reps - Weightkg[Key:Val|Key:Val]{Note}"
            val name = part.substringBefore("|").trim()
            val rest = part.substringAfter("|", "")

            val noteMatch = Regex("\\{(.*?)\\}").find(rest)
            val note = noteMatch?.groupValues?.get(1) ?: ""
            val restNoNote = rest.replace(Regex("\\{.*?\\}"), "")

            val settingsMatch = Regex("\\[(.*?)\\]").find(restNoNote)
            val machineSettings = settingsMatch?.groupValues?.get(1) ?: ""
            val statsPart = restNoNote.replace(Regex("\\[.*?\\]"), "").trim()

            val sets = Regex("(\\d+)\\s*x").find(statsPart)?.groupValues?.get(1) ?: "3"
            val reps = Regex("x\\s*(\\d+)").find(statsPart)?.groupValues?.get(1) ?: "12"
            val weight = Regex("-\\s*([\\d.]+)\\s*kg").find(statsPart)?.groupValues?.get(1) ?: "0"

            EditableExercise(name, sets, reps, weight, "60", machineSettings, note)
        }.toMutableList()
    }

    private fun serializeExercises(items: List<EditableExercise>): String {
        return items.joinToString(";") { it ->
            val settings = if (it.machineSettings.isNotEmpty()) "[${it.machineSettings}]" else ""
            val note = if (it.note.isNotEmpty()) "{${it.note}}" else ""
            "${it.originalName}|${it.sets} x ${it.reps} - ${it.weight}kg$settings$note"
        }
    }

    private fun isIsolation(name: String): Boolean {
        val isoExercises = listOf(
            "Butterfly", "Beinstrecker", "Bizepsmaschine", "Beinbeuger", "Adduktor",
            "Abduktor", "Trizepsmaschine", "Trizepsstrecker", "Seitehebemaschine",
            "Seitenheben", "Butterfly/Reverse", "Bauchmuskelmaschine", "Rotary Torso",
            "Wadenpresse", "Beinbeuger (liegend)"
        )
        return isoExercises.any { name.contains(it, ignoreCase = true) }
    }

    private fun showEditMenu(plan: TrainingPlanEntity) {
        MenuFactory.createStandardMenu(this, R.layout.bottom_sheet_edit_plan) { view, dialog ->

            // 1. Grunddaten & Standard-Werte (für Reset-Vergleich)
            val exerciseList = parseExercises(plan.exercisesJson)
            val currentMuscles = plan.musclesJson.split(", ").filter { it.isNotBlank() }.toMutableList()
            
            val originalJson = plan.originalJson
            var standardWarm = plan.warmupMinutes
            var standardCool = plan.cooldownMinutes
            var standardRestBasic = plan.restBasicSeconds
            var standardRestIso = plan.restIsoSeconds
            var standardDesc = plan.description
            var standardExJson = plan.exercisesJson
            var standardName = plan.name

            if (!originalJson.isNullOrBlank()) {
                try {
                    val metaMatch = Regex("METADATA\\{(.*?)\\}").find(originalJson)
                    val metaJson = metaMatch?.groupValues?.get(1) ?: ""
                    if (metaJson.isNotEmpty()) {
                        val meta = com.google.gson.Gson().fromJson(metaJson, Map::class.java)
                        standardWarm = (meta["warmup"] as? Double)?.toInt() ?: standardWarm
                        standardCool = (meta["cooldown"] as? Double)?.toInt() ?: standardCool
                        standardRestBasic = (meta["restBasic"] as? Double)?.toInt() ?: standardRestBasic
                        standardRestIso = (meta["restIso"] as? Double)?.toInt() ?: standardRestIso
                        standardDesc = meta["description"] as? String ?: standardDesc
                        standardName = meta["name"] as? String ?: standardName
                    }
                    val rawEx = originalJson.replace(Regex("METADATA\\{.*?\\}"), "").trim()
                    standardExJson = serializeExercises(parseExercises(rawEx))
                } catch (e: Exception) {}
            } else {
                // Wenn kein Original da ist, ist der Ausgangszustand beim Öffnen der Standard
                standardExJson = serializeExercises(exerciseList)
            }

            // Zeit-Werte initialisieren
            var warmVal = plan.warmupMinutes
            var coolVal = plan.cooldownMinutes
            var restBasicVal = plan.restBasicSeconds
            var restIsoVal = plan.restIsoSeconds
            
            val tvWarm = view.findViewById<TextView>(R.id.tvWarmValue)
            val tvCool = view.findViewById<TextView>(R.id.tvCoolValue)
            val tvRestBasic = view.findViewById<TextView>(R.id.tvRestBasicValue)
            val tvRestIso = view.findViewById<TextView>(R.id.tvRestIsoValue)
            val tvExCount = view.findViewById<TextView>(R.id.tvExerciseCount)

            // Initialwerte in UI setzen
            tvWarm?.text = warmVal.toString()
            tvCool?.text = coolVal.toString()
            tvRestBasic?.text = restBasicVal.toString()
            tvRestIso?.text = restIsoVal.toString()

            fun updateCount() { tvExCount?.text = "${exerciseList.size} Übungen" }
            updateCount()
            
            // Slider & Adapter
            val rvSlider = view.findViewById<RecyclerView>(R.id.rvExerciseSlider)
            rvSlider?.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
            
            var resetChecker: (() -> Unit)? = null

            // Planname & UI Elemente
            val etPlanName = view.findViewById<EditText>(R.id.etPlanName)
            val btnSets = view.findViewById<View>(R.id.btnModeSettings)
            val btnEx = view.findViewById<View>(R.id.btnModeExercises)
            val btnReset = view.findViewById<View>(R.id.btnReset)

            val secDesc = view.findViewById<View>(R.id.sectionDescription)
            val secSets = view.findViewById<View>(R.id.sectionTimeSettings)
            val secEx = view.findViewById<View>(R.id.sectionExerciseEdit)

            val etPlanDesc = view.findViewById<EditText>(R.id.etPlanDescription)

            // Reset-Check Logik
            fun checkResetState() {
                val currentExJson = (rvSlider?.adapter as? ExerciseSliderAdapter)?.getUpdatedJson()?.trim() ?: ""
                
                val isSetsModified = warmVal != standardWarm || coolVal != standardCool ||
                        restBasicVal != standardRestBasic || restIsoVal != standardRestIso
                
                val isExModified = currentExJson != standardExJson.trim() ||
                        etPlanDesc?.text?.toString() != standardDesc ||
                        etPlanName?.text?.toString() != standardName

                val isDifferent = isSetsModified || isExModified
                
                // Reset Button Logik: Jetzt immer aktiv wenn Änderungen vorliegen
                val canReset = isDifferent
                btnReset?.isEnabled = canReset
                btnReset?.alpha = if (canReset) 1.0f else 0.4f

                // UI Mode Icons aktualisieren (Farbindikator für Änderungen)
                val activeColor = resolveColorAttr(R.attr.selected_red)
                val normalColor = resolveColorAttr(R.attr.text_primary)

                btnSets?.findViewById<ImageView>(R.id.ivIconSettings)?.setColorFilter(
                    if (isSetsModified) activeColor else normalColor
                )
                btnEx?.findViewById<ImageView>(R.id.ivIconEx)?.setColorFilter(
                    if (isExModified) activeColor else normalColor
                )
            }
            resetChecker = ::checkResetState

            // Sektions-Logik: Beschreibung (secDesc) jetzt bei Button 2 (Exercises)
            fun updateModeUI(mode: Int) {
                btnSets?.isSelected = (mode == 1)
                btnEx?.isSelected = (mode == 2)

                secSets?.visibility = if (mode == 1) View.VISIBLE else View.GONE
                secEx?.visibility = if (mode == 2) View.VISIBLE else View.GONE
                secDesc?.visibility = if (mode == 2) View.VISIBLE else View.GONE

                checkResetState()
            }

            val sliderAdapter = ExerciseSliderAdapter(exerciseList, currentMuscles) {
                updateCount()
                resetChecker.invoke()
            }
            rvSlider?.adapter = sliderAdapter
            LinearSnapHelper().attachToRecyclerView(rvSlider)

            etPlanName?.setText(plan.name)
            etPlanDesc?.setText(plan.description)
            checkResetState()

            btnSets?.setOnClickListener { updateModeUI(1) }
            btnEx?.setOnClickListener { updateModeUI(2) }

            updateModeUI(1)

            // Change-Listeners für Reset-Status
            etPlanName?.addTextChangedListener(afterTextChanged = { checkResetState() })
            etPlanDesc?.addTextChangedListener(afterTextChanged = { checkResetState() })

            view.findViewById<View>(R.id.btnWarmPlus)?.setOnClickListener { warmVal++; tvWarm?.text = warmVal.toString(); checkResetState() }
            view.findViewById<View>(R.id.btnWarmMinus)?.setOnClickListener { if(warmVal > 0) warmVal--; tvWarm?.text = warmVal.toString(); checkResetState() }
            view.findViewById<View>(R.id.btnCoolPlus)?.setOnClickListener { coolVal++; tvCool?.text = coolVal.toString(); checkResetState() }
            view.findViewById<View>(R.id.btnCoolMinus)?.setOnClickListener { if(coolVal > 0) coolVal--; tvCool?.text = coolVal.toString(); checkResetState() }
            view.findViewById<View>(R.id.btnRestBasicPlus)?.setOnClickListener { restBasicVal += 5; tvRestBasic?.text = restBasicVal.toString(); checkResetState() }
            view.findViewById<View>(R.id.btnRestBasicMinus)?.setOnClickListener { if(restBasicVal > 5) restBasicVal -= 5; tvRestBasic?.text = restBasicVal.toString(); checkResetState() }
            view.findViewById<View>(R.id.btnRestIsoPlus)?.setOnClickListener { restIsoVal += 5; tvRestIso?.text = restIsoVal.toString(); checkResetState() }
            view.findViewById<View>(R.id.btnRestIsoMinus)?.setOnClickListener { if(restIsoVal > 5) restIsoVal -= 5; tvRestIso?.text = restIsoVal.toString(); checkResetState() }

            view.findViewById<ImageButton>(R.id.btnAddExercise)?.setOnClickListener {
                sliderAdapter.showSearchSheet(rvSlider) {
                    updateCount()
                    checkResetState()
                }
            }

            // Save & Reset Actions
            view.findViewById<View>(R.id.btnSaveEdits)?.setOnClickListener {
                lifecycleScope.launch {
                    val updated = plan.copy(
                        name = etPlanName?.text?.toString() ?: plan.name,
                        description = etPlanDesc?.text?.toString() ?: plan.description,
                        warmupMinutes = warmVal,
                        cooldownMinutes = coolVal,
                        restBasicSeconds = restBasicVal,
                        restIsoSeconds = restIsoVal,
                        musclesJson = currentMuscles.joinToString(", "),
                        exercisesJson = sliderAdapter.getUpdatedJson()
                    )
                    db.trainingPlanDao().updatePlan(updated)
                    loadSubscribedPlans()
                    dialog.dismiss()
                }
            }

            btnReset?.setOnClickListener {
                // Fokus entfernen um TextWatcher-Interferenzen zu verhindern (verhindert Cursor-Sprünge und Daten-Loops)
                currentFocus?.clearFocus()

                exerciseList.clear()
                exerciseList.addAll(parseExercises(standardExJson))
                sliderAdapter.notifyDataSetChanged()
                updateCount()
                
                warmVal = standardWarm
                coolVal = standardCool
                restBasicVal = standardRestBasic
                restIsoVal = standardRestIso
                
                // UI-Werte explizit aktualisieren
                tvWarm?.text = warmVal.toString()
                tvCool?.text = coolVal.toString()
                tvRestBasic?.text = restBasicVal.toString()
                tvRestIso?.text = restIsoVal.toString()

                etPlanName?.setText(standardName)
                etPlanDesc?.setText(standardDesc)
                
                checkResetState()
                val msg = if (!originalJson.isNullOrBlank()) "Plan auf Standard zurückgesetzt" else "Änderungen verworfen"
                Toast.makeText(this@TrainingsplaeneActivity, msg, Toast.LENGTH_SHORT).show()
            }

            view.findViewById<ImageButton>(R.id.btnCloseSheet)?.setOnClickListener { dialog.dismiss() }
        }.show()
    }

    private fun showPlanDetails(plan: TrainingPlanEntity) {
        MenuFactory.createStandardMenu(this, R.layout.bottom_sheet_plan_details) { view, dialog ->

            val tvDetailName = view.findViewById<TextView>(R.id.tvDetailName)
            val tvCreatorInfo = view.findViewById<TextView>(R.id.tvCreatorInfo)
            val tvPublishDate = view.findViewById<TextView>(R.id.tvPublishDate)
            val tvDescription = view.findViewById<TextView>(R.id.tvDetailDescription)
            val btnSubscribeAction = view.findViewById<ImageButton>(R.id.btnSubscribeAction)

            val btnTabExercises = view.findViewById<View>(R.id.btnTabExercises)
            val btnTabMuscles = view.findViewById<View>(R.id.btnTabMuscles)

            val btnStartPlan = view.findViewById<ImageButton>(R.id.btnStartPlanCompact)
            val btnAddToCalendar = view.findViewById<ImageButton>(R.id.btnAddToCalendar)
            val btnCancelDetails = view.findViewById<ImageButton>(R.id.btnCancelDetails)
            val btnGeneratePdf = view.findViewById<ImageButton>(R.id.btnGeneratePdf)

            tvDetailName.text = plan.name
            tvDetailName.isSelected = true 
            tvCreatorInfo.text = "Von: ${plan.creatorName}"
            tvPublishDate.text = "Veröffentlicht am: ${plan.publishDate}"
            tvDescription.text = plan.description

            val info = PlanDetailInfoController(view, plan)
            dialog.setOnDismissListener { info.stop() }

            // Abo-Logik mit Icon
            fun updateAboIcon(isSubscribed: Boolean) {
                if (isSubscribed) {
                    btnSubscribeAction.setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
                    btnSubscribeAction.imageTintList = ColorStateList.valueOf(ContextCompat.getColor(this@TrainingsplaeneActivity, R.color.inactive_red))
                } else {
                    btnSubscribeAction.setImageResource(R.drawable.ic_plus)
                    btnSubscribeAction.imageTintList = ColorStateList.valueOf(ContextCompat.getColor(this@TrainingsplaeneActivity, R.color.active_green))
                }
            }

            var currentSubscribed = plan.isSubscribed
            updateAboIcon(currentSubscribed)

            btnSubscribeAction.setOnClickListener {
                currentSubscribed = !currentSubscribed
                updateAboIcon(currentSubscribed)
                lifecycleScope.launch {
                    val updatedPlan = plan.copy(isSubscribed = currentSubscribed)
                    db.trainingPlanDao().updatePlan(updatedPlan)
                    loadSubscribedPlans()
                }
            }

            btnAddToCalendar.setOnClickListener {
                showAddToCalendarDialog(plan)
            }

            updateTabUI(btnTabExercises, btnTabMuscles)
            info.setExerciseMode(true)

            btnTabExercises.setOnClickListener {
                updateTabUI(btnTabExercises, btnTabMuscles)
                info.setExerciseMode(true)
            }

            btnTabMuscles.setOnClickListener {
                updateTabUI(btnTabMuscles, btnTabExercises)
                info.setExerciseMode(false)
            }

            btnStartPlan.setOnClickListener {
                startTraining(plan)
                dialog.dismiss()
            }

            btnCancelDetails.setOnClickListener {
                dialog.dismiss()
            }

            btnGeneratePdf.setOnClickListener {
                val file = TrainingPlanPdfGenerator.generatePlanPdf(this@TrainingsplaeneActivity, plan)
                if (file != null) {
                    val uri = androidx.core.content.FileProvider.getUriForFile(
                        this@TrainingsplaeneActivity,
                        "${packageName}.fileprovider",
                        file
                    )
                    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "application/pdf")
                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    try {
                        startActivity(intent)
                    } catch (e: Exception) {
                        android.widget.Toast.makeText(this@TrainingsplaeneActivity, "Keine PDF-App gefunden", android.widget.Toast.LENGTH_SHORT).show()
                    }
                } else {
                    android.widget.Toast.makeText(this@TrainingsplaeneActivity, "PDF konnte nicht erstellt werden", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }.show()
    }


    private fun showAddToCalendarDialog(plan: TrainingPlanEntity) {
        val dbDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.GERMAN)
        val dateFormat = SimpleDateFormat("dd. MMM", Locale.GERMAN)
        val dayFormat = SimpleDateFormat("EEEE", Locale.GERMAN)

        var currentWeekStart = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.time

        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.time

        MenuFactory.createStandardMenu(this, R.layout.layout_exercise_selection_full) { view, dialog ->
            val tvTitleTop = view.findViewById<android.widget.TextView>(R.id.tvTitleTop)
            val tvTitleBottom = view.findViewById<android.widget.TextView>(R.id.tvTitleSelectionBottom)
            val btnPrev = view.findViewById<android.widget.ImageButton>(R.id.btnPrevWeekSelection)
            val btnNext = view.findViewById<android.widget.ImageButton>(R.id.btnNextWeekSelection)
            val rv = view.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rvExerciseSelectionInSheet)
            val btnClose = view.findViewById<android.widget.ImageButton>(R.id.btnCloseSelection)
            val weekNav = view.findViewById<android.view.View>(R.id.llWeekNavBottom)

            tvTitleTop?.text = "Tag auswählen"
            weekNav?.visibility = View.VISIBLE
            
            // RV Höhe auf ca. 5 Items begrenzen (5 * ~85dp)
            val density = resources.displayMetrics.density
            rv.layoutParams.height = (425 * density).toInt()

            rv.layoutManager = LinearLayoutManager(this)
            btnClose?.setOnClickListener { dialog.dismiss() }

            fun updateWeekUI() {
                val cal = Calendar.getInstance()
                cal.time = currentWeekStart
                val days = mutableListOf<Date>()
                for (i in 0 until 7) {
                    days.add(cal.time)
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                }
                cal.add(Calendar.DAY_OF_YEAR, -1)
                val weekEnd = cal.time

                tvTitleBottom?.text = "${dateFormat.format(currentWeekStart)} - ${dateFormat.format(weekEnd)}"
                
                btnPrev?.isEnabled = currentWeekStart.after(today) || 
                                     SimpleDateFormat("yyyy-ww").format(currentWeekStart) != SimpleDateFormat("yyyy-ww").format(today)
                btnPrev?.alpha = if (btnPrev?.isEnabled == true) 1.0f else 0.3f

                rv.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                    inner class DayVH(v: View) : RecyclerView.ViewHolder(v) {
                        val tvDayName = v.findViewById<TextView>(R.id.tvDayName)
                        val tvDate = v.findViewById<TextView>(R.id.tvDate)
                        val tvInfo = v.findViewById<TextView>(R.id.tvInfo)
                        val ivStatus = v.findViewById<ImageView>(R.id.ivStatus)
                        val toggleContainer = v.findViewById<LinearLayout>(R.id.llToggleContainer)
                        val btnWeekly = v.findViewById<ImageButton>(R.id.btnToggleWeekly)
                        val btnSingle = v.findViewById<ImageButton>(R.id.btnToggleSingle)
                        val actionContainer = v.findViewById<View>(R.id.flActionContainer)
                        val btnAction = v.findViewById<ImageButton>(R.id.btnAction)
                        val llMain = v.findViewById<LinearLayout>(R.id.llMainContainer)
                        val llMiddleBlock = v.findViewById<LinearLayout>(R.id.llMiddleBlock)

                        var isWeekly = true
                        
                        init {
                            v.findViewById<CheckBox>(R.id.cbDaySelection).visibility = View.GONE
                            ivStatus.visibility = View.GONE // Keine Symbole vor den Items
                            llMain.setBackgroundColor(Color.TRANSPARENT)
                        }
                    }

                    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
                        DayVH(LayoutInflater.from(parent.context).inflate(R.layout.item_calendar_day, parent, false))

                    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                        val date = days[position]
                        val dateStr = dbDateFormat.format(date)
                        val todayStr = dbDateFormat.format(today)
                        val dayVH = holder as DayVH
                        
                        dayVH.tvDayName.text = dayFormat.format(date)
                        dayVH.tvDate.text = dateFormat.format(date)

                        val borderColor = when {
                            dateStr < todayStr -> Color.LTGRAY
                            dateStr == todayStr -> Color.parseColor("#4CAF50")
                            else -> Color.parseColor("#FF5252")
                        }

                        val drawable = ContextCompat.getDrawable(this@TrainingsplaeneActivity, R.drawable.border_calendar_middle)?.mutate() as? android.graphics.drawable.GradientDrawable
                        drawable?.setStroke(4, borderColor)
                        dayVH.llMiddleBlock.background = drawable

                        lifecycleScope.launch {
                            val existing = db.calendarDao().getPlanForDate(dateStr)
                            runOnUiThread {
                                dayVH.actionContainer.visibility = View.VISIBLE
                                dayVH.btnAction.visibility = View.VISIBLE
                                
                                if (existing != null) {
                                    dayVH.tvInfo.text = existing.planName
                                    dayVH.toggleContainer.visibility = View.VISIBLE
                                    dayVH.isWeekly = existing.isWeekly
                                    updateToggleColors(dayVH)

                                    // Single-Limit: 7 Tage ab heute
                                    val diffDays = (date.time - today.time) / (1000 * 60 * 60 * 24)
                                    val canSingle = diffDays <= 7
                                    dayVH.btnSingle.isEnabled = canSingle
                                    dayVH.btnSingle.alpha = if (canSingle) 1.0f else 0.3f

                                    dayVH.btnAction.setImageResource(android.R.drawable.ic_menu_delete)
                                    dayVH.btnAction.setColorFilter(Color.GRAY)
                                    dayVH.btnAction.setOnClickListener {
                                        lifecycleScope.launch {
                                            db.calendarDao().deletePlanForDate(dateStr)
                                            if (existing.isWeekly) {
                                                db.calendarDao().deleteFutureRepeats(existing.planId, dateStr)
                                            }
                                            runOnUiThread { updateWeekUI() }
                                        }
                                    }

                                    dayVH.btnWeekly.setOnClickListener {
                                        if (!dayVH.isWeekly) {
                                            savePlanToCalendar(dateStr, plan, true)
                                            updateWeekUI()
                                        }
                                    }
                                    dayVH.btnSingle.setOnClickListener {
                                        if (dayVH.isWeekly) {
                                            lifecycleScope.launch {
                                                db.calendarDao().deleteFutureRepeats(plan.id, dateStr)
                                                db.calendarDao().insertPlan(existing.copy(isWeekly = false))
                                                runOnUiThread { updateWeekUI() }
                                            }
                                        }
                                    }
                                    dayVH.itemView.setOnClickListener(null) // Kein Menü öffnen
                                } else {
                                    dayVH.tvInfo.text = "Kein Training"
                                    dayVH.toggleContainer.visibility = View.GONE
                                    dayVH.btnAction.setImageResource(android.R.drawable.ic_input_add)
                                    dayVH.btnAction.setColorFilter(ContextCompat.getColor(this@TrainingsplaeneActivity, R.color.active_green))
                                    
                                    dayVH.btnAction.setOnClickListener {
                                        savePlanToCalendar(dateStr, plan, true) // Standard wöchentlich
                                        updateWeekUI()
                                    }
                                    dayVH.itemView.setOnClickListener { dayVH.btnAction.performClick() }
                                }
                            }
                        }
                    }
                    
                    private fun updateToggleColors(vh: DayVH) {
                        vh.btnWeekly.isSelected = vh.isWeekly
                        vh.btnSingle.isSelected = !vh.isWeekly
                    }

                    override fun getItemCount() = 7
                }
            }

            btnPrev?.setOnClickListener {
                val cal = Calendar.getInstance()
                cal.time = currentWeekStart
                cal.add(Calendar.DAY_OF_YEAR, -7)
                val nowCal = Calendar.getInstance().apply { time = today }
                if (cal.get(Calendar.WEEK_OF_YEAR) >= nowCal.get(Calendar.WEEK_OF_YEAR) || cal.get(Calendar.YEAR) > nowCal.get(Calendar.YEAR)) {
                    currentWeekStart = cal.time
                    updateWeekUI()
                }
            }

            btnNext?.setOnClickListener {
                val cal = Calendar.getInstance()
                cal.time = currentWeekStart
                cal.add(Calendar.DAY_OF_YEAR, 7)
                currentWeekStart = cal.time
                updateWeekUI()
            }

            updateWeekUI()
            view.findViewById<EditText>(R.id.etSearchExerciseInSheet)?.visibility = View.GONE
        }.show()
    }

    private fun savePlanToCalendar(date: String, plan: TrainingPlanEntity, isWeekly: Boolean) {
        val dbDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.GERMAN)
        lifecycleScope.launch {
            if (isWeekly) {
                val startCal = Calendar.getInstance()
                startCal.time = dbDateFormat.parse(date) ?: Date()
                for (i in 0 until 12) {
                    val currentStr = dbDateFormat.format(startCal.time)
                    val existing = db.calendarDao().getPlanForDate(currentStr)
                    if (existing == null) {
                        db.calendarDao().insertPlan(CalendarEntity(dateString = currentStr, planId = plan.id, planName = plan.name, isWeekly = true))
                    } else if (i == 0) {
                        // Überschreibe Tag 0 falls vorhanden (wurde ja bestätigt im Dialog)
                        db.calendarDao().insertPlan(CalendarEntity(dateString = currentStr, planId = plan.id, planName = plan.name, isWeekly = true))
                    }
                    startCal.add(Calendar.DAY_OF_YEAR, 7)
                }
            } else {
                db.calendarDao().insertPlan(CalendarEntity(dateString = date, planId = plan.id, planName = plan.name, isWeekly = false))
            }
            runOnUiThread {
                Toast.makeText(this@TrainingsplaeneActivity, "Plan gespeichert!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun startTraining(plan: TrainingPlanEntity) {
        val intent = android.content.Intent(this, ActiveTrainingActivity::class.java).apply {
            putExtra("PLAN_ID", plan.id)
            putExtra("PLAN_NAME", plan.name)
        }
        startActivity(intent)
    }

    private fun updateTabUI(active: View, inactive: View) {
        active.isSelected = true
        inactive.isSelected = false
    }

    private fun showCreateOptions() {
        val options = listOf(
            Option("Manuell") {
                startActivity(Intent(this, CreateTrainingPlanActivity::class.java))
            },
            Option("Mit Assistent") {
                startActivity(Intent(this, TrainingPlanAssistantActivity::class.java))
            }
        )
        showOptions(options)
        toggleOptions(true)
    }

    private fun toggleOptions(show: Boolean) {
        if (isOptionsVisible == show) return
        isOptionsVisible = show

        val duration = 400L
        val interpolator = android.view.animation.DecelerateInterpolator()

        if (show) {
            optionsContainer.isVisible = true
            optionsDimmer.isVisible = true
            fabCreatePlanToggle.setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            optionsDimmer.animate().alpha(1f).setDuration(duration).start()

            optionsContainer.rotation = 180f
            optionsContainer.scaleX = 0.5f
            optionsContainer.scaleY = 0.5f
            optionsContainer.alpha = 0f
            optionsContainer.animate()
                .rotation(0f)
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(duration)
                .setInterpolator(interpolator)
                .start()
        } else {
            fabCreatePlanToggle.setImageResource(android.R.drawable.ic_menu_edit)
            optionsDimmer.animate().alpha(0f).setDuration(duration).withEndAction {
                optionsDimmer.isVisible = false
            }.start()

            optionsContainer.animate()
                .rotation(180f)
                .scaleX(0.5f)
                .scaleY(0.5f)
                .alpha(0f)
                .setDuration(duration)
                .setInterpolator(interpolator)
                .withEndAction {
                    optionsContainer.isVisible = false
                }
                .start()
        }
    }

    private fun showOptions(options: List<Option>) {
        optionsContainer.layoutManager = LinearLayoutManager(this)
        optionsContainer.adapter = OptionsAdapter(options) { option ->
            toggleOptions(false)
            option.onSelect()
        }

        val middle = (Int.MAX_VALUE / 2) - ((Int.MAX_VALUE / 2) % options.size.coerceAtLeast(1))
        optionsContainer.scrollToPosition(middle)
        optionsContainer.post { updateArcEffect() }

        optionsContainer.clearOnScrollListeners()
        optionsContainer.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                updateArcEffect()
                val layoutManager = recyclerView.layoutManager as? LinearLayoutManager ?: return
                val snapView = snapHelper.findSnapView(layoutManager)
                if (snapView != null) {
                    val position = layoutManager.getPosition(snapView)
                    if (position != lastSnappedPosition) {
                        if (lastSnappedPosition != -1) {
                            recyclerView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                        lastSnappedPosition = position
                    }
                }
            }
        })
    }

    private fun updateArcEffect() {
        val containerHeight = optionsContainer.height
        if (containerHeight <= 0) return

        val centerY = containerHeight / 2f
        val radius = containerHeight * 0.35f

        for (i in 0 until optionsContainer.childCount) {
            val child = optionsContainer.getChildAt(i)
            val childCenterInContainer = child.top + child.height / 2f
            val dy = childCenterInContainer - centerY
            val dist = kotlin.math.abs(dy)

            if (dist < radius) {
                val dx = kotlin.math.sqrt((radius * radius - dy * dy).toDouble()).toFloat()
                val maxOffset = 80f * resources.displayMetrics.density
                val offset = (dx / radius) * maxOffset
                child.translationX = -offset
                val scaleFactor = dx / radius
                val scale = 0.85f + (scaleFactor * 0.15f)
                child.scaleX = scale
                child.scaleY = scale
                child.alpha = 0.5f + (scaleFactor * 0.5f)
            } else {
                child.translationX = 0f
                child.alpha = 0.3f
                child.scaleX = 0.8f
                child.scaleY = 0.8f
            }
        }
    }

    private inner class OptionsAdapter(
        private val options: List<Option>,
        private val onClick: (Option) -> Unit
    ) : RecyclerView.Adapter<OptionsAdapter.ViewHolder>() {

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val button: MaterialButton = (view as ViewGroup).getChildAt(0) as MaterialButton
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val density = parent.resources.displayMetrics.density
            val container = FrameLayout(parent.context).apply {
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    RecyclerView.LayoutParams.WRAP_CONTENT
                )
                clipChildren = false
            }
            val btn = MaterialButton(parent.context).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    (48 * density).toInt()
                ).apply {
                    gravity = android.view.Gravity.END
                    setMargins(0, (6 * density).toInt(), (32 * density).toInt(), (6 * density).toInt())
                }
                isAllCaps = false
                textSize = 14f
                cornerRadius = (24 * density).toInt()
                setBackgroundColor(0xFF888888.toInt())
                setTextColor(Color.WHITE)
                strokeColor = ColorStateList.valueOf(Color.LTGRAY)
                strokeWidth = (1 * density).toInt()
                setPadding((24 * density).toInt(), 0, (24 * density).toInt(), 0)
            }
            container.addView(btn)
            return ViewHolder(container)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val option = options[position % options.size]
            holder.button.text = option.label
            holder.button.setOnClickListener { onClick(option) }
        }

        override fun getItemCount(): Int = if (options.isEmpty()) 0 else Int.MAX_VALUE
    }

    inner class TrainingPlanAdapter(private var plans: List<TrainingPlanEntity>) : RecyclerView.Adapter<TrainingPlanAdapter.VH>() {
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val tvName = v.findViewById<TextView>(R.id.tvPlanName)
            val tvCategory = v.findViewById<TextView>(R.id.tvPlanCategory)
            val tvDescription = v.findViewById<TextView>(R.id.tvPlanDescription)
            val btnEdit = v.findViewById<View>(R.id.btnEditPlan)
            val btnView = v.findViewById<View>(R.id.btnViewPlan)
            val btnStart = v.findViewById<View>(R.id.btnStartTraining)
        }
        override fun onCreateViewHolder(p: ViewGroup, t: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_training_plan, p, false))
        override fun onBindViewHolder(h: VH, p: Int) {
            val plan = plans[p]
            h.tvName.text = plan.name
            h.tvCategory.text = plan.category
            h.tvDescription.text = plan.description
            
            h.btnEdit.setOnClickListener { showEditMenu(plan) }
            h.btnView.setOnClickListener { showPlanDetails(plan) }
            h.btnStart.setOnClickListener { startTraining(plan) }
        }
        override fun getItemCount() = plans.size
        fun updatePlans(new: List<TrainingPlanEntity>) { plans = new; notifyDataSetChanged() }
    }

    // FEHLERBEHEBUNG: Die Slider Adapter Logik war unvollständig!
    inner class ExerciseSliderAdapter(val items: MutableList<EditableExercise>, val activeMuscles: List<String>, private val onItemsChanged: () -> Unit = {}) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            return ExerciseVH(LayoutInflater.from(parent.context).inflate(R.layout.item_exercise_slider, parent, false))
        }

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, p: Int) {
            if (h is ExerciseVH) {
                val item = items[p]
                
                val isIso = isIsolation(item.originalName)
                val tag = if (isIso) getString(R.string.create_plan_exercise_tag_isolation) else getString(R.string.create_plan_exercise_tag_compound)
                val color = if (isIso) getColor(R.attr.indicator_yellow) else getColor(R.attr.indicator_red)
                
                h.tvName.text = getString(R.string.create_plan_exercise_name_with_tag, item.originalName, tag)
                h.tvName.setTextColor(color)
                
                fun setupWatcher(et: EditText, type: Int, initialValue: String) {
                    val old = et.tag as? TextWatcher
                    if (old != null) et.removeTextChangedListener(old)
                    
                    if (!et.hasFocus() && et.text.toString() != initialValue) {
                        et.setText(initialValue)
                    }

                    val watcher = object : TextWatcher {
                        override fun afterTextChanged(s: Editable?) {
                            val input = s?.toString() ?: ""
                            if (input.isNotEmpty()) {
                                when(type) {
                                    0 -> item.sets = input
                                    1 -> item.reps = input
                                    2 -> item.weight = input.replace(",", ".")
                                }
                                onItemsChanged()
                            }
                        }
                        override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                        override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                    }
                    et.addTextChangedListener(watcher)
                    et.tag = watcher
                }

                setupWatcher(h.tvSets, 0, item.sets)
                setupWatcher(h.tvReps, 1, item.reps)
                setupWatcher(h.tvWeight, 2, item.weight)

                h.btnRemove.setOnClickListener {
                    items.removeAt(p)
                    notifyDataSetChanged()
                    onItemsChanged()
                }

                // Sektions-Logik (Quadratische Buttons)
                fun showSection(mode: Int) {
                    h.btnToggleValues.isSelected = (mode == 0)
                    h.btnToggleSettings.isSelected = (mode == 1)
                    h.btnToggleNote.isSelected = (mode == 2)
                    
                    h.layoutValues.visibility = if (mode == 0) View.VISIBLE else View.GONE
                    h.layoutSettings.visibility = if (mode == 1) View.VISIBLE else View.GONE
                    h.layoutNote.visibility = if (mode == 2) View.VISIBLE else View.GONE
                    
                    if (mode == 1) renderMachineSettings(h, item)

                    // Synchronize backgrounds with selection state if needed manually,
                    // but bg_selection_square should handle it via .isSelected
                }
                showSection(0)

                h.btnToggleNote.setOnClickListener { showSection(2) }

                val oldNote = h.etNote.tag as? TextWatcher
                if (oldNote != null) h.etNote.removeTextChangedListener(oldNote)
                
                if (!h.etNote.hasFocus() && h.etNote.text.toString() != item.note) {
                    h.etNote.setText(item.note)
                }
                
                val noteWatcher = object : TextWatcher {
                    override fun afterTextChanged(s: Editable?) { 
                        val input = s?.toString() ?: ""
                        if (item.note != input) {
                            item.note = input
                            onItemsChanged()
                        }
                    }
                    override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                    override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                }
                h.etNote.addTextChangedListener(noteWatcher)
                h.etNote.tag = noteWatcher

                h.btnSPlus.setOnClickListener { 
                    val newVal = (item.sets.toIntOrNull() ?: 0) + 1
                    item.sets = newVal.toString()
                    h.tvSets.setText(item.sets) 
                    onItemsChanged() 
                }
                h.btnSMinus.setOnClickListener { 
                    val current = item.sets.toIntOrNull() ?: 0
                    if(current > 1) { 
                        item.sets = (current - 1).toString()
                        h.tvSets.setText(item.sets) 
                        onItemsChanged() 
                    } 
                }
                h.btnRPlus.setOnClickListener { 
                    val newVal = (item.reps.toIntOrNull() ?: 0) + 1
                    item.reps = newVal.toString()
                    h.tvReps.setText(item.reps) 
                    onItemsChanged() 
                }
                h.btnRMinus.setOnClickListener { 
                    val current = item.reps.toIntOrNull() ?: 0
                    if(current > 1) { 
                        item.reps = (current - 1).toString()
                        h.tvReps.setText(item.reps) 
                        onItemsChanged() 
                    } 
                }
                h.btnWPlus.setOnClickListener { 
                    val newVal = (item.weight.toDoubleOrNull() ?: 0.0) + 2.5
                    item.weight = newVal.toString()
                    h.tvWeight.setText(item.weight) 
                    onItemsChanged() 
                }
                h.btnWMinus.setOnClickListener { 
                    val current = item.weight.toDoubleOrNull() ?: 0.0
                    if(current >= 2.5) { 
                        item.weight = (current - 2.5).toString()
                        h.tvWeight.setText(item.weight) 
                        onItemsChanged() 
                    } 
                }
            }
        }

        override fun getItemCount() = items.size

        private fun getColor(attrId: Int): Int {
            return resolveColorAttr(attrId)
        }

        private fun renderMachineSettings(h: ExerciseVH, item: EditableExercise) {
            val container = h.containerSettings ?: return
            container.removeAllViews()

            // Unified 6-pad system for "Gerät" exercises
            val isMachine = item.originalName.contains("Gerät", ignoreCase = true) || 
                           item.originalName.contains("Geräte", ignoreCase = true) ||
                           machineConfigs.containsKey(item.originalName)

            if (!isMachine) {
                val tv = TextView(this@TrainingsplaeneActivity)
                tv.text = "Keine Einstellungen für diese Übung verfügbar."
                tv.setTextColor(getColor(R.attr.text_secondary))
                container.addView(tv)
                return
            }

            val configLabels = listOf(
                getString(R.string.machine_setting_back_pad),
                getString(R.string.machine_setting_seat_pad),
                getString(R.string.machine_setting_chest_pad),
                getString(R.string.machine_setting_hip_pad),
                getString(R.string.machine_setting_shoulder_pad),
                getString(R.string.machine_setting_leg_pad)
            )

            // Bestehende Settings parsen
            val currentSettingsMap = item.machineSettings.split("|")
                .filter { it.contains(":") }
                .associate { 
                    val parts = it.split(":")
                    parts[0].trim() to parts[1].trim()
                }.toMutableMap()

            val placeholder = getString(R.string.machine_setting_not_available)
            configLabels.forEach { label ->
                val row = layoutInflater.inflate(R.layout.item_machine_setting_row, container, false)
                val tvLabel = row.findViewById<TextView>(R.id.tvSettingLabel)
                val etValue = row.findViewById<EditText>(R.id.etSettingValue)

                tvLabel.text = label
                val currentVal = currentSettingsMap[label] ?: ""
                etValue.setText(if (currentVal.isEmpty()) placeholder else currentVal)

                etValue.setOnFocusChangeListener { _, hasFocus ->
                    if (hasFocus) {
                        etValue.inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL or android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
                        etValue.filters = arrayOf(android.text.InputFilter.LengthFilter(3))
                        if (etValue.text.toString() == placeholder) {
                            etValue.setText("")
                        }
                    } else {
                        if (etValue.text.isEmpty()) {
                            etValue.inputType = android.text.InputType.TYPE_CLASS_TEXT
                            etValue.filters = arrayOf(android.text.InputFilter.LengthFilter(7))
                            etValue.setText(placeholder)
                        }
                    }
                }

                etValue.addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                    override fun afterTextChanged(s: Editable?) {
                        val input = s?.toString() ?: ""
                        val v = if (input == placeholder || input.isEmpty()) "" else input
                        if (currentSettingsMap[label] != v) {
                            currentSettingsMap[label] = v
                            updateSettingsString(item, currentSettingsMap)
                            onItemsChanged()
                        }
                    }
                })

                container.addView(row)
            }
        }

        private fun updateSettingsString(item: EditableExercise, map: Map<String, String>) {
            val filtered = map.filter { it.value.isNotBlank() }
            item.machineSettings = filtered.entries.joinToString("|") { "${it.key}:${it.value}" }
        }

        fun showSearchSheet(rvToScroll: RecyclerView? = null, onChanged: () -> Unit = {}) {
            val sheet = com.google.android.material.bottomsheet.BottomSheetDialog(this@TrainingsplaeneActivity, R.style.CustomBottomSheetDialogTheme)
            val v = layoutInflater.inflate(R.layout.layout_exercise_selection_full, null)
            val rv = v.findViewById<RecyclerView>(R.id.rvExerciseSelectionInSheet)
            val etSearch = v.findViewById<EditText>(R.id.etSearchExerciseInSheet)
            val btnClose = v.findViewById<ImageButton>(R.id.btnCloseSelection)

            rv.layoutManager = LinearLayoutManager(this@TrainingsplaeneActivity)
            
            val tempSelectedNames = items.map { it.originalName }.toMutableSet()
            var currentExercises = listOf<String>()
            
            val searchAdapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                inner class SearchVH(itemView: View) : RecyclerView.ViewHolder(itemView) {
                    val tvName = itemView.findViewById<TextView>(R.id.tvExerciseName)
                    val cb = itemView.findViewById<CheckBox>(R.id.cbExercise)
                }
                override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = SearchVH(LayoutInflater.from(parent.context).inflate(R.layout.item_exercise_selection, parent, false))
                override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                    val name = currentExercises[position]
                    val searchHolder = holder as SearchVH
                    val isIso = isIsolation(name)
                    val tag = if (isIso) getString(R.string.create_plan_exercise_tag_isolation) else getString(R.string.create_plan_exercise_tag_compound)
                    searchHolder.tvName.text = getString(R.string.create_plan_exercise_name_with_tag, name, tag)
                    searchHolder.cb.setOnCheckedChangeListener(null)
                    searchHolder.cb.isChecked = tempSelectedNames.contains(name)
                    searchHolder.itemView.setOnClickListener { searchHolder.cb.isChecked = !searchHolder.cb.isChecked }
                    searchHolder.cb.setOnCheckedChangeListener { _, isChecked ->
                        if (isChecked) {
                            if (!tempSelectedNames.contains(name)) {
                                tempSelectedNames.add(name)
                                items.add(EditableExercise(name, "3", "12", "0", "60"))
                                this@ExerciseSliderAdapter.notifyDataSetChanged()
                                onChanged()
                                rvToScroll?.smoothScrollToPosition(items.size - 1)
                            }
                        } else {
                            if (tempSelectedNames.contains(name)) {
                                tempSelectedNames.remove(name)
                                items.removeAll { it.originalName == name }
                                this@ExerciseSliderAdapter.notifyDataSetChanged()
                                onChanged()
                            }
                        }
                    }
                }
                override fun getItemCount() = currentExercises.size
            }
            rv.adapter = searchAdapter

            var searchJob: Job? = null
            fun loadExercises(query: String = "") {
                searchJob?.cancel()
                searchJob = lifecycleScope.launch {
                    if (query.isNotEmpty()) delay(300)
                    val exercises = if (query.isEmpty()) {
                        db.muscleDao().getExercisesForMuscles(activeMuscles).flatMap { it.split(",") }.map { it.trim() }.distinct()
                    } else {
                        db.muscleDao().searchMuscles(query).flatMap { it.exercises.split(",") }.map { it.trim() }.distinct()
                    }
                    currentExercises = exercises
                    searchAdapter.notifyDataSetChanged()
                }
            }

            etSearch.addTextChangedListener { loadExercises(it.toString()) }
            loadExercises()

            btnClose?.setOnClickListener { sheet.dismiss() }
            val btnDone = v.findViewById<Button>(R.id.btnDoneSelection)
            btnDone?.visibility = View.VISIBLE
            btnDone?.text = "Schließen" 
            btnDone?.setOnClickListener { sheet.dismiss() }

            sheet.setContentView(v)
            sheet.show()
        }

        fun getUpdatedJson() = serializeExercises(items)

        inner class ExerciseVH(v: View) : RecyclerView.ViewHolder(v) {
            val tvName = v.findViewById<TextView>(R.id.tvExName)
            val tvSets = v.findViewById<EditText>(R.id.tvSetsValue)
            val tvReps = v.findViewById<EditText>(R.id.tvRepsValue)
            val tvWeight = v.findViewById<EditText>(R.id.etWeightValue)
            val btnSPlus = v.findViewById<View>(R.id.btnSetsPlus)
            val btnSMinus = v.findViewById<View>(R.id.btnSetsMinus)
            val btnRPlus = v.findViewById<View>(R.id.btnRepsPlus)
            val btnRMinus = v.findViewById<View>(R.id.btnRepsMinus)
            val btnWPlus = v.findViewById<View>(R.id.btnWeightPlus)
            val btnWMinus = v.findViewById<View>(R.id.btnWeightMinus)

            val btnToggleValues = v.findViewById<View>(R.id.btnToggleValues)
            val btnToggleSettings = v.findViewById<View>(R.id.btnToggleSettings)
            val btnToggleNote = v.findViewById<View>(R.id.btnToggleNote)
            val layoutValues = v.findViewById<View>(R.id.layoutValues)
            val layoutSettings = v.findViewById<View>(R.id.layoutMachineSettings)
            val layoutNote = v.findViewById<View>(R.id.layoutExerciseNote)
            val etNote = v.findViewById<EditText>(R.id.etExerciseNote)
            val containerSettings = v.findViewById<LinearLayout>(R.id.containerSettings)
            val btnRemove = v.findViewById<View>(R.id.btnRemoveExercise)
        }
        inner class AddVH(v: View) : RecyclerView.ViewHolder(v) { val btnAdd = v.findViewById<View>(R.id.btnAddExerciseCircle) }
    }
}