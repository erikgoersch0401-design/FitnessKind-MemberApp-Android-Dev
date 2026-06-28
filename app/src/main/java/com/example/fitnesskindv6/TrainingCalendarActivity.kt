package com.example.fitnesskindv6

import androidx.core.content.ContextCompat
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
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class TrainingCalendarActivity : AppCompatActivity() {

    private lateinit var tvWeekRange: TextView
    private lateinit var daysContainer: LinearLayout
    private lateinit var db: AppDatabase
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
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
        db = AppDatabase.getDatabase(this)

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

            cbPlans.isChecked = showPlans
            cbContests.isChecked = showContests
            cbCourses.isChecked = showCourses

            cbPlans.setOnCheckedChangeListener { _, isChecked ->
                showPlans = isChecked
                updateCalendar()
            }
            cbContests.setOnCheckedChangeListener { _, isChecked ->
                showContests = isChecked
                updateCalendar()
            }
            cbCourses.setOnCheckedChangeListener { _, isChecked ->
                showCourses = isChecked
                updateCalendar()
            }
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
        
        val llMainContainer = view.findViewById<LinearLayout>(R.id.llMainContainer)
        val llMiddleBlock = view.findViewById<LinearLayout>(R.id.llMiddleBlock)
        val tvDayName = view.findViewById<TextView>(R.id.tvDayName)
        val tvDate = view.findViewById<TextView>(R.id.tvDate)
        val tvInfo = view.findViewById<TextView>(R.id.tvInfo)
        val btnAdd = view.findViewById<ImageButton>(R.id.btnAddTrainingToDay)
        val ivStatus = view.findViewById<ImageView>(R.id.ivStatus)

        tvDayName.text = dayFormat.format(date)
        tvDate.text = dateFormat.format(date)

        val dateString = dbDateFormat.format(date)
        val todayString = dbDateFormat.format(today.time)

        // Reset and set default background (light grey)
        llMainContainer.setBackgroundColor(Color.parseColor("#F5F5F5"))
        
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
            val courses = if (showCourses) db.courseDao().getAllCourses().filter { it.date == dateString && it.isSubscribed } else emptyList()
            // Assume contests also have a date and subscription logic, for now using a placeholder filter
            val contests = if (showContests) db.contestDao().getAllEntries().filter { 
                val contestDate = SimpleDateFormat("yyyy-MM-dd", Locale.GERMAN).format(it.timestamp)
                contestDate == dateString 
            } else emptyList()

            runOnUiThread {
                val infoText = mutableListOf<String>()
                if (planned != null) infoText.add(planned.planName)
                courses.forEach { infoText.add(it.title) }
                contests.forEach { infoText.add(it.prizeName) }

                if (infoText.isNotEmpty()) {
                    tvInfo.text = infoText.joinToString("\n")
                    tvInfo.setTextColor(Color.parseColor("#E53935"))
                    tvInfo.setTypeface(null, android.graphics.Typeface.BOLD)
                    
                    if (dateString < todayString) {
                        ivStatus.setImageResource(android.R.drawable.checkbox_on_background)
                        ivStatus.setColorFilter(Color.parseColor("#4CAF50"))
                    } else {
                        ivStatus.setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
                        ivStatus.setColorFilter(Color.GRAY)
                    }
                } else {
                    tvInfo.text = "Keine Einträge"
                    tvInfo.setTextColor(Color.GRAY)
                    tvInfo.setTypeface(null, android.graphics.Typeface.NORMAL)
                    ivStatus.setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
                    ivStatus.setColorFilter(Color.GRAY)
                }
            }
        }

        btnAdd.setOnClickListener {
            showPlanSelectionMenu(dateString)
        }
        
        daysContainer.addView(view)
    }

    private fun showPlanSelectionMenu(dateString: String) {
        MenuFactory.createStandardMenu(this, R.layout.layout_exercise_selection_full) { view, dialog ->
            val tvTitle = view.findViewById<TextView>(R.id.tvTitleSelection)
            tvTitle?.text = "Plan auswählen"

            val rv = view.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rvExerciseSelectionInSheet)
            val btnDone = view.findViewById<android.widget.Button>(R.id.btnDoneSelection)
            val llPermanent = view.findViewById<android.widget.LinearLayout>(R.id.llPermanentOption)
            val switchPermanent = view.findViewById<com.google.android.material.switchmaterial.SwitchMaterial>(R.id.switchPermanent)

            // Switch Styling für Light Mode (Grün/Rot)
            val states = arrayOf(
                intArrayOf(android.R.attr.state_checked),
                intArrayOf(-android.R.attr.state_checked)
            )
            val thumbColors = intArrayOf(
                Color.parseColor("#4CAF50"), // Grün wenn an
                Color.parseColor("#F44336")  // Rot wenn aus
            )
            val trackColors = intArrayOf(
                Color.parseColor("#4CAF50").let { Color.argb(100, Color.red(it), Color.green(it), Color.blue(it)) },
                Color.parseColor("#F44336").let { Color.argb(100, Color.red(it), Color.green(it), Color.blue(it)) }
            )
            switchPermanent?.thumbTintList = ColorStateList(states, thumbColors)
            switchPermanent?.trackTintList = ColorStateList(states, trackColors)

            llPermanent?.visibility = View.VISIBLE
            btnDone?.visibility = View.VISIBLE
            btnDone?.text = "Speichern"
            btnDone?.setOnClickListener { dialog.dismiss() }

            rv.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(this)

            var selectedPlan: TrainingPlanEntity? = null

            lifecycleScope.launch {
                val subscribedPlans = db.trainingPlanDao().getSubscribedPlans()
                val currentPlanEntity = db.calendarDao().getPlanForDate(dateString)
                
                fun updateAdapter() {
                    val items = mutableListOf<PlanSelectionItem>()
                    items.add(PlanSelectionItem.Header("Ausgewählt"))
                    if (selectedPlan != null) {
                        items.add(PlanSelectionItem.Plan(selectedPlan!!, true))
                    } else if (currentPlanEntity != null && selectedPlan == null) {
                         val plan = subscribedPlans.find { it.id == currentPlanEntity.planId }
                         if (plan != null) {
                             selectedPlan = plan
                             items.add(PlanSelectionItem.Plan(plan, true))
                         } else {
                             items.add(PlanSelectionItem.NoPlan)
                         }
                    } else {
                        items.add(PlanSelectionItem.NoPlan)
                    }

                    items.add(PlanSelectionItem.Header("Verfügbar"))
                    subscribedPlans.forEach { plan ->
                        items.add(PlanSelectionItem.Plan(plan, false))
                    }

                    runOnUiThread {
                        rv.adapter = object : androidx.recyclerview.widget.RecyclerView.Adapter<androidx.recyclerview.widget.RecyclerView.ViewHolder>() {
                            override fun getItemViewType(position: Int): Int = items[position].type
                            override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): androidx.recyclerview.widget.RecyclerView.ViewHolder {
                                return when (viewType) {
                                    0 -> HeaderVH(LayoutInflater.from(parent.context).inflate(R.layout.item_plan_selection_header, parent, false))
                                    1 -> PlanVH(LayoutInflater.from(parent.context).inflate(R.layout.item_exercise_selection, parent, false))
                                    else -> {
                                        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_plan_selection_header, parent, false)
                                        val vh = HeaderVH(v)
                                        vh.tv.text = "Kein Plan ausgewählt"
                                        vh.tv.setTypeface(null, android.graphics.Typeface.NORMAL)
                                        vh.tv.setTextColor(Color.GRAY)
                                        vh
                                    }
                                }
                            }

                            override fun onBindViewHolder(holder: androidx.recyclerview.widget.RecyclerView.ViewHolder, position: Int) {
                                val item = items[position]
                                if (holder is HeaderVH && item is PlanSelectionItem.Header) {
                                    holder.tv.text = item.title
                                } else if (holder is PlanVH && item is PlanSelectionItem.Plan) {
                                    holder.tv.text = item.plan.name
                                    holder.cb.visibility = View.GONE
                                    holder.tvStats.visibility = View.GONE
                                    
                                    if (item.isSelected) {
                                        holder.btnEdit.setImageResource(android.R.drawable.ic_menu_delete)
                                        holder.btnEdit.setOnClickListener {
                                            selectedPlan = null
                                            lifecycleScope.launch {
                                                db.calendarDao().deletePlanForDate(dateString)
                                                runOnUiThread { 
                                                    updateCalendar()
                                                    updateAdapter() 
                                                }
                                            }
                                        }
                                    } else {
                                        holder.btnEdit.setImageResource(android.R.drawable.ic_input_add)
                                        holder.btnEdit.setOnClickListener {
                                            selectedPlan = item.plan
                                            val isPermanent = switchPermanent?.isChecked ?: true
                                            savePlanToCalendar(dateString, item.plan, isPermanent)
                                            updateAdapter()
                                        }
                                    }
                                }
                            }
                            override fun getItemCount() = items.size
                        }
                    }
                }
                
                updateAdapter()
            }

            view.findViewById<android.widget.EditText>(R.id.etSearchExerciseInSheet)?.visibility = View.GONE
        }.show()
    }

    private fun savePlanToCalendar(date: String, plan: TrainingPlanEntity, isPermanent: Boolean) {
        lifecycleScope.launch {
            if (isPermanent) {
                val startCal = Calendar.getInstance()
                startCal.time = dbDateFormat.parse(date) ?: Date()
                for (i in 0 until 12) {
                    val currentStr = dbDateFormat.format(startCal.time)
                    db.calendarDao().insertPlan(CalendarEntity(dateString = currentStr, planId = plan.id, planName = plan.name))
                    startCal.add(Calendar.DAY_OF_YEAR, 7)
                }
            } else {
                db.calendarDao().insertPlan(CalendarEntity(dateString = date, planId = plan.id, planName = plan.name))
            }
            runOnUiThread {
                updateCalendar()
                Toast.makeText(this@TrainingCalendarActivity, "Plan gespeichert!", Toast.LENGTH_SHORT).show()
            }
        }
    }

    sealed class PlanSelectionItem(val type: Int) {
        data class Header(val title: String) : PlanSelectionItem(0)
        data class Plan(val plan: TrainingPlanEntity, val isSelected: Boolean) : PlanSelectionItem(1)
        object NoPlan : PlanSelectionItem(2)
    }

    class HeaderVH(v: View) : androidx.recyclerview.widget.RecyclerView.ViewHolder(v) {
        val tv = v.findViewById<TextView>(R.id.tvHeaderTitle)
    }

    class PlanVH(v: View) : androidx.recyclerview.widget.RecyclerView.ViewHolder(v) {
        val tv = v.findViewById<TextView>(R.id.tvExerciseName)
        val tvStats = v.findViewById<TextView>(R.id.tvExerciseStats)
        val cb = v.findViewById<android.widget.CheckBox>(R.id.cbExercise)
        val btnEdit = v.findViewById<ImageButton>(R.id.btnEditStats)
    }
}
