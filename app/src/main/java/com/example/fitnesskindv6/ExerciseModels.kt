package com.example.fitnesskindv6

data class Exercise(
    val name: String,
    val muskelgruppe: String,
    val category: String = "Gerät"
)

data class ExerciseEntry(
    val name: String,
    val sets: String,
    val reps: String,
    val weight: String,
    val time: String,
    val isDone: Boolean = false,
    val machineSettings: String = "",
    val note: String = "",
    val hasUserOverriddenValues: Boolean = false
)

data class TrainingPlan(
    val name: String,
    val location: String,
    val muscles: String,
    val exercises: List<ExerciseEntry>,
    val category: String = "Allgemein",
    val description: String = ""
)
