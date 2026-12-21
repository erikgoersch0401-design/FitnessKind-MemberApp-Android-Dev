package com.example.fitnesskindv6

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

class AdminTrainingPlansActivity : AppCompatActivity() {

    private lateinit var rvPlans: RecyclerView
    private val db by lazy { AppDatabase.getDatabase(this) }
    private lateinit var adapter: AdminPlanAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_admin_training_plans)

        val root = findViewById<View>(android.R.id.content)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            findViewById<View>(R.id.adminTrainingPlansHeader)?.setPadding(0, systemBars.top, 0, 0)
            view.setPadding(systemBars.left, 0, systemBars.right, 0)
            windowInsets
        }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        rvPlans = findViewById(R.id.rvTrainingPlans)
        rvPlans.layoutManager = LinearLayoutManager(this)

        adapter = AdminPlanAdapter(
            onEdit = { 
                // In a real app, navigate to an edit activity. 
                // For now, show a toast or a simple rename dialog.
                Toast.makeText(this, "Edit: ${it.name}", Toast.LENGTH_SHORT).show()
            },
            onDelete = { showDeleteConfirmation(it) }
        )
        rvPlans.adapter = adapter

        findViewById<View>(R.id.btnAddPlan).setOnClickListener {
            Toast.makeText(this, "Funktion zur Erstellung folgt", Toast.LENGTH_SHORT).show()
        }

        lifecycleScope.launch {
            db.trainingPlanDao().getAllPlansFlow().collectLatest {
                adapter.submitList(it)
            }
        }
    }

    private fun showDeleteConfirmation(plan: TrainingPlanEntity) {
        AlertDialog.Builder(this)
            .setTitle("Plan löschen")
            .setMessage("Möchtest du den Plan '${plan.name}' wirklich löschen?")
            .setPositiveButton("Löschen") { _, _ ->
                lifecycleScope.launch {
                    db.trainingPlanDao().deletePlan(plan)
                    
                    // Sync to Firestore
                    try {
                        val allPlans = db.trainingPlanDao().getAllPlans()
                        FirestoreSyncHelper.syncTrainingPlans(allPlans)
                    } catch (e: Exception) {}
                }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    inner class AdminPlanAdapter(
        private val onEdit: (TrainingPlanEntity) -> Unit,
        private val onDelete: (TrainingPlanEntity) -> Unit
    ) : RecyclerView.Adapter<AdminPlanAdapter.ViewHolder>() {

        private var list = emptyList<TrainingPlanEntity>()

        fun submitList(newList: List<TrainingPlanEntity>) {
            list = newList
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_training_plan_admin, parent, false)
            return ViewHolder(v)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val plan = list[position]
            holder.tvName.text = plan.name
            holder.tvCategory.text = plan.category
            holder.tvCreator.text = "Erstellt von: ${plan.creatorName}"
            holder.btnEdit.setOnClickListener { onEdit(plan) }
            holder.btnDelete.setOnClickListener { onDelete(plan) }
        }

        override fun getItemCount() = list.size

        inner class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            val tvName = v.findViewById<TextView>(R.id.tvPlanName)
            val tvCategory = v.findViewById<TextView>(R.id.tvPlanCategory)
            val tvCreator = v.findViewById<TextView>(R.id.tvCreator)
            val btnEdit = v.findViewById<View>(R.id.btnEdit)
            val btnDelete = v.findViewById<View>(R.id.btnDelete)
        }
    }
}