package com.example.fitnesskindv6

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.net.URLEncoder

class AdminStudioActivity : AppCompatActivity() {

    private lateinit var rvStudios: RecyclerView
    private val db by lazy { AppDatabase.getDatabase(this) }
    private lateinit var adapter: AdminStudioAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_admin_studio)

        val root = findViewById<View>(R.id.adminStudioRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            findViewById<View>(R.id.adminStudioHeader).setPadding(0, systemBars.top, 0, 0)
            view.setPadding(systemBars.left, 0, systemBars.right, 0)
            windowInsets
        }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        rvStudios = findViewById(R.id.rvStudios)
        rvStudios.layoutManager = LinearLayoutManager(this)
        
        adapter = AdminStudioAdapter(
            onEdit = { showEditDialog(it) },
            onDelete = { showDeleteConfirmation(it) }
        )
        rvStudios.adapter = adapter

        findViewById<View>(R.id.btnAddStudio).setOnClickListener {
            showEditDialog(null)
        }

        lifecycleScope.launch {
            db.studioDao().getAllStudiosFlow().collectLatest {
                adapter.submitList(it)
            }
        }
    }

    private fun extractLatLngFromGoogleMapsUrl(url: String): Pair<Double, Double>? {
        val s = url.trim()
        if (s.isEmpty()) return null
        val pinMatches = Regex("!3d(-?\\d+(?:\\.\\d+)?)!4d(-?\\d+(?:\\.\\d+)?)").findAll(s).toList()
        if (pinMatches.isNotEmpty()) {
            val last = pinMatches.last()
            val lat = last.groupValues[1].toDoubleOrNull()
            val lng = last.groupValues[2].toDoubleOrNull()
            if (lat != null && lng != null) return lat to lng
        }
        val atMatch = Regex("@(-?\\d+(?:\\.\\d+)?),(-?\\d+(?:\\.\\d+)?)").find(s)
        if (atMatch != null) {
            val lat = atMatch.groupValues[1].toDoubleOrNull()
            val lng = atMatch.groupValues[2].toDoubleOrNull()
            if (lat != null && lng != null) return lat to lng
        }
        val qMatch = Regex("[?&](?:q|ll)=(-?\\d+(?:\\.\\d+)?),(-?\\d+(?:\\.\\d+)?)").find(s)
        if (qMatch != null) {
            val lat = qMatch.groupValues[1].toDoubleOrNull()
            val lng = qMatch.groupValues[2].toDoubleOrNull()
            if (lat != null && lng != null) return lat to lng
        }
        return null
    }

    private fun buildAutoGoogleMapsUrl(name: String, address: String): String {
        val query = listOf(name.trim(), address.trim()).filter { it.isNotEmpty() }.joinToString(", ")
        if (query.isEmpty()) return ""
        return "https://www.google.com/maps/search/?api=1&query=" + URLEncoder.encode(query, "UTF-8")
    }

    private fun showEditDialog(studio: StudioEntity?) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_edit_studio, null)
        val etName = dialogView.findViewById<EditText>(R.id.etName)
        val etAddress = dialogView.findViewById<EditText>(R.id.etAddress)
        val etPhone = dialogView.findViewById<EditText>(R.id.etPhone)
        val etGoogleMapsUrl = dialogView.findViewById<EditText>(R.id.etGoogleMapsUrl)
        val btnOpenGoogleMaps = dialogView.findViewById<ImageButton>(R.id.btnOpenGoogleMaps)

        studio?.let {
            etName.setText(it.name)
            etAddress.setText(it.address)
            etPhone.setText(it.phone)
            etGoogleMapsUrl.setText(it.googleMapsUrl)
        }

        btnOpenGoogleMaps.setOnClickListener {
            val customUrl = etGoogleMapsUrl.text.toString().trim()
            val targetUrl = when {
                customUrl.startsWith("http://", ignoreCase = true) || customUrl.startsWith("https://", ignoreCase = true) -> customUrl
                else -> buildAutoGoogleMapsUrl(etName.text.toString(), etAddress.text.toString()).ifEmpty { "https://www.google.com/maps" }
            }
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
            } catch (_: Exception) {
                Toast.makeText(this, "Google Maps konnte nicht geöffnet werden.", Toast.LENGTH_SHORT).show()
            }
        }

        AlertDialog.Builder(this)
            .setView(dialogView)
            .setPositiveButton("Speichern") { _, _ ->
                val name = etName.text.toString().trim()
                val address = etAddress.text.toString().trim()
                val phone = etPhone.text.toString().trim()
                val rawMapsUrl = etGoogleMapsUrl.text.toString().trim()
                val googleMapsUrl = rawMapsUrl.ifEmpty { buildAutoGoogleMapsUrl(name, address) }
                val extractedCoords = extractLatLngFromGoogleMapsUrl(rawMapsUrl)

                if (name.isNotEmpty()) {
                    lifecycleScope.launch {
                        val lat = extractedCoords?.first ?: (studio?.latitude ?: 0.0)
                        val lng = extractedCoords?.second ?: (studio?.longitude ?: 0.0)
                        val newStudio = studio?.copy(
                            name = name,
                            address = address,
                            phone = phone,
                            latitude = lat,
                            longitude = lng,
                            googleMapsUrl = googleMapsUrl
                        ) ?: StudioEntity(
                            name = name,
                            address = address,
                            phone = phone,
                            latitude = lat,
                            longitude = lng,
                            googleMapsUrl = googleMapsUrl
                        )
                        db.studioDao().insertStudio(newStudio)
                        
                        // Sync to Firestore for Admin Web Tool
                        try {
                            val now = System.currentTimeMillis()
                            val studioData = mutableMapOf<String, Any>(
                                "name" to name,
                                "address" to address,
                                "phone" to phone,
                                "latitude" to newStudio.latitude,
                                "longitude" to newStudio.longitude,
                                "googleMapsUrl" to newStudio.googleMapsUrl,
                                "totalMembers" to 0,
                                "totalCancellations" to 0,
                                "monthlyRevenue" to 0.0,
                                "halfYearlyRevenue" to 0.0,
                                "yearlyRevenue" to 0.0,
                                "checkIns24h" to 0,
                                "checkInsWeek" to 0,
                                "checkInsMonth" to 0,
                                "checkIns6Months" to 0,
                                "checkIns12Months" to 0,
                                "memberList" to emptyList<String>(),
                                "lastUpdate" to now
                            )
                            
                            FirebaseFirestore.getInstance()
                                .collection("studios")
                                .document(name)
                                .set(studioData, com.google.firebase.firestore.SetOptions.merge())
                                .await()
                        } catch (e: Exception) {
                            // Silent failure for sync
                        }

                        Toast.makeText(this@AdminStudioActivity, "Studio gespeichert", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun showDeleteConfirmation(studio: StudioEntity) {
        AlertDialog.Builder(this)
            .setTitle("Studio löschen")
            .setMessage("Möchtest du das Studio '${studio.name}' wirklich löschen?")
            .setPositiveButton("Löschen") { _, _ ->
                lifecycleScope.launch {
                    db.studioDao().deleteStudio(studio.id)
                }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    inner class AdminStudioAdapter(
        private val onEdit: (StudioEntity) -> Unit,
        private val onDelete: (StudioEntity) -> Unit
    ) : RecyclerView.Adapter<AdminStudioAdapter.ViewHolder>() {

        private var list = emptyList<StudioEntity>()

        fun submitList(newList: List<StudioEntity>) {
            list = newList
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_studio_admin, parent, false)
            return ViewHolder(v)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val studio = list[position]
            holder.tvName.text = studio.name
            holder.tvAddress.text = studio.address
            holder.btnEdit.setOnClickListener { onEdit(studio) }
            holder.btnDelete.setOnClickListener { onDelete(studio) }
        }

        override fun getItemCount() = list.size

        inner class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            val tvName = v.findViewById<TextView>(R.id.tvStudioName)
            val tvAddress = v.findViewById<TextView>(R.id.tvStudioAddress)
            val btnEdit = v.findViewById<ImageButton>(R.id.btnEdit)
            val btnDelete = v.findViewById<ImageButton>(R.id.btnDelete)
        }
    }
}