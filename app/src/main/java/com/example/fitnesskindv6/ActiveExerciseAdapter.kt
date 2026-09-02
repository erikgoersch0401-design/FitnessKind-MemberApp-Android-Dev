package com.example.fitnesskindv6

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.util.Collections

class ActiveExerciseAdapter(
    private val exercises: MutableList<ActiveExercise>,
    private val onInfoClick: (ActiveExercise) -> Unit
) : RecyclerView.Adapter<ActiveExerciseAdapter.ViewHolder>() {

    enum class Type { WARM_UP, EXERCISE, COOL_DOWN }

    data class ActiveExercise(
        val name: String,
        val stats: String,
        val type: Type,
        var description: String = "Keine Beschreibung verfügbar.",
        var modelPath: String? = null,
        var totalSets: Int = 1,
        var currentSet: Int = 0,
        var isCompleted: Boolean = false,
        var isActive: Boolean = false,
        var progress: Int = 0, // 0-100
        var machineSettings: String? = null
    )

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val container: View = view.findViewById(R.id.container)
        val statusIndicator: View = view.findViewById(R.id.statusIndicator)
        val tvName: TextView = view.findViewById(R.id.tvExerciseName)
        val tvStats: TextView = view.findViewById(R.id.tvExerciseStats)
        val tvSetCount: TextView = view.findViewById(R.id.tvSetCount)
        val pbProgress: ProgressBar = view.findViewById(R.id.pbExerciseProgress)
        val ivDragHandle: ImageView = view.findViewById(R.id.ivDragHandle)
        // ivInfo wurde hier gelöscht, da das Icon in der XML nicht mehr existiert
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_active_exercise, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val exercise = exercises[position]
        holder.tvName.text = exercise.name
        holder.tvStats.text = exercise.stats
        holder.pbProgress.progress = exercise.progress

        // Ampel-System (Constant colors)
        when (exercise.type) {
            Type.WARM_UP -> holder.statusIndicator.setBackgroundColor(Color.parseColor("#4CAF50")) // Green
            Type.EXERCISE -> holder.statusIndicator.setBackgroundColor(Color.parseColor("#FFC107")) // Yellow
            Type.COOL_DOWN -> holder.statusIndicator.setBackgroundColor(Color.parseColor("#F44336")) // Red
        }

        // Active border
        if (exercise.isActive) {
            holder.container.setBackgroundResource(R.drawable.bg_active_exercise_border)
        } else {
            holder.container.setBackgroundColor(Color.TRANSPARENT)
        }

        // Drag handle visibility (only for exercises)
        holder.ivDragHandle.visibility = if (exercise.type == Type.EXERCISE) View.VISIBLE else View.GONE

        // Set count visibility
        if (exercise.type == Type.EXERCISE) {
            holder.tvSetCount.visibility = View.VISIBLE
            holder.tvSetCount.text = "${exercise.currentSet}/${exercise.totalSets}"
        } else {
            holder.tvSetCount.visibility = View.GONE
        }

        // INFO-KLICK: Da das "i" weg ist, reagiert nun die gesamte Karte auf den Klick
        holder.itemView.setOnClickListener { onInfoClick(exercise) }
    }

    override fun getItemCount() = exercises.size

    fun onItemMove(fromPosition: Int, toPosition: Int): Boolean {
        val fromType = exercises[fromPosition].type
        val toType = exercises[toPosition].type

        // Only allow move if both are EXERCISE
        if (fromType != Type.EXERCISE || toType != Type.EXERCISE) return false

        if (fromPosition < toPosition) {
            for (i in fromPosition until toPosition) {
                Collections.swap(exercises, i, i + 1)
            }
        } else {
            for (i in fromPosition downTo toPosition + 1) {
                Collections.swap(exercises, i, i - 1)
            }
        }
        notifyItemMoved(fromPosition, toPosition)
        return true
    }
}