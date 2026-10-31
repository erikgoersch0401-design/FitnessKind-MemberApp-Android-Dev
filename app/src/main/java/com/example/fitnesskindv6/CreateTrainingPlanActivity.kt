package com.example.fitnesskindv6

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import kotlinx.coroutines.launch
import io.github.sceneview.SceneView
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.LightNode
import io.github.sceneview.gesture.NodeMotionEvent
import com.google.android.filament.EntityManager
import com.google.android.filament.LightManager
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.lookAt
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.core.content.ContextCompat

class CreateTrainingPlanActivity : AppCompatActivity() {

    data class EditableExercise(
        val originalName: String,
        var sets: String,
        var reps: String,
        var weight: String,
        var time: String,
        val machineSettings: MutableMap<String, String> = mutableMapOf(),
        var isShowingSettings: Boolean = false
    )

    private lateinit var db: AppDatabase
    private var currentStep = 1
    private val selectedMuscles = mutableListOf<String>()
    private val selectedExercises = mutableListOf<String>()
    private var selectedLocation = ""
    private val exerciseStatsMap = mutableMapOf<String, String>()
    private var warmupMinutes: Int = 5
    private var cooldownMinutes: Int = 5
    private var restBasicSeconds: Int = 120
    private var restIsoSeconds: Int = 60
    private var restSeconds: Int = 60
    private var isDialogShowing = false

    private lateinit var muscleGroups: Map<String, List<String>>

    private var categoryExercises: Map<String, List<String>> = emptyMap()

    private val adminMachineConfigs = mutableMapOf<String, Map<String, IntRange>>()

