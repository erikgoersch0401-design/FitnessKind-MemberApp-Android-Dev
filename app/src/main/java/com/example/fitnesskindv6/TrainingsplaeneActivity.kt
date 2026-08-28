package com.example.fitnesskindv6

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import kotlinx.coroutines.launch

class TrainingsplaeneActivity : AppCompatActivity() {

    // FEHLERBEHEBUNG: Die Datenklasse muss hier ebenfalls existieren!
    data class EditableExercise(
        val originalName: String,
        var sets: String,
        var reps: String,
        var weight: String,
        var time: String,
        var machineSettings: String = ""
    )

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

    private val muscleGroups = mapOf(
        "Oberkörper" to listOf("Brust", "Rücken", "Schultern"),
        "Unterkörper" to listOf("Quads", "Po", "Beinbeuger"),
        "Arme" to listOf("Bizeps", "Trizeps"),
        "Beine" to listOf("Waden", "Quads"),
        "Bauch" to listOf("Bauchmuskeln")
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_trainingsplaene)
        db = AppDatabase.getDatabase(this)

        val rv = findViewById<RecyclerView>(R.id.rvSubscribedPlans)
        rv.layoutManager = LinearLayoutManager(this)
        adapter = TrainingPlanAdapter(emptyList())
        rv.adapter = adapter

        loadSubscribedPlans()
        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        findViewById<ImageButton>(R.id.btnCalendar).setOnClickListener {
            startActivity(Intent(this, TrainingCalendarActivity::class.java))
        }

        // Buttons für Erstellen und Suchen
        findViewById<Button>(R.id.btnCreatePlan).setOnClickListener {
            startActivity(Intent(this, CreateTrainingPlanActivity::class.java))
        }
        findViewById<Button>(R.id.btnSearchPlans).setOnClickListener {
            startActivity(Intent(this, SearchTrainingPlansActivity::class.java))
        }
        findViewById<Button>(R.id.btnCheckInHistory).setOnClickListener {
            startActivity(Intent(this, CheckInHistoryActivity::class.java))
        }

