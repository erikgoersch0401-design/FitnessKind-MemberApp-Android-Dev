package com.example.fitnesskindv6.ai

object Lexicon {
    val MUSCLES = mapOf(
        "brust" to "Brust",
        "rücken" to "Rücken",
        "beine" to "Beine",
        "arme" to "Arme",
        "bauch" to "Bauch",
        "schultern" to "Schultern",
        "ganzkörper" to "Ganzkörper",
        "cardio" to "Cardio"
    )

    val LOCATIONS = mapOf(
        "gym" to "Gym",
        "studio" to "Gym",
        "zuhause" to "Home",
        "home" to "Home",
        "draußen" to "Outdoor",
        "outdoor" to "Outdoor"
    )

    val LEVELS = mapOf(
        "anfänger" to "Anfänger",
        "beginner" to "Anfänger",
        "fortgeschritten" to "Fortgeschritten",
        "profi" to "Profi",
        "expert" to "Profi"
    )

    val GOALS = mapOf(
        "muskel" to Goal.MUSCLE,
        "kraft" to Goal.STRENGTH,
        "ausdauer" to Goal.ENDURANCE,
        "abnehmen" to Goal.WEIGHT_LOSS,
        "diät" to Goal.WEIGHT_LOSS
    )

    fun locationKey(display: String): String {
        return when {
            display.contains("Gym", true) || display.contains("Studio", true) -> "Gym"
            display.contains("Home", true) || display.contains("Zuhause", true) -> "Home"
            else -> "Outdoor"
        }
    }
}

class NlpProcessor(private val catalog: ExerciseCatalog) {
    
    fun parse(input: String): PlanPatch {
        val low = input.lowercase()
        
        val muscles = Lexicon.MUSCLES.filter { low.contains(it.key) }.values.toSet()
        val location = Lexicon.LOCATIONS.filter { low.contains(it.key) }.values.firstOrNull()
        val level = Lexicon.LEVELS.filter { low.contains(it.key) }.values.firstOrNull()
        val goal = Lexicon.GOALS.filter { low.contains(it.key) }.values.firstOrNull()
        
        val addEx = mutableListOf<String>()
        val removeEx = mutableListOf<String>()
        val updateStats = mutableMapOf<String, ExStats>()

        // Sort exercises by length descending to match longest names first
        val sortedExercises = catalog.allKnown.sortedByDescending { it.length }
        val foundNamesInInput = mutableSetOf<String>()

        sortedExercises.forEach { ex ->
            val exLow = ex.lowercase()
            if (low.contains(exLow)) {
                // Avoid matching "Bankdrücken" if "Bankdrücken (Kurzhantel)" was already matched
                if (foundNamesInInput.none { it.contains(exLow) }) {
                    foundNamesInInput.add(exLow)
                    
                    if (low.contains("ohne $exLow") || low.contains("entferne $exLow") || low.contains("kein $exLow")) {
                        removeEx.add(ex)
                    } else {
                        addEx.add(ex)
                        
                        // Detect stats like "4x8 mit 20kg" near the exercise name
                        val context = low.substringAfter(exLow).take(40)
                        val statsRegex = """(\d+)\s*[x*]\s*(\d+)(?:\s*(?:mit|@)\s*(\d+(?:[\.,]\d+)?)\s*kg)?""".toRegex()
                        statsRegex.find(context)?.let { match ->
                            updateStats[ex] = ExStats(
                                sets = match.groupValues[1].toIntOrNull() ?: 3,
                                reps = match.groupValues[2].toIntOrNull() ?: 12,
                                weight = if (match.groupValues[3].isNotEmpty()) "${match.groupValues[3].replace(",", ".")}kg" else "0kg"
                            )
                        }
                    }
                }
            }
        }

        var rest: Int? = null
        if (low.contains("sekunden pause") || low.contains("sek pause")) {
            rest = """(\d+)\s*sek""".toRegex().find(low)?.groupValues?.get(1)?.toIntOrNull()
        } else if (low.contains("minuten pause") || low.contains("min pause")) {
            rest = """(\d+)\s*min""".toRegex().find(low)?.groupValues?.get(1)?.toIntOrNull()?.let { it * 60 }
        }

        var warmup: Int? = null
        if (low.contains("warmup") || low.contains("aufwärmen")) {
            warmup = """(\d+)\s*min""".toRegex().find(low)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            if (low.contains("kein warmup")) warmup = 0
        }

        var cooldown: Int? = null
        if (low.contains("cooldown") || low.contains("abwärmen")) {
            cooldown = """(\d+)\s*min""".toRegex().find(low)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            if (low.contains("kein cooldown")) cooldown = 0
        }

        var name: String? = null
        if (low.contains("plan name") || low.contains("nenne den plan")) {
             name = input.substringAfter("plan ").substringAfter("nenne den plan ").trim().removePrefix("ist ").removePrefix("heißt ").removePrefix("Name ")
        }

        return PlanPatch(
            muscles = muscles,
            location = location,
            level = level,
            goal = goal,
            addExercises = addEx,
            removeExercises = removeEx,
            updateStats = updateStats,
            restSeconds = rest,
            warmupMin = warmup,
            cooldownMin = cooldown,
            planName = name
        )
    }
}
