package com.example.fitnesskindv6

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.launch

class WettkampfActivity : AppCompatActivity() {

    private lateinit var db: AppDatabase
    private lateinit var rvSubscribed: RecyclerView
    private lateinit var tvEmpty: TextView
    private var isChallengeMode = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_wettkampf)
        
        supportActionBar?.hide()

        db = AppDatabase.getDatabase(this)
        rvSubscribed = findViewById(R.id.rvSubscribedWettkaempfe)
        tvEmpty = findViewById(R.id.tvNoWettkaempfe)
        rvSubscribed.layoutManager = LinearLayoutManager(this)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
            finish()
        }

        val btnWettkaempfe = findViewById<Button>(R.id.btnTabWettkaempfe)
        val btnKurse = findViewById<Button>(R.id.btnTabKurse)
        
        // Initialer Zustand
        btnWettkaempfe.isSelected = true

        btnWettkaempfe.setOnClickListener {
            isChallengeMode = true
            updateTabUI(btnWettkaempfe, btnKurse)
            loadSubscribedData()
        }

        btnKurse.setOnClickListener {
            isChallengeMode = false
            updateTabUI(btnKurse, btnWettkaempfe)
            loadSubscribedData()
        }

        findViewById<View>(R.id.btnSearchWettkaempfe).setOnClickListener {
            val intent = android.content.Intent(this, WettkampfSearchActivity::class.java)
            startActivity(intent)
        }

        setupBottomNavigation()
    }

    override fun onResume() {
        super.onResume()
        loadSubscribedData()
    }

    private fun updateTabUI(active: Button, inactive: Button) {
        active.isSelected = true
        inactive.isSelected = false
        
        active.setTypeface(null, android.graphics.Typeface.BOLD)
        inactive.setTypeface(null, android.graphics.Typeface.NORMAL)
        
        active.setTextColor(android.graphics.Color.WHITE)
        inactive.setTextColor(android.graphics.Color.parseColor("#AAAAAA"))
    }

    private fun loadSubscribedData() {
        lifecycleScope.launch {
            if (isChallengeMode) {
                val list = db.challengeDao().getSubscribedChallenges()
                if (list.isEmpty()) {
                    tvEmpty.visibility = View.VISIBLE
                    rvSubscribed.visibility = View.GONE
                } else {
                    tvEmpty.visibility = View.GONE
                    rvSubscribed.visibility = View.VISIBLE
                    rvSubscribed.adapter = ChallengeAdapter(list) { challenge ->
                        // Show details if needed, or link to active workout
                    }
                }
            } else {
                val list = db.courseDao().getSubscribedCourses()
                if (list.isEmpty()) {
                    tvEmpty.visibility = View.VISIBLE
                    rvSubscribed.visibility = View.GONE
                } else {
                    tvEmpty.visibility = View.GONE
                    rvSubscribed.visibility = View.VISIBLE
                    rvSubscribed.adapter = CourseAdapter(list) { course ->
                        // Show details or booking info
                    }
                }
            }
        }
    }

    private fun setupBottomNavigation() {
        findViewById<android.view.View>(R.id.navHome).setOnClickListener {
            val intent = android.content.Intent(this, ProfileActivity::class.java)
            intent.putExtra("NAVIGATE_TO", "HOME")
            intent.flags = android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
            startActivity(intent)
        }
        findViewById<android.view.View>(R.id.navTraining).setOnClickListener {
            val intent = android.content.Intent(this, ProfileActivity::class.java)
            intent.putExtra("NAVIGATE_TO", "TRAINING")
            intent.flags = android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
            startActivity(intent)
        }
        findViewById<android.view.View>(R.id.navCommunity).setOnClickListener {
            // Bereits hier
        }
        findViewById<android.view.View>(R.id.navCrownbot).setOnClickListener {
            val intent = android.content.Intent(this, ProfileActivity::class.java)
            intent.putExtra("NAVIGATE_TO", "CROWNBOT")
            intent.flags = android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
            startActivity(intent)
        }
    }
}