        // Bottom Navigation Logik
        setupBottomNavigation()
    }

    override fun onResume() {
        super.onResume()
        loadSubscribedPlans()
    }

    private fun setupBottomNavigation() {
        findViewById<LinearLayout>(R.id.navHome).setOnClickListener {
            val intent = Intent(this, ProfileActivity::class.java)
            intent.putExtra("NAVIGATE_TO", "HOME")
            intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            startActivity(intent)
        }
        findViewById<LinearLayout>(R.id.navTraining).setOnClickListener {
            // Bereits hier
        }
        findViewById<LinearLayout>(R.id.navCommunity).setOnClickListener {
            val intent = Intent(this, ProfileActivity::class.java)
            intent.putExtra("NAVIGATE_TO", "COMMUNITY")
            intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            startActivity(intent)
        }
        findViewById<LinearLayout>(R.id.navCrownbot).setOnClickListener {
            val intent = Intent(this, ProfileActivity::class.java)
            intent.putExtra("NAVIGATE_TO", "CROWNBOT")
            intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            startActivity(intent)
        }
    }

    private fun loadSubscribedPlans() {
        lifecycleScope.launch {
            val plans = db.trainingPlanDao().getSubscribedPlans()
            runOnUiThread {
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
        }
    }

    // FEHLERBEHEBUNG: Diese Funktion hat komplett gefehlt!
    private fun parseExercises(json: String): MutableList<EditableExercise> {
        if (json.isBlank()) return mutableListOf()
        return json.split(";").filter { it.isNotBlank() }.map { part ->
            // Format: "Name|Sets x Reps - Weightkg[Key:Val|Key:Val]"
            val name = part.substringBefore("|")
            val rest = part.substringAfter("|", "")

            val settingsMatch = Regex("\\[(.*?)\\]").find(rest)
            val machineSettings = settingsMatch?.groupValues?.get(1) ?: ""
            val statsPart = rest.replace("[$machineSettings]", "").trim()

            val sets = Regex("(\\d+)\\s*x").find(statsPart)?.groupValues?.get(1) ?: "3"
            val reps = Regex("x\\s*(\\d+)").find(statsPart)?.groupValues?.get(1) ?: "12"
            val weight = Regex("-\\s*([\\d.]+)\\s*kg").find(statsPart)?.groupValues?.get(1) ?: "0"

            EditableExercise(name, sets, reps, weight, "60", machineSettings)
        }.toMutableList()
    }

    private fun showEditMenu(plan: TrainingPlanEntity) {
        MenuFactory.createStandardMenu(this, R.layout.bottom_sheet_edit_plan) { view, dialog ->

            // Nutze die Parse-Logik, statt einer leeren Liste
            val exerciseList = parseExercises(plan.exercisesJson)
            val currentMuscles = plan.musclesJson.split(", ").filter { it.isNotBlank() }.toMutableList()

            // Warm up / Cool down / Satzpausen
            var warmVal = plan.warmupMinutes
            var coolVal = plan.cooldownMinutes
            var restVal = plan.restSeconds
            
            val tvWarm = view.findViewById<TextView>(R.id.tvWarmValue)
            val tvCool = view.findViewById<TextView>(R.id.tvCoolValue)
            val tvRest = view.findViewById<TextView>(R.id.tvRestValue)
            
            tvWarm?.text = warmVal.toString()
            tvCool?.text = coolVal.toString()
            tvRest?.text = restVal.toString()

            view.findViewById<View>(R.id.btnWarmPlus)?.setOnClickListener { warmVal++; tvWarm?.text = warmVal.toString() }
            view.findViewById<View>(R.id.btnWarmMinus)?.setOnClickListener { if(warmVal > 0) warmVal--; tvWarm?.text = warmVal.toString() }
            view.findViewById<View>(R.id.btnCoolPlus)?.setOnClickListener { coolVal++; tvCool?.text = coolVal.toString() }
            view.findViewById<View>(R.id.btnCoolMinus)?.setOnClickListener { if(coolVal > 0) coolVal--; tvCool?.text = coolVal.toString() }
            view.findViewById<View>(R.id.btnRestPlus)?.setOnClickListener { restVal += 5; tvRest?.text = restVal.toString() }
            view.findViewById<View>(R.id.btnRestMinus)?.setOnClickListener { if(restVal > 5) restVal -= 5; tvRest?.text = restVal.toString() }

            // Abo-Status
            val swSub = view.findViewById<com.google.android.material.materialswitch.MaterialSwitch>(R.id.swSubscribe)
            val tvAboStatus = view.findViewById<TextView>(R.id.tvAboStatus)

            fun updateAboUI(isEnabled: Boolean) {
                val color = if (isEnabled) {
                    ContextCompat.getColor(this@TrainingsplaeneActivity, R.color.active_green)
                } else {
                    ContextCompat.getColor(this@TrainingsplaeneActivity, R.color.inactive_red)
                }
                tvAboStatus?.text = if (isEnabled) "Abonniert" else "Nicht abonniert"
                tvAboStatus?.setTextColor(color)
                swSub?.thumbTintList = ColorStateList.valueOf(color)
                swSub?.trackTintList = ColorStateList.valueOf(color).withAlpha(100)
            }
            swSub?.isChecked = plan.isSubscribed
            updateAboUI(plan.isSubscribed)
            swSub?.setOnCheckedChangeListener { _, isChecked -> updateAboUI(isChecked) }

            // Planname-Logik
            val etPlanName = view.findViewById<EditText>(R.id.etPlanName)
            etPlanName?.setText(plan.name)

            // Muskel-Logik
            val btnEditMuscles = view.findViewById<Button>(R.id.btnEditTargetMuscles)
            val layoutMuscleEdit = view.findViewById<LinearLayout>(R.id.layoutMuscleEdit)
            val cgSelected = view.findViewById<ChipGroup>(R.id.cgEditSelectedMuscles)

            fun refreshChips() {
                cgSelected?.removeAllViews()
                currentMuscles.forEach { muscle ->
                    val chip = Chip(view.context).apply {
                        text = muscle
                        isCloseIconVisible = true
                        setOnCloseIconClickListener { currentMuscles.remove(muscle); refreshChips() }
                    }
                    cgSelected?.addView(chip)
                }
            }
            refreshChips()
            btnEditMuscles?.setOnClickListener { layoutMuscleEdit?.visibility = if(layoutMuscleEdit?.visibility == View.VISIBLE) View.GONE else View.VISIBLE }

            val muscleBtnMap = mapOf(
                R.id.btnEditCatUpper to "Oberkörper", R.id.btnEditCatLower to "Unterkörper",
                R.id.btnEditCatArms to "Arme", R.id.btnEditCatLegs to "Beine", R.id.btnEditCatAbs to "Bauch"
            )
            muscleBtnMap.forEach { (id, group) ->
                view.findViewById<Button>(id)?.setOnClickListener {
                    muscleGroups[group]?.forEach { if(!currentMuscles.contains(it)) currentMuscles.add(it) }
                    refreshChips()
                }
            }

            // Slider
            val rvSlider = view.findViewById<RecyclerView>(R.id.rvExerciseSlider)
            rvSlider?.layoutManager = LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)
            val sliderAdapter = ExerciseSliderAdapter(exerciseList, currentMuscles)
            rvSlider?.adapter = sliderAdapter

            // Plus Button für Übungen
            view.findViewById<ImageButton>(R.id.btnAddExercise)?.setOnClickListener {
                sliderAdapter.showSearchSheet()
            }

            view.findViewById<Button>(R.id.btnSaveEdits)?.setOnClickListener {
                lifecycleScope.launch {
                    val updated = plan.copy(
                        name = etPlanName?.text?.toString() ?: plan.name,
                        isSubscribed = swSub?.isChecked ?: true,
                        warmupMinutes = warmVal,
                        cooldownMinutes = coolVal,
                        restSeconds = restVal,
                        musclesJson = currentMuscles.joinToString(", "),
                        exercisesJson = sliderAdapter.getUpdatedJson()
                    )
                    db.trainingPlanDao().updatePlan(updated)
                    loadSubscribedPlans()
                    dialog.dismiss()
                }
            }

            view.findViewById<Button>(R.id.btnReset)?.setOnClickListener {
                plan.originalJson?.let { original ->
                    exerciseList.clear()
                    exerciseList.addAll(parseExercises(original))
                    sliderAdapter.notifyDataSetChanged()
                    
                    warmVal = 5
                    coolVal = 5
                    restVal = 45
                    tvWarm?.text = "5"
                    tvCool?.text = "5"
                    tvRest?.text = "45"
                    
                    Toast.makeText(this@TrainingsplaeneActivity, "Plan auf Standard zurückgesetzt", Toast.LENGTH_SHORT).show()
                } ?: run {
                    Toast.makeText(this@TrainingsplaeneActivity, "Keine Standardwerte verfügbar", Toast.LENGTH_SHORT).show()
                }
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
            val swSubscribe = view.findViewById<com.google.android.material.materialswitch.MaterialSwitch>(R.id.swSubscribeDetail)

            val btnTabExercises = view.findViewById<Button>(R.id.btnTabExercises)
            val btnTabMuscles = view.findViewById<Button>(R.id.btnTabMuscles)
            val llExercises = view.findViewById<LinearLayout>(R.id.llExercises)

            val btnStartPlan = view.findViewById<Button>(R.id.btnStartPlan)
            val btnCancelDetails = view.findViewById<ImageButton>(R.id.btnCancelDetails)
            val btnGeneratePdf = view.findViewById<ImageButton>(R.id.btnGeneratePdf)

            tvDetailName.text = plan.name
            tvCreatorInfo.text = "Von: ${plan.creatorName}"
            tvPublishDate.text = "Veröffentlicht am: ${plan.publishDate}"
            tvDescription.text = plan.description

            // Abo-Schalter Logik
            fun updateSwitchColor(active: Boolean) {
                val color = if (active) {
                    ContextCompat.getColor(this@TrainingsplaeneActivity, R.color.active_green)
                } else {
                    ContextCompat.getColor(this@TrainingsplaeneActivity, R.color.inactive_red)
                }
                swSubscribe.thumbTintList = ColorStateList.valueOf(color)
                swSubscribe.trackTintList = ColorStateList.valueOf(color).withAlpha(100)
            }

            swSubscribe.isChecked = plan.isSubscribed
            updateSwitchColor(plan.isSubscribed)

            swSubscribe.setOnCheckedChangeListener { _, isChecked ->
                updateSwitchColor(isChecked)
                lifecycleScope.launch {
                    val updatedPlan = plan.copy(isSubscribed = isChecked)
                    db.trainingPlanDao().updatePlan(updatedPlan)
                    loadSubscribedPlans()
                }
            }

            isExerciseMode = true
            updateTabUI(btnTabExercises, btnTabMuscles)
            updateDetailList(plan, llExercises)

            btnTabExercises.setOnClickListener {
                isExerciseMode = true
                updateTabUI(btnTabExercises, btnTabMuscles)
                updateDetailList(plan, llExercises)
            }

            btnTabMuscles.setOnClickListener {
                isExerciseMode = false
                updateTabUI(btnTabMuscles, btnTabExercises)
                updateDetailList(plan, llExercises)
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

    private fun startTraining(plan: TrainingPlanEntity) {
        val intent = android.content.Intent(this, ActiveTrainingActivity::class.java).apply {
            putExtra("PLAN_ID", plan.id)
            putExtra("PLAN_NAME", plan.name)
        }
        startActivity(intent)
    }

    private fun updateDetailList(plan: TrainingPlanEntity, container: LinearLayout) {
        container.removeAllViews()

        val exercises = plan.exercisesJson.split(";").filter { it.isNotBlank() }
        
        if (plan.warmupMinutes > 0) {
            addInfoRow(container, "Warm-up", "${plan.warmupMinutes} Min", Color.parseColor("#4CAF50"))
        }

        exercises.forEach { exStr ->
            val parts = exStr.split("|")
            if (parts.size >= 2) {
                val name = parts[0]
                val stats = parts[1]
                val color = Color.parseColor("#FFC107")
                
                val info = if (isExerciseMode) stats else {
                     plan.musclesJson.split(";").find { it.startsWith(name, true) }
                        ?.substringAfter("|") ?: "Allgemeine Stärkung"
                }
                addInfoRow(container, name, info, color)
            }
        }

        if (plan.cooldownMinutes > 0) {
            addInfoRow(container, "Cool-down", "${plan.cooldownMinutes} Min", Color.parseColor("#F44336"))
        }
    }

    private fun addInfoRow(container: LinearLayout, name: String, info: String, indicatorColor: Int) {
        val exView = layoutInflater.inflate(R.layout.item_exercise_detail, container, false)
        val tvName = exView.findViewById<TextView>(R.id.tvExerciseName)
        val tvInfo = exView.findViewById<TextView>(R.id.tvExerciseStats)
        val indicator = exView.findViewById<View>(R.id.viewIndicator)

        tvName.text = name
        tvInfo.text = info
        indicator.setBackgroundColor(indicatorColor)
        container.addView(exView)
    }

    private fun updateTabUI(active: Button, inactive: Button) {
        active.setBackgroundColor(ContextCompat.getColor(this, R.color.selected_red))
        active.setTextColor(Color.WHITE)
        inactive.setBackgroundColor(Color.parseColor("#F2F2F2"))
        inactive.setTextColor(Color.BLACK)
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
    inner class ExerciseSliderAdapter(val items: MutableList<EditableExercise>, val activeMuscles: List<String>) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            return ExerciseVH(LayoutInflater.from(parent.context).inflate(R.layout.item_exercise_slider, parent, false))
        }

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, p: Int) {
            if (h is ExerciseVH) {
                val item = items[p]
                h.tvName.text = item.originalName
                h.tvSets.text = item.sets
                h.tvReps.text = item.reps
                h.tvWeight.text = "${item.weight} kg"

                // Umschalten zwischen Werte und Einstellungen
                h.btnToggleValues.setOnClickListener {
                    h.layoutValues.visibility = View.VISIBLE
                    h.layoutSettings.visibility = View.GONE
                    h.btnToggleValues.setTextColor(getColor(R.attr.selected_red))
                    h.btnToggleSettings.setTextColor(getColor(R.attr.text_secondary))
                }
                h.btnToggleSettings.setOnClickListener {
                    h.layoutValues.visibility = View.GONE
                    h.layoutSettings.visibility = View.VISIBLE
                    h.btnToggleValues.setTextColor(getColor(R.attr.text_secondary))
                    h.btnToggleSettings.setTextColor(getColor(R.attr.selected_red))
                    renderMachineSettings(h, item)
                }

                h.btnSPlus.setOnClickListener { item.sets = (item.sets.toInt() + 1).toString(); notifyItemChanged(p) }
                h.btnSMinus.setOnClickListener { if(item.sets.toInt() > 1) { item.sets = (item.sets.toInt() - 1).toString(); notifyItemChanged(p) } }
                h.btnRPlus.setOnClickListener { item.reps = (item.reps.toInt() + 1).toString(); notifyItemChanged(p) }
                h.btnRMinus.setOnClickListener { if(item.reps.toInt() > 1) { item.reps = (item.reps.toInt() - 1).toString(); notifyItemChanged(p) } }
                h.btnWPlus.setOnClickListener { item.weight = (item.weight.toDouble() + 2.5).toString(); notifyItemChanged(p) }
                h.btnWMinus.setOnClickListener { if(item.weight.toDouble() >= 2.5) { item.weight = (item.weight.toDouble() - 2.5).toString(); notifyItemChanged(p) } }
            }
        }

        override fun getItemCount() = items.size

        private fun getColor(attrId: Int): Int {
            val typedValue = android.util.TypedValue()
            theme.resolveAttribute(attrId, typedValue, true)
            return typedValue.data
        }

        private fun renderMachineSettings(h: ExerciseVH, item: EditableExercise) {
            val container = h.containerSettings ?: return
            container.removeAllViews()

            val config = machineConfigs[item.originalName]
            if (config == null) {
                val tv = TextView(this@TrainingsplaeneActivity)
                tv.text = "Keine Einstellungen für diese Übung verfügbar."
                tv.setTextColor(getColor(R.attr.text_secondary))
                container.addView(tv)
                return
            }

            // Bestehende Settings parsen
            val currentSettingsMap = item.machineSettings.split("|")
                .filter { it.contains(":") }
                .associate { 
                    val parts = it.split(":")
                    parts[0] to (parts[1].toIntOrNull() ?: 0)
                }.toMutableMap()

            config.forEach { (label, range) ->
                val row = layoutInflater.inflate(R.layout.item_machine_setting_row, container, false)
                val tvLabel = row.findViewById<TextView>(R.id.tvSettingLabel)
                val tvValue = row.findViewById<TextView>(R.id.tvSettingValue)
                val btnMinus = row.findViewById<View>(R.id.btnSettingMinus)
                val btnPlus = row.findViewById<View>(R.id.btnSettingPlus)

                tvLabel.text = label
                var currentVal = currentSettingsMap[label] ?: range.first
                tvValue.text = currentVal.toString()

                btnMinus.setOnClickListener {
                    val prev = if (range is IntProgression) {
                        val list = range.toList()
                        val idx = list.indexOf(currentVal)
                        if (idx > 0) list[idx-1] else currentVal
                    } else {
                        if (currentVal > range.first) currentVal - 1 else currentVal
                    }
                    if (prev != currentVal) {
                        currentVal = prev
                        tvValue.text = currentVal.toString()
                        currentSettingsMap[label] = currentVal
                        item.machineSettings = currentSettingsMap.entries.joinToString("|") { "${it.key}:${it.value}" }
                    }
                }

                btnPlus.setOnClickListener {
                    val next = if (range is IntProgression) {
                        val list = range.toList()
                        val idx = list.indexOf(currentVal)
                        if (idx < list.size - 1) list[idx+1] else currentVal
                    } else {
                        if (currentVal < range.last) currentVal + 1 else currentVal
                    }
                    if (next != currentVal) {
                        currentVal = next
                        tvValue.text = currentVal.toString()
                        currentSettingsMap[label] = currentVal
                        item.machineSettings = currentSettingsMap.entries.joinToString("|") { "${it.key}:${it.value}" }
                    }
                }

                container.addView(row)
            }
        }

        fun showSearchSheet() {
            val sheet = com.google.android.material.bottomsheet.BottomSheetDialog(this@TrainingsplaeneActivity, R.style.CustomBottomSheetDialogTheme)
            val v = layoutInflater.inflate(R.layout.layout_exercise_selection_full, null)
            val rv = v.findViewById<RecyclerView>(R.id.rvExerciseSelectionInSheet)
            val etSearch = v.findViewById<EditText>(R.id.etSearchExerciseInSheet)

            rv.layoutManager = LinearLayoutManager(this@TrainingsplaeneActivity)

            // 1. Temporäre Liste für die Checkbox-Auswahl erstellen
            val tempSelectedNames = items.map { it.originalName }.toMutableSet()

            fun loadExercises(query: String = "") {
                lifecycleScope.launch {
                    val exercises = if (query.isEmpty()) {
                        db.muscleDao().getExercisesForMuscles(activeMuscles).flatMap { it.split(",") }.map { it.trim() }.distinct()
                    } else {
                        db.muscleDao().searchMuscles(query).flatMap { it.exercises.split(",") }.map { it.trim() }.distinct()
                    }

                    rv.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                        inner class SearchVH(itemView: View) : RecyclerView.ViewHolder(itemView) {
                            val tvName = itemView.findViewById<TextView>(R.id.tvExerciseName)
                            val cb = itemView.findViewById<CheckBox>(R.id.cbExercise)
                        }
                        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = SearchVH(LayoutInflater.from(parent.context).inflate(R.layout.item_exercise_selection, parent, false))

                        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                            val name = exercises[position]
                            val searchHolder = holder as SearchVH
                            searchHolder.tvName.text = name

                            // WICHTIG: Listener erst entfernen, dann Checkbox-Status setzen
                            searchHolder.cb.setOnCheckedChangeListener(null)
                            searchHolder.cb.isChecked = tempSelectedNames.contains(name)

                            // Klick auf das ganze Item ändert die Checkbox
                            searchHolder.itemView.setOnClickListener {
                                searchHolder.cb.isChecked = !searchHolder.cb.isChecked
                            }

                            // Wenn die Checkbox ändert, speichern wir das in der temp-Liste
                            searchHolder.cb.setOnCheckedChangeListener { _, isChecked ->
                                if (isChecked) {
                                    tempSelectedNames.add(name)
                                } else {
                                    tempSelectedNames.remove(name)
                                }
                            }
                        }
                        override fun getItemCount() = exercises.size
                    }
                }
            }

            etSearch.addTextChangedListener { loadExercises(it.toString()) }
            loadExercises()

            // 2. Den Button nutzen, um die Auswahl WIRKLICH zu speichern
            val btnDone = v.findViewById<Button>(R.id.btnDoneSelection)
            btnDone?.text = "Auswahl übernehmen" // Text dynamisch anpassen
            btnDone?.setOnClickListener {
                // A) Übungen entfernen, die abgewählt wurden
                items.removeAll { it.originalName !in tempSelectedNames }

                // B) Neue Übungen hinzufügen
                val currentNames = items.map { it.originalName }.toSet()
                tempSelectedNames.forEach { selectedName ->
                    if (selectedName !in currentNames) {
                        // Standardwerte für neue Übungen: 3 Sätze, 12 Reps, 0 kg
                        items.add(EditableExercise(selectedName, "3", "12", "0", "60"))
                    }
                }

                // C) WICHTIG: Den großen Slider-Adapter aktualisieren!
                this@ExerciseSliderAdapter.notifyDataSetChanged()

                sheet.dismiss()
            }

            sheet.setContentView(v)
            sheet.show()
        }

        fun getUpdatedJson() = items.joinToString(";") { 
            val settings = if (it.machineSettings.isNotEmpty()) "[${it.machineSettings}]" else ""
            "${it.originalName}|${it.sets} x ${it.reps} - ${it.weight}kg$settings" 
        }

        inner class ExerciseVH(v: View) : RecyclerView.ViewHolder(v) {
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

            val btnToggleValues = v.findViewById<Button>(R.id.btnToggleValues)
            val btnToggleSettings = v.findViewById<Button>(R.id.btnToggleSettings)
            val layoutValues = v.findViewById<View>(R.id.layoutValues)
            val layoutSettings = v.findViewById<View>(R.id.layoutMachineSettings)
            val containerSettings = v.findViewById<LinearLayout>(R.id.containerSettings)
        }
        inner class AddVH(v: View) : RecyclerView.ViewHolder(v) { val btnAdd = v.findViewById<View>(R.id.btnAddExerciseCircle) }
    }
}