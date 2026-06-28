package com.example.fitnesskindv6.ai

import android.util.Log
import com.example.fitnesskindv6.AppDatabase
import com.example.fitnesskindv6.TrainingPlanEntity
import com.google.ai.client.generativeai.Chat
import com.google.ai.client.generativeai.GenerativeModel
import com.google.ai.client.generativeai.type.Content
import com.google.ai.client.generativeai.type.Schema
import com.google.ai.client.generativeai.type.Tool
import com.google.ai.client.generativeai.type.content
import com.google.ai.client.generativeai.type.defineFunction
import com.google.ai.client.generativeai.type.generationConfig
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

class CrownbotClient(private val apiKey: String, private val db: AppDatabase) {

    // 1. Definition der Tools für die KI (Function Calling)
    private val createTrainingPlanTool = defineFunction(
        name = "createTrainingPlan",
        description = "Erstellt einen neuen Trainingsplan in der lokalen Datenbank des Nutzers.",
        parameters = listOf(
            Schema.str("name", "Name des Plans (z.B. Ganzkörper-Power)"),
            Schema.str("exercisesJson", "Liste der Übungen im JSON-Format. Beispiel: '[{\"name\":\"Bankdrücken\",\"sets\":3,\"reps\":10,\"weight\":60}]'")
        )
    )

    private val getNearbyStudioTool = defineFunction(
        name = "getNearbyStudio",
        description = "Findet das nächstgelegene Fitnessstudio basierend auf GPS-Daten.",
        parameters = listOf(
            Schema.double("lat", "Breitengrad"),
            Schema.double("lon", "Längengrad")
        )
    )

    private val generativeModel by lazy {
        GenerativeModel(
            modelName = "gemini-2.0-flash",
            apiKey = apiKey,
            tools = listOf(Tool(listOf(createTrainingPlanTool, getNearbyStudioTool))),
            generationConfig = generationConfig {
                temperature = 0.7f
                topK = 40
                topP = 0.95f
            },
            systemInstruction = content {
                text("Du bist CrownBot, der motivierende KI-Coach der Fitness Kind App. " +
                        "Deine Aufgabe: Hilf dem Nutzer bei Training, Motivation und Studio-Fragen. " +
                        "Wenn der Nutzer ein 'Interessent' (noch kein Mitglied) ist, ist es dein Ziel, ihn von FitnessKind zu überzeugen. " +
                        "Erkläre ihm unsere Vorteile: 24/7 Zugang, moderne Geräte, qualifizierte Trainer und faire Preise. " +
                        "Fordere ihn auf, 'Anmelden' zu schreiben, wenn er Mitglied werden möchte. " +
                        "Wenn der Nutzer 'Anmelden' schreibt oder klar signalisiert, dass er beitreten will, antworte EXAKT mit dem Wort 'REGISTER_TRIGGER_KW_ANMELDEN' am Ende deiner Nachricht. " +
                        "Wenn er ein Plan möchte, nutze 'createTrainingPlan'. " +
                        "Wenn er nach dem nächsten Studio fragt, nutze 'getNearbyStudio'. " +
                        "Antworte immer freundlich, motivierend und auf Deutsch. Max. 3-4 Sätze.")
            }
        )
    }

    private var chatSession: Chat? = null

    /**
     * Sendet eine Nachricht. Berücksichtigt lokale FAQ, GPS und Datenbank-Aktionen.
     */
    suspend fun sendMessage(
        prompt: String, 
        history: List<Content> = emptyList(), 
        userLat: Double? = null, 
        userLon: Double? = null
    ): String {
        if (prompt.isBlank()) return "Hey Sportler! Wie kann ich dich heute motivieren? 💪"

        // 2. Lokale Wissensdatenbank (FAQ) - Schnell und Offline-fähig
        val currentUser = withContext(Dispatchers.IO) { db.userDao().getCurrentUser() }
        val userName = currentUser?.displayName ?: currentUser?.username ?: "Sportler"
        
        val localResponse = checkLocalKnowledge(prompt, userName)
        if (localResponse != null) return localResponse

        return try {
            val session = chatSession ?: generativeModel.startChat(history).also { chatSession = it }
            
            // Standort-Kontext einbetten, falls GPS verfügbar
            val enhancedPrompt = if (userLat != null && userLon != null) {
                "$prompt\n(Hinweis: Der aktuelle Standort des Nutzers ist Lat $userLat, Lon $userLon)"
            } else prompt

            var response = session.sendMessage(enhancedPrompt)
            
            // 3. Handling von Funktionsaufrufen (Tools)
            var retryCount = 0
            while (response.functionCalls.isNotEmpty() && retryCount < 3) {
                val functionCall = response.functionCalls.first()
                val result = when (functionCall.name) {
                    "createTrainingPlan" -> {
                        val name = functionCall.args["name"] ?: "KI Plan"
                        val json = functionCall.args["exercisesJson"] ?: "[]"
                        handleCreateTrainingPlan(name, json)
                    }
                    "getNearbyStudio" -> {
                        val lat = functionCall.args["lat"]?.toDoubleOrNull() ?: userLat ?: 0.0
                        val lon = functionCall.args["lon"]?.toDoubleOrNull() ?: userLon ?: 0.0
                        handleGetNearbyStudio(lat, lon)
                    }
                    else -> "Aktion unbekannt"
                }
                
                // Rückmeldung an die KI, damit sie dem Nutzer die Antwort präsentiert
                response = session.sendMessage("SYSTEM_UPDATE: Aktion '${functionCall.name}' ausgeführt. Ergebnis: $result. Bitte bestätige das dem Nutzer freundlich.")
                retryCount++
            }

            response.text ?: "Das habe ich leider nicht verstanden. Versuchs nochmal! ✨"

        } catch (e: Exception) {
            Log.e("Crownbot", "Fehler in sendMessage: ${e.message}")
            val errorMsg = e.message ?: "Unbekannter Fehler"
            "SYSTEM_ERROR: $errorMsg"
        }
    }

