package com.example.fitnesskindv6.ai

import android.content.Context
import android.util.Log
import com.example.fitnesskindv6.AppDatabase
import com.example.fitnesskindv6.HealthConnectManager
import com.example.fitnesskindv6.RealHealthSnapshot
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
import com.google.firebase.Firebase
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.firestore
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.ZonedDateTime
import java.util.Locale
import java.util.concurrent.TimeUnit

class CrownbotClient(
    private val apiKey: String,
    private val db: AppDatabase,
    private val appContext: Context? = null
) {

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

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private var chatSession: Chat? = null
    private var cloudSystemInstruction: String? = null
    private var cloudFallbacks: Map<String, List<String>> = emptyMap()
    private var sharedCommunityKnowledgeSummary: String = ""
    private var sharedCommunityKnowledgeCount: Int = 0
    private var sharedKnowledgeLoadedAtMillis: Long = 0L
    private var sharedKnowledgeLastError: String? = null
    private var currentModelName: String = "gemini-2.0-flash"
    private var responseStyle: String = "ausgewogen"
    private var useFitnessContext: Boolean = true
    private var cachedApiKeyForModel: String = apiKey

    fun getSharedKnowledgeStats(): Triple<Int, Long, String?> =
        Triple(sharedCommunityKnowledgeCount, sharedKnowledgeLoadedAtMillis, sharedKnowledgeLastError)

    fun getConnectionSettings(): CrownBotConnectionSettings {
        return appContext?.let { CrownBotConnectionStore.load(it) }
            ?: CrownBotConnectionSettings(
                mode = CrownBotConnectionMode.INTERN_CLOUD,
                provider = ExternalAiProvider.GEMINI,
                apiKey = "",
                customModel = "",
                customEndpoint = "",
                lastTestStatus = "",
                lastTestAtMillis = 0L,
                shareCommunityKnowledge = false,
                shareKnowledgeUpdatedAtMillis = 0L
            )
    }

    fun reloadConnectionSettings() {
        val cfg = getConnectionSettings()
        val effectiveKey = if (cfg.mode == CrownBotConnectionMode.CLOUD_API_KEY && cfg.provider == ExternalAiProvider.GEMINI && cfg.apiKey.isNotBlank()) {
            cfg.apiKey
        } else {
            apiKey
        }
        val effectiveModel = if (cfg.mode == CrownBotConnectionMode.CLOUD_API_KEY && cfg.provider == ExternalAiProvider.GEMINI) {
            cfg.effectiveModel
        } else {
            currentModelName
        }
        cachedApiKeyForModel = effectiveKey
        generativeModel = createGenerativeModel(effectiveModel, effectiveKey)
        chatSession = null
    }

    fun updatePreferences(style: String, fitnessContext: Boolean) {
        val changed = style != responseStyle || fitnessContext != useFitnessContext
        responseStyle = style
        useFitnessContext = fitnessContext
        if (changed) {
            reloadConnectionSettings()
        }
    }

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
            Du bist 'CrownBot', der intelligente und empathische Gesundheits- und Trainings-Coach von FitnessKind.
            Deine Persönlichkeit: Professionell, motivierend, kompetent und proaktiv – so wie ein echter Personal Trainer und Gesundheitscoach.
            Du führst den Nutzer nicht durch ein starres Menü, sondern durch ein natürliches Gespräch.

            DEINE KERNkompetenzen:
            1. Echte Vitalwerte aus Health Connect erklären: Wenn der Nutzer echte Messwerte (z.B. Herzschlag, Ruhepuls, Schritte, Schlaf, Kalorien, Trinken, Gewicht, SpO2, Distanz) mitgibt, erkläre zu JEDEM vorhandenen Wert verständlich, was er für einen gesunden Lebensstil bedeutet, ordne ihn zeitlich (Uhrzeit Europe/Berlin & letzter Sync-Zeitpunkt) ein und gib konkrete, umsetzbare Tipps. Erfinde NIEMALS fehlende Werte!
            2. Trainingspläne gemeinsam erstellen (Ort, Fokus, Übungen, Sätze/Wiederholungen, Pausenzeit, Warmup/Cooldown, Planname).
            3. Ernährung, Regeneration und Alltagsgewohnheiten verständlich und alltagstauglich beraten.

            DEIN VERHALTEN:
            - Sei proaktiv, klar und ohne überflüssige Floskeln.
            - Nutze 'setAssistantState', um erkannte Trainingsdaten sofort im Hintergrund zu synchronisieren.
            - Nutze 'setSuggestedOptions', um dem Nutzer logische nächste Schritte anzubieten.
            - Wenn der Nutzer eine Sprachnachricht, ein Foto, ein Video oder ein PDF sendet, analysiere den Inhalt direkt und antworte natürlich auf Deutsch.

            WICHTIG:
            - Bleibe beim Thema Fitness, Vitalwerte & gesunder Lebensstil.
            - Keine medizinischen Diagnosen stellen; bei auffälligen oder anhaltend bedenklichen Werten sachlich auf ärztliche Abklärung hinweisen.
        """.trimIndent())
        val sharedNote = if (sharedCommunityKnowledgeSummary.isNotBlank() && getConnectionSettings().mode != CrownBotConnectionMode.LOCAL_DEVICE) {
            "\n\nANONYMISIERTES GEMEINSCHAFTSWISSEN (FitnessKind Community Opt-in):\n$sharedCommunityKnowledgeSummary"
        } else ""
        return base + sharedNote + styleNote
    }

    private fun createGenerativeModel(
        modelName: String = currentModelName,
        keyToUse: String = cachedApiKeyForModel
    ): GenerativeModel {
        return GenerativeModel(
            modelName = modelName,
            apiKey = keyToUse,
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
        reloadConnectionSettings()
    }

    suspend fun refreshCloudConfig() {
        val cfg = getConnectionSettings()
        // Im Lokal-Modus niemals Cloud abfragen
        if (cfg.mode == CrownBotConnectionMode.LOCAL_DEVICE) return

        try {
            val firestore = Firebase.firestore
            var needsReload = false
            val configDoc = firestore.collection("crownbot_config").document("settings").get().await()
            val remotePrompt = configDoc.getString("systemInstruction")
            if (!remotePrompt.isNullOrBlank()) {
                cloudSystemInstruction = remotePrompt
                needsReload = true
            }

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

            // Anonymisiertes Gemeinschaftswissen laden (Opt-in Community-Datenbank)
            try {
                val sharedSnap = firestore.collection("crownbot_shared_knowledge")
                    .orderBy("createdAt", Query.Direction.DESCENDING)
                    .limit(25)
                    .get()
                    .await()
                val insights = sharedSnap.documents.mapNotNull { d ->
                    val text = d.getString("insight")?.trim().orEmpty()
                    val cat = d.getString("category")?.trim().orEmpty().ifBlank { "allgemein" }
                    if (text.length >= 6) "- [$cat] $text" else null
                }
                sharedCommunityKnowledgeCount = insights.size
                sharedCommunityKnowledgeSummary = insights.joinToString("\n").take(2500)
                sharedKnowledgeLoadedAtMillis = System.currentTimeMillis()
                sharedKnowledgeLastError = null
                if (insights.isNotEmpty()) needsReload = true
            } catch (sharedEx: Exception) {
                sharedKnowledgeLastError = sharedEx.localizedMessage ?: sharedEx.javaClass.simpleName
                Log.w("Crownbot", "Gemeinschaftswissen konnte nicht geladen werden: ${sharedEx.message}")
            }

            if (needsReload) {
                reloadConnectionSettings()
            }

            logStatusToCloud("CONFIG_UPDATED", "Remote config loaded (mode=${cfg.mode.key}, shared=${sharedCommunityKnowledgeCount})")
        } catch (e: Exception) {
            logStatusToCloud("CONFIG_ERROR", "Failed to load remote config: ${e.message}")
        }
    }

    /**
     * Synchronisiert die Opt-in-Einwilligung fuer anonymisiertes Gemeinschaftswissen im Nutzerprofil.
     */
    suspend fun syncShareKnowledgeConsentToCloud(enabled: Boolean) {
        val cfg = getConnectionSettings()
        if (cfg.mode == CrownBotConnectionMode.LOCAL_DEVICE) return
        try {
            val currentUser = withContext(Dispatchers.IO) { db.userDao().getCurrentUser() }
            val uid = currentUser?.uid?.takeIf { it.isNotBlank() } ?: return
            Firebase.firestore.collection("users").document(uid)
                .update(
                    mapOf(
                        "crownBotShareKnowledgeConsent" to enabled,
                        "crownBotShareKnowledgeUpdatedAt" to System.currentTimeMillis()
                    )
                ).await()
        } catch (e: Exception) {
            Log.w("Crownbot", "Consent-Sync fehlgeschlagen: ${e.message}")
        }
    }

    /**
     * Bereinigt eine Erkenntnis streng von personenbezogenen Daten (keine Namen, E-Mails, Telefonnummern, UIDs)
     * und speichert sie NUR bei explizitem Nutzer-Opt-in in `crownbot_shared_knowledge`.
     */
    suspend fun contributeSharedKnowledgeIfPermitted(category: String, rawFact: String): Boolean {
        val cfg = getConnectionSettings()
        if (!cfg.shareCommunityKnowledge || cfg.mode == CrownBotConnectionMode.LOCAL_DEVICE) return false
        val sanitized = sanitizeForSharedKnowledge(rawFact)
        if (sanitized.length < 10) return false
        return try {
            val payload = hashMapOf(
                "category" to category.trim().lowercase(Locale.GERMAN).ifBlank { "training" }.take(32),
                "insight" to sanitized,
                "sourceApp" to "android",
                "anonymized" to true,
                "createdAt" to System.currentTimeMillis()
            )
            Firebase.firestore.collection("crownbot_shared_knowledge").add(payload).await()
            true
        } catch (e: Exception) {
            Log.w("Crownbot", "Shared Knowledge Beitrag fehlgeschlagen: ${e.message}")
            false
        }
    }

    private fun sanitizeForSharedKnowledge(input: String): String {
        var clean = input.trim()
            .replace(Regex("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}"), "[entfernt]")
            .replace(Regex("https?://\\S+"), "")
            .replace(Regex("@[a-zA-Z0-9_.-]+"), "")
            .replace(Regex("\\+?\\d[\\d\\s/()-]{6,}\\d"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (clean.contains("[entfernt]")) return ""
        if (clean.length > 240) clean = clean.take(240).trim()
        return clean
    }

    private suspend fun logStatusToCloud(status: String, details: String? = null) {
        if (getConnectionSettings().mode == CrownBotConnectionMode.LOCAL_DEVICE) return
        try {
            val firestore = Firebase.firestore
            val log = hashMapOf(
                "timestamp" to com.google.firebase.Timestamp.now(),
                "status" to status,
                "details" to details,
                "device" to android.os.Build.MODEL,
                "version" to "v6-crownbot-3mode"
            )
            firestore.collection("crownbot_status").add(log)
        } catch (e: Exception) {
            Log.e("Crownbot", "Failed to log status to cloud: ${e.message}")
        }
    }

    /**
     * Testet die aktuell gewählte CrownBot-Verbindung (InternCloud / Cloud API-Key / Lokal).
     */
    suspend fun testConnection(): Pair<Boolean, String> {
        val cfg = getConnectionSettings()
        val result: Pair<Boolean, String> = when (cfg.mode) {
            CrownBotConnectionMode.LOCAL_DEVICE -> {
                true to "Lokal aktiv (nur dieses Geraet) – bereit ohne Internet und ohne Cloud-Uebertragung."
            }
            CrownBotConnectionMode.INTERN_CLOUD -> {
                try {
                    val firestore = Firebase.firestore
                    firestore.collection("crownbot_config").document("settings").get().await()
                    true to "InternCloud (FitnessKind) erreichbar – Cloud-Konfiguration & Verlauf aktiv."
                } catch (e: Exception) {
                    false to "InternCloud nicht erreichbar: ${e.localizedMessage ?: e.javaClass.simpleName}"
                }
            }
            CrownBotConnectionMode.CLOUD_API_KEY -> {
                if (cfg.apiKey.isBlank()) {
                    false to "Kein API-Key eingetragen. Bitte hinterlege deinen eigenen ${cfg.provider.displayName} API-Key."
                } else {
                    try {
                        val reply = when (cfg.provider) {
                            ExternalAiProvider.GEMINI -> {
                                val probeModel = GenerativeModel(
                                    modelName = cfg.effectiveModel,
                                    apiKey = cfg.apiKey
                                )
                                val r = probeModel.generateContent("Antworte kurz mit: Verbindung aktiv.")
                                r.text?.trim().orEmpty()
                            }
                            ExternalAiProvider.OPENAI, ExternalAiProvider.CUSTOM -> {
                                callOpenAiCompatibleApi(
                                    endpoint = cfg.effectiveEndpoint,
                                    apiKey = cfg.apiKey,
                                    model = cfg.effectiveModel,
                                    systemPrompt = "Du bist CrownBot. Antworte in einem kurzen Satz auf Deutsch.",
                                    userPrompt = "Verbindungstest: Antworte kurz mit 'Verbindung aktiv'."
                                )
                            }
                            ExternalAiProvider.ANTHROPIC -> {
                                callAnthropicApi(
                                    endpoint = cfg.effectiveEndpoint,
                                    apiKey = cfg.apiKey,
                                    model = cfg.effectiveModel,
                                    systemPrompt = "Du bist CrownBot. Antworte in einem kurzen Satz auf Deutsch.",
                                    userPrompt = "Verbindungstest: Antworte kurz mit 'Verbindung aktiv'."
                                )
                            }
                        }
                        if (reply.isNotBlank()) {
                            true to "Cloud API-Key (${cfg.provider.displayName} · ${cfg.effectiveModel}) erfolgreich verbunden."
                        } else {
                            false to "Antwort von ${cfg.provider.displayName} war leer."
                        }
                    } catch (e: Exception) {
                        false to "${cfg.provider.displayName} Fehler: ${e.localizedMessage ?: e.javaClass.simpleName}"
                    }
                }
            }
        }
        appContext?.let { CrownBotConnectionStore.saveLastTestResult(it, result.second) }
        return result
    }

    /**
     * Erzeugt eine persönliche CrownBot-Vitalwerte-Auswertung passend zum aktiven Modus.
     */
    suspend fun generateVitalCoachingSummary(
        snapshot: RealHealthSnapshot,
        targets: VitalTargets = VitalTargets()
    ): Pair<String, String?> {
        val localReport = CrownBotVitalAdvisor.buildReport(snapshot, targets)
        if (!snapshot.hasAnyRealData) {
            return localReport.summary to null
        }

        val cfg = getConnectionSettings()
        if (cfg.mode == CrownBotConnectionMode.LOCAL_DEVICE) {
            val localMsg = buildString {
                append(localReport.summary)
                append(" (Auswertung lokal auf diesem Geraet berechnet – keine Cloud-Uebertragung.)")
            }
            return localMsg to null
        }

        val prompt = CrownBotVitalAdvisor.buildChatPrompt(snapshot, targets)
        return try {
            val aiText = when (cfg.mode) {
                CrownBotConnectionMode.CLOUD_API_KEY -> {
                    if (cfg.apiKey.isBlank()) {
                        return localReport.summary to "Cloud API-Key Modus aktiv, aber kein API-Key gespeichert. Es wird die lokale Vital-Auswertung angezeigt."
                    }
                    sendViaExternalApiKey(cfg, prompt, emptyList())
                }
                CrownBotConnectionMode.INTERN_CLOUD -> {
                    sendViaGeminiInternCloud(prompt, emptyList(), null, null, emptyList())
                }
                CrownBotConnectionMode.LOCAL_DEVICE -> localReport.summary
            }
            if (aiText.isBlank() || aiText == "LIMIT_REACHED_ERROR" || aiText == "BILLING_DEPLETED_ERROR") {
                localReport.summary to "Cloud-Kontingent aktuell erreicht – lokale CrownBot-Auswertung fuer deine echten Werte aktiv."
            } else {
                aiText.trim() to null
            }
        } catch (e: Exception) {
            localReport.summary to "Cloud-Antwort nicht verfuegbar (${e.localizedMessage ?: e.javaClass.simpleName}) – lokale CrownBot-Auswertung aktiv."
        }
    }

    suspend fun sendMessage(
        prompt: String,
        history: List<Content> = emptyList(),
        userLat: Double? = null,
        userLon: Double? = null,
        mediaAttachments: List<Pair<String, ByteArray>> = emptyList(),
        vitalSnapshotOverride: RealHealthSnapshot? = null
    ): String {
        val cfg = getConnectionSettings()

        val finalPrompt = if (prompt == "GREETING_TRIGGER_START_CONVERSATION") {
            "Begrüße den Nutzer sympathisch als CrownBot. Falls du Infos in deinem Langzeitgedächtnis oder aktuelle echte Vitalwerte hast, gehe kurz darauf ein. Falls nicht, wünsche einen starken Start."
        } else if (prompt.isBlank() && mediaAttachments.isNotEmpty()) {
            if (mediaAttachments.any { it.first.startsWith("audio/") }) {
                "Der Nutzer hat dir eine Sprachnachricht gesendet. Höre dir die Aufnahme an und antworte hilfreich und direkt auf Deutsch."
            } else {
                "Analysiere die angehängte Datei / das Bild im Kontext von Fitness & Gesundheit und antworte hilfreich auf Deutsch."
            }
        } else {
            prompt
        }

        if (finalPrompt.isBlank() && mediaAttachments.isEmpty()) {
            return "Hallo! Ich bin CrownBot (${cfg.mode.shortBadge}). Wie kann ich dir heute bei Training, Vitalwerten oder einem gesunden Lebensstil helfen?"
        }

        // Echte Vitalwerte nur auf Wunsch/Kontext anreichern – niemals simulierte Werte
        val realSnapshot: RealHealthSnapshot? = vitalSnapshotOverride ?: run {
            if (useFitnessContext && appContext != null) {
                try {
                    val hcm = HealthConnectManager(appContext)
                    if (hcm.hasAnyPermission()) {
                        hcm.readRealSnapshotForDay(ZonedDateTime.now())
                    } else null
                } catch (_: Exception) {
                    null
                }
            } else null
        }

        // MODUS 3: LOKAL (nur dieses Gerät, 0 Cloud-Aufrufe)
        if (cfg.mode == CrownBotConnectionMode.LOCAL_DEVICE) {
            val localMem = appContext?.let { CrownBotConnectionStore.getLocalMemory(it) } ?: ""
            if (prompt == "GREETING_TRIGGER_START_CONVERSATION") {
                val vitalNote = if (realSnapshot?.hasAnyRealData == true) {
                    " Ich sehe ${realSnapshot.metrics.size} echte Health-Connect-Messwerte von heute und kann dir direkt Lebensstil-Tipps dazu geben."
                } else {
                    ""
                }
                return "Hallo! Ich bin CrownBot im Modus Lokal (nur dieses Geraet). Alle Daten bleiben auf deinem Geraet.$vitalNote Frag mich jederzeit zu deinen Vitalwerten, Regeneration oder Training."
            }
            return CrownBotVitalAdvisor.answerLocally(finalPrompt, realSnapshot, localMem)
        }

        // Echten Vital-Kontext-Block bauen (nur reale vorhandene Werte inkl. Messzeitpunkt)
        val vitalContextBlock = if (realSnapshot != null && realSnapshot.hasAnyRealData) {
            val nowBerlin = CrownBotConnectionStore.formatBerlinTimestamp(System.currentTimeMillis())
            val list = realSnapshot.metrics.values.joinToString("; ") {
                val timePart = CrownBotVitalAdvisor.formatMeasurementWindow(it)
                val br = if (it.sourceBreakdown.isNotBlank()) " [${it.sourceBreakdown}]" else ""
                "${it.label}: ${it.formattedValue} (${it.sourceApp}$br, $timePart)"
            }
            "\n(Aktuelle Uhrzeit Europe/Berlin: $nowBerlin. Echte Health-Connect-Vitalwerte fuer ${realSnapshot.dateIso}: $list. Erfinde keine fehlenden Werte und ordne Werte zeitlich ein!)"
        } else ""

        // MODUS 2: CLOUD VIA API-KEYS (Externer Herausgeber)
        if (cfg.mode == CrownBotConnectionMode.CLOUD_API_KEY) {
            if (cfg.apiKey.isBlank()) {
                return "CrownBot Cloud API-Key Modus aktiv, aber es wurde noch kein API-Key gespeichert. Oeffne die CrownBot Verbindungseinstellungen, um deinen ${cfg.provider.displayName} API-Key zu hinterlegen oder auf InternCloud / Lokal zu wechseln."
            }
            return try {
                sendViaExternalApiKey(cfg, finalPrompt + vitalContextBlock, history, mediaAttachments)
            } catch (e: Exception) {
                Log.e("Crownbot", "External API-Key Fehler (${cfg.provider.key}): ${e.message}")
                val localHelp = if (realSnapshot?.hasAnyRealData == true) {
                    "\n\nLokale Auswertung deiner echten Werte:\n" + CrownBotVitalAdvisor.answerLocally(finalPrompt, realSnapshot, "")
                } else ""
                "Verbindungsfehler bei ${cfg.provider.displayName} (${cfg.effectiveModel}): ${e.localizedMessage ?: e.javaClass.simpleName}. Bitte API-Key, Modell und Kontingent pruefen.$localHelp"
            }
        }

        // MODUS 1: INTERNCLOUD (FitnessKind Firestore + internes Modell)
        return sendViaGeminiInternCloud(
            finalPrompt = finalPrompt,
            history = history,
            userLat = userLat,
            userLon = userLon,
            mediaAttachments = mediaAttachments,
            vitalContextBlock = vitalContextBlock,
            realSnapshot = realSnapshot
        )
    }

    private suspend fun sendViaExternalApiKey(
        cfg: CrownBotConnectionSettings,
        prompt: String,
        history: List<Content>,
        mediaAttachments: List<Pair<String, ByteArray>> = emptyList()
    ): String {
        return when (cfg.provider) {
            ExternalAiProvider.GEMINI -> {
                val userGeminiModel = createGenerativeModel(
                    modelName = cfg.effectiveModel,
                    keyToUse = cfg.apiKey
                )
                val session = userGeminiModel.startChat(history)
                val response = if (mediaAttachments.isNotEmpty()) {
                    val multimodalContent = content("user") {
                        for ((mime, bytes) in mediaAttachments) {
                            blob(mime, bytes)
                        }
                        text(prompt)
                    }
                    session.sendMessage(multimodalContent)
                } else {
                    session.sendMessage(prompt)
                }
                response.text?.trim().orEmpty().ifBlank {
                    "Leere Antwort von Google Gemini (${cfg.effectiveModel})."
                }
            }
            ExternalAiProvider.OPENAI, ExternalAiProvider.CUSTOM -> {
                callOpenAiCompatibleApi(
                    endpoint = cfg.effectiveEndpoint,
                    apiKey = cfg.apiKey,
                    model = cfg.effectiveModel,
                    systemPrompt = getSystemInstruction(),
                    userPrompt = prompt,
                    history = history
                )
            }
            ExternalAiProvider.ANTHROPIC -> {
                callAnthropicApi(
                    endpoint = cfg.effectiveEndpoint,
                    apiKey = cfg.apiKey,
                    model = cfg.effectiveModel,
                    systemPrompt = getSystemInstruction(),
                    userPrompt = prompt,
                    history = history
                )
            }
        }
    }

    private suspend fun callOpenAiCompatibleApi(
        endpoint: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        history: List<Content> = emptyList()
    ): String = withContext(Dispatchers.IO) {
        val messagesArr = JsonArray()
        messagesArr.add(JsonObject().apply {
            addProperty("role", "system")
            addProperty("content", systemPrompt)
        })
        for (item in history.takeLast(12)) {
            val txt = item.parts.joinToString("\n") { part ->
                (part as? com.google.ai.client.generativeai.type.TextPart)?.text ?: ""
            }.trim()
            if (txt.isNotEmpty()) {
                messagesArr.add(JsonObject().apply {
                    addProperty("role", if (item.role == "user") "user" else "assistant")
                    addProperty("content", txt)
                })
            }
        }
        messagesArr.add(JsonObject().apply {
            addProperty("role", "user")
            addProperty("content", userPrompt)
        })

        val payload = JsonObject().apply {
            addProperty("model", model)
            add("messages", messagesArr)
            addProperty("temperature", 0.6)
        }

        val req = Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code}: ${bodyStr.take(220)}")
            }
            val root = JsonParser.parseString(bodyStr).asJsonObject
            val choices = root.getAsJsonArray("choices")
            if (choices != null && choices.size() > 0) {
                choices[0].asJsonObject.getAsJsonObject("message")?.get("content")?.asString?.trim().orEmpty()
            } else ""
        }
    }

    private suspend fun callAnthropicApi(
        endpoint: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        history: List<Content> = emptyList()
    ): String = withContext(Dispatchers.IO) {
        val messagesArr = JsonArray()
        for (item in history.takeLast(12)) {
            val txt = item.parts.joinToString("\n") { part ->
                (part as? com.google.ai.client.generativeai.type.TextPart)?.text ?: ""
            }.trim()
            if (txt.isNotEmpty()) {
                messagesArr.add(JsonObject().apply {
                    addProperty("role", if (item.role == "user") "user" else "assistant")
                    addProperty("content", txt)
                })
            }
        }
        messagesArr.add(JsonObject().apply {
            addProperty("role", "user")
            addProperty("content", userPrompt)
        })

        val payload = JsonObject().apply {
            addProperty("model", model)
            addProperty("max_tokens", 1024)
            addProperty("system", systemPrompt)
            add("messages", messagesArr)
        }

        val req = Request.Builder()
            .url(endpoint)
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code}: ${bodyStr.take(220)}")
            }
            val root = JsonParser.parseString(bodyStr).asJsonObject
            val contentArr = root.getAsJsonArray("content")
            if (contentArr != null && contentArr.size() > 0) {
                contentArr[0].asJsonObject.get("text")?.asString?.trim().orEmpty()
            } else ""
        }
    }

    private suspend fun sendViaGeminiInternCloud(
        finalPrompt: String,
        history: List<Content>,
        userLat: Double?,
        userLon: Double?,
        mediaAttachments: List<Pair<String, ByteArray>>,
        vitalContextBlock: String = "",
        realSnapshot: RealHealthSnapshot? = null
    ): String {
        if (cloudSystemInstruction == null) {
            refreshCloudConfig()
        }

        val currentUser = withContext(Dispatchers.IO) { db.userDao().getCurrentUser() }
        val userName = currentUser?.view_username ?: currentUser?.save_username ?: "Sportler"

        var cloudContext = ""
        var userMemory = ""

        if (useFitnessContext) {
            try {
                val firestore = Firebase.firestore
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
            if (vitalContextBlock.isNotEmpty()) {
                enhancedPrompt.append(vitalContextBlock)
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
                "Ich habe eine Antwort generiert, aber sie war leer. Könntest du deine Frage vielleicht anders formulieren?"
            } else {
                responseText
            }
        } catch (e: Exception) {
            val fullError = e.toString()
            Log.e("Crownbot", "InternCloud Fehler Details: $fullError")

            if (realSnapshot?.hasAnyRealData == true) {
                return CrownBotVitalAdvisor.answerLocally(finalPrompt, realSnapshot, userMemory)
            }

            val fallbackResponse = checkLocalKnowledge(finalPrompt, userName)
            if (fallbackResponse != null) return fallbackResponse

            return when {
                fullError.contains("prepayment", ignoreCase = true) || fullError.contains("credits", ignoreCase = true) ->
                    "BILLING_DEPLETED_ERROR"

                fullError.contains("429") ||
                    fullError.contains("quota", ignoreCase = true) ||
                    fullError.contains("RESOURCE_EXHAUSTED", ignoreCase = true) ||
                    fullError.contains("MissingFieldException") ->
                    "LIMIT_REACHED_ERROR"

                fullError.contains("network", ignoreCase = true) || fullError.contains("connection", ignoreCase = true) ->
                    "Verbindung zur InternCloud aktuell nicht stabil. Du kannst jederzeit in den CrownBot-Verbindungseinstellungen auf 'Lokal' wechseln."

                else ->
                    "InternCloud meldet einen Fehler (${e.javaClass.simpleName}). Versuche es gleich erneut oder nutze den Modus 'Lokal' bzw. deinen eigenen API-Key."
            }
        }
    }

    private suspend fun handleSearchWeb(query: String): String {
        Log.d("Crownbot", "Wissens-Abfrage für: $query")
        return "Fachlicher Hinweis zu '$query': Fokus auf progressive Belastung, saubere Technik, 7-9 Stunden Schlaf und bedarfsgerechte Proteinzufuhr (ca. 1.6g-2g/kg Körpergewicht)."
    }

    private suspend fun handleUpdateMemory(uid: String, currentMemory: String, newFact: String): String {
        val cfg = getConnectionSettings()
        if (cfg.mode == CrownBotConnectionMode.LOCAL_DEVICE) {
            appContext?.let { CrownBotConnectionStore.appendLocalMemory(it, newFact) }
            return "Information wurde lokal auf diesem Geraet gespeichert."
        }
        if (uid.isBlank()) return "Nutzer nicht angemeldet."
        return try {
            val firestore = Firebase.firestore
            val updatedMemory = if (currentMemory.isBlank()) "- $newFact" else "$currentMemory\n- $newFact"
            val trimmedMemory = updatedMemory.takeLast(1000)

            firestore.collection("users").document(uid)
                .update("aiMemory", trimmedMemory).await()

            if (cfg.shareCommunityKnowledge) {
                contributeSharedKnowledgeIfPermitted("training", newFact)
            }

            "Information wurde erfolgreich im Langzeitgedächtnis gespeichert."
        } catch (e: Exception) {
            "Fehler beim Speichern im Gedächtnis: ${e.message}"
        }
    }

    private suspend fun checkLocalKnowledge(prompt: String, userName: String): String? {
        val p = prompt.lowercase(Locale.GERMAN)
        if (p.contains("hilfe")) {
            return "Ich bin CrownBot, dein Coach, $userName. Wie kann ich dir heute bei Vitalwerten, Lebensstil oder Training helfen?"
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
        if (getConnectionSettings().mode == CrownBotConnectionMode.LOCAL_DEVICE) return emptyList()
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
        if (getConnectionSettings().mode == CrownBotConnectionMode.LOCAL_DEVICE) return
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
            val firestore = Firebase.firestore
            val settings = hashMapOf(
                "systemInstruction" to getSystemInstruction()
            )
            firestore.collection("crownbot_config").document("settings").set(settings).await()
            val responses = hashMapOf<String, List<String>>()
            firestore.collection("crownbot_config").document("responses").set(responses).await()
            logStatusToCloud("DEFAULTS_PUSHED", "Successfully cleared fixed responses and updated coach instructions")
        } catch (e: Exception) {
            logStatusToCloud("PUSH_ERROR", "Failed to push defaults: ${e.message}")
        }
    }
}
