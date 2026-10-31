package com.example.fitnesskindv6

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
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
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.button.MaterialButton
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

            // Nutze die Parse-Logik, statt einer leeren Liste
            val exerciseList = parseExercises(plan.exercisesJson)
            val currentMuscles = plan.musclesJson.split(", ").filter { it.isNotBlank() }.toMutableList()

            // Warm up / Cool down / Satzpausen
            var warmVal = plan.warmupMinutes
            var coolVal = plan.cooldownMinutes
            var restBasicVal = plan.restBasicSeconds
            var restIsoVal = plan.restIsoSeconds
            
            val tvWarm = view.findViewById<TextView>(R.id.tvWarmValue)
            val tvCool = view.findViewById<TextView>(R.id.tvCoolValue)
            val tvRestBasic = view.findViewById<TextView>(R.id.tvRestBasicValue)
            val tvRestIso = view.findViewById<TextView>(R.id.tvRestIsoValue)
            val tvExCount = view.findViewById<TextView>(R.id.tvExerciseCount)

            fun updateCount() {
                tvExCount?.text = "${exerciseList.size} Übungen"
            }
            updateCount()
            
            tvWarm?.text = warmVal.toString()
            tvCool?.text = coolVal.toString()
            tvRestBasic?.text = restBasicVal.toString()
            tvRestIso?.text = restIsoVal.toString()

            view.findViewById<View>(R.id.btnWarmPlus)?.setOnClickListener { warmVal++; tvWarm?.text = warmVal.toString() }
            view.findViewById<View>(R.id.btnWarmMinus)?.setOnClickListener { if(warmVal > 0) warmVal--; tvWarm?.text = warmVal.toString() }
            view.findViewById<View>(R.id.btnCoolPlus)?.setOnClickListener { coolVal++; tvCool?.text = coolVal.toString() }
            view.findViewById<View>(R.id.btnCoolMinus)?.setOnClickListener { if(coolVal > 0) coolVal--; tvCool?.text = coolVal.toString() }
            
            view.findViewById<View>(R.id.btnRestBasicPlus)?.setOnClickListener { restBasicVal += 5; tvRestBasic?.text = restBasicVal.toString() }
            view.findViewById<View>(R.id.btnRestBasicMinus)?.setOnClickListener { if(restBasicVal > 5) restBasicVal -= 5; tvRestBasic?.text = restBasicVal.toString() }
            view.findViewById<View>(R.id.btnRestIsoPlus)?.setOnClickListener { restIsoVal += 5; tvRestIso?.text = restIsoVal.toString() }
            view.findViewById<View>(R.id.btnRestIsoMinus)?.setOnClickListener { if(restIsoVal > 5) restIsoVal -= 5; tvRestIso?.text = restIsoVal.toString() }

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
            rvSlider?.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
            val sliderAdapter = ExerciseSliderAdapter(exerciseList, currentMuscles) {
                updateCount()
            }
            rvSlider?.adapter = sliderAdapter
            
            // SnapHelper hinzufügen
            val snapHelper = LinearSnapHelper()
            snapHelper.attachToRecyclerView(rvSlider)

            // Plus Button für Übungen
            view.findViewById<ImageButton>(R.id.btnAddExercise)?.setOnClickListener {
                sliderAdapter.showSearchSheet {
                    updateCount()
                }
            }

            view.findViewById<Button>(R.id.btnSaveEdits)?.setOnClickListener {
                lifecycleScope.launch {
                    val updated = plan.copy(
                        name = etPlanName?.text?.toString() ?: plan.name,
                        isSubscribed = swSub?.isChecked ?: true,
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

            view.findViewById<Button>(R.id.btnReset)?.setOnClickListener {
                plan.originalJson?.let { original ->
                    exerciseList.clear()
                    exerciseList.addAll(parseExercises(original))
                    sliderAdapter.notifyDataSetChanged()
                    updateCount()
                    
                    warmVal = 5
                    coolVal = 5
                    restBasicVal = 120
                    restIsoVal = 60
                    tvWarm?.text = "5"
                    tvCool?.text = "5"
                    tvRestBasic?.text = "120"
                    tvRestIso?.text = "60"
                    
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
            val btnSubscribeAction = view.findViewById<ImageButton>(R.id.btnSubscribeAction)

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
                     val muscles = plan.musclesJson.split(";").find { it.startsWith(name, true) }
                        ?.substringAfter("|") ?: "Allgemeine Stärkung"
                     muscles
                }
                
                if (isExerciseMode) {
                    addInfoRow(container, name, info, color)
                } else {
                    // In der Muskel-Übersicht: Muskeln zeigen, nicht Übungsnamen
                    addInfoRow(container, info, name, color)
                }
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
                setBackgroundColor(0xFF1A1A1A.toInt())
                setTextColor(Color.WHITE)
                strokeColor = ColorStateList.valueOf(Color.RED)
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
                
                h.tvSets.text = item.sets
                h.tvReps.text = item.reps
                h.tvWeight.text = getString(R.string.create_plan_kg_format, item.weight)

                h.btnRemove.setOnClickListener {
                    items.removeAt(p)
                    notifyDataSetChanged()
                    onItemsChanged()
                }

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

        fun showSearchSheet(onChanged: () -> Unit = {}) {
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
                            
                            val isIso = isIsolation(name)
                            val tag = if (isIso) getString(R.string.create_plan_exercise_tag_isolation) else getString(R.string.create_plan_exercise_tag_compound)
                            searchHolder.tvName.text = getString(R.string.create_plan_exercise_name_with_tag, name, tag)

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
                onChanged()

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
            val btnRemove = v.findViewById<View>(R.id.btnRemoveExercise)
        }
        inner class AddVH(v: View) : RecyclerView.ViewHolder(v) { val btnAdd = v.findViewById<View>(R.id.btnAddExerciseCircle) }
    }
}