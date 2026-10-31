package com.example.fitnesskindv6

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import com.example.fitnesskindv6.AppDatabase
import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.launch
import java.util.Locale

class ActiveTrainingActivity : AppCompatActivity() {
    private lateinit var db: AppDatabase
    private var totalStartTime: Long = 0
    private var isTrainingRunning = false

    // Wir trennen die Listen: Eine für alle, eine für die aktuell angezeigten
    private var allExercises = mutableListOf<ActiveExerciseAdapter.ActiveExercise>()
    private var displayedExercises = mutableListOf<ActiveExerciseAdapter.ActiveExercise>()

    private lateinit var adapter: ActiveExerciseAdapter
    private var currentExerciseIndex = -1 // Bezieht sich ab sofort auf allExercises!

    private var exerciseTimer: CountDownTimer? = null
    private val totalTimeHandler = Handler(Looper.getMainLooper())
    private lateinit var totalTimeRunnable: Runnable

    private lateinit var tvExerciseCountdown: TextView
    private lateinit var pbExerciseTimer: ProgressBar
    private lateinit var tvTotalDuration: TextView
    private lateinit var pbTotalTimer: ProgressBar
    private lateinit var btnStartNext: Button
    private lateinit var tvTimerLabel: TextView

    // Tab Buttons
    private lateinit var btnTabWarmup: Button
    private lateinit var btnTabExercises: Button
    private lateinit var btnTabCooldown: Button

    private var planId: Int = -1
    private var planName: String = ""
    private var planWarmup: Int = 5
    private var planCooldown: Int = 5
    private var restBasicSeconds: Int = 120
    private var restIsoSeconds: Int = 60

    // Calibration variables
    private var isCalibrating = false
    private var calibrationStep = 0
    private var calibrationStartTime: Long = 0
    private var calibrationResults = mutableListOf<Long>()
    private var setDurationMillis: Long = 60000

    private val trainingReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                "TRAINING_ACTION_NEXT" -> handleNextButtonClick()
                "TRAINING_ACTION_STOP" -> finishTraining()
                "TRAINING_ACTION_PAUSE_RESUME" -> {
                    // Update UI if needed when paused/resumed
                    if (TrainingManager.isPaused) {
                        exerciseTimer?.cancel()
                    } else {
                        // Logic to resume timer if it was a countdown
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_active_training)
        supportActionBar?.hide()

        db = AppDatabase.getDatabase(this)

        tvExerciseCountdown = findViewById(R.id.tvExerciseCountdown)
        pbExerciseTimer = findViewById(R.id.pbExerciseTimer)
        tvTotalDuration = findViewById(R.id.tvTotalDuration)
        pbTotalTimer = findViewById(R.id.pbTotalTimer)
        btnStartNext = findViewById(R.id.btnStartNext)
        tvTimerLabel = findViewById(R.id.tvTimerLabel)

        btnTabWarmup = findViewById(R.id.btnTabWarmup)
        btnTabExercises = findViewById(R.id.btnTabExercises)
        btnTabCooldown = findViewById(R.id.btnTabCooldown)

        planId = intent.getIntExtra("PLAN_ID", -1)
        planName = intent.getStringExtra("PLAN_NAME") ?: "Training"
        
        // --- RESUME LOGIC ---
        if (TrainingManager.isTrainingRunning && (TrainingManager.planId == planId || planId == -1)) {
            // Restore state from Manager
            planId = TrainingManager.planId
            planName = TrainingManager.planName
            allExercises.clear()
            allExercises.addAll(TrainingManager.allExercises)
            currentExerciseIndex = TrainingManager.currentExerciseIndex
            totalStartTime = TrainingManager.totalStartTime
            setDurationMillis = TrainingManager.setDurationMillis
            planWarmup = TrainingManager.planWarmup
            planCooldown = TrainingManager.planCooldown
            isTrainingRunning = true
            
            // UI Update based on restored state
            findViewById<TextView>(R.id.tvActivePlanName).text = planName
            startTotalTimer(true) // Start timer with current offset
            
            if (currentExerciseIndex >= 0) {
                val exercise = allExercises[currentExerciseIndex]
                filterExercises(exercise.type)
                // Note: Countdown needs to be recalculated if we want perfection, 
                // but for now we just show it's running.
            }
        } else {
            findViewById<TextView>(R.id.tvActivePlanName).text = planName
        }
        // ---------------------

        val rvExercises = findViewById<RecyclerView>(R.id.rvActiveExercises)
        rvExercises.layoutManager = LinearLayoutManager(this)
        adapter = ActiveExerciseAdapter(displayedExercises) { exercise ->
            showExerciseInfo(exercise)
        }
        rvExercises.adapter = adapter

        setupDragAndDrop(rvExercises)
        setupTabs()

        lifecycleScope.launch {
            checkFirstTimeAndLoadPlan()
        }

        btnStartNext.setOnClickListener { handleNextButtonClick() }
        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnFinishTraining).setOnClickListener { finishTraining() }

