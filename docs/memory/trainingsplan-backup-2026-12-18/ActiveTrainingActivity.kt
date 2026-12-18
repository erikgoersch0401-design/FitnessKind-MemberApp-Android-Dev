package com.example.fitnesskindv6

import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.transition.TransitionManager
import android.transition.AutoTransition
import android.view.animation.AccelerateDecelerateInterpolator
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.google.gson.Gson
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
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import kotlinx.coroutines.launch
import java.util.Locale

class ActiveTrainingActivity : AppCompatActivity() {
    private lateinit var db: AppDatabase
    private var totalStartTime: Long = 0
    private var isTrainingRunning = false
    private lateinit var adapter: ActiveExerciseAdapter
    private val allExercises = mutableListOf<ActiveExerciseAdapter.ActiveExercise>()
    private val displayedExercises = mutableListOf<ActiveExerciseAdapter.ActiveExercise>()

    private var planId: Long = -1L
    private var planWarmup: Int = 0
    private var planCooldown: Int = 0
    private var restBasicSeconds: Int = 90
    private var restIsoSeconds: Int = 60

    private var currentExerciseIndex = -1
    private var exerciseTimer: CountDownTimer? = null
    private var totalTimerHandler = Handler(Looper.getMainLooper())
    private lateinit var totalTimerRunnable: Runnable

    private lateinit var tvExerciseCountdown: TextView
    private lateinit var pbExerciseTimer: ProgressBar
    private lateinit var tvTotalDuration: TextView
    private lateinit var pbTotalTimer: ProgressBar
    private lateinit var btnStartNext: LinearLayout
    private lateinit var ivStartNextIcon: ImageView
    private lateinit var tvStartNextLabel: TextView
    private lateinit var tvTimerLabel: TextView
    private lateinit var tvActiveSubtitle: TextView

    private val CHANNEL_ID = "workout_channel"
    private val NOTIFICATION_ID = 101

    private enum class TabMode { WARMUP, EXERCISES, COOLDOWN, TOTAL }
    private var currentTabMode = TabMode.TOTAL

    private var plan: TrainingPlanEntity? = null
    private var testModeActive = false
    private var testSetCount = 0
    private var testTotalDurationMs = 0L
    private var averageSetDurationMs = 0L
    private var autoAdvanceEnabled: Boolean = false
    private var isAutoAdvanceCalibrationActive: Boolean = false
    private var autoAdvanceHandler = Handler(Looper.getMainLooper())
    private var autoAdvanceRunnable: Runnable? = null

    private val switcher = PlanInfoSwitcher(
        onSwitch = { slideIndex -> updateUIForSlide(slideIndex) },
        getDelay = { slideIndex -> calculateDelay(slideIndex) }
    )
    private val slides = mutableListOf<Int>() // 0=Stats, 1=Settings, 2=Muscles, 3=Description

