package com.example.fitnesskindv6

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.example.fitnesskindv6.ai.CrownbotClient
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.google.ai.client.generativeai.type.Content
import com.google.ai.client.generativeai.type.content
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.tasks.await

import com.example.fitnesskindv6.ai.*

class TrainingPlanAssistantActivity : AppCompatActivity() {

    private var brain: LocalBrain? = null
    private var brainGoal: Goal? = null
    private var useLocalBrain = false   // Cloud-Modus standardmäßig aktiv

    private lateinit var btnBack: ImageButton
    private lateinit var tvHeaderTitle: TextView
    private lateinit var rvChat: RecyclerView
    private lateinit var optionsContainer: RecyclerView
    private lateinit var optionsDimmer: View
    private lateinit var btnToggleOptions: FloatingActionButton
    private lateinit var btnTaskbarBack: MaterialButton
    private lateinit var btnTaskbarFinish: MaterialButton
    private lateinit var btnTaskbarSave: MaterialButton
    private lateinit var btnClearChat: ImageButton
    private lateinit var assistantGreetingBox: View
    private lateinit var tvAssistantGreeting: TextView

    // Text Input (Crownbot Style)
    private lateinit var inputCard: View
    private lateinit var etAssistantInput: EditText
    private lateinit var btnSendInput: ImageButton

    private var isOptionsVisible = false
    private var lastSnappedPosition = -1
    private val snapHelper = LinearSnapHelper()

    private val messages = mutableListOf<ChatMessage>()
    private lateinit var chatAdapter: ChatAdapter

    private var currentOnBack: (() -> Unit)? = null

    // ---------------------------------------------------------------------
    // 3-in-1 KI System: BitMe, Training & Crownbot
    // ---------------------------------------------------------------------

    data class AssistantContext(
        val history: List<WorkoutLogEntity>,
        val checkIns: List<CheckInEntity>,
        val currentPlan: TrainingPlanEntity?,
        val selectedExercises: List<String>,
        val userLevel: String,
        val location: String = "",
        val socialContext: String = ""
    )

    data class AgentReport(
        val agentName: String,
        val message: String,
        val urgency: Int // 0: Info, 1: Vorschlag, 2: Warnung
    )

    inner class BitMeAgent {
        fun analyze(ctx: AssistantContext): AgentReport {
            val lastWorkouts = ctx.history.takeLast(3)
            val consistency = if (lastWorkouts.size < 3) "neu" else "regelmäßig"
            
            // Logik: Erkennt BitMe Motivationslöcher?
            val isLazy = lastWorkouts.isNotEmpty() && 
                         (System.currentTimeMillis() - lastWorkouts.last().date > 7 * 24 * 60 * 60 * 1000)

            val socialInfo = if (ctx.socialContext.isNotEmpty()) "\n\nÜbrigens: ${ctx.socialContext} Geteiltes Leid ist halbes Leid!" else ""

            return when {
                isLazy -> AgentReport("BitMe", "Ich sehe, dein letztes Training ist schon über eine Woche her. Lass uns heute locker einsteigen, damit du wieder in den Flow kommst.$socialInfo", 2)
                ctx.socialContext.isNotEmpty() -> AgentReport("BitMe", "Gute Neuigkeiten! ${ctx.socialContext} Das motiviert doch extra, oder?", 1)
                consistency == "neu" -> AgentReport("BitMe", "Willkommen an Bord! Ich bin BitMe und achte darauf, dass du am Ball bleibst.", 0)
                else -> AgentReport("BitMe", "Du bist super konsequent! Lass uns heute eine Schippe drauflegen.$socialInfo", 0)
            }
        }
    }

    inner class TrainingAgent {
        fun analyze(ctx: AssistantContext): AgentReport? {
            // Logik: Wissenschaftlicher Check
            if (ctx.selectedExercises.size > 8 && ctx.userLevel == "Anfänger") {
                return AgentReport("Training", "Wissenschaftlicher Einwand: 8+ Übungen sind für Anfänger oft zu viel. Fokus auf 5-6 Grundübungen bringt meist bessere Erfolge.", 1)
            }
            
            if (ctx.location.contains("Home") && ctx.selectedExercises.any { it.contains("Matrix") || it.contains("Gerät") }) {
                val studioEx = ctx.selectedExercises.filter { it.contains("Matrix") || it.contains("Gerät") }
                val alternatives = studioEx.mapNotNull { ex ->
                    when {
                        ex.contains("Brustpresse") -> "Liegestütze"
                        ex.contains("Latzug") -> "Klimmzüge (an Türreck) oder Rudern mit Wasserflaschen"
                        ex.contains("Beinpresse") -> "Ausfallschritte oder Kniebeugen"
                        else -> null
                    }
                }.distinct()
                
                val altText = if (alternatives.isNotEmpty()) 
                    "\nAlternative Vorschläge für zuhause: ${alternatives.joinToString(", ")}." 
                    else ""
                
                return AgentReport("Training", "Wichtiger Hinweis: Du hast Studio-Geräte gewählt, trainierst aber zuhause. Hast du diese Geräte wirklich dort?$altText", 2)
            }

            if (ctx.selectedExercises.any { it.contains("Bankdrücken") } && 
                !ctx.selectedExercises.any { it.contains("Rücken") || it.contains("Latzug") || it.contains("Rudern") }) {
                return AgentReport("Training", "Biomechanik-Check: Dein Plan ist sehr brustlastig. Ich empfehle dringend 'Matrix G3 Latzug' oder 'Rudern' als Gegenspieler hinzuzufügen.", 1)
            }
            return null
        }
    }

    inner class Crownbot(val bitMe: BitMeAgent, val training: TrainingAgent) {
        private var client: CrownbotClient? = null
        private val chatHistory = mutableListOf<Content>()
        var forceLocalMode = false // Für Tests ohne API-Verbrauch

        fun initClient(apiKey: String, db: AppDatabase, listener: CrownbotClient.WorkspaceListener) {
            client = CrownbotClient(apiKey, db).apply {
                setWorkspaceListener(listener)
            }
        }

        fun updateModel(modelName: String) {
            client?.updateModel(modelName)
        }

        suspend fun handleUserInput(input: String) {
            val ctx = collectCurrentContext()
            val bitMeReport = bitMe.analyze(ctx)
            val trainingReport = training.analyze(ctx)

            val currentUser = withContext(Dispatchers.IO) { db.userDao().getCurrentUser() }
            val uid = currentUser?.uid ?: ""

            // 1. Save User Message to Cloud
            if (uid.isNotEmpty()) {
                client?.saveChatMessage(uid, "user", input)
            }

            addMessage(ChatMessage(input, true)) // User Nachricht anzeigen

            val systemContext = """
                Aktueller Plan-Status:
                Name: $planName
                Ort: $selectedLocation
                Muskeln: ${selectedMuscles.joinToString()}
                Übungen (${selectedExercises.size}): ${selectedExercises.joinToString { "$it (${exerciseStatsMap[it] ?: "Stats fehlen!"})" }}
                Metriken: Pause=${restSeconds}s, Warmup=${warmupMinutes}m, Cooldown=${cooldownMinutes}m
                
                Feedback Agents:
                BitMe: '${bitMeReport.message}'
                Training: '${trainingReport?.message ?: "OK"}'
                
                ANWEISUNG: Wenn Stats (Sätze/Reps) für Übungen fehlen, frage den Nutzer gezielt danach!
            """.trimIndent()

            val rawResponse = if (forceLocalMode) {
                "OFFLINE_FALLBACK"
            } else {
                client?.sendMessage(
                    prompt = input + "\n\n(System-Info: $systemContext)",
                    history = chatHistory
                ) ?: "OFFLINE_FALLBACK"
            }

            val response = when (rawResponse) {
                "LIMIT_REACHED_ERROR", "BILLING_DEPLETED_ERROR", "OFFLINE_FALLBACK" -> {
                    val patch = brain?.respond(input, PlanDraft())?.patch
                    patch?.let { applyPatchToActivity(it) }
                    
                    val localBrain = StringBuilder()
                    localBrain.append("☁️ **Lokaler Modus:** Meine Cloud-Verbindung hat gerade Pause.\n\n")
                    localBrain.append("${formatAgentMessage(bitMeReport)}\n\n")
                    trainingReport?.let { localBrain.append("${formatAgentMessage(it)}\n\n") }
                    localBrain.append("Ich habe deine Eingabe lokal verarbeitet. Was möchtest du als nächstes tun?")
                    localBrain.toString()
                }
                else -> rawResponse
            }
            
            // 2. Save Model Response to Cloud
            if (uid.isNotEmpty() && rawResponse != "LIMIT_REACHED_ERROR" && rawResponse != "OFFLINE_FALLBACK") {
                client?.saveChatMessage(uid, "model", response)
            }

            if (rawResponse != "LIMIT_REACHED_ERROR") {
                chatHistory.add(content("user") { text(input) })
                chatHistory.add(content("model") { text(response) })
            }

            withContext(Dispatchers.Main) {
                askAi(response, categoryOptions())
            }
        }

        fun loadCloudHistory(uid: String) {
            lifecycleScope.launch {
                val history = client?.loadChatHistory(uid) ?: emptyList()
                if (history.isNotEmpty()) {
                    chatHistory.clear()
                    chatHistory.addAll(history)
                    // Optional: Show a message that history was loaded
                    addMessage(ChatMessage("☁️ *Cloud-Gedächtnis synchronisiert*", false))
                }
            }
        }

        suspend fun checkProactiveInterrupt(answers: Map<String, String>): AgentReport? {
            val ctx = collectCurrentContext(answers)
            val tReport = training.analyze(ctx)
            if (tReport != null && tReport.urgency >= 1) return tReport
            
            val bReport = bitMe.analyze(ctx)
            if (bReport.urgency >= 2) return bReport
            
            return null
        }

        fun formatAgentMessage(report: AgentReport): String {
            val prefix = when(report.agentName) {
                "BitMe" -> "🤖 **BitMe flüstert:** "
                "Training" -> "🔬 **Training analysiert:** "
                else -> "👑 **Crownbot:** "
            }
            return "$prefix${report.message}"
        }
    }

