package com.example.fitnesskindv6

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.launch
import org.json.JSONObject

class AdminExerciseManagementActivity : AppCompatActivity() {

    private val db by lazy { AppDatabase.getDatabase(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_admin_exercise_management)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        findViewById<Button>(R.id.btnCatChestBack).setOnClickListener {
            showCategoryExercisesSheet("Brust und Rücken")
        }
        findViewById<Button>(R.id.btnCatShoulderArms).setOnClickListener {
            showCategoryExercisesSheet("Schultern und Arme")
        }
        findViewById<Button>(R.id.btnCatLegsGlutes).setOnClickListener {
            showCategoryExercisesSheet("Beine und Gesäß")
        }
        findViewById<Button>(R.id.btnCatDualStations).setOnClickListener {
            showCategoryExercisesSheet("Dual Stationen")
        }

        findViewById<Button>(R.id.btnAddExerciseGlobal).setOnClickListener {
            showExerciseEditSheet(null, "Sonstige")
        }
    }

    private fun showCategoryExercisesSheet(category: String) {
        val dialog = BottomSheetDialog(this, R.style.CustomBottomSheetDialogTheme)
        val view = layoutInflater.inflate(R.layout.bottom_sheet_admin_category_exercises, null)
        
        val tvTitle = view.findViewById<TextView>(R.id.tvCategoryTitle)
        val rv = view.findViewById<RecyclerView>(R.id.rvCategoryExercises)
        val btnAdd = view.findViewById<Button>(R.id.btnAddExerciseInCategory)
        val btnClose = view.findViewById<ImageButton>(R.id.btnCloseCategorySheet)

        tvTitle.text = category
        rv.layoutManager = LinearLayoutManager(this)

        btnClose.setOnClickListener { dialog.dismiss() }

        btnAdd.setOnClickListener {
            showExerciseEditSheet(null, category)
        }

        lifecycleScope.launch {
            // Reale Geräte für alle Kategorien
            val initialData = when (category) {
                "Brust und Rücken" -> listOf(
                    MuscleEntity(name = "G3-S12 Pectoral Fly / Rear Delt", category = category, exercises = "Brust- / hintere Schultermuskulatur"),
                    MuscleEntity(name = "G3-S13 Converging Chest Press", category = category, exercises = "Brustpresse"),
                    MuscleEntity(name = "G3-S22 Lat Pulldown", category = category, exercises = "Latzug"),
                    MuscleEntity(name = "G3-S23 Seated Row", category = category, exercises = "Rudern sitzend"),
                    MuscleEntity(name = "G3-S33 Diverging Lat Pulldown", category = category, exercises = "Divergierender Latzug"),
                    MuscleEntity(name = "G3-S34 Diverging Seated Row", category = category, exercises = "Divergierendes Rudern")
                )
                "Schultern und Arme" -> listOf(
                    MuscleEntity(name = "G3-S20 Converging Shoulder Press", category = category, exercises = "Schulterpresse"),
                    MuscleEntity(name = "G3-S21 Lateral Raise", category = category, exercises = "Seitheben"),
                    MuscleEntity(name = "G3-S40 Arm Curl", category = category, exercises = "Bizepscurl"),
                    MuscleEntity(name = "G3-S42 Triceps Press", category = category, exercises = "Trizepspresse"),
                    MuscleEntity(name = "G3-S45 Biceps / Triceps", category = category, exercises = "Dual-Gerät"),
                    MuscleEntity(name = "G3-S51 Rotary Torso", category = category, exercises = "Rumpfdrehung"),
                    MuscleEntity(name = "G3-S52 Back Extension", category = category, exercises = "Rückenstrecker"),
                    MuscleEntity(name = "G3-S55 Abdominal Crunch", category = category, exercises = "Bauchbeugemaschine")
                )
                "Beine und Gesäß" -> listOf(
                    MuscleEntity(name = "G3-S70 Leg Press", category = category, exercises = "Beinpresse"),
                    MuscleEntity(name = "G3-S71 Leg Extension", category = category, exercises = "Beinstrecker"),
                    MuscleEntity(name = "G3-S72 Seated Leg Curl", category = category, exercises = "Beinbeuger sitzend"),
                    MuscleEntity(name = "G3-S73 Prone Leg Curl", category = category, exercises = "Beinbeuger liegend"),
                    MuscleEntity(name = "G3-S74 Hip Adductor", category = category, exercises = "Adduktorenmaschine"),
                    MuscleEntity(name = "G3-S75 Hip Abductor", category = category, exercises = "Abduktorenmaschine"),
                    MuscleEntity(name = "G3-S76 Calf Press", category = category, exercises = "Wadenpresse"),
                    MuscleEntity(name = "G3-S77 Multi-Hip", category = category, exercises = "Hüftpendel"),
                    MuscleEntity(name = "G3-S78 Glute Trainer", category = category, exercises = "Glute Isolation / Gesäßmuskelmaschine")
                )
                "Dual Stationen" -> listOf(
                    MuscleEntity(name = "G3-MS24 Lat Pulldown / Seated Row", category = category, exercises = "Latzug / Rudern"),
                    MuscleEntity(name = "G3-MS71 Leg Extension / Leg Curl", category = category, exercises = "Beinstrecker / Beinbeuger"),
                    MuscleEntity(name = "G3-MS74 Abductor / Adductor", category = category, exercises = "Abduktoren / Adduktoren"),
                    MuscleEntity(name = "G3-MS52 Abdominal / Back Extension", category = category, exercises = "Bauch / Rückenstrecker")
                )
                else -> emptyList()
            }

            val dbExercises = try {
                db.muscleDao().getAllMuscles().filter { 
                    it.category.equals(category, ignoreCase = true) 
                }
            } catch (e: Exception) { emptyList() }
            
            val combinedList = (initialData + dbExercises).distinctBy { it.name }

            val adapter = ExerciseAdapter(combinedList) { muscle ->
                showExerciseEditSheet(muscle, category)
            }
            rv.adapter = adapter
        }

        dialog.setContentView(view)
        dialog.show()
    }

