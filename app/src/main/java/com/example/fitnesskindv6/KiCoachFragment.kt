package com.example.fitnesskindv6

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.fitnesskindv6.ai.CrownBotConnectionDialogHelper
import com.example.fitnesskindv6.ai.CrownBotConnectionMode
import com.example.fitnesskindv6.ai.CrownBotConnectionStore
import com.example.fitnesskindv6.ai.CrownbotClient
import com.example.fitnesskindv6.ai.NotificationHelper
import com.google.android.gms.location.LocationServices
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class KiCoachFragment : Fragment() {

    private lateinit var etChatMessage: EditText
    private lateinit var btnAttach: ImageButton
    private lateinit var btnSendMessage: ImageButton
    private lateinit var btnKiSettings: ImageButton
    private lateinit var btnDeleteChatHeader: ImageButton
    private lateinit var rvChat: RecyclerView
    private lateinit var llImagePreview: LinearLayout
    private lateinit var svImagePreview: View
    private lateinit var welcomeContainer: View
    private lateinit var tvCurrentModelName: TextView

    private lateinit var inputArea: View
    private lateinit var layoutInput: View
    private lateinit var selectionArea: View
    private lateinit var btnCopyMessage: ImageButton
    private lateinit var btnShareMessage: ImageButton
    private lateinit var btnRegenerateMessage: ImageButton

    private var voiceRecorder: ChatMediaHelper.VoiceRecorderController? = null

    private val messages = mutableListOf<ChatMessage>()
    private lateinit var chatAdapter: ChatAdapter
    private val selectedAttachments = mutableListOf<Pair<Uri, String>>() // (persisted file URI, mime)

    // Room Database
    private val db by lazy { AppDatabase.getDatabase(requireContext()) }
    private var currentUser: User? = null
    private var activeSessionId: Long = -1L

    private var currentAiModel: String = "gemini-2.0-flash"
    private var currentResponseStyle: String = "ausgewogen"
    private var useFitnessContext: Boolean = true
    private var selectedMessageForAction: ChatMessage? = null
    private var hasProactiveGreetingBeenShown = false

    private lateinit var crownBot: CrownbotClient

    private val prefs by lazy {
        requireContext().getSharedPreferences("crownbot_settings", Context.MODE_PRIVATE)
    }

    private val workspaceListener = object : CrownbotClient.WorkspaceListener {
        override fun onStateUpdate(category: String, value: String) {
            Log.d("Crownbot", "Workspace State Update: $category = $value")
        }

        override fun onStartStep(step: String) {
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
            Log.d("Crownbot", "Suggested Options: $options")
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val notificationsGranted = permissions[Manifest.permission.POST_NOTIFICATIONS] ?: false
        val locationGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] ?: false

        if (!notificationsGranted) {
            Toast.makeText(requireContext(), "Benachrichtigungen sind deaktiviert.", Toast.LENGTH_SHORT).show()
        }
        if (!locationGranted) {
            Log.d("KiCoachFragment", "Standortzugriff abgelehnt. Studio-Suche eingeschränkt.")
        }
    }

    private val micPermissionLauncher: androidx.activity.result.ActivityResultLauncher<String> =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                val permanentlyDenied = !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)
                val hostActivity = activity as? androidx.appcompat.app.AppCompatActivity
                if (hostActivity != null) {
                    ChatMediaHelper.showMicPermissionDeniedDialog(hostActivity, permanentlyDenied) {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                } else {
                    Toast.makeText(requireContext(), "Mikrofon-Berechtigung wird für Sprachnachrichten benötigt.", Toast.LENGTH_LONG).show()
                }
            } else {
                Toast.makeText(requireContext(), "Mikrofon freigegeben – tippen oder gedrückt halten zum Aufnehmen", Toast.LENGTH_SHORT).show()
            }
        }

    private val pickMediaLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val pickedUris = mutableListOf<Uri>()
            if (data?.clipData != null) {
                val count = data.clipData!!.itemCount
                for (i in 0 until minOf(count, 5)) {
                    pickedUris.add(data.clipData!!.getItemAt(i).uri)
                }
            } else if (data?.data != null) {
                pickedUris.add(data.data!!)
            }
            if (pickedUris.isNotEmpty()) {
                lifecycleScope.launch {
                    for (uri in pickedUris) {
                        if (selectedAttachments.size >= 5) break
                        val persisted = persistAttachmentLocally(uri)
                        if (persisted != null) {
                            selectedAttachments.add(persisted)
                        }
                    }
                    rebuildAttachmentPreview()
                    updateSendButtonState()
                }
            }
        }
    }

    private suspend fun persistAttachmentLocally(sourceUri: Uri): Pair<Uri, String>? = withContext(Dispatchers.IO) {
        try {
            val ctx = context ?: return@withContext null
            val (mime, ext) = ChatMediaHelper.resolveMimeAndExt(ctx, sourceUri)
            val dir = File(ctx.filesDir, "crownbot_media").apply { mkdirs() }
            val outFile = File(dir, "cb_${System.currentTimeMillis()}_${(1000..9999).random()}.$ext")
            ctx.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null
            Uri.fromFile(outFile) to mime
        } catch (e: Exception) {
            Log.e("KiCoachFragment", "Medien-Kopie fehlgeschlagen: ${e.message}")
            null
        }
    }

    private fun rebuildAttachmentPreview() {
        llImagePreview.removeAllViews()
        svImagePreview.isVisible = selectedAttachments.isNotEmpty()
        val density = resources.displayMetrics.density
        val sizePx = (68 * density).toInt()
        val marginPx = (6 * density).toInt()

        selectedAttachments.forEachIndexed { index, (uri, mime) ->
            val container = FrameLayout(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams(sizePx, sizePx).apply {
                    setMargins(marginPx, 0, marginPx, 0)
                }
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#1F2937"))
                    cornerRadius = 10f * density
                }
                clipToOutline = true
            }

            if (mime == "application/pdf") {
                val tvPdf = TextView(requireContext()).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                    gravity = Gravity.CENTER
                    text = "📄\nPDF"
                    textSize = 12f
                    setTextColor(Color.WHITE)
                }
                container.addView(tvPdf)
            } else if (mime.startsWith("video/")) {
                val tvVid = TextView(requireContext()).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                    gravity = Gravity.CENTER
                    text = "▶\nVideo"
                    textSize = 12f
                    setTextColor(Color.WHITE)
                }
                container.addView(tvVid)
            } else {
                val iv = ImageView(requireContext()).apply {
                    layoutParams = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    setImageURI(uri)
                }
                container.addView(iv)
            }

            val removeBtn = TextView(requireContext()).apply {
                val btnSize = (22 * density).toInt()
                layoutParams = FrameLayout.LayoutParams(btnSize, btnSize).apply {
                    gravity = Gravity.TOP or Gravity.END
                    setMargins(0, (2 * density).toInt(), (2 * density).toInt(), 0)
                }
                text = "✕"
                textSize = 11f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#CCDC2626"))
                }
                setOnClickListener {
                    if (index in selectedAttachments.indices) {
                        selectedAttachments.removeAt(index)
                        rebuildAttachmentPreview()
                        updateSendButtonState()
                    }
                }
            }
            container.addView(removeBtn)
            llImagePreview.addView(container)
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.fragment_ki_coach, container, false)

        etChatMessage = view.findViewById(R.id.etChatMessage)
        btnAttach = view.findViewById(R.id.btnAttach)
        btnSendMessage = view.findViewById(R.id.btnSendMessage)
        btnKiSettings = view.findViewById(R.id.btnKiSettings)
        btnDeleteChatHeader = view.findViewById(R.id.btnDeleteChat)
        rvChat = view.findViewById(R.id.rvChat)
        llImagePreview = view.findViewById(R.id.llImagePreview)
        svImagePreview = view.findViewById(R.id.svImagePreview)
        welcomeContainer = view.findViewById(R.id.welcomeContainer)
        tvCurrentModelName = view.findViewById(R.id.tvCurrentModelName)

        inputArea = view.findViewById(R.id.inputArea)
        layoutInput = view.findViewById(R.id.layoutInput)
        selectionArea = view.findViewById(R.id.selectionArea)
        btnCopyMessage = view.findViewById(R.id.btnCopyMessage)
        btnShareMessage = view.findViewById(R.id.btnShareMessage)
        btnRegenerateMessage = view.findViewById(R.id.btnRegenerateMessage)

        // Gespeicherte Crownbot-Einstellungen laden
        currentAiModel = prefs.getString("ai_model", "gemini-2.0-flash") ?: "gemini-2.0-flash"
        currentResponseStyle = prefs.getString("response_style", "ausgewogen") ?: "ausgewogen"
        useFitnessContext = prefs.getBoolean("use_fitness_context", true)

        val apiKey = getString(R.string.gemini_api_key)
        crownBot = CrownbotClient(apiKey, db, requireContext().applicationContext).apply {
            setWorkspaceListener(workspaceListener)
            updateModel(currentAiModel)
            updatePreferences(currentResponseStyle, useFitnessContext)
        }
        lifecycleScope.launch { crownBot.refreshCloudConfig() }

        updateModelLabel()

        chatAdapter = ChatAdapter(
            messages,
            { optionText -> handleOptionClick(optionText) },
            { message -> showSelectionHotbar(message) }
        )
        rvChat.layoutManager = LinearLayoutManager(requireContext()).apply { stackFromEnd = true }
        rvChat.adapter = chatAdapter

        // Live-Sprachnachrichten-Controller (identisch zu Direkt- & Gruppenchats)
        val layoutVoiceRecorder: View = view.findViewById(R.id.layoutVoiceRecorder)
        val voiceWaveformView: VoiceWaveformView = view.findViewById(R.id.voiceWaveformView)
        val tvVoiceDuration: TextView = view.findViewById(R.id.tvVoiceDuration)
        val tvVoiceHint: TextView = view.findViewById(R.id.tvVoiceHint)
        val btnVoiceTrash: View = view.findViewById(R.id.btnVoiceTrash)
        val btnVoiceSendLocked: View = view.findViewById(R.id.btnVoiceSendLocked)

        voiceRecorder = ChatMediaHelper.VoiceRecorderController(
            context = requireContext(),
            inputRow = layoutInput,
            recorderBar = layoutVoiceRecorder,
            waveformView = voiceWaveformView,
            tvDuration = tvVoiceDuration,
            tvHint = tvVoiceHint,
            btnTrash = btnVoiceTrash,
            btnSendLocked = btnVoiceSendLocked,
            hasRecordPermission = {
                ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            },
            requestRecordPermission = {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            onAudioRecorded = { file, durationMs ->
                handleRecordedVoiceMessage(file, durationMs)
            }
        )
        voiceRecorder?.attachToMicButton(btnSendMessage) {
            etChatMessage.text.isNullOrBlank() && selectedAttachments.isEmpty()
        }

        // Load Current User from DB
        lifecycleScope.launch {
            currentUser = db.userDao().getCurrentUser()
            val name = currentUser?.view_username ?: "Sportler"
            view.findViewById<TextView>(R.id.tvKiGreeting).text = "Hallo $name! Ich bin CrownBot."

            val incomingVitalPrompt = arguments?.getString("EXTRA_CROWNBOT_PROMPT")?.trim().orEmpty()
            if (incomingVitalPrompt.isNotEmpty()) {
                arguments?.remove("EXTRA_CROWNBOT_PROMPT")
                hasProactiveGreetingBeenShown = true
                sendMessage(incomingVitalPrompt)
            } else if (messages.isEmpty()) {
                if (currentUser?.isMember == false) {
                    val onboardingMsg = ChatMessage(
                        "Willkommen bei FitnessKind! Ich bin CrownBot. " +
                            "Als Interessent kannst du dich hier umschauen. Möchtest du Teil unserer Community werden " +
                            "und alle Features freischalten? Schreib einfach 'Anmelden'!",
                        false
                    )
                    messages.add(onboardingMsg)
                    chatAdapter.notifyDataSetChanged()
                    onChatStarted()
                } else {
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

        // Medien-Plus (Bilder, Videos, PDFs wie in Direkt-/Gruppenchat)
        btnAttach.setOnClickListener {
            val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*", "application/pdf"))
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
            pickMediaLauncher.launch(intent)
        }

        // Dynamischer Senden / Mikrofon Button (identisch zu Direkt-/Gruppenchat)
        btnSendMessage.setOnClickListener {
            val hasPayload = etChatMessage.text.toString().trim().isNotEmpty() || selectedAttachments.isNotEmpty()
            if (hasPayload) {
                sendMessage(etChatMessage.text.toString().trim())
            } else {
                voiceRecorder?.startLockedRecording()
            }
        }

        // Zahnrad neben Mülleimer -> Crownbot Einstellungen (inkl. Verlauf laden)
        btnKiSettings.setOnClickListener { showCrownbotSettings() }
        btnDeleteChatHeader.setOnClickListener { showDeleteConfirmationDialog() }

        view.findViewById<View>(R.id.btnModelSwitcher).setOnClickListener {
            showConnectionModeDialog()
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

        updateSendButtonState()
        checkNotificationPermission()
        setupSuggestions(view)
        return view
    }

    override fun onResume() {
        super.onResume()
        if (::crownBot.isInitialized) {
            crownBot.reloadConnectionSettings()
            updateModelLabel()
        }
    }

    override fun onDestroyView() {
        voiceRecorder?.cancelRecording()
        voiceRecorder = null
        if (::chatAdapter.isInitialized) chatAdapter.release()
        super.onDestroyView()
    }

    private fun updateModelLabel() {
        val cfg = CrownBotConnectionStore.load(requireContext())
        tvCurrentModelName.text = cfg.headerLabel
    }

    private fun showConnectionModeDialog() {
        CrownBotConnectionDialogHelper.show(
            context = requireContext(),
            lifecycleScope = viewLifecycleOwner.lifecycleScope,
            crownbotClient = crownBot
        ) { updated ->
            updateModelLabel()
            Toast.makeText(requireContext(), "CrownBot Modus: ${updated.mode.displayName}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun responseStyleLabel(key: String): String = when (key) {
        "kompakt" -> "Kompakt"
        "ausfuehrlich" -> "Ausführlich"
        "coach" -> "Strenger Coach"
        else -> "Ausgewogen"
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
        val sendIntent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, text)
            type = "text/plain"
        }
        startActivity(Intent.createChooser(sendIntent, null))
    }

    private fun checkNotificationPermission() {
        val permissions = mutableListOf<String>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (requireContext().checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permissions.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        if (requireContext().checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }

        if (permissions.isNotEmpty()) {
            requestPermissionLauncher.launch(permissions.toTypedArray())
        }
    }

    private fun showCrownbotSettings() {
        val dialog = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_ki_settings_menu, null)

        val optNewChat = view.findViewById<TextView>(R.id.kiOptionNewChat)
        val optHistory = view.findViewById<TextView>(R.id.kiOptionHistory)
        val optConnectionMode = view.findViewById<TextView>(R.id.kiOptionConnectionMode)
        val optChangeModel = view.findViewById<TextView>(R.id.kiOptionChangeModel)
        val optStyle = view.findViewById<TextView>(R.id.kiOptionResponseStyle)
        val switchContext = view.findViewById<SwitchCompat>(R.id.switchKiFitnessContext)
        val optDeleteChat = view.findViewById<TextView>(R.id.kiOptionDeleteChat)
        val optClearAll = view.findViewById<TextView>(R.id.kiOptionClearAllHistory)
        val btnClose = view.findViewById<ImageButton>(R.id.btnCloseKiSettings)

        val cfg = CrownBotConnectionStore.load(requireContext())
        optConnectionMode.text = if (cfg.mode == CrownBotConnectionMode.LOCAL_DEVICE) {
            "Verbindung: Lokal (nur dieses Gerät)"
        } else {
            "Verbindung: InternCloud"
        }
        val modelDisplay = if (currentAiModel == "gemini-2.0-flash-lite") "Gemini 2.0 Flash Lite" else "Gemini 2.0 Flash"
        optChangeModel.text = "InternCloud Modell ($modelDisplay)"
        optStyle.text = "Antwortstil: ${responseStyleLabel(currentResponseStyle)}"
        switchContext.isChecked = useFitnessContext

        // Anzahl gespeicherter Verläufe direkt anzeigen
        lifecycleScope.launch {
            val user = currentUser ?: db.userDao().getCurrentUser()
            if (user != null) {
                val count = db.chatDao().getChatHistoryForUser(user.id).first().size
                optHistory.text = if (count > 0) "Chat-Verlauf laden ($count)" else "Chat-Verlauf laden"
            }
        }

        optNewChat.setOnClickListener {
            startNewChat()
            dialog.dismiss()
        }

        optHistory.setOnClickListener {
            dialog.dismiss()
            showHistoryDialog()
        }

        optConnectionMode.setOnClickListener {
            dialog.dismiss()
            showConnectionModeDialog()
        }

        optChangeModel.setOnClickListener {
            dialog.dismiss()
            showModelSwitcherDialog()
        }

        optStyle.setOnClickListener {
            dialog.dismiss()
            showResponseStyleDialog()
        }

        switchContext.setOnCheckedChangeListener { _, isChecked ->
            useFitnessContext = isChecked
            prefs.edit().putBoolean("use_fitness_context", isChecked).apply()
            crownBot.updatePreferences(currentResponseStyle, useFitnessContext)
            Toast.makeText(
                requireContext(),
                if (isChecked) "Fitness- & Vital-Kontext aktiviert" else "Fitness- & Vital-Kontext deaktiviert",
                Toast.LENGTH_SHORT
            ).show()
        }

        optDeleteChat.setOnClickListener {
            dialog.dismiss()
            showDeleteConfirmationDialog()
        }

        optClearAll.setOnClickListener {
            dialog.dismiss()
            showClearAllHistoryDialog()
        }

        btnClose.setOnClickListener { dialog.dismiss() }

        dialog.setContentView(view)
        dialog.show()
    }

    private fun showResponseStyleDialog() {
        val keys = arrayOf("kompakt", "ausgewogen", "ausfuehrlich", "coach")
        val labels = arrayOf(
            "Kompakt (kurz & knapp)",
            "Ausgewogen (Standard)",
            "Ausführlich (detaillierte Erklärungen)",
            "Strenger Coach (direkt & motivierend)"
        )
        val checkedIdx = keys.indexOf(currentResponseStyle).coerceAtLeast(0)
        AlertDialog.Builder(requireContext(), R.style.CustomAlertDialog)
            .setTitle("CrownBot Antwortstil")
            .setSingleChoiceItems(labels, checkedIdx) { dlg, which ->
                currentResponseStyle = keys[which]
                prefs.edit().putString("response_style", currentResponseStyle).apply()
                crownBot.updatePreferences(currentResponseStyle, useFitnessContext)
                Toast.makeText(requireContext(), "Antwortstil: ${responseStyleLabel(currentResponseStyle)}", Toast.LENGTH_SHORT).show()
                dlg.dismiss()
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun showCleanConfirmBottomSheet(
        title: String,
        message: String,
        confirmLabel: String,
        onConfirm: () -> Unit
    ) {
        val ctx = requireContext()
        val dialog = BottomSheetDialog(ctx)
        val density = ctx.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_bottom_sheet)
            setPadding(dp(20), dp(16), dp(20), dp(24))
        }
        val handle = View(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(4)).apply {
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(16)
            }
            setBackgroundColor(android.graphics.Color.parseColor("#52525B"))
        }
        val tvTitle = TextView(ctx).apply {
            text = title
            textSize = 19f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(android.graphics.Color.WHITE)
            setPadding(0, 0, 0, dp(8))
        }
        val tvMessage = TextView(ctx).apply {
            text = message
            textSize = 14f
            setTextColor(android.graphics.Color.parseColor("#D4D4D8"))
            setPadding(0, 0, 0, dp(20))
        }
        val btnRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val btnCancel = Button(ctx).apply {
            text = "Abbrechen"
            isAllCaps = false
            setTextColor(android.graphics.Color.WHITE)
            backgroundTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#3F3F46"))
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(8) }
            setOnClickListener { dialog.dismiss() }
        }
        val btnConfirm = Button(ctx).apply {
            text = confirmLabel
            isAllCaps = false
            setTextColor(android.graphics.Color.WHITE)
            backgroundTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#DC2626"))
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(8) }
            setOnClickListener {
                dialog.dismiss()
                onConfirm()
            }
        }
        btnRow.addView(btnCancel)
        btnRow.addView(btnConfirm)
        root.addView(handle)
        root.addView(tvTitle)
        root.addView(tvMessage)
        root.addView(btnRow)

        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val nav = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars())
            v.setPadding(dp(20), dp(16), dp(20), dp(24) + nav.bottom)
            insets
        }
        dialog.setContentView(root)
        dialog.setOnShowListener {
            dialog.behavior.state = com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
            dialog.behavior.skipCollapsed = true
        }
        dialog.show()
    }

    private fun showClearAllHistoryDialog() {
        showCleanConfirmBottomSheet(
            title = "Gesamten Verlauf löschen?",
            message = "Alle gespeicherten CrownBot-Chats auf diesem Gerät werden unwiderruflich entfernt.",
            confirmLabel = "Löschen"
        ) {
            lifecycleScope.launch {
                val user = currentUser ?: db.userDao().getCurrentUser() ?: return@launch
                db.chatDao().deleteAllSessionsForUser(user.id)
                startNewChat(showToast = false)
                Toast.makeText(requireContext(), "Gesamter Chat-Verlauf gelöscht", Toast.LENGTH_SHORT).show()
            }
        }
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
                prefs.edit().putString("ai_model", currentAiModel).apply()
                crownBot.updateModel(currentAiModel)
            }

            updateModelLabel()
            val displayName = if (selectedId == R.id.rbModelFlash) "Gemini 2.0 Flash" else "Gemini 2.0 Flash Lite"
            Toast.makeText(requireContext(), "$displayName aktiviert", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun showDeleteConfirmationDialog() {
        showCleanConfirmBottomSheet(
            title = "Aktuellen Chat löschen?",
            message = "Möchtest du den aktuellen Chat tatsächlich löschen?",
            confirmLabel = "Löschen"
        ) {
            lifecycleScope.launch {
                if (activeSessionId != -1L) {
                    db.chatDao().deleteSession(activeSessionId)
                    activeSessionId = -1L
                }
                messages.clear()
                crownBot.clearSession()
                chatAdapter.notifyDataSetChanged()
                welcomeContainer.isVisible = true
                rvChat.isVisible = false
                Toast.makeText(requireContext(), "Chat gelöscht", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setupSuggestions(view: View) {
        val suggestionButtons = listOf(
            R.id.btnSuggest1 to "Analysiere meine echten Vitalwerte und gib mir Tipps fuer einen gesunden Lebensstil",
            R.id.btnSuggest2 to "Trainingsplan erstellen",
            R.id.btnSuggest3 to "Ziele setzen",
            R.id.btnSuggest4 to "Hilf mir, meine Regeneration und meinen Schlaf zu verbessern",
            R.id.btnSuggest5 to "Gib mir Ernährungs-Tipps"
        )
        for ((id, text) in suggestionButtons) {
            view.findViewById<Button>(id).setOnClickListener { sendMessage(text) }
        }
    }

    private fun handleOptionClick(optionText: String) {
        sendMessage(optionText)
    }

    private fun onChatStarted() {
        welcomeContainer.isVisible = false
        rvChat.isVisible = true
    }

    private fun startNewChat(showToast: Boolean = true) {
        activeSessionId = -1L
        messages.clear()
        crownBot.clearSession()
        chatAdapter.notifyDataSetChanged()
        welcomeContainer.isVisible = true
        rvChat.isVisible = false
        etChatMessage.setText("")
        selectedAttachments.clear()
        rebuildAttachmentPreview()
        updateSendButtonState()
        if (showToast) {
            Toast.makeText(requireContext(), "Neuer Chat gestartet", Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleRecordedVoiceMessage(tempFile: File, durationMs: Long) {
        lifecycleScope.launch {
            val savedFile = withContext(Dispatchers.IO) {
                try {
                    val dir = File(requireContext().filesDir, "crownbot_audio").apply { mkdirs() }
                    val target = File(dir, "cb_voice_${System.currentTimeMillis()}.m4a")
                    tempFile.copyTo(target, overwrite = true)
                    try { tempFile.delete() } catch (_: Exception) {}
                    target
                } catch (e: Exception) {
                    Log.e("KiCoachFragment", "Audio-Speicherung fehlgeschlagen: ${e.message}")
                    tempFile
                }
            }

            onChatStarted()
            val voiceMsg = ChatMessage(
                text = "",
                isUser = true,
                audioUrl = Uri.fromFile(savedFile).toString(),
                audioDurationMs = durationMs,
                mediaMime = "audio/mp4"
            )
            messages.add(voiceMsg)
            saveMessageToDb(voiceMsg)
            chatAdapter.notifyDataSetChanged()
            rvChat.scrollToPosition(messages.size - 1)

            val audioBytes = withContext(Dispatchers.IO) {
                runCatching { savedFile.readBytes() }.getOrNull()
            }
            if (audioBytes != null && audioBytes.isNotEmpty() && audioBytes.size <= 15 * 1024 * 1024) {
                generateAiResponse("", listOf("audio/mp4" to audioBytes))
            } else {
                generateAiResponse("Der Nutzer hat eine Sprachnachricht gesendet.")
            }
        }
    }

    private fun sendMessage(text: String) {
        if (text.isEmpty() && selectedAttachments.isEmpty()) return

        val attachmentsCopy = ArrayList(selectedAttachments)
        val uris = attachmentsCopy.map { it.first }
        val primaryMime = attachmentsCopy.firstOrNull()?.second ?: ""

        onChatStarted()
        val userMsg = ChatMessage(
            text = text,
            isUser = true,
            imageUris = uris,
            mediaMime = primaryMime,
            localMediaUri = uris.firstOrNull()?.toString() ?: ""
        )
        messages.add(userMsg)
        saveMessageToDb(userMsg)

        etChatMessage.setText("")
        selectedAttachments.clear()
        rebuildAttachmentPreview()
        updateSendButtonState()
        chatAdapter.notifyDataSetChanged()
        rvChat.scrollToPosition(messages.size - 1)

        lifecycleScope.launch {
            val blobs = withContext(Dispatchers.IO) {
                val out = mutableListOf<Pair<String, ByteArray>>()
                for ((uri, mime) in attachmentsCopy) {
                    try {
                        val bytes = requireContext().contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        if (bytes != null && bytes.isNotEmpty() && bytes.size <= 12 * 1024 * 1024) {
                            out.add(mime.ifBlank { "image/jpeg" } to bytes)
                        }
                    } catch (e: Exception) {
                        Log.e("KiCoachFragment", "Anhang lesen fehlgeschlagen: ${e.message}")
                    }
                }
                out
            }
            generateAiResponse(text, blobs)
        }
    }

    private suspend fun getCurrentLocation(): android.location.Location? {
        return try {
            val fusedLocationProviderClient = LocationServices.getFusedLocationProviderClient(requireActivity())
            fusedLocationProviderClient.lastLocation.await()
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun saveMessageToDb(msg: ChatMessage) {
        lifecycleScope.launch {
            val user = currentUser ?: db.userDao().getCurrentUser() ?: return@launch
            currentUser = user

            if (activeSessionId == -1L) {
                val rawTitle = when {
                    msg.text.isNotBlank() -> msg.text.trim()
                    msg.audioUrl.isNotBlank() -> "Sprachnachricht"
                    msg.mediaMime == "application/pdf" -> "PDF-Analyse"
                    msg.mediaMime.startsWith("video/") -> "Video-Analyse"
                    msg.imageUris.isNotEmpty() -> "Bild-Analyse"
                    else -> "CrownBot Chat"
                }
                val title = if (rawTitle.length > 36) rawTitle.take(36) + "…" else rawTitle
                activeSessionId = db.chatDao().insertSession(ChatSessionEntity(userId = user.id, title = title))
            }

            db.chatDao().insertMessage(
                ChatMessageEntity(
                    sessionId = activeSessionId,
                    text = msg.text,
                    isUser = msg.isUser,
                    imageUris = msg.imageUris.joinToString("|") { it.toString() },
                    options = msg.options.joinToString("|"),
                    timestamp = msg.timestamp,
                    audioUrl = msg.audioUrl,
                    audioDurationMs = msg.audioDurationMs,
                    mediaMime = msg.mediaMime
                )
            )

            // Cloud Sync (Firestore) – im Lokal-Modus strikt deaktiviert (nur lokales Gerät)
            val connectionMode = CrownBotConnectionStore.load(requireContext()).mode
            if (connectionMode != CrownBotConnectionMode.LOCAL_DEVICE) {
                val firestore = Firebase.firestore
                val cloudMsg = hashMapOf(
                    "text" to msg.text,
                    "isUser" to msg.isUser,
                    "sender" to if (msg.isUser) user.save_username else "CrownBot",
                    "mode" to connectionMode.key,
                    "timestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
                    "sessionId" to activeSessionId.toString(),
                    "hasAudio" to msg.audioUrl.isNotBlank(),
                    "mediaMime" to msg.mediaMime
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
    }

    private fun generateAiResponse(
        userInput: String,
        mediaAttachments: List<Pair<String, ByteArray>> = emptyList()
    ) {
        if (currentUser?.isAdmin == true && userInput.equals("Settings", ignoreCase = true)) {
            startActivity(Intent(requireContext(), AdminSettingsActivity::class.java))
            return
        }
        lifecycleScope.launch {
            try {
                val history = messages.dropLast(1).mapNotNull { msg ->
                    val histText = msg.text.ifBlank {
                        when {
                            msg.audioUrl.isNotBlank() -> "[Sprachnachricht]"
                            msg.imageUris.isNotEmpty() -> "[Medienanhang]"
                            else -> ""
                        }
                    }
                    if (histText.isBlank()) null
                    else com.google.ai.client.generativeai.type.content(if (msg.isUser) "user" else "model") {
                        text(histText)
                    }
                }

                val location = getCurrentLocation()
                val responseText = crownBot.sendMessage(
                    prompt = userInput,
                    history = history,
                    userLat = location?.latitude,
                    userLon = location?.longitude,
                    mediaAttachments = mediaAttachments
                )

                val aiMsg = when (responseText) {
                    "LIMIT_REACHED_ERROR", "BILLING_DEPLETED_ERROR" -> {
                        NotificationHelper.showLimitReachedNotification(requireContext(), currentUser?.uid ?: "")
                        ChatMessage(
                            CrownbotClient.USER_FRIENDLY_ERROR_TEXT,
                            false
                        )
                    }
                    else -> {
                        if (CrownBotConnectionStore.load(requireContext()).mode != CrownBotConnectionMode.LOCAL_DEVICE) {
                            currentUser?.uid?.let { uid ->
                                Firebase.firestore.collection("users").document(uid)
                                    .update("crownBotSessionsTotal", com.google.firebase.firestore.FieldValue.increment(1))
                            }
                        }

                        if (responseText.contains("REGISTER_TRIGGER_KW_ANMELDEN")) {
                            val cleanText = responseText.replace("REGISTER_TRIGGER_KW_ANMELDEN", "").trim()
                            startActivity(Intent(requireContext(), JoinActivity::class.java))
                            ChatMessage(cleanText, false)
                        } else {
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
            } catch (_: Exception) {
                val errorMsg = ChatMessage(
                    "Ups, da ist was schiefgelaufen. Versuchen wir es lokal weiter?",
                    false,
                    options = listOf("Neu starten")
                )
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
            val tvNoChats = view.findViewById<TextView>(R.id.tvNoChats)
            val btnClose = view.findViewById<ImageButton>(R.id.btnCloseHistory)

            val sessions = history.map { sessionWithMsgs ->
                ChatSessionData(
                    id = sessionWithMsgs.session.id,
                    title = sessionWithMsgs.session.title,
                    createdAt = sessionWithMsgs.session.createdAt,
                    messages = sessionWithMsgs.messages.sortedBy { it.timestamp }.map { msgEntity ->
                        val uris = msgEntity.imageUris?.split("|")?.filter { it.isNotEmpty() }?.map { Uri.parse(it) } ?: emptyList()
                        ChatMessage(
                            text = msgEntity.text,
                            isUser = msgEntity.isUser,
                            imageUris = uris,
                            options = msgEntity.options?.split("|")?.filter { it.isNotEmpty() } ?: emptyList(),
                            timestamp = msgEntity.timestamp,
                            audioUrl = msgEntity.audioUrl,
                            audioDurationMs = msgEntity.audioDurationMs,
                            mediaMime = msgEntity.mediaMime,
                            localMediaUri = uris.firstOrNull()?.toString() ?: ""
                        )
                    }
                )
            }.toMutableList()

            fun refreshHistoryList() {
                if (sessions.isEmpty()) {
                    tvNoChats.isVisible = true
                    rvHistory.isVisible = false
                } else {
                    tvNoChats.isVisible = false
                    rvHistory.isVisible = true
                }
            }

            rvHistory.layoutManager = LinearLayoutManager(requireContext())
            rvHistory.adapter = HistoryAdapter(
                sessions = sessions,
                onSessionClick = { selectedSession ->
                    loadChatSession(selectedSession)
                    dialog.dismiss()
                },
                onSessionDelete = { toDelete ->
                    AlertDialog.Builder(requireContext(), R.style.CustomAlertDialog)
                        .setTitle("Chat löschen?")
                        .setMessage("Möchtest du „${toDelete.title}“ aus dem Verlauf entfernen?")
                        .setPositiveButton("Löschen") { _, _ ->
                            lifecycleScope.launch {
                                db.chatDao().deleteSession(toDelete.id)
                                val idx = sessions.indexOfFirst { it.id == toDelete.id }
                                if (idx >= 0) {
                                    sessions.removeAt(idx)
                                    rvHistory.adapter?.notifyItemRemoved(idx)
                                    refreshHistoryList()
                                }
                                if (activeSessionId == toDelete.id) {
                                    startNewChat(showToast = false)
                                }
                            }
                        }
                        .setNegativeButton("Abbrechen", null)
                        .show()
                }
            )
            refreshHistoryList()
            btnClose.setOnClickListener { dialog.dismiss() }
            dialog.setContentView(view)
            dialog.show()
        }
    }

    private fun loadChatSession(session: ChatSessionData) {
        activeSessionId = session.id
        messages.clear()
        messages.addAll(session.messages)
        crownBot.clearSession()
        chatAdapter.notifyDataSetChanged()
        onChatStarted()
        if (messages.isNotEmpty()) {
            rvChat.scrollToPosition(messages.size - 1)
        }
        Toast.makeText(requireContext(), "Chat-Verlauf geladen", Toast.LENGTH_SHORT).show()
    }

    private fun updateSendButtonState() {
        val hasPayload = etChatMessage.text.toString().trim().isNotEmpty() || selectedAttachments.isNotEmpty()
        btnSendMessage.setImageResource(if (hasPayload) R.drawable.ic_send else R.drawable.ic_mic_white)
        btnSendMessage.contentDescription = if (hasPayload) "Nachricht senden" else "Sprachnachricht aufnehmen"
    }
}
