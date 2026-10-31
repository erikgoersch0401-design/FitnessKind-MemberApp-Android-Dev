package com.example.fitnesskindv6

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.util.Log
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.fitnesskindv6.ai.CrownbotClient
import com.example.fitnesskindv6.ai.NotificationHelper
import com.google.android.gms.location.LocationServices
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Locale

class KiCoachFragment : Fragment() {

    private lateinit var etChatMessage: EditText
    private lateinit var btnAttach: ImageButton
    private lateinit var btnMic: ImageButton
    private lateinit var btnSend: ImageButton
    private lateinit var btnDeleteChatHeader: ImageButton
    private lateinit var rvChat: RecyclerView
    private lateinit var llImagePreview: LinearLayout
    private lateinit var svImagePreview: View
    private lateinit var welcomeContainer: View
    private lateinit var tvCurrentModelName: TextView
    
    private lateinit var inputArea: View
    private lateinit var selectionArea: View
    private lateinit var btnCopyMessage: ImageButton
    private lateinit var btnShareMessage: ImageButton
    private lateinit var btnRegenerateMessage: ImageButton

    private val messages = mutableListOf<ChatMessage>()
    private lateinit var chatAdapter: ChatAdapter
    private val selectedImages = mutableListOf<Uri>()

    // Room Database
    private val db by lazy { AppDatabase.getDatabase(requireContext()) }
    private var currentUser: User? = null
    private var activeSessionId: Long = -1L

    private var currentAiModel: String = "gemini-2.0-flash"
    private var selectedMessageForAction: ChatMessage? = null
    private var hasProactiveGreetingBeenShown = false

    private lateinit var crownBot: CrownbotClient

    private val workspaceListener = object : CrownbotClient.WorkspaceListener {
        override fun onStateUpdate(category: String, value: String) {
            Log.d("Crownbot", "Workspace State Update: $category = $value")
        }

        override fun onStartStep(step: String) {
            // Öffnet den Trainings-Assistenten an der passenden Stelle
            val intent = Intent(requireContext(), TrainingPlanAssistantActivity::class.java).apply {
                putExtra("START_STEP", step)
            }
            startActivity(intent)
        }

        override fun onCreatePlan(name: String, exercisesJson: String) {
            Toast.makeText(requireContext(), "Plan '$name' wurde für dich erstellt!", Toast.LENGTH_LONG).show()
        }

        override fun onFinishAssistant(action: String) {
            if (action == "SAVE") {
                Toast.makeText(requireContext(), "Plan erfolgreich gespeichert. Viel Erfolg!", Toast.LENGTH_SHORT).show()
            }
        }

        override fun onSetOptions(options: List<String>) {
            // Könnte hier UI-Buttons im Chat-Fragment triggern
            Log.d("Crownbot", "Suggested Options: $options")
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val notificationsGranted = permissions[android.Manifest.permission.POST_NOTIFICATIONS] ?: false
        val locationGranted = permissions[android.Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        
        if (!notificationsGranted) {
            Toast.makeText(requireContext(), "Benachrichtigungen sind deaktiviert.", Toast.LENGTH_SHORT).show()
        }
        if (!locationGranted) {
            Log.d("KiCoachFragment", "Standortzugriff abgelehnt. Studio-Suche eingeschränkt.")
        }
    }

    private val pickMediaLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            if (data?.clipData != null) {
                val count = data.clipData!!.itemCount
                for (i in 0 until minOf(count, 5)) {
                    addImageToPreview(data.clipData!!.getItemAt(i).uri)
                }
            } else if (data?.data != null) {
                addImageToPreview(data.data!!)
            }
            updateSendButtonState()
        }
    }

    private fun addImageToPreview(uri: Uri) {
        if (selectedImages.size >= 5) return
        selectedImages.add(uri)
        svImagePreview.isVisible = true
        val imageView = ImageView(requireContext()).apply {
            layoutParams = LinearLayout.LayoutParams(150, 150).apply { setMargins(8, 0, 8, 0) }
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageURI(uri)
        }
        llImagePreview.addView(imageView)
    }

    private val speechLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spokenText = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.get(0)
            spokenText?.let {
                etChatMessage.setText(it)
                onChatStarted()
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.fragment_ki_coach, container, false)

        etChatMessage = view.findViewById(R.id.etChatMessage)
        btnAttach = view.findViewById(R.id.btnAttach)
        btnMic = view.findViewById(R.id.btnMic)
        btnSend = view.findViewById(R.id.btnSend)
        btnDeleteChatHeader = view.findViewById(R.id.btnDeleteChat)
        rvChat = view.findViewById(R.id.rvChat)
        llImagePreview = view.findViewById(R.id.llImagePreview)
        svImagePreview = view.findViewById(R.id.svImagePreview)
        welcomeContainer = view.findViewById(R.id.welcomeContainer)
        tvCurrentModelName = view.findViewById(R.id.tvCurrentModelName)
        