    private val bitMe = BitMeAgent()
    private val trainingAgent = TrainingAgent()
    private val crownbot = Crownbot(bitMe, trainingAgent)

    private var cachedSocialContext: String? = null
    private var lastSocialFetchTime: Long = 0

    private suspend fun collectCurrentContext(currentAnswers: Map<String, String> = emptyMap()): AssistantContext {
        val history = withContext(Dispatchers.IO) { db.workoutLogDao().getAllLogs() }
        val checkIns = withContext(Dispatchers.IO) { db.checkInDao().getAllCheckIns() }
        
        // Echtzeit-Sozialkontext via Firestore abrufen mit Caching (5 Min)
        val now = System.currentTimeMillis()
        if (cachedSocialContext != null && (now - lastSocialFetchTime) < 5 * 60 * 1000) {
            return AssistantContext(
                history = history,
                checkIns = checkIns,
                currentPlan = null,
                selectedExercises = selectedExercises,
                userLevel = currentAnswers["level"] ?: selectedCategory,
                location = currentAnswers["location"] ?: selectedLocation,
                socialContext = cachedSocialContext!!
            )
        }

        var socialContext = ""
        try {
            val firestore = com.google.firebase.Firebase.firestore
            val localDb = AppDatabase.getDatabase(this)
            val myUid = localDb.userDao().getCurrentUser()?.uid

            if (myUid != null) {
                // 1. Studio-Auslastung (Favorit)
                val favStudio = localDb.studioDao().getFavoriteStudio()
                val occupancyText = if (favStudio != null) {
                    val timeSeed = System.currentTimeMillis() / (10 * 60 * 1000)
                    val occupancy = (favStudio.name.hashCode() + timeSeed.toInt()).let { if (it < 0) -it else it } % 60
                    val status = when {
                        occupancy <= 15 -> "sehr leer"
                        occupancy <= 30 -> "angenehm"
                        occupancy <= 50 -> "gut gefüllt"
                        else -> "ziemlich voll"
                    }
                    "Im '${favStudio.name}' ist es gerade $status."
                } else ""

                // 2. Freunde im Gym (Simulation via Firestore check-in Feld oder Status)
                val friendsSnap = firestore.collection("friendships")
                    .whereArrayContains("uids", myUid)
                    .whereEqualTo("status", "accepted")
                    .get().await()

                val friendUids = friendsSnap.documents.mapNotNull { doc ->
                    val uids = doc.get("uids") as? List<String>
                    uids?.firstOrNull { it != myUid }
                }

                val activeFriends = mutableListOf<String>()
                if (friendUids.isNotEmpty()) {
                    for (chunk in friendUids.chunked(10)) {
                        val profiles = firestore.collection("users")
                            .whereIn("uid", chunk)
                            .get().await().toObjects(UserProfile::class.java)
                        
                        // Kriterium für "im Gym": checkInQrCode ist gesetzt ODER lastCheckIn < 2 Stunden her
                        profiles.forEach { profile ->
                            val lastCheckIn = profile.lastCheckIn
                            if (lastCheckIn > 0 && (now - lastCheckIn) < 2 * 60 * 60 * 1000) {
                                activeFriends.add(profile.view_username)
                            }
                        }
                    }
                }

                val friendsText = if (activeFriends.isNotEmpty()) {
                    "${activeFriends.joinToString(" und ")} ${if (activeFriends.size == 1) "ist" else "sind"} gerade aktiv!"
                } else ""

                socialContext = listOf(occupancyText, friendsText).filter { it.isNotEmpty() }.joinToString(" ")
                cachedSocialContext = socialContext
                lastSocialFetchTime = now
            }
        } catch (e: Exception) {
            socialContext = cachedSocialContext ?: "Konnte soziale Daten nicht laden."
        }

        return AssistantContext(
            history = history,
            checkIns = checkIns,
            currentPlan = null,
            selectedExercises = selectedExercises,
            userLevel = currentAnswers["level"] ?: selectedCategory,
            location = currentAnswers["location"] ?: selectedLocation,
            socialContext = socialContext
        )
    }

    // ---------------------------------------------------------------------
    // Datenmodelle für den Gesprächsablauf (BitMe Style)
    // ---------------------------------------------------------------------
    private enum class Category(val label: String, val title: String) {
        TYPE("🎯 1 Training Art", "Art"),
        MUSCLES("💪 2 Muskelgruppen", "Fokus"),
        LOCATION("📍 3 Trainingsort", "Ort"),
        EXERCISES("🏋️ 4 Übungen & Details", "Übungen"),
        METADATA("📝 5 Plan-Details", "Plan-Info")
    }

    private class Option(
        val label: String,
        val echoAsUserMessage: Boolean = true,
        val onSelect: () -> Unit
    )

    private class Step(
        val key: String,
        val question: (Map<String, String>) -> String,
        val options: (Map<String, String>) -> List<String>?
    )

    private class Flow(
        val steps: List<Step>,
        val tag: Category? = null,
        val onDone: (Map<String, String>) -> Unit
    )

    private fun fixedStep(key: String, question: String, options: List<String>) =
        Step(key, { _ -> question }, { _ -> options })

    private fun step(
        key: String,
        question: (Map<String, String>) -> String,
        options: (Map<String, String>) -> List<String>?
    ) = Step(key, question, options)

    private fun runFlow(flow: Flow, index: Int, answers: Map<String, String>, onExit: () -> Unit) {
        var i = index
        while (i < flow.steps.size && flow.steps[i].options(answers) == null) i++

        if (i >= flow.steps.size) {
            flow.onDone(answers)
            return
        }

        val stepIndex = i
        val step = flow.steps[stepIndex]
        val choices = step.options(answers).orEmpty()

        val cat = flow.tag
        val prevAnswers = if (cat != null) answersByCategory[cat] else null
        val currentVal = prevAnswers?.get(step.key)

        // Proaktive Tipps & Reaktionen (BitMe Style)
        val baseIntro = if (currentVal != null) {
            "Bisher hast du '$currentVal' gewählt. Möchtest du dabei bleiben?"
        } else {
            when (step.key) {
                "location" -> "Ein wichtiger Punkt ist der Trainingsort – wo möchtest du heute Gas geben?"
                "level" -> "Dein Level hilft mir, die Intensität richtig einzuschätzen."
                "rest" -> "Erholung ist wichtig! Kürzere Pausen steigern die Intensität."
                else -> ""
            }
        }

        lifecycleScope.launch {
            val interrupt = crownbot.checkProactiveInterrupt(answers)
            val finalIntro = if (interrupt != null) {
                "${crownbot.formatAgentMessage(interrupt)}\n\n$baseIntro"
            } else {
                baseIntro
            }

            withContext(Dispatchers.Main) {
                val options = choices.map { choice ->
                    Option(choice) {
                        runFlow(flow, stepIndex + 1, answers + (step.key to choice), onExit)
                    }
                } + backOption {
                    val prev = (stepIndex - 1 downTo 0).firstOrNull { j -> flow.steps[j].key in answers }
                    if (prev == null) {
                        onExit()
                    } else {
                        val dropped = flow.steps.drop(prev).map { it.key }.toSet()
                        runFlow(flow, prev, answers.filterKeys { it !in dropped }, onExit)
                    }
                }

                val questionText = if (finalIntro.isNotEmpty()) "$finalIntro\n\n${step.question(answers)}" else step.question(answers)
                askAi(questionText, options)
            }
        }
    }

    private val exerciseToConfigMap = mutableMapOf<String, Map<String, Iterable<Int>>>()
    private val answersByCategory = linkedMapOf<Category, Map<String, String>>()

