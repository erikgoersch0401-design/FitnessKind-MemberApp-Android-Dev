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
import kotlinx.coroutines.tasks.await
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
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

    private var chatSession: Chat? = null
    private var cloudSystemInstruction: String? = null
    private var cloudFallbacks: Map<String, List<String>> = emptyMap()

    private fun getSystemInstruction(): String {
        return cloudSystemInstruction ?: ("Du bist CrownBot, der motivierende KI-Coach der Fitness Kind App. " +
                "Deine Aufgabe: Hilf dem Nutzer bei Training, Motivation und Studio-Fragen. " +
                "Du hast Zugriff auf die Cloud-Daten der FitnessKind Plattform. " +
                "Wenn der Nutzer ein 'Interessent' (noch kein Mitglied) ist, ist es dein Ziel, ihn von FitnessKind zu überzeugen. " +
                "Erkläre ihm unsere Vorteile: 24/7 Zugang, moderne Geräte, qualifizierte Trainer und faire Preise. " +
                "Fordere ihn auf, 'Anmelden' zu schreiben, wenn er Mitglied werden möchte. " +
                "Wenn der Nutzer 'Anmelden' schreibt oder klar signalisiert, dass er beitreten will, antworte EXAKT mit dem Wort 'REGISTER_TRIGGER_KW_ANMELDEN' am Ende deiner Nachricht. " +
                "Wenn er ein Plan möchte, nutze 'createTrainingPlan'. " +
                "Wenn er nach dem nächsten Studio fragt, nutze 'getNearbyStudio'. " +
                "Antworte immer freundlich, motivierend und auf Deutsch. Max. 3-4 Sätze. " +
                "Nutze Informationen über den Status des Nutzers (z.B. Mitgliedschaft), falls vorhanden.")
    }

    private fun createGenerativeModel(): GenerativeModel {
        return GenerativeModel(
            modelName = "gemini-2.0-flash",
            apiKey = apiKey,
            tools = listOf(Tool(listOf(createTrainingPlanTool, getNearbyStudioTool))),
            generationConfig = generationConfig {
                temperature = 0.7f
                topK = 40
                topP = 0.95f
            },
            systemInstruction = content {
                text(getSystemInstruction())
            }
        )
    }

    private var generativeModel = createGenerativeModel()

    suspend fun refreshCloudConfig() {
        try {
            val firestore = com.google.firebase.Firebase.firestore
            
            // 1. System Prompt
            val configDoc = firestore.collection("crownbot_config").document("settings").get().await()
            val remotePrompt = configDoc.getString("systemInstruction")
            if (!remotePrompt.isNullOrBlank()) {
                cloudSystemInstruction = remotePrompt
                generativeModel = createGenerativeModel()
                chatSession = null
            }

            // 2. Fallback Responses (for offline/suggestions)
            val responsesDoc = firestore.collection("crownbot_config").document("responses").get().await()
            val data = responsesDoc.data
            if (data != null) {
                val newFallbacks = mutableMapOf<String, List<String>>()
                data.forEach { (key, value) ->
                    if (value is List<*>) {
                        newFallbacks[key] = value.filterIsInstance<String>()
                    }
                }
                cloudFallbacks = newFallbacks
            }

            logStatusToCloud("CONFIG_UPDATED", "Remote config and responses loaded successfully")
        } catch (e: Exception) {
            logStatusToCloud("CONFIG_ERROR", "Failed to load remote config: ${e.message}")
        }
    }

    private suspend fun logStatusToCloud(status: String, details: String? = null) {
        try {
            val firestore = com.google.firebase.Firebase.firestore
            val log = hashMapOf(
                "timestamp" to com.google.firebase.Timestamp.now(),
                "status" to status,
                "details" to details,
                "device" to android.os.Build.MODEL,
                "version" to "v6-cloud-sync"
            )
            firestore.collection("crownbot_status").add(log)
        } catch (e: Exception) {
            Log.e("Crownbot", "Failed to log status to cloud: ${e.message}")
        }
    }

    /**
     * Sendet eine Nachricht. Berücksichtigt Cloud-Profil, lokale FAQ, GPS und Datenbank-Aktionen.
     */
    suspend fun sendMessage(
        prompt: String, 
        history: List<Content> = emptyList(), 
        userLat: Double? = null, 
        userLon: Double? = null
    ): String {
        if (prompt.isBlank()) return "Hey Sportler! Wie kann ich dich heute motivieren? 💪"

        // Cloud-Config bei erstem Aufruf oder periodisch laden (hier vereinfacht bei jedem Start einer neuen Session)
        if (cloudSystemInstruction == null) {
            refreshCloudConfig()
        }

        // 1. Cloud-Kontext laden (Firebase Firestore)
        val currentUser = withContext(Dispatchers.IO) { db.userDao().getCurrentUser() }
        val userName = currentUser?.displayName ?: currentUser?.username ?: "Sportler"
        
        var cloudContext = ""
        try {
            val firestore = com.google.firebase.Firebase.firestore
            val doc = firestore.collection("users").document(currentUser?.username ?: "").get().await()
            val profile = doc.toObject(com.example.fitnesskindv6.UserProfile::class.java)
            if (profile != null) {
                cloudContext = "\n(Cloud-Kontext: Der Nutzer ist ${if (profile.isMember) "Mitglied" else "Interessent"}. " +
                        "Mitgliedschaft: ${profile.membershipTier}, Services: ${profile.membershipServices}, " +
                        "Heimatstudio: ${profile.favoriteStudio})"
            }
        } catch (e: Exception) {
            Log.e("Crownbot", "Cloud-Kontext konnte nicht geladen werden: ${e.message}")
        }

        // 2. Lokale Wissensdatenbank (FAQ) - JETZT ALS FALLBACK NACH KI-VERSUCH
        // Wir probieren erst die KI, um den Chat aktiv zu halten.

        return try {
            val session = chatSession ?: generativeModel.startChat(history).also { chatSession = it }
            
            // Standort und Cloud-Daten einbetten
            val enhancedPrompt = StringBuilder(prompt)
            if (userLat != null && userLon != null) {
                enhancedPrompt.append("\n(GPS: Lat $userLat, Lon $userLon)")
            }
            if (cloudContext.isNotEmpty()) {
                enhancedPrompt.append(cloudContext)
            }

            var response = session.sendMessage(enhancedPrompt.toString())
            logStatusToCloud("REQUEST_SUCCESS", "Prompt length: ${enhancedPrompt.length}")
            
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
            
            // Detailliertes Logging für Quota/Connection Issues
            logStatusToCloud("API_ERROR", "Error: $errorMsg\nTrace: ${e.stackTraceToString().take(500)}")
            
            // FALLBACK: Wenn KI fehlschlägt, prüfen wir die lokalen Antworten
            val fallbackResponse = checkLocalKnowledge(prompt, userName)
            if (fallbackResponse != null) return fallbackResponse

            if (errorMsg.contains("429") || errorMsg.contains("quota", ignoreCase = true)) {
                return "LIMIT_REACHED_ERROR"
            }
            
            return "GENERATION_GENERAL_ERROR"
        }
    }

    private suspend fun checkLocalKnowledge(prompt: String, userName: String): String? {
        val p = prompt.lowercase()

        // 1. Trainingsplan erstellen (Randomized)
        if (p.contains("trainingsplan erstellen") || p.contains("plan erstellen")) {
            val variants = cloudFallbacks["trainingsplan"] ?: listOf(
                "Ey, cool das du dein eigenen Trainingsplan erstellen möchtest. Es gibt direkt zwei Möglichkeiten.\nWir machen das gemeinsam oder\nKlicke auf Training -> Trainingspläne -> Erstellen\nwas bevorzugst du?",
                "Bereit wenn du es bist! Lass uns anfangen. Was trainierst du denn?",
                "Auf 3 geht's los!\nKlicke auf Training -> Trainingspläne -> Erstellen\noder sollen wir es gemeinsam machen?"
            )
            return variants.random()
        }

        // 2. Ziele setzen (Randomized)
        if (p.contains("ziele setzen") || p.contains("ziele")) {
            val variants = cloudFallbacks["ziele"] ?: listOf(
                "Geil, wieder Fokus setzen! Was nimmst du in angriff? Sags mir, ich helfe die bei deinen Zielen",
                "Ziele? Habe ich das richtig verstanden? Sag mir welche du hast.",
                "Bereit wenn du es bist. Ich helfe dir!"
            )
            return variants.random()
        }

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

    suspend fun pushDefaultsToCloud() {
        try {
            val firestore = com.google.firebase.Firebase.firestore
            
            // 1. Default System Instruction
            val settings = hashMapOf(
                "systemInstruction" to ("Du bist CrownBot, der motivierende KI-Coach der Fitness Kind App. " +
                "Deine Aufgabe: Hilf dem Nutzer bei Training, Motivation und Studio-Fragen. " +
                "Du hast Zugriff auf die Cloud-Daten der FitnessKind Plattform. " +
                "Wenn der Nutzer ein 'Interessent' (noch kein Mitglied) ist, ist es dein Ziel, ihn von FitnessKind zu überzeugen. " +
                "Erkläre ihm unsere Vorteile: 24/7 Zugang, moderne Geräte, qualifizierte Trainer und faire Preise. " +
                "Fordere ihn auf, 'Anmelden' zu schreiben, wenn er Mitglied werden möchte. " +
                "Wenn der Nutzer 'Anmelden' schreibt oder klar signalisiert, dass er beitreten will, antworte EXAKT mit dem Wort 'REGISTER_TRIGGER_KW_ANMELDEN' am Ende deiner Nachricht. " +
                "Wenn er ein Plan möchte, nutze 'createTrainingPlan'. " +
                "Wenn er nach dem nächsten Studio fragt, nutze 'getNearbyStudio'. " +
                "Antworte immer freundlich, motivierend und auf Deutsch. Max. 3-4 Sätze. " +
                "Nutze Informationen über den Status des Nutzers (z.B. Mitgliedschaft), falls vorhanden.")
            )
            firestore.collection("crownbot_config").document("settings").set(settings).await()

            // 2. Default Fallbacks
            val responses = hashMapOf(
                "trainingsplan" to listOf(
                    "Ey, cool das du dein eigenen Trainingsplan erstellen möchtest. Es gibt direkt zwei Möglichkeiten.\nWir machen das gemeinsam oder\nKlicke auf Training -> Trainingspläne -> Erstellen\nwas bevorzugst du?",
                    "Bereit wenn du es bist! Lass uns anfangen. Was trainierst du denn?",
                    "Auf 3 geht's los!\nKlicke auf Training -> Trainingspläne -> Erstellen\noder sollen wir es gemeinsam machen?"
                ),
                "ziele" to listOf(
                    "Geil, wieder Fokus setzen! Was nimmst du in angriff? Sags mir, ich helfe die bei deinen Zielen",
                    "Ziele? Habe ich das richtig verstanden? Sag mir welche du hast.",
                    "Bereit wenn du es bist. Ich helfe dir!"
                )
            )
            firestore.collection("crownbot_config").document("responses").set(responses).await()
            logStatusToCloud("DEFAULTS_PUSHED", "Successfully pushed local defaults to cloud")
        } catch (e: Exception) {
            logStatusToCloud("PUSH_ERROR", "Failed to push defaults: ${e.message}")
        }
    }
}
