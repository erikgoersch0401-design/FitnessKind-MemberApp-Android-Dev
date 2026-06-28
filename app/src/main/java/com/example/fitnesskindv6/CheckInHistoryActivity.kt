package com.example.fitnesskindv6

import android.os.Bundle
import android.widget.ImageButton
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CheckInRecord(
    val studio: String,
    val datum: String,
    val checkIn: String,
    val checkOut: String,
    val gesamt: String
)

class CheckInHistoryActivity : AppCompatActivity() {
    private val db by lazy { AppDatabase.getDatabase(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_check_in_history)
        supportActionBar?.hide()

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
            finish()
        }

        val recyclerView = findViewById<RecyclerView>(R.id.rvCheckInHistory)
        recyclerView.layoutManager = LinearLayoutManager(this)
        
        lifecycleScope.launch {
            val checkIns = db.checkInDao().getAllCheckIns()
            val sdfDate = SimpleDateFormat("dd.MM.yyyy", Locale.GERMAN)
            val sdfTime = SimpleDateFormat("HH:mm", Locale.GERMAN)

            val records = checkIns.map { entity ->
                val date = sdfDate.format(Date(entity.timestampIn))
                val inTime = sdfTime.format(Date(entity.timestampIn))
                val outTime = if (entity.timestampOut != null) sdfTime.format(Date(entity.timestampOut)) else "--:--"
                
                var gesamt = "--"
                if (entity.timestampOut != null) {
                    val diffMs = entity.timestampOut - entity.timestampIn
                    val hours = diffMs / (1000 * 60 * 60)
                    val minutes = (diffMs / (1000 * 60)) % 60
                    gesamt = "${hours}h ${minutes}m"
                }

                CheckInRecord(entity.studioName, date, inTime, outTime, gesamt)
            }
            recyclerView.adapter = CheckInHistoryAdapter(records)
        }
    }
}

class CheckInHistoryAdapter(private val records: List<CheckInRecord>) :
    RecyclerView.Adapter<CheckInHistoryAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvStudio: TextView = view.findViewById(R.id.tvStudio)
        val tvDatum: TextView = view.findViewById(R.id.tvDatum)
        val tvCheckIn: TextView = view.findViewById(R.id.tvCheckIn)
        val tvCheckOut: TextView = view.findViewById(R.id.tvCheckOut)
        val tvGesamt: TextView = view.findViewById(R.id.tvGesamt)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_check_in_record, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val record = records[position]
        holder.tvStudio.text = record.studio
        holder.tvDatum.text = record.datum
        holder.tvCheckIn.text = record.checkIn
        
        // "Check-Out" als Wort einfügen wenn vorhanden, sonst nur Zeit
        if (record.checkOut != "--:--") {
            holder.tvCheckOut.text = "Check-Out\n${record.checkOut}"
        } else {
            holder.tvCheckOut.text = record.checkOut
        }

        holder.tvGesamt.text = record.gesamt
    }

    override fun getItemCount() = records.size
}
