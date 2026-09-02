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

class CreateTrainingPlanActivity : AppCompatActivity() {

    data class EditableExercise(
        val originalName: String,
        var sets: String,
        var reps: String,
        var weight: String,
        var time: String,
        val machineSettings: MutableMap<String, String> = mutableMapOf()
    )

    private lateinit var db: AppDatabase
    private var currentStep = 1
    private val selectedMuscles = mutableListOf<String>()
    private val selectedExercises = mutableListOf<String>()
    private var selectedLocation = ""
    private val exerciseStatsMap = mutableMapOf<String, String>()
    private var warmupMinutes: Int = 5
    private var cooldownMinutes: Int = 5
    private var restSeconds: Int = 45

    private val muscleGroups = mapOf(
        "Geräte" to listOf("Brust (Geräte)", "Rücken (Geräte)", "Beine (Geräte)", "Arme (Geräte)", "Schultern (Geräte)", "Bauch / Rumpf (Geräte)"),
        "Kabelturm" to listOf("Kabelturm Übungen"),
        "Cardio" to listOf("Cardio Geräte"),
        "Zirkeltraining" to listOf("Zirkeltraining"),
        "Frei" to listOf("Brust (Frei)", "Rücken (Frei)", "Beine (Frei)", "Arme (Frei)", "Schultern (Frei)", "Bauch (Frei)")
    )

    private val categoryExercises = mapOf(
        "Geräte" to listOf("Brustpresse", "Latzug", "Schulterdrücken", "Butterfly", "Rudern"),
        "Kabelturm" to listOf("latzug", "Trizeps drücken"),
        "Cardio" to listOf("Laufband", "Crosstrainer", "Fahrradergometer"),
        "Zirkeltraining" to listOf("Beinpresse im Zirkel", "Brustpresse im Zirkel"),
        "Frei" to listOf("Bankdrücken", "Kniebeugen", "Klimmzüge")
    )

