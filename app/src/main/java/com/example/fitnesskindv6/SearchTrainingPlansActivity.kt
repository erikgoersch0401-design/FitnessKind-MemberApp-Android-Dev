package com.example.fitnesskindv6

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.core.content.ContextCompat
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import kotlinx.coroutines.launch

class SearchTrainingPlansActivity : AppCompatActivity() {

    private val db by lazy { AppDatabase.getDatabase(this) }
    private lateinit var adapter: TrainingPlanAdapter
    // Wir speichern den Modus: true = Übungen (Sätze), false = Muskeln
    private var isExerciseMode = true

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_search_training_plans)
        supportActionBar?.hide()

        setupUI()
        lifecycleScope.launch { loadAllPlans() }
        setupBottomNavigation()
    }

    private fun setupBottomNavigation() {
        findViewById<android.view.View>(R.id.btnNavHome).setOnClickListener {
            val intent = android.content.Intent(this, ProfileActivity::class.java)
            intent.putExtra("NAVIGATE_TO", "HOME")
            intent.flags = android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
            startActivity(intent)
        }
        findViewById<android.view.View>(R.id.btnNavTraining).setOnClickListener {
            val intent = android.content.Intent(this, ProfileActivity::class.java)
            intent.putExtra("NAVIGATE_TO", "TRAINING")
            intent.flags = android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
            startActivity(intent)
        }
        findViewById<android.view.View>(R.id.btnNavCommunity).setOnClickListener {
            val intent = android.content.Intent(this, ProfileActivity::class.java)
            intent.putExtra("NAVIGATE_TO", "COMMUNITY")
            intent.flags = android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
            startActivity(intent)
        }
        findViewById<android.view.View>(R.id.btnNavKiCoach).setOnClickListener {
            val intent = android.content.Intent(this, ProfileActivity::class.java)
            intent.putExtra("NAVIGATE_TO", "CROWNBOT")
            intent.flags = android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
            startActivity(intent)
        }
    }

    private fun setupUI() {
        val etSearch = findViewById<EditText>(R.id.etSearchPlan)
        val rvPlans = findViewById<RecyclerView>(R.id.rvPlans)
        val cgCategories = findViewById<ChipGroup>(R.id.chipGroupCategories)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        rvPlans.layoutManager = LinearLayoutManager(this)
        adapter = TrainingPlanAdapter(emptyList())
        rvPlans.adapter = adapter

        etSearch.addTextChangedListener { performSearch(etSearch.text.toString(), getSelectedCategory()) }

        cgCategories.setOnCheckedStateChangeListener { group, checkedIds ->
            // Update Chip UI for bubble style
            for (i in 0 until group.childCount) {
                val chip = group.getChildAt(i) as? Chip
                chip?.let {
                    if (it.id in checkedIds) {
                        it.setTypeface(null, android.graphics.Typeface.BOLD)
                        it.setTextColor(android.graphics.Color.WHITE)
                    } else {
                        it.setTypeface(null, android.graphics.Typeface.NORMAL)
                        it.setTextColor(android.graphics.Color.parseColor("#AAAAAA"))
                    }
                }
            }
            performSearch(etSearch.text.toString(), getSelectedCategory())
        }
    }

    private fun getSelectedCategory(): String? {
        val cgCategories = findViewById<ChipGroup>(R.id.chipGroupCategories)
        val checkedId = cgCategories.checkedChipId
        if (checkedId == View.NO_ID) return null
        return findViewById<Chip>(checkedId).text.toString()
    }

    // --- DAS DYNAMISCHE DETAIL-MENÜ ---
    private fun showPlanDetails(plan: TrainingPlanEntity) {
        MenuFactory.createStandardMenu(this, R.layout.bottom_sheet_plan_details) { view, dialog ->

            val tvDetailName = view.findViewById<TextView>(R.id.tvDetailName)
            val tvCreatorInfo = view.findViewById<TextView>(R.id.tvCreatorInfo)
            val tvPublishDate = view.findViewById<TextView>(R.id.tvPublishDate)
            val tvDescription = view.findViewById<TextView>(R.id.tvDetailDescription)
            val swSubscribe = view.findViewById<com.google.android.material.materialswitch.MaterialSwitch>(R.id.swSubscribeDetail)

            val btnTabExercises = view.findViewById<Button>(R.id.btnTabExercises)
            val btnTabMuscles = view.findViewById<Button>(R.id.btnTabMuscles)
            val llExercises = view.findViewById<LinearLayout>(R.id.llExercises)

            val btnStartPlan = view.findViewById<Button>(R.id.btnStartPlan)
            val btnCancelDetails = view.findViewById<ImageButton>(R.id.btnCancelDetails)
            val btnGeneratePdf = view.findViewById<ImageButton>(R.id.btnGeneratePdf)

            tvDetailName.text = plan.name
            tvCreatorInfo.text = "Von: ${plan.creatorName}"
            tvPublishDate.text = "Veröffentlicht am: ${plan.publishDate}"
            tvDescription.text = plan.description

            // Abo-Schalter Logik
            fun updateSwitchColor(active: Boolean) {
                val color = if (active) {
                    ContextCompat.getColor(this@SearchTrainingPlansActivity, R.color.active_green)
                } else {
                    ContextCompat.getColor(this@SearchTrainingPlansActivity, R.color.inactive_red)
                }
                swSubscribe.thumbTintList = android.content.res.ColorStateList.valueOf(color)
                swSubscribe.trackTintList = android.content.res.ColorStateList.valueOf(color).withAlpha(100)
            }

            swSubscribe.isChecked = plan.isSubscribed
            updateSwitchColor(plan.isSubscribed)

            swSubscribe.setOnCheckedChangeListener { _, isChecked ->
                updateSwitchColor(isChecked)
                lifecycleScope.launch {
                    val updatedPlan = plan.copy(isSubscribed = isChecked)
                    db.trainingPlanDao().updatePlan(updatedPlan)
                    // Optional: Liste im Hintergrund aktualisieren
                    loadAllPlans()
                }
            }

            isExerciseMode = true
            updateTabUI(btnTabExercises, btnTabMuscles)
            updateDetailList(plan, llExercises)

            btnTabExercises.setOnClickListener {
                isExerciseMode = true
                updateTabUI(btnTabExercises, btnTabMuscles)
                updateDetailList(plan, llExercises)
            }

            btnTabMuscles.setOnClickListener {
                isExerciseMode = false
                updateTabUI(btnTabMuscles, btnTabExercises)
                updateDetailList(plan, llExercises)
            }

            btnStartPlan.setOnClickListener {
                startTraining(plan)
                dialog.dismiss()
            }

            btnCancelDetails.setOnClickListener {
                dialog.dismiss()
            }

            btnGeneratePdf.setOnClickListener {
                val file = TrainingPlanPdfGenerator.generatePlanPdf(this@SearchTrainingPlansActivity, plan)
                if (file != null) {
                    val uri = androidx.core.content.FileProvider.getUriForFile(
                        this@SearchTrainingPlansActivity,
                        "${packageName}.fileprovider",
                        file
                    )
                    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "application/pdf")
                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    try {
                        startActivity(intent)
                    } catch (e: Exception) {
                        android.widget.Toast.makeText(this@SearchTrainingPlansActivity, "Keine PDF-App gefunden", android.widget.Toast.LENGTH_SHORT).show()
                    }
                } else {
                    android.widget.Toast.makeText(this@SearchTrainingPlansActivity, "PDF konnte nicht erstellt werden", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }.show()
    }

    private fun startTraining(plan: TrainingPlanEntity) {
        // Hier wird das Training gestartet. Beispielhaft:
        Toast.makeText(this, "Starte Training: ${plan.name}", Toast.LENGTH_SHORT).show()
        // val intent = Intent(this, ActiveTrainingActivity::class.java)
        // intent.putExtra("PLAN_ID", plan.id)
        // startActivity(intent)
    }

    private fun updateDetailList(plan: TrainingPlanEntity, container: LinearLayout) {
        container.removeAllViews()

        // Übungen parsen
        val exercises = plan.exercisesJson.split(";").filter { it.isNotBlank() }
        
        // Warm-up hinzufügen wenn vorhanden
        if (plan.warmupMinutes > 0) {
            addInfoRow(container, "Warm-up", "${plan.warmupMinutes} Min", Color.parseColor("#4CAF50"))
        }

        exercises.forEach { exStr ->
            val parts = exStr.split("|")
            if (parts.size >= 2) {
                val name = parts[0]
                val stats = parts[1]
                val color = Color.parseColor("#FFC107")
                
                val info = if (isExerciseMode) stats else {
                     plan.musclesJson.split(";").find { it.startsWith(name, true) }
                        ?.substringAfter("|") ?: "Allgemeine Stärkung"
                }
                addInfoRow(container, name, info, color)
            }
        }

        // Cool-down hinzufügen wenn vorhanden
        if (plan.cooldownMinutes > 0) {
            addInfoRow(container, "Cool-down", "${plan.cooldownMinutes} Min", Color.parseColor("#F44336"))
        }
    }

    private fun addInfoRow(container: LinearLayout, name: String, info: String, indicatorColor: Int) {
        val exView = layoutInflater.inflate(R.layout.item_exercise_detail, container, false)
        val tvName = exView.findViewById<TextView>(R.id.tvExerciseName)
        val tvInfo = exView.findViewById<TextView>(R.id.tvExerciseStats)
        val indicator = exView.findViewById<View>(R.id.viewIndicator)

        tvName.text = name
        tvInfo.text = info
        indicator.setBackgroundColor(indicatorColor)
        container.addView(exView)
    }

    private fun updateTabUI(active: Button, inactive: Button) {
        active.isSelected = true
        inactive.isSelected = false

        active.setTypeface(null, android.graphics.Typeface.BOLD)
        inactive.setTypeface(null, android.graphics.Typeface.NORMAL)

        active.setTextColor(android.graphics.Color.WHITE)
        inactive.setTextColor(android.graphics.Color.parseColor("#AAAAAA"))
    }

    // --- STANDARD LOGIK ---
    private fun loadAllPlans() {
        lifecycleScope.launch {
            val existing = db.trainingPlanDao().searchPlans("Ganzkörper Anfänger")
            if (existing.isEmpty()) {
                seedInitialPlans()
            }
            val plans = db.trainingPlanDao().getAllPlans()
            adapter.updatePlans(plans)
        }
    }

    private suspend fun seedInitialPlans() {
        val exercises = listOf(
            "Beinstrecker|3 x 12 - 0kg",
            "Beinbeuger|3 x 12 - 0kg",
            "Rudern|3 x 12 - 0kg",
            "sitzend enger Griff|3 x 12 - 0kg",
            "Rückenstrecker|3 x 12 - 0kg",
            "Brustpresse|3 x 12 - 0kg",
            "Bauchmuskelmaschine|3 x 12 - 0kg"
        ).joinToString(";") + ";"

        val muscles = "Quads;Beinbeuger;Rücken;Rücken;Rücken;Brust;Bauch"

        val beginnerPlan = TrainingPlanEntity(
            name = "Ganzkörper Anfänger",
            category = "Anfänger",
            description = "Ein solider Ganzkörperplan für den Einstieg in das Krafttraining. Fokus auf Grundbewegungen und Maschinenführung.",
            creatorName = "System",
            publishDate = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault()).format(java.util.Date()),
            exercisesJson = exercises,
            musclesJson = muscles,
            warmupMinutes = 10,
            cooldownMinutes = 10,
            isSubscribed = false,
            isCustom = false
        )
        db.trainingPlanDao().insertPlan(beginnerPlan)
    }

    private fun performSearch(query: String, category: String? = null) {
        lifecycleScope.launch {
            val results = if (query.isEmpty() && category == null) {
                db.trainingPlanDao().getAllPlans()
            } else if (category != null && query.isEmpty()) {
                db.trainingPlanDao().getPlansByCategory(category)
            } else if (category != null && query.isNotEmpty()) {
                db.trainingPlanDao().searchPlansByCategory("%$query%", category)
            } else {
                db.trainingPlanDao().searchPlans("%$query%")
            }
            adapter.updatePlans(results)
        }
    }

    inner class TrainingPlanAdapter(private var plans: List<TrainingPlanEntity>) : RecyclerView.Adapter<TrainingPlanAdapter.VH>() {
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val tvName: TextView = v.findViewById(R.id.tvPlanName)
            val btnView: ImageButton = v.findViewById(R.id.btnViewPlan)
            val btnStart: ImageButton = v.findViewById(R.id.btnStartTraining)
            val btnEdit: ImageButton = v.findViewById(R.id.btnEditPlan)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            VH(LayoutInflater.from(parent.context).inflate(R.layout.item_training_plan, parent, false))

        override fun onBindViewHolder(holder: VH, position: Int) {
            val plan = plans[position]
            holder.tvName.text = plan.name
            holder.btnEdit.visibility = View.GONE // Stift-Button entfernen
            
            holder.btnView.setOnClickListener { showPlanDetails(plan) }
            holder.btnStart.setOnClickListener { startTraining(plan) }
        }
        override fun getItemCount() = plans.size
        fun updatePlans(newPlans: List<TrainingPlanEntity>) { plans = newPlans; notifyDataSetChanged() }
    }
}