package com.example.fitnesskindv6

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.gson.Gson
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class CreateTrainingPlanActivity : AppCompatActivity() {

    data class EditableExercise(
        val originalName: String,
        var sets: String,
        var reps: String,
        var weight: String,
        var time: String,
        val machineSettings: MutableMap<String, String> = mutableMapOf(),
        var note: String = "",
        var isShowingSettings: Boolean = false,
        var isShowingNote: Boolean = false,
        var category: String = "",
        var hasUserOverriddenValues: Boolean = false
    )

    private lateinit var db: AppDatabase
    private var currentStep = 1
    private val selectedMuscles = mutableListOf<String>()
    private val selectedExercises = mutableListOf<String>()
    private var selectedLocation = ""
    private val selectedWeekdays = mutableSetOf<Int>() // 0=Mon, 1=Tue, ..., 6=Sun

    private val exerciseStatsMap = mutableMapOf<String, EditableExercise>()
    private val muscleToExercisesMap = mutableMapOf<String, List<String>>()
    private var isStep3EditMode = false
    private var allExercisesFromDb: List<Exercise>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_create_training_plan)

        db = AppDatabase.getDatabase(this)
        initMachineConfigs()
        setupSteps()
        selectLocation("Gym")
        updateStepVisibility()

        findViewById<View>(R.id.btnCancelProcess).setOnClickListener {
            finish()
        }

        findViewById<View>(R.id.btnPrevStep).setOnClickListener {
            if (currentStep > 1) {
                currentStep--
                updateStepVisibility()
            }
        }

        findViewById<View>(R.id.btnNextStep).setOnClickListener {
            if (currentStep < 3) {
                currentStep++
                if (currentStep == 3) {
                    suggestPlanName()
                }
                updateStepVisibility()
            }
        }

        val showSelectMode: (View) -> Unit = {
            isStep3EditMode = false
            updateStepVisibility()
        }
        val showEditMode: (View) -> Unit = {
            isStep3EditMode = true
            updateStepVisibility()
        }
        findViewById<View?>(R.id.btnStep3Suggestions)?.setOnClickListener(showSelectMode)
        findViewById<View?>(R.id.btnStep3EditSelected)?.setOnClickListener(showEditMode)
        findViewById<View?>(R.id.btnTabModeSelectA)?.setOnClickListener(showSelectMode)
        findViewById<View?>(R.id.btnTabModeEditA)?.setOnClickListener(showEditMode)
        findViewById<View?>(R.id.btnTabModeSelectB)?.setOnClickListener(showSelectMode)
        findViewById<View?>(R.id.btnTabModeEditB)?.setOnClickListener(showEditMode)

        findViewById<Button>(R.id.btnAddCreatedPlan).setOnClickListener {
            saveTrainingPlan()
        }

        setupCounter(R.id.btnWarmPlus, R.id.btnWarmMinus, R.id.tvWarmValue, 5)
        setupCounter(R.id.btnCoolPlus, R.id.btnCoolMinus, R.id.tvCoolValue, 5)
        setupCounter(R.id.btnRestBasicPlus, R.id.btnRestBasicMinus, R.id.tvRestBasicValue, 120, 10)
        setupCounter(R.id.btnRestIsoPlus, R.id.btnRestIsoMinus, R.id.tvRestIsoValue, 60, 10)
        setupWeekdaySelection()
    }

    private fun setupWeekdaySelection() {
        val days = listOf(
            findViewById<TextView>(R.id.tvDayMon) to 0,
            findViewById<TextView>(R.id.tvDayTue) to 1,
            findViewById<TextView>(R.id.tvDayWed) to 2,
            findViewById<TextView>(R.id.tvDayThu) to 3,
            findViewById<TextView>(R.id.tvDayFri) to 4,
            findViewById<TextView>(R.id.tvDaySat) to 5,
            findViewById<TextView>(R.id.tvDaySun) to 6
        )

        for ((view, dayIndex) in days) {
            view.setOnClickListener {
                if (selectedWeekdays.contains(dayIndex)) {
                    selectedWeekdays.remove(dayIndex)
                    view.backgroundTintList = ColorStateList.valueOf(
                        ContextCompat.getColor(this, android.R.color.transparent)
                    )
                    view.setBackgroundResource(R.drawable.bg_selection_square)
                    view.backgroundTintList = ColorStateList.valueOf(
                        resources.getColor(R.color.button_grey, theme)
                    )
                } else {
                    selectedWeekdays.add(dayIndex)
                    view.backgroundTintList = ColorStateList.valueOf(
                        resources.getColor(R.color.active_green, theme)
                    )
                }
            }
            // Init colors
            view.backgroundTintList = ColorStateList.valueOf(
                resources.getColor(R.color.button_grey, theme)
            )
        }
    }

    private fun setupCounter(plusId: Int, minusId: Int, tvId: Int, initial: Int, step: Int = 1) {
        val tv = findViewById<TextView>(tvId)
        tv.text = initial.toString()
        findViewById<View>(plusId).setOnClickListener {
            val cur = tv.text.toString().toIntOrNull() ?: initial
            tv.text = (cur + step).toString()
            if (currentStep == 3) setupStep5Summary()
        }
        findViewById<View>(minusId).setOnClickListener {
            val cur = tv.text.toString().toIntOrNull() ?: initial
            if (cur >= step) {
                tv.text = (cur - step).toString()
                if (currentStep == 3) setupStep5Summary()
            }
        }
    }

    private fun initMachineConfigs() {
        // Unified configuration is handled in getMachineConfig
    }

    private fun getMachineConfig(exerciseName: String, category: String): Map<String, Any>? {
        if (!category.contains("Gerät", ignoreCase = true) && !category.contains("Geräte", ignoreCase = true)) return null

        return mapOf(
            getString(R.string.machine_setting_back_pad) to "",
            getString(R.string.machine_setting_seat_pad) to "",
            getString(R.string.machine_setting_chest_pad) to "",
            getString(R.string.machine_setting_hip_pad) to "",
            getString(R.string.machine_setting_shoulder_pad) to "",
            getString(R.string.machine_setting_leg_pad) to ""
        )
    }

    private fun suggestPlanName() {
        val etPlanName = findViewById<EditText>(R.id.etPlanName)
        val tvHint = findViewById<TextView>(R.id.tvPlanNameSuggestionHint)
        
        val currentName = etPlanName.text.toString()
        if (currentName.isEmpty()) {
            val musclePart = if (selectedMuscles.isNotEmpty()) {
                selectedMuscles.joinToString(" & ")
            } else {
                "Mein Trainingsplan"
            }
            
            val locLabel = when(selectedLocation) {
                "Gym" -> getString(R.string.create_plan_gym_label)
                "Outdoor" -> getString(R.string.create_plan_outdoor_label)
                "Home" -> getString(R.string.create_plan_home_label)
                else -> selectedLocation
            }
            
            val suggestion = if (locLabel.isNotEmpty()) "$musclePart ($locLabel)" else musclePart
            etPlanName.setText(suggestion)
            tvHint.visibility = View.VISIBLE
        }

        etPlanName.addTextChangedListener {
            tvHint.visibility = View.GONE
        }
    }

    private fun setupSteps() {
        // Step 1: Ort + Schnellvorlagen + Muskelgruppen (Live-Suche)
        findViewById<View>(R.id.cbGym).setOnClickListener { selectLocation("Gym") }
        findViewById<View>(R.id.cbOutdoor).setOnClickListener { selectLocation("Outdoor") }
        findViewById<View>(R.id.cbHome).setOnClickListener { selectLocation("Home") }

        val muscles = listOf("Brust", "Arme", "Beine", "Rücken", "Schultern", "Bauch")
        val rv = findViewById<RecyclerView>(R.id.rvMuscleGrid)
        rv.layoutManager = GridLayoutManager(this@CreateTrainingPlanActivity, 2)
        val muscleAdapter = MuscleSelectionAdapter(muscles)
        rv.adapter = muscleAdapter

        fun applyMusclePreset(presetMuscles: List<String>) {
            selectedMuscles.clear()
            selectedMuscles.addAll(presetMuscles)
            muscleAdapter.notifyDataSetChanged()
            Toast.makeText(this, "Auswahl: ${presetMuscles.joinToString(", ")}", Toast.LENGTH_SHORT).show()
        }
        findViewById<View?>(R.id.chipPresetGanzkoerper)?.setOnClickListener {
            applyMusclePreset(listOf("Brust", "Rücken", "Beine", "Schultern", "Arme", "Bauch"))
        }
        findViewById<View?>(R.id.chipPresetOberkoerper)?.setOnClickListener {
            applyMusclePreset(listOf("Brust", "Rücken", "Schultern", "Arme"))
        }
        findViewById<View?>(R.id.chipPresetUnterkoerper)?.setOnClickListener {
            applyMusclePreset(listOf("Beine", "Bauch"))
        }
        findViewById<View?>(R.id.chipPresetPush)?.setOnClickListener {
            applyMusclePreset(listOf("Brust", "Schultern", "Arme"))
        }
        findViewById<View?>(R.id.chipPresetPull)?.setOnClickListener {
            applyMusclePreset(listOf("Rücken", "Arme", "Bauch"))
        }

        val filterMuscles = {
            val query = findViewById<EditText>(R.id.etSearchMuscle).text.toString().trim()
            val filtered = if (query.isEmpty()) muscles else muscles.filter { it.contains(query, ignoreCase = true) }
            muscleAdapter.updateData(filtered)
            val tvNoResults = findViewById<TextView>(R.id.tvNoMuscleResults)
            if (filtered.isEmpty()) {
                tvNoResults.text = getString(R.string.create_plan_no_results, query)
                tvNoResults.visibility = View.VISIBLE
            } else {
                tvNoResults.visibility = View.GONE
            }
        }
        findViewById<View>(R.id.btnConfirmSearchMuscle).setOnClickListener { filterMuscles() }
        findViewById<EditText>(R.id.etSearchMuscle).addTextChangedListener { filterMuscles() }

        // Step 2: Übungen auswählen & anpassen (Live-Suche)
        findViewById<RecyclerView>(R.id.rvExerciseSelection).apply {
            layoutManager = LinearLayoutManager(this@CreateTrainingPlanActivity, LinearLayoutManager.VERTICAL, false)
            adapter = ExerciseSelectionAdapter(emptyList())
        }

        findViewById<View>(R.id.btnConfirmSearchEx).setOnClickListener { updateExerciseList() }
        findViewById<EditText>(R.id.etSearchExercise).addTextChangedListener {
            if (currentStep == 2 && !isStep3EditMode) updateExerciseList()
        }

        findViewById<RecyclerView>(R.id.rvStep3EditSlider).apply {
            layoutManager = LinearLayoutManager(this@CreateTrainingPlanActivity, LinearLayoutManager.HORIZONTAL, false)
            adapter = ExerciseSliderAdapter(mutableListOf())
        }

        // Step 3: Live-Zusammenfassung bei Änderung von Name oder Schwierigkeit aktualisieren
        findViewById<EditText>(R.id.etPlanName).addTextChangedListener {
            if (currentStep == 3) setupStep5Summary()
        }
        findViewById<ChipGroup?>(R.id.cgPlanCategories)?.setOnCheckedStateChangeListener { _, _ ->
            if (currentStep == 3) setupStep5Summary()
        }
    }

    inner class MuscleSelectionAdapter(private var muscles: List<String>) : RecyclerView.Adapter<MuscleSelectionAdapter.VH>() {
        fun updateData(newMuscles: List<String>) {
            muscles = newMuscles
            notifyDataSetChanged()
        }
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val card = v as androidx.cardview.widget.CardView
            val tvName = v.findViewById<TextView>(R.id.tvExerciseName)
            val cbSelect = v.findViewById<CheckBox>(R.id.cbExercise)
            val tag = v.findViewById<View>(R.id.tvExerciseTypeTag)
            val catTag = v.findViewById<View>(R.id.tvExerciseCategoryTag)
            val edge = v.findViewById<View>(R.id.viewRedEdge)
            val indicator = v.findViewById<View>(R.id.viewIndicator)
            val btnEdit = v.findViewById<View>(R.id.btnEditStats)
            val tvStats = v.findViewById<View>(R.id.tvExerciseStats)
        }
        override fun onCreateViewHolder(p: ViewGroup, t: Int): VH {
            val v = LayoutInflater.from(p.context).inflate(R.layout.item_exercise_selection, p, false)
            return VH(v)
        }
        override fun onBindViewHolder(h: VH, p: Int) {
            val muscle = muscles[p]
            h.tvName.text = muscle
            h.tag.visibility = View.GONE
            h.catTag.visibility = View.GONE
            h.edge.visibility = View.GONE
            h.indicator.visibility = View.GONE
            h.btnEdit.visibility = View.GONE
            h.tvStats.visibility = View.GONE

            val isSelected = selectedMuscles.contains(muscle)
            val typedValue = android.util.TypedValue()
            h.itemView.context.theme.resolveAttribute(R.attr.surface_bg, typedValue, true)
            val defaultColor = typedValue.data
            h.card.setCardBackgroundColor(defaultColor)

            h.cbSelect.setOnCheckedChangeListener(null)
            h.cbSelect.isChecked = isSelected

            val toggle = {
                if (selectedMuscles.contains(muscle)) {
                    selectedMuscles.remove(muscle)
                } else {
                    selectedMuscles.add(muscle)
                }
                notifyItemChanged(p)
            }
            h.cbSelect.setOnClickListener { toggle() }
            h.itemView.setOnClickListener { toggle() }
        }
        override fun getItemCount() = muscles.size
    }

    private fun selectLocation(loc: String) {
        selectedLocation = loc
        findViewById<CheckBox>(R.id.cbGym).isChecked = (loc == "Gym")
        findViewById<CheckBox>(R.id.cbOutdoor).isChecked = (loc == "Outdoor")
        findViewById<CheckBox>(R.id.cbHome).isChecked = (loc == "Home")
    }

    private fun updateStepVisibility() {
        findViewById<View>(R.id.layoutStep1).visibility = if (currentStep == 1) View.VISIBLE else View.GONE
        findViewById<View?>(R.id.layoutStep2)?.visibility = View.GONE

        val showStep2Selection = currentStep == 2 && !isStep3EditMode
        val showStep2Edit = currentStep == 2 && isStep3EditMode

        findViewById<View>(R.id.layoutStep3).visibility = if (showStep2Selection) View.VISIBLE else View.GONE
        findViewById<View>(R.id.layoutStep3EditSelected).visibility = if (showStep2Edit) View.VISIBLE else View.GONE

        findViewById<View>(R.id.layoutStep4).visibility = if (currentStep == 3) View.VISIBLE else View.GONE
        findViewById<View?>(R.id.layoutStep5)?.visibility = View.GONE

        findViewById<View>(R.id.btnPrevStep).visibility = if (currentStep > 1) View.VISIBLE else View.INVISIBLE
        findViewById<View>(R.id.btnNextStep).visibility = if (currentStep < 3) View.VISIBLE else View.GONE

        findViewById<View>(R.id.layoutStep3Extras).visibility = if (currentStep == 2) View.VISIBLE else View.GONE

        val stepSubtitle = when (currentStep) {
            1 -> "Schritt 1 / 3 · Ort & Muskeln"
            2 -> "Schritt 2 / 3 · Übungen"
            else -> "Schritt 3 / 3 · Details & Speichern"
        }
        findViewById<TextView>(R.id.tvStepTitle).text = stepSubtitle

        // Update Step 2 Mode Buttons color & labels
        val btnEdit = findViewById<ImageButton>(R.id.btnStep3EditSelected)
        val btnSugg = findViewById<ImageButton>(R.id.btnStep3Suggestions)
        val activeColor = ContextCompat.getColor(this, R.color.selected_red)
        val inactiveColor = ContextCompat.getColor(this, android.R.color.transparent)
        btnEdit.backgroundTintList = ColorStateList.valueOf(if (isStep3EditMode) activeColor else inactiveColor)
        btnSugg.backgroundTintList = ColorStateList.valueOf(if (!isStep3EditMode) activeColor else inactiveColor)

        val editLabel = "Anpassen (${selectedExercises.size})"
        findViewById<Button?>(R.id.btnTabModeEditA)?.text = editLabel
        findViewById<Button?>(R.id.btnTabModeEditB)?.text = editLabel

        if (showStep2Selection) {
            updateExerciseList()
        }
        if (showStep2Edit) {
            setupStep3()
        }
        if (currentStep == 3) {
            setupStep5Summary()
        }
    }

    private fun selectedDifficultyLabel(): String {
        return when (findViewById<ChipGroup?>(R.id.cgPlanCategories)?.checkedChipId) {
            R.id.chipCatFortgeschritten -> "Fortgeschritten"
            R.id.chipCatProfi -> "Profi"
            else -> "Anfänger"
        }
    }

    private fun setupStep5Summary() {
        val tvName = findViewById<TextView>(R.id.tvSummaryName)
        val tvMuscles = findViewById<TextView>(R.id.tvSummaryMuscles)
        val tvLocation = findViewById<TextView>(R.id.tvSummaryCategory)
        val tvWarmup = findViewById<TextView>(R.id.tvSummaryWarmup)
        val tvCooldown = findViewById<TextView>(R.id.tvSummaryCooldown)
        val tvValBanner = findViewById<TextView?>(R.id.tvValidationBanner)

        val currentName = findViewById<EditText>(R.id.etPlanName).text.toString().trim()
        tvName.text = currentName.ifEmpty { "Mein Trainingsplan" }
        tvMuscles.text = getString(R.string.create_plan_summary_muscles_label, selectedMuscles.joinToString(", ").ifEmpty { "Alle / Individuell" })
        tvLocation.text = "${getString(R.string.create_plan_summary_location, selectedLocation.ifEmpty { "Gym" })} · ${selectedDifficultyLabel()}"

        val warmupVal = findViewById<TextView>(R.id.tvWarmValue).text.toString().toIntOrNull() ?: 5
        val coolVal = findViewById<TextView>(R.id.tvCoolValue).text.toString().toIntOrNull() ?: 5
        tvWarmup.text = getString(R.string.create_plan_summary_warmup, warmupVal)
        tvCooldown.text = getString(R.string.create_plan_summary_cooldown, coolVal)

        if (tvValBanner != null) {
            val hints = TrainingPlanValidator.validate(selectedExercises, selectedLocation, selectedDifficultyLabel())
            if (hints.isNotEmpty()) {
                tvValBanner.text = hints.joinToString("\n") { "${it.title}: ${it.message}" }
                tvValBanner.visibility = View.VISIBLE
            } else {
                tvValBanner.visibility = View.GONE
            }
        }

        val rv = findViewById<RecyclerView>(R.id.rvPlanSummaryExercises)
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            inner class VH(v: View) : RecyclerView.ViewHolder(v) {
                val tv = v as TextView
            }
            override fun onCreateViewHolder(p: ViewGroup, t: Int) = VH(TextView(p.context).apply {
                setPadding(12, 6, 12, 6)
                setTextColor(ThemeHelper.getColorFromAttr(this@CreateTrainingPlanActivity, R.attr.text_primary))
                textSize = 14f
            })
            override fun onBindViewHolder(h: RecyclerView.ViewHolder, p: Int) {
                val name = selectedExercises[p]
                val stat = exerciseStatsMap[name]
                val detail = if (stat != null && stat.hasUserOverriddenValues) {
                    "${stat.sets} x ${stat.reps} - ${stat.weight}kg"
                } else if (stat != null) {
                    getString(R.string.create_plan_value_placeholder)
                } else ""
                (h as VH).tv.text = if (detail.isNotEmpty()) "• $name ($detail)" else "• $name"
            }
            override fun getItemCount() = selectedExercises.size
        }
    }

    private fun updateExerciseList() {
        lifecycleScope.launch {
            val allEx = allExercisesFromDb ?: db.getExerciseDaoWorkaround().also { allExercisesFromDb = it }
            val query = findViewById<EditText>(R.id.etSearchExercise).text.toString().trim()
            
            var filtered = if (selectedMuscles.isEmpty()) {
                allEx
            } else {
                allEx.filter { ex ->
                    selectedMuscles.any { m -> ex.muskelgruppe.contains(m, ignoreCase = true) }
                }
            }
            
            if (query.isNotEmpty()) {
                filtered = filtered.filter { it.name.contains(query, ignoreCase = true) }
            }

            // Distinct and Sort: Geräte first, then Frei, then alphabet
            val result = filtered.distinctBy { it.name }.sortedWith(
                compareBy<Exercise> { 
                    when {
                        it.category.contains("Gerät", ignoreCase = true) -> 0
                        it.category.contains("Frei", ignoreCase = true) -> 1
                        else -> 2
                    }
                }.thenBy { it.name }
            )
            
            val rv = findViewById<RecyclerView>(R.id.rvExerciseSelection)
            (rv.adapter as? ExerciseSelectionAdapter)?.updateData(result)

            val tvNoResults = findViewById<TextView>(R.id.tvNoExerciseResults)
            if (result.isEmpty() && query.isNotEmpty()) {
                tvNoResults.text = getString(R.string.create_plan_no_results, query)
                tvNoResults.visibility = View.VISIBLE
            } else {
                tvNoResults.visibility = View.GONE
            }
        }
    }

    private fun setupStep3() {
        val allEx = allExercisesFromDb ?: emptyList()
        val editableExercises = selectedExercises.map { name ->
            val foundEx = allEx.find { it.name == name }
            exerciseStatsMap.getOrPut(name) {
                EditableExercise(
                    originalName = name,
                    sets = "3",
                    reps = "12",
                    weight = "60.0",
                    time = "0",
                    category = foundEx?.category ?: ""
                )
            }.apply {
                // Update category if it was missing
                if (this.category.isEmpty() && foundEx != null) {
                    this.category = foundEx.category
                }
            }
        }.toMutableList()

        val rvSlider = findViewById<RecyclerView>(R.id.rvStep3EditSlider)
        (rvSlider?.adapter as? ExerciseSliderAdapter)?.updateData(editableExercises)
        
        val countText = "${editableExercises.size} Übungen"
        findViewById<TextView>(R.id.tvExerciseCountSelection)?.text = countText
        findViewById<TextView>(R.id.tvExerciseCountEdit)?.text = countText
    }

    private fun updateExerciseStat(item: EditableExercise) {
        exerciseStatsMap[item.originalName] = item
    }

    private fun isIsolation(name: String) = MachineSettingsCatalog.isIsolationExercise(name)

    private fun saveTrainingPlan() {
        val planName = findViewById<EditText>(R.id.etPlanName).text.toString()
        if (planName.isEmpty()) {
            Toast.makeText(this, "Bitte einen Namen eingeben", Toast.LENGTH_SHORT).show()
            return
        }

        if (selectedExercises.isEmpty()) {
            Toast.makeText(this, "Bitte Übungen auswählen", Toast.LENGTH_SHORT).show()
            return
        }

        val validationHints = TrainingPlanValidator.validate(selectedExercises, selectedLocation, "")
        validationHints.firstOrNull { it.severity >= 1 }?.let { hint ->
            Toast.makeText(this, "${hint.title}: ${hint.message}", Toast.LENGTH_LONG).show()
        }

        lifecycleScope.launch {
            val warmup = findViewById<TextView>(R.id.tvWarmValue).text.toString().toIntOrNull() ?: 5
            val cooldown = findViewById<TextView>(R.id.tvCoolValue).text.toString().toIntOrNull() ?: 5
            val restBasic = findViewById<TextView>(R.id.tvRestBasicValue).text.toString().toIntOrNull() ?: 120
            val restIso = findViewById<TextView>(R.id.tvRestIsoValue).text.toString().toIntOrNull() ?: 60
            val autoAdvance = findViewById<CheckBox>(R.id.cbAutoAdvance).isChecked

            // Fetch user metadata for "Deine TP" visibility and creator info
            val sharedPref = getSharedPreferences("user_data", android.content.Context.MODE_PRIVATE)
            val uid = sharedPref.getString("uid", "") ?: ""
            val creator = sharedPref.getString("display_name", "") ?: sharedPref.getString("save_username", "") ?: "User"
            val notAvailableLabel = getString(R.string.machine_setting_not_available)

            val domainItems = selectedExercises.map { name ->
                val stat = exerciseStatsMap[name] ?: EditableExercise(name, "3", "12", "60.0", "0")
                val cleanedSettings = linkedMapOf<String, String>()
                stat.machineSettings.forEach { (k, v) ->
                    if (v.isNotBlank() && v != notAvailableLabel) cleanedSettings[k] = v
                }
                PlanExerciseItem(
                    name = name,
                    sets = stat.sets,
                    reps = stat.reps,
                    weight = stat.weight,
                    time = stat.time,
                    machineSettings = cleanedSettings,
                    note = stat.note,
                    category = stat.category,
                    hasUserOverriddenValues = stat.hasUserOverriddenValues
                )
            }

            val newPlan = TrainingPlanBuilder.buildEntity(
                name = planName,
                category = "Benutzerdefiniert",
                exercises = domainItems,
                muscles = selectedMuscles,
                location = selectedLocation,
                creatorUid = uid,
                creatorName = creator,
                warmupMinutes = warmup,
                cooldownMinutes = cooldown,
                restBasicSeconds = restBasic,
                restIsoSeconds = restIso,
                autoAdvanceEnabled = autoAdvance,
                weekdays = selectedWeekdays,
                isCustom = true,
                isSubscribed = true
            )

            db.trainingPlanDao().insertPlan(newPlan)
            finish()
        }
    }

    inner class ExerciseSelectionAdapter(private var exercises: List<Exercise>) : RecyclerView.Adapter<ExerciseSelectionAdapter.VH>() {
        fun updateData(newExercises: List<Exercise>) {
            exercises = newExercises
            notifyDataSetChanged()
        }
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val card = v as androidx.cardview.widget.CardView
            val tvName = v.findViewById<TextView>(R.id.tvExerciseName)
            val cbSelect = v.findViewById<CheckBox>(R.id.cbExercise)
            val tag = v.findViewById<TextView>(R.id.tvExerciseTypeTag)
            val catTag = v.findViewById<TextView>(R.id.tvExerciseCategoryTag)
            val edge = v.findViewById<View>(R.id.viewRedEdge)
            val indicator = v.findViewById<View>(R.id.viewIndicator)
            val btnEdit = v.findViewById<View>(R.id.btnEditStats)
            val tvStats = v.findViewById<View>(R.id.tvExerciseStats)
        }
        override fun onCreateViewHolder(p: ViewGroup, t: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_exercise_selection, p, false))
        override fun onBindViewHolder(h: VH, p: Int) {
            val ex = exercises[p]
            h.tvName.text = ex.name
            
            val isIsolation = ex.name.contains("Isolation", true)
            h.tag.text = if (isIsolation) getString(R.string.create_plan_exercise_tag_isolation) else getString(R.string.create_plan_exercise_tag_compound)
            h.tag.visibility = View.VISIBLE
            
            h.catTag.text = ex.category
            h.catTag.visibility = View.VISIBLE

            h.edge.visibility = View.VISIBLE
            h.indicator.visibility = View.GONE
            h.btnEdit.visibility = View.GONE
            h.tvStats.visibility = View.GONE

            val isSelected = selectedExercises.contains(ex.name)
            val typedValue = android.util.TypedValue()
            h.itemView.context.theme.resolveAttribute(R.attr.surface_bg, typedValue, true)
            val defaultColor = typedValue.data
            h.card.setCardBackgroundColor(defaultColor)

            h.cbSelect.setOnCheckedChangeListener(null)
            h.cbSelect.isChecked = isSelected
            
            val toggle = {
                if (selectedExercises.contains(ex.name)) {
                    selectedExercises.remove(ex.name)
                } else {
                    selectedExercises.add(ex.name)
                }
                notifyItemChanged(p)
                val countText = "${selectedExercises.size} Übungen"
                findViewById<TextView>(R.id.tvExerciseCountSelection)?.text = countText
                findViewById<TextView>(R.id.tvExerciseCountEdit)?.text = countText
            }
            h.cbSelect.setOnClickListener { toggle() }
            h.itemView.setOnClickListener { toggle() }
        }
        override fun getItemCount() = exercises.size
    }

    inner class ExerciseSliderAdapter(private var items: MutableList<EditableExercise>) : RecyclerView.Adapter<ExerciseSliderAdapter.VH>() {
        fun updateData(newItems: MutableList<EditableExercise>) {
            items = newItems
            notifyDataSetChanged()
        }
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val tvName = v.findViewById<TextView>(R.id.tvExName)
            val btnRemove = v.findViewById<ImageButton>(R.id.btnRemoveExercise)
            val tvSets = v.findViewById<EditText>(R.id.tvSetsValue)
            val tvReps = v.findViewById<EditText>(R.id.tvRepsValue)
            val etWeight = v.findViewById<EditText>(R.id.etWeightValue)
            val btnSPlus = v.findViewById<View>(R.id.btnSetsPlus)
            val btnSMinus = v.findViewById<View>(R.id.btnSetsMinus)
            val btnRPlus = v.findViewById<View>(R.id.btnRepsPlus)
            val btnRMinus = v.findViewById<View>(R.id.btnRepsMinus)
            val btnWPlus = v.findViewById<View>(R.id.btnWeightPlus)
            val btnWMinus = v.findViewById<View>(R.id.btnWeightMinus)
            
            val layoutMachine = v.findViewById<View>(R.id.layoutMachineSettings)
            val containerSettings = v.findViewById<LinearLayout>(R.id.containerSettings)
            val btnToggleValues = v.findViewById<View>(R.id.btnToggleValues)
            val btnToggleSettings = v.findViewById<View>(R.id.btnToggleSettings)
            val btnToggleNote = v.findViewById<View>(R.id.btnToggleNote)
            val layoutValues = v.findViewById<View>(R.id.layoutValues)
            val layoutNote = v.findViewById<View>(R.id.layoutExerciseNote)
            val etNote = v.findViewById<EditText>(R.id.etExerciseNote)
        }

        override fun onCreateViewHolder(p: ViewGroup, t: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_exercise_slider, p, false))

        override fun onBindViewHolder(h: VH, p: Int) {
            val item = items[p]
            val typeTag = if (isIsolation(item.originalName)) getString(R.string.create_plan_exercise_tag_isolation) else getString(R.string.create_plan_exercise_tag_compound)
            h.tvName.text = getString(R.string.create_plan_exercise_name_with_tag, item.originalName, typeTag)

            h.btnRemove.setOnClickListener {
                val pos = h.adapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    val removedItem = items[pos]
                    selectedExercises.remove(removedItem.originalName)
                    exerciseStatsMap.remove(removedItem.originalName)
                    items.removeAt(pos)
                    notifyItemRemoved(pos)
                    notifyItemRangeChanged(pos, items.size)
                    findViewById<RecyclerView>(R.id.rvExerciseSelection)?.adapter?.notifyDataSetChanged()
                    
                    val countText = "${selectedExercises.size} Übungen"
                    findViewById<TextView>(R.id.tvExerciseCountSelection)?.text = countText
                    findViewById<TextView>(R.id.tvExerciseCountEdit)?.text = countText
                }
            }

            val placeholder = getString(R.string.create_plan_value_placeholder)
            val targetSets = if (item.hasUserOverriddenValues) item.sets else placeholder
            val targetReps = if (item.hasUserOverriddenValues) item.reps else placeholder
            val targetWeight = if (item.hasUserOverriddenValues) item.weight else placeholder

            if (!h.tvSets.hasFocus() && h.tvSets.text.toString() != targetSets) h.tvSets.setText(targetSets)
            if (!h.tvReps.hasFocus() && h.tvReps.text.toString() != targetReps) h.tvReps.setText(targetReps)
            if (!h.etWeight.hasFocus() && h.etWeight.text.toString() != targetWeight) h.etWeight.setText(targetWeight)

            fun setupNumericWatcher(et: EditText, type: Int) {
                val old = et.tag as? TextWatcher
                if (old != null) et.removeTextChangedListener(old)
                val watcher = object : TextWatcher {
                    override fun afterTextChanged(s: Editable?) {
                        val input = s?.toString() ?: ""
                        if (input.isNotEmpty() && input != placeholder) {
                            when(type) {
                                0 -> item.sets = input
                                1 -> item.reps = input
                                2 -> item.weight = input.replace(",", ".")
                            }
                            item.hasUserOverriddenValues = true
                            updateExerciseStat(item)
                        }
                    }
                    override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                    override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                }
                et.addTextChangedListener(watcher)
                et.tag = watcher
                et.setOnFocusChangeListener { _, hasFocus ->
                    if (hasFocus) {
                        et.filters = arrayOf(android.text.InputFilter.LengthFilter(if(type == 2) 5 else 3))
                        if (et.text.toString() == placeholder) et.setText("")
                    } else {
                        if (et.text.isEmpty()) et.setText(placeholder)
                    }
                }
            }

            setupNumericWatcher(h.tvSets, 0)
            setupNumericWatcher(h.tvReps, 1)
            setupNumericWatcher(h.etWeight, 2)

            h.etNote.filters = arrayOf(android.text.InputFilter.LengthFilter(50))
            if (!h.etNote.hasFocus() && h.etNote.text.toString() != item.note) {
                h.etNote.setText(item.note)
            }
            
            val oldWatcher = h.etNote.tag as? TextWatcher
            if (oldWatcher != null) h.etNote.removeTextChangedListener(oldWatcher)
            val noteWatcher = object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    val newNote = s?.toString() ?: ""
                    if (item.note != newNote) {
                        item.note = newNote
                        updateExerciseStat(item)
                    }
                }
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            }
            h.etNote.addTextChangedListener(noteWatcher)
            h.etNote.tag = noteWatcher

            val config = getMachineConfig(item.originalName, item.category)
            h.btnToggleSettings.visibility = if (config != null) View.VISIBLE else View.GONE

            fun updateMode(mode: Int) {
                item.isShowingSettings = (mode == 1)
                item.isShowingNote = (mode == 2)
                h.layoutValues.visibility = if (mode == 0) View.VISIBLE else View.GONE
                h.layoutMachine.visibility = if (mode == 1 && config != null) View.VISIBLE else View.GONE
                h.layoutNote.visibility = if (mode == 2) View.VISIBLE else View.GONE

                val activeColor = ContextCompat.getColor(h.itemView.context, R.color.selected_red)
                val inactiveColor = ContextCompat.getColor(h.itemView.context, R.color.button_grey)
                h.btnToggleValues.backgroundTintList = ColorStateList.valueOf(if (mode == 0) activeColor else inactiveColor)
                h.btnToggleSettings.backgroundTintList = ColorStateList.valueOf(if (mode == 1) activeColor else inactiveColor)
                h.btnToggleNote.backgroundTintList = ColorStateList.valueOf(if (mode == 2) activeColor else inactiveColor)
                
                if (mode == 1 && config != null) populateMachineSettings(h, item, config)
            }

            val initialMode = when {
                item.isShowingSettings && config != null -> 1
                item.isShowingNote -> 2
                else -> 0
            }
            updateMode(initialMode)

            h.btnToggleValues.setOnClickListener { updateMode(0) }
            h.btnToggleSettings.setOnClickListener { updateMode(1) }
            h.btnToggleNote.setOnClickListener { updateMode(2) }

            if (config != null) populateMachineSettings(h, item, config)

            h.btnSPlus.setOnClickListener {
                item.sets = ((item.sets.toIntOrNull() ?: 0) + 1).toString()
                item.hasUserOverriddenValues = true
                h.tvSets.setText(item.sets)
                updateExerciseStat(item)
            }
            h.btnSMinus.setOnClickListener {
                val current = item.sets.toIntOrNull() ?: 1
                if(current > 1) {
                    item.sets = (current - 1).toString()
                    item.hasUserOverriddenValues = true
                    h.tvSets.setText(item.sets)
                    updateExerciseStat(item)
                }
            }
            h.btnRPlus.setOnClickListener {
                item.reps = ((item.reps.toIntOrNull() ?: 0) + 1).toString()
                item.hasUserOverriddenValues = true
                h.tvReps.setText(item.reps)
                updateExerciseStat(item)
            }
            h.btnRMinus.setOnClickListener {
                val current = item.reps.toIntOrNull() ?: 1
                if(current > 1) {
                    item.reps = (current - 1).toString()
                    item.hasUserOverriddenValues = true
                    h.tvReps.setText(item.reps)
                    updateExerciseStat(item)
                }
            }
            h.btnWPlus.setOnClickListener {
                val w = (item.weight.replace(",", ".").toDoubleOrNull() ?: 0.0) + 2.5
                item.weight = w.toString()
                item.hasUserOverriddenValues = true
                h.etWeight.setText(item.weight)
                updateExerciseStat(item)
            }
            h.btnWMinus.setOnClickListener {
                val w = item.weight.replace(",", ".").toDoubleOrNull() ?: 0.0
                if(w >= 2.5) {
                    item.weight = (w - 2.5).toString()
                    item.hasUserOverriddenValues = true
                    h.etWeight.setText(item.weight)
                    updateExerciseStat(item)
                }
            }
        }

        private fun populateMachineSettings(h: VH, item: EditableExercise, config: Map<String, Any>) {
            while (h.containerSettings.childCount < config.size) {
                val settingView = LayoutInflater.from(h.itemView.context).inflate(R.layout.item_machine_setting_row, h.containerSettings, false)
                h.containerSettings.addView(settingView)
            }
            while (h.containerSettings.childCount > config.size) {
                h.containerSettings.removeViewAt(h.containerSettings.childCount - 1)
            }

            val placeholder = getString(R.string.machine_setting_not_available)
            config.entries.forEachIndexed { index, entry ->
                val settingName = entry.key
                val settingView = h.containerSettings.getChildAt(index)
                val tvLabel = settingView.findViewById<TextView>(R.id.tvSettingLabel)
                val etValue = settingView.findViewById<EditText>(R.id.etSettingValue)

                tvLabel.text = settingName
                val currentVal = item.machineSettings[settingName]
                val targetText = if (currentVal.isNullOrEmpty()) placeholder else if (currentVal == "0") "0" else currentVal

                val oldW = etValue.tag as? TextWatcher
                if (oldW != null) etValue.removeTextChangedListener(oldW)

                if (!etValue.hasFocus() && etValue.text.toString() != targetText) {
                    etValue.setText(targetText)
                }

                etValue.setOnFocusChangeListener { _, hasFocus ->
                    if (hasFocus) {
                        etValue.inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL or android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
                        etValue.filters = arrayOf(android.text.InputFilter.LengthFilter(3))
                        if (etValue.text.toString() == placeholder) etValue.setText("")
                    } else {
                        if (etValue.text.isEmpty()) {
                            etValue.inputType = android.text.InputType.TYPE_CLASS_TEXT
                            etValue.filters = arrayOf(android.text.InputFilter.LengthFilter(7))
                            etValue.setText(placeholder)
                        }
                    }
                }

                val watcher = object : TextWatcher {
                    override fun afterTextChanged(s: Editable?) {
                        val input = s?.toString() ?: ""
                        val mappedValue = if (input == placeholder || input.isEmpty()) "" else input
                        if (item.machineSettings[settingName] != mappedValue) {
                            item.machineSettings[settingName] = mappedValue
                            updateExerciseStat(item)
                        }
                    }
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                }
                etValue.addTextChangedListener(watcher)
                etValue.tag = watcher
            }
        }

        override fun getItemCount() = items.size
    }
}