        val apiKey = getString(R.string.gemini_api_key)
        crownBot = CrownbotClient(apiKey, db).apply {
            setWorkspaceListener(workspaceListener)
        }
        lifecycleScope.launch { crownBot.refreshCloudConfig() }

        inputArea = view.findViewById(R.id.inputArea)
        selectionArea = view.findViewById(R.id.selectionArea)
        btnCopyMessage = view.findViewById(R.id.btnCopyMessage)
        btnShareMessage = view.findViewById(R.id.btnShareMessage)
        btnRegenerateMessage = view.findViewById(R.id.btnRegenerateMessage)

        chatAdapter = ChatAdapter(messages, { optionText -> handleOptionClick(optionText) }, { message -> showSelectionHotbar(message) })
        rvChat.layoutManager = LinearLayoutManager(requireContext())
        rvChat.adapter = chatAdapter

        // Load Current User from DB
        lifecycleScope.launch {
            currentUser = db.userDao().getCurrentUser()
            // NUTZE ANZEIGENAMEN FÜR BEGRÜSSUNG IM CROWNBOT
            val name = currentUser?.view_username ?: "Sportler"
            view.findViewById<TextView>(R.id.tvKiGreeting).text = "Hallo $name! Ich bin dein Crownbot."

            if (messages.isEmpty()) {
                if (currentUser?.isMember == false) {
                    val onboardingMsg = ChatMessage(
                        "Willkommen bei FitnessKing! 👑 Ich bin Crownbot. " +
                                "Als Interessent kannst du dich hier umschauen. Möchtest du Teil unserer Community werden " +
                                "und alle Features freischalten? Schreib einfach 'Anmelden'!",
                        false
                    )
                    messages.add(onboardingMsg)
                    chatAdapter.notifyDataSetChanged()
                    onChatStarted()
                } else {
                    // Proaktive Begrüßung für Mitglieder basierend auf Gedächtnis
                    if (!hasProactiveGreetingBeenShown) {
                        hasProactiveGreetingBeenShown = true
                        generateAiResponse("GREETING_TRIGGER_START_CONVERSATION")
                    }
                }
            }
        }

        etChatMessage.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                updateSendButtonState()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        btnAttach.setOnClickListener {
            val intent = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*"; putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true) }
            pickMediaLauncher.launch(intent)
        }

        btnMic.setOnClickListener { startSpeechToText() }
        btnSend.setOnClickListener { sendMessage(etChatMessage.text.toString().trim()) }
        btnDeleteChatHeader.setOnClickListener { showDeleteConfirmationDialog() }

        view.findViewById<View>(R.id.btnModelSwitcher).setOnClickListener {
            showModelSwitcherDialog()
        }

        btnCopyMessage.setOnClickListener {
            selectedMessageForAction?.let { copyToClipboard(it.text) }
            hideSelectionHotbar()
        }
        
        btnShareMessage.setOnClickListener {
            selectedMessageForAction?.let { shareMessage(it.text) }
            hideSelectionHotbar()
        }
        
        btnRegenerateMessage.setOnClickListener {
            selectedMessageForAction?.let { 
                if (!it.isUser) {
                    val index = messages.indexOf(it)
                    if (index > 0) {
                        val lastUserMsg = messages.subList(0, index).findLast { m -> m.isUser }
                        lastUserMsg?.let { userMsg -> generateAiResponse(userMsg.text) }
                    }
                }
            }
            hideSelectionHotbar()
        }

        view.setOnClickListener { hideSelectionHotbar() }
        rvChat.setOnTouchListener { v, _ -> 
            if (selectionArea.isVisible) hideSelectionHotbar()
            v.performClick()
            false 
        }

        tvCurrentModelName.text = "Modell: Gemini 2.0 Flash"

