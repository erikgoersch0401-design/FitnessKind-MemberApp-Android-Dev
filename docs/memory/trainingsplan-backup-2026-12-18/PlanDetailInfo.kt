package com.example.fitnesskindv6

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.toColorInt
import kotlin.math.abs

data class ParsedExercise(
    val name: String,
    val stats: String,
    val machineSettings: String,
    val note: String = ""
) {
    val hasSettings get() = machineSettings.isNotBlank()
    val hasNote get() = note.isNotBlank()
}

object ExerciseParser {
    private val settingsRegex = Regex("\\[(.*?)\\]")
    private val noteRegex = Regex("\\{(.*?)\\}")

    fun parse(raw: String): ParsedExercise {
        val name = raw.substringBefore("|").trim()
        val rest = raw.substringAfter("|", "")
        
        val note = noteRegex.find(rest)?.groupValues?.get(1) ?: ""
        val restNoNote = rest.replace(noteRegex, "").trim()

        val settings = settingsRegex.find(restNoNote)?.groupValues?.get(1)
            ?.replace("|", " | ")
            ?.replace(":", ": ") ?: ""
        val stats = restNoNote.replace(settingsRegex, "").trim()
        
        return ParsedExercise(name, stats, settings, note)
    }

    fun parseAll(json: String): List<ParsedExercise> =
        json.split(";").filter { it.isNotBlank() && it.contains("|") }.map { parse(it) }
}

class PlanInfoSwitcher(
    private val onSwitch: (slideIndex: Int) -> Unit,
    private val getDelay: (slideIndex: Int) -> Long
) {
    private val handler = Handler(Looper.getMainLooper())
    var currentSlide = 0
        private set
    private var maxSlides = 1

    private val runnable = Runnable {
        nextSlide()
    }

    fun setMaxSlides(count: Int) {
        maxSlides = if (count > 0) count else 1
        if (currentSlide >= maxSlides) currentSlide = 0
    }

    fun nextSlide() {
        handler.removeCallbacks(runnable)
        currentSlide = (currentSlide + 1) % maxSlides
        onSwitch(currentSlide)
        handler.postDelayed(runnable, getDelay(currentSlide))
    }

    fun prevSlide() {
        handler.removeCallbacks(runnable)
        currentSlide = if (currentSlide <= 0) maxSlides - 1 else currentSlide - 1
        onSwitch(currentSlide)
        handler.postDelayed(runnable, getDelay(currentSlide))
    }

    fun reset() {
        handler.removeCallbacks(runnable)
        currentSlide = 0
        onSwitch(0)
    }

    fun start() {
        stop()
        if (maxSlides > 1) {
            handler.postDelayed(runnable, getDelay(currentSlide))
        }
    }

    fun stop() {
        handler.removeCallbacks(runnable)
    }
}

fun TextView.setTextFade(newText: CharSequence, duration: Long = 200L) {
    if (text.toString() == newText.toString()) return
    animate().cancel()
    animate().alpha(0f).setDuration(duration).withEndAction {
        text = newText
        isSelected = true
        animate().alpha(1f).setDuration(duration).start()
    }.start()
}