    // Training Plan State
    private lateinit var db: AppDatabase
    private var selectedTrainingType = ""
    private val selectedMuscles = mutableSetOf<String>()
    private val selectedExercises = mutableListOf<String>()
    private val exerciseStatsMap = mutableMapOf<String, String>()
    private var selectedLocation = ""
    private var planName: String = ""
    private var selectedCategory: String = "Anfänger"
    private var warmupMinutes: Int = 5
    private var cooldownMinutes: Int = 5
    private var restSeconds: Int = 45

    private val muscleGroups = listOf(
        "Arme", "Bauch", "Beine", "Brust", "Rücken", "Schultern", "Ganzkörper", "Cardio"
    ).sorted()

    private val trainingTypes = listOf(
        "Freihantel / Frei", "Gerätetraining", "Kabelzug", "Cardio", "Zirkeltraining"
    )

    private val categoryExercises = mapOf(
        "Freihantel / Frei" to listOf("Bankdrücken (Kurzhantel)", "Kniebeugen (Langhantel)", "Kreuzheben", "Curls (Kurzhantel)"),
        "Gerätetraining" to listOf("Matrix G3 Brustpresse", "Matrix G3 Latzug", "Matrix G3 Beinstrecker", "Matrix G3 Beinpresse"),
        "Kabelzug" to listOf("Kabel-Crossover", "Trizepsdrücken am Kabel"),
        "Cardio" to listOf("Laufband", "Ergometer", "Crosstrainer"),
        "Zirkeltraining" to listOf("Kettlebell Swing", "Burpees", "Plank")
    )

    private val exerciseToMuscleMap = mapOf(
        "Bankdrücken (Kurzhantel)" to "Brust",
        "Kniebeugen (Langhantel)" to "Beine",
        "Kreuzheben" to "Rücken",
        "Curls (Kurzhantel)" to "Arme",
        "Matrix G3 Brustpresse" to "Brust",
        "Matrix G3 Latzug" to "Rücken",
        "Matrix G3 Beinstrecker" to "Beine",
        "Matrix G3 Beinpresse" to "Beine",
        "Matrix G3 Beinbeuger" to "Beine",
        "Matrix G3 Schulterpresse" to "Schultern",
        "Kabel-Crossover" to "Brust",
        "Trizepsdrücken am Kabel" to "Arme",
        "Laufband" to "Cardio",
        "Ergometer" to "Cardio",
        "Crosstrainer" to "Cardio",
        "Kettlebell Swing" to "Ganzkörper",
        "Burpees" to "Ganzkörper",
        "Plank" to "Bauch"
    )

    private val typeToCategoryMap = mapOf(
        "Freihantel / Frei" to "Frei",
        "Gerätetraining" to "Geräte",
        "Kabelzug" to "Kabelturm",
        "Cardio" to "Cardio",
        "Zirkeltraining" to "Frei"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_training_plan_assistant)

        db = AppDatabase.getDatabase(this)

        lifecycleScope.launch {
            val logs = withContext(Dispatchers.IO) { db.workoutLogDao().getAllLogs() }
            val muscles = withContext(Dispatchers.IO) { db.muscleDao().getAllMuscles() }

            // Übungen aus der Datenbank: Name -> Muskelgruppe
            val dbExercises = muscles.flatMap { m ->
                m.exercises.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    .map { it to m.name.substringBefore(" (") }
            }.toMap()

            val catalog = ExerciseCatalog(exerciseToMuscleMap, dbExercises)

            val entries = logs.map { log ->
                val exerciseNames = mutableListOf<String>()
                try {
                    if (log.exercisesCompletedJson.startsWith("[")) {
                        val listType = object : TypeToken<List<Map<String, Any>>>() {}.type
                        val list: List<Map<String, Any>> = Gson().fromJson(log.exercisesCompletedJson, listType)
                        list.forEach { map ->
                            val name = map["name"]?.toString() ?: map["exerciseName"]?.toString()
                            if (name != null) exerciseNames.add(name)
                        }
                    } else {
                        log.exercisesCompletedJson.split(";").forEach { part ->
                            val name = part.substringBefore("|").trim()
                            if (name.isNotEmpty()) exerciseNames.add(name)
                        }
                    }
                } catch (e: Exception) {
                    // Silently ignore or log parsing error
                }
                LogEntry(timestamp = log.date, exercises = exerciseNames)
            }

            brain = LocalBrain(catalog, HistoryStats(entries, catalog))
        }

        val geminiKey = getString(R.string.gemini_api_key)
        crownbot.initClient(geminiKey, db, object : CrownbotClient.WorkspaceListener {
            override fun onStateUpdate(category: String, value: String) {
                runOnUiThread {
                    when (category.uppercase()) {
                        "MUSCLES" -> {
                            val list = value.split(",").map { it.trim() }
                            selectedMuscles.clear()
                            selectedMuscles.addAll(list)
                            addMessage(ChatMessage("Muskelgruppen auf '$value' gesetzt.", false))
                        }
                        "EXERCISES" -> {
                            if (value.startsWith("[")) {
                                try {
                                    val listType = object : TypeToken<List<Map<String, Any>>>() {}.type
                                    val exercises: List<Map<String, Any>> = Gson().fromJson(value, listType)
                                    selectedExercises.clear()
                                    exercises.forEach { ex ->
                                        val name = ex["name"]?.toString() ?: "Übung"
                                        if (!selectedExercises.contains(name)) {
                                            selectedExercises.add(name)
                                        }
                                        val sets = (ex["sets"] as? Number)?.toInt() ?: 3
                                        val reps = (ex["reps"] as? Number)?.toInt() ?: 12
                                        val w = (ex["weight"] as? Number)?.toInt() ?: 0
                                        exerciseStatsMap[name] = "$sets x $reps - ${w}kg"
                                    }
                                } catch (e: Exception) {
                                    val names = value.removePrefix("[").removeSuffix("]").split(",")
                                    names.forEach { n ->
                                        val name = n.trim().removeSurrounding("\"")
                                        if (!selectedExercises.contains(name)) selectedExercises.add(name)
                                    }
                                }
                            } else {
                                if (!selectedExercises.contains(value)) selectedExercises.add(value)
                            }
                            addMessage(ChatMessage("Übungsliste aktualisiert.", false))
                        }
                        "LEVEL" -> {
                            selectedCategory = value
                            addMessage(ChatMessage("Schwierigkeit: $value", false))
                        }
                        "LOCATION" -> {
                            selectedLocation = value
                            addMessage(ChatMessage("Trainingsort: $value", false))
                        }
                        "REST_SECONDS" -> {
                            restSeconds = value.toIntOrNull() ?: 60
                            addMessage(ChatMessage("Pause: ${restSeconds}s", false))
                        }
                        "WARMUP_MIN" -> {
                            warmupMinutes = value.toIntOrNull() ?: 5
                            addMessage(ChatMessage("Warmup: ${warmupMinutes}m", false))
                        }
                        "COOLDOWN_MIN" -> {
                            cooldownMinutes = value.toIntOrNull() ?: 5
                            addMessage(ChatMessage("Cooldown: ${cooldownMinutes}m", false))
                        }
                        "PLAN_NAME" -> {
                            planName = value
                            addMessage(ChatMessage("Plan-Name: $value", false))
                        }
                    }
                }
            }

            override fun onStartStep(step: String) {
                runOnUiThread {
                    when (step.uppercase()) {
                        "LOCATION" -> showCategory(Category.LOCATION)
                        "MUSCLES" -> showCategory(Category.MUSCLES)
                        "EXERCISES" -> showCategory(Category.EXERCISES)
                        "METADATA" -> showCategory(Category.METADATA)
                    }
                }
            }

            override fun onCreatePlan(name: String, exercisesJson: String) {
                // Lokales Feedback via Crownbot inner class logik
            }

            override fun onFinishAssistant(action: String) {
                runOnUiThread {
                    if (action.uppercase() == "SAVE") savePlan()
                    else showFinalSummary()
                }
            }

            override fun onSetOptions(options: List<String>) {
                runOnUiThread {
                    showOptions(options.map { label ->
                        Option(label) { lifecycleScope.launch { crownbot.handleUserInput(label) } }
                    } + backOption { showMainMenu() })
                }
            }
        })

        lifecycleScope.launch {
            val user = withContext(Dispatchers.IO) { db.userDao().getCurrentUser() }
            user?.uid?.let { crownbot.loadCloudHistory(it) }
        }