        checkNotificationPermission()
        setupSuggestions(view)
        return view
    }

    private fun showSelectionHotbar(message: ChatMessage) {
        selectedMessageForAction = message
        inputArea.isVisible = false
        selectionArea.isVisible = true
        btnRegenerateMessage.isVisible = !message.isUser
    }

    private fun hideSelectionHotbar() {
        selectedMessageForAction = null
        selectionArea.isVisible = false
        inputArea.isVisible = true
    }

    private fun copyToClipboard(text: String) {
        if (text.isEmpty()) return
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("Chat Nachricht", text)
        clipboard.setPrimaryClip(clip)
        Toast.makeText(requireContext(), "Nachricht kopiert", Toast.LENGTH_SHORT).show()
    }

    private fun shareMessage(text: String) {
        val sendIntent: Intent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, text)
            type = "text/plain"
        }
        val shareIntent = Intent.createChooser(sendIntent, null)
        startActivity(shareIntent)
    }

    private fun checkNotificationPermission() {
        val permissions = mutableListOf<String>()
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (requireContext().checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                permissions.add(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        
        if (requireContext().checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            permissions.add(android.Manifest.permission.ACCESS_FINE_LOCATION)
        }

        if (permissions.isNotEmpty()) {
            requestPermissionLauncher.launch(permissions.toTypedArray())
        }
    }

    private fun showCrownbotSettings() {
        val dialog = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_ki_settings_menu, null)
        
        view.findViewById<TextView>(R.id.kiOptionNewChat).setOnClickListener {
            startNewChat()
            dialog.dismiss()
        }
        
        view.findViewById<TextView>(R.id.kiOptionHistory).setOnClickListener {
            showHistoryDialog()
            dialog.dismiss()
        }
        
        view.findViewById<TextView>(R.id.kiOptionDeleteChat).setOnClickListener {
            showDeleteConfirmationDialog()
            dialog.dismiss()
        }
        
        view.findViewById<TextView>(R.id.kiOptionChangeModel).setOnClickListener {
            showModelSwitcherDialog()
            dialog.dismiss()
        }

        view.findViewById<Button>(R.id.btnCloseKiSettings).setOnClickListener {
            dialog.dismiss()
        }
        
        dialog.setContentView(view)
        dialog.show()
    }

    private fun showModelSwitcherDialog() {
        val dialog = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_ai_model_switcher, null)
        val rgModels = view.findViewById<RadioGroup>(R.id.rgAiModels)

        if (currentAiModel == "gemini-2.0-flash") rgModels.check(R.id.rbModelFlash)
        else rgModels.check(R.id.rbModelPro)

        view.findViewById<Button>(R.id.btnSaveAiModel).setOnClickListener {
            val selectedId = rgModels.checkedRadioButtonId
            val newModel = if (selectedId == R.id.rbModelFlash) "gemini-2.0-flash" else "gemini-2.0-flash-lite"
            
            if (newModel != currentAiModel) {
                currentAiModel = newModel
                crownBot.updateModel(currentAiModel)
            }
            
            val displayName = if (selectedId == R.id.rbModelFlash) "Gemini 2.0 Flash" else "Gemini 2.0 Flash Lite"
            tvCurrentModelName.text = "Modell: $displayName"
            Toast.makeText(requireContext(), "$displayName aktiviert", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun showDeleteConfirmationDialog() {
        AlertDialog.Builder(requireContext())
            .setMessage("Möchtest Du den aktuellen Chat tatsächlich löschen?")
            .setPositiveButton("Ja") { _, _ ->
                lifecycleScope.launch {
                    if (activeSessionId != -1L) {
                        db.chatDao().deleteSession(activeSessionId)
                        activeSessionId = -1L
                    }
                    messages.clear()
                    chatAdapter.notifyDataSetChanged()
                    welcomeContainer.isVisible = true
                    rvChat.isVisible = false
                    Toast.makeText(requireContext(), "Chat gelöscht", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Nein", null)
            .show()
    }

    private fun setupSuggestions(view: View) {
        val suggestionButtons = listOf(
            R.id.btnSuggest1 to "Trainingsplan erstellen",
            R.id.btnSuggest2 to "Ziele setzen",
            R.id.btnSuggest3 to "Hilf mir, effizienter zu sein",
            R.id.btnSuggest4 to "Etwas schreiben",
            R.id.btnSuggest5 to "Gib mir Ernährungs-Tipps"
        )
        for ((id, text) in suggestionButtons) {
            view.findViewById<Button>(id).setOnClickListener { sendMessage(text) }
        }
    }

    private fun handleOptionClick(optionText: String) { sendMessage(optionText) }

    private fun onChatStarted() {
        welcomeContainer.isVisible = false
        rvChat.isVisible = true
    }

    private fun saveCurrentChatToHistory() {
        if (messages.isNotEmpty()) {
            val firstMsg = messages.find { it.isUser }?.text ?: "Leerer Chat"
            val title = if (firstMsg.length > 20) firstMsg.take(20) + "..." else firstMsg
            val newSession = ChatSessionData(id = 0, title = title, messages = ArrayList(messages))
        }
    }

    private fun startNewChat() {
        activeSessionId = -1L
        messages.clear()
        crownBot.clearSession()
        chatAdapter.notifyDataSetChanged()
        welcomeContainer.isVisible = true
        rvChat.isVisible = false
        etChatMessage.setText("")
        selectedImages.clear()
        llImagePreview.removeAllViews()
        svImagePreview.isVisible = false
        Toast.makeText(requireContext(), "Neuer Chat gestartet", Toast.LENGTH_SHORT).show()
    }

    private fun sendMessage(text: String) {
        if (text.isNotEmpty() || selectedImages.isNotEmpty()) {
            
            // Sofortige Prüfung: Können die Bilder geladen werden?
            if (selectedImages.isNotEmpty()) {
                try {
                    for (uri in selectedImages) {
                        requireContext().contentResolver.openInputStream(uri)?.close()
                            ?: throw Exception("Bilddaten nicht verfügbar")
                    }
                } catch (e: Exception) {
                    Toast.makeText(requireContext(), "Fehler beim Laden der Bilder: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                    return // Senden abbrechen
                }
            }

            onChatStarted()
            val userMsg = ChatMessage(text, true, ArrayList(selectedImages))
            messages.add(userMsg)
            
            saveMessageToDb(userMsg)

            etChatMessage.setText("")
            val imagesToPass = ArrayList(selectedImages) // Kopie für die KI-Anfrage
            selectedImages.clear()
            llImagePreview.removeAllViews()
            svImagePreview.isVisible = false
            chatAdapter.notifyDataSetChanged()
            rvChat.scrollToPosition(messages.size - 1)

            generateAiResponse(text)
        }
    }

    private suspend fun getCurrentLocation(): android.location.Location? {
        return try {
            val fusedLocationProviderClient = LocationServices.getFusedLocationProviderClient(requireActivity())
            fusedLocationProviderClient.lastLocation.await()
        } catch (e: SecurityException) {
            null
        } catch (e: Exception) {
            null
        }
    }

    private fun saveMessageToDb(msg: ChatMessage) {
        lifecycleScope.launch {
            val user = currentUser ?: db.userDao().getCurrentUser() ?: return@launch
            currentUser = user

            // 1. Lokales Speichern (Room)
            if (activeSessionId == -1L) {
                val title = if (msg.text.length > 20) msg.text.take(20) + "..." else msg.text
                activeSessionId = db.chatDao().insertSession(ChatSessionEntity(userId = user.id, title = title))
            }

            db.chatDao().insertMessage(ChatMessageEntity(
                sessionId = activeSessionId,
                text = msg.text,
                isUser = msg.isUser,
                imageUris = msg.imageUris.joinToString("|") { it.toString() },
                options = msg.options.joinToString("|")
            ))

            // 2. Cloud Sync (Firestore) - Damit die KI "echt" und verbunden wirkt
            val firestore = Firebase.firestore
            val cloudMsg = hashMapOf(
                "text" to msg.text,
                "isUser" to msg.isUser,
                "sender" to if (msg.isUser) user.save_username else "CrownBot",
                "timestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
                "sessionId" to activeSessionId.toString()
            )

            firestore.collection("ai_chats")
                .document(user.save_username)
                .collection("history")
                .add(cloudMsg)
                .addOnFailureListener { e ->
                    Log.e("CrownbotCloud", "Fehler beim Cloud-Sync: ${e.message}")
                }
        }
    }

    private fun generateAiResponse(userInput: String) {
        if (currentUser?.isAdmin == true && userInput.equals("Settings", ignoreCase = true)) {
            startActivity(Intent(requireContext(), AdminSettingsActivity::class.java))
            return
        }
        lifecycleScope.launch {
            try {
                val history = messages.dropLast(1).map { msg ->
                    com.google.ai.client.generativeai.type.content(if (msg.isUser) "user" else "model") {
                        text(msg.text)
                    }
                }

                val location = getCurrentLocation()
                val responseText = crownBot.sendMessage(
                    prompt = userInput,
                    history = history,
                    userLat = location?.latitude,
                    userLon = location?.longitude
                )
                
                val aiMsg = when (responseText) {
                    "LIMIT_REACHED_ERROR", "BILLING_DEPLETED_ERROR" -> {
                        NotificationHelper.showLimitReachedNotification(requireContext())
                        ChatMessage(
                            "☁️ **Lokaler Modus:** Mein Cloud-Limit ist erreicht.\n\nIch kann dich trotzdem bei deinem Plan unterstützen! Möchtest du Übungen wählen oder den Ort festlegen?",
                            false,
                            options = listOf("Muskeln wählen", "Ort festlegen", "Plan speichern")
                        )
                    }
                    else -> {
                        currentUser?.uid?.let { uid ->
                            com.google.firebase.Firebase.firestore.collection("users").document(uid)
                                .update("crownBotSessionsTotal", com.google.firebase.firestore.FieldValue.increment(1))
                        }

                        if (responseText.contains("REGISTER_TRIGGER_KW_ANMELDEN")) {
                            val cleanText = responseText.replace("REGISTER_TRIGGER_KW_ANMELDEN", "").trim()
                            startActivity(Intent(requireContext(), JoinActivity::class.java))
                            ChatMessage(cleanText, false)
                        } else {
                            // Erkennt die KI eine Trainings-Absicht? Dann Antwortrad einblenden
                            val dynamicOptions = mutableListOf<String>()
                            if (responseText.contains("Training", true) || responseText.contains("Plan", true)) {
                                dynamicOptions.add("Assistent starten")
                                dynamicOptions.add("Übungen zeigen")
                            }
                            
                            ChatMessage(responseText, false, options = dynamicOptions)
                        }
                    }
                }

                messages.add(aiMsg)
                saveMessageToDb(aiMsg)
                chatAdapter.notifyDataSetChanged()
                rvChat.scrollToPosition(messages.size - 1)
            } catch (e: Exception) {
                // Fallback bei Absturz
                val errorMsg = ChatMessage("Ups, da ist was schiefgelaufen. Versuchen wir es lokal weiter?", false, options = listOf("Neu starten"))
                messages.add(errorMsg)
                chatAdapter.notifyDataSetChanged()
            }
        }
    }

    private fun showHistoryDialog() {
        lifecycleScope.launch {
            val user = currentUser ?: db.userDao().getCurrentUser() ?: return@launch
            val history = db.chatDao().getChatHistoryForUser(user.id).first()
            
            val dialog = BottomSheetDialog(requireContext())
            val view = layoutInflater.inflate(R.layout.bottom_chat_history_list, null)
            val rvHistory = view.findViewById<RecyclerView>(R.id.rvChatHistory)
            
            val sessions = history.map { sessionWithMsgs ->
                ChatSessionData(
                    id = sessionWithMsgs.session.id,
                    title = sessionWithMsgs.session.title,
                    messages = sessionWithMsgs.messages.map { msgEntity ->
                        ChatMessage(
                            text = msgEntity.text,
                            isUser = msgEntity.isUser,
                            imageUris = msgEntity.imageUris?.split("|")?.filter { it.isNotEmpty() }?.map { Uri.parse(it) } ?: emptyList(),
                            options = msgEntity.options?.split("|")?.filter { it.isNotEmpty() } ?: emptyList(),
                            timestamp = msgEntity.timestamp
                        )
                    }
                )
            }

            rvHistory.layoutManager = LinearLayoutManager(requireContext())
            rvHistory.adapter = HistoryAdapter(sessions) { selectedSession -> 
                loadChatSession(selectedSession)
                dialog.dismiss() 
            }
            view.findViewById<Button>(R.id.btnCloseHistory).setOnClickListener { dialog.dismiss() }
            dialog.setContentView(view)
            dialog.show()
        }
    }

    private fun loadChatSession(session: ChatSessionData) {
        activeSessionId = session.id
        messages.clear()
        messages.addAll(session.messages)
        
        // Initialisiere die KI-Sitzung mit der geladenen Historie für eine freie Konversation
        val history = session.messages.map { msg ->
            com.google.ai.client.generativeai.type.content(if (msg.isUser) "user" else "model") {
                text(msg.text)
            }
        }
        crownBot.clearSession()
        lifecycleScope.launch {
            // Die nächste Nachricht wird die Historie beim ersten Senden mitgeben
            // Oder wir könnten hier sendMessage mit leerem Prompt triggern, 
            // aber besser wir übergeben die Historie beim nächsten echten sendMessage.
        }

        chatAdapter.notifyDataSetChanged()
        onChatStarted()
        rvChat.scrollToPosition(messages.size - 1)
        Toast.makeText(requireContext(), "Chat geladen", Toast.LENGTH_SHORT).show()
    }

    private fun updateSendButtonState() {
        val hasText = etChatMessage.text.toString().trim().isNotEmpty()
        val hasImages = selectedImages.isNotEmpty()
        btnMic.isVisible = !(hasText || hasImages)
        btnSend.isVisible = (hasText || hasImages)
    }

    private fun startSpeechToText() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
        }
        try {
            speechLauncher.launch(intent)
        } catch (_: Exception) {
        }
    }
}