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
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.launch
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
    fun parse(raw: String): ParsedExercise =
        TrainingPlanCodec.parseToParsedExercises(raw).firstOrNull()
            ?: ParsedExercise(raw.trim(), "", "", "")

    fun parseAll(json: String): List<ParsedExercise> =
        TrainingPlanCodec.parseToParsedExercises(json)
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

/**
 * Lädt Profilbild, Profilbildrahmen, Verifizierungs-/Rollen-Status und Online-Status
 * für den Ersteller eines Trainingsplans. Falls der Ersteller ein System-/offizieller
 * Nutzer oder unbekannt ist (oder kein eigenes Foto hat), wird automatisch das
 * zentrale Kundenservice-Profilbild geladen.
 */
object PlanCreatorAvatarBinder {
    private val SYSTEM_NAMES = setOf(
        "", "fitnesskind", "fitnesskind team", "system", "admin", "kundenservice", "offiziell", "ersteller"
    )

    private fun isSystemOrOfficialCreator(plan: TrainingPlanEntity): Boolean {
        val uidLower = plan.creatorUid.trim().lowercase(java.util.Locale.ROOT)
        val nameLower = plan.creatorName.trim().lowercase(java.util.Locale.ROOT)
        return plan.isOfficial ||
            uidLower.isEmpty() ||
            uidLower == "kundenservice" ||
            uidLower == "system" ||
            uidLower == "fitnesskind" ||
            uidLower == "admin" ||
            nameLower in SYSTEM_NAMES
    }

    private fun kundenserviceFallbackProfile(existing: UserProfile? = null): UserProfile {
        return existing ?: UserProfile(
            uid = "kundenservice",
            save_username = "kundenservice",
            view_username = "Kundenservice",
            profileName = "Kundenservice",
            isServiceAccount = true,
            isVerified = true,
            isOnline = true,
            userLabel = "Kundenservice",
            categories = listOf("kundenservice")
        )
    }

