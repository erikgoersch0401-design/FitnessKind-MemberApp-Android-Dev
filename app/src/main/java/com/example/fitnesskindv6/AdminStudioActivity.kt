package com.example.fitnesskindv6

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
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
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

    private fun showEditDialog(studio: StudioEntity?) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_edit_studio, null)
        val etName = dialogView.findViewById<EditText>(R.id.etName)
        val etAddress = dialogView.findViewById<EditText>(R.id.etAddress)
        val etPhone = dialogView.findViewById<EditText>(R.id.etPhone)

        studio?.let {
            etName.setText(it.name)
            etAddress.setText(it.address)
            etPhone.setText(it.phone)
        }

        AlertDialog.Builder(this)
            .setView(dialogView)
            .setPositiveButton("Speichern") { _, _ ->
                val name = etName.text.toString()
                val address = etAddress.text.toString()
                val phone = etPhone.text.toString()

                if (name.isNotEmpty()) {
                    lifecycleScope.launch {
                        val newStudio = studio?.copy(name = name, address = address, phone = phone)
                            ?: StudioEntity(name = name, address = address, phone = phone)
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
                            
                            // If updating, we might want to preserve stats, 
                            // but for now we initialize/update the basic info.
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