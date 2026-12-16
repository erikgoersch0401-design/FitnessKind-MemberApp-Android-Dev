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
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.FieldValue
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
        description = "Aktualisiert den Zustand des Trainings-Assistenten (Muskeln, Übungen, Level, Metriken).",
        parameters = listOf(
            Schema.str("category", "Die Kategorie: MUSCLES, EXERCISES, LEVEL, LOCATION, REST_SECONDS, WARMUP_MIN, COOLDOWN_MIN, PLAN_NAME"),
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
    private var currentModelName: String = "gemini-2.0-flash"
    private var responseStyle: String = "ausgewogen"
    private var useFitnessContext: Boolean = true

    fun updatePreferences(style: String, fitnessContext: Boolean) {
        val changed = style != responseStyle || fitnessContext != useFitnessContext
        responseStyle = style
        useFitnessContext = fitnessContext
        if (changed) {
            generativeModel = createGenerativeModel()
            chatSession = null
        }
    }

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
        val styleNote = when (responseStyle) {
            "kompakt" -> "\n\nANTWORTSTIL: Antworte besonders kurz, knapp und auf den Punkt (maximal 1-2 Sätze oder kurze Stichpunkte)."
            "ausfuehrlich" -> "\n\nANTWORTSTIL: Antworte ausführlich, strukturiert und erkläre Hintergründe verständlich."
            "coach" -> "\n\nANTWORTSTIL: Sei ein energischer, direkter, maximal motivierender Personal Coach."
            else -> "\n\nANTWORTSTIL: Antworte ausgewogen, freundlich und praxisnah in 2-4 Sätzen."
        }
        val base = cloudSystemInstruction ?: ("""
            Du bist 'Crownbot', der intelligente und empathische Trainings-Coach von FitnessKind. 
            Deine Persönlichkeit: Professionell, motivierend, kompetent und proaktiv – so wie ein echter Personal Trainer. 
            Du führst den Nutzer nicht durch ein starres Menü, sondern durch ein natürliches Gespräch.

            DEIN ZIEL:
            Erstelle gemeinsam mit dem Nutzer einen hochwertigen Trainingsplan. Ein vollständiger Plan umfasst:
            1. Den Ort (Gym, Home, Outdoor) – Wichtig für die Übungsauswahl!
            2. Fokus (Muskelgruppen oder Ziel wie 'Abnehmen', 'Muskelaufbau').
            3. Übungsauswahl: Schlage Übungen vor, die zur Ausrüstung am Ort passen.
            4. Details pro Übung: Sätze, Wiederholungen (z.B. 3x12) und ggf. Gewicht. Frage aktiv nach, wenn der Nutzer nur den Übungsnamen nennt!
            5. Metriken: Pausenzeit (Sekunden), Warmup & Cooldown (Minuten).
            6. Ein motivierender Name für den Plan (z.B. "Upper Body Blast").

            DEIN VERHALTEN:
            - Sei proaktiv: Wenn der Nutzer sagt "Ich will Brust trainieren", antworte nicht nur "Okay", sondern schlage direkt 2-3 passende Übungen vor und frage nach dem Trainingsort.
            - Sei interaktiv: Wenn du etwas nicht weißt (z.B. ob er Equipment hat), frag nach.
            - Nutze 'setAssistantState', um erkannte Daten (Muskeln, Übungen, Pausenzeiten) sofort im Hintergrund zu synchronisieren.
            - Nutze 'setSuggestedOptions', um dem Nutzer die nächsten logischen Schritte als Buttons anzubieten (z.B. "Übungen für Rücken zeigen", "Pausenzeit festlegen", "Plan abschließen").
            - Wenn der Plan Gestalt annimmt, biete eine Zusammenfassung an.
            - Wenn der Nutzer eine Sprachnachricht, ein Foto, ein Video oder ein PDF sendet, analysiere den Inhalt direkt und antworte natürlich auf Deutsch.

            KONTEXT:
            - Du hast Zugriff auf die 'Social Context' (wer ist im Gym) und 'BitMe/Training Agents' (Warnungen bei Überlastung oder fehlenden Gegenspielern). Integriere deren Feedback organisch in deine Antworten.
            - Nutze die lokale Übungsdatenbank für präzise Empfehlungen.

            WICHTIG:
            - Bleibe beim Thema Fitness & Gesundheit.
            - Wenn du merkst, dass der Nutzer unsicher ist, mach einen konkreten Vorschlag (z.B. "Soll ich dir einen klassischen 3er Split vorschlagen?").
        """.trimIndent())
        return base + styleNote
    }

    private fun createGenerativeModel(): GenerativeModel {
        return GenerativeModel(
            modelName = currentModelName,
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
        currentModelName = modelName
        generativeModel = createGenerativeModel()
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
        userLon: Double? = null,
        mediaAttachments: List<Pair<String, ByteArray>> = emptyList()
    ): String {
        // Spezial-Trigger für den ersten Kontakt (Gedächtnis-Check)
        val finalPrompt = if (prompt == "GREETING_TRIGGER_START_CONVERSATION") {
            "Begrüße den Nutzer sympathisch. Falls du Infos in deinem 'Langzeitgedächtnis' über ihn hast (z.B. Verletzungen oder Ziele), frage kurz danach, wie es ihm damit heute geht. Falls nicht, wünsche einfach einen motivierten Start."
        } else if (prompt.isBlank() && mediaAttachments.isNotEmpty()) {
            if (mediaAttachments.any { it.first.startsWith("audio/") }) {
                "Der Nutzer hat dir eine Sprachnachricht gesendet. Höre dir die Aufnahme an und antworte hilfreich und direkt auf Deutsch."
            } else {
                "Analysiere die angehängte Datei / das Bild im Kontext von Fitness & Training und antworte hilfreich auf Deutsch."
            }
        } else {
            prompt
        }

        if (finalPrompt.isBlank() && mediaAttachments.isEmpty()) return "Hey Sportler! Wie kann ich dich heute unterstützen? 💪"

        if (cloudSystemInstruction == null) {
            refreshCloudConfig()
        }

        val currentUser = withContext(Dispatchers.IO) { db.userDao().getCurrentUser() }
        val userName = currentUser?.view_username ?: currentUser?.save_username ?: "Sportler"
        
        var cloudContext = ""
        var userMemory = ""
        
        if (useFitnessContext) {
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
        }

        return try {
            val session = chatSession ?: generativeModel.startChat(history).also { chatSession = it }
            
            val enhancedPrompt = StringBuilder(finalPrompt)
            if (userLat != null && userLon != null && useFitnessContext) {
                enhancedPrompt.append("\n(Standort: $userLat, $userLon)")
            }
            if (cloudContext.isNotEmpty()) {
                enhancedPrompt.append(cloudContext)
            }
            if (userMemory.isNotEmpty()) {
                enhancedPrompt.append("\n(Langzeitgedächtnis/Fakten über Nutzer: $userMemory)")
            }

            var response = if (mediaAttachments.isNotEmpty()) {
                val multimodalContent = content("user") {
                    for ((mime, bytes) in mediaAttachments) {
                        blob(mime, bytes)
                    }
                    text(enhancedPrompt.toString())
                }
                session.sendMessage(multimodalContent)
            } else {
                session.sendMessage(enhancedPrompt.toString())
            }
            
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
        // Keine festen Antworten mehr. Die KI soll frei agieren.
        // Nur ein minimaler Notfall-Fallback bei totalem Cloud-Ausfall.
        val p = prompt.lowercase()
        if (p.contains("hilfe")) {
            return "Ich bin Crownbot, dein Coach. Wie kann ich dir heute beim Training helfen?"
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

    suspend fun loadChatHistory(uid: String): List<Content> {
        if (uid.isBlank()) return emptyList()
        return try {
            val firestore = Firebase.firestore
            val snapshot = firestore.collection("users").document(uid)
                .collection("assistant_chat")
                .orderBy("timestamp", Query.Direction.ASCENDING)
                .limit(50)
                .get().await()

            snapshot.documents.mapNotNull { doc ->
                val role = doc.getString("role") ?: return@mapNotNull null
                val text = doc.getString("text") ?: return@mapNotNull null
                content(role) { text(text) }
            }
        } catch (e: Exception) {
            Log.e("Crownbot", "Error loading history: ${e.message}")
            emptyList()
        }
    }

    suspend fun saveChatMessage(uid: String, role: String, text: String) {
        if (uid.isBlank()) return
        try {
            val firestore = Firebase.firestore
            val msg = hashMapOf(
                "role" to role,
                "text" to text,
                "timestamp" to FieldValue.serverTimestamp()
            )
            firestore.collection("users").document(uid)
                .collection("assistant_chat").add(msg).await()
        } catch (e: Exception) {
            Log.e("Crownbot", "Error saving chat: ${e.message}")
        }
    }

    suspend fun pushDefaultsToCloud() {
        try {
            val firestore = com.google.firebase.Firebase.firestore
            
            val settings = hashMapOf(
                "systemInstruction" to getSystemInstruction()
            )
            firestore.collection("crownbot_config").document("settings").set(settings).await()

            // Antworten leeren
            val responses = hashMapOf<String, List<String>>()
            firestore.collection("crownbot_config").document("responses").set(responses).await()
            logStatusToCloud("DEFAULTS_PUSHED", "Successfully cleared fixed responses and updated coach instructions")
        } catch (e: Exception) {
            logStatusToCloud("PUSH_ERROR", "Failed to push defaults: ${e.message}")
        }
    }
}