    private lateinit var itemTouchHelper: ItemTouchHelper

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_active_training)
        createNotificationChannel()
        db = AppDatabase.getDatabase(this)
        planId = intent.getLongExtra("PLAN_ID", -1L)

        val filter = IntentFilter("ACTION_WORKOUT_NEXT")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(workoutReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(workoutReceiver, filter)
        }

        tvExerciseCountdown = findViewById(R.id.tvExerciseCountdown)
        pbExerciseTimer = findViewById(R.id.pbExerciseTimer)
        tvTotalDuration = findViewById(R.id.tvTotalDuration)
        pbTotalTimer = findViewById(R.id.pbTotalTimer)
        btnStartNext = findViewById(R.id.btnStartNext)
        ivStartNextIcon = findViewById(R.id.ivStartNextIcon)
        tvStartNextLabel = findViewById(R.id.tvStartNextLabel)
        tvTimerLabel = findViewById(R.id.tvTimerLabel)
        tvActiveSubtitle = findViewById(R.id.tvActiveSubtitle)

        val drawerLayout = findViewById<androidx.drawerlayout.widget.DrawerLayout>(R.id.drawerLayout)
        val btnOpenDrawer = findViewById<View>(R.id.btnOpenDrawer)
        val timersContainer = findViewById<View>(R.id.timersContainer)

        btnOpenDrawer.setOnClickListener {
            drawerLayout.openDrawer(GravityCompat.START)
        }

        timersContainer?.setOnClickListener {
            drawerLayout.openDrawer(GravityCompat.START)
        }

        val rv = findViewById<RecyclerView>(R.id.rvActiveExercises)
        rv.layoutManager = LinearLayoutManager(this)
        
        adapter = ActiveExerciseAdapter(
            exercises = displayedExercises,
            onInfoClick = { exercise -> showExerciseInfo(exercise) },
            onDragStart = { viewHolder -> itemTouchHelper.startDrag(viewHolder) }
        )
        rv.adapter = adapter

        btnStartNext.setOnClickListener { handleStartNext() }
        findViewById<LinearLayout>(R.id.btnFinishTraining).setOnClickListener { finishWorkout() }
        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        findViewById<Button>(R.id.btnTabWarmup).setOnClickListener { switchTab(TabMode.WARMUP) }
        findViewById<Button>(R.id.btnTabExercises).setOnClickListener { switchTab(TabMode.EXERCISES) }
        findViewById<Button>(R.id.btnTabCooldown).setOnClickListener { switchTab(TabMode.COOLDOWN) }
        findViewById<Button>(R.id.btnTabTotal).setOnClickListener { switchTab(TabMode.TOTAL) }

        val planName = intent.getStringExtra("PLAN_NAME") ?: "Training"
        findViewById<TextView>(R.id.tvActivePlanName).text = planName

        if (intent.getBooleanExtra("START_CALIBRATION", false)) {
            isAutoAdvanceCalibrationActive = true
            testModeActive = true
        }

        if (TrainingManager.isTrainingRunning && TrainingManager.planId == planId) {
            restoreTrainingState()
        } else {
            TrainingManager.reset()
            TrainingManager.planId = planId
            TrainingManager.planName = planName
            lifecycleScope.launch {
                checkFirstTimeAndLoadPlan()
            }
        }
        setupDragAndDrop(rv)
        setupTotalTimer()
    }

    private fun restoreTrainingState() {
        allExercises.clear()
        allExercises.addAll(TrainingManager.allExercises)
        isTrainingRunning = TrainingManager.isTrainingRunning
        totalStartTime = TrainingManager.totalStartTime
        
        filterExercises()
        
        if (TrainingManager.currentExerciseIndex != -1) {
            val currentExercise = allExercises.getOrNull(TrainingManager.currentExerciseIndex)
            if (currentExercise != null) {
                currentExerciseIndex = displayedExercises.indexOf(currentExercise)
                if (currentExerciseIndex != -1) {
                    // Update UI for current exercise but don't restart logic
                    updateUIForExercise(currentExerciseIndex)
                    
                    // Restore timer if it was running
                    if (TrainingManager.currentSectionStartTime > 0) {
                        val elapsed = (System.currentTimeMillis() - TrainingManager.currentSectionStartTime)
                        val remaining = TrainingManager.currentSectionDurationMillis - elapsed
                        if (remaining > 0) {
                            startCountDown(remaining) {
                                moveToNextExerciseOrSet()
                            }
                        }
                    }
                }
            }
        }
        
        if (isTrainingRunning) {
            totalTimerHandler.post(totalTimerRunnable)
            if (slides.size > 1) switcher.start()
        }
    }

    private fun updateUIForExercise(index: Int) {
        val exercise = displayedExercises[index]
        val resolvedColor = ContextCompat.getColor(this, when (exercise.type) {
            ActiveExerciseAdapter.Type.WARM_UP -> R.color.active_green
            ActiveExerciseAdapter.Type.EXERCISE -> R.color.status_yellow
            ActiveExerciseAdapter.Type.COOL_DOWN -> R.color.inactive_red
            ActiveExerciseAdapter.Type.REST -> R.color.rest_blue
        })
        pbExerciseTimer.progressTintList = android.content.res.ColorStateList.valueOf(resolvedColor)
        tvExerciseCountdown.setTextColor(resolvedColor)

        if (exercise.type == ActiveExerciseAdapter.Type.EXERCISE) {
            tvTimerLabel.text = "Satz ${exercise.currentSet}"
            tvStartNextLabel.text = "Satz beenden"
        } else if (exercise.type == ActiveExerciseAdapter.Type.REST) {
            tvTimerLabel.text = "Satzpause"
            tvStartNextLabel.text = "Überspringen"
        } else {
            tvTimerLabel.text = exercise.name
            tvStartNextLabel.text = "Abschließen"
        }
        adapter.notifyDataSetChanged()
    }

    private fun calculateDelay(slideIndex: Int): Long {
        val slideType = slides.getOrNull(slideIndex) ?: 0
        return when (slideType) {
            3 -> { // Description
                val length = plan?.description?.length ?: 0
                (length * 100L).coerceIn(5000L, 20000L)
            }
            else -> 5000L
        }
    }

    private fun updateUIForSlide(slideIndex: Int) {
        val slideType = slides.getOrNull(slideIndex) ?: 0
        tvActiveSubtitle.visibility = View.GONE
        
        allExercises.forEach { ex ->
            ex.displayedStats = when (slideType) {
                0 -> ex.baseStats
                1 -> if (!ex.machineSettings.isNullOrBlank()) ex.machineSettings else ex.baseStats
                2 -> plan?.musclesJson?.replace(",", " | ")
                3 -> plan?.description
                4 -> if (!ex.note.isNullOrBlank()) ex.note else ex.baseStats
                else -> ex.baseStats
            }
        }
        adapter.notifyDataSetChanged()
    }

    private fun setupTotalTimer() {
        totalStartTime = System.currentTimeMillis()
        totalTimerRunnable = object : Runnable {
            override fun run() {
                val elapsed = System.currentTimeMillis() - totalStartTime
                val seconds = (elapsed / 1000) % 60
                val minutes = (elapsed / (1000 * 60)) % 60
                val hours = (elapsed / (1000 * 60 * 60))
                tvTotalDuration.text = String.format(Locale.getDefault(), "%02d:%02d:%02d", hours, minutes, seconds)
                totalTimerHandler.postDelayed(this, 1000)
            }
        }
    }

    private fun handleStartNext() {
        autoAdvanceRunnable?.let { autoAdvanceHandler.removeCallbacks(it) }
        
        if (!isTrainingRunning) {
            isTrainingRunning = true
            totalTimerHandler.post(totalTimerRunnable)
            moveToNextExerciseOrSet()
            if (slides.size > 1) switcher.start()
            return
        }

        val currentAbsIndex = if (currentExerciseIndex == -1) -1 else {
            val currentItem = displayedExercises.getOrNull(currentExerciseIndex)
            allExercises.indexOf(currentItem)
        }
        val current = if (currentAbsIndex != -1) allExercises[currentAbsIndex] else null

        // If a timer is running (Rest, Warm-up, Cool-down)
        if (exerciseTimer != null) {
            exerciseTimer?.cancel()
            exerciseTimer = null
            
            if (current != null && tvTimerLabel.text == "Pause") {
                // Finish rest period manually
                current.currentSet++
                tvTimerLabel.text = "Satz ${current.currentSet}"
                tvStartNextLabel.text = "Satz beenden"
                ivStartNextIcon.setImageResource(android.R.drawable.ic_media_play)
                if (testModeActive) {
                    setStartTime = System.currentTimeMillis()
                } else if (autoAdvanceEnabled && averageSetDurationMs > 0) {
                    startAutoAdvanceTimer()
                }
                adapter.notifyItemChanged(currentExerciseIndex)
                return 
            }
            // If it was Warm-up or Cool-down, just fall through to moveToNextExerciseOrSet
        }

        if (current != null && current.type == ActiveExerciseAdapter.Type.EXERCISE && tvTimerLabel.text.toString().startsWith("Satz")) {
            current.completedSets++
            
            if (testModeActive) {
                val setDuration = System.currentTimeMillis() - setStartTime
                testTotalDurationMs += setDuration
                testSetCount++
            }
        }

        moveToNextExerciseOrSet()
    }

    private var setStartTime = 0L

    private fun moveToNextExerciseOrSet() {
        // Find current absolute index
        val currentAbsIndex = if (currentExerciseIndex == -1) -1 else {
            val currentItem = displayedExercises.getOrNull(currentExerciseIndex)
            allExercises.indexOf(currentItem)
        }

        if (currentAbsIndex == -1) {
            startExerciseAbs(0)
        } else {
            val current = allExercises[currentAbsIndex]
            if (current.type == ActiveExerciseAdapter.Type.REST) {
                current.isActive = false
                current.isCompleted = true
                current.progress = 100
                val nextIndex = currentAbsIndex + 1
                if (nextIndex < allExercises.size) {
                    startExerciseAbs(nextIndex)
                } else {
                    finishWorkout()
                }
            } else if (current.type == ActiveExerciseAdapter.Type.EXERCISE) {
                if (current.currentSet < current.totalSets) {
                    startRestPeriod(current)
                } else {
                    current.isActive = false
                    current.isCompleted = true
                    current.progress = 100
                    
                    val nextIndex = currentAbsIndex + 1
                    if (nextIndex < allExercises.size) {
                        startExerciseAbs(nextIndex)
                    } else {
                        finishWorkout()
                    }
                }
            } else {
                current.isActive = false
                current.isCompleted = true
                current.progress = 100

                val nextIndex = currentAbsIndex + 1
                if (nextIndex < allExercises.size) {
                    startExerciseAbs(nextIndex)
                } else {
                    finishWorkout()
                }
            }
        }
    }

    private fun startExerciseAbs(absIndex: Int) {
        val exercise = allExercises[absIndex]
        
        // Ensure UI reflects the correct state if filtered
        if (currentTabMode != TabMode.TOTAL) {
            val targetMode = when (exercise.type) {
                ActiveExerciseAdapter.Type.WARM_UP -> TabMode.WARMUP
                ActiveExerciseAdapter.Type.EXERCISE -> TabMode.EXERCISES
                ActiveExerciseAdapter.Type.COOL_DOWN -> TabMode.COOLDOWN
                ActiveExerciseAdapter.Type.REST -> TabMode.EXERCISES
            }
            if (currentTabMode != targetMode) {
                switchTab(targetMode)
            }
        }
        
        currentExerciseIndex = displayedExercises.indexOf(exercise)
        if (currentExerciseIndex != -1) {
            startExercise(currentExerciseIndex)
        }
    }

    private fun startExercise(index: Int) {
        val exercise = displayedExercises[index]
        exercise.isActive = true

        val indicatorColor = when (exercise.type) {
            ActiveExerciseAdapter.Type.WARM_UP -> R.color.active_green
            ActiveExerciseAdapter.Type.EXERCISE -> R.color.status_yellow
            ActiveExerciseAdapter.Type.COOL_DOWN -> R.color.inactive_red
            ActiveExerciseAdapter.Type.REST -> R.color.rest_blue
        }
        val resolvedColor = ContextCompat.getColor(this, indicatorColor)
        pbExerciseTimer.progressTintList = android.content.res.ColorStateList.valueOf(resolvedColor)
        tvExerciseCountdown.setTextColor(resolvedColor)

        if (exercise.type == ActiveExerciseAdapter.Type.EXERCISE) {
            exercise.currentSet = 1
            tvTimerLabel.text = "Satz 1"
            tvStartNextLabel.text = "Satz beenden"
            ivStartNextIcon.setImageResource(android.R.drawable.ic_media_play) 
            
            if (testModeActive) {
                setStartTime = System.currentTimeMillis()
                val remaining = 3 - testSetCount
                if (remaining > 0) {
                    Toast.makeText(this, "Test: Noch $remaining Sätze bis zur Ermittlung.", Toast.LENGTH_SHORT).show()
                }
            } else if (autoAdvanceEnabled && averageSetDurationMs > 0) {
                startAutoAdvanceTimer()
            }
        } else if (exercise.type == ActiveExerciseAdapter.Type.REST) {
            tvTimerLabel.text = "Satzpause"
            tvStartNextLabel.text = "Überspringen"
            ivStartNextIcon.setImageResource(android.R.drawable.ic_media_play)

            val restSeconds = try { exercise.baseStats.replace("s", "").trim().toLong() } catch(e: Exception) { 90L }
            startCountDown(restSeconds * 1000L) {
                moveToNextExerciseOrSet()
            }
        } else {
            tvTimerLabel.text = exercise.name
            tvStartNextLabel.text = "Abschließen"
            ivStartNextIcon.setImageResource(android.R.drawable.ic_media_play)
            
            // For Warm-up/Cool-down we could start a timer based on minutes
            val durationMs = if (exercise.type == ActiveExerciseAdapter.Type.WARM_UP) planWarmup * 60000L else planCooldown * 60000L
            if (durationMs > 0) {
                startCountDown(durationMs) {
                    moveToNextExerciseOrSet()
                }
            }
        }
        adapter.notifyDataSetChanged()
        findViewById<RecyclerView>(R.id.rvActiveExercises).scrollToPosition(index)
        updateNotification()
    }

    private fun startRestPeriod(exercise: ActiveExerciseAdapter.ActiveExercise) {
        val restSeconds = if (exercise.isIsolation) restIsoSeconds else restBasicSeconds
        tvTimerLabel.text = "Pause"
        tvStartNextLabel.text = "Überspringen"
        
        // Update timer color to blue for rest period
        val blueColor = ContextCompat.getColor(this, R.color.rest_blue)
        pbExerciseTimer.progressTintList = android.content.res.ColorStateList.valueOf(blueColor)
        tvExerciseCountdown.setTextColor(blueColor)
        
        startCountDown(restSeconds * 1000L) {
            exercise.currentSet++
            tvTimerLabel.text = "Satz ${exercise.currentSet}"
            tvStartNextLabel.text = "Satz beenden"
            
            // Revert timer color to yellow for the next set
            val yellowColor = ContextCompat.getColor(this, R.color.status_yellow)
            pbExerciseTimer.progressTintList = android.content.res.ColorStateList.valueOf(yellowColor)
            tvExerciseCountdown.setTextColor(yellowColor)

            if (testModeActive) {
                setStartTime = System.currentTimeMillis()
            } else if (autoAdvanceEnabled && averageSetDurationMs > 0) {
                startAutoAdvanceTimer()
            }
            adapter.notifyItemChanged(currentExerciseIndex)
        }
    }

    private fun startAutoAdvanceTimer() {
        autoAdvanceRunnable?.let { autoAdvanceHandler.removeCallbacks(it) }
        autoAdvanceRunnable = Runnable {
            if (isTrainingRunning && !testModeActive && autoAdvanceEnabled) {
                handleStartNext()
            }
        }
        // Safety: ensure averageSetDurationMs is reasonable
        val delay = if (averageSetDurationMs > 5000) averageSetDurationMs else 45000L
        autoAdvanceHandler.postDelayed(autoAdvanceRunnable!!, delay)
    }

    private fun startCountDown(millis: Long, onFinish: () -> Unit) {
        exerciseTimer?.cancel()
        val totalSeconds = (millis / 1000).toInt()
        pbExerciseTimer.max = totalSeconds
        pbExerciseTimer.progress = 0
        
        exerciseTimer = object : CountDownTimer(millis, 1000) {
            override fun onTick(millisUntilFinished: Long) {
                val secondsRemaining = (millisUntilFinished / 1000).toInt()
                tvExerciseCountdown.text = String.format(Locale.getDefault(), "%02d:%02d", secondsRemaining / 60, secondsRemaining % 60)
                // Fill up the progress bar
                pbExerciseTimer.progress = totalSeconds - secondsRemaining
                updateNotification()
            }

            override fun onFinish() {
                tvExerciseCountdown.text = "00:00"
                pbExerciseTimer.progress = totalSeconds
                onFinish()
            }
        }.start()
    }

    private val workoutReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == "ACTION_WORKOUT_NEXT") {
                handleStartNext()
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "Training Status"
            val importance = NotificationManager.IMPORTANCE_LOW
            val channel = NotificationChannel(CHANNEL_ID, name, importance)
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun updateNotification() {
        val currentAbsIndex = if (currentExerciseIndex == -1) -1 else {
            val currentItem = displayedExercises.getOrNull(currentExerciseIndex)
            allExercises.indexOf(currentItem)
        }
        val exercise = if (currentAbsIndex != -1) allExercises[currentAbsIndex] else null
        
        val contentTitle = exercise?.name ?: "Training aktiv"
        val contentText = if (tvTimerLabel.text == "Pause" || (exercise != null && exercise.type == ActiveExerciseAdapter.Type.REST)) {
            "Pause: ${tvExerciseCountdown.text}"
        } else if (exercise?.type == ActiveExerciseAdapter.Type.EXERCISE) {
            "Satz ${exercise.currentSet} / ${exercise.totalSets}"
        } else {
            tvExerciseCountdown.text
        }

        val intent = Intent(this, ActiveTrainingActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)

        val nextIntent = Intent("ACTION_WORKOUT_NEXT")
        val nextPendingIntent = PendingIntent.getBroadcast(this, 1, nextIntent, PendingIntent.FLAG_IMMUTABLE)

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(contentTitle)
            .setContentText(contentText)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_next, "Weiter", nextPendingIntent)
            .build()

        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    private fun switchTab(mode: TabMode) {
        currentTabMode = mode
        adapter.isDragEnabled = (mode == TabMode.TOTAL || mode == TabMode.EXERCISES)
        updateTabSelectionUI()
        filterExercises()
    }

    private fun updateTabSelectionUI() {
        findViewById<Button>(R.id.btnTabWarmup).isSelected = (currentTabMode == TabMode.WARMUP)
        findViewById<Button>(R.id.btnTabExercises).isSelected = (currentTabMode == TabMode.EXERCISES)
        findViewById<Button>(R.id.btnTabCooldown).isSelected = (currentTabMode == TabMode.COOLDOWN)
        findViewById<Button>(R.id.btnTabTotal).isSelected = (currentTabMode == TabMode.TOTAL)

        val count = displayedExercises.size
        val label = when (currentTabMode) {
            TabMode.WARMUP -> "AKTUELLER FOKUS: AUFWÄRMEN ($count)"
            TabMode.EXERCISES -> "AKTUELLER FOKUS: ÜBUNGEN ($count)"
            TabMode.COOLDOWN -> "AKTUELLER FOKUS: ABWÄRMEN ($count)"
            TabMode.TOTAL -> "GESAMTÜBERSICHT ($count)"
        }
        findViewById<TextView>(R.id.tvCurrentTabLabel)?.text = label
    }

    private fun filterExercises() {
        displayedExercises.clear()
        when (currentTabMode) {
            TabMode.WARMUP -> displayedExercises.addAll(allExercises.filter { it.type == ActiveExerciseAdapter.Type.WARM_UP })
            TabMode.EXERCISES -> displayedExercises.addAll(allExercises.filter { it.type == ActiveExerciseAdapter.Type.EXERCISE || it.type == ActiveExerciseAdapter.Type.REST })
            TabMode.COOLDOWN -> displayedExercises.addAll(allExercises.filter { it.type == ActiveExerciseAdapter.Type.COOL_DOWN })
            TabMode.TOTAL -> displayedExercises.addAll(allExercises)
        }
        adapter.notifyDataSetChanged()
        
        // Sync the label count after filtering
        val count = displayedExercises.size
        val baseLabel = when (currentTabMode) {
            TabMode.WARMUP -> "AKTUELLER FOKUS: AUFWÄRMEN"
            TabMode.EXERCISES -> "AKTUELLER FOKUS: ÜBUNGEN"
            TabMode.COOLDOWN -> "AKTUELLER FOKUS: ABWÄRMEN"
            TabMode.TOTAL -> "GESAMTÜBERSICHT"
        }
        findViewById<TextView>(R.id.tvCurrentTabLabel)?.text = "$baseLabel ($count)"
    }

    override fun onDestroy() {
        super.onDestroy()
        switcher.stop()
        totalTimerHandler.removeCallbacks(totalTimerRunnable)
        autoAdvanceRunnable?.let { autoAdvanceHandler.removeCallbacks(it) }
        exerciseTimer?.cancel()
        unregisterReceiver(workoutReceiver)
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancel(NOTIFICATION_ID)
    }
    private fun showExerciseInfo(exercise: ActiveExerciseAdapter.ActiveExercise) {
        val bottomSheet = BottomSheetDialog(this)
        val view = LayoutInflater.from(this).inflate(R.layout.bottom_sheet_exercise_info, null)
        val tvName = view.findViewById<TextView>(R.id.tvBottomSheetName)
        val tvSubtitle = view.findViewById<TextView>(R.id.tvBottomSheetSubtitle)
        val tvMainInfo = view.findViewById<TextView>(R.id.tvBottomSheetMainInfo)
        val tvExtraInfo = view.findViewById<TextView>(R.id.tvBottomSheetExtraInfo)

        tvName.text = exercise.name
        tvName.isSelected = true 

        val rest = if (exercise.isIsolation) restIsoSeconds else restBasicSeconds
        tvExtraInfo.text = "Pause: ${rest}s"

        val infoHandler = Handler(Looper.getMainLooper())
        var infoState = 0 // 0: Stats, 1: Settings

        val infoRunnable = object : Runnable {
            override fun run() {
                tvSubtitle.visibility = View.GONE
                if (infoState == 0) {
                    tvMainInfo.text = exercise.baseStats
                    if (!exercise.machineSettings.isNullOrBlank()) {
                        infoState = 1
                    }
                } else {
                    tvMainInfo.text = exercise.machineSettings ?: ""
                    infoState = 0
                }
                infoHandler.postDelayed(this, 5000)
            }
        }

        infoRunnable.run()

        bottomSheet.setOnDismissListener {
            infoHandler.removeCallbacks(infoRunnable)
        }

        view.findViewById<ImageButton>(R.id.btnCloseBottomSheet).setOnClickListener {
            bottomSheet.dismiss()
        }

        bottomSheet.setContentView(view)
        bottomSheet.show()
    }

    private fun setupDragAndDrop(rv: RecyclerView) {
        itemTouchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0
        ) {
            override fun isLongPressDragEnabled(): Boolean = false

            override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
                val from = vh.adapterPosition
                val to = target.adapterPosition
                
                // Block moving if not EXERCISE or if trying to move out of EXERCISE bounds
                val fromItem = displayedExercises[from]
                val toItem = displayedExercises[to]
                
                // Rule: Only exercises can be moved, and they cannot displace Warm-up/Cool-down
                if (fromItem.type != ActiveExerciseAdapter.Type.EXERCISE || 
                    toItem.type == ActiveExerciseAdapter.Type.WARM_UP || 
                    toItem.type == ActiveExerciseAdapter.Type.COOL_DOWN) {
                    return false
                }

                val item = displayedExercises.removeAt(from)
                displayedExercises.add(to, item)
                adapter.notifyItemMoved(from, to)
                
                // Also update allExercises to keep sync
                val allFrom = allExercises.indexOf(fromItem)
                val allTo = allExercises.indexOf(toItem)
                if (allFrom != -1 && allTo != -1) {
                    val allItem = allExercises.removeAt(allFrom)
                    allExercises.add(allTo, allItem)
                }
                
                return true
            }
            override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) {}

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                recalculateRestPeriods()
            }
        })
        itemTouchHelper.attachToRecyclerView(rv)
    }

    private fun recalculateRestPeriods() {
        val activeItem = allExercises.find { it.isActive }
        
        val warmup = allExercises.filter { it.type == ActiveExerciseAdapter.Type.WARM_UP }
        val exercisesOnly = allExercises.filter { it.type == ActiveExerciseAdapter.Type.EXERCISE }
        val cooldown = allExercises.filter { it.type == ActiveExerciseAdapter.Type.COOL_DOWN }

        val newAll = mutableListOf<ActiveExerciseAdapter.ActiveExercise>()
        newAll.addAll(warmup)

        exercisesOnly.forEachIndexed { index, ex ->
            newAll.add(ex)
            // Add rest between exercises
            if (index < exercisesOnly.size - 1) {
                val restTime = if (ex.isIsolation) restIsoSeconds else restBasicSeconds
                newAll.add(ActiveExerciseAdapter.ActiveExercise(
                    name = "Satzpause",
                    baseStats = "${restTime}s",
                    type = ActiveExerciseAdapter.Type.REST,
                    totalSets = 1
                ))
            }
        }
        
        newAll.addAll(cooldown)
        
        allExercises.clear()
        allExercises.addAll(newAll)
        
        // Refresh current tab view
        filterExercises()
        
        // Restore active index
        if (activeItem != null) {
            val newIndex = displayedExercises.indexOf(activeItem)
            if (newIndex != -1) {
                currentExerciseIndex = newIndex
            }
        }
    }

    private suspend fun checkFirstTimeAndLoadPlan() {
        val logs = db.workoutLogDao().getLogsForPlan(planId)
        
        val plan = db.trainingPlanDao().getPlanById(planId)
        this.plan = plan
        
        if (plan != null) {
            averageSetDurationMs = plan.averageSetDurationMs
            autoAdvanceEnabled = plan.autoAdvanceEnabled
            isAutoAdvanceCalibrationActive = plan.isAutoAdvanceCalibrationActive
        }

        if (logs.isEmpty() || isAutoAdvanceCalibrationActive) {
            runOnUiThread {
                AlertDialog.Builder(this)
                    .setTitle(if (isAutoAdvanceCalibrationActive) "Kalibrierung fortsetzen" else "Erster Start")
                    .setMessage("Möchtest du testen, wie lange ein Satz bei dir durchschnittlich dauert? Dies hilft bei der automatischen Zeitplanung (Mindestens 3 Sätze erforderlich).")
                    .setPositiveButton("Ja, testen") { _, _ ->
                        testModeActive = true
                        lifecycleScope.launch {
                            val currentPlan = db.trainingPlanDao().getPlanById(planId)
                            if (currentPlan != null && !currentPlan.isAutoAdvanceCalibrationActive) {
                                db.trainingPlanDao().updatePlan(currentPlan.copy(isAutoAdvanceCalibrationActive = true))
                            }
                        }
                        Toast.makeText(this, "Testmodus aktiv. Beende Sätze wie gewohnt.", Toast.LENGTH_LONG).show()
                    }
                    .setNegativeButton("Nein") { _, _ ->
                        testModeActive = false
                        lifecycleScope.launch {
                            val currentPlan = db.trainingPlanDao().getPlanById(planId)
                            if (currentPlan != null && currentPlan.isAutoAdvanceCalibrationActive) {
                                db.trainingPlanDao().updatePlan(currentPlan.copy(isAutoAdvanceCalibrationActive = false))
                            }
                        }
                    }
                    .show()
            }
        }

        if (plan != null) {
            planWarmup = plan.warmupMinutes
            planCooldown = plan.cooldownMinutes
            restBasicSeconds = plan.restBasicSeconds
            restIsoSeconds = plan.restIsoSeconds
            
            // Prepare slides
            slides.clear()
            slides.add(0) // Stats
            val exercisesList = ExerciseParser.parseAll(plan.exercisesJson)
            if (exercisesList.any { it.hasSettings }) slides.add(1)
            if (exercisesList.any { it.hasNote }) slides.add(4)
            if (plan.musclesJson.isNotBlank()) slides.add(2)
            if (plan.description.isNotBlank()) slides.add(3)
            switcher.setMaxSlides(slides.size)
            
            // Load all muscles to find isolation info
            val allMuscles = db.muscleDao().getAllMuscles()

            val rawExercises = mutableListOf<ActiveExerciseAdapter.ActiveExercise>()
            if (planWarmup > 0) {
                rawExercises.add(ActiveExerciseAdapter.ActiveExercise(
                    name = "Warm-up",
                    baseStats = "$planWarmup Min",
                    type = ActiveExerciseAdapter.Type.WARM_UP,
                    totalSets = 1
                ))
            }

            val planExercises = exercisesList.flatMapIndexed { index, ex ->
                val sets = try {
                    val setsRepsPart = ex.stats.split(" - ").getOrNull(0) ?: ""
                    setsRepsPart.split(" x ").getOrNull(0)?.trim()?.toInt() ?: 1
                } catch (e: Exception) { 1 }

                val reps = try {
                    val setsRepsPart = ex.stats.split(" - ").getOrNull(0) ?: ""
                    setsRepsPart.split(" x ").getOrNull(1)?.trim()?.toInt() ?: 12
                } catch (e: Exception) { 12 }

                val weight = try {
                    ex.stats.split(" - ").getOrNull(1)?.replace("kg", "")?.trim()?.toDouble() ?: 0.0
                } catch (e: Exception) { 0.0 }

                // Check if it's an isolation exercise
                val isIsolation = allMuscles.any { muscle -> 
                    muscle.category.contains("Matrix", ignoreCase = true) && 
                    muscle.exercises.split(",").map { it.trim() }.contains(ex.name) 
                }

                val exercise = ActiveExerciseAdapter.ActiveExercise(
                    name = ex.name,
                    baseStats = ex.stats,
                    type = ActiveExerciseAdapter.Type.EXERCISE,
                    totalSets = sets,
                    reps = reps,
                    weight = weight,
                    machineSettings = ex.machineSettings,
                    isIsolation = isIsolation,
                    note = ex.note
                )

                val result = mutableListOf(exercise)

                // Add Rest period after the exercise, but NOT after the last exercise if there is a Cooldown
                // Or simply: Add Rest between EXERCISES.
                if (index < exercisesList.size - 1) {
                    val restTime = if (isIsolation) restIsoSeconds else restBasicSeconds
                    result.add(ActiveExerciseAdapter.ActiveExercise(
                        name = "Satzpause",
                        baseStats = "${restTime}s",
                        type = ActiveExerciseAdapter.Type.REST,
                        totalSets = 1
                    ))
                }
                
                result
            }
            rawExercises.addAll(planExercises)

            if (planCooldown > 0) {
                rawExercises.add(ActiveExerciseAdapter.ActiveExercise(
                    name = "Cool-down",
                    baseStats = "$planCooldown Min",
                    type = ActiveExerciseAdapter.Type.COOL_DOWN,
                    totalSets = 1
                ))
            }

            allExercises.clear()
            allExercises.addAll(rawExercises)
            
            filterExercises()
            updateTabSelectionUI()
        }
    }

    private fun finishWorkout() {
        val elapsedMillis = System.currentTimeMillis() - totalStartTime
        val durationMin = (elapsedMillis / 60000).toInt()

        val currentAbsIndex = if (currentExerciseIndex == -1) -1 else {
            val currentItem = displayedExercises.getOrNull(currentExerciseIndex)
            allExercises.indexOf(currentItem)
        }
        val current = if (currentAbsIndex != -1) allExercises[currentAbsIndex] else null
        
        // If user manually finishes while in a set, count it as completed
        if (current != null && current.type == ActiveExerciseAdapter.Type.EXERCISE && tvTimerLabel.text.toString().startsWith("Satz")) {
            current.completedSets++
        }

        if (testModeActive) {
            if (testSetCount >= 3) {
                averageSetDurationMs = testTotalDurationMs / testSetCount
                Toast.makeText(this, "Test abgeschlossen! Durchschnittliche Satzdauer: ${averageSetDurationMs / 1000} Sek.", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, "Test unvollständig (weniger als 3 Sätze).", Toast.LENGTH_SHORT).show()
            }
        }
        
        lifecycleScope.launch {
            val currentPlan = db.trainingPlanDao().getPlanById(planId)
            if (currentPlan != null && testModeActive && testSetCount >= 3) {
                // Update existing plan or persist calibration globally for this plan
                val newAverage = testTotalDurationMs / testSetCount
                val updatedPlan = currentPlan.copy(
                    averageSetDurationMs = newAverage,
                    isAutoAdvanceCalibrationActive = false,
                    autoAdvanceEnabled = true
                )
                db.trainingPlanDao().updatePlan(updatedPlan)
                averageSetDurationMs = newAverage
                autoAdvanceEnabled = true
                
                runOnUiThread {
                    Toast.makeText(this@ActiveTrainingActivity, "Kalibrierung gespeichert: ${newAverage/1000}s", Toast.LENGTH_LONG).show()
                }
            } else if (currentPlan != null && testModeActive) {
                // Keep calibration active if not finished
            } else if (currentPlan != null && currentPlan.isAutoAdvanceCalibrationActive) {
                 db.trainingPlanDao().updatePlan(currentPlan.copy(isAutoAdvanceCalibrationActive = false))
            }

            var totalWorkoutVolume = 0.0
            val completedList = allExercises.map { ex ->
                if (ex.type == ActiveExerciseAdapter.Type.EXERCISE) {
                    totalWorkoutVolume += (ex.completedSets * ex.reps * ex.weight)
                }
                mapOf(
                    "name" to ex.name,
                    "type" to ex.type.name,
                    "completedSets" to ex.completedSets,
                    "totalSets" to ex.totalSets,
                    "reps" to ex.reps,
                    "weight" to ex.weight,
                    "stats" to ex.baseStats
                )
            }
            val exercisesJson = Gson().toJson(completedList)

            val log = WorkoutLogEntity(
                planId = planId,
                planName = currentPlan?.name ?: "Unbekannter Plan",
                date = System.currentTimeMillis(),
                durationMinutes = durationMin,
                totalVolume = totalWorkoutVolume,
                exercisesCompletedJson = exercisesJson
            )
            db.workoutLogDao().insertLog(log)
            
            runOnUiThread {
                Toast.makeText(this@ActiveTrainingActivity, "Training beendet! Dauer: $durationMin Min", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }
}
