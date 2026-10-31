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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class SearchTrainingPlansActivity : AppCompatActivity() {

    private val db by lazy { AppDatabase.getDatabase(this) }
    private lateinit var adapter: TrainingPlanAdapter
    // Wir speichern den Modus: true = Übungen (Sätze), false = Muskeln
    private var isExerciseMode = true

    private val searchQuery = MutableStateFlow("")
    private val selectedCategory = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_search_training_plans)
        supportActionBar?.hide()

        setupUI()
        lifecycleScope.launch { loadAllPlans() }
    }

    private fun setupUI() {
        val etSearch = findViewById<EditText>(R.id.etSearchPlan)
        val rvPlans = findViewById<RecyclerView>(R.id.rvPlans)
        val cgCategories = findViewById<ChipGroup>(R.id.chipGroupCategories)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        rvPlans.layoutManager = LinearLayoutManager(this)
        adapter = TrainingPlanAdapter(emptyList())
        rvPlans.adapter = adapter

        etSearch.addTextChangedListener { 
            val query = it?.toString() ?: ""
            searchQuery.value = query
        }

        cgCategories.setOnCheckedStateChangeListener { group, checkedIds ->
            val checkedId = group.checkedChipId
            val category = if (checkedId != View.NO_ID) {
                findViewById<Chip>(checkedId).text.toString()
            } else null
            selectedCategory.value = category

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
        }

        // Start listening to DB changes and UI state for real-time combined filtering
        lifecycleScope.launch {
            combine(
                db.trainingPlanDao().getAllPlansFlow(),
                searchQuery,
                selectedCategory
            ) { plans, query, category ->
                plans.filter { plan ->
                    val matchesQuery = query.isEmpty() || 
                                     plan.name.contains(query, ignoreCase = true) || 
                                     plan.category.contains(query, ignoreCase = true) ||
                                     plan.description.contains(query, ignoreCase = true)
                    
                    val matchesCategory = category == null || plan.category.equals(category, ignoreCase = true)
                    matchesQuery && matchesCategory
                }
            }.collect { filteredPlans ->
                adapter.updatePlans(filteredPlans)
                
                val tvNoResults = findViewById<TextView>(R.id.tvNoResults)
                tvNoResults.visibility = if (filteredPlans.isEmpty()) View.VISIBLE else View.GONE
            }
        }
    }

    private fun getSelectedCategory(): String? {
        return selectedCategory.value
    }

    // --- DAS DYNAMISCHE DETAIL-MENÜ ---
    private fun showPlanDetails(plan: TrainingPlanEntity) {
        MenuFactory.createStandardMenu(this, R.layout.bottom_sheet_plan_details) { view, dialog ->

            val tvDetailName = view.findViewById<TextView>(R.id.tvDetailName)
            val tvCreatorInfo = view.findViewById<TextView>(R.id.tvCreatorInfo)
            val tvPublishDate = view.findViewById<TextView>(R.id.tvPublishDate)
            val tvDescription = view.findViewById<TextView>(R.id.tvDetailDescription)
            val btnSubscribeAction = view.findViewById<ImageButton>(R.id.btnSubscribeAction)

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
            fun updateSubscribeIcon(active: Boolean) {
                if (active) {
                    btnSubscribeAction.setImageResource(R.drawable.ic_tick)
                    btnSubscribeAction.imageTintList = android.content.res.ColorStateList.valueOf(
                        ContextCompat.getColor(this@SearchTrainingPlansActivity, R.color.active_green)
                    )
                } else {
                    btnSubscribeAction.setImageResource(R.drawable.ic_plus)
                    btnSubscribeAction.imageTintList = android.content.res.ColorStateList.valueOf(
                        ContextCompat.getColor(this@SearchTrainingPlansActivity, R.color.selected_red)
                    )
                }
            }

            updateSubscribeIcon(plan.isSubscribed)

            btnSubscribeAction.setOnClickListener {
                lifecycleScope.launch {
                    val newSubState = !plan.isSubscribed
                    val updatedPlan = plan.copy(isSubscribed = newSubState)
                    db.trainingPlanDao().updatePlan(updatedPlan)
                    
                    // Da plan ein val ist, rufen wir showPlanDetails erneut auf, um die UI konsistent zu halten,
                    // oder wir togglen das Icon und verlassen uns darauf, dass der User bei erneutem Öffnen
                    // den frischen State aus der DB sieht. 
                    // Eine bessere Lösung: den Adapter benachrichtigen und Dialog offen halten.
                    updateSubscribeIcon(newSubState)
                    loadAllPlans()
                    
                    // WICHTIG: Wenn wir den Dialog offen lassen, müssen wir sicherstellen,
                    // dass das plan Objekt im Scope der nächsten Klicks "aktualisiert" ist.
                    // Da wir es hier nicht einfach reassignen können, schließen wir den Dialog 
                    // oder müssen eine veränderliche Referenz nutzen.
                    // Quick-Fix: Wir schließen den Dialog, um Inkonsistenz zu vermeiden.
                    dialog.dismiss()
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
            val count = db.trainingPlanDao().getAllPlans().size
            if (count < 5) { // Seed if empty or only few plans
                seedInitialPlans()
            }
            val plans = db.trainingPlanDao().getAllPlans()
            adapter.updatePlans(plans)
        }
    }

    private suspend fun seedInitialPlans() {
        val plans = mutableListOf<TrainingPlanEntity>()

        // Anfänger
        plans.add(createPlan("Ganzkörper Start", "Anfänger", "Perfekt für den Einstieg. Fokus auf alle großen Muskelgruppen.", "Brust, Rücken, Beine", "Matrix G3 Brustpresse|3 x 12 - 0kg;Matrix G3 Latzug|3 x 12 - 0kg;Matrix G3 Beinpresse|3 x 12 - 0kg;Curls (Kurzhantel)|3 x 12 - 0kg;Plank|3 x 30s"))
        plans.add(createPlan("Maschinen-Power", "Anfänger", "Sicheres Training an geführten Geräten.", "Ganzkörper", "Matrix G3 Brustpresse|3 x 15 - 0kg;Matrix G3 Latzug|3 x 15 - 0kg;Matrix G3 Beinstrecker|3 x 15 - 0kg;Matrix G3 Beinbeuger|3 x 15 - 0kg;Bauchmaschine|3 x 15 - 0kg"))
        plans.add(createPlan("Rücken-Basis", "Anfänger", "Stärke deine Haltung und beuge Schmerzen vor.", "Rücken, Core", "Matrix G3 Latzug|3 x 12 - 0kg;Rudern am Gerät|3 x 12 - 0kg;Hyperextensions|3 x 15 - 0kg;Plank|3 x 45s;Facepulls|3 x 15 - 0kg"))
        plans.add(createPlan("Beine & Po", "Anfänger", "Einfache Übungen für einen starken Unterkörper.", "Beine, Po", "Matrix G3 Beinpresse|3 x 15 - 0kg;Beinstrecker|3 x 15 - 0kg;Beinbeuger|3 x 15 - 0kg;Abduktoren|3 x 20 - 0kg;Wadenheben|3 x 15 - 0kg"))
        plans.add(createPlan("Cardio & Kraft Mix", "Cardio", "Kombination aus Ausdauer und leichten Übungen.", "Cardio, Ganzkörper", "Laufband|15 Min;Matrix G3 Brustpresse|2 x 15 - 0kg;Matrix G3 Latzug|2 x 15 - 0kg;Kniebeugen (ohne Gewicht)|3 x 20;Crosstrainer|10 Min"))

        // Fortgeschrittene
        plans.add(createPlan("Oberkörper Split", "Split", "Intensives Training für Brust, Rücken und Arme.", "Oberkörper", "Bankdrücken (Kurzhantel)|4 x 10 - 0kg;Klimmzüge|3 x max;Schulterdrücken|3 x 10 - 0kg;LH-Rudern|4 x 10 - 0kg;Trizepsdrücken|3 x 12 - 0kg"))
        plans.add(createPlan("Unterkörper Split", "Split", "Fokus auf Kraft und Definition der Beine.", "Beine", "Kniebeugen (Langhantel)|4 x 8 - 0kg;Kreuzheben (gestreckt)|3 x 10 - 0kg;Ausfallschritte|3 x 12 - 0kg;Beinpresse|3 x 10 - 0kg;Wadenheben stehend|4 x 15 - 0kg"))
        plans.add(createPlan("Push Day", "Split", "Alles was drückt: Brust, Schultern, Trizeps.", "Brust, Schultern, Trizeps", "Bankdrücken (Langhantel)|3 x 8 - 0kg;Dips|3 x 10;Military Press|3 x 10 - 0kg;Flyes (Kabel)|3 x 12 - 0kg;Seitheben|4 x 12 - 0kg"))
        plans.add(createPlan("Pull Day", "Split", "Alles was zieht: Rücken, Bizeps.", "Rücken, Bizeps", "Kreuzheben|3 x 5 - 0kg;Klimmzüge (breit)|3 x 8;V-Bar Rudern|3 x 10 - 0kg;Facepulls|3 x 15 - 0kg;Hammercurls|3 x 12 - 0kg"))
        plans.add(createPlan("Hypertrophie Mix", "Fortgeschrittene", "Optimiertes Volumen für maximalen Muskelaufbau.", "Ganzkörper", "Schrägbankdrücken|3 x 10 - 0kg;Latzug (eng)|3 x 10 - 0kg;Beinstrecker|3 x 12 - 0kg;Seitheben|3 x 15 - 0kg;SZ-Curls|3 x 10 - 0kg"))

        // Profi
        plans.add(createPlan("Maximum Strength", "Profi", "Niedrige Wiederholungen, maximale Gewichte.", "Ganzkörper", "Kniebeugen (Langhantel)|5 x 5 - 0kg;Bankdrücken (Langhantel)|5 x 5 - 0kg;Kreuzheben|5 x 3 - 0kg;Military Press|5 x 5 - 0kg;Klimmzüge (Zusatzgewicht)|3 x 5"))
        plans.add(createPlan("Bodybuilding Peak", "Split", "Hohes Volumen und Isolationsübungen.", "Split", "Schrägbank KH|4 x 12 - 0kg;KH-Rudern|4 x 12 - 0kg;Seitheben Kabel|4 x 15 - 0kg;Beinbeuger liegend|4 x 12 - 0kg;Wadenheben sitzend|4 x 20 - 0kg"))
        plans.add(createPlan("Powerlifting Basic", "Profi", "Fokus auf die großen Drei Übungen.", "Ganzkörper", "Squat|3 x 3 - 0kg;Bench Press|3 x 3 - 0kg;Deadlift|1 x 5 - 0kg;Pause Squats|3 x 8 - 0kg;Close Grip Bench|3 x 8 - 0kg"))
        plans.add(createPlan("Hardcore HIIT", "Cardio", "Hochintensives Intervalltraining für Fettverbrennung.", "Ganzkörper", "Burpees|45s;Kettlebell Swing|45s;Box Jumps|45s;Thrusters|45s;Mountain Climbers|45s"))
        plans.add(createPlan("V-Taper Spezial", "Split", "Maximaler Fokus auf breite Schultern und Lats.", "Oberkörper", "Latzug weit|4 x 12 - 0kg;Überzüge am Kabel|3 x 15 - 0kg;Seitheben|5 x 15 - 0kg;Frontdrücken|3 x 10 - 0kg;Facepulls|4 x 15 - 0kg"))

        plans.forEach { db.trainingPlanDao().insertPlan(it) }
    }

    private fun createPlan(name: String, cat: String, desc: String, muscles: String, exJson: String): TrainingPlanEntity {
        return TrainingPlanEntity(
            name = name,
            category = cat,
            description = desc,
            musclesJson = muscles,
            exercisesJson = exJson,
            warmupMinutes = 5,
            restSeconds = if (cat == "Anfänger") 60 else if (cat == "Fortgeschrittene") 45 else 30,
            isSubscribed = false,
            isCustom = false,
            creatorName = "System",
            publishDate = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault()).format(java.util.Date())
        )
    }

    private fun performSearch(query: String, category: String? = null) {
        searchQuery.value = query
        selectedCategory.value = category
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
            
            // Kategorie anzeigen
            val tvCategory: TextView? = holder.itemView.findViewById(R.id.tvPlanCategory)
            tvCategory?.text = plan.category

            // Beschreibung anzeigen
            val tvDescription: TextView? = holder.itemView.findViewById(R.id.tvPlanDescription)
            tvDescription?.text = plan.description

            // Visuelle Rückmeldung für abonniert Status
            if (plan.isSubscribed) {
                holder.itemView.alpha = 1.0f
                holder.tvName.setTextColor(ContextCompat.getColor(holder.itemView.context, R.color.active_green))
            } else {
                holder.itemView.alpha = 0.9f
                // Wir nutzen hier text_primary Attribut wenn möglich, oder einfach white
                holder.tvName.setTextColor(Color.WHITE)
            }

            holder.btnEdit.visibility = View.GONE
            
            holder.btnView.setOnClickListener { showPlanDetails(plan) }
            holder.btnStart.setOnClickListener { startTraining(plan) }
        }
        override fun getItemCount() = plans.size
        fun updatePlans(newPlans: List<TrainingPlanEntity>) { plans = newPlans; notifyDataSetChanged() }
    }
}