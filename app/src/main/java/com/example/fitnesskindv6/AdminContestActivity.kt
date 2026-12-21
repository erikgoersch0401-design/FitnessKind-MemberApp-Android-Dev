package com.example.fitnesskindv6

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

class AdminContestActivity : AppCompatActivity() {

    private lateinit var rvEntries: RecyclerView
    private val db by lazy { AppDatabase.getDatabase(this) }
    private val sdf = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_admin_contest)

        val root = findViewById<View>(android.R.id.content)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            findViewById<View>(R.id.adminContestHeader)?.setPadding(0, systemBars.top, 0, 0)
            view.setPadding(systemBars.left, 0, systemBars.right, 0)
            windowInsets
        }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        rvEntries = findViewById(R.id.rvContestEntries)
        rvEntries.layoutManager = LinearLayoutManager(this)

        lifecycleScope.launch {
            val entries = db.contestDao().getAllEntries()
            rvEntries.adapter = AdminContestAdapter(entries)
        }
    }

    inner class AdminContestAdapter(private val list: List<ContestEntry>) :
        RecyclerView.Adapter<AdminContestAdapter.ViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val v = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_contest_entry_admin, parent, false)
            return ViewHolder(v)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val entry = list[position]
            holder.tvName.text = entry.name
            holder.tvDetails.text = "Email: ${entry.email}\nPhone: ${entry.phone}\nDatum: ${sdf.format(Date(entry.timestamp))}"
            holder.tvPrize.text = "Gewinn: ${entry.prizeName} (${entry.prizeCategory})"
        }

        override fun getItemCount() = list.size

        inner class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            val tvName = v.findViewById<TextView>(R.id.tvName)
            val tvDetails = v.findViewById<TextView>(R.id.tvDetails)
            val tvPrize = v.findViewById<TextView>(R.id.tvPrize)
        }
    }
}