package com.example.fitnesskindv6

import androidx.core.content.ContextCompat
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import java.time.ZonedDateTime

import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class TrainingCalendarActivity : AppCompatActivity() {

    private lateinit var tvWeekRange: TextView
    private lateinit var daysContainer: LinearLayout
    private lateinit var db: AppDatabase
    private lateinit var healthConnectManager: HealthConnectManager
    private var currentWeekOffset = 0 // 0 is current week
    private val maxWeekOffset = 6

    private var showPlans = true
    private var showContests = true
    private var showCourses = true

    private val dateFormat = SimpleDateFormat("dd. MMM", Locale.GERMAN)
    private val dbDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.GERMAN)
    private val dayFormat = SimpleDateFormat("EEEE", Locale.GERMAN)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_calendar)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom)
            insets
        }
        db = AppDatabase.getDatabase(this)
        healthConnectManager = HealthConnectManager(this)

        tvWeekRange = findViewById(R.id.tvCurrentWeekRange)
        daysContainer = findViewById(R.id.llDaysContainer)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        
        findViewById<ImageButton>(R.id.btnPrevWeek).setOnClickListener {
            if (currentWeekOffset > 0) {
                currentWeekOffset--
                updateCalendar()
            }
        }

        findViewById<ImageButton>(R.id.btnNextWeek).setOnClickListener {
            if (currentWeekOffset < maxWeekOffset) {
                currentWeekOffset++
                updateCalendar()
            }
        }

        findViewById<ImageButton>(R.id.btnCalendarFilter).setOnClickListener {
            showFilterMenu()
        }

        updateCalendar()
    }

    private fun showFilterMenu() {
        MenuFactory.createStandardMenu(this, R.layout.bottom_calendar_filter) { view, dialog ->
            val cbPlans = view.findViewById<android.widget.CheckBox>(R.id.cbTrainingsplaene)
            val cbContests = view.findViewById<android.widget.CheckBox>(R.id.cbWettkaempfe)
            val cbCourses = view.findViewById<android.widget.CheckBox>(R.id.cbKurse)
            val btnApply = view.findViewById<android.widget.Button>(R.id.btnApplyFilter)
            val btnClose = view.findViewById<android.widget.ImageButton>(R.id.btnCloseFilterSheet)

            cbPlans.isChecked = showPlans
            cbContests.isChecked = showContests
            cbCourses.isChecked = showCourses

            view.findViewById<View>(R.id.layoutOptionTrainingsplaene).setOnClickListener {
                cbPlans.isChecked = !cbPlans.isChecked
            }
            view.findViewById<View>(R.id.layoutOptionWettkaempfe).setOnClickListener {
                cbContests.isChecked = !cbContests.isChecked
            }
            view.findViewById<View>(R.id.layoutOptionKurse).setOnClickListener {
                cbCourses.isChecked = !cbCourses.isChecked
            }

            btnApply.setOnClickListener {
                showPlans = cbPlans.isChecked
                showContests = cbContests.isChecked
                showCourses = cbCourses.isChecked
                updateCalendar()
                dialog.dismiss()
            }

            btnClose.setOnClickListener { dialog.dismiss() }
        }.show()
    }

    private fun updateCalendar() {
        daysContainer.removeAllViews()
        
        val calendar = Calendar.getInstance()
        val todayCalendar = Calendar.getInstance()
        
        // Set to start of current week (Monday)
        calendar.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        // Apply offset
        calendar.add(Calendar.WEEK_OF_YEAR, currentWeekOffset)

        val weekStart = calendar.time
        
        // Render 7 days
        for (i in 0 until 7) {
            val date = calendar.time
            addDayView(date, todayCalendar)
            calendar.add(Calendar.DAY_OF_YEAR, 1)
        }
        
        calendar.add(Calendar.DAY_OF_YEAR, -1) // Go back to Sunday
        val weekEnd = calendar.time
        
        tvWeekRange.text = "Woche: ${dateFormat.format(weekStart)} - ${dateFormat.format(weekEnd)}"
        
        // Update button states
        findViewById<ImageButton>(R.id.btnPrevWeek).alpha = if (currentWeekOffset == 0) 0.3f else 1.0f
        findViewById<ImageButton>(R.id.btnNextWeek).alpha = if (currentWeekOffset == maxWeekOffset) 0.3f else 1.0f
    }

    private fun addDayView(date: Date, today: Calendar) {
        val view = LayoutInflater.from(this).inflate(R.layout.item_calendar_day, daysContainer, false)
        
        // Ensure strictly overview: hide interactive/status elements immediately
        view.findViewById<View>(R.id.cbDaySelection).visibility = View.GONE
        view.findViewById<View>(R.id.ivStatus).visibility = View.GONE
        view.findViewById<View>(R.id.llToggleContainer).visibility = View.GONE
        view.findViewById<View>(R.id.flActionContainer).visibility = View.GONE
        
        // Navigation zu VitalwerteActivity bei Klick auf das Item
        view.setOnClickListener {
            val intent = Intent(this, VitalwerteActivity::class.java)
            intent.putExtra("selected_timestamp", date.time)
            startActivity(intent)
        }
        view.isClickable = true
        
        // Remove selection background and clickability for overview mode
        view.findViewById<View>(R.id.llMainContainer).background = null

        val llMiddleBlock = view.findViewById<LinearLayout>(R.id.llMiddleBlock)
        val tvDayName = view.findViewById<TextView>(R.id.tvDayName)
        val tvDate = view.findViewById<TextView>(R.id.tvDate)
        val tvInfo = view.findViewById<TextView>(R.id.tvInfo)

        tvDayName.text = dayFormat.format(date)
        tvDate.text = dateFormat.format(date)

        val dateString = dbDateFormat.format(date)
        val todayString = dbDateFormat.format(today.time)
        
        // Color logic for the middle block border
        val borderColor = when {
            dateString < todayString -> Color.LTGRAY
            dateString == todayString -> Color.parseColor("#4CAF50") // Green
            else -> Color.parseColor("#FF5252") // Red
        }

        // Apply border to middle block
        val drawable = ContextCompat.getDrawable(this, R.drawable.border_calendar_middle)?.mutate() as? android.graphics.drawable.GradientDrawable
        drawable?.setStroke(4, borderColor)
        llMiddleBlock.background = drawable

        // Load planned entries
        lifecycleScope.launch {
            val planned = if (showPlans) db.calendarDao().getPlanForDate(dateString) else null
            val fullPlan = planned?.let { db.trainingPlanDao().getPlanById(it.planId) }
            val courses = if (showCourses) db.courseDao().getAllCourses().filter { it.date == dateString && it.isSubscribed } else emptyList()
            
            val contests = if (showContests) db.contestDao().getAllEntries().filter { 
                val contestDate = SimpleDateFormat("yyyy-MM-dd", Locale.GERMAN).format(it.timestamp)
                contestDate == dateString 
            } else emptyList()

            // Fetch Health Connect Data
            val zonedDateTime = ZonedDateTime.ofInstant(date.toInstant(), java.time.ZoneId.systemDefault())
            val steps = if (healthConnectManager.hasAllPermissions()) healthConnectManager.getStepsForDay(zonedDateTime) else 0L
            val calories = if (healthConnectManager.hasAllPermissions()) healthConnectManager.getCaloriesForDay(zonedDateTime) else 0

            runOnUiThread {
                val infoLines = mutableListOf<String>()
                
                val tagsContainer = view.findViewById<LinearLayout>(R.id.llTagsContainer)
                val tagPlan = view.findViewById<TextView>(R.id.tagPlan)
                val tagCourse = view.findViewById<TextView>(R.id.tagCourse)
                val tagContest = view.findViewById<TextView>(R.id.tagContest)

                val llVitalsContainer = view.findViewById<LinearLayout>(R.id.llVitalsContainer)
                val tvVitalsSteps = view.findViewById<TextView>(R.id.tvVitalsSteps)
                val tvVitalsCalories = view.findViewById<TextView>(R.id.tvVitalsCalories)
                
                if (steps > 0 || calories > 0) {
                    llVitalsContainer.visibility = View.VISIBLE
                    tvVitalsSteps.text = "$steps Schritte"
                    tvVitalsCalories.text = "$calories kcal"
                } else {
                    llVitalsContainer.visibility = View.GONE
                }
                
                var hasAnyData = false

                // 1. Logic for Trainingsplan
                if (showPlans) {
                    if (fullPlan != null || planned != null) {
                        tagPlan.visibility = View.VISIBLE
                        infoLines.add(fullPlan?.name ?: planned?.planName ?: "")
                        hasAnyData = true
                    } else {
                        tagPlan.visibility = View.GONE
                        infoLines.add("Keine Elemente für Trainingsplan vorhanden")
                    }
                } else {
                    tagPlan.visibility = View.GONE
                }

                // 2. Logic for Kurs
                if (showCourses) {
                    if (courses.isNotEmpty()) {
                        tagCourse.visibility = View.VISIBLE
                        courses.forEach { infoLines.add(it.title) }
                        hasAnyData = true
                    } else {
                        tagCourse.visibility = View.GONE
                        infoLines.add("Keine Elemente für Kurse vorhanden")
                    }
                } else {
                    tagCourse.visibility = View.GONE
                }

                // 3. Logic for Wettkampf
                if (showContests) {
                    if (contests.isNotEmpty()) {
                        tagContest.visibility = View.VISIBLE
                        contests.forEach { infoLines.add(it.prizeName) }
                        hasAnyData = true
                    } else {
                        tagContest.visibility = View.GONE
                        infoLines.add("Keine Elemente für Wettkämpfe vorhanden")
                    }
                } else {
                    tagContest.visibility = View.GONE
                }

                tagsContainer.visibility = if (hasAnyData) View.VISIBLE else View.GONE

                if (infoLines.isNotEmpty()) {
                    tvInfo.text = infoLines.joinToString("\n")
                    // If we only have "Keine Elemente..." lines, we might want to show them differently
                    val realData = hasAnyData
                    if (realData) {
                        tvInfo.setTextColor(Color.parseColor("#E53935"))
                        tvInfo.setTypeface(null, android.graphics.Typeface.BOLD)
                    } else {
                        tvInfo.setTextColor(Color.GRAY)
                        tvInfo.setTypeface(null, android.graphics.Typeface.NORMAL)
                    }
                } else {
                    tvInfo.text = "Keine Einträge"
                    tvInfo.setTextColor(Color.GRAY)
                    tvInfo.setTypeface(null, android.graphics.Typeface.NORMAL)
                }
            }
        }

        daysContainer.addView(view)
    }

    private fun showPlanSelectionMenu(dateString: String) {
        MenuFactory.createStandardMenu(this, R.layout.layout_exercise_selection_full) { view, dialog ->
            val tvTitle = view.findViewById<TextView>(R.id.tvTitleTop)
            tvTitle?.text = "Plan auswählen"

            // Header-Buttons wurden aus dem Layout entfernt

            val rv = view.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rvExerciseSelectionInSheet)
            val btnClose = view.findViewById<android.widget.ImageButton>(R.id.btnCloseSelection)

            btnClose?.setOnClickListener { dialog.dismiss() }

            rv.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(this)

            var selectedPlan: TrainingPlanEntity? = null
            var hasLoadedCurrent = false

            lifecycleScope.launch {
                val subscribedPlans = db.trainingPlanDao().getSubscribedPlans()
                
                fun updateAdapter() {
                    lifecycleScope.launch {
                        val currentPlanEntity = db.calendarDao().getPlanForDate(dateString)
                        if (!hasLoadedCurrent) {
                            selectedPlan = subscribedPlans.find { it.id == currentPlanEntity?.planId }
                            hasLoadedCurrent = true
                        }

                        val items = mutableListOf<PlanSelectionItem>()
                        items.add(PlanSelectionItem.Header("Ausgewählt"))
                        if (selectedPlan != null) {
                            items.add(PlanSelectionItem.Plan(selectedPlan!!, true, currentPlanEntity?.isWeekly ?: true))
                        } else {
                            items.add(PlanSelectionItem.NoPlan)
                        }

                        items.add(PlanSelectionItem.Header("Verfügbar"))
                        subscribedPlans.filter { it.id != selectedPlan?.id }.forEach { plan ->
                            items.add(PlanSelectionItem.Plan(plan, false))
                        }

                        runOnUiThread {
                            rv.adapter = object : androidx.recyclerview.widget.RecyclerView.Adapter<androidx.recyclerview.widget.RecyclerView.ViewHolder>() {
                                override fun getItemViewType(position: Int): Int = items[position].type
                                
                                override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): androidx.recyclerview.widget.RecyclerView.ViewHolder {
                                    return when (viewType) {
                                        0 -> HeaderVH(LayoutInflater.from(parent.context).inflate(R.layout.item_plan_selection_header, parent, false))
                                        1 -> PlanVH(LayoutInflater.from(parent.context).inflate(R.layout.item_calendar_day, parent, false))
                                        else -> {
                                            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_plan_selection_header, parent, false)
                                            val vh = HeaderVH(v)
                                            vh.tv?.text = "Kein Plan ausgewählt"
                                            vh.tv?.setTypeface(null, android.graphics.Typeface.NORMAL)
                                            vh.tv?.setTextColor(Color.GRAY)
                                            vh
                                        }
                                    }
                                }

                                override fun onBindViewHolder(holder: androidx.recyclerview.widget.RecyclerView.ViewHolder, position: Int) {
                                    val item = items[position]
                                    if (holder is HeaderVH && item is PlanSelectionItem.Header) {
                                        holder.tv?.text = item.title
                                    } else if (holder is PlanVH && item is PlanSelectionItem.Plan) {
                                        val plan = item.plan
                                        holder.tvName.text = plan.name
                                        holder.tvCategory.text = plan.category
                                        holder.tvDescription.text = plan.description
                                        holder.llMain.setBackgroundColor(Color.TRANSPARENT)
                                        
                                        // UI Consistency: Hide leading icon and status
                                        holder.ivStatus.visibility = View.GONE

                                        // Toggle logic: Only for existing (selected) plan
                                        holder.toggleContainer.visibility = if (item.isSelected) View.VISIBLE else View.GONE
                                        holder.isWeekly = item.isWeekly
                                        
                                        val today = Calendar.getInstance().apply {
                                            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                                        }.time
                                        val targetDate = dbDateFormat.parse(dateString) ?: Date()
                                        val diffDays = (targetDate.time - today.time) / (1000 * 60 * 60 * 24)
                                        val canSingle = diffDays <= 7

                                        holder.btnSingle.isEnabled = canSingle
                                        holder.btnSingle.alpha = if (canSingle) 1.0f else 0.3f

                                        holder.actionContainer.visibility = View.VISIBLE
                                        holder.btnAction.visibility = View.VISIBLE
                                        
                                        updateToggleColors(holder)

                                        holder.btnWeekly.setOnClickListener {
                                            if (!holder.isWeekly) {
                                                holder.isWeekly = true
                                                performSave(plan, true)
                                            }
                                        }
                                        holder.btnSingle.setOnClickListener {
                                            if (holder.isWeekly) {
                                                lifecycleScope.launch {
                                                    db.calendarDao().deleteFutureRepeats(plan.id, dateString)
                                                    db.calendarDao().insertPlan(CalendarEntity(dateString, plan.id, plan.name, false))
                                                    runOnUiThread { 
                                                        updateCalendar()
                                                        updateAdapter() 
                                                    }
                                                }
                                            }
                                        }

                                        if (item.isSelected) {
                                            holder.btnAction.setImageResource(android.R.drawable.ic_menu_delete)
                                            holder.btnAction.setColorFilter(Color.GRAY)
                                            holder.btnAction.setOnClickListener {
                                                val wasWeekly = holder.isWeekly
                                                selectedPlan = null
                                                lifecycleScope.launch {
                                                    db.calendarDao().deletePlanForDate(dateString)
                                                    if (wasWeekly) {
                                                        db.calendarDao().deleteFutureRepeats(plan.id, dateString)
                                                    }
                                                    runOnUiThread { 
                                                        updateCalendar()
                                                        updateAdapter() 
                                                    }
                                                }
                                            }
                                        } else {
                                            holder.btnAction.setImageResource(android.R.drawable.ic_input_add)
                                            holder.btnAction.setColorFilter(ContextCompat.getColor(this@TrainingCalendarActivity, R.color.active_green))
                                            holder.btnAction.setOnClickListener {
                                                if (selectedPlan != null) {
                                                    androidx.appcompat.app.AlertDialog.Builder(this@TrainingCalendarActivity)
                                                        .setTitle("Tag bereits belegt")
                                                        .setMessage("Tag bereits belegt mit ${selectedPlan?.name}. Möchtest du dies Überschreiben?")
                                                        .setPositiveButton("Ja") { _, _ ->
                                                            lifecycleScope.launch {
                                                                val oldEntity = db.calendarDao().getPlanForDate(dateString)
                                                                if (oldEntity?.isWeekly == true) {
                                                                    db.calendarDao().deleteFutureRepeats(oldEntity.planId, dateString)
                                                                }
                                                                performSave(plan, true) // Standard wöchentlich
                                                            }
                                                        }
                                                        .setNegativeButton("Nein", null)
                                                        .show()
                                                } else {
                                                    performSave(plan, true) // Standard wöchentlich
                                                }
                                            }
                                            
                                            // Ganze Zeile klickbar machen für Auswahl
                                            holder.itemView.setOnClickListener {
                                                holder.btnAction.performClick()
                                            }
                                        }
                                    }
                                }

                                private fun performSave(plan: TrainingPlanEntity, weekly: Boolean) {
                                    selectedPlan = plan
                                    lifecycleScope.launch {
                                        savePlanToCalendarSync(dateString, plan, weekly)
                                        runOnUiThread {
                                            updateAdapter()
                                            updateCalendar()
                                        }
                                    }
                                }

                                private fun updateToggleColors(vh: PlanVH) {
                                    vh.btnWeekly.isSelected = vh.isWeekly
                                    vh.btnSingle.isSelected = !vh.isWeekly
                                }

                                override fun getItemCount() = items.size
                            }
                        }
                    }
                }
                
                updateAdapter()
            }

            view.findViewById<android.widget.EditText>(R.id.etSearchExerciseInSheet)?.visibility = View.GONE
        }.show()
    }

    private suspend fun savePlanToCalendarSync(date: String, plan: TrainingPlanEntity, isPermanent: Boolean) {
        if (isPermanent) {
            db.calendarDao().deleteFutureRepeats(plan.id, date)
            val dateObj = dbDateFormat.parse(date) ?: Date()

            val weekdays: List<Int>? = try {
                Gson().fromJson(plan.weekdaysJson, object : TypeToken<List<Int>>() {}.type)
            } catch (e: Exception) {
                null
            }

            if (weekdays.isNullOrEmpty()) {
                val startCal = Calendar.getInstance()
                startCal.time = dateObj
                for (i in 0 until 12) {
                    val currentStr = dbDateFormat.format(startCal.time)
                    val existing = db.calendarDao().getPlanForDate(currentStr)
                    if (existing == null || i == 0) {
                        db.calendarDao().insertPlan(CalendarEntity(dateString = currentStr, planId = plan.id, planName = plan.name, isWeekly = true))
                    }
                    startCal.add(Calendar.DAY_OF_YEAR, 7)
                }
            } else {
                val cal = Calendar.getInstance()
                cal.time = dateObj
                cal.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
                
                val startWeek = Calendar.getInstance().apply { time = dateObj }.get(Calendar.WEEK_OF_YEAR)
                val startYear = Calendar.getInstance().apply { time = dateObj }.get(Calendar.YEAR)
                cal.set(Calendar.YEAR, startYear)
                cal.set(Calendar.WEEK_OF_YEAR, startWeek)

                for (w in 0 until 12) {
                    for (dayIdx in weekdays) {
                        val calendarDay = when (dayIdx) {
                            0 -> Calendar.MONDAY
                            1 -> Calendar.TUESDAY
                            2 -> Calendar.WEDNESDAY
                            3 -> Calendar.THURSDAY
                            4 -> Calendar.FRIDAY
                            5 -> Calendar.SATURDAY
                            6 -> Calendar.SUNDAY
                            else -> Calendar.MONDAY
                        }
                        cal.set(Calendar.DAY_OF_WEEK, calendarDay)
                        val currentStr = dbDateFormat.format(cal.time)
                        if (!cal.time.before(dateObj)) {
                            db.calendarDao().deletePlanForDate(currentStr)
                            db.calendarDao().insertPlan(CalendarEntity(currentStr, plan.id, plan.name, true))
                        }
                    }
                    cal.add(Calendar.WEEK_OF_YEAR, 1)
                }
            }
        } else {
            db.calendarDao().insertPlan(CalendarEntity(dateString = date, planId = plan.id, planName = plan.name, isWeekly = false))
        }
        runOnUiThread {
            updateCalendar()
            Toast.makeText(this@TrainingCalendarActivity, "Plan gespeichert!", Toast.LENGTH_SHORT).show()
        }
    }

    private fun savePlanToCalendar(date: String, plan: TrainingPlanEntity, isPermanent: Boolean) {
        lifecycleScope.launch {
            savePlanToCalendarSync(date, plan, isPermanent)
        }
    }

    sealed class PlanSelectionItem(val type: Int) {
        data class Header(val title: String) : PlanSelectionItem(0)
        data class Plan(val plan: TrainingPlanEntity, val isSelected: Boolean, val isWeekly: Boolean = true) : PlanSelectionItem(1)
        object NoPlan : PlanSelectionItem(2)
    }

    class HeaderVH(v: View) : androidx.recyclerview.widget.RecyclerView.ViewHolder(v) {
        val tv = v.findViewById<TextView>(R.id.tvHeaderTitle)
    }

    class PlanVH(v: View) : androidx.recyclerview.widget.RecyclerView.ViewHolder(v) {
        val tvName: TextView = v.findViewById(R.id.tvDayName)
        val tvCategory: TextView = v.findViewById(R.id.tvDate)
        val tvDescription: TextView = v.findViewById(R.id.tvInfo)
        val ivStatus: ImageView = v.findViewById(R.id.ivStatus)
        val toggleContainer: LinearLayout = v.findViewById(R.id.llToggleContainer)
        val btnWeekly: ImageButton = v.findViewById(R.id.btnToggleWeekly)
        val btnSingle: ImageButton = v.findViewById(R.id.btnToggleSingle)
        val actionContainer: View = v.findViewById(R.id.flActionContainer)
        val btnAction: ImageButton = v.findViewById(R.id.btnAction)
        val llMain: LinearLayout = v.findViewById(R.id.llMainContainer)
        var isWeekly = true
    }
}