    private fun showExerciseEditSheet(muscle: MuscleEntity?, category: String) {
        val dialog = BottomSheetDialog(this, R.style.CustomBottomSheetDialogTheme)
        val view = layoutInflater.inflate(R.layout.bottom_sheet_edit_exercise_admin, null)
        
        val etName = view.findViewById<EditText>(R.id.etExerciseName)
        val etCategory = view.findViewById<EditText>(R.id.etExerciseCategory)
        val btnClose = view.findViewById<ImageButton>(R.id.btnCloseEditExerciseSheet)
        
        btnClose.setOnClickListener { dialog.dismiss() }

        // User requested to remove category adjustment in edit sheet
        etCategory.visibility = View.GONE
        view.findViewById<View>(R.id.etExerciseCategory).visibility = View.GONE
        // Find the label for it if exists and hide it too
        // Based on the layout I wrote earlier, there is a TextView above it.
        
        val llConfigList = view.findViewById<LinearLayout>(R.id.llConfigList)
        val btnSave = view.findViewById<Button>(R.id.btnSaveExercise)

        val configItems = listOf("Sitz", "Rückenlehne", "Beinpolster", "Brustpolster", "Winkel", "Griffposition")
        val configStates = mutableMapOf<String, ConfigState>()

        // Initialize UI for each config item
        configItems.forEach { itemName ->
            val row = layoutInflater.inflate(R.layout.item_admin_exercise_config_row, llConfigList, false)
            val cb = row.findViewById<CheckBox>(R.id.cbConfigEnabled)
            val tvName = row.findViewById<TextView>(R.id.tvConfigName)
            val llControls = row.findViewById<LinearLayout>(R.id.llConfigControls)
            
            val tvMin = row.findViewById<TextView>(R.id.tvMinValue)
            val tvMax = row.findViewById<TextView>(R.id.tvMaxValue)
            val btnMinMinus = row.findViewById<ImageButton>(R.id.btnMinMinus)
            val btnMinPlus = row.findViewById<ImageButton>(R.id.btnMinPlus)
            val btnMaxMinus = row.findViewById<ImageButton>(R.id.btnMaxMinus)
            val btnMaxPlus = row.findViewById<ImageButton>(R.id.btnMaxPlus)

            tvName.text = itemName
            val state = ConfigState(1, 7, false)
            configStates[itemName] = state

            fun updateText() {
                tvMin.text = state.min.toString()
                tvMax.text = state.max.toString()
            }

            cb.setOnCheckedChangeListener { _, isChecked ->
                state.enabled = isChecked
                llControls.visibility = if (isChecked) View.VISIBLE else View.GONE
            }

            btnMinMinus.setOnClickListener { if (state.min > -2) { state.min--; updateText() } }
            btnMinPlus.setOnClickListener { if (state.min < state.max) { state.min++; updateText() } }
            btnMaxMinus.setOnClickListener { if (state.max > state.min) { state.max--; updateText() } }
            btnMaxPlus.setOnClickListener { if (state.max < 8) { state.max++; updateText() } }

            updateText()
            llConfigList.addView(row)
        }

        if (muscle != null) {
            etName.setText(muscle.name)
            
            muscle.exerciseConfigsJson?.let { json ->
                try {
                    val obj = JSONObject(json)
                    configItems.forEachIndexed { index, name ->
                        if (obj.has(name)) {
                            val range = obj.getString(name).split("-")
                            if (range.size == 2) {
                                val state = configStates[name]!!
                                state.enabled = true
                                state.min = range[0].toInt()
                                state.max = range[1].toInt()
                                
                                val row = llConfigList.getChildAt(index)
                                row.findViewById<CheckBox>(R.id.cbConfigEnabled).isChecked = true
                                row.findViewById<TextView>(R.id.tvMinValue).text = state.min.toString()
                                row.findViewById<TextView>(R.id.tvMaxValue).text = state.max.toString()
                                row.findViewById<LinearLayout>(R.id.llConfigControls).visibility = View.VISIBLE
                            }
                        }
                    }
                } catch (e: Exception) {}
            }
        }

        btnSave.setOnClickListener {
            val name = etName.text.toString().trim()

            if (name.isEmpty()) {
                Toast.makeText(this, "Name darf nicht leer sein", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val resultJson = JSONObject()
            configStates.forEach { (key, state) ->
                if (state.enabled) {
                    resultJson.put(key, "${state.min}-${state.max}")
                }
            }

            lifecycleScope.launch {
                val newEntity = muscle?.copy(
                    name = name,
                    category = category,
                    exerciseConfigsJson = if (resultJson.length() > 0) resultJson.toString() else null
                ) ?: MuscleEntity(
                    name = name,
                    category = category,
                    exercises = name,
                    exerciseConfigsJson = if (resultJson.length() > 0) resultJson.toString() else null
                )

                db.muscleDao().insertMuscles(listOf(newEntity))
                
                try {
                    val all = db.muscleDao().getAllMuscles()
                    FirestoreSyncHelper.syncMuscles(all)
                } catch (e: Exception) {}

                dialog.dismiss()
                // Refresh the list if it's the category view
                showCategoryExercisesSheet(category)
            }
        }

        dialog.setContentView(view)
        dialog.show()
    }

    data class ConfigState(var min: Int, var max: Int, var enabled: Boolean)

    class ExerciseAdapter(
        private val list: List<MuscleEntity>,
        private val onClick: (MuscleEntity) -> Unit
    ) : RecyclerView.Adapter<ExerciseAdapter.ViewHolder>() {

        class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            val name: TextView = v.findViewById(R.id.tvExerciseName)
            val cat: TextView = v.findViewById(R.id.tvCategory)
            val configText: TextView = v.findViewById(R.id.tvConfigSummary)
            val btnEdit: View = v.findViewById(R.id.btnEdit)
            val indicator: View = v.findViewById(R.id.viewIndicator)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_admin_exercise_tile, parent, false)
            return ViewHolder(v)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = list[position]
            holder.name.text = item.name
            holder.cat.text = item.category
            
            val context = holder.itemView.context
            
            // Set indicator color based on category or status
            if (item.category.contains("Matrix", ignoreCase = true)) {
                holder.indicator.setBackgroundColor(context.getColor(R.color.selected_red))
            } else {
                holder.indicator.setBackgroundColor(context.getColor(R.color.button_grey))
            }
            
            val config = item.exerciseConfigsJson
            if (config != null) {
                try {
                    val obj = JSONObject(config)
                    val keys = obj.keys().asSequence().toList()
                    val configStr = keys.joinToString(", ")
                    holder.configText.text = context.getString(R.string.admin_exercise_config_prefix, configStr)
                    holder.configText.setTextColor(context.getColor(R.color.active_green))
                    holder.configText.visibility = View.VISIBLE
                } catch (e: Exception) {
                    holder.configText.text = context.getString(R.string.admin_exercise_no_config)
                    holder.configText.setTextColor(context.getColor(R.color.button_grey))
                    holder.configText.visibility = View.GONE
                }
            } else {
                holder.configText.text = context.getString(R.string.admin_exercise_no_config)
                holder.configText.setTextColor(context.getColor(R.color.button_grey))
                holder.configText.visibility = View.GONE
            }

            holder.itemView.setOnClickListener { onClick(item) }
            holder.btnEdit.setOnClickListener { onClick(item) }
        }

        override fun getItemCount() = list.size
    }
}