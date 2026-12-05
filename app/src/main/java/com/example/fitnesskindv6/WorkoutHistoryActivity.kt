package com.example.fitnesskindv6

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class WorkoutHistoryActivity : AppCompatActivity() {
    private lateinit var db: AppDatabase
    private lateinit var btnTabCheckIn: android.widget.Button
    private lateinit var btnTabTraining: android.widget.Button
    private lateinit var llCheckInContainer: android.view.View
    private lateinit var cardSummary: android.view.View
    private lateinit var cardWeekly: android.view.View
    private lateinit var cardAllTimeHistory: android.view.View
    private lateinit var rvCheckIn: androidx.recyclerview.widget.RecyclerView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_workout_history)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
        supportActionBar?.hide()

        db = AppDatabase.getDatabase(this)

        btnTabCheckIn = findViewById(R.id.btnTabCheckIn)
        btnTabTraining = findViewById(R.id.btnTabTraining)
        llCheckInContainer = findViewById(R.id.llCheckInContainer)
        cardSummary = findViewById(R.id.cardSummary)
        cardWeekly = findViewById(R.id.cardWeekly)
        cardAllTimeHistory = findViewById(R.id.cardAllTimeHistory)
        rvCheckIn = findViewById(R.id.rvCheckInHistory)

        btnTabCheckIn.setOnClickListener { switchTab(true) }
        btnTabTraining.setOnClickListener { switchTab(false) }

        // Initial state
        switchTab(false)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        val rv = findViewById<RecyclerView>(R.id.rvWorkoutHistory)
        val tvEmpty = findViewById<TextView>(R.id.tvEmptyHistory)
        val tableLayout = findViewById<android.widget.TableLayout>(R.id.tableWorkoutSummary)
        val tvWeeklyTitle = findViewById<TextView>(R.id.tvWeeklyTitle)
        rv.layoutManager = LinearLayoutManager(this)

        lifecycleScope.launch {
            val logs = db.workoutLogDao().getAllLogs().sortedByDescending { it.date }
            updateWeeklySummary(tableLayout, tvWeeklyTitle, logs)
            
            if (logs.isEmpty()) {
                tvEmpty.visibility = View.VISIBLE
                cardSummary.visibility = View.GONE
                cardWeekly.visibility = View.GONE
                cardAllTimeHistory.visibility = View.GONE
            } else {
                tvEmpty.visibility = View.GONE
                cardSummary.visibility = View.VISIBLE
                cardWeekly.visibility = View.VISIBLE
                cardAllTimeHistory.visibility = View.VISIBLE
                
                val totalWorkouts = logs.size
                val totalDuration = logs.sumOf { it.durationMinutes }
                val totalExercises = logs.sumOf { log ->
                    log.exercisesCompletedJson.split(";").filter { it.isNotBlank() }.size
                }
                val totalVolume = logs.sumOf { it.totalVolume }

                findViewById<TextView>(R.id.tvTotalWorkouts).text = totalWorkouts.toString()
                findViewById<TextView>(R.id.tvTotalDuration).text = totalDuration.toString()
                findViewById<TextView>(R.id.tvTotalExercises).text = totalExercises.toString()
                findViewById<TextView>(R.id.tvTotalVolume).text = String.format(Locale.GERMAN, "%.0f", totalVolume)

                rv.adapter = WorkoutLogAdapter(logs)
            }
        }

        loadCheckInHistory()
        NavigationHelper.setupBottomNavigation(this)
    }

    private fun switchTab(isCheckIn: Boolean) {
        btnTabCheckIn.isSelected = isCheckIn
        btnTabTraining.isSelected = !isCheckIn

        // Update colors and styles to match messages screen
        val context = this
        val typedValue = android.util.TypedValue()
        val theme = context.theme
        theme.resolveAttribute(com.google.android.material.R.attr.colorOnSurface, typedValue, true)
        val textPrimary = typedValue.data
        theme.resolveAttribute(R.attr.text_secondary, typedValue, true)
        val textSecondary = typedValue.data

        btnTabCheckIn.setTextColor(if (isCheckIn) android.graphics.Color.WHITE else textSecondary)
        btnTabTraining.setTextColor(if (!isCheckIn) android.graphics.Color.WHITE else textSecondary)

        btnTabCheckIn.setTypeface(null, if (isCheckIn) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        btnTabTraining.setTypeface(null, if (!isCheckIn) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)

        llCheckInContainer.visibility = if (isCheckIn) View.VISIBLE else View.GONE
        
        // Training components visibility
        val trainingVisibility = if (!isCheckIn) View.VISIBLE else View.GONE
        cardSummary.visibility = trainingVisibility
        cardWeekly.visibility = trainingVisibility
        cardAllTimeHistory.visibility = trainingVisibility
        
        if (!isCheckIn) {
            // Re-check empty state when switching back to training
            lifecycleScope.launch {
                val logs = db.workoutLogDao().getAllLogs()
                if (logs.isEmpty()) {
                    runOnUiThread {
                        findViewById<View>(R.id.tvEmptyHistory).visibility = View.VISIBLE
                        cardSummary.visibility = View.GONE
                        cardWeekly.visibility = View.GONE
                        cardAllTimeHistory.visibility = View.GONE
                    }
                } else {
                    runOnUiThread {
                        findViewById<View>(R.id.tvEmptyHistory).visibility = View.GONE
                    }
                }
            }
        } else {
            findViewById<View>(R.id.tvEmptyHistory).visibility = View.GONE
        }
    }

    private fun loadCheckInHistory() {
        lifecycleScope.launch {
            val user = db.userDao().getCurrentUser() ?: return@launch
            val records = db.checkInDao().getAllCheckIns().map {
                val sdfDate = SimpleDateFormat("dd.MM.yyyy", Locale.GERMAN)
                val sdfTime = SimpleDateFormat("HH:mm", Locale.GERMAN)
                
                val durationMs = if (it.timestampOut != null) it.timestampOut - it.timestampIn else 0L
                val durationMin = durationMs / (1000 * 60)
                
                CheckInRecord(
                    it.studioName,
                    sdfDate.format(Date(it.timestampIn)),
                    sdfTime.format(Date(it.timestampIn)),
                    if (it.timestampOut != null) sdfTime.format(Date(it.timestampOut)) else "--:--",
                    "$durationMin min"
                )
            }
            runOnUiThread {
                rvCheckIn.layoutManager = LinearLayoutManager(this@WorkoutHistoryActivity)
                rvCheckIn.adapter = CheckInHistoryAdapter(records)
            }
        }
    }

    private suspend fun updateWeeklySummary(table: android.widget.TableLayout, title: TextView, logs: List<WorkoutLogEntity>) {
        val calendar = Calendar.getInstance()
        
        // Aktuelle Woche finden (Mo - So)
        calendar.set(Calendar.DAY_OF_WEEK, calendar.firstDayOfWeek)
        if (calendar.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) {
            calendar.add(Calendar.DAY_OF_YEAR, -6) // In Deutschland ist Montag der erste Tag
        } else {
            calendar.add(Calendar.DAY_OF_YEAR, 2 - calendar.get(Calendar.DAY_OF_WEEK))
        }

        val weekStart = calendar.time
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.GERMAN)
        val displaySdf = SimpleDateFormat("EE dd.MM.", Locale.GERMAN)
        val weekSdf = SimpleDateFormat("dd.MM.", Locale.GERMAN)

        val weekStartStr = weekSdf.format(weekStart)
        calendar.add(Calendar.DAY_OF_YEAR, 6)
        val weekEndStr = weekSdf.format(calendar.time)
        title.text = "Wochenübersicht ($weekStartStr - $weekEndStr)"
        
        // Zurück zum Wochenstart
        calendar.time = weekStart

        // Bestehende Datenzeilen entfernen
        while (table.childCount > 1) {
            table.removeViewAt(1)
        }

        for (i in 0..6) {
            val dateStr = sdf.format(calendar.time)
            val plannedEntry = db.calendarDao().getPlanForDate(dateStr)
            
            val hasLog = logs.any { log -> 
                SimpleDateFormat("yyyy-MM-dd", Locale.GERMAN).format(Date(log.date)) == dateStr 
            }

            val row = android.widget.TableRow(this)
            row.setPadding(0, 16, 0, 16)
            row.background = androidx.appcompat.content.res.AppCompatResources.getDrawable(this, R.drawable.ripple_effect)

            val tvDate = TextView(this).apply {
                text = displaySdf.format(calendar.time)
                setTextColor(android.graphics.Color.WHITE)
                textSize = 14f
            }
            
            val tvFocus = TextView(this).apply {
                text = plannedEntry?.planName ?: "Kein Plan"
                setTextColor(if (plannedEntry != null) android.graphics.Color.WHITE else android.graphics.Color.GRAY)
                textSize = 14f
                setPadding(16, 0, 16, 0)
            }

            val tvStatus = TextView(this).apply {
                text = if (hasLog) "✅ Erledigt" else if (calendar.timeInMillis < System.currentTimeMillis()) {
                    if (plannedEntry != null) "❌ Verpasst" else "⚪ Leer"
                } else "⏳ Offen"
                
                setTextColor(when {
                    hasLog -> android.graphics.Color.GREEN
                    calendar.timeInMillis < System.currentTimeMillis() && plannedEntry != null -> android.graphics.Color.RED
                    else -> android.graphics.Color.GRAY
                })
                textSize = 12f
                gravity = android.view.Gravity.END
            }

            row.addView(tvDate)
            row.addView(tvFocus)
            row.addView(tvStatus)

            row.setOnClickListener {
                if (plannedEntry != null) {
                    val intent = Intent(this, ActiveTrainingActivity::class.java).apply {
                        putExtra("PLAN_ID", plannedEntry.planId)
                        putExtra("PLAN_NAME", plannedEntry.planName)
                    }
                    startActivity(intent)
                }
            }

            table.addView(row)
            calendar.add(Calendar.DAY_OF_YEAR, 1)
        }
    }

    class WorkoutLogAdapter(private val logs: List<WorkoutLogEntity>) :
        RecyclerView.Adapter<WorkoutLogAdapter.ViewHolder>() {

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val tvDate: TextView = view.findViewById(R.id.tvLogDate)
            val tvPlanName: TextView = view.findViewById(R.id.tvLogPlanName)
            val tvDuration: TextView = view.findViewById(R.id.tvLogDuration)
            val tvVolume: TextView = view.findViewById(R.id.tvLogVolume)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_workout_log_table, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val log = logs[position]
            
            val sdf = SimpleDateFormat("dd.MM.yy", Locale.GERMAN)
            holder.tvDate.text = sdf.format(Date(log.date))
            holder.tvPlanName.text = log.planName
            holder.tvDuration.text = "${log.durationMinutes}m"
            holder.tvVolume.text = String.format(Locale.GERMAN, "%.0fkg", log.totalVolume)

            holder.itemView.setOnClickListener {
                showLogDetails(holder.itemView.context, log)
            }
        }

        private fun showLogDetails(context: android.content.Context, log: WorkoutLogEntity) {
            val bottomSheet = com.google.android.material.bottomsheet.BottomSheetDialog(context)
            val view = LayoutInflater.from(context).inflate(R.layout.bottom_sheet_workout_log_details, null)
            
            view.findViewById<TextView>(R.id.tvDetailPlanName).text = log.planName
            val sdf = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMAN)
            view.findViewById<TextView>(R.id.tvDetailDate).text = sdf.format(Date(log.date))
            view.findViewById<TextView>(R.id.tvDetailDuration).text = "${log.durationMinutes} Min"
            
            val exercises = log.exercisesCompletedJson.split(";").filter { it.isNotBlank() }
            view.findViewById<TextView>(R.id.tvDetailExerciseCount).text = exercises.size.toString()
            view.findViewById<TextView>(R.id.tvDetailVolume).text = String.format(Locale.GERMAN, "%.0f kg", log.totalVolume)
            
            val exerciseText = exercises.joinToString("\n") { rawEntry ->
                // rawEntry example: "Bankdrücken|100kg x 10, 100kg x 8 [Setting:3]"
                val parts = rawEntry.split("|")
                val name = parts.getOrNull(0) ?: ""
                val stats = parts.getOrNull(1) ?: ""
                
                // Extrahiere Maschineneinstellungen falls vorhanden
                val settingsRegex = Regex("\\[(.*?)\\]")
                val match = settingsRegex.find(stats)
                val rawSettings = match?.groupValues?.get(1) ?: ""
                
                // Filtere leere Werte aus
                val filteredSettings = rawSettings.split("|")
                    .filter { 
                        it.contains(":") && 
                        it.split(":")[1].isNotBlank() && 
                        it.split(":")[1] != "0" 
                    }
                    .joinToString(" | ") { it.replace(":", ": ") }
                
                val cleanStats = stats.replace(settingsRegex, "").trim()
                
                val result = StringBuilder("• ").append(name).append(": ").append(cleanStats)
                if (filteredSettings.isNotEmpty()) {
                    result.append("\n  ↳ ").append(filteredSettings)
                }
                result.toString()
            }
            view.findViewById<TextView>(R.id.tvDetailExercises).text = exerciseText
            
            view.findViewById<android.widget.Button>(R.id.btnCloseDetail).setOnClickListener {
                bottomSheet.dismiss()
            }
            
            bottomSheet.setContentView(view)
            bottomSheet.show()
        }

        override fun getItemCount() = logs.size
    }
}
