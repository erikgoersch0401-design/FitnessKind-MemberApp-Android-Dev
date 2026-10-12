package com.example.fitnesskindv6

import android.content.Intent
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
import kotlinx.coroutines.launch

class WettkampfSearchActivity : AppCompatActivity() {

    private lateinit var db: AppDatabase
    private lateinit var rvResults: RecyclerView
    private var isChallengeMode = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_wettkampf_search)
        supportActionBar?.hide()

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
            loadData()
        }

        btnCourses.setOnClickListener {
            isChallengeMode = false
            updateTabUI(btnCourses, btnChallenges)
            loadData()
        }

        // Initiale Last
        loadData()
        setupBottomNavigation()
    }

    private fun updateTabUI(active: Button, inactive: Button) {
        active.isSelected = true
        inactive.isSelected = false
        
        active.setTypeface(null, Typeface.BOLD)
        inactive.setTypeface(null, Typeface.NORMAL)
        
        active.setTextColor(Color.WHITE)
        inactive.setTextColor(Color.parseColor("#AAAAAA"))
        
        active.alpha = 1.0f
        inactive.alpha = 1.0f
    }

    private fun setupBottomNavigation() {
        findViewById<View>(R.id.btnNavHome).setOnClickListener {
            val intent = Intent(this, ProfileActivity::class.java)
            intent.putExtra("NAVIGATE_TO", "HOME")
            intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            startActivity(intent)
        }
        findViewById<View>(R.id.btnNavTraining).setOnClickListener {
            val intent = Intent(this, ProfileActivity::class.java)
            intent.putExtra("NAVIGATE_TO", "TRAINING")
            intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            startActivity(intent)
        }
        findViewById<View>(R.id.btnNavCommunity).setOnClickListener {
            val intent = Intent(this, ProfileActivity::class.java)
            intent.putExtra("NAVIGATE_TO", "COMMUNITY")
            intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            startActivity(intent)
        }
        findViewById<View>(R.id.btnNavKiCoach).setOnClickListener {
            val intent = Intent(this, ProfileActivity::class.java)
            intent.putExtra("NAVIGATE_TO", "CROWNBOT")
            intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            startActivity(intent)
        }
    }

    private fun loadData() {
        lifecycleScope.launch {
            if (isChallengeMode) {
                val list = db.challengeDao().getAllChallenges()
                if (list.isEmpty()) {
                    seedChallenges()
                    loadData()
                    return@launch
                }
                rvResults.adapter = ChallengeAdapter(list) { challenge ->
                    showChallengeDetails(challenge)
                }
            } else {
                val list = db.courseDao().getAllCourses()
                if (list.isEmpty()) {
                    seedCourses()
                    loadData()
                    return@launch
                }
                rvResults.adapter = CourseAdapter(list) { course ->
                    showCourseDetails(course)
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
            tvInfo.text = "${challenge.duration} • ${challenge.difficulty}"
            tvDesc.text = challenge.description
            swSub.isChecked = challenge.isSubscribed
            
            ivBanner.setBackgroundColor(Color.parseColor(challenge.bannerColor))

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
            tvInfo.text = "Instructor: ${course.instructor} • ${course.time}"
            tvDesc.text = course.description
            swSub.isChecked = course.isSubscribed
            
            ivBanner.setBackgroundColor(Color.parseColor(course.bannerColor))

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
        holder.date.text = item.date
        holder.theme.text = item.title
        holder.image.setBackgroundColor(Color.parseColor(item.bannerColor))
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
        holder.date.text = item.date
        holder.theme.text = item.title
        holder.image.setBackgroundColor(Color.parseColor(item.bannerColor))
        holder.itemView.setOnClickListener { onClick(item) }
    }
    override fun getItemCount() = items.size
}
