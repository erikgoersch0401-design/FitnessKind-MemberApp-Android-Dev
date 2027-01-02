package com.example.fitnesskindv6

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class WettkampfSearchActivity : AppCompatActivity() {

    private lateinit var db: AppDatabase
    private lateinit var rvResults: RecyclerView
    private var isChallengeMode = true
    private var collectJob: Job? = null
    private var fallbackSeedJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_wettkampf_search)
        supportActionBar?.hide()
        CloudContentSyncManager.startRealtimeSync(this)

        db = AppDatabase.getDatabase(this)
        rvResults = findViewById(R.id.rvSearchResults)
        rvResults.layoutManager = LinearLayoutManager(this)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        val btnChallenges = findViewById<Button>(R.id.btnTabChallenges)
        val btnCourses = findViewById<Button>(R.id.btnTabCourses)

        // Initiale UI
        updateTabUI(btnChallenges, btnCourses)

        btnChallenges.setOnClickListener {
            isChallengeMode = true
            updateTabUI(btnChallenges, btnCourses)
            observeData()
        }

        btnCourses.setOnClickListener {
            isChallengeMode = false
            updateTabUI(btnCourses, btnChallenges)
            observeData()
        }

        // Live-Flow starten
        observeData()
    }

    private fun updateTabUI(active: Button, inactive: Button) {
        active.isSelected = true
        inactive.isSelected = false

        active.setTypeface(null, Typeface.BOLD)
        inactive.setTypeface(null, Typeface.NORMAL)

        active.setTextColor(ThemeHelper.getColorFromAttr(this, R.attr.text_primary))
        inactive.setTextColor(ThemeHelper.getColorFromAttr(this, R.attr.text_secondary))

        active.alpha = 1.0f
        inactive.alpha = 1.0f
    }

    private fun observeData() {
        collectJob?.cancel()
        fallbackSeedJob?.cancel()

        collectJob = lifecycleScope.launch {
            if (isChallengeMode) {
                db.challengeDao().getAllChallengesFlow().collectLatest { list ->
                    val filtered = list.filter {
                        it.cloudId.isBlank() || AppLanguageManager.shouldDisplayCloudItemForActiveLanguage(it.language)
                    }
                    rvResults.adapter = ChallengeAdapter(filtered) { challenge ->
                        showChallengeDetails(challenge)
                    }
                    if (list.isEmpty() && !CloudContentSyncManager.hasCloudChallenges.value) {
                        scheduleOfflineSeedIfStillEmpty(forChallenges = true)
                    }
                }
            } else {
                db.courseDao().getAllCoursesFlow().collectLatest { list ->
                    val filtered = list.filter {
                        it.cloudId.isBlank() || AppLanguageManager.shouldDisplayCloudItemForActiveLanguage(it.language)
                    }
                    rvResults.adapter = CourseAdapter(filtered) { course ->
                        showCourseDetails(course)
                    }
                    if (list.isEmpty() && !CloudContentSyncManager.hasCloudCourses.value) {
                        scheduleOfflineSeedIfStillEmpty(forChallenges = false)
                    }
                }
            }
        }
    }

    private fun scheduleOfflineSeedIfStillEmpty(forChallenges: Boolean) {
        if (fallbackSeedJob?.isActive == true) return
        fallbackSeedJob = lifecycleScope.launch {
            delay(2000L)
            if (forChallenges) {
                if (!CloudContentSyncManager.hasCloudChallenges.value && db.challengeDao().getAllChallenges().isEmpty()) {
                    seedChallenges()
                }
            } else {
                if (!CloudContentSyncManager.hasCloudCourses.value && db.courseDao().getAllCourses().isEmpty()) {
                    seedCourses()
                }
            }
        }
    }

    private suspend fun seedChallenges() {
        db.challengeDao().insertChallenge(ChallengeEntity(title = "Bauch Beine Po", description = "Das ultimative Training für einen straffen Körper.", category = "Fitness", date = "15.10.2024", duration = "4 Wochen", difficulty = "Mittel", bannerColor = "#FF4444"))
        db.challengeDao().insertChallenge(ChallengeEntity(title = "1000 Liegestütze", description = "Schaffe 1000 Liegestütze in 30 Tagen und werde zum Fitness-King!", category = "Wettkampf", date = "01.11.2024", duration = "30 Tage", difficulty = "Schwer", bannerColor = "#FF4444"))
        db.challengeDao().insertChallenge(ChallengeEntity(title = "Marathon Hero", description = "Bereite dich auf deinen ersten Marathon vor mit unserem 12-Wochen-Plan.", category = "Laufen", date = "10.12.2024", duration = "12 Wochen", difficulty = "Schwer", bannerColor = "#FF8800"))
    }

    private suspend fun seedCourses() {
        db.courseDao().insertCourse(CourseEntity(title = "Yoga Flow", instructor = "Elena", date = "12.10.2024", time = "18:00 Uhr", duration = "60 Min", description = "Finde deine innere Ruhe und stärke deinen Körper mit fließenden Yoga-Übungen.", bannerColor = "#4444FF"))
        db.courseDao().insertCourse(CourseEntity(title = "HIIT Blast", instructor = "Marcus", date = "13.10.2024", time = "19:30 Uhr", duration = "45 Min", description = "Maximaler Kalorienverbrauch in kürzester Zeit. Nichts für Schwache Nerven!", bannerColor = "#FF4444"))
        db.courseDao().insertCourse(CourseEntity(title = "Rücken-Fit", instructor = "Sarah", date = "14.10.2024", time = "17:00 Uhr", duration = "50 Min", description = "Gezielte Übungen zur Stärkung der Rückenmuskulatur und Verbesserung der Haltung.", bannerColor = "#44AA44"))
    }

    private fun showChallengeDetails(challenge: ChallengeEntity) {
        MenuFactory.createStandardMenu(this, R.layout.bottom_sheet_challenge_details) { view, dialog ->
            val tvTitle = view.findViewById<TextView>(R.id.tvDetailTitle)
            val ivBanner = view.findViewById<ImageView>(R.id.ivDetailBanner)
            val tvInfo = view.findViewById<TextView>(R.id.tvDetailInfo)
            val tvDesc = view.findViewById<TextView>(R.id.tvDetailDescription)
            val swSub = view.findViewById<com.google.android.material.materialswitch.MaterialSwitch>(R.id.swSubscribeDetail)
            val btnAction = view.findViewById<Button>(R.id.btnAction)
            val btnClose = view.findViewById<ImageButton>(R.id.btnCancelDetails)

            tvTitle.text = challenge.title
            val infoParts = listOfNotNull(
                challenge.duration.takeIf { it.isNotBlank() },
                challenge.difficulty.takeIf { it.isNotBlank() },
                challenge.studio.takeIf { it.isNotBlank() }
            )
            tvInfo.text = infoParts.joinToString(" • ")
            tvDesc.text = challenge.description
            swSub.isChecked = challenge.isSubscribed

            CloudMediaLoader.loadBanner(
                imageView = ivBanner,
                rawUrl = challenge.bannerImageUrl,
                fallbackColorHex = challenge.bannerColor.ifBlank { "#FF4444" },
                centerCrop = true
            )

            fun updateSwitchColor(active: Boolean) {
                val color = if (active) ContextCompat.getColor(this, R.color.active_green)
                else ContextCompat.getColor(this, R.color.inactive_red)
                swSub.thumbTintList = ColorStateList.valueOf(color)
                swSub.trackTintList = ColorStateList.valueOf(color).withAlpha(100)
            }
            updateSwitchColor(challenge.isSubscribed)

            swSub.setOnCheckedChangeListener { _, isChecked ->
                updateSwitchColor(isChecked)
                lifecycleScope.launch {
                    db.challengeDao().updateChallenge(challenge.copy(isSubscribed = isChecked))
                }
            }

            btnAction.text = "Teilnehmen"
            btnAction.setOnClickListener {
                if (!swSub.isChecked) swSub.isChecked = true
                dialog.dismiss()
            }
            btnClose.setOnClickListener { dialog.dismiss() }
        }.show()
    }

    private fun showCourseDetails(course: CourseEntity) {
        MenuFactory.createStandardMenu(this, R.layout.bottom_sheet_challenge_details) { view, dialog ->
            val tvTitle = view.findViewById<TextView>(R.id.tvDetailTitle)
            val ivBanner = view.findViewById<ImageView>(R.id.ivDetailBanner)
            val tvInfo = view.findViewById<TextView>(R.id.tvDetailInfo)
            val tvDesc = view.findViewById<TextView>(R.id.tvDetailDescription)
            val swSub = view.findViewById<com.google.android.material.materialswitch.MaterialSwitch>(R.id.swSubscribeDetail)
            val btnAction = view.findViewById<Button>(R.id.btnAction)
            val btnClose = view.findViewById<ImageButton>(R.id.btnCancelDetails)

            tvTitle.text = course.title
            val infoParts = listOfNotNull(
                course.instructor.takeIf { it.isNotBlank() }?.let { "Trainer: $it" },
                course.time.takeIf { it.isNotBlank() },
                course.duration.takeIf { it.isNotBlank() },
                course.studio.takeIf { it.isNotBlank() }
            )
            tvInfo.text = infoParts.joinToString(" • ")
            tvDesc.text = course.description
            swSub.isChecked = course.isSubscribed

            CloudMediaLoader.loadBanner(
                imageView = ivBanner,
                rawUrl = course.bannerImageUrl,
                fallbackColorHex = course.bannerColor.ifBlank { "#4444FF" },
                centerCrop = true
            )

            fun updateSwitchColor(active: Boolean) {
                val color = if (active) ContextCompat.getColor(this, R.color.active_green)
                else ContextCompat.getColor(this, R.color.inactive_red)
                swSub.thumbTintList = ColorStateList.valueOf(color)
                swSub.trackTintList = ColorStateList.valueOf(color).withAlpha(100)
            }
            updateSwitchColor(course.isSubscribed)

            swSub.setOnCheckedChangeListener { _, isChecked ->
                updateSwitchColor(isChecked)
                lifecycleScope.launch {
                    db.courseDao().updateCourse(course.copy(isSubscribed = isChecked))
                }
            }

            btnAction.text = "Kurs buchen"
            btnAction.setOnClickListener {
                if (!swSub.isChecked) swSub.isChecked = true
                dialog.dismiss()
            }
            btnClose.setOnClickListener { dialog.dismiss() }
        }.show()
    }
}

