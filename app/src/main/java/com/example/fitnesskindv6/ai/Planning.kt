package com.example.fitnesskindv6.ai

import com.example.fitnesskindv6.TrainingPlanEntity

enum class Action {
    NONE, RESET, SAVE, SUMMARY, SUGGEST, REVIEW
}

enum class Goal(val label: String) {
    MUSCLE("Muskelaufbau"),
    STRENGTH("Kraft"),
    ENDURANCE("Ausdauer"),
    WEIGHT_LOSS("Abnehmen")
}

data class ExStats(
    val sets: Int = 3,
    val reps: Int = 12,
    val weight: String = "0kg",
    val settings: String = ""
) {
    companion object {
        fun fromApp(s: String?): ExStats? {
            if (s == null) return null
            if (s.isBlank()) return ExStats()
            
            val mainRegex = """(\d+)\s*[x*]\s*(\d+)""".toRegex()
            val mainMatch = mainRegex.find(s)
            
            val sets = mainMatch?.groupValues?.get(1)?.toIntOrNull() ?: 3
            val reps = mainMatch?.groupValues?.get(2)?.toIntOrNull() ?: 12
            
            val weightRegex = """(?:-\s*|mit\s*|@\s*|,\s*)([\d.,]+\s*kg|[^\s\[\]]+)""".toRegex()
            val weightMatch = weightRegex.find(s)
            val weight = weightMatch?.groupValues?.get(1)?.trim()?.replace(",", ".") ?: "0kg"
            
            val settingsRegex = """\[(.*)\]""".toRegex()
            val settingsMatch = settingsRegex.find(s)
            val settings = settingsMatch?.groupValues?.get(1) ?: ""
            
            return ExStats(sets, reps, weight, settings)
        }
    }
    fun toApp(old: String?): String {
        val base = "$sets x $reps - $weight"
        return if (settings.isNotEmpty()) "$base [$settings]"
        else if (old?.contains("[") == true) "$base [${old.substringAfter("[").substringBefore("]")}]"
        else base
    }
}

data class PlanDraft(
    var trainingType: String = "",
    val muscles: MutableSet<String> = mutableSetOf(),
    var location: String = "",
    var level: String = "Anfänger",
    var goal: Goal? = null,
    val exercises: MutableList<String> = mutableListOf(),
    val stats: MutableMap<String, ExStats> = mutableMapOf(),
    var planName: String = "",
    var restSeconds: Int? = null,
    var warmupMin: Int? = null,
    var cooldownMin: Int? = null
) {
    fun applying(patch: PlanPatch): PlanDraft {
        patch.trainingType?.let { trainingType = it }
        if (patch.muscles.isNotEmpty()) {
            muscles.clear()
            muscles.addAll(patch.muscles)
        }
        patch.location?.let { location = it }
        patch.level?.let { level = it }
        patch.goal?.let { goal = it }
        
        patch.addExercises.forEach { ex ->
            if (!exercises.contains(ex)) exercises.add(ex)
        }
        patch.removeExercises.forEach { ex ->
            exercises.remove(ex)
            stats.remove(ex)
        }
        patch.updateStats.forEach { (ex, s) ->
            stats[ex] = s
        }
        
        patch.planName?.let { planName = it }
        patch.restSeconds?.let { restSeconds = it }
        patch.warmupMin?.let { warmupMin = it }
        patch.cooldownMin?.let { cooldownMin = it }
        
        return this
    }
}

data class PlanPatch(
    val trainingType: String? = null,
    val muscles: Set<String> = emptySet(),
    val location: String? = null,
    val level: String? = null,
    val goal: Goal? = null,
    val addExercises: List<String> = emptyList(),
    val removeExercises: List<String> = emptyList(),
    val updateStats: Map<String, ExStats> = emptyMap(),
    val planName: String? = null,
    val restSeconds: Int? = null,
    val warmupMin: Int? = null,
    val cooldownMin: Int? = null
)

data class LogEntry(
    val timestamp: Long,
    val exercises: List<String>
)

class ExerciseCatalog(
    val exerciseToMuscleMap: Map<String, String>,
    val dbExercises: Map<String, String> = emptyMap()
) {
    val allKnown: Set<String> get() = exerciseToMuscleMap.keys + dbExercises.keys
    
    fun getMuscle(exercise: String): String? {
        return exerciseToMuscleMap[exercise] ?: dbExercises[exercise]
    }
}

class HistoryStats(
    val logs: List<LogEntry>,
    val catalog: ExerciseCatalog
)