    private val adminMachineConfigs = mutableMapOf<String, Map<String, IntRange>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_create_training_plan)
        db = AppDatabase.getDatabase(this)

        loadAdminConfigs()
        setupMuscleLogic()
        setupLocationLogic()
        setupExerciseSearch()
        setupNavigation()
        updateStepVisibility()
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
        return oldMap[name]
    }

    private fun setupNavigation() {
        findViewById<Button>(R.id.btnNextStep).setOnClickListener {
            if (canGoNext()) {
                if (currentStep < 5) {
                    currentStep++
                    updateStepVisibility()
                    if (currentStep == 3) loadSuggestedExercises()
                }
            }
        }
        findViewById<Button>(R.id.btnPrevStep).setOnClickListener {
            if (currentStep > 1) {
                currentStep--
                updateStepVisibility()
            } else {
                finish()
            }
        }
        findViewById<ImageButton>(R.id.btnBackHeader).setOnClickListener {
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
    }

    private fun showCancelConfirmation() {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("Vorgang abbrechen")
            .setMessage("Möchtest du die Erstellung wirklich abbrechen? Alle Fortschritte gehen verloren.")
            .setPositiveButton("Abbrechen") { _, _ -> finish() }
            .setNegativeButton("Weiter machen", null)
            .show()
    }

    private fun updateStepVisibility() {
        findViewById<TextView>(R.id.tvStepTitle).text = "Schritt $currentStep / 5"
        findViewById<View>(R.id.layoutStep1).visibility = if (currentStep == 1) View.VISIBLE else View.GONE
        findViewById<View>(R.id.layoutStep2).visibility = if (currentStep == 2) View.VISIBLE else View.GONE
        findViewById<View>(R.id.layoutStep4).visibility = if (currentStep == 3) View.VISIBLE else View.GONE
        findViewById<View>(R.id.layoutStep5).visibility = if (currentStep >= 4) View.VISIBLE else View.GONE

        // Step 4 vs Step 5 (beide nutzen layoutStep5)
        val isStep4 = currentStep == 4
        val isStep5 = currentStep == 5

        // Sichtbarkeit der Elemente in layoutStep5
        findViewById<View>(R.id.etPlanName).visibility = if (isStep4) View.VISIBLE else View.GONE
        findViewById<View>(R.id.tvPlanCatLabel).visibility = if (isStep4) View.VISIBLE else View.GONE
        findViewById<View>(R.id.hsvPlanCategories).visibility = if (isStep4) View.VISIBLE else View.GONE
        
        findViewById<TextView>(R.id.tvFinalizeLabel).text = if (isStep5) "Zusammenfassung" else "Plan finalisieren"
        findViewById<View>(R.id.cardPlanSummary).visibility = if (isStep5) View.VISIBLE else View.GONE
        
        val rvSummary = findViewById<RecyclerView>(R.id.rvPlanSummaryExercises)
        if (currentStep >= 4) {
            rvSummary.visibility = View.VISIBLE
            rvSummary.layoutManager = LinearLayoutManager(this)
            rvSummary.adapter = SummaryAdapter(selectedExercises, isStep4)
        } else {
            rvSummary.visibility = View.GONE
        }

        val btnNext = findViewById<Button>(R.id.btnNextStep)
        val btnSave = findViewById<Button>(R.id.btnAddCreatedPlan)
        val cbPublish = findViewById<CheckBox>(R.id.cbPublishPlan)

        if (isStep5) {
            btnNext.visibility = View.GONE
            btnSave.visibility = View.VISIBLE
            cbPublish.visibility = View.VISIBLE
            
            // Zusammenfassung befüllen
            findViewById<TextView>(R.id.tvSummaryName).text = findViewById<EditText>(R.id.etPlanName).text.toString()
            findViewById<TextView>(R.id.tvSummaryWarmup).text = "Warm-up: $warmupMinutes Min"
            findViewById<TextView>(R.id.tvSummaryCooldown).text = "Cool-down: $cooldownMinutes Min"
            
            val cg = findViewById<ChipGroup>(R.id.cgPlanCategories)
            val selectedChipId = cg.checkedChipId
            val category = if (selectedChipId != View.NO_ID) {
                findViewById<Chip>(selectedChipId).text.toString()
            } else "Anfänger"
            findViewById<TextView>(R.id.tvSummaryCategory).text = "Kategorie: $category"
            findViewById<TextView>(R.id.tvSummaryMuscles).text = "Muskeln: ${selectedMuscles.joinToString(", ")}"
        } else {
            btnNext.visibility = View.VISIBLE
            btnSave.visibility = View.GONE
            cbPublish.visibility = View.GONE
        }
    }

    private fun loadSuggestedExercises() {
        val suggested = mutableSetOf<String>()
        
        // Zuerst Matrix G3 Übungen priorisieren, wenn entsprechende Muskeln gewählt sind
        val matrixMuscles = selectedMuscles.filter { it.contains("Geräte") }
        
        selectedMuscles.forEach { muscle: String ->
            muscleGroups.forEach { (cat, muscles) ->
                if (muscles.contains(muscle)) categoryExercises[cat]?.let { suggested.addAll(it) }
            }
        }
        
        lifecycleScope.launch {
            val dbSuggestions = db.muscleDao().getExercisesForMuscles(selectedMuscles)
            val dbList = dbSuggestions.flatMap { it.split(",") }.map { it.trim() }.filter { it.isNotEmpty() }
            
            // Übungen von Matrix G3 an den Anfang schieben
            val prioritizedList = dbList.sortedByDescending { it.contains("Matrix", ignoreCase = true) || it.contains("G3", ignoreCase = true) }
            
            suggested.addAll(prioritizedList)
            updateExerciseRecyclerView(suggested.toList().filter { it.isNotEmpty() })
        }
    }

    private fun updateExerciseRecyclerView(list: List<String>) {
        val rv = findViewById<RecyclerView>(R.id.rvExerciseSelection)
        rv.layoutManager = LinearLayoutManager(this)
        rv.adapter = ExerciseAdapter(list)
    }

    private fun showEditDialog(item: String) {
        val dialog = com.google.android.material.bottomsheet.BottomSheetDialog(this, R.style.CustomBottomSheetDialogTheme)
        val view = layoutInflater.inflate(R.layout.bottom_sheet_create_plan_edit, null)

        val tvWarm = view.findViewById<TextView>(R.id.tvWarmValue)
        val tvCool = view.findViewById<TextView>(R.id.tvCoolValue)
        val tvRest = view.findViewById<TextView>(R.id.tvRestValue)
        
        tvWarm?.text = warmupMinutes.toString()
        tvCool?.text = cooldownMinutes.toString()
        tvRest?.text = restSeconds.toString() 

        val btnEditMuscles = view.findViewById<Button>(R.id.btnEditTargetMuscles)
        val layoutMuscleEdit = view.findViewById<LinearLayout>(R.id.layoutMuscleEdit)
        val cgSelected = view.findViewById<ChipGroup>(R.id.cgEditSelectedMuscles)

        fun refreshDialogChips() {
            cgSelected?.removeAllViews()
            selectedMuscles.forEach { muscle: String ->
                val chip = Chip(view.context).apply {
                    text = muscle
                    isCloseIconVisible = true
                    setOnCloseIconClickListener { _ ->
                        selectedMuscles.remove(muscle)
                        refreshDialogChips()
                        loadSuggestedExercises() // Vorschläge im Hintergrund aktualisieren
                    }
                }
                cgSelected?.addView(chip)
            }
        }
        refreshDialogChips()

        btnEditMuscles?.setOnClickListener {
            layoutMuscleEdit?.visibility = if (layoutMuscleEdit?.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

        val muscleBtnMap = mapOf(
            R.id.btnEditCatUpper to "Oberkörper", R.id.btnEditCatLower to "Unterkörper",
            R.id.btnEditCatArms to "Arme", R.id.btnEditCatLegs to "Beine", R.id.btnEditCatAbs to "Bauch"
        )
        muscleBtnMap.forEach { (id, group) ->
            view.findViewById<Button>(id)?.setOnClickListener {
                muscleGroups[group]?.forEach { if(!selectedMuscles.contains(it)) selectedMuscles.add(it) }
                refreshDialogChips()
                loadSuggestedExercises()
            }
        }

        // Click listeners für +/- Buttons (Warmup, Cooldown, Rest)
        view.findViewById<View>(R.id.btnWarmPlus)?.setOnClickListener { warmupMinutes++; tvWarm?.text = warmupMinutes.toString() }
        view.findViewById<View>(R.id.btnWarmMinus)?.setOnClickListener { if(warmupMinutes > 0) warmupMinutes--; tvWarm?.text = warmupMinutes.toString() }
        view.findViewById<View>(R.id.btnCoolPlus)?.setOnClickListener { cooldownMinutes++; tvCool?.text = cooldownMinutes.toString() }
        view.findViewById<View>(R.id.btnCoolMinus)?.setOnClickListener { if(cooldownMinutes > 0) cooldownMinutes--; tvCool?.text = cooldownMinutes.toString() }
        view.findViewById<View>(R.id.btnRestPlus)?.setOnClickListener { restSeconds += 5; tvRest?.text = restSeconds.toString() }
        view.findViewById<View>(R.id.btnRestMinus)?.setOnClickListener { if(restSeconds > 5) restSeconds -= 5; tvRest?.text = restSeconds.toString() }

        val editableExercises: MutableList<EditableExercise> = selectedExercises.map { exName: String ->
            val current = exerciseStatsMap[exName] ?: "3 x 12 - 0kg"
            
            // Maschineneinstellungen aus dem String parsen
            // Format: "3 x 12 - 60kg [Sitz:3|Polster:2]"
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
            EditableExercise(
                originalName = exName,
                sets = repsParts.getOrNull(0)?.trim() ?: "3",
                reps = repsParts.getOrNull(1)?.trim() ?: "12",
                weight = weightStr,
                time = "0",
                machineSettings = settingsMap
            )
        }.toMutableList()

        val rvSlider = view.findViewById<RecyclerView>(R.id.rvExerciseSlider)
        rvSlider?.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvSlider?.adapter = ExerciseSliderAdapter(editableExercises)
        
        // Scroll to clicked item
        val clickedIndex = selectedExercises.indexOf(item)
        if (clickedIndex != -1) {
            rvSlider?.scrollToPosition(clickedIndex)
        }

        view.findViewById<Button>(R.id.btnSaveEdits)?.setOnClickListener {
            editableExercises.forEach { ex: EditableExercise ->
                val settingsStr = if (ex.machineSettings.isNotEmpty()) {
                    " [" + ex.machineSettings.map { "${it.key}:${it.value}" }.joinToString("|") + "]"
                } else ""
                exerciseStatsMap[ex.originalName] = "${ex.sets} x ${ex.reps} - ${ex.weight}kg$settingsStr"
            }
            // Beide möglichen RecyclerViews aktualisieren
            findViewById<RecyclerView>(R.id.rvExerciseSelection)?.adapter?.notifyDataSetChanged()
            findViewById<RecyclerView>(R.id.rvPlanSummaryExercises)?.adapter?.notifyDataSetChanged()
            updateStepVisibility() // UI-Status (z.B. Button-Text) aktualisieren
            dialog.dismiss()
        }

        view.findViewById<Button>(R.id.btnCloseSheet)?.setOnClickListener { dialog.dismiss() }
        dialog.setContentView(view)
        dialog.show()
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
            } else "Anfänger"

            val isPublic = findViewById<CheckBox>(R.id.cbPublishPlan).isChecked
            val sharedPref = getSharedPreferences("user_data", android.content.Context.MODE_PRIVATE)
            val currentUsername = sharedPref.getString("username", "Unbekannt") ?: "Unbekannt"

            val newPlan = TrainingPlanEntity(
                name = findViewById<EditText>(R.id.etPlanName).text.toString(),
                category = category,
                exercisesJson = exStr,
                musclesJson = selectedMuscles.joinToString(", "),
                warmupMinutes = warmupMinutes,
                cooldownMinutes = cooldownMinutes,
                restSeconds = restSeconds,
                isSubscribed = !isPublic, // Veröffentlichte Pläne sind nicht automatisch abonniert
                isCustom = true,
                creatorName = currentUsername,
                publishDate = if (isPublic) java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault()).format(java.util.Date()) else ""
            )
            db.trainingPlanDao().insertPlan(newPlan)
            finish()
        }
    }

    private fun canGoNext() = when(currentStep) {
        1 -> selectedMuscles.isNotEmpty()
        2 -> selectedLocation.isNotEmpty()
        3 -> selectedExercises.isNotEmpty()
        4 -> findViewById<EditText>(R.id.etPlanName).text.isNotBlank()
        else -> true
    }

    private fun setupMuscleLogic() {
        val btns = mapOf(
            R.id.btnCatGeraete to "Geräte",
            R.id.btnCatKabel to "Kabelturm",
            R.id.btnCatCardio to "Cardio",
            R.id.btnCatZirkel to "Zirkeltraining",
            R.id.btnCatFrei to "Frei"
        )
        btns.forEach { (id, group) ->
            findViewById<Button>(id).setOnClickListener {
                muscleGroups[group]?.forEach { muscle -> addMuscle(muscle) }
            }
        }
    }

    private fun addMuscle(muscle: String) {
        if (!selectedMuscles.contains(muscle)) {
            selectedMuscles.add(muscle)
            val chip = Chip(this).apply {
                text = muscle
                isCloseIconVisible = true
                setOnCloseIconClickListener { _ ->
                    selectedMuscles.remove(muscle)
                    (parent as ChipGroup).removeView(this)
                }
            }
            findViewById<ChipGroup>(R.id.chipGroupSelectedMuscles).addView(chip)
        }
    }

    private fun setupLocationLogic() {
        val cbGym = findViewById<CheckBox>(R.id.cbGym)
        val cbOutdoor = findViewById<CheckBox>(R.id.cbOutdoor)
        val cbHome = findViewById<CheckBox>(R.id.cbHome)

        cbGym.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) {
                lifecycleScope.launch {
                    val studios = db.studioDao().getAllStudios()
                    if (studios.isEmpty()) {
                        Toast.makeText(this@CreateTrainingPlanActivity, "Keine Studios im Profil hinterlegt!", Toast.LENGTH_LONG).show()
                        cbGym.isChecked = false
                    } else {
                        selectedLocation = "Gym (${studios.joinToString { it.name }})"
                    }
                }
            } else {
                updateLocationString(cbGym, cbOutdoor, cbHome)
            }
        }

        cbOutdoor.setOnCheckedChangeListener { _, _ -> updateLocationString(cbGym, cbOutdoor, cbHome) }
        cbHome.setOnCheckedChangeListener { _, _ -> updateLocationString(cbGym, cbOutdoor, cbHome) }
    }

    private fun updateLocationString(cbGym: CheckBox, cbOutdoor: CheckBox, cbHome: CheckBox) {
        val locs = mutableListOf<String>()
        if (cbGym.isChecked) {
            // Falls Gym gewählt ist, aber der Listener oben es nicht gesetzt hat (sollte nicht passieren)
            if (!selectedLocation.startsWith("Gym")) locs.add("Gym") else locs.add(selectedLocation)
        }
        if (cbOutdoor.isChecked) locs.add("Outdoor")
        if (cbHome.isChecked) locs.add("Home")
        selectedLocation = locs.joinToString(", ")
    }

    private fun setupExerciseSearch() {
        findViewById<EditText>(R.id.etSearchExerciseInStep4).addTextChangedListener { s: Editable? ->
            lifecycleScope.launch {
                val res = db.muscleDao().searchMuscles(s.toString())
                updateExerciseRecyclerView(res.flatMap { it.exercises.split(",") }.map { it.trim() }.distinct())
            }
        }
    }

    // --- GEFIXTER ADAPTER (Keine Crashes mehr beim Auswählen/Bearbeiten) ---
    inner class ExerciseAdapter(private val items: List<String>) : RecyclerView.Adapter<ExerciseAdapter.VH>() {
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val cb = v.findViewById<CheckBox>(R.id.cbExercise)
            val tvName = v.findViewById<TextView>(R.id.tvExerciseName)
            val btnEdit = v.findViewById<ImageButton>(R.id.btnEditStats)
        }
        override fun onCreateViewHolder(p: ViewGroup, t: Int) = VH(LayoutInflater.from(p.context).inflate(R.layout.item_exercise_selection, p, false))

        override fun onBindViewHolder(h: VH, p: Int) {
            val item = items[p]
            h.tvName.text = item
            val isSelected = selectedExercises.contains(item)

            h.cb.setOnCheckedChangeListener(null)
            h.cb.isChecked = isSelected

            h.btnEdit.visibility = View.GONE

            h.cb.setOnCheckedChangeListener { _, isChecked: Boolean ->
                if (isChecked) {
                    if (!selectedExercises.contains(item)) {
                        selectedExercises.add(item)
                    }
                    if (exerciseStatsMap[item] == null) {
                        exerciseStatsMap[item] = "3 x 12 - 0kg"
                    }
                    // Sofort das Edit-Sheet öffnen, wenn eine Übung ausgewählt wird
                    showEditDialog(item)
                } else {
                    selectedExercises.remove(item)
                }
                updateStepVisibility()
            }

            h.btnEdit.visibility = View.VISIBLE
            h.btnEdit.setOnClickListener {
                showEditDialog(item)
            }

            h.itemView.setOnClickListener {
                h.cb.isChecked = !h.cb.isChecked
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
        vh.tvWeight.text = "${editable.weight} kg"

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
                    editable.machineSettings[settingName] = if (settingName == "Winkel") "0°" else {
                        (range as? IntRange)?.first?.toString() ?: "1"
                    }
                }
                tvValue.text = editable.machineSettings[settingName]

                settingView.findViewById<View>(R.id.btnSettingPlus).setOnClickListener {
                    if (settingName == "Winkel") {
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
                    if (settingName == "Winkel") {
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
        vh.btnWPlus.setOnClickListener { val w = (editable.weight.replace(",", ".").toDoubleOrNull() ?: 0.0) + 2.5; editable.weight = w.toString(); vh.tvWeight.text = "${editable.weight} kg" }
        vh.btnWMinus.setOnClickListener { val w = editable.weight.replace(",", ".").toDoubleOrNull() ?: 0.0; if(w >= 2.5) { editable.weight = (w - 2.5).toString(); vh.tvWeight.text = "${editable.weight} kg" } }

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
            
            // Format: "Bankdrücken (3 x 12 - 60kg)"
            val displayText = if (stats.isNotEmpty()) {
                // Maschineneinstellungen für die Übersicht entfernen
                val cleanStats = stats.replace(Regex("\\[.*?\\]"), "").trim()
                "$item ($cleanStats)"
            } else item
            
            h.tvName.text = displayText
            
            if (isEditable) {
                h.btnEdit.visibility = View.VISIBLE
                h.btnEdit.setOnClickListener {
                    showEditDialog(item)
                }
                h.itemView.setOnClickListener {
                    showEditDialog(item)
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
            h.tvName.text = item.originalName
            h.tvSets.text = item.sets
            h.tvReps.text = item.reps
            h.tvWeight.text = "${item.weight} kg"

            // Toggle Logic
            h.btnToggleValues.setOnClickListener {
                h.layoutValues.visibility = View.VISIBLE
                h.layoutMachine.visibility = View.GONE
                h.btnToggleValues.backgroundTintList = android.content.res.ColorStateList.valueOf(h.itemView.context.getColor(R.color.selected_red))
                h.btnToggleSettings.backgroundTintList = android.content.res.ColorStateList.valueOf(h.itemView.context.getColor(R.color.button_grey))
            }
            h.btnToggleSettings.setOnClickListener {
                h.layoutValues.visibility = View.GONE
                h.layoutMachine.visibility = View.VISIBLE
                h.btnToggleValues.backgroundTintList = android.content.res.ColorStateList.valueOf(h.itemView.context.getColor(R.color.button_grey))
                h.btnToggleSettings.backgroundTintList = android.content.res.ColorStateList.valueOf(h.itemView.context.getColor(R.color.selected_red))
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
                        item.machineSettings[settingName] = if (settingName == "Winkel") "0°" else "1"
                    }
                    
                    tvValue.text = item.machineSettings[settingName]

                    btnPlus.setOnClickListener {
                        val currentStr = item.machineSettings[settingName] ?: "1"
                        if (settingName == "Winkel") {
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
                    }

                    btnMinus.setOnClickListener {
                        val currentStr = item.machineSettings[settingName] ?: "1"
                        if (settingName == "Winkel") {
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
                    }

                    h.containerSettings.addView(settingView)
                }
            } else {
                h.layoutMachine.visibility = View.GONE
            }

            // Direkte TextView updates statt notifyItemChanged (ist 100x sicherer und schneller)
            h.btnSPlus.setOnClickListener {
                item.sets = ((item.sets.toIntOrNull() ?: 0) + 1).toString()
                h.tvSets.text = item.sets
            }
            h.btnSMinus.setOnClickListener {
                val current = item.sets.toIntOrNull() ?: 1
                if(current > 1) {
                    item.sets = (current - 1).toString()
                    h.tvSets.text = item.sets
                }
            }
            h.btnRPlus.setOnClickListener {
                item.reps = ((item.reps.toIntOrNull() ?: 0) + 1).toString()
                h.tvReps.text = item.reps
            }
            h.btnRMinus.setOnClickListener {
                val current = item.reps.toIntOrNull() ?: 1
                if(current > 1) {
                    item.reps = (current - 1).toString()
                    h.tvReps.text = item.reps
                }
            }
            h.btnWPlus.setOnClickListener {
                val w = (item.weight.replace(",", ".").toDoubleOrNull() ?: 0.0) + 2.5
                item.weight = w.toString()
                h.tvWeight.text = "${item.weight} kg"
            }
            h.btnWMinus.setOnClickListener {
                val w = item.weight.replace(",", ".").toDoubleOrNull() ?: 0.0
                if(w >= 2.5) {
                    item.weight = (w - 2.5).toString()
                    h.tvWeight.text = "${item.weight} kg"
                }
            }
        }
        override fun getItemCount() = items.size
    }
}