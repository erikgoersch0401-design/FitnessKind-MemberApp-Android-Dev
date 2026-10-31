package com.example.fitnesskindv6

import org.json.JSONObject

object StudioDataInitializer {

    fun getLohmarExercises(): List<MuscleEntity> {
        val studio = "Lohmar"
        val devices = listOf(
            "Brustpresse", "Butterfly", "Schulterpresse", "Seitenheben",
            "Butterfly/Reverse", "Latzug", "Rudern, sitzend", "Bizepsmaschine",
            "Trizepsmaschine", "Trizepstrecker", "Bauchmuskelmaschine",
            "Bauchmuskelmaschine (B.-Presse)", "Rückenstrecker", "Rotary Torso",
            "Dip/Chin", "Beinstrecker", "Beinbeuger, liegend", "Adduktor",
            "Abduktor", "Wadenpresse"
        )

        // Standard-Polster Konfiguration für Lohmar
        val config = JSONObject().apply {
            put("Sitz", "1-7")
            put("Beine", "1-7")
            put("Hüfte", "1-7")
            put("Brust", "1-7")
            put("Rücken", "1-7")
        }.toString()

        return devices.map { name ->
            MuscleEntity(
                name = name,
                category = "Geräte",
                exercises = name,
                exerciseConfigsJson = config,
                studioName = studio
            )
        }
    }

    suspend fun syncStudioDataToCloud(studioName: String) {
        val exercises = when (studioName) {
            "Lohmar" -> getLohmarExercises()
            else -> emptyList()
        }
        if (exercises.isNotEmpty()) {
            FirestoreSyncHelper.syncMuscles(exercises, studioName)
        }
    }
}