class PlanDetailInfoController(
    root: View,
    private val plan: TrainingPlanEntity
) {
    private val inflater = LayoutInflater.from(root.context)
    private val llExercises = root.findViewById<LinearLayout>(R.id.llExercises)
    private val tvDetailSubtitle = root.findViewById<TextView>(R.id.tvDetailSubtitle)
    private val tvPlanDescriptionStatic = root.findViewById<TextView>(R.id.tvDetailDescription)

    private val exercises = ExerciseParser.parseAll(plan.exercisesJson)
    private val anySettings = exercises.any { it.hasSettings }
    private val anyNote = exercises.any { it.hasNote }

    // Slide mapping: 0=Stats, 1=Settings, 2=Muscles, 3=Description, 4=Notes
    private val slides = mutableListOf<Int>()
    private val statViews = mutableListOf<Pair<ParsedExercise, TextView>>()
    private var exerciseMode = true

    private val switcher = PlanInfoSwitcher(
        onSwitch = { slideIndex -> updateUIForSlide(slideIndex) },
        getDelay = { slideIndex -> calculateDelay(slideIndex) }
    )

    init {
        // Hide static description if we are going to show it in the slides
        tvPlanDescriptionStatic?.visibility = View.GONE
    }

    private fun calculateDelay(slideIndex: Int): Long {
        val slideType = slides.getOrNull(slideIndex) ?: 0
        return when (slideType) {
            3 -> { // Description
                val length = plan.description.length
                (length * 100L).coerceIn(5000L, 20000L)
            }
            4 -> { // Note
                val maxNoteLength = exercises.filter { it.hasNote }.maxOfOrNull { it.note.length } ?: 0
                (maxNoteLength * 100L).coerceIn(5000L, 15000L)
            }
            else -> 5000L
        }
    }

    private fun updateUIForSlide(slideIndex: Int) {
        val slideType = slides.getOrNull(slideIndex) ?: 0
        updateSubtitle(slideType)
        statViews.forEach { (ex, tv) ->
            tv.setTextFade(textForSlide(ex, slideType))
        }
    }

    private fun textForSlide(ex: ParsedExercise, slideType: Int): String = when (slideType) {
        0 -> ex.stats
        1 -> if (ex.hasSettings) ex.machineSettings else ex.stats
        2 -> plan.musclesJson.replace(",", " | ")
        3 -> plan.description
        4 -> if (ex.hasNote) ex.note else ex.stats
        else -> ex.stats
    }

    private fun updateSubtitle(slideType: Int) {
        tvDetailSubtitle?.visibility = if (slideType == 2) View.VISIBLE else View.GONE
        if (slideType == 2) {
            tvDetailSubtitle?.text = "Zielmuskulatur"
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addRow(name: String, info: String, colorHex: String): View {
        val row = inflater.inflate(R.layout.item_exercise_detail, llExercises, false)
        val tvName = row.findViewById<TextView>(R.id.tvExerciseName)
        tvName.text = name
        tvName.isSelected = true

        val tvStats = row.findViewById<TextView>(R.id.tvExerciseStats)
        tvStats.text = info
        tvStats.isSelected = true

        row.findViewById<View>(R.id.viewIndicator).setBackgroundColor(colorHex.toColorInt())

        // Attach swipe detection to each row
        val gd = GestureDetector(row.context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (e1 == null) return false
                val dx = e2.x - e1.x
                if (abs(dx) > 100 && abs(vx) > 500) {
                    if (dx > 0) switcher.prevSlide() else switcher.nextSlide()
                    return true
                }
                return false
            }
            // Allow vertical scrolling to pass through
            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                return abs(dx) > abs(dy)
            }
        })
        row.setOnTouchListener { _, event -> gd.onTouchEvent(event) }

        llExercises.addView(row)
        return row
    }

    fun setExerciseMode(isExerciseMode: Boolean) {
        exerciseMode = isExerciseMode
        renderList()
    }

    fun stop() = switcher.stop()

    fun renderList() {
        switcher.stop()
        llExercises.removeAllViews()
        statViews.clear()

        slides.clear()
        if (exerciseMode) {
            slides.add(0) // Stats
            if (anySettings) slides.add(1) // Settings
            if (anyNote) slides.add(4) // Note
            if (plan.musclesJson.isNotBlank()) slides.add(2) // Muscles
            if (plan.description.isNotBlank()) slides.add(3) // Description

            switcher.setMaxSlides(slides.size)
            switcher.reset()

            if (plan.warmupMinutes > 0) addRow("Warm-up", "${plan.warmupMinutes} Min", "#4CAF50")
            exercises.forEach { ex ->
                val row = addRow(ex.name, textForSlide(ex, slides[0]), "#FFC107")
                statViews.add(ex to row.findViewById(R.id.tvExerciseStats))
            }
            if (plan.cooldownMinutes > 0) addRow("Cool-down", "${plan.cooldownMinutes} Min", "#F44336")

            if (slides.size > 1) switcher.start()
        } else {
            // Static Muscle Mode
            tvDetailSubtitle?.text = "Zielmuskulatur"
            tvDetailSubtitle?.visibility = View.VISIBLE
            val muscles = plan.musclesJson.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            muscles.forEach { muscle ->
                addRow(muscle, "Primäre Zielmuskulatur", "#2196F3")
            }
        }
    }
}
