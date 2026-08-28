package com.example.fitnesskindv6

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.launch

class AdminExerciseManagementActivity : AppCompatActivity() {

    private lateinit var rvExercises: RecyclerView
    private lateinit var btnAdd: Button
    private val db by lazy { AppDatabase.getDatabase(this) }
    private var adapter: MuscleGroupAdapter? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_admin_exercise_management)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        rvExercises = findViewById(R.id.rvExercises)
        btnAdd = findViewById(R.id.btnAddMuscleGroup)

        rvExercises.layoutManager = LinearLayoutManager(this)
        
        loadMuscles()

        btnAdd.setOnClickListener {
            showEditBottomSheet(null)
        }
    }

    private fun loadMuscles() {
        lifecycleScope.launch {
            val muscles = db.muscleDao().getAllMuscles()
            adapter = MuscleGroupAdapter(muscles) { muscle ->
                showEditBottomSheet(muscle)
            }
            rvExercises.adapter = adapter
        }
    }

    private fun showEditBottomSheet(muscle: MuscleEntity?) {
        val dialog = BottomSheetDialog(this, R.style.CustomBottomSheetDialogTheme)
        val view = layoutInflater.inflate(R.layout.bottom_sheet_edit_muscle, null)
        
        val tvTitle = view.findViewById<TextView>(R.id.tvSheetTitle)
        val etName = view.findViewById<EditText>(R.id.etMuscleName)
        val etCategory = view.findViewById<EditText>(R.id.etMuscleCategory)
        val etExercises = view.findViewById<EditText>(R.id.etExercises)
        val btnSave = view.findViewById<Button>(R.id.btnSave)
        val llConfigs = view.findViewById<android.widget.LinearLayout>(R.id.llMachineConfigs)

        val configItems = listOf("Sitz", "Rückenlehne", "Beinpolster", "Brustpolster", "Winkel")
        val configViews = mutableMapOf<String, Pair<EditText, EditText>>()

        configItems.forEach { item ->
            val row = layoutInflater.inflate(R.layout.item_admin_machine_config, llConfigs, false)
            row.findViewById<TextView>(R.id.tvSettingName).text = item
            val etMin = row.findViewById<EditText>(R.id.etMin)
            val etMax = row.findViewById<EditText>(R.id.etMax)
            configViews[item] = Pair(etMin, etMax)
            llConfigs.addView(row)
        }

        if (muscle != null) {
            tvTitle.text = "Kategorie bearbeiten"
            etName.setText(muscle.name)
            etCategory.setText(muscle.category)
            etExercises.setText(muscle.exercises)
            
            // Populate Configs if exist
            muscle.exerciseConfigsJson?.let { json ->
                try {
                    val jsonObj = org.json.JSONObject(json)
                    configItems.forEach { item ->
                        if (jsonObj.has(item)) {
                            val range = jsonObj.getString(item).split("-")
                            if (range.size == 2) {
                                configViews[item]?.first?.setText(range[0])
                                configViews[item]?.second?.setText(range[1])
                            }
                        }
                    }
                } catch (e: Exception) {}
            }
        } else {
            tvTitle.text = "Neue Kategorie"
        }

        btnSave.setOnClickListener {
            val name = etName.text.toString().trim()
            val cat = etCategory.text.toString().trim()
            val ex = etExercises.text.toString().trim()

            if (name.isEmpty() || cat.isEmpty() || ex.isEmpty()) {
                Toast.makeText(this, "Bitte alle Felder ausfüllen", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Collect Configs
            val configObj = org.json.JSONObject()
            configViews.forEach { (item, pair) ->
                val min = pair.first.text.toString()
                val max = pair.second.text.toString()
                if (min.isNotEmpty() && max.isNotEmpty()) {
                    configObj.put(item, "$min-$max")
                }
            }

            lifecycleScope.launch {
                val newMuscle = muscle?.copy(
                    name = name, 
                    category = cat, 
                    exercises = ex,
                    exerciseConfigsJson = if (configObj.length() > 0) configObj.toString() else null
                ) ?: MuscleEntity(
                    name = name, 
                    category = cat, 
                    exercises = ex,
                    exerciseConfigsJson = if (configObj.length() > 0) configObj.toString() else null
                )
                
                db.muscleDao().insertMuscles(listOf(newMuscle))
                
                // NEW: Sync to Firestore for PC Dashboard
                try {
                    val allMuscles = db.muscleDao().getAllMuscles()
                    FirestoreSyncHelper.syncMuscles(allMuscles)
                } catch (e: Exception) {
                    Log.e("AdminExercise", "Cloud Sync failed: ${e.message}")
                }

                loadMuscles()
                dialog.dismiss()
            }
        }

        dialog.setContentView(view)
        dialog.show()
    }

    class MuscleGroupAdapter(
        private val list: List<MuscleEntity>,
        private val onClick: (MuscleEntity) -> Unit
    ) : RecyclerView.Adapter<MuscleGroupAdapter.ViewHolder>() {

        class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            val name: TextView = v.findViewById(R.id.tvMuscleName)
            val cat: TextView = v.findViewById(R.id.tvCategory)
            val count: TextView = v.findViewById(R.id.tvExercisesCount)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_admin_muscle_group, parent, false)
            return ViewHolder(v)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = list[position]
            holder.name.text = item.name
            holder.cat.text = item.category
            val exercisesList = item.exercises.split(",").filter { it.isNotBlank() }
            holder.count.text = "${exercisesList.size} Übungen"
            holder.itemView.setOnClickListener { onClick(item) }
        }

        override fun getItemCount() = list.size
    }
}