    fun bind(
        root: View,
        plan: TrainingPlanEntity,
        scope: kotlinx.coroutines.CoroutineScope
    ): () -> Unit {
        val ivAvatar = root.findViewById<android.widget.ImageView>(R.id.ivCreatorAvatar)
        val cardFrame = root.findViewById<com.google.android.material.card.MaterialCardView>(R.id.cardCreatorAvatarFrame)
        val cardOnlineDot = root.findViewById<com.google.android.material.card.MaterialCardView>(R.id.cardCreatorOnlineDot)
        val tvCreatorInfo = root.findViewById<TextView>(R.id.tvCreatorInfo)
        val ivVerified = root.findViewById<android.widget.ImageView>(R.id.ivCreatorVerified)
        val tvStatus = root.findViewById<TextView>(R.id.tvCreatorStatus)

        if (ivAvatar == null) return {}

        val context = root.context
        val selectedRed = ThemeHelper.getColorFromAttr(context, R.attr.selected_red)
        val goldColor = Color.parseColor("#FFD700")
        val onlineGreen = Color.parseColor("#4CAF50")
        val offlineGrey = Color.parseColor("#64748B")
        val staffLabels = setOf("Trainer", "Studioleitung", "Admin", "Kundenservice", "Redakteur", "Empfang", "Service")

        var loadedCreator: UserProfile? = null
        var loadedKundenservice: UserProfile? = null
        val isOfficialFallback = isSystemOrOfficialCreator(plan)

        fun applyVisuals() {
            val act = context as? android.app.Activity
            if (act != null && (act.isFinishing || act.isDestroyed)) return

            val ksProfile = kundenserviceFallbackProfile(loadedKundenservice)
            val creator = loadedCreator

            // 1. Foto: Bei echtem Nutzer mit Foto dessen Foto, sonst Kundenservice-Profilbild
            val (creatorUrl, creatorVer) = if (!isOfficialFallback && creator != null) {
                UserUIHelper.resolveProfilePhoto(creator)
            } else {
                "" to 0L
            }
            val (ksUrl, ksVer) = UserUIHelper.resolveProfilePhoto(ksProfile)

            if (creatorUrl.isNotBlank()) {
                UserUIHelper.loadProfileAvatarUrl(ivAvatar, creatorUrl, creatorVer, defaultPaddingDp = 12)
            } else if (ksUrl.isNotBlank()) {
                UserUIHelper.loadProfileAvatarUrl(ivAvatar, ksUrl, ksVer, defaultPaddingDp = 12)
            } else {
                UserUIHelper.loadProfileAvatarUrl(ivAvatar, null, 0L, defaultPaddingDp = 12)
            }

            // 2. Rahmenfarbe, Verified-Haken, Status-Badge & Online-Punkt
            if (!isOfficialFallback && creator != null) {
                val hasStaffLabel = creator.userLabel in staffLabels ||
                    creator.statusList.any { it in staffLabels } ||
                    creator.isAdmin ||
                    creator.isServiceAccount
                val verified = creator.isVerified || hasStaffLabel
                val displayName = creator.view_username.ifBlank {
                    creator.profileName.ifBlank { plan.creatorName.ifBlank { "Mitglied" } }
                }
                tvCreatorInfo?.text = "Von: $displayName"
                ivVerified?.visibility = if (verified) View.VISIBLE else View.GONE
                cardFrame?.strokeColor = if (verified) goldColor else selectedRed
                cardOnlineDot?.setCardBackgroundColor(if (creator.isOnline) onlineGreen else offlineGrey)
                cardOnlineDot?.visibility = View.VISIBLE

                val roleText = creator.statusList.firstOrNull { it.isNotBlank() && it != "Keines" }
                    ?: creator.userLabel.takeIf { it.isNotBlank() && it != "Keines" && it != "Verifiziert" }
                    ?: if (creator.isAdmin) "Admin" else if (creator.isMember) "Mitglied" else "Community"
                val onlineSuffix = if (creator.isOnline) " · Online" else ""
                tvStatus?.text = "$roleText$onlineSuffix"
                tvStatus?.visibility = View.VISIBLE
            } else {
                val displayName = plan.creatorName.ifBlank { "FitnessKind Kundenservice" }
                tvCreatorInfo?.text = "Von: $displayName"
                ivVerified?.visibility = View.VISIBLE
                cardFrame?.strokeColor = goldColor
                cardOnlineDot?.setCardBackgroundColor(onlineGreen)
                cardOnlineDot?.visibility = View.VISIBLE
                tvStatus?.text = if (plan.isOfficial) "Kundenservice · Offiziell" else "Kundenservice"
                tvStatus?.visibility = View.VISIBLE
            }
        }

        // Sofort initial rendern (mit vorhandenem Kategorie-Foto-Cache)
        UserUIHelper.ensureCategoryPhotoSync()
        applyVisuals()

        val observer: () -> Unit = { applyVisuals() }
        UserUIHelper.addCategoryPhotoObserver(observer)

        // Live aus Firestore + lokalem User-Cache nachladen
        val job = scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val fs = com.google.firebase.Firebase.firestore
                val uidsToFetch = mutableListOf("kundenservice")
                val rawUid = plan.creatorUid.trim()
                if (rawUid.isNotEmpty() && !isOfficialFallback) {
                    uidsToFetch.add(rawUid)
                }
                val fetched = UserUIHelper.fetchUsersByUids(fs, uidsToFetch)
                loadedKundenservice = fetched["kundenservice"]
                if (rawUid.isNotEmpty() && !isOfficialFallback) {
                    loadedCreator = fetched[rawUid]
                }
                // Fallback für eigene lokale Pläne ohne creatorUid: aktuellen angemeldeten Nutzer prüfen
                if (loadedCreator == null && !isOfficialFallback && plan.isCustom) {
                    try {
                        val localUser = AppDatabase.getDatabase(context).userDao().getCurrentUser()
                        if (localUser != null && (plan.creatorName.isBlank() ||
                                localUser.view_username.equals(plan.creatorName, ignoreCase = true) ||
                                localUser.save_username.equals(plan.creatorName, ignoreCase = true))) {
                            val localFetched = UserUIHelper.fetchUsersByUids(fs, listOf(localUser.uid))
                            loadedCreator = localFetched[localUser.uid]
                        }
                    } catch (_: Exception) {}
                }
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    applyVisuals()
                }
            } catch (_: Exception) {}
        }

        return {
            UserUIHelper.removeCategoryPhotoObserver(observer)
            job.cancel()
        }
    }
}