        setupTotalTimerRunnable()
        
        registerReceiver(trainingReceiver, IntentFilter().apply {
            addAction("TRAINING_ACTION_NEXT")
            addAction("TRAINING_ACTION_STOP")
        }, if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) RECEIVER_NOT_EXPORTED else 0)

        startService(Intent(this, TrainingService::class.java).apply {
            action = TrainingService.ACTION_START
            putExtra(TrainingService.EXTRA_PLAN_NAME, planName)
        })
    }

    // --- TAB LOGIK ---
    private fun setupTabs() {
        btnTabWarmup.setOnClickListener { filterExercises(ActiveExerciseAdapter.Type.WARM_UP) }
        btnTabExercises.setOnClickListener { filterExercises(ActiveExerciseAdapter.Type.EXERCISE) }
        btnTabCooldown.setOnClickListener { filterExercises(ActiveExerciseAdapter.Type.COOL_DOWN) }
    }

    private fun filterExercises(type: ActiveExerciseAdapter.Type) {
        // 1. Liste filtern
        displayedExercises.clear()
        displayedExercises.addAll(allExercises.filter { it.type == type })
        adapter.notifyDataSetChanged()

        // 2. Buttons visuell updaten
        updateTabUI(btnTabWarmup, type == ActiveExerciseAdapter.Type.WARM_UP)
        updateTabUI(btnTabExercises, type == ActiveExerciseAdapter.Type.EXERCISE)
        updateTabUI(btnTabCooldown, type == ActiveExerciseAdapter.Type.COOL_DOWN)
    }

    private fun updateTabUI(button: Button, isActive: Boolean) {
        if (isActive) {
            button.setBackgroundColor(Color.parseColor("#FF0000")) // Roter Hintergrund
            button.setTextColor(Color.WHITE)
        } else {
            button.setBackgroundColor(Color.TRANSPARENT)
            button.setTextColor(Color.parseColor("#757575")) // Graue Schrift (Text Secondary)
        }
    }
    // -----------------

    private fun showExerciseInfo(exercise: ActiveExerciseAdapter.ActiveExercise) {
        val bottomSheet = BottomSheetDialog(this)
        val view = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_exercise_info, null)

        view.findViewById<TextView>(R.id.tvBottomSheetName).text = exercise.name
        view.findViewById<TextView>(R.id.tvBottomSheetDescription).text = exercise.description

        val tvSettings = view.findViewById<TextView>(R.id.tvMachineSettings)
        if (!exercise.machineSettings.isNullOrBlank()) {
            tvSettings.visibility = View.VISIBLE
            tvSettings.text = "Einstellungen: ${exercise.machineSettings}"
        } else {
            tvSettings.visibility = View.GONE
        }

        val composeView = view.findViewById<ComposeView>(R.id.composeView)
        exercise.modelPath?.let { path ->
            composeView.setContent {
                MaterialTheme {
                    Text(
                        text = "3D Modell: $path",
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        } ?: run {
            composeView.visibility = View.GONE
        }

        view.findViewById<Button>(R.id.btnCloseBottomSheet).setOnClickListener {
            bottomSheet.dismiss()
        }

        bottomSheet.setContentView(view)
        bottomSheet.show()
    }

    private fun setupDragAndDrop(rv: RecyclerView) {
        val itemTouchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0
        ) {
            override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
                // Wir verschieben hier im adapter, ABER in der Realität muss das auch in 'allExercises' abgebildet werden.
                // Für den simplen Ablauf verschieben wir es hier direkt im Adapter (displayedExercises)
                return adapter.onItemMove(vh.adapterPosition, target.adapterPosition)
            }
            override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) {}
        })
        itemTouchHelper.attachToRecyclerView(rv)
    }

    private suspend fun checkFirstTimeAndLoadPlan() {
        if (isTrainingRunning) return // Already loaded via Resume Logic

        val logs = db.workoutLogDao().getLogsForPlan(planId)
        val plan = db.trainingPlanDao().getPlanById(planId)

        if (plan != null) {
            planWarmup = plan.warmupMinutes
            planCooldown = plan.cooldownMinutes
            restBasicSeconds = plan.restBasicSeconds
            restIsoSeconds = plan.restIsoSeconds
            TrainingManager.restBasicSeconds = plan.restBasicSeconds
            TrainingManager.restIsoSeconds = plan.restIsoSeconds

            val rawExercises = mutableListOf<ActiveExerciseAdapter.ActiveExercise>()

            // 1. Warmup hinzufügen, falls > 0
            if (planWarmup > 0) {
                rawExercises.add(ActiveExerciseAdapter.ActiveExercise("Warm-up", "$planWarmup Min", ActiveExerciseAdapter.Type.WARM_UP, totalSets = 1, modelPath = null))
            }

            // 2. Übungen auslesen
            val planExercises = plan.exercisesJson.split(";").filter { it.isNotBlank() }.map {
                val parts = it.split("|", limit = 2)
                val name = parts[0]
                val statsWithSettings = parts.getOrElse(1) { "" }

                // Maschineneinstellungen extrahieren: "3 x 12 - 60kg [Sitz:3|Polster:2]"
                val settingsRegex = Regex("\\[(.*?)\\]")
                val match = settingsRegex.find(statsWithSettings)
                val machineSettings = match?.groupValues?.get(1)?.replace("|", " | ")
                val cleanStats = statsWithSettings.replace(settingsRegex, "").trim()

                val sets = try {
                    val setsRepsPart = cleanStats.split(" - ").getOrNull(0) ?: ""
                    setsRepsPart.split(" x ").getOrNull(0)?.trim()?.toInt() ?: 1
                } catch (e: Exception) { 1 }

                ActiveExerciseAdapter.ActiveExercise(
                    name = name,
                    stats = cleanStats,
                    type = ActiveExerciseAdapter.Type.EXERCISE,
                    totalSets = sets,
                    modelPath = "models/human_body.glb",
                    machineSettings = machineSettings,
                    isIsolation = isIsolation(name)
                )
            }
            rawExercises.addAll(planExercises)

            // 3. Cooldown hinzufügen, falls > 0
            if (planCooldown > 0) {
                rawExercises.add(ActiveExerciseAdapter.ActiveExercise("Cool-down", "$planCooldown Min", ActiveExerciseAdapter.Type.COOL_DOWN, totalSets = 1, modelPath = null))
            }

            allExercises.clear()
            allExercises.addAll(rawExercises)

            // Standardmäßig den Übungs-Tab öffnen, oder Warmup wenn vorhanden
            if (planWarmup > 0) filterExercises(ActiveExerciseAdapter.Type.WARM_UP)
            else filterExercises(ActiveExerciseAdapter.Type.EXERCISE)

            if (logs.isEmpty()) {
                showFirstTimePopup()
            }
        }
    }

    private fun showFirstTimePopup() {
        AlertDialog.Builder(this)
            .setTitle("Erstes Training")
            .setMessage("Du Trainierst zum ersten mal den Plan $planName. Möchtest du Anpassungen treffen, um den Plan mit deinen Werten anzupassen?")
            .setPositiveButton("Ja") { _, _ -> isCalibrating = true }
            .setNegativeButton("Nein") { _, _ -> isCalibrating = false }
            .setCancelable(false)
            .show()
    }

    private fun handleNextButtonClick() {
        if (isCalibrating && calibrationStep < 5) {
            runCalibrationStep()
            return
        }

        if (!isTrainingRunning) {
            TrainingManager.isTrainingRunning = true
            TrainingManager.planId = planId
            TrainingManager.planName = planName
            TrainingManager.allExercises = allExercises
            TrainingManager.planWarmup = planWarmup
            TrainingManager.planCooldown = planCooldown
            
            startTotalTimer()
            isTrainingRunning = true
            startNextExercise()
            return
        }

        val current = if (currentExerciseIndex in allExercises.indices) allExercises[currentExerciseIndex] else null
        if (current != null && current.type == ActiveExerciseAdapter.Type.EXERCISE && current.currentSet < current.totalSets) {
            startNextSet()
        } else {
            startNextExercise()
        }
        
        // Sync index to Manager
        TrainingManager.currentExerciseIndex = currentExerciseIndex
    }

    private fun runCalibrationStep() {
        when (calibrationStep) {
            0 -> {
                AlertDialog.Builder(this)
                    .setTitle(getString(R.string.calibration_title))
                    .setMessage(getString(R.string.calibration_message))
                    .setPositiveButton("Verstanden") { _, _ ->
                        calibrationStep = 1
                        btnStartNext.text = getString(R.string.test_1_start)
                    }
                    .setCancelable(false)
                    .show()
            }
            1 -> {
                calibrationStartTime = System.currentTimeMillis()
                calibrationStep = 2
                btnStartNext.text = getString(R.string.test_1_done)
                tvExerciseCountdown.text = getString(R.string.measuring)
                pbExerciseTimer.isIndeterminate = true
            }
            2 -> {
                val duration = System.currentTimeMillis() - calibrationStartTime
                calibrationResults.add(duration)
                pbExerciseTimer.isIndeterminate = false
                calibrationStep = 3
                AlertDialog.Builder(this)
                    .setMessage(getString(R.string.calibration_second_test))
                    .setPositiveButton("Start") { _, _ -> btnStartNext.text = getString(R.string.test_2_start) }
                    .setCancelable(false)
                    .show()
            }
            3 -> {
                calibrationStartTime = System.currentTimeMillis()
                calibrationStep = 4
                btnStartNext.text = getString(R.string.test_2_done)
                tvExerciseCountdown.text = getString(R.string.measuring)
                pbExerciseTimer.isIndeterminate = true
            }
            4 -> {
                val duration = System.currentTimeMillis() - calibrationStartTime
                calibrationResults.add(duration)
                pbExerciseTimer.isIndeterminate = false

                val avg = calibrationResults.average().toLong()
                val avgSec = avg / 1000

                AlertDialog.Builder(this)
                    .setTitle(getString(R.string.calibration_result_title))
                    .setMessage(getString(R.string.calibration_result_message, avgSec))
                    .setPositiveButton("Ja") { _, _ ->
                        setDurationMillis = avg
                        isCalibrating = false
                        calibrationStep = 5
                        btnStartNext.text = getString(R.string.training_start_now)
                        Toast.makeText(this, "Werte übernommen!", Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton("Wiederholen") { _, _ ->
                        calibrationResults.clear()
                        calibrationStep = 1
                        btnStartNext.text = getString(R.string.test_1_start)
                    }
                    .setCancelable(false)
                    .show()
            }
        }
    }

    private fun startNextExercise() {
        if (currentExerciseIndex >= 0) {
            allExercises[currentExerciseIndex].isActive = false
            allExercises[currentExerciseIndex].isCompleted = true
            allExercises[currentExerciseIndex].progress = 100
        }

        currentExerciseIndex++

        if (currentExerciseIndex < allExercises.size) {
            val exercise = allExercises[currentExerciseIndex]
            exercise.isActive = true
            TrainingManager.currentExerciseIndex = currentExerciseIndex

            // Wechsel automatisch in den richtigen Tab!
            filterExercises(exercise.type)

            when (exercise.type) {
                ActiveExerciseAdapter.Type.WARM_UP -> {
                    tvTimerLabel.text = getString(R.string.warmup_label)
                    startExerciseCountdown(planWarmup * 60)
                }
                ActiveExerciseAdapter.Type.EXERCISE -> {
                    exercise.currentSet = 1
                    updateExerciseProgress(exercise)
                    tvTimerLabel.text = getString(R.string.set_label, 1)
                    startExerciseCountdown((setDurationMillis / 1000).toInt())
                }
                ActiveExerciseAdapter.Type.COOL_DOWN -> {
                    tvTimerLabel.text = getString(R.string.cooldown_label)
                    startExerciseCountdown(planCooldown * 60)
                }
            }

            btnStartNext.text = getString(R.string.next_step)
        } else {
            btnStartNext.visibility = View.GONE
            Toast.makeText(this, getString(R.string.training_finished), Toast.LENGTH_SHORT).show()
        }
    }

    private fun startNextSet() {
        if (currentExerciseIndex !in allExercises.indices) return
        val exercise = allExercises[currentExerciseIndex]
        
        if (!TrainingManager.isResting) {
            // Start Rest Period
            TrainingManager.isResting = true
            tvTimerLabel.text = "Satzpause"
            val isIso = isIsolation(exercise.name)
            val restTime = if (isIso) restIsoSeconds else restBasicSeconds
            
            // Log for verification
            android.util.Log.d("ActiveTraining", "Starting rest: ${if(isIso) "Isolation" else "Basic"} - ${restTime}s")

            startExerciseCountdown(restTime)
            btnStartNext.text = "Pause überspringen"
        } else {
            // Finish Rest, Start Next Set
            TrainingManager.isResting = false
            exercise.currentSet++
            updateExerciseProgress(exercise)
            tvTimerLabel.text = getString(R.string.set_label, exercise.currentSet)
            startExerciseCountdown((setDurationMillis / 1000).toInt())
            btnStartNext.text = getString(R.string.next_step)
        }
        adapter.notifyDataSetChanged()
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

    private fun updateExerciseProgress(exercise: ActiveExerciseAdapter.ActiveExercise) {
        if (exercise.type == ActiveExerciseAdapter.Type.EXERCISE) {
            exercise.progress = (exercise.currentSet.toFloat() / exercise.totalSets.toFloat() * 100).toInt()
        }
    }

    private fun startExerciseCountdown(seconds: Int) {
        exerciseTimer?.cancel()
        pbExerciseTimer.max = seconds
        
        TrainingManager.currentSectionStartTime = System.currentTimeMillis()
        TrainingManager.currentSectionDurationMillis = (seconds * 1000).toLong()

        exerciseTimer = object : CountDownTimer((seconds * 1000).toLong(), 1000) {
            override fun onTick(millisUntilFinished: Long) {
                val secLeft = (millisUntilFinished / 1000).toInt()
                tvExerciseCountdown.text = String.format(Locale.GERMAN, "%02d:%02d", secLeft / 60, secLeft % 60)
                pbExerciseTimer.progress = secLeft

                val exercise = allExercises[currentExerciseIndex]
                if (exercise.type != ActiveExerciseAdapter.Type.EXERCISE) {
                    exercise.progress = ((seconds - secLeft).toFloat() / seconds * 100).toInt()
                    // UI updaten, wenn die Übung gerade sichtbar ist
                    if (displayedExercises.contains(exercise)) {
                        adapter.notifyItemChanged(displayedExercises.indexOf(exercise))
                    }
                }
            }

            override fun onFinish() {
                tvExerciseCountdown.text = "00:00"
                pbExerciseTimer.progress = 0
                
                if (TrainingManager.isResting) {
                    TrainingManager.isResting = false
                    val exercise = allExercises[currentExerciseIndex]
                    exercise.currentSet++
                    updateExerciseProgress(exercise)
                    tvTimerLabel.text = getString(R.string.set_label, exercise.currentSet)
                    startExerciseCountdown((setDurationMillis / 1000).toInt())
                    btnStartNext.text = getString(R.string.next_step)
                    adapter.notifyDataSetChanged()
                    return
                }

                val current = if (currentExerciseIndex in allExercises.indices) allExercises[currentExerciseIndex] else null
                if (current != null && current.type == ActiveExerciseAdapter.Type.EXERCISE && current.currentSet < current.totalSets) {
                    btnStartNext.text = getString(R.string.start_next_set)
                } else {
                    btnStartNext.text = getString(R.string.start_next_exercise)
                }

                showExerciseFinishedDialog()
            }
        }.start()
    }

    private fun showExerciseFinishedDialog() {
        val exercise = allExercises[currentExerciseIndex]
        val message = if (exercise.type == ActiveExerciseAdapter.Type.EXERCISE)
            getString(R.string.set_finished, exercise.currentSet) else getString(R.string.exercise_finished, exercise.name)

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.done_title))
            .setMessage(message)
            .setPositiveButton("OK") { dialog, _ -> dialog.dismiss() }
            .setCancelable(false)
            .show()
    }

    private fun setupTotalTimerRunnable() {
        totalTimeRunnable = object : Runnable {
            override fun run() {
                val elapsedMillis = TrainingManager.getElapsedTotalTime()
                val elapsedSeconds = (elapsedMillis / 1000)
                val seconds = elapsedSeconds % 60
                val minutes = (elapsedSeconds / 60) % 60
                val hours = (elapsedSeconds / 3600)

                if (hours > 0) {
                    tvTotalDuration.text = String.format(Locale.GERMAN, "%d:%02d:%02d", hours, minutes, seconds)
                } else {
                    tvTotalDuration.text = String.format(Locale.GERMAN, "%02d:%02d", minutes, seconds)
                }

                val maxSeconds = 180 * 60
                val progress = (elapsedSeconds.toFloat() / maxSeconds * 100).toInt()
                pbTotalTimer.progress = progress.coerceAtMost(100)

                totalTimeHandler.postDelayed(this, 1000)
            }
        }
    }

    private fun startTotalTimer(isResuming: Boolean = false) {
        if (!isResuming) totalStartTime = System.currentTimeMillis()
        TrainingManager.totalStartTime = totalStartTime
        totalTimeHandler.post(totalTimeRunnable)
    }

    private fun finishTraining() {
        TrainingManager.reset()
        stopService(Intent(this, TrainingService::class.java))
        totalTimeHandler.removeCallbacks(totalTimeRunnable)
        exerciseTimer?.cancel()

        val endTime = System.currentTimeMillis()
        val durationMinutes = ((endTime - totalStartTime) / 60000).toInt()

        val exercisesJson = allExercises.filter { it.isCompleted }.joinToString(";") { 
            val settingsPart = if (!it.machineSettings.isNullOrBlank()) " [${it.machineSettings!!.replace(" | ", "|")}]" else ""
            "${it.name}|${it.stats}$settingsPart" 
        }

        var totalVolume = 0.0
        allExercises.filter { it.isCompleted && it.type == ActiveExerciseAdapter.Type.EXERCISE }.forEach { ex ->
            try {
                val weightRegex = "(\\d+[,.]?\\d*)\\s*kg".toRegex(RegexOption.IGNORE_CASE)
                val weightMatch = weightRegex.find(ex.stats)
                val weight = weightMatch?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull() ?: 0.0

                val setsRepsRegex = "(\\d+)\\s*x\\s*(\\d+)".toRegex()
                val setsRepsMatch = setsRepsRegex.find(ex.stats)

                val sets = setsRepsMatch?.groupValues?.get(1)?.toIntOrNull() ?: ex.totalSets
                val reps = setsRepsMatch?.groupValues?.get(2)?.toIntOrNull() ?: 0

                totalVolume += weight * sets * reps
            } catch (e: Exception) {
            }
        }

        lifecycleScope.launch {
            db.workoutLogDao().insertLog(WorkoutLogEntity(
                planId = planId,
                planName = planName,
                date = endTime,
                durationMinutes = durationMinutes,
                totalVolume = totalVolume,
                exercisesCompletedJson = exercisesJson
            ))
            runOnUiThread {
                Toast.makeText(this@ActiveTrainingActivity, getString(R.string.training_saved), Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(trainingReceiver)
        } catch (e: Exception) {}
        totalTimeHandler.removeCallbacks(totalTimeRunnable)
        exerciseTimer?.cancel()
    }
}