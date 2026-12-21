package com.example.fitnesskindv6

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class WettkampfActivity : AppCompatActivity() {

    private lateinit var db: AppDatabase
    private lateinit var rvSubscribed: RecyclerView
    private lateinit var tvEmpty: TextView
    private var isChallengeMode = true
    private var collectJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_wettkampf)

        supportActionBar?.hide()
        CloudContentSyncManager.startRealtimeSync(this)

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
        updateTabUI(btnWettkaempfe, btnKurse)

        btnWettkaempfe.setOnClickListener {
            isChallengeMode = true
            updateTabUI(btnWettkaempfe, btnKurse)
            observeSubscribedData()
        }

        btnKurse.setOnClickListener {
            isChallengeMode = false
            updateTabUI(btnKurse, btnWettkaempfe)
            observeSubscribedData()
        }

        findViewById<View>(R.id.btnSearchWettkaempfe).setOnClickListener {
            val intent = Intent(this, WettkampfSearchActivity::class.java)
            startActivity(intent)
        }

        observeSubscribedData()
    }

    private fun updateTabUI(active: Button, inactive: Button) {
        active.isSelected = true
        inactive.isSelected = false

        active.setTypeface(null, android.graphics.Typeface.BOLD)
        inactive.setTypeface(null, android.graphics.Typeface.NORMAL)

        active.setTextColor(ThemeHelper.getColorFromAttr(this, R.attr.text_primary))
        inactive.setTextColor(ThemeHelper.getColorFromAttr(this, R.attr.text_secondary))
    }

    private fun observeSubscribedData() {
        collectJob?.cancel()
        collectJob = lifecycleScope.launch {
            if (isChallengeMode) {
                db.challengeDao().getSubscribedChallengesFlow().collectLatest { list ->
                    if (list.isEmpty()) {
                        tvEmpty.visibility = View.VISIBLE
                        rvSubscribed.visibility = View.GONE
                    } else {
                        tvEmpty.visibility = View.GONE
                        rvSubscribed.visibility = View.VISIBLE
                        rvSubscribed.adapter = ChallengeAdapter(list) { _ ->
                            // Abonnierte Challenge anzeigen
                        }
                    }
                }
            } else {
                db.courseDao().getSubscribedCoursesFlow().collectLatest { list ->
                    if (list.isEmpty()) {
                        tvEmpty.visibility = View.VISIBLE
                        rvSubscribed.visibility = View.GONE
                    } else {
                        tvEmpty.visibility = View.GONE
                        rvSubscribed.visibility = View.VISIBLE
                        rvSubscribed.adapter = CourseAdapter(list) { _ ->
                            // Abonnierten Kurs anzeigen
                        }
                    }
                }
            }
        }
    }
}