class ChallengeAdapter(
    private val items: List<ChallengeEntity>,
    private val onClick: (ChallengeEntity) -> Unit
) : RecyclerView.Adapter<ChallengeAdapter.VH>() {
    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val date: TextView = v.findViewById(R.id.tvBannerDate)
        val theme: TextView = v.findViewById(R.id.tvBannerTheme)
        val image: ImageView = v.findViewById(R.id.ivBannerImage)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_challenge_banner, parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.date.text = item.date.ifBlank { item.duration }
        holder.theme.text = item.title
        CloudMediaLoader.loadBanner(
            imageView = holder.image,
            rawUrl = item.bannerImageUrl,
            fallbackColorHex = item.bannerColor.ifBlank { "#FF4444" },
            centerCrop = true
        )
        holder.itemView.setOnClickListener { onClick(item) }
    }

    override fun getItemCount() = items.size
}

class CourseAdapter(
    private val items: List<CourseEntity>,
    private val onClick: (CourseEntity) -> Unit
) : RecyclerView.Adapter<CourseAdapter.VH>() {
    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val date: TextView = v.findViewById(R.id.tvBannerDate)
        val theme: TextView = v.findViewById(R.id.tvBannerTheme)
        val image: ImageView = v.findViewById(R.id.ivBannerImage)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_challenge_banner, parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.date.text = listOf(item.date, item.time).filter { it.isNotBlank() }.joinToString(" • ")
        holder.theme.text = item.title
        CloudMediaLoader.loadBanner(
            imageView = holder.image,
            rawUrl = item.bannerImageUrl,
            fallbackColorHex = item.bannerColor.ifBlank { "#4444FF" },
            centerCrop = true
        )
        holder.itemView.setOnClickListener { onClick(item) }
    }

    override fun getItemCount() = items.size
}
