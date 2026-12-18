package com.example.fitnesskindv6

import android.graphics.Color
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import java.util.Collections
import java.util.Locale

class ActiveExerciseAdapter(
    private val exercises: MutableList<ActiveExercise>,
    private val onInfoClick: (ActiveExercise) -> Unit,
    private val onDragStart: (RecyclerView.ViewHolder) -> Unit
) : RecyclerView.Adapter<ActiveExerciseAdapter.ViewHolder>() {

    enum class Type { WARM_UP, EXERCISE, COOL_DOWN, REST }
    
    var isDragEnabled: Boolean = true
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    data class ActiveExercise(
        val name: String,
        var baseStats: String,
        val type: Type,
        var description: String = "Keine Beschreibung verfügbar.",
        var modelPath: String? = null,
        var totalSets: Int = 1,
        var currentSet: Int = 0,
        var completedSets: Int = 0,
        var reps: Int = 12,
        var weight: Double = 0.0,
        var isCompleted: Boolean = false,
        var isActive: Boolean = false,
        var progress: Int = 0, // 0-100
        var machineSettings: String? = null,
        var isIsolation: Boolean = false,
        var displayedStats: String? = null,
        var note: String? = null
    )

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val container: View = view.findViewById(R.id.container)
        val statusIndicator: View = view.findViewById(R.id.statusIndicator)
        val tvName: TextView = view.findViewById(R.id.tvExerciseName)
        val tvStats: TextView = view.findViewById(R.id.tvExerciseStats)
        val tvSetCount: TextView = view.findViewById(R.id.tvSetCount)
        val pbProgress: ProgressBar = view.findViewById(R.id.pbExerciseProgress)
        val ivDragHandle: ImageView = view.findViewById(R.id.ivDragHandle)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_active_exercise, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val exercise = exercises[position]
        val context = holder.itemView.context
        
        // Find current slide context from Activity if possible, but for now we use a simpler way
        // or we need to pass the current slide index to the adapter.
        // Let's assume the activity handles the global state.
        
        val typeTag = if (exercise.type == Type.EXERCISE) {
            if (exercise.isIsolation) context.getString(R.string.create_plan_exercise_tag_isolation) 
            else context.getString(R.string.create_plan_exercise_tag_compound)
        } else ""
        
        holder.tvName.text = if (typeTag.isNotEmpty()) context.getString(R.string.create_plan_exercise_name_with_tag, exercise.name, typeTag) else exercise.name
        
        holder.tvStats.text = exercise.displayedStats ?: exercise.baseStats
        // Enable multiline for long notes
        holder.tvStats.maxLines = 5
        holder.tvStats.ellipsize = null

        holder.pbProgress.progress = exercise.progress

        if (exercise.type == Type.EXERCISE) {
            holder.tvSetCount.visibility = View.VISIBLE
            holder.tvSetCount.text = String.format(Locale.getDefault(), "%d/%d", exercise.currentSet, exercise.totalSets)
        } else {
            holder.tvSetCount.visibility = View.GONE
        }

        // Apply type-based color logic
        val indicatorColor = when (exercise.type) {
            Type.WARM_UP -> R.color.active_green
            Type.EXERCISE -> R.color.status_yellow
            Type.COOL_DOWN -> R.color.inactive_red
            Type.REST -> R.color.rest_blue
        }
        val resolvedColor = ContextCompat.getColor(context, indicatorColor)
        holder.statusIndicator.setBackgroundColor(resolvedColor)
        holder.pbProgress.progressTintList = android.content.res.ColorStateList.valueOf(resolvedColor)
        holder.tvSetCount.setTextColor(resolvedColor)

        // Drag handle visibility: only for EXERCISES and if drag is enabled globally
        if (isDragEnabled && exercise.type == Type.EXERCISE) {
            holder.ivDragHandle.visibility = View.VISIBLE
            holder.ivDragHandle.setOnTouchListener { v, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    onDragStart(holder)
                }
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    v.performClick()
                }
                false
            }
        } else {
            holder.ivDragHandle.visibility = View.GONE
            holder.ivDragHandle.setOnTouchListener(null)
        }

        // Active border
        if (exercise.isActive) {
            holder.container.setBackgroundResource(R.drawable.bg_active_exercise_border)
        } else {
            holder.container.setBackgroundColor(Color.TRANSPARENT)
        }
    }

    override fun getItemCount() = exercises.size
}