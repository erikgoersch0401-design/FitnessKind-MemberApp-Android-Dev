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
        
        var reply = "Alles klar, ich habe das notiert."
        var action = Action.NONE
        val options = mutableListOf<String>()

        when {
            low.contains("hilfe") -> {
                reply = "Ich bin dein lokaler Assistent. Du kannst mir sagen, was du trainieren willst (z.B. 'Brust und Rücken'), wo du bist ('im Gym') oder konkrete Übungen nennen. Ich achte auf Erholung und Biomechanik."
            }
            low.contains("bewertung") || low.contains("bewerte") || low.contains("check") -> {
                val review = Critic.review(current)
                reply = review.message
                action = Action.REVIEW
            }
            low.contains("speichern") || low.contains("fertig") -> {
                val review = Critic.review(current)
                if (review.score < 50) {
                    reply = "Dein Plan hat noch Schwächen: ${review.message}. Willst du trotzdem speichern?"
                    options.add("Ja, trotzdem speichern")
                    options.add("Plan verbessern")
                } else {
                    reply = "Super Plan! Ich speichere ihn für dich."
                    action = Action.SAVE
                }
            }
            low.contains("zusammenfassung") -> {
                action = Action.SUMMARY
            }
            low.contains("reset") || low.contains("neu starten") -> {
                action = Action.RESET
                reply = "Okay, wir fangen von vorne an."
            }
            patch.addExercises.isNotEmpty() -> {
                reply = "Ich habe ${patch.addExercises.joinToString(", ")} hinzugefügt. Wie viele Sätze möchtest du machen?"
            }
            patch.muscles.isNotEmpty() -> {
                val suggested = suggestForMuscles(patch.muscles, current.location)
                if (suggested.isNotEmpty()) {
                    reply = "Für ${patch.muscles.joinToString(", ")} empfehle ich: ${suggested.joinToString(", ")}. Soll ich diese Übungen hinzufügen?"
                    options.add("Füge ${suggested.joinToString(", ")} hinzu")
                    options.add("Nur ${suggested.first()} hinzufügen")
                    options.add("Zeig mir andere Übungen für ${patch.muscles.first()}")
                } else {
                    reply = "Ich habe leider keine passenden Übungen für ${patch.muscles.joinToString(", ")} in meiner Liste gefunden. Welche möchtest du stattdessen machen?"
                }
            }
        }

        return BrainResponse(reply, patch, action, options)
    }

    private fun suggestForMuscles(muscles: Set<String>, location: String): List<String> {
        return catalog.allKnown.filter { ex ->
            val m = catalog.getMuscle(ex)
            muscles.contains(m) && (location != "Home" || !ex.contains("Matrix"))
        }.take(3)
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