        btnBack = findViewById(R.id.btnBack)
        tvHeaderTitle = findViewById(R.id.tvHeaderTitle)
        rvChat = findViewById(R.id.rvChat)
        optionsContainer = findViewById(R.id.optionsContainer)
        optionsDimmer = findViewById(R.id.optionsDimmer)
        btnToggleOptions = findViewById(R.id.btnToggleOptions)
        btnTaskbarBack = findViewById(R.id.btnTaskbarBack)
        btnTaskbarFinish = findViewById(R.id.btnTaskbarFinish)
        btnTaskbarSave = findViewById(R.id.btnTaskbarSave)
        btnClearChat = findViewById(R.id.btnClearChat)
        assistantGreetingBox = findViewById(R.id.assistantGreetingBox)
        tvAssistantGreeting = findViewById(R.id.tvAssistantGreeting)

        inputCard = findViewById(R.id.inputCard)
        etAssistantInput = findViewById(R.id.etAssistantInput)
        btnSendInput = findViewById(R.id.btnSendInput)

        snapHelper.attachToRecyclerView(optionsContainer)

        chatAdapter = ChatAdapter(messages, { /* Option click handle */ }, { /* Long click */ })
        rvChat.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        rvChat.adapter = chatAdapter

        btnBack.setOnClickListener { finish() }
        btnClearChat.setOnClickListener {
            resetAssistant()
        }
        
        findViewById<View>(R.id.btnToggleOptions).setOnLongClickListener {
            showModelSwitcher()
            true
        }
        optionsDimmer.setOnClickListener { if (isOptionsVisible) toggleOptions(false) }
        
        btnTaskbarBack.setOnClickListener { currentOnBack?.invoke() }
        btnTaskbarFinish.setOnClickListener { showFinalSummary() }
        btnTaskbarSave.setOnClickListener { savePlan() }

        // Crownbot Text Input Integration
        inputCard.isVisible = true
        bindFreeInput()

        updateGreeting()
        initMachineConfigs()
        