    private val editableExercises = mutableListOf<EditableExercise>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_create_training_plan)
        db = AppDatabase.getDatabase(this)

        muscleGroups = mapOf(
            getString(R.string.muscle_group_chest) to listOf(getString(R.string.muscle_chest_machines), getString(R.string.muscle_chest_free)),
            getString(R.string.muscle_group_back) to listOf(getString(R.string.muscle_back_machines), getString(R.string.muscle_back_free)),
            getString(R.string.muscle_group_arms) to listOf(getString(R.string.muscle_arms_machines), getString(R.string.muscle_arms_free), getString(R.string.muscle_bizeps), getString(R.string.muscle_trizeps)),
            getString(R.string.muscle_group_legs) to listOf(getString(R.string.muscle_legs_machines), getString(R.string.muscle_legs_free), getString(R.string.muscle_waden), getString(R.string.muscle_oberschenkel)),
            getString(R.string.muscle_group_shoulders) to listOf(getString(R.string.muscle_shoulders_machines), getString(R.string.muscle_shoulders_free)),
            getString(R.string.muscle_group_abs) to listOf(getString(R.string.muscle_abs_machines), getString(R.string.muscle_abs_free))
        )

        categoryExercises = mapOf(
            getString(R.string.muscle_group_chest) to listOf("Brustpresse", "Butterfly", "Dip/Chin"),
            getString(R.string.muscle_group_back) to listOf("Latzug", "Rudern (sitzend)", "Rückenstrecker"),
            getString(R.string.muscle_group_shoulders) to listOf("Schulterpresse", "Seitenheben", "Butterfly/Reverse"),
            getString(R.string.muscle_group_arms) to listOf("Bizepsmaschine", "Trizepsmaschine", "Trizepstrecker"),
            getString(R.string.muscle_group_legs) to listOf("Beinstrecker", "Beinbeuger (liegend)", "Adduktor", "Abduktor", "Wadenpresse"),
            getString(R.string.muscle_group_abs) to listOf("Bauchmuskelmaschine", "Bauchmuskelmaschine (B.-Presse)", "Rotary Torso"),
            getString(R.string.create_plan_cat_cable) to listOf("Latzug", "Trizeps drücken"),
            getString(R.string.create_plan_cat_cardio) to listOf("Laufband", "Crosstrainer", "Fahrradergometer"),
            getString(R.string.create_plan_cat_zirkel) to listOf("Beinpresse im Zirkel", "Brustpresse im Zirkel"),
            getString(R.string.create_plan_cat_free) to listOf("Bankdrücken", "Kniebeugen", "Klimmzüge")
        )

        loadAdminConfigs()
        setupMuscleLogic()
        setupLocationLogic()
        setupExerciseSearch()
        setupPlanWideControls()
        setupNavigation()
        updateStepVisibility()
    }

    private fun isIsolation(name: String): Boolean {
        val isoExercises = listOf(
            "Butterfly", "Beinstrecker", "Bizepsmaschine", "Beinbeuger", "Adduktor", 
            "Abduktor", "Trizepsmaschine", "Trizepsstrecker", "Seitehebemaschine", 
            "Seitenheben", "Butterfly/Reverse", "Bauchmuskelmaschine", "Rotary Torso", 
            "Wadenpresse", "Beinbeuger (liegend)", "Kabel", "Cable", "Bizeps-Curls", "Trizeps-Drücken"
        )
        return isoExercises.any { name.contains(it, ignoreCase = true) }
    }

    private fun isMachineExercise(name: String): Boolean {
        val machineKeywords = listOf(
            "maschine", "presse", "zug", "strecker", "beuger", "butterfly", 
            "torso", "crosstrainer", "laufband", "ergometer", "station", 
            "zirkel", "latzug", "ruder", "adduktor", "abduktor", "dip/chin"
        )
        val machineBrands = listOf("Matrix", "G3", "MX-")
        
        return machineKeywords.any { name.contains(it, ignoreCase = true) } ||
               machineBrands.any { name.contains(it, ignoreCase = true) }
    }

    private fun setupPlanWideControls() {
        val tvRestBasic = findViewById<TextView>(R.id.tvRestBasicValue)
        val tvRestIso = findViewById<TextView>(R.id.tvRestIsoValue)
        val tvWarm = findViewById<TextView>(R.id.tvWarmValue)
        val tvCool = findViewById<TextView>(R.id.tvCoolValue)

        tvRestBasic.text = restBasicSeconds.toString()
        tvRestIso.text = restIsoSeconds.toString()
        tvWarm.text = warmupMinutes.toString()
        tvCool.text = cooldownMinutes.toString()

        findViewById<View>(R.id.btnRestBasicPlus).setOnClickListener { restBasicSeconds += 5; tvRestBasic.text = restBasicSeconds.toString() }
        findViewById<View>(R.id.btnRestBasicMinus).setOnClickListener { if(restBasicSeconds > 5) restBasicSeconds -= 5; tvRestBasic.text = restBasicSeconds.toString() }
        findViewById<View>(R.id.btnRestIsoPlus).setOnClickListener { restIsoSeconds += 5; tvRestIso.text = restIsoSeconds.toString() }
        findViewById<View>(R.id.btnRestIsoMinus).setOnClickListener { if(restIsoSeconds > 5) restIsoSeconds -= 5; tvRestIso.text = restIsoSeconds.toString() }

        findViewById<View>(R.id.btnWarmPlus).setOnClickListener { warmupMinutes++; tvWarm.text = warmupMinutes.toString() }
        findViewById<View>(R.id.btnWarmMinus).setOnClickListener { if(warmupMinutes > 0) warmupMinutes--; tvWarm.text = warmupMinutes.toString() }
        findViewById<View>(R.id.btnCoolPlus).setOnClickListener { cooldownMinutes++; tvCool.text = cooldownMinutes.toString() }
        findViewById<View>(R.id.btnCoolMinus).setOnClickListener { if(cooldownMinutes > 0) cooldownMinutes--; tvCool.text = cooldownMinutes.toString() }
    }



    private fun loadAdminConfigs() {
        lifecycleScope.launch {
            try {
                val muscles = db.muscleDao().getAllMuscles()
                muscles.forEach { muscle ->
                    muscle.exerciseConfigsJson?.let { json ->
                        try {
                            val obj = org.json.JSONObject(json)
                            val configMap = mutableMapOf<String, IntRange>()
                            obj.keys().forEach { key ->
                                val rangeStr = obj.getString(key)
                                val parts = rangeStr.split("-")
                                if (parts.size == 2) {
                                    val min = parts[0].toInt()
                                    val max = parts[1].toInt()
                                    configMap[key] = min..max
                                }
                            }
                            adminMachineConfigs[muscle.name] = configMap
                        } catch (e: Exception) {
                            android.util.Log.e("CreatePlan", "Error parsing config for ${muscle.name}", e)
                        }
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("CreatePlan", "Error loading muscles", e)
            }
        }
    }

    private fun getMachineConfig(name: String): Map<String, Any>? {
        // Zuerst in Admin-Daten suchen
        adminMachineConfigs[name]?.let { return it }
        
        // Fallback auf die alten Hardcoded-Werte (für Kompatibilität während der Umstellung)
        val oldMap = mapOf(
            "Beinstrecker" to mapOf(getString(R.string.machine_setting_back_pad) to (1..8), getString(R.string.machine_setting_foot_pad) to (1..4)),
            "Latzug" to mapOf(getString(R.string.machine_setting_leg_pad) to (1..4)),
            "Rückenzug (Latzug)" to mapOf(getString(R.string.machine_setting_leg_pad) to (1..4)),
            "Beinbeuger, liegend" to mapOf(getString(R.string.machine_setting_foot_pad) to (1..5), getString(R.string.machine_setting_arm_pad) to (1..4), getString(R.string.machine_setting_hip_radius) to (1..5)),
            "Rückenstrecker" to mapOf(getString(R.string.machine_setting_leg_pad) to (1..8), getString(R.string.machine_setting_hip_radius) to (1..5), getString(R.string.machine_setting_shoulder_pad) to (1..5)),
            "Abduktionsmaschine" to mapOf(getString(R.string.machine_setting_foot_pad) to (1..6)),
            "Adduktionsmaschine" to mapOf(getString(R.string.machine_setting_foot_pad) to (1..6)),
            "Butterfly" to mapOf(getString(R.string.machine_setting_handles) to (1..6), getString(R.string.machine_setting_seat_pad) to (1..8)),
            "Rotatory Torso" to mapOf(getString(R.string.machine_setting_angle) to (0..70 step 10)),
            "Butterfly und Reverse" to mapOf(getString(R.string.machine_setting_seat_pad) to (1..7), getString(R.string.machine_setting_front) to (0..4), getString(R.string.machine_setting_back) to (0..4)),
            "Rudern, sitzend" to mapOf(getString(R.string.machine_setting_seat_pad) to (1..7), getString(R.string.machine_setting_chest_pad) to (1..8)),
            "Rudern sitzend" to mapOf(getString(R.string.machine_setting_seat_pad) to (1..7), getString(R.string.machine_setting_chest_pad) to (1..8)),
            "Brustpresse" to mapOf(getString(R.string.machine_setting_seat_pad) to (1..7)),
            "Bauchmuskelmaschine" to mapOf(getString(R.string.machine_setting_seat_pad) to (1..7), getString(R.string.machine_setting_chest_pad) to (-1..4)),
            "Bauchmuskelmaschine MX-S51" to mapOf(getString(R.string.machine_setting_seat_pad) to (1..7)),
            "Wadenpresse" to mapOf(getString(R.string.machine_setting_seat_pad) to (1..8)),
            "Trizepsstrecker" to mapOf(getString(R.string.machine_setting_seat_pad) to (1..8)),
            "Trizepsmaschine" to mapOf(getString(R.string.machine_setting_seat_pad) to (1..8)),
            "Bizepsmaschine" to mapOf(getString(R.string.machine_setting_seat_pad) to (1..8)),
            "Schulterdrücken" to mapOf(getString(R.string.machine_setting_seat_pad) to (1..7)),
            "Schulterpresse" to mapOf(getString(R.string.machine_setting_seat_pad) to (1..7)),
            "Seitehebemaschine" to mapOf(getString(R.string.machine_setting_seat_pad) to (1..8))
        )
        return oldMap[name]
    }

    private fun setupNavigation() {
        val btnNext = findViewById<ImageButton>(R.id.btnNextStep)
        btnNext.setOnClickListener {
            if (canGoNext()) {
                if (currentStep < 5) {
                    currentStep++
                    updateStepVisibility()
                    if (currentStep == 3) loadSuggestedExercises()
                }
            }
        }
        findViewById<ImageButton>(R.id.btnPrevStep).setOnClickListener {
            if (currentStep > 1) {
                currentStep--
                updateStepVisibility()
            } else {
                finish()
            }
        }
        findViewById<Button>(R.id.btnCancelProcess).setOnClickListener {
            showCancelConfirmation()
        }
        findViewById<Button>(R.id.btnAddCreatedPlan).setOnClickListener { savePlan() }
        
        findViewById<EditText>(R.id.etPlanName)?.addTextChangedListener {
            updateNextButtonState()
        }
        
        updateNextButtonState()
    }

    private fun updateNextButtonState() {
        val btnNext = findViewById<ImageButton>(R.id.btnNextStep) ?: return
        if (canGoNext()) {
            btnNext.isEnabled = true
            btnNext.alpha = 1.0f
        } else {
            btnNext.isEnabled = false
            btnNext.alpha = 0.5f
        }
    }

    private fun showCancelConfirmation() {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.create_plan_cancel_title))
            .setMessage(getString(R.string.create_plan_cancel_message))
            .setPositiveButton(getString(R.string.create_plan_cancel)) { _, _ -> finish() }
            .setNegativeButton(getString(R.string.create_plan_continue), null)
            .show()
    }

    private fun updateStepVisibility() {
        findViewById<TextView>(R.id.tvStepTitle).text = getString(R.string.create_plan_step_format, currentStep)
        
        findViewById<View>(R.id.layoutStep1).visibility = if (currentStep == 1) View.VISIBLE else View.GONE
        findViewById<View>(R.id.layoutStep2).visibility = if (currentStep == 2) View.VISIBLE else View.GONE
        findViewById<View>(R.id.layoutStep3).visibility = if (currentStep == 3) View.VISIBLE else View.GONE
        findViewById<View>(R.id.layoutStep4).visibility = if (currentStep == 4) View.VISIBLE else View.GONE
        findViewById<View>(R.id.layoutStep5).visibility = if (currentStep == 5) View.VISIBLE else View.GONE

        val isStep3 = currentStep == 3
        val isStep4 = currentStep == 4
        val isStep5 = currentStep == 5

        if (isStep4) {
            val etName = findViewById<EditText>(R.id.etPlanName)
            if (etName.text.isBlank() && selectedMuscles.isNotEmpty()) {
                val suggestion = selectedMuscles.joinToString(" & ") + " Plan"
                etName.setText(suggestion)
            }
        }

        if (isStep3) {
            syncEditableExercises()
        }

        val btnNext = findViewById<ImageButton>(R.id.btnNextStep)
        val btnSave = findViewById<Button>(R.id.btnAddCreatedPlan)
        val cbPublish = findViewById<CheckBox>(R.id.cbPublishPlan)

        if (isStep5) {
            btnNext.visibility = View.GONE
            btnSave.visibility = View.VISIBLE
            cbPublish.visibility = View.VISIBLE
            
            // Fill Summary
            findViewById<TextView>(R.id.tvSummaryName).text = findViewById<EditText>(R.id.etPlanName).text.toString()

            val cg = findViewById<ChipGroup>(R.id.cgPlanCategories)
            val selectedChipId = cg.checkedChipId
            val category = if (selectedChipId != View.NO_ID) {
                findViewById<Chip>(selectedChipId).text.toString()
            } else getString(R.string.create_plan_diff_beginner)
            
            findViewById<TextView>(R.id.tvSummaryCategory).text = getString(R.string.create_plan_summary_category, category)
            findViewById<TextView>(R.id.tvSummaryMuscles).text = getString(R.string.create_plan_summary_muscles, selectedMuscles.joinToString(", "))
            findViewById<TextView>(R.id.tvSummaryWarmup).text = getString(R.string.create_plan_summary_warmup, warmupMinutes)
            findViewById<TextView>(R.id.tvSummaryCooldown).text = getString(R.string.create_plan_summary_cooldown, cooldownMinutes)
            findViewById<TextView>(R.id.tvRestBasicValue).text = restBasicSeconds.toString()
            findViewById<TextView>(R.id.tvRestIsoValue).text = restIsoSeconds.toString()
            
            val rvSummary = findViewById<RecyclerView>(R.id.rvPlanSummaryExercises)
            rvSummary.layoutManager = LinearLayoutManager(this)
            rvSummary.adapter = SummaryAdapter(selectedExercises, true)
        } else {
            btnNext.visibility = View.VISIBLE
            btnSave.visibility = View.GONE
            cbPublish.visibility = View.GONE
        }
        
        updateNextButtonState()
    }

    private fun syncEditableExercises() {
        val currentNames = editableExercises.map { it.originalName }.toSet()
        
        // Add new ones that aren't in the list yet
        selectedExercises.forEach { name ->
            if (!currentNames.contains(name)) {
                val stats = exerciseStatsMap[name] ?: getString(R.string.create_plan_stats_default)
                val (sets, reps, weight) = parseStats(stats)
                val machineSettings = parseMachineSettings(stats)
                editableExercises.add(EditableExercise(name, sets, reps, weight, "0", machineSettings))
            }
        }
        
        // Remove those that are no longer selected
        editableExercises.removeAll { !selectedExercises.contains(it.originalName) }
    }

    private fun parseStats(stats: String): Triple<String, String, String> {
        val cleanStats = stats.replace(Regex("\\[.*?\\]"), "").trim()
        return try {
            val parts = cleanStats.split(" x ", " - ")
            val sets = parts.getOrNull(0)?.trim() ?: "3"
            val reps = parts.getOrNull(1)?.trim() ?: "12"
            val weight = parts.getOrNull(2)?.replace("kg", "")?.trim() ?: "0"
            Triple(sets, reps, weight)
        } catch (e: Exception) {
            Triple("3", "12", "0")
        }
    }

    private fun parseMachineSettings(stats: String): MutableMap<String, String> {
        val map = mutableMapOf<String, String>()
        val match = Regex("\\[(.*?)\\]").find(stats)
        match?.groupValues?.get(1)?.split("|")?.forEach {
            val pair = it.split(":")
            if (pair.size == 2) {
                map[pair[0]] = pair[1]
            }
        }
        return map
    }

    private fun updateExerciseStat(ex: EditableExercise) {
        val settingsStr = if (ex.machineSettings.isNotEmpty()) {
            val s = ex.machineSettings.entries.joinToString("|") { "${it.key}:${it.value}" }
            " [$s]"
        } else ""
        exerciseStatsMap[ex.originalName] = getString(R.string.create_plan_stats_format, ex.sets, ex.reps, ex.weight, settingsStr)
        // Update the summary list to reflect changes immediately
        findViewById<RecyclerView>(R.id.rvPlanSummaryExercises)?.adapter?.notifyDataSetChanged()
    }

    private fun loadSuggestedExercises() {
        // Only load if we are in Step 3
        if (currentStep < 3) return

        val suggested = mutableSetOf<String>()
        val isGym = selectedLocation.contains("Gym", ignoreCase = true)
        
        selectedMuscles.forEach { muscle: String ->
            muscleGroups.forEach { (cat, muscles) ->
                if (muscles.contains(muscle)) {
                    categoryExercises[cat]?.let { exList ->
                        val filtered = if (isGym) exList else exList.filter { !isMachineExercise(it) }
                        suggested.addAll(filtered)
                    }
                }
            }
        }
        
        lifecycleScope.launch {
            val dbSuggestions = db.muscleDao().getExercisesForMuscles(selectedMuscles)
            var dbList = dbSuggestions.flatMap { it.split(",") }.map { it.trim() }.filter { it.isNotEmpty() }
            
            if (!isGym) {
                dbList = dbList.filter { !isMachineExercise(it) }
            }
            
            // Sort: Machines first if Gym, then alphabetic
            val sortedList = if (isGym) {
                dbList.sortedWith(compareByDescending<String> { isMachineExercise(it) }.thenBy { it })
            } else {
                dbList.sorted()
            }
            
            suggested.addAll(sortedList)
            updateExerciseRecyclerView(suggested.toList().filter { it.isNotEmpty() })
        }
    }

    private fun updateExerciseRecyclerView(list: List<String>) {
        val rv = findViewById<RecyclerView>(R.id.rvExerciseSelection)
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = ExerciseAdapter(list)
    }

    private fun savePlan() {
        lifecycleScope.launch {
            val exStr = selectedExercises.joinToString(";") { exName: String ->
                val stats = exerciseStatsMap[exName] ?: "3 x 12 - 0kg"
                "$exName|$stats"
            }
            val cg = findViewById<ChipGroup>(R.id.cgPlanCategories)
            val selectedChipId = cg.checkedChipId
            val category = if (selectedChipId != View.NO_ID) {
                findViewById<Chip>(selectedChipId).text.toString()
            } else getString(R.string.create_plan_diff_beginner)

            val isPublic = findViewById<CheckBox>(R.id.cbPublishPlan).isChecked
            val sharedPref = getSharedPreferences("user_data", android.content.Context.MODE_PRIVATE)
            val currentUsername = sharedPref.getString("view_username", getString(R.string.join_gender_none)) ?: getString(R.string.join_gender_none)
            val currentUid = sharedPref.getString("uid", "") ?: ""

            val newPlan = TrainingPlanEntity(
                name = findViewById<EditText>(R.id.etPlanName).text.toString(),
                category = category,
                exercisesJson = exStr,
                musclesJson = selectedMuscles.joinToString(", "),
                warmupMinutes = warmupMinutes,
                cooldownMinutes = cooldownMinutes,
                restBasicSeconds = restBasicSeconds,
                restIsoSeconds = restIsoSeconds,
                restSeconds = restBasicSeconds,
                isSubscribed = !isPublic, // Veröffentlichte Pläne sind nicht automatisch abonniert
                isCustom = true,
                creatorUid = currentUid,
                creatorName = currentUsername,
                publishDate = if (isPublic) java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault()).format(java.util.Date()) else ""
            )
            db.trainingPlanDao().insertPlan(newPlan)
            finish()
        }
    }

    private fun canGoNext() = when(currentStep) {
        1 -> selectedLocation.isNotBlank()
        2 -> selectedMuscles.isNotEmpty()
        3 -> selectedExercises.isNotEmpty()
        4 -> findViewById<EditText>(R.id.etPlanName).text.isNotBlank()
        else -> true
    }

    private fun setupMuscleLogic() {
        val gridView = findViewById<RecyclerView>(R.id.rvMuscleGrid)
        val searchContainer = findViewById<View>(R.id.searchContainerMuscle)

        gridView.visibility = View.VISIBLE
        searchContainer.visibility = View.VISIBLE
        setupMuscleGrid()

        // Muscle Search
        val etSearchMuscle = findViewById<EditText>(R.id.etSearchMuscle)
        findViewById<ImageButton>(R.id.btnConfirmSearchMuscle).setOnClickListener {
            val query = etSearchMuscle.text.toString()
            if (query.isNotBlank()) {
                addMuscle(query)
                etSearchMuscle.text.clear()
            }
        }
        etSearchMuscle.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                findViewById<View>(R.id.btnConfirmSearchMuscle).performClick()
                true
            } else false
        }
    }

    private fun setupMuscleGrid() {
        val rv = findViewById<RecyclerView>(R.id.rvMuscleGrid)
        rv.layoutManager = androidx.recyclerview.widget.GridLayoutManager(this, 2)
        rv.adapter = MuscleGridAdapter(muscleGroups.keys.toList())
    }

    inner class MuscleGridAdapter(private val muscles: List<String>) : RecyclerView.Adapter<MuscleGridAdapter.VH>() {
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val cb = v.findViewById<CheckBox>(R.id.cbMuscle)
            val tv = v.findViewById<TextView>(R.id.tvMuscleName)
        }
        override fun onCreateViewHolder(p: ViewGroup, t: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_muscle_selection, p, false))
        override fun onBindViewHolder(h: VH, p: Int) {
            val muscleGroup = muscles[p]
            val subMuscles = muscleGroups[muscleGroup] ?: emptyList()
            h.tv.text = muscleGroup
            
            h.cb.setOnCheckedChangeListener(null)
            h.cb.isChecked = subMuscles.all { selectedMuscles.contains(it) } && subMuscles.isNotEmpty()
            
            h.cb.setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) {
                    addMuscles(subMuscles)
                } else {
                    subMuscles.forEach { selectedMuscles.remove(it) }
                    updateMuscleSelectionUI()
                    updateNextButtonState()
                }
            }
            
            h.itemView.setOnClickListener { h.cb.isChecked = !h.cb.isChecked }
        }
        override fun getItemCount() = muscles.size
    }

    private fun addMuscle(muscle: String) {
        if (!selectedMuscles.contains(muscle)) {
            selectedMuscles.add(muscle)
            updateMuscleSelectionUI()
            updateNextButtonState()
            // Grid Checkboxen aktualisieren, falls sichtbar
            findViewById<RecyclerView>(R.id.rvMuscleGrid).adapter?.notifyDataSetChanged()
        }
    }

    private fun addMuscles(muscles: List<String>) {
        var added = false
        muscles.forEach {
            if (!selectedMuscles.contains(it)) {
                selectedMuscles.add(it)
                added = true
            }
        }
        if (added) {
            updateMuscleSelectionUI()
            updateNextButtonState()
            // Grid Checkboxen aktualisieren, falls sichtbar
            findViewById<RecyclerView>(R.id.rvMuscleGrid).adapter?.notifyDataSetChanged()
        }
    }

    private fun updateMuscleSelectionUI() {
        // ChipGroup und Info-Texte wurden aus dem Layout entfernt,
        // daher hier keine UI-Updates mehr nötig.
    }

    private fun setupLocationLogic() {
        val cbGym = findViewById<CheckBox>(R.id.cbGym)
        val cbOutdoor = findViewById<CheckBox>(R.id.cbOutdoor)
        val cbHome = findViewById<CheckBox>(R.id.cbHome)

        findViewById<CheckBox>(R.id.cbGym).setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                findViewById<CheckBox>(R.id.cbOutdoor).isChecked = false
                findViewById<CheckBox>(R.id.cbHome).isChecked = false
                lifecycleScope.launch {
                    val favStudio = db.studioDao().getFavoriteStudio()
                    if (favStudio == null) {
                        Toast.makeText(this@CreateTrainingPlanActivity, "Kein Favoriten-Studio im Profil hinterlegt!", Toast.LENGTH_LONG).show()
                        findViewById<CheckBox>(R.id.cbGym).isChecked = false
                    } else {
                        selectedLocation = "Gym (${favStudio.name})"
                        Toast.makeText(this@CreateTrainingPlanActivity, "Studio: ${favStudio.name}", Toast.LENGTH_SHORT).show()
                    }
                    updateNextButtonState()
                }
            } else {
                updateLocationString(findViewById(R.id.cbGym), findViewById(R.id.cbOutdoor), findViewById(R.id.cbHome))
                updateNextButtonState()
            }
        }

        findViewById<CheckBox>(R.id.cbOutdoor).setOnCheckedChangeListener { _, isChecked -> 
            if (isChecked) findViewById<CheckBox>(R.id.cbGym).isChecked = false
            updateLocationString(findViewById(R.id.cbGym), findViewById(R.id.cbOutdoor), findViewById(R.id.cbHome)) 
            updateNextButtonState()
        }
        findViewById<CheckBox>(R.id.cbHome).setOnCheckedChangeListener { _, isChecked -> 
            if (isChecked) findViewById<CheckBox>(R.id.cbGym).isChecked = false
            updateLocationString(findViewById(R.id.cbGym), findViewById(R.id.cbOutdoor), findViewById(R.id.cbHome)) 
            updateNextButtonState()
        }
    }

    private fun updateLocationString(cbGym: CheckBox, cbOutdoor: CheckBox, cbHome: CheckBox) {
        val locs = mutableListOf<String>()
        if (cbGym.isChecked) {
            // Falls Gym gewählt ist, aber der Listener oben es nicht gesetzt hat (sollte nicht passieren)
            if (!selectedLocation.startsWith(getString(R.string.create_plan_gym_label))) locs.add(getString(R.string.create_plan_gym_label)) else locs.add(selectedLocation)
        }
        if (cbOutdoor.isChecked) locs.add(getString(R.string.create_plan_outdoor_label))
        if (cbHome.isChecked) locs.add(getString(R.string.create_plan_home_label))
        selectedLocation = locs.joinToString(", ")
    }

    private fun setupExerciseSearch() {
        val etSearchExercise = findViewById<EditText>(R.id.etSearchExercise)
        etSearchExercise.addTextChangedListener { s: Editable? ->
            lifecycleScope.launch {
                val isGym = selectedLocation.contains("Gym", ignoreCase = true)
                if (s.isNullOrBlank()) {
                    loadSuggestedExercises()
                } else {
                    val res = db.muscleDao().searchByExercise(s.toString())
                    val muscleRes = db.muscleDao().searchMuscles(s.toString())
                    var allExercises = (res + muscleRes).flatMap { it.exercises.split(",") }
                        .map { it.trim() }
                        .filter { it.contains(s.toString(), ignoreCase = true) || s.isBlank() }
                        .distinct()
                    
                    if (!isGym) {
                        allExercises = allExercises.filter { !isMachineExercise(it) }
                    }
                    
                    val sorted = if (isGym) {
                        allExercises.sortedWith(compareByDescending<String> { isMachineExercise(it) }.thenBy { it })
                    } else {
                        allExercises.sorted()
                    }
                    
                    updateExerciseRecyclerView(sorted)
                }
            }
        }

        findViewById<ImageButton>(R.id.btnConfirmSearchEx).setOnClickListener {
            val query = etSearchExercise.text.toString()
            if (query.isNotBlank()) {
                lifecycleScope.launch {
                    val isGym = selectedLocation.contains("Gym", ignoreCase = true)
                    val res = db.muscleDao().searchMuscles(query)
                    var exercises = res.flatMap { it.exercises.split(",") }.map { it.trim() }.distinct()
                    
                    if (!isGym) {
                        exercises = exercises.filter { !isMachineExercise(it) }
                    }

                    if (exercises.isNotEmpty()) {
                        val sorted = if (isGym) {
                            exercises.sortedWith(compareByDescending<String> { isMachineExercise(it) }.thenBy { it })
                        } else {
                            exercises.sorted()
                        }
                        updateExerciseRecyclerView(sorted)
                    } else {
                        if (isGym || !isMachineExercise(query)) {
                            updateExerciseRecyclerView(listOf(query))
                        } else {
                            Toast.makeText(this@CreateTrainingPlanActivity, getString(R.string.create_plan_error_no_free_exercises), Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
        etSearchExercise.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                findViewById<View>(R.id.btnConfirmSearchEx).performClick()
                true
            } else false
        }
    }

    inner class ExerciseAdapter(private val items: List<String>) : RecyclerView.Adapter<ExerciseAdapter.VH>() {
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val cb = v.findViewById<CheckBox>(R.id.cbExercise)
            val tvName = v.findViewById<TextView>(R.id.tvExerciseName)
            val btnEdit = v.findViewById<ImageButton>(R.id.btnEditStats)
            val viewIndicator = v.findViewById<View>(R.id.viewIndicator)
            val tvTypeTag = v.findViewById<TextView>(R.id.tvExerciseTypeTag)
            val viewRedEdge = v.findViewById<View>(R.id.viewRedEdge)
        }
        override fun onCreateViewHolder(p: ViewGroup, t: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_exercise_selection, p, false))

        override fun onBindViewHolder(h: VH, p: Int) {
            val item = items[p]
            h.tvName.text = item
            val isSelected = selectedExercises.contains(item)
            val isIso = isIsolation(item)

            // h.viewIndicator is already styled via XML ?attr/selected_red

            h.tvTypeTag.text = if (isIso) getString(R.string.create_plan_exercise_tag_isolation) else getString(R.string.create_plan_exercise_tag_compound)
            h.viewRedEdge.visibility = View.GONE

            h.cb.setOnCheckedChangeListener(null)
            h.cb.isChecked = isSelected

            h.cb.setOnCheckedChangeListener { _, isChecked: Boolean ->
                if (isChecked) {
                    if (!selectedExercises.contains(item)) {
                        selectedExercises.add(item)
                    }
                    if (exerciseStatsMap[item] == null) {
                        exerciseStatsMap[item] = "3 x 12 - 0kg"
                    }
                } else {
                    selectedExercises.remove(item)
                }
                updateStepVisibility()
                updateNextButtonState()
            }

            h.btnEdit.visibility = View.VISIBLE
            h.btnEdit.setOnClickListener {
                showSingleEditDialog(item)
            }

            h.itemView.setOnClickListener {
                h.cb.toggle()
            }
        }
        override fun getItemCount() = items.size
    }

    private fun showSingleEditDialog(item: String) {
        val dialog = com.google.android.material.bottomsheet.BottomSheetDialog(this, R.style.CustomBottomSheetDialogTheme)
        val view = layoutInflater.inflate(R.layout.bottom_sheet_edit_single_exercise, null)

        val current = exerciseStatsMap[item] ?: "3 x 12 - 0kg"
        
        // Parsing logic
        val settingsRegex = Regex("\\[(.*?)\\]")
        val match = settingsRegex.find(current)
        val settingsMap = mutableMapOf<String, String>()
        
        var cleanStat = current
        if (match != null) {
            match.groupValues[1].split("|").forEach { pairStr ->
                val pair = pairStr.split(":")
                if (pair.size == 2) settingsMap[pair[0]] = pair[1]
            }
            cleanStat = current.replace(settingsRegex, "").trim()
        }

        val parts = cleanStat.split(" - ")
        val repsWeightStr = parts.getOrNull(0) ?: "3 x 12"
        val weightStr = (parts.getOrNull(1) ?: "0kg").replace("kg", "").trim()
        val repsParts = repsWeightStr.split(" x ")
        
        val editable = EditableExercise(
            originalName = item,
            sets = repsParts.getOrNull(0)?.trim() ?: "3",
            reps = repsParts.getOrNull(1)?.trim() ?: "12",
            weight = weightStr,
            time = "0",
            machineSettings = settingsMap
        )

        val container = view.findViewById<FrameLayout>(R.id.containerSingleExercise)
        val sliderItemView = layoutInflater.inflate(R.layout.item_exercise_slider, container, false)
        
        // Bind data using the existing Slider logic but for a single item
        val vh = ExerciseSliderAdapter(mutableListOf()).VH(sliderItemView)
        
        // Toggle Logic
        val layoutValues = sliderItemView.findViewById<View>(R.id.layoutValues)
        val layoutMachine = sliderItemView.findViewById<View>(R.id.layoutMachineSettings)
        val btnToggleValues = sliderItemView.findViewById<Button>(R.id.btnToggleValues)
        val btnToggleSettings = sliderItemView.findViewById<Button>(R.id.btnToggleSettings)

        btnToggleValues.setOnClickListener {
            layoutValues.visibility = View.VISIBLE
            layoutMachine.visibility = View.GONE
            btnToggleValues.backgroundTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.selected_red))
            btnToggleSettings.backgroundTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.button_grey))
        }

        btnToggleSettings.setOnClickListener {
            layoutValues.visibility = View.GONE
            layoutMachine.visibility = View.VISIBLE
            btnToggleValues.backgroundTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.button_grey))
            btnToggleSettings.backgroundTintList = android.content.res.ColorStateList.valueOf(getColor(R.color.selected_red))
        }

        vh.tvName.text = editable.originalName
        vh.tvSets.text = editable.sets
        vh.tvReps.text = editable.reps
        vh.tvWeight.text = getString(R.string.create_plan_kg_format, editable.weight)

        // Machine Settings
        val config = getMachineConfig(editable.originalName)
        if (config != null) {
            vh.layoutMachine.visibility = View.VISIBLE
            vh.containerSettings.removeAllViews()
            config.forEach { (settingName, range) ->
                val settingView = layoutInflater.inflate(R.layout.item_machine_setting_row, vh.containerSettings, false)
                val tvValue = settingView.findViewById<TextView>(R.id.tvSettingValue)
                settingView.findViewById<TextView>(R.id.tvSettingLabel).text = settingName
                
                if (!editable.machineSettings.containsKey(settingName)) {
                    editable.machineSettings[settingName] = if (settingName == getString(R.string.machine_setting_angle)) "0°" else {
                        (range as? IntRange)?.first?.toString() ?: "1"
                    }
                }
                tvValue.text = editable.machineSettings[settingName]

                settingView.findViewById<View>(R.id.btnSettingPlus).setOnClickListener {
                    if (settingName == getString(R.string.machine_setting_angle)) {
                        val curr = tvValue.text.toString().replace("°", "").toIntOrNull() ?: 0
                        val max = (range as? IntRange)?.last ?: 70
                        if (curr < max) {
                            val next = "${curr + 10}°"
                            tvValue.text = next
                            editable.machineSettings[settingName] = next
                        }
                    } else {
                        val curr = tvValue.text.toString().toIntOrNull() ?: 1
                        val max = (range as? IntRange)?.last ?: 8
                        if (curr < max) {
                            val next = (curr + 1).toString()
                            tvValue.text = next
                            editable.machineSettings[settingName] = next
                        }
                    }
                }
                settingView.findViewById<View>(R.id.btnSettingMinus).setOnClickListener {
                    if (settingName == getString(R.string.machine_setting_angle)) {
                        val curr = tvValue.text.toString().replace("°", "").toIntOrNull() ?: 0
                        val min = (range as? IntRange)?.first ?: 0
                        if (curr > min) {
                            val next = "${curr - 10}°"
                            tvValue.text = next
                            editable.machineSettings[settingName] = next
                        }
                    } else {
                        val curr = tvValue.text.toString().toIntOrNull() ?: 1
                        val min = (range as? IntRange)?.first ?: 1
                        if (curr > min) {
                            val next = (curr - 1).toString()
                            tvValue.text = next
                            editable.machineSettings[settingName] = next
                        }
                    }
                }
                vh.containerSettings.addView(settingView)
            }
        } else {
            vh.layoutMachine.visibility = View.GONE
        }

        // Logic for +/- Buttons
        vh.btnSPlus.setOnClickListener { editable.sets = ((editable.sets.toIntOrNull() ?: 0) + 1).toString(); vh.tvSets.text = editable.sets }
        vh.btnSMinus.setOnClickListener { val c = editable.sets.toIntOrNull() ?: 1; if(c > 1) { editable.sets = (c-1).toString(); vh.tvSets.text = editable.sets } }
        vh.btnRPlus.setOnClickListener { editable.reps = ((editable.reps.toIntOrNull() ?: 0) + 1).toString(); vh.tvReps.text = editable.reps }
        vh.btnRMinus.setOnClickListener { val c = editable.reps.toIntOrNull() ?: 1; if(c > 1) { editable.reps = (c-1).toString(); vh.tvReps.text = editable.reps } }
        vh.btnWPlus.setOnClickListener { val w = (editable.weight.replace(",", ".").toDoubleOrNull() ?: 0.0) + 2.5; editable.weight = w.toString(); vh.tvWeight.text = getString(R.string.create_plan_kg_format, editable.weight) }
        vh.btnWMinus.setOnClickListener { val w = editable.weight.replace(",", ".").toDoubleOrNull() ?: 0.0; if(w >= 2.5) { editable.weight = (w - 2.5).toString(); vh.tvWeight.text = getString(R.string.create_plan_kg_format, editable.weight) } }

        container.addView(sliderItemView)

        view.findViewById<Button>(R.id.btnSaveSingleEdit).setOnClickListener {
            val settingsStr = if (editable.machineSettings.isNotEmpty()) {
                " [" + editable.machineSettings.map { "${it.key}:${it.value}" }.joinToString("|") + "]"
            } else ""
            exerciseStatsMap[item] = "${editable.sets} x ${editable.reps} - ${editable.weight}kg$settingsStr"
            
            findViewById<RecyclerView>(R.id.rvExerciseSelection)?.adapter?.notifyDataSetChanged()
            findViewById<RecyclerView>(R.id.rvPlanSummaryExercises)?.adapter?.notifyDataSetChanged()
            updateStepVisibility()

            dialog.dismiss()
        }

        view.findViewById<Button>(R.id.btnCloseSingleSheet).setOnClickListener { dialog.dismiss() }
        dialog.setContentView(view)
        dialog.show()
    }

    inner class SummaryAdapter(private val items: List<String>, private val isEditable: Boolean) : RecyclerView.Adapter<SummaryAdapter.VH>() {
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val tvName = v.findViewById<TextView>(R.id.tvExerciseName)
            val btnEdit = v.findViewById<ImageButton>(R.id.btnEditStats)
        }
        override fun onCreateViewHolder(p: ViewGroup, t: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_exercise_summary, p, false))
        override fun onBindViewHolder(h: VH, p: Int) {
            val item = items[p]
            val stats = exerciseStatsMap[item] ?: ""
            val typeTag = if (isIsolation(item)) getString(R.string.create_plan_exercise_tag_isolation) else getString(R.string.create_plan_exercise_tag_compound)
            
            // Format: "Bankdrücken (G) (3 x 12 - 60kg)"
            val displayText = if (stats.isNotEmpty()) {
                val cleanStats = stats.replace(Regex("\\[.*?\\]"), "").trim()
                getString(R.string.create_plan_exercise_summary_with_stats, item, typeTag, cleanStats)
            } else {
                getString(R.string.create_plan_exercise_name_with_tag, item, typeTag)
            }
            
            h.tvName.text = displayText
            
            if (isEditable) {
                h.btnEdit.visibility = View.VISIBLE
                h.btnEdit.setOnClickListener {
                    showSingleEditDialog(item)
                }
                h.itemView.setOnClickListener {
                    showSingleEditDialog(item)
                }
            } else {
                h.btnEdit.visibility = View.GONE
            }
        }
        override fun getItemCount() = items.size
    }

    // --- GEFIXTER SLIDER ADAPTER (Absturzsicher beim Speichern/Verändern von Werten) ---
    inner class ExerciseSliderAdapter(private val items: MutableList<EditableExercise>) : RecyclerView.Adapter<ExerciseSliderAdapter.VH>() {
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val tvName = v.findViewById<TextView>(R.id.tvExName)
            val btnRemove = v.findViewById<ImageButton>(R.id.btnRemoveExercise)
            val tvSets = v.findViewById<TextView>(R.id.tvSetsValue)
            val tvReps = v.findViewById<TextView>(R.id.tvRepsValue)
            val tvWeight = v.findViewById<TextView>(R.id.tvWeightValue)
            val btnSPlus = v.findViewById<View>(R.id.btnSetsPlus)
            val btnSMinus = v.findViewById<View>(R.id.btnSetsMinus)
            val btnRPlus = v.findViewById<View>(R.id.btnRepsPlus)
            val btnRMinus = v.findViewById<View>(R.id.btnRepsMinus)
            val btnWPlus = v.findViewById<View>(R.id.btnWeightPlus)
            val btnWMinus = v.findViewById<View>(R.id.btnWeightMinus)
            
            val layoutMachine = v.findViewById<LinearLayout>(R.id.layoutMachineSettings)
            val containerSettings = v.findViewById<LinearLayout>(R.id.containerSettings)
            val btnToggleValues = v.findViewById<Button>(R.id.btnToggleValues)
            val btnToggleSettings = v.findViewById<Button>(R.id.btnToggleSettings)
            val layoutValues = v.findViewById<View>(R.id.layoutValues)
        }
        override fun onCreateViewHolder(p: ViewGroup, t: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_exercise_slider, p, false))
        override fun onBindViewHolder(h: VH, p: Int) {
            val item = items[p]
            val typeTag = if (isIsolation(item.originalName)) getString(R.string.create_plan_exercise_tag_isolation) else getString(R.string.create_plan_exercise_tag_compound)
            h.tvName.text = getString(R.string.create_plan_exercise_name_with_tag, item.originalName, typeTag)

            h.btnRemove.setOnClickListener {
                selectedExercises.remove(item.originalName)
                exerciseStatsMap.remove(item.originalName)
                items.removeAt(p)
                notifyItemRemoved(p)
                notifyItemRangeChanged(p, items.size)
                
                // Sync UI for Search View (Step 3)
                findViewById<RecyclerView>(R.id.rvExerciseSelection)?.adapter?.notifyDataSetChanged()
                updateStepVisibility()
            }

            h.tvSets.text = item.sets
            h.tvReps.text = item.reps
            h.tvWeight.text = getString(R.string.create_plan_kg_format, item.weight)

            // Restore Toggle State
            if (item.isShowingSettings) {
                h.layoutValues.visibility = View.GONE
                h.layoutMachine.visibility = View.VISIBLE
                h.btnToggleValues.backgroundTintList = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(h.itemView.context, R.color.button_grey))
                h.btnToggleSettings.backgroundTintList = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(h.itemView.context, R.color.selected_red))
            } else {
                h.layoutValues.visibility = View.VISIBLE
                h.layoutMachine.visibility = View.GONE
                h.btnToggleValues.backgroundTintList = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(h.itemView.context, R.color.selected_red))
                h.btnToggleSettings.backgroundTintList = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(h.itemView.context, R.color.button_grey))
            }

            // Toggle Logic
            h.btnToggleValues.setOnClickListener {
                item.isShowingSettings = false
                h.layoutValues.visibility = View.VISIBLE
                h.layoutMachine.visibility = View.GONE
                h.btnToggleValues.backgroundTintList = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(h.itemView.context, R.color.selected_red))
                h.btnToggleSettings.backgroundTintList = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(h.itemView.context, R.color.button_grey))
            }
            h.btnToggleSettings.setOnClickListener {
                item.isShowingSettings = true
                h.layoutValues.visibility = View.GONE
                h.layoutMachine.visibility = View.VISIBLE
                h.btnToggleValues.backgroundTintList = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(h.itemView.context, R.color.button_grey))
                h.btnToggleSettings.backgroundTintList = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(h.itemView.context, R.color.selected_red))
            }

            // Maschineneinstellungen logik
            val config = getMachineConfig(item.originalName)
            if (config != null) {
                // Standardmäßig das Layout beibehalten, wie es der Toggle gesetzt hat
                h.containerSettings.removeAllViews()
                
                config.forEach { (settingName, range) ->
                    val settingView = LayoutInflater.from(h.itemView.context).inflate(R.layout.item_machine_setting_row, h.containerSettings, false)
                    val tvLabel = settingView.findViewById<TextView>(R.id.tvSettingLabel)
                    val tvValue = settingView.findViewById<TextView>(R.id.tvSettingValue)
                    val btnPlus = settingView.findViewById<View>(R.id.btnSettingPlus)
                    val btnMinus = settingView.findViewById<View>(R.id.btnSettingMinus)

                    tvLabel.text = settingName
                    
                    // Initialwert setzen falls noch nicht vorhanden
                    if (!item.machineSettings.containsKey(settingName)) {
                        item.machineSettings[settingName] = if (settingName == getString(R.string.machine_setting_angle)) "0°" else "1"
                    }
                    
                    tvValue.text = item.machineSettings[settingName]

                    btnPlus.setOnClickListener {
                        val currentStr = item.machineSettings[settingName] ?: "1"
                        if (settingName == getString(R.string.machine_setting_angle)) {
                            val current = currentStr.replace("°", "").toIntOrNull() ?: 0
                            if (current < 70) {
                                val next = current + 10
                                item.machineSettings[settingName] = "${next}°"
                                tvValue.text = item.machineSettings[settingName]
                            }
                        } else {
                            val current = currentStr.toIntOrNull() ?: 1
                            val max = (range as? IntRange)?.last ?: 8
                            if (current < max) {
                                item.machineSettings[settingName] = (current + 1).toString()
                                tvValue.text = item.machineSettings[settingName]
                            }
                        }
                        updateExerciseStat(item)
                    }

                    btnMinus.setOnClickListener {
                        val currentStr = item.machineSettings[settingName] ?: "1"
                        if (settingName == getString(R.string.machine_setting_angle)) {
                            val current = currentStr.replace("°", "").toIntOrNull() ?: 0
                            if (current > 0) {
                                val next = current - 10
                                item.machineSettings[settingName] = "${next}°"
                                tvValue.text = item.machineSettings[settingName]
                            }
                        } else {
                            val current = currentStr.toIntOrNull() ?: 1
                            val min = (range as? IntRange)?.first ?: 1
                            if (current > min) {
                                item.machineSettings[settingName] = (current - 1).toString()
                                tvValue.text = item.machineSettings[settingName]
                            }
                        }
                        updateExerciseStat(item)
                    }

                    h.containerSettings.addView(settingView)
                }
            } else {
                h.layoutMachine.visibility = View.GONE
            }

            // Direkte TextView updates & Sync mit Map
            h.btnSPlus.setOnClickListener {
                item.sets = ((item.sets.toIntOrNull() ?: 0) + 1).toString()
                h.tvSets.text = item.sets
                updateExerciseStat(item)
            }
            h.btnSMinus.setOnClickListener {
                val current = item.sets.toIntOrNull() ?: 1
                if(current > 1) {
                    item.sets = (current - 1).toString()
                    h.tvSets.text = item.sets
                    updateExerciseStat(item)
                }
            }
            h.btnRPlus.setOnClickListener {
                item.reps = ((item.reps.toIntOrNull() ?: 0) + 1).toString()
                h.tvReps.text = item.reps
                updateExerciseStat(item)
            }
            h.btnRMinus.setOnClickListener {
                val current = item.reps.toIntOrNull() ?: 1
                if(current > 1) {
                    item.reps = (current - 1).toString()
                    h.tvReps.text = item.reps
                    updateExerciseStat(item)
                }
            }
            h.btnWPlus.setOnClickListener {
                val w = (item.weight.replace(",", ".").toDoubleOrNull() ?: 0.0) + 2.5
                item.weight = w.toString()
                h.tvWeight.text = getString(R.string.create_plan_kg_format, item.weight)
                updateExerciseStat(item)
            }
            h.btnWMinus.setOnClickListener {
                val w = item.weight.replace(",", ".").toDoubleOrNull() ?: 0.0
                if(w >= 2.5) {
                    item.weight = (w - 2.5).toString()
                    h.tvWeight.text = getString(R.string.create_plan_kg_format, item.weight)
                    updateExerciseStat(item)
                }
            }
        }
        override fun getItemCount() = items.size
    }
}