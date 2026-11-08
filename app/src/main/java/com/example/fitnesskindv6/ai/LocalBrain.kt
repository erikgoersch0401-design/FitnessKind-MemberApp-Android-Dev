package com.example.fitnesskindv6.ai

data class BrainResponse(
    val reply: String,
    val patch: PlanPatch,
    val action: Action = Action.NONE,
    val options: List<String> = emptyList()
)

class LocalBrain(
    private val catalog: ExerciseCatalog,
    private val stats: HistoryStats
) {
    private val nlp = NlpProcessor(catalog)

    fun respond(input: String, current: PlanDraft): BrainResponse {
        val patch = nlp.parse(input)
        val low = input.lowercase()
        
        var action = Action.NONE
        val options = mutableListOf<String>()

        // 0. Ungenauigkeit/Uncertainty handling
        val isPatchEmpty = patch.trainingType == null && 
                           patch.muscles.isEmpty() && 
                           patch.location == null && 
                           patch.addExercises.isEmpty() && 
                           patch.updateStats.isEmpty() &&
                           patch.planName == null
        
        val isCommand = low.contains("bewertung") || low.contains("bewerte") || low.contains("check") ||
                        low.contains("speichern") || low.contains("fertig") || 
                        low.contains("reset") || low.contains("neu starten") ||
                        low.contains("zusammenfassung") || low.contains("hilfe")

        // 1. Spezielle Kommandos
        if (low.contains("bewertung") || low.contains("bewerte") || low.contains("check")) {
            val review = Critic.review(current.applying(patch))
            return BrainResponse(review.message, patch, Action.REVIEW)
        }
        if (low.contains("speichern") || low.contains("fertig")) {
            val next = current.applying(patch)
            val review = Critic.review(next)
            return if (review.score < 70) {
                BrainResponse("Dein Plan ist noch nicht ganz rund: ${review.message}. Willst du trotzdem speichern?", patch, Action.NONE, listOf("Ja, trotzdem speichern", "Plan verbessern"))
            } else {
                BrainResponse("Hervorragend! Dein Plan ist vollständig und ausgewogen. Ich speichere ihn jetzt für dich.", patch, Action.SAVE)
            }
        }
        if (low.contains("reset") || low.contains("neu starten")) {
            return BrainResponse("Okay, wir fangen von vorne an. Wo möchtest du heute trainieren?", patch, Action.RESET)
        }
        if (low.contains("zusammenfassung")) {
             return BrainResponse("Gerne! Hier ist der aktuelle Stand deines Plans.", patch, Action.SUMMARY)
        }

        // 2. Logik zur Gesprächsführung (Fragen stellen)
        val reply = when {
            // Wenn der Input gar nichts bewirkt hat und kein Kommando war
            isPatchEmpty && !isCommand && low.length > 3 -> {
                "Entschuldige, das habe ich nicht ganz verstanden. Möchtest du eine bestimmte Übung hinzufügen, Muskelgruppen wählen oder das Training am Ort (Gym/Home) festlegen?"
            }

            // Wenn gerade Übungen hinzugefügt wurden, frage nach Details
            patch.addExercises.isNotEmpty() -> {
                val ex = patch.addExercises.last()
                "Ich habe $ex hinzugefügt. Wie viele Sätze und Wiederholungen hast du dafür geplant? (z.B. 3x12)"
            }
            
            // Wenn Muskelgruppen genannt wurden, schlage Übungen vor
            patch.muscles.isNotEmpty() -> {
                val suggested = suggestForMuscles(patch.muscles, current.location)
                if (suggested.isNotEmpty()) {
                    options.add("Alle hinzufügen")
                    options.add("Nur ${suggested.first()}")
                    "Für ${patch.muscles.joinToString(", ")} empfehle ich: ${suggested.joinToString(", ")}. Sollen wir die in den Plan aufnehmen?"
                } else {
                    "Ich habe leider keine passenden Übungen für ${patch.muscles.joinToString(", ")} gefunden. Welche Übungen kennst du dafür?"
                }
            }

            // Fehlende Basis-Infos abfragen
            current.location.isEmpty() && patch.location == null -> {
                options.addAll(listOf("Im Gym", "Zuhause", "Outdoor"))
                "Freut mich! Wo möchtest du heute trainieren? (Gym, Zuhause oder Outdoor?)"
            }
            
            current.muscles.isEmpty() && patch.muscles.isEmpty() -> {
                "Alles klar. Worauf sollen wir uns heute konzentrieren? Welche Muskelgruppen willst du trainieren?"
            }

            current.exercises.isEmpty() && patch.addExercises.isEmpty() -> {
                "Basis steht! Welche Übungen möchtest du machen? Ich kann dir auch Vorschläge passend zu deinen Zielen machen."
            }

            // Plan-Vervollständigung (Name fehlt)
            current.planName.isEmpty() && patch.planName == null -> {
                options.add("Ganzkörper Power")
                options.add("Mein Workout")
                "Wir sind fast fertig! Wie soll dein Trainingsplan heißen? Gib ihm einen motivierenden Namen."
            }

            // Metriken abfragen
            current.restSeconds == null && patch.restSeconds == null -> {
                options.addAll(listOf("60 Sek Pause", "90 Sek Pause", "2 Min Pause"))
                "Wie viel Pause möchtest du zwischen den Sätzen machen?"
            }

            current.warmupMin == null && patch.warmupMin == null -> {
                options.addAll(listOf("5 Min Warmup", "10 Min Warmup", "Kein Warmup"))
                "Sollen wir ein Warmup (Aufwärmen) einplanen?"
            }

            // Standard-Bestätigung wenn alles okay ist
            else -> {
                options.add("Plan bewerten")
                options.add("Zusammenfassung")
                "Notiert! Hast du noch weitere Wünsche für deinen Plan, oder wollen wir ihn uns mal anschauen?"
            }
        }

        return BrainResponse(reply, patch, action, options)
    }

    private fun suggestForMuscles(muscles: Set<String>, location: String): List<String> {
        val previousExercises = stats.logs.flatMap { it.exercises }.toSet()
        
        val filtered = catalog.allKnown.filter { ex ->
            val m = catalog.getMuscle(ex)
            muscles.contains(m) && (location != "Home" || !ex.contains("Matrix"))
        }

        // Favorisiere bereits durchgeführte Übungen
        val (done, never) = filtered.partition { previousExercises.contains(it) }
        
        return (done.take(2) + never.take(3)).distinct().take(3)
    }
}

object Critic {
    data class Review(val score: Int, val message: String)

    fun review(plan: PlanDraft): Review {
        var score = 100
        val issues = mutableListOf<String>()

        if (plan.exercises.isEmpty()) {
            return Review(0, "Dein Plan ist noch leer. Füge ein paar Übungen hinzu!")
        }

        // Plan-Completion Check
        if (plan.planName.isEmpty()) {
            score -= 10
            issues.add("Dein Plan hat noch keinen Namen.")
        }
        
        val missingStats = plan.exercises.filter { !plan.stats.containsKey(it) }
        if (missingStats.isNotEmpty()) {
            score -= 15 * missingStats.size
            issues.add("Für ${missingStats.size} Übungen fehlen noch Details (Sätze/Reps).")
        }

        if (plan.exercises.size > 8 && plan.level == "Anfänger") {
            score -= 20
            issues.add("Wissenschaftlicher Einwand: 8+ Übungen sind für Anfänger oft zu viel. Fokus auf 5-6 Grundübungen bringt meist bessere Erfolge.")
        }

        val hasChest = plan.exercises.any { it.contains("Brust", true) || it.contains("Bankdrücken", true) }
        val hasBack = plan.exercises.any { it.contains("Rücken", true) || it.contains("Latzug", true) || it.contains("Rudern", true) }
        
        if (hasChest && !hasBack) {
            score -= 15
            issues.add("Biomechanik-Check: Dein Plan ist sehr brustlastig. Ich empfehle dringend 'Matrix G3 Latzug' oder 'Rudern' als Gegenspieler hinzuzufügen.")
        }

        if (plan.location == "Home" && plan.exercises.any { it.contains("Matrix") || it.contains("Gerät") }) {
            score -= 30
            val studioEx = plan.exercises.filter { it.contains("Matrix") || it.contains("Gerät") }
            val alternatives = studioEx.mapNotNull { ex ->
                when {
                    ex.contains("Brustpresse") -> "Liegestütze"
                    ex.contains("Latzug") -> "Klimmzüge (an Türreck) oder Rudern mit Wasserflaschen"
                    ex.contains("Beinpresse") -> "Ausfallschritte oder Kniebeugen"
                    else -> null
                }
            }.distinct()
            
            val altText = if (alternatives.isNotEmpty()) 
                " Alternative Vorschläge für zuhause: ${alternatives.joinToString(", ")}." 
                else ""
            issues.add("Wichtiger Hinweis: Du hast Studiogeräte gewählt, trainierst aber zuhause. Hast du diese Geräte wirklich dort?$altText")
        }

        val msg = if (issues.isEmpty()) "Dein Plan sieht hervorragend aus! Gut ausbalanciert."
        else "Hinweise zu deinem Plan: " + issues.joinToString(" ")

        return Review(score, msg)
    }
}