        // Initialer Start über die KI
        lifecycleScope.launch {
            if (useLocalBrain) handleLocal("Hallo")
            else crownbot.handleUserInput("GREETING_TRIGGER_START_CONVERSATION")
        }
    }

    private fun updateGreeting() {
        tvAssistantGreeting.text = "Hey! Ich bin dein KI-Trainingscoach. Ich helfe dir, einen Plan zu erstellen, der wirklich zu dir passt. Sag mir einfach, was du heute vorhast, oder lass uns gemeinsam bei Null anfangen! 💪"
    }

    private fun resetAssistant() {
        messages.clear()
        chatAdapter.notifyDataSetChanged()
        selectedTrainingType = ""
        selectedMuscles.clear()
        selectedExercises.clear()
        selectedLocation = ""
        planName = ""
        exerciseStatsMap.clear()
        answersByCategory.clear()
        
        assistantGreetingBox.isVisible = true
        rvChat.isVisible = false
        inputCard.isVisible = true
        
        // Statt dem starren Hauptmenü, lassen wir die KI begrüßen
        lifecycleScope.launch {
            if (useLocalBrain) {
                handleLocal("Hallo! Lass uns einen Plan erstellen.")
            } else {
                crownbot.handleUserInput("GREETING_TRIGGER_START_CONVERSATION")
            }
        }
    }

    private fun initMachineConfigs() {
        // Matrix G3 Specifics
        exerciseToConfigMap["Matrix G3 Brustpresse"] = mapOf("Sitzhöhe" to (1..10), "Startposition" to (1..4))
        exerciseToConfigMap["Matrix G3 Latzug"] = mapOf("Beinstütze" to (1..8))
        exerciseToConfigMap["Matrix G3 Beinpresse"] = mapOf("Sitzposition" to (1..15))
        exerciseToConfigMap["Matrix G3 Beinstrecker"] = mapOf("Rückenlehne" to (1..10), "Schienbeinpolster" to (1..8))
        exerciseToConfigMap["Matrix G3 Beinbeuger"] = mapOf("Rückenlehne" to (1..10), "Winkel" to (1..5))
        exerciseToConfigMap["Matrix G3 Schulterpresse"] = mapOf("Sitzhöhe" to (1..10))

        // Generic / Fallback Configs (using strings where available for consistency)
        val seatStr = getString(R.string.machine_setting_seat_pad)
        val backStr = getString(R.string.machine_setting_back_pad)
        val footStr = getString(R.string.machine_setting_foot_pad)
        val legStr = getString(R.string.machine_setting_leg_pad)
        val chestStr = getString(R.string.machine_setting_chest_pad)

        exerciseToConfigMap["Beinstrecker"] = mapOf(backStr to (1..8), footStr to (1..4))
        exerciseToConfigMap["Latzug"] = mapOf(legStr to (1..4))
        exerciseToConfigMap["Beinbeuger"] = mapOf(footStr to (1..5), backStr to (1..10))
        exerciseToConfigMap["Rückenstrecker"] = mapOf(legStr to (1..8), "Hüftradius" to (1..5))
        exerciseToConfigMap["Butterfly"] = mapOf("Griffe" to (1..6), seatStr to (1..8))
        exerciseToConfigMap["Rudern"] = mapOf(seatStr to (1..7), chestStr to (1..8))
        exerciseToConfigMap["Brustpresse"] = mapOf(seatStr to (1..7))
        exerciseToConfigMap["Bauchmuskelmaschine"] = mapOf(seatStr to (1..7))
        exerciseToConfigMap["Wadenpresse"] = mapOf(seatStr to (1..8))
        exerciseToConfigMap["Trizeps"] = mapOf(seatStr to (1..8))
        exerciseToConfigMap["Bizeps"] = mapOf(seatStr to (1..8))
        exerciseToConfigMap["Schulterpresse"] = mapOf(seatStr to (1..7))
        exerciseToConfigMap["Schulterdrücken"] = mapOf(seatStr to (1..7))
    }

    private fun getMachineConfig(exercise: String): Map<String, Iterable<Int>>? {
        // 1. Exact match
        exerciseToConfigMap[exercise]?.let { return it }

        // 2. Fuzzy match: Check if any key is contained in the exercise name
        // We look for the longest matching key to get the most specific config
        return exerciseToConfigMap.keys
            .filter { exercise.contains(it, ignoreCase = true) }
            .maxByOrNull { it.length }
            ?.let { exerciseToConfigMap[it] }
    }

    // ---------------------------------------------------------------------
    // Hauptmenü & Ablaufsteuerung (BitMe Style)
    // ---------------------------------------------------------------------

    private fun isCategoryFinished(cat: Category): Boolean = when (cat) {
        Category.TYPE -> selectedTrainingType.isNotEmpty()
        Category.MUSCLES -> selectedMuscles.isNotEmpty()
        Category.LOCATION -> selectedLocation.isNotEmpty()
        Category.EXERCISES -> selectedExercises.isNotEmpty()
        Category.METADATA -> planName.isNotEmpty()
    }

    private fun categoryOptions(): List<Option> {
        val allCats = Category.values()
        val (finished, missing) = allCats.partition { isCategoryFinished(it) }

        val options = mutableListOf<Option>()
        missing.forEach { cat ->
            options.add(Option(cat.label) { showCategory(cat) })
        }
        finished.forEach { cat ->
            options.add(Option("${cat.label} ✅") { showCategory(cat) })
        }
        return options
    }

    private fun showMainMenu() {
        val missingMandatory = Category.values().filter { !isCategoryFinished(it) }
        val options = mutableListOf<Option>()
        options.addAll(categoryOptions())
        options.add(Option("❓ Wie funktioniert das?") { showHowItWorks() })

        if (messages.isEmpty()) {
            assistantGreetingBox.isVisible = true
            rvChat.isVisible = false
            showOptions(options)
        } else {
            val prompt = when {
                missingMandatory.isNotEmpty() -> {
                    val count = missingMandatory.size
                    "Wir haben noch $count ${if (count == 1) "Bereich" else "Bereiche"} offen. Was möchtest du als nächstes angehen?"
                }
                else -> "Dein Plan sieht super aus! Möchtest du noch Details verfeinern oder den Plan speichern?"
            }
            askAi(prompt, options)
        }
    }

    private fun showHowItWorks() {
        askAi(
            "Als dein BitMe Trainings-Assistent helfe ich dir, ein Workout nach deinen Wünschen zu erstellen. " +
            "Wir wählen Muskelgruppen, den Ort und die passenden Übungen aus. " +
            "Ich gebe dir Tipps zu Geräten (wie den Matrix G3) und wir legen Sätze sowie Wiederholungen fest. " +
            "Am Ende speichern wir alles in deinem Profil. Los geht's!",
            categoryOptions()
        )
    }

    private fun showConfirmation() {
        val nextMissing = Category.values().firstOrNull { !isCategoryFinished(it) }
        val text = when {
            nextMissing != null -> {
                val suggestion = when(nextMissing) {
                    Category.LOCATION -> " Ein guter Trainingsort ist die halbe Miete – wo trainieren wir?"
                    Category.EXERCISES -> " Jetzt wählen wir die Übungen, die dich zum Schwitzen bringen!"
                    Category.METADATA -> " Fast fertig! Gib deinem Kind einen Namen... äh, deinem Plan meine ich."
                    else -> ""
                }
                "Alles klar, gemerkt! Sollen wir direkt mit ${nextMissing.title} weitermachen?$suggestion"
            }
            else -> "Hervorragend! Dein Plan ist bereit. Schau dir gerne die Zusammenfassung an, bevor wir ihn final speichern."
        }
        askAi(text, categoryOptions())
    }

    private fun doneCategory(cat: Category, answers: Map<String, String>, followUp: () -> Unit = { showConfirmation() }) {
        answersByCategory[cat] = answers
        followUp()
    }

    private fun showCategory(cat: Category) {
        when (cat) {
            Category.TYPE -> showTrainingTypeSelection()
            Category.MUSCLES -> {
                if (selectedTrainingType.isEmpty()) {
                    addMessage(ChatMessage("Bitte wähle zuerst eine Trainingsart aus.", false))
                    showTrainingTypeSelection()
                } else {
                    startMuscleFlow()
                }
            }
            Category.LOCATION -> proceedToLocation()
            Category.EXERCISES -> {
                if (selectedLocation.isEmpty()) {
                    addMessage(ChatMessage("Bitte wähle zuerst einen Trainingsort aus.", false))
                    proceedToLocation()
                } else {
                    suggestExercises()
                }
            }
            Category.METADATA -> startMetadataFlow()
        }
    }

    private fun showTrainingTypeSelection() {
        val options = trainingTypes.map { type ->
            Option(type) {
                selectedTrainingType = type
                doneCategory(Category.TYPE, mapOf("art" to type))
            }
        } + backOption { showMainMenu() }
        
        askAi("Welche Art von Training schwebt dir heute vor?", options)
    }

    private fun startMuscleFlow() {
        val options = muscleGroups.map { muscle ->
            val isSelected = selectedMuscles.contains(muscle)
            val label = if (isSelected) "$muscle ✅" else muscle
            Option(label, echoAsUserMessage = false) {
                if (isSelected) {
                    selectedMuscles.remove(muscle)
                } else {
                    selectedMuscles.add(muscle)
                    if (muscle == "Rücken") {
                        addMessage(ChatMessage("Ein starker Rücken ist die Basis für eine gute Haltung! 💪", false))
                    }
                }
                startMuscleFlow()
            }
        } + Option("Auswahl bestätigen ➔", echoAsUserMessage = false) {
            if (selectedMuscles.isEmpty()) {
                addMessage(ChatMessage("Bitte wähle zuerst mindestens eine Muskelgruppe aus.", false))
                startMuscleFlow()
            } else {
                askMuscleConfirmation()
            }
        } + backOption { showMainMenu() }

        val count = selectedMuscles.size
        val prompt = if (count > 0) {
            "Aktuell gewählt ($count): ${selectedMuscles.joinToString(", ")}. Möchtest du noch weitere Muskelgruppen hinzufügen oder sind wir fertig?"
        } else {
            "Welche Muskelgruppen sollen wir heute ins Visier nehmen?"
        }
        askAi(prompt, options)
    }

    private fun askMuscleConfirmation() {
        askAi("Sind das alle Muskelgruppen, die du trainieren möchtest?", listOf(
            Option("Ja, das sind alle! ✅") {
                doneCategory(Category.MUSCLES, mapOf("fokus" to selectedMuscles.joinToString(", ")))
            },
            Option("Nein, noch mehr hinzufügen ➕") {
                startMuscleFlow()
            },
            backOption { startMuscleFlow() }
        ))
    }

    private fun proceedToLocation() {
        lifecycleScope.launch {
            val studios = db.studioDao().getAllStudios()
            
            val flow = Flow(
                listOf(
                    step("location", { "Wo möchtest du trainieren?" }, { _ ->
                        mutableListOf("Im Studio (Gym)", "Zuhause (Home)", "Draußen (Outdoor)")
                    })
                ),
                tag = Category.LOCATION
            ) { answers ->
                val loc = answers["location"] ?: ""
                if (loc == "Im Studio (Gym)" && studios.isEmpty()) {
                    addMessage(ChatMessage("Du hast noch keine Studios in deinem Profil hinterlegt. Ich wähle 'Home' für dich aus oder du suchst manuell.", false))
                    selectedLocation = "Home"
                } else {
                    selectedLocation = if (loc == "Im Studio (Gym)") "Gym (${studios.joinToString { it.name }})" else loc
                    if (loc == "Im Studio (Gym)") {
                        addMessage(ChatMessage("Studio-Training ist super! Die Matrix G3 Geräte warten schon auf dich. 🏋️", false))
                    }
                }
                doneCategory(Category.LOCATION, answers)
            }
            runFlow(flow, 0, emptyMap()) { showMainMenu() }
        }
    }

    private fun suggestExercises() {
        lifecycleScope.launch {
            val allMusclesFromDb = db.muscleDao().getAllMuscles()
            val targetCategory = typeToCategoryMap[selectedTrainingType]
            
            // 1. Übungen aus der DB holen, die zu den gewählten Muskeln UND zur Trainingsart passen
            val dbSuggested = allMusclesFromDb.filter { muscle ->
                val matchesMuscle = selectedMuscles.any { selected -> 
                    muscle.name.startsWith(selected, ignoreCase = true) || selected == "Ganzkörper"
                }
                val matchesCategory = targetCategory == null || 
                                    muscle.category.equals(targetCategory, ignoreCase = true) || 
                                    selectedTrainingType == "Zirkeltraining"
                
                matchesMuscle && matchesCategory
            }.flatMap { it.exercises.split(",") }
             .map { it.trim() }
             .filter { it.isNotEmpty() }
            
            // 2. Übungen basierend auf der gewählten Trainingsart (Art) vorschlagen
            val hardcodedSuggested = categoryExercises[selectedTrainingType].orEmpty()
            
            // 3. Kombinierte Liste FILTERN: Nur Übungen zulassen, die zu den gewählten Muskeln passen
            val combined = (dbSuggested + hardcodedSuggested).distinct().filter { ex ->
                // Wenn Ganzkörper gewählt ist, lassen wir alles zu
                if (selectedMuscles.contains("Ganzkörper")) return@filter true
                
                // Zuordnung über statische Map prüfen
                val mappedMuscle = exerciseToMuscleMap[ex]
                if (mappedMuscle != null && selectedMuscles.contains(mappedMuscle)) return@filter true
                
                // Fallback: In der DB schauen, ob die Übung einer der gewählten Muskelgruppen zugeordnet ist
                allMusclesFromDb.any { m ->
                    val groupName = m.name.split(" (")[0] // "Beine (Matrix G3)" -> "Beine"
                    selectedMuscles.contains(groupName) && m.exercises.contains(ex, ignoreCase = true)
                }
            }
            
            // Prioritize Matrix G3 if available
            val prioritized = combined.sortedByDescending { it.contains("Matrix", true) || it.contains("G3", true) }
            
            if (prioritized.isEmpty()) {
                val muscleList = selectedMuscles.joinToString(", ")
                askAi("Ich konnte keine direkten Übungsvorschläge für '$muscleList' finden. Sollen wir manuell suchen?", listOf(
                    Option("Manuelle Suche 🔍") { showExerciseSearch() },
                    backOption { showMainMenu() }
                ))
            } else {
                showExerciseSelection(prioritized)
            }
        }
    }

    private fun showExerciseSelection(suggested: List<String>) {
        val options = suggested.map { ex ->
            val isSelected = selectedExercises.contains(ex)
            val label = if (isSelected) "$ex ✅" else ex
            Option(label, echoAsUserMessage = true) {
                if (isSelected) {
                    selectedExercises.remove(ex)
                    exerciseStatsMap.remove(ex)
                } else {
                    selectedExercises.add(ex)
                    // Reaktion auf Geräte (BitMe Style)
                    val reaction = when {
                        ex.contains("Matrix", true) || ex.contains("G3", true) -> "Die Matrix G3 Geräte bieten eine exzellente Biomechanik für deine Muskeln. 🔥"
                        ex.contains("Kurzhantel", true) || ex.contains("Langhantel", true) -> "Freihanteln fördern deine Stabilität und Koordination. Top! 💪"
                        ex.contains("Bankdrücken", true) -> "Bankdrücken ist ein absoluter Klassiker für die Brust! 🏋️"
                        ex.contains("Kniebeugen", true) -> "Kniebeugen fordern den ganzen Körper, starke Wahl! 🦵"
                        else -> "Gute Wahl, das passt super in deinen Plan."
                    }
                    addMessage(ChatMessage(reaction, false))
                }
                
                optionsContainer.postDelayed({
                    showExerciseSelection(suggested)
                }, 600)
            }
        } + Option("Auswahl & Details bestätigen ➔", echoAsUserMessage = false) {
            if (selectedExercises.isEmpty()) {
                addMessage(ChatMessage("Bitte wähle mindestens eine Übung aus, damit wir fortfahren können.", false))
                showExerciseSelection(suggested)
            } else {
                startExerciseDetailsFlow(0)
            }
        } + Option("Weitere Übungen suchen 🔍", echoAsUserMessage = true) {
            showExerciseSearch()
        } + backOption { showMainMenu() }

        val intro = if (selectedExercises.isEmpty()) "Perfekt, die Basis steht. Jetzt wählen wir die Übungen aus, die dich ans Ziel bringen." else ""
        val prompt = if (selectedExercises.isNotEmpty()) {
            val count = selectedExercises.size
            val lastEx = selectedExercises.last()
            val reaction = when {
                lastEx.contains("Matrix", true) -> "Die Matrix G3 ist eine tolle Wahl! "
                lastEx.contains("Hantel", true) -> "Freihanteln sind super für die Stabilität! "
                else -> ""
            }
            "$reaction Im Plan ($count ${if (count == 1) "Übung" else "Übungen"}): ${selectedExercises.takeLast(3).joinToString(", ")}. Noch eine Übung oder weiter?"
        } else {
            "Welche Übungen sollen wir in den Plan aufnehmen?"
        }
        askAi(if (intro.isNotEmpty()) "$intro\n\n$prompt" else prompt, options)
    }

    private fun showTextInput(hint: String, onSend: (String) -> Unit) {
        toggleOptions(false)
        inputCard.isVisible = true
        etAssistantInput.hint = hint
        etAssistantInput.setText("")
        etAssistantInput.requestFocus()
        
        val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        imm.showSoftInput(etAssistantInput, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)

        btnSendInput.setOnClickListener {
            val text = etAssistantInput.text.toString().trim()
            if (text.isNotEmpty()) {
                hideTextInput()
                onSend(text)
            }
        }

        etAssistantInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) {
                btnSendInput.performClick()
                true
            } else false
        }
    }

    private fun hideTextInput() {
        bindFreeInput()
        val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        imm.hideSoftInputFromWindow(etAssistantInput.windowToken, 0)
    }

    private fun buildDraft() = PlanDraft(
        trainingType = selectedTrainingType,
        muscles = selectedMuscles.toMutableSet(),
        location = Lexicon.locationKey(selectedLocation),
        level = selectedCategory,
        goal = brainGoal,
        exercises = selectedExercises.toMutableList(),
        stats = selectedExercises.mapNotNull { ex ->
            val stat = exerciseStatsMap[ex]
            ExStats.fromApp(stat)?.let { ex to it }
        }.toMap().toMutableMap(),
        planName = planName,
        restSeconds = restSeconds,
        warmupMin = warmupMinutes,
        cooldownMin = cooldownMinutes
    )

    private fun syncFrom(nd: PlanDraft) {
        selectedTrainingType = nd.trainingType
        selectedMuscles.clear(); selectedMuscles.addAll(nd.muscles)
        if (nd.location.isNotEmpty()) {
            selectedLocation = when (nd.location) {
                "Gym" -> "Gym"
                "Home" -> "Home"
                else -> "Draußen (Outdoor)"
            }
        }
        selectedCategory = nd.level
        brainGoal = nd.goal
        selectedExercises.clear(); selectedExercises.addAll(nd.exercises)
        
        // Remove stats for exercises no longer in the list
        val iterator = exerciseStatsMap.keys.iterator()
        while (iterator.hasNext()) {
            if (!nd.exercises.contains(iterator.next())) {
                iterator.remove()
            }
        }

        nd.exercises.forEach { ex ->
            val oldStat = exerciseStatsMap[ex]
            nd.stats[ex]?.let { exerciseStatsMap[ex] = it.toApp(oldStat) }
        }
        planName = nd.planName
        restSeconds = nd.restSeconds ?: restSeconds
        warmupMinutes = nd.warmupMin ?: warmupMinutes
        cooldownMinutes = nd.cooldownMin ?: cooldownMinutes
    }

    private fun handleLocal(input: String) {
        val b = brain ?: return
        addMessage(ChatMessage(input, true))
        val before = buildDraft()
        val res = b.respond(input, before)
        syncFrom(before.applying(res.patch))

        if (res.action == Action.RESET) {
            resetAssistant()
            addMessage(ChatMessage(res.reply, false))
        } else {
            addMessage(ChatMessage(res.reply, false))
        }

        when (res.action) {
            Action.SAVE -> savePlan()
            Action.SUMMARY -> showFinalSummary()
            else -> {
                val opts = res.options.ifEmpty { listOf("Mach mir Vorschläge", "Bewerte meinen Plan", "Zusammenfassung") }
                showOptions(
                    opts.map { label -> Option(label, echoAsUserMessage = false) { handleLocal(label) } } +
                            Option("❓ Wie funktioniert das?", echoAsUserMessage = false) { handleLocal("Hilfe") } +
                            backOption { showMainMenu() }
                )
            }
        }
    }

    private fun bindFreeInput() {
        etAssistantInput.hint = "Schreib mir, was du trainieren willst…"
        val send = {
            val input = etAssistantInput.text.toString().trim()
            if (input.isNotEmpty()) {
                etAssistantInput.text.clear()
                if (useLocalBrain) handleLocal(input)
                else lifecycleScope.launch { crownbot.handleUserInput(input) }
            }
        }
        btnSendInput.setOnClickListener { send() }
        etAssistantInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) { send(); true } else false
        }
    }

    private fun showExerciseSearch() {
        showTextInput("Übung suchen...") { query ->
            lifecycleScope.launch {
                val results = db.muscleDao().searchByExercise(query)
                    .flatMap { it.exercises.split(",") }
                    .map { it.trim() }
                    .filter { it.contains(query, ignoreCase = true) }
                    .distinct()

                if (results.isEmpty()) {
                    addMessage(ChatMessage("Leider keine Übungen für '$query' gefunden.", false))
                    suggestExercises()
                } else {
                    addMessage(ChatMessage("Ich habe folgende Übungen für '$query' gefunden:", false))
                    showExerciseSelection(results)
                }
            }
        }
    }

    private fun startExerciseDetailsFlow(index: Int) {
        if (index >= selectedExercises.size) {
            doneCategory(Category.EXERCISES, mapOf("uebungen" to selectedExercises.joinToString(", ")))
            return
        }

        val exercise = selectedExercises[index]
        val currentCount = "${index + 1} von ${selectedExercises.size}"
        
        val intro = when {
            exercise.contains("Matrix", true) -> "Bei der $exercise können wir auch die Geräteeinstellungen speichern."
            exercise.contains("Hantel", true) -> "Freies Training mit der $exercise erfordert volle Konzentration!"
            else -> "Kommen wir zu den Details für: $exercise."
        }

        val options = mutableListOf<Option>()
        options.add(Option("3 Sätze x 12 Wdh (Standard)") { 
            exerciseStatsMap[exercise] = "3 x 12 - 0kg"
            checkIfMachineSettingsNeeded(exercise, index)
        })
        options.add(Option("4 Sätze x 8 Wdh (Kraft)") {
            exerciseStatsMap[exercise] = "4 x 8 - 0kg"
            checkIfMachineSettingsNeeded(exercise, index)
        })
        options.add(Option("3 Sätze x 15 Wdh (Ausdauer)") {
            exerciseStatsMap[exercise] = "3 x 15 - 0kg"
            checkIfMachineSettingsNeeded(exercise, index)
        })
        options.add(Option("Individuelle Werte ✏️") {
            startIndividualExerciseFlow(exercise, index)
        })
        
        options.add(backOption { 
            if (index > 0) startExerciseDetailsFlow(index - 1)
            else suggestExercises()
        })

        val prompt = "Übung $currentCount: **$exercise**\n\nWie viele Sätze und Wiederholungen hast du geplant?"
        askAi("$intro\n\n$prompt", options)
    }

    private fun startIndividualExerciseFlow(exercise: String, index: Int) {
        val flow = Flow(listOf(
            fixedStep("sets", "Wie viele Sätze?", listOf("1", "2", "3", "4", "5", "6")),
            fixedStep("reps", "Wie viele Wiederholungen?", listOf("5", "8", "10", "12", "15", "20", "Max")),
            fixedStep("weight", "Welches Startgewicht?", listOf("0kg", "5kg", "10kg", "20kg", "40kg", "60kg", "Individuell ✏️"))
        )) { answers ->
            val sets = answers["sets"] ?: "3"
            val reps = answers["reps"] ?: "12"
            val weight = answers["weight"] ?: "0kg"
            
            if (weight == "Individuell ✏️") {
                showWeightInputDialog(exercise, sets, reps, index)
            } else {
                exerciseStatsMap[exercise] = "$sets x $reps - $weight"
                addMessage(ChatMessage("$exercise: $sets Sätze à $reps Wdh mit $weight gespeichert.", false))
                checkIfMachineSettingsNeeded(exercise, index)
            }
        }
        runFlow(flow, 0, emptyMap()) { startExerciseDetailsFlow(index) }
    }

    private fun showWeightInputDialog(exercise: String, sets: String, reps: String, index: Int) {
        showTextInput("Gewicht (z.B. 12.5)") { weightText ->
            val w = weightText.replace(",", ".")
            val finalW = if (w.isEmpty()) "0" else w
            exerciseStatsMap[exercise] = "$sets x $reps - ${finalW}kg"
            addMessage(ChatMessage("$exercise: $sets Sätze à $reps Wdh mit ${finalW}kg gespeichert.", false))
            checkIfMachineSettingsNeeded(exercise, index)
        }
    }

    private fun checkIfMachineSettingsNeeded(exercise: String, index: Int) {
        val config = getMachineConfig(exercise)
        if (config != null) {
            askAi("Ich kenne dieses Gerät! Möchtest du die idealen Geräteeinstellungen für '$exercise' (wie Sitzhöhe) jetzt festlegen?", listOf(
                Option("Ja, jetzt ⚙️") { startMachineSettingsFlow(exercise, config, index) },
                Option("Nein, später") { startExerciseDetailsFlow(index + 1) },
                backOption { startExerciseDetailsFlow(index) }
            ))
        } else {
            startExerciseDetailsFlow(index + 1)
        }
    }

        private fun startMachineSettingsFlow(exercise: String, config: Map<String, Iterable<Int>>, index: Int) {
        val steps = config.map { (name, range) ->
            val options = range.map { it.toString() }
            fixedStep(name, "Welche Einstellung für '$name'?", options)
        }
        val flow = Flow(steps) { answers ->
            val currentStats = exerciseStatsMap[exercise] ?: "3 x 12 - 0kg"
            // Filter zero/empty values
            val filteredAnswers = answers.filter { it.value.isNotBlank() && it.value != "0" }
            val settingsStr = if (filteredAnswers.isNotEmpty()) {
                " [" + filteredAnswers.map { "${it.key}:${it.value}" }.joinToString("|") + "]"
            } else ""
            exerciseStatsMap[exercise] = currentStats.replace(Regex("\\[.*?\\]"), "").trim() + settingsStr
            addMessage(ChatMessage("Einstellungen für $exercise gespeichert.", false))
            startExerciseDetailsFlow(index + 1)
        }
        runFlow(flow, 0, emptyMap()) { startExerciseDetailsFlow(index) }
    }

    private fun startMetadataFlow() {
        val flow = Flow(
            listOf(
                fixedStep("planName", "Wie soll dein neuer Plan heißen?", 
                    listOf("Mein neuer Plan", "Ganzkörper Training", "Push Day", "Pull Day", "Manueller Name ✏️")),
                fixedStep("level", "Welches Level hast du?", 
                    listOf("Anfänger", "Fortgeschritten", "Profi")),
                fixedStep("rest", "Wie viel Pause möchtest du zwischen den Sätzen machen?", 
                    listOf("45 Sekunden", "60 Sekunden", "90 Sekunden", "2 Minuten")),
                fixedStep("cardio", "Möchtest du ein Warmup und Cooldown hinzufügen?", 
                    listOf("Standard (5 Min)", "Intensiv (10 Min)", "Nur Warmup (5 Min)", "Nein"))
            ),
            tag = Category.METADATA
        ) { answers ->
            planName = if (answers["planName"] == "Manueller Name ✏️") planName else (answers["planName"] ?: "Mein Trainingsplan")
            selectedCategory = answers["level"] ?: "Anfänger"
            restSeconds = when(answers["rest"]) {
                "45 Sekunden" -> 45
                "60 Sekunden" -> 60
                "90 Sekunden" -> 90
                "2 Minuten" -> 120
                else -> 60
            }
            when(answers["cardio"]) {
                "Standard (5 Min)" -> { warmupMinutes = 5; cooldownMinutes = 5 }
                "Intensiv (10 Min)" -> { warmupMinutes = 10; cooldownMinutes = 10 }
                "Nur Warmup (5 Min)" -> { warmupMinutes = 5; cooldownMinutes = 0 }
                "Nein" -> { warmupMinutes = 0; cooldownMinutes = 0 }
            }
            
            if (answers["planName"] == "Manueller Name ✏️") {
                showManualNameDialog { newName ->
                    planName = newName
                    doneCategory(Category.METADATA, answers) { showFinalSummary() }
                }
            } else {
                doneCategory(Category.METADATA, answers) { showFinalSummary() }
            }
        }
        runFlow(flow, 0, emptyMap()) { showMainMenu() }
    }

    private fun showManualNameDialog(onNameEntered: (String) -> Unit) {
        showTextInput("Plan Name") { newName ->
            onNameEntered(newName)
        }
    }

    private fun showFinalSummary() {
        if (planName.isEmpty()) planName = "Mein Trainingsplan"
        
        val musclesSummary = if (selectedMuscles.size > 3) {
            selectedMuscles.take(3).joinToString(", ") + " ..."
        } else {
            selectedMuscles.joinToString(", ")
        }

        val summary = """
            Dein Trainingsplan steht! 🚀
            
            📌 Name: $planName
            📊 Level: $selectedCategory
            📍 Ort: $selectedLocation
            ⏱️ Pause: $restSeconds Sek.
            🔥 Warmup: $warmupMinutes Min.
            ❄️ Cooldown: $cooldownMinutes Min.
            
            💪 Fokus: $musclesSummary
            🏋️ Übungen: ${selectedExercises.size} gesamt.
            
            Bereit zum Speichern?
        """.trimIndent()
        
        askAi(summary, listOf(
            Option("Ja, Speichern! 💾") { savePlan() },
            Option("Plan umbenennen ✏️") { 
                showManualNameDialog { newName ->
                    planName = newName
                    addMessage(ChatMessage("Plan in '$planName' umbenannt", true))
                    showFinalSummary()
                }
            },
            Option("Einstellungen ändern ⚙️") { startMetadataFlow() },
            backOption { startMetadataFlow() }
        ))
    }

    private fun savePlan() {
        // Validation: Machine exercises need at least one setting
        val invalidExercise = selectedExercises.find { exName ->
            val config = getMachineConfig(exName)
            if (config != null) {
                val stats = exerciseStatsMap[exName] ?: ""
                val hasSettings = stats.contains("[") && stats.contains("]")
                if (!hasSettings) return@find true
                
                val settingsPart = stats.substringAfter("[").substringBefore("]")
                val values = settingsPart.split("|").mapNotNull { it.split(":").getOrNull(1) }
                values.isEmpty() || values.all { it.isBlank() || it == "0" }
            } else false
        }

        if (invalidExercise != null) {
            lifecycleScope.launch(Dispatchers.Main) {
                addMessage(ChatMessage("Fehler: Für '$invalidExercise' muss mindestens eine Polster Einstellung gesetzt sein!", false))
            }
            return
        }

        lifecycleScope.launch(Dispatchers.IO) {
            val exStr = selectedExercises.joinToString(";") { exName ->
                val stats = exerciseStatsMap[exName] ?: "3 x 12 - 0kg"
                "$exName|$stats"
            }

            val sharedPref = getSharedPreferences("user_data", android.content.Context.MODE_PRIVATE)
            val currentUsername = sharedPref.getString("view_username", "Unbekannt") ?: "Unbekannt"
            val currentUid = sharedPref.getString("uid", "") ?: ""

            val newPlan = TrainingPlanEntity(
                name = planName.ifEmpty { "Mein Trainingsplan" },
                category = selectedCategory,
                exercisesJson = exStr,
                musclesJson = selectedMuscles.joinToString(", "),
                warmupMinutes = warmupMinutes,
                cooldownMinutes = cooldownMinutes,
                restSeconds = restSeconds,
                isSubscribed = true,
                isCustom = true,
                creatorUid = currentUid,
                creatorName = currentUsername,
                publishDate = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault()).format(java.util.Date())
            )
            db.trainingPlanDao().insertPlan(newPlan)
            
            withContext(Dispatchers.Main) {
                addMessage(ChatMessage("Dein Plan '$planName' wurde erfolgreich gespeichert! 🎉 Viel Erfolg beim Training!", false))
                
                rvChat.postDelayed({ 
                    setResult(RESULT_OK)
                    finish() 
                }, 2500)
            }
        }
    }

    // --- Core Engine Helpers ---

    private fun applyPatchToActivity(patch: PlanPatch) {
        runOnUiThread {
            patch.planName?.let { planName = it }
            if (patch.muscles.isNotEmpty()) {
                selectedMuscles.clear()
                selectedMuscles.addAll(patch.muscles)
            }
            patch.location?.let { selectedLocation = it }
            patch.level?.let { selectedCategory = it }
            patch.restSeconds?.let { restSeconds = it }
            patch.warmupMin?.let { warmupMinutes = it }
            patch.cooldownMin?.let { cooldownMinutes = it }
            
            patch.addExercises.forEach { ex ->
                if (!selectedExercises.contains(ex)) {
                    selectedExercises.add(ex)
                    val s = patch.updateStats[ex] ?: ExStats()
                    exerciseStatsMap[ex] = s.toApp(null)
                }
            }
            
            patch.removeExercises.forEach { ex ->
                selectedExercises.remove(ex)
                exerciseStatsMap.remove(ex)
            }
            
            patch.updateStats.forEach { (ex, s) ->
                exerciseStatsMap[ex] = s.toApp(exerciseStatsMap[ex])
            }
        }
    }

    private fun askAi(text: String, options: List<Option>) {
        addMessage(ChatMessage(text, false))
        showOptions(options)
    }

    private fun addMessage(msg: ChatMessage) {
        if (messages.isEmpty()) {
            assistantGreetingBox.isVisible = false
            rvChat.isVisible = true
        }

        messages.add(msg)
        chatAdapter.notifyItemInserted(messages.size - 1)
        rvChat.post { rvChat.scrollToPosition(messages.size - 1) }
    }

    private fun updateTaskbar() {
        // Taskbar Visibility wie im BitMe:
        // Zurück wird in showOptions gesteuert. 
        // Fertig und Speichern bleiben als Basis der Pyramide sichtbar.
    }

    private fun backOption(onBack: () -> Unit) = Option("zurück, zeig mir die vorherige Liste", echoAsUserMessage = false, onSelect = onBack)

    private fun toggleOptions(show: Boolean) {
        if (isOptionsVisible == show) return
        isOptionsVisible = show

        val duration = 400L
        val interpolator = android.view.animation.DecelerateInterpolator()

        if (show) {
            optionsContainer.isVisible = true
            optionsDimmer.isVisible = true
            btnToggleOptions.setImageResource(R.drawable.ic_assistant_close)
            
            optionsDimmer.animate().alpha(1f).setDuration(duration).start()

            optionsContainer.rotation = 180f
            optionsContainer.scaleX = 0.5f
            optionsContainer.scaleY = 0.5f
            optionsContainer.alpha = 0f
            
            optionsContainer.animate()
                .rotation(0f)
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(duration)
                .setInterpolator(interpolator)
                .start()
        } else {
            btnToggleOptions.setImageResource(R.drawable.ic_assistant_open)
            optionsDimmer.animate().alpha(0f).setDuration(duration).withEndAction {
                optionsDimmer.isVisible = false
            }.start()

            optionsContainer.animate()
                .rotation(180f)
                .scaleX(0.5f)
                .scaleY(0.5f)
                .alpha(0f)
                .setDuration(duration)
                .setInterpolator(interpolator)
                .withEndAction {
                    optionsContainer.isVisible = false
                }
                .start()
        }
    }

    private fun showOptions(options: List<Option>) {
        val backLabel = "zurück, zeig mir die vorherige Liste"
        val backOpt = options.find { it.label == backLabel }
        if (backOpt != null) {
            btnTaskbarBack.isVisible = true
            currentOnBack = backOpt.onSelect
        } else {
            btnTaskbarBack.isVisible = false
            currentOnBack = null
        }

        val filteredOptions = options.filter { it.label != backLabel }

        optionsContainer.layoutManager = LinearLayoutManager(this)
        optionsContainer.adapter = OptionsAdapter(filteredOptions) { option: Option ->
            toggleOptions(false)
            if (option.echoAsUserMessage) addMessage(ChatMessage(option.label, true))
            option.onSelect()
        }

        val middle = (Int.MAX_VALUE / 2) - ((Int.MAX_VALUE / 2) % filteredOptions.size.coerceAtLeast(1))
        optionsContainer.scrollToPosition(middle)
        
        optionsContainer.post {
            val layoutManager = optionsContainer.layoutManager as? LinearLayoutManager
            val firstView = layoutManager?.findViewByPosition(middle)
            if (firstView != null) {
                val snapDistance = snapHelper.calculateDistanceToFinalSnap(layoutManager, firstView)
                if (snapDistance != null) {
                    optionsContainer.smoothScrollBy(snapDistance[0], snapDistance[1])
                }
            }
        }

        optionsContainer.clearOnScrollListeners()
        lastSnappedPosition = -1
        
        optionsContainer.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                updateArcEffect()
                val layoutManager = recyclerView.layoutManager as? LinearLayoutManager ?: return
                val snapView = snapHelper.findSnapView(layoutManager)
                if (snapView != null) {
                    val position = layoutManager.getPosition(snapView)
                    if (position != lastSnappedPosition) {
                        if (lastSnappedPosition != -1) {
                            recyclerView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                        lastSnappedPosition = position
                    }
                }
            }
        })
        
        optionsContainer.post { updateArcEffect() }
    }

    private fun showModelSwitcher() {
        val bottomSheet = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_ai_model_switcher, null)
        
        val rg = view.findViewById<android.widget.RadioGroup>(R.id.rgAiModels)
        val rbFlash = view.findViewById<android.widget.RadioButton>(R.id.rbModelFlash)
        val rbLocal = view.findViewById<android.widget.RadioButton>(R.id.rbModelLocal)
        val rbPro = view.findViewById<android.widget.RadioButton>(R.id.rbModelPro)
        
        if (useLocalBrain) rbLocal.isChecked = true
        else rbFlash.isChecked = true

        view.findViewById<View>(R.id.btnSaveAiModel).setOnClickListener {
            useLocalBrain = rbLocal.isChecked
            if (!useLocalBrain) {
                val model = if (rbPro.isChecked) "gemini-2.0-pro-exp-02-05" else "gemini-2.0-flash"
                crownbot.updateModel(model)
            }
            Toast.makeText(this, "KI gewechselt: ${if(useLocalBrain) "LocalBrain" else "Crownbot"}", Toast.LENGTH_SHORT).show()
            bottomSheet.dismiss()
        }
        
        view.findViewById<View>(R.id.btnCloseAiSheet).setOnClickListener { bottomSheet.dismiss() }
        
        bottomSheet.setContentView(view)
        bottomSheet.show()
    }

    private fun updateArcEffect() {
        val containerHeight = optionsContainer.height
        if (containerHeight <= 0) return

        val centerY = containerHeight / 2f
        val radius = containerHeight * 0.35f 

        for (i in 0 until optionsContainer.childCount) {
            val child = optionsContainer.getChildAt(i)
            val childCenterInContainer = child.top + child.height / 2f
            val dy = childCenterInContainer - centerY
            
            val dist = kotlin.math.abs(dy)
            
            if (dist < radius) {
                val dx = kotlin.math.sqrt((radius * radius - dy * dy).toDouble()).toFloat()
                
                val maxOffset = 80f * resources.displayMetrics.density 
                val offset = (dx / radius) * maxOffset
                
                child.translationX = -offset
                
                val scaleFactor = dx / radius
                val scale = 0.85f + (scaleFactor * 0.15f)
                child.scaleX = scale
                child.scaleY = scale
                child.alpha = 0.5f + (scaleFactor * 0.5f)
            } else {
                child.translationX = 0f
                child.alpha = 0.3f
                child.scaleX = 0.8f
                child.scaleY = 0.8f
            }
        }
    }

    private inner class OptionsAdapter(
        private val options: List<Option>,
        private val onClick: (Option) -> Unit
    ) : RecyclerView.Adapter<OptionsAdapter.ViewHolder>() {

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val button: MaterialButton = (view as ViewGroup).getChildAt(0) as MaterialButton
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val density = parent.resources.displayMetrics.density
            val container = android.widget.FrameLayout(parent.context).apply {
                layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT,
                    RecyclerView.LayoutParams.WRAP_CONTENT
                )
                clipChildren = false
            }
            val btn = MaterialButton(parent.context).apply {
                layoutParams = android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                    (48 * density).toInt()
                ).apply {
                    gravity = android.view.Gravity.END
                    setMargins(0, (6 * density).toInt(), (32 * density).toInt(), (6 * density).toInt())
                }
                isAllCaps = false
                textSize = 14f
                cornerRadius = (24 * density).toInt()
                setBackgroundColor(0xFF1A1A1A.toInt())
                setTextColor(Color.WHITE)
                strokeColor = ColorStateList.valueOf(Color.RED)
                strokeWidth = (1 * density).toInt()
                setPadding((24 * density).toInt(), 0, (24 * density).toInt(), 0)
            }
            container.addView(btn)
            return ViewHolder(container)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val option = options[position % options.size]
            holder.button.text = option.label
            holder.button.setOnClickListener {
                onClick(option)
            }
        }

        override fun getItemCount(): Int = if (options.isEmpty()) 0 else Int.MAX_VALUE
    }
}
