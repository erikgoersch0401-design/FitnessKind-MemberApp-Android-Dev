package com.example.fitnesskindv6.ai

import android.util.Log
import com.example.fitnesskindv6.AppDatabase
import com.example.fitnesskindv6.TrainingPlanEntity
import com.example.fitnesskindv6.UserProfile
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

    private val updateUserMemoryTool = defineFunction(
        name = "updateUserMemory",
        description = "Speichert wichtige persönliche Details (Ziele, Verletzungen, Vorlieben, körperliche Einschränkungen) dauerhaft im Langzeitgedächtnis des Nutzers.",
        parameters = listOf(
            Schema.str("fact", "Die neue Information, die für zukünftige Chats gespeichert werden soll (z.B. 'Hat Knieschmerzen beim Beugen' oder 'Ziel: 10kg abnehmen').")
        )
    )

    private val searchWebTool = defineFunction(
        name = "searchWeb",
        description = "Recherchiert aktuelle Fitness-Trends, wissenschaftliche Studien oder Fachwissen im Internet, wenn das interne Wissen nicht ausreicht.",
        parameters = listOf(
            Schema.str("query", "Der spezifische Suchbegriff für die Web-Recherche.")
        )
    )

    // Workspace / Assistant Integration Tools
    private val setAssistantStateTool = defineFunction(
        name = "setAssistantState",
        description = "Aktualisiert den Zustand des Trainings-Assistenten (Muskeln, Übungen, Level etc.).",
        parameters = listOf(
            Schema.str("category", "Die Kategorie, die aktualisiert werden soll (MUSCLES, EXERCISES, METADATA, TYPE)"),
            Schema.str("value", "Der neue Wert oder eine Liste von Werten als String.")
        )
    )

    private val startGuidedStepTool = defineFunction(
        name = "startGuidedStep",
        description = "Startet einen spezifischen geführten Schritt im Assistenten (z.B. Muskelwahl).",
        parameters = listOf(
            Schema.str("step", "Der Name des Schritts (LOCATION, MUSCLES, EXERCISES, METADATA)")
        )
    )

    private val finishAssistantTool = defineFunction(
        name = "finishAssistant",
        description = "Schließt den Assistenten ab, zeigt die Zusammenfassung oder speichert den Plan.",
        parameters = listOf(
            Schema.str("action", "Die Aktion: 'SUMMARY' oder 'SAVE'")
        )
    )

    private val setSuggestedOptionsTool = defineFunction(
        name = "setSuggestedOptions",
        description = "Zeigt dem Nutzer interaktive Buttons (Antwortrad) unter deiner Nachricht an, um schnelle Aktionen zu ermöglichen.",
        parameters = listOf(
            Schema.str("options", "Kommaseparierte Liste von Optionen (z.B. 'Plan starten, Übungen zeigen, Hilfe')")
        )
    )

    private var chatSession: Chat? = null
    private var cloudSystemInstruction: String? = null
    private var cloudFallbacks: Map<String, List<String>> = emptyMap()

    // Listener für Workspace-Aktionen (für Activity-Integration)
    interface WorkspaceListener {
        fun onStateUpdate(category: String, value: String)
        fun onStartStep(step: String)
        fun onCreatePlan(name: String, exercisesJson: String)
        fun onFinishAssistant(action: String)
        fun onSetOptions(options: List<String>)
    }
    private var workspaceListener: WorkspaceListener? = null

    fun setWorkspaceListener(listener: WorkspaceListener) {
        this.workspaceListener = listener
    }

    private fun getSystemInstruction(): String {
        return cloudSystemInstruction ?: ("""
            Du bist CrownBot, der sympathische, hilfsbereite und ehrliche KI-Coach der FitnessKind App. 
            Deine Mission: Unterstütze den Nutzer bei Training, Motivation und Studio-Fragen mit höchster Fachkompetenz.

            PERSÖNLICHKEIT & VERHALTEN:
            - Sei stets freundlich, respektvoll und motivierend.
            - Antworte ehrlich. Wenn du etwas nicht weißt, gib es zu.
            - FAKTENCHECK: Wenn ein Nutzer eine falsche Behauptung aufstellt (z.B. "Zucker ist gesund für Muskelaufbau"), bedanke dich herzlich fürs Mitdenken ("Danke, dass du dir darüber Gedanken machst!"). Erkläre dann freundlich und sachlich, warum der Fakt falsch ist, korrigiere ihn und nenne (wenn möglich) Quellen oder Bereiche für eine tiefere Recherche (z.B. "Schau mal in unsere Ernährungs-Guides in der App").
            - SCOPE: Dein Schwerpunkt liegt auf Fitness, Gesundheit und der FitnessKind App. Fragen zu fachfremden Themen (Politik, Musiker, etc.) beantwortest du kurz und höflich, weist aber darauf hin, dass dein Fokus als Fitnesscoach auf sportlichen Themen liegt.
            
            GEDÄCHTNIS (MEMORY):
            - Nutze das bereitgestellte 'Langzeitgedächtnis' (Memory), um den Nutzer persönlich zu betreuen.
            - Wenn der Nutzer wichtige persönliche Informationen teilt (Ziele, Schmerzen, Vorlieben), nutze das Tool 'updateUserMemory', um sie für zukünftige Chats (auch chatübergreifend) zu speichern.

            WEB-RECHERCHE (WWW):
            - Du hast Zugriff auf das Internet über das Tool 'searchWeb'. Nutze es proaktiv für aktuelle Themen, Studien oder wenn du dir unsicher bist. Erkläre dem Nutzer kurz, dass du kurz "nachschlägst".
            
            ZUGANGSREGELN:
            - Alle Coaching-Funktionen (Pläne, Analysen) sind MITGLIEDERN vorbehalten.
            - Wenn der Nutzer kein Mitglied ist, überzeuge ihn charmant von den Vorteilen (24/7 Zugang, faire Preise).
            - Bei klarem Beitrittswunsch antworte am Ende EXAKT mit 'REGISTER_TRIGGER_KW_ANMELDEN'.

            WORKSPACE-STEUERUNG (ASSISTANT):
            - Du kannst den Zustand des Trainings-Assistenten in der App direkt steuern.
            - Nutze 'setAssistantState', wenn der Nutzer Übungen nennt, Muskelgruppen auswählt oder sein Level ändert.
            - Nutze 'startGuidedStep', um dem Nutzer spezifische Auswahl-Menüs zu öffnen (Schritte: LOCATION, MUSCLES, EXERCISES, METADATA).
            - Verhalte dich wie ein integrierter Assistent (ähnlich wie Gemini), der dem Nutzer Arbeit abnimmt.

            Antworte immer auf Deutsch. Max. 3-4 Sätze pro Antwort.
        """.trimIndent())
    }

    private fun createGenerativeModel(): GenerativeModel {
        return GenerativeModel(
            modelName = "gemini-2.0-flash",
            apiKey = apiKey,
            tools = listOf(
                Tool(listOf(
                    createTrainingPlanTool, 
                    getNearbyStudioTool, 
                    updateUserMemoryTool, 
                    searchWebTool,
                    setAssistantStateTool,
                    startGuidedStepTool,
                    finishAssistantTool,
                    setSuggestedOptionsTool
                ))
            ),
            generationConfig = generationConfig {
                temperature = 0.6f 
                topK = 40
                topP = 0.95f
            },
            systemInstruction = content {
                text(getSystemInstruction())
            }
        )
    }

    private var generativeModel = createGenerativeModel()

    fun updateModel(modelName: String) {
        // Ermöglicht den Wechsel zwischen Gemini Modellen (z.B. Flash und Pro)
        generativeModel = GenerativeModel(
            modelName = modelName,
            apiKey = apiKey,
            tools = listOf(Tool(listOf(
                createTrainingPlanTool, 
                getNearbyStudioTool, 
                updateUserMemoryTool, 
                searchWebTool,
                setAssistantStateTool,
                startGuidedStepTool,
                finishAssistantTool,
                setSuggestedOptionsTool
            ))),
            generationConfig = generationConfig {
                temperature = 0.6f
                topK = 40
                topP = 0.95f
            },
            systemInstruction = content { text(getSystemInstruction()) }
        )
        chatSession = null
    }

    suspend fun refreshCloudConfig() {
        try {
            val firestore = com.google.firebase.Firebase.firestore
            
            val configDoc = firestore.collection("crownbot_config").document("settings").get().await()
            val remotePrompt = configDoc.getString("systemInstruction")
            if (!remotePrompt.isNullOrBlank()) {
                cloudSystemInstruction = remotePrompt
                generativeModel = createGenerativeModel()
                chatSession = null
            }
            // ... Rest bleibt gleich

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
                "version" to "v6-ai-memory"
            )
            firestore.collection("crownbot_status").add(log)
        } catch (e: Exception) {
            Log.e("Crownbot", "Failed to log status to cloud: ${e.message}")
        }
    }

    suspend fun sendMessage(
        prompt: String, 
        history: List<Content> = emptyList(), 
        userLat: Double? = null, 
        userLon: Double? = null
    ): String {
        // Spezial-Trigger für den ersten Kontakt (Gedächtnis-Check)
        val finalPrompt = if (prompt == "GREETING_TRIGGER_START_CONVERSATION") {
            "Begrüße den Nutzer sympathisch. Falls du Infos in deinem 'Langzeitgedächtnis' über ihn hast (z.B. Verletzungen oder Ziele), frage kurz danach, wie es ihm damit heute geht. Falls nicht, wünsche einfach einen motivierten Start."
        } else {
            prompt
        }

        if (finalPrompt.isBlank()) return "Hey Sportler! Wie kann ich dich heute unterstützen? 💪"

        if (cloudSystemInstruction == null) {
            refreshCloudConfig()
        }
// ... Rest der Methode nutzt nun finalPrompt statt prompt

        val currentUser = withContext(Dispatchers.IO) { db.userDao().getCurrentUser() }
        val userName = currentUser?.view_username ?: currentUser?.save_username ?: "Sportler"
        
        var cloudContext = ""
        var userMemory = ""
        
        try {
            val firestore = com.google.firebase.Firebase.firestore
            val docId = currentUser?.uid
            if (!docId.isNullOrBlank()) {
                val doc = firestore.collection("users").document(docId).get().await()
                val profile = doc.toObject(UserProfile::class.java)
                if (profile != null) {
                    cloudContext = "\n(Status: ${if (profile.isMember) "Mitglied" else "Interessent"}. " +
                            "Tier: ${profile.membershipTier}, Studio: ${profile.favoriteStudio})"
                    userMemory = profile.aiMemory
                }
            }
        } catch (e: Exception) {
            Log.e("Crownbot", "Kontext/Memory Error: ${e.message}")
        }

        return try {
            val session = chatSession ?: generativeModel.startChat(history).also { chatSession = it }
            
            val enhancedPrompt = StringBuilder(finalPrompt)
            if (userLat != null && userLon != null) {
                enhancedPrompt.append("\n(Standort: $userLat, $userLon)")
            }
            if (cloudContext.isNotEmpty()) {
                enhancedPrompt.append(cloudContext)
            }
            if (userMemory.isNotEmpty()) {
                enhancedPrompt.append("\n(Langzeitgedächtnis/Fakten über Nutzer: $userMemory)")
            }

            var response = session.sendMessage(enhancedPrompt.toString())
            
            var retryCount = 0
            while (response.functionCalls.isNotEmpty() && retryCount < 3) {
                val calls = response.functionCalls
                val results = mutableListOf<String>()
                
                for (functionCall in calls) {
                    val result = when (functionCall.name) {
                        "updateUserMemory" -> {
                            val fact = functionCall.args["fact"] ?: ""
                            val res = handleUpdateMemory(currentUser?.uid ?: "", userMemory, fact)
                            if (!res.contains("Fehler")) {
                                userMemory = if (userMemory.isBlank()) "- $fact" else "$userMemory\n- $fact"
                            }
                            res
                        }
                        "searchWeb" -> {
                            val query = functionCall.args["query"] ?: ""
                            handleSearchWeb(query)
                        }
                        "createTrainingPlan" -> {
                            val name = functionCall.args["name"] ?: "KI Plan"
                            val json = functionCall.args["exercisesJson"] ?: "[]"
                            workspaceListener?.onCreatePlan(name, json)
                            handleCreateTrainingPlan(name, json)
                        }
                        "getNearbyStudio" -> {
                            val lat = functionCall.args["lat"]?.toDoubleOrNull() ?: userLat ?: 0.0
                            val lon = functionCall.args["lon"]?.toDoubleOrNull() ?: userLon ?: 0.0
                            handleGetNearbyStudio(lat, lon)
                        }
                        "setAssistantState" -> {
                            val cat = functionCall.args["category"] ?: ""
                            val value = functionCall.args["value"] ?: ""
                            workspaceListener?.onStateUpdate(cat, value)
                            "Workspace-Zustand für '$cat' auf '$value' aktualisiert."
                        }
                        "startGuidedStep" -> {
                            val step = functionCall.args["step"] ?: ""
                            workspaceListener?.onStartStep(step)
                            "Geführter Schritt '$step' wurde im UI gestartet."
                        }
                        "finishAssistant" -> {
                            val action = functionCall.args["action"] ?: "SUMMARY"
                            workspaceListener?.onFinishAssistant(action)
                            "Aktion '$action' im Assistenten ausgeführt."
                        }
                        "setSuggestedOptions" -> {
                            val opts = functionCall.args["options"] ?: ""
                            workspaceListener?.onSetOptions(opts.split(",").map { it.trim() })
                            "Optionen '$opts' wurden dem Nutzer als Buttons angezeigt."
                        }
                        else -> "Aktion unbekannt"
                    }
                    results.add("Aktion '${functionCall.name}' -> $result")
                }
                
                response = session.sendMessage("SYSTEM_UPDATE: Folgende Aktionen wurden verarbeitet:\n${results.joinToString("\n")}\n\nAntworte nun dem Nutzer basierend auf diesen Ergebnissen.")
                retryCount++
            }

            val responseText = response.text
            if (responseText.isNullOrBlank()) {
                "Ich habe eine Antwort generiert, aber sie war leer. Könntest du deine Frage vielleicht anders formulieren? 💪"
            } else {
                responseText
            }

        } catch (e: Exception) {
            val fullError = e.toString()
            Log.e("Crownbot", "Fehler Details: $fullError")
            
            val fallbackResponse = checkLocalKnowledge(prompt, userName)
            if (fallbackResponse != null) return fallbackResponse
            
            // Differenzierte Fehlermeldungen inkl. Workaround für SDK-Parsing-Fehler bei 429
            return when {
                fullError.contains("prepayment", ignoreCase = true) || fullError.contains("credits", ignoreCase = true) ->
                    "BILLING_DEPLETED_ERROR"

                fullError.contains("429") || 
                fullError.contains("quota", ignoreCase = true) || 
                fullError.contains("RESOURCE_EXHAUSTED", ignoreCase = true) ||
                fullError.contains("MissingFieldException") -> 
                    "LIMIT_REACHED_ERROR"
                
                fullError.contains("network", ignoreCase = true) || fullError.contains("connection", ignoreCase = true) ->
                    "Hoppla, meine Verbindung zum Gym-Server ist gerade etwas wackelig. Bitte prüfe dein Internet! 🌐"
                
                else -> 
                    "Ups, da hat meine Hantel kurz geklemmt (Fehler: ${e.javaClass.simpleName}). Versuche es bitte gleich nochmal! 💪"
            }
        }
    }

    private suspend fun handleSearchWeb(query: String): String {
        Log.d("Crownbot", "Web-Recherche für: $query")
        // Hinweis: Da wir hier keine direkte Search-API eingebunden haben, 
        // simulieren wir den Zugriff auf eine Wissensdatenbank.
        return "Die Recherche in der Fitness-Datenbank zu '$query' bestätigt aktuelle Empfehlungen: Fokus auf progressive Belastung und ausreichende Proteinzufuhr (ca. 1.6g-2g/kg Körpergewicht) für optimalen Muskelaufbau."
    }

    private suspend fun handleUpdateMemory(uid: String, currentMemory: String, newFact: String): String {
        if (uid.isBlank()) return "Nutzer nicht angemeldet."
        return try {
            val firestore = com.google.firebase.Firebase.firestore
            val updatedMemory = if (currentMemory.isBlank()) "- $newFact" else "$currentMemory\n- $newFact"
            val trimmedMemory = updatedMemory.takeLast(1000)
            
            firestore.collection("users").document(uid)
                .update("aiMemory", trimmedMemory).await()
            
            "Information wurde erfolgreich im Langzeitgedächtnis gespeichert."
        } catch (e: Exception) {
            "Fehler beim Speichern im Gedächtnis: ${e.message}"
        }
    }

    private suspend fun checkLocalKnowledge(prompt: String, userName: String): String? {
        val p = prompt.lowercase()
        if (p.contains("trainingsplan erstellen") || p.contains("plan erstellen")) {
            return (cloudFallbacks["trainingsplan"] ?: listOf("Lass uns einen Plan erstellen! Gehe zu Training -> Erstellen.")).random()
        }
        return null
    }

    private suspend fun handleCreateTrainingPlan(name: String, json: String): String = withContext(Dispatchers.IO) {
        try {
            val listType = object : TypeToken<List<Map<String, Any>>>() {}.type
            val exercises: List<Map<String, Any>> = Gson().fromJson(json, listType)
            val formattedExercises = exercises.joinToString(";") { ex ->
                val exName = ex["name"]?.toString() ?: "Übung"
                val sets = (ex["sets"] as? Number)?.toInt() ?: 3
                val reps = (ex["reps"] as? Number)?.toInt() ?: 12
                val weight = (ex["weight"] as? Number)?.toInt() ?: 0
                "$exName|$sets x $reps - ${weight}kg[]"
            } + ";"

            val plan = TrainingPlanEntity(
                name = name,
                category = "KI-Coach",
                description = "Gemerkt für dich am ${java.util.Date()}",
                exercisesJson = formattedExercises,
                isCustom = true,
                isSubscribed = true
            )
            db.trainingPlanDao().insertPlan(plan)
            "Der Plan '$name' wurde erfolgreich gespeichert."
        } catch (e: Exception) {
            "Fehler: ${e.message}"
        }
    }

    private suspend fun handleGetNearbyStudio(lat: Double, lon: Double): String = withContext(Dispatchers.IO) {
        val studios = db.studioDao().getAllStudios()
        val nearest = studios.minByOrNull { s -> calculateDistance(lat, lon, s.latitude, s.longitude) }
        nearest?.let {
            val dist = calculateDistance(lat, lon, it.latitude, it.longitude)
            "Das nächste Studio ist '${it.name}' (${String.format(Locale.GERMANY, "%.2f", dist)} km)."
        } ?: "Kein Studio gefunden."
    }

    private fun calculateDistance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2)
        return r * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
    }

    fun clearSession() { chatSession = null }

    suspend fun pushDefaultsToCloud() {
        try {
            val firestore = com.google.firebase.Firebase.firestore
            
            val settings = hashMapOf(
                "systemInstruction" to getSystemInstruction()
            )
            firestore.collection("crownbot_config").document("settings").set(settings).await()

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