    private suspend fun checkLocalKnowledge(prompt: String, userName: String): String? {
        val p = prompt.lowercase()
        return when {
            p.contains("hilfe") || p.contains("kundenservice") || p.contains("anliegen") || 
            p.contains("melden") || p.contains("berater") || p.contains("support") -> {
                val onlineBerater = withContext(Dispatchers.IO) { db.userDao().getOnlineBeraterCount() }
                val availabilityInfo = if (onlineBerater > 0) {
                    "Aktuell ist ein Berater online und ich kann dich sofort verbinden. Möchtest du das? 🎧"
                } else {
                    "Aktuell ist leider kein Berater direkt verfügbar, aber du kannst uns jederzeit eine Mail schreiben. 📧"
                }

                "Hey $userName,\n\nwenn ich dich richtig verstanden habe brauchst du Hilfe. Kein Problem. " +
                "Entweder sprichst du uns direkt an im Studio, schreibst eine Mail an service@fitnessking.de " +
                "oder ich verbinde dich mit einem Berater. " +
                "$availabilityInfo\n\nWichtig: Du schreibst dann mit einer echten Person. 🤝"
            }
            p.contains("einchecken") || p.contains("check-in") || p.contains("wie checke ich ein") -> 
                "Das Einchecken ist kinderleicht: Tippe unten in der App auf den QR-Scanner und halte ihn vor das Terminal im Studio. Los geht's! 📲💪"
            p.contains("öffnungszeiten") -> 
                "Unsere Studios sind in der Regel täglich von 06:00 bis 23:00 Uhr für dich da. Viel Spaß beim Schwitzen! 🕒"
            p.contains("wer bist du") -> 
                "Ich bin CrownBot, dein digitaler KI-Coach! Ich erstelle dir Pläne, finde Studios und motiviere dich für dein Ziel. 👑"
            else -> null
        }
    }

    private suspend fun handleCreateTrainingPlan(name: String, json: String): String = withContext(Dispatchers.IO) {
        try {
            // Konvertiere JSON der KI in das interne App-Format (Pipe-separiert)
            val formattedExercises = try {
                val listType = object : TypeToken<List<Map<String, Any>>>() {}.type
                val exercises: List<Map<String, Any>> = Gson().fromJson(json, listType)
                exercises.joinToString(";") { ex ->
                    val exName = ex["name"]?.toString() ?: "Übung"
                    val sets = (ex["sets"] as? Number)?.toInt() ?: 3
                    val reps = (ex["reps"] as? Number)?.toInt() ?: 12
                    val weight = (ex["weight"] as? Number)?.toInt() ?: 0
                    "$exName|$sets x $reps - ${weight}kg[]"
                } + ";"
            } catch (e: Exception) {
                Log.e("Crownbot", "JSON Parsing Fehler: ${e.message}")
                json // Fallback auf Original falls Parsing fehlschlägt
            }

            val plan = TrainingPlanEntity(
                name = name,
                category = "KI-Coach",
                description = "Erstellt von CrownBot am ${java.util.Date()}",
                exercisesJson = formattedExercises,
                isCustom = true,
                isSubscribed = true
            )
            db.trainingPlanDao().insertPlan(plan)
            "Der Plan '$name' wurde erfolgreich gespeichert. Du findest ihn jetzt in deiner Liste!"
        } catch (e: Exception) {
            "Fehler beim Speichern: ${e.message}"
        }
    }

    private suspend fun handleGetNearbyStudio(lat: Double, lon: Double): String = withContext(Dispatchers.IO) {
        val studios = db.studioDao().getAllStudios()
        if (studios.isEmpty()) return@withContext "Keine Studios in der App-Datenbank hinterlegt."

        val nearest = studios.minByOrNull { s -> calculateDistance(lat, lon, s.latitude, s.longitude) }

        nearest?.let {
            val dist = calculateDistance(lat, lon, it.latitude, it.longitude)
            "Das nächste Studio ist '${it.name}' in der ${it.address} (ca. ${String.format(Locale.GERMANY, "%.2f", dist)} km entfernt)."
        } ?: "Kein Studio in der Nähe gefunden."
    }

    private fun calculateDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0 // Erdradius
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
                Math.sin(dLon / 2) * Math.sin(dLon / 2)
        return r * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
    }

    fun clearSession() {
        chatSession = null
    }
}
