package com.example.fitnesskindv6

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton

class BitMeChatAssistantActivity : AppCompatActivity() {

    // ---------------------------------------------------------------------
    // Views (IDs unverändert)
    // ---------------------------------------------------------------------
    private lateinit var btnBack: ImageButton
    private lateinit var btnGallery: ImageButton
    private lateinit var rvChat: RecyclerView
    private lateinit var optionsContainer: RecyclerView // Als RecyclerView definiert
    private lateinit var assistantMainContent: View
    private lateinit var photoSelectionScreen: View
    private lateinit var btnPhotoBack: ImageButton
    private lateinit var ivSelectedPhoto: ImageView
    private lateinit var btnClearChat: ImageButton
    private lateinit var tvAssistantGreeting: TextView
    private lateinit var assistantGreetingBox: View
    private lateinit var btnTaskbarBack: MaterialButton
    private lateinit var btnTaskbarFinish: MaterialButton
    private lateinit var btnTaskbarSave: MaterialButton
    private lateinit var btnToggleOptions: com.google.android.material.floatingactionbutton.FloatingActionButton
    private lateinit var optionsDimmer: View

    private var isOptionsVisible = false
    private var lastSnappedPosition = -1
    private val snapHelper = LinearSnapHelper()

    private var currentOnBack: (() -> Unit)? = null

    private val messages = mutableListOf<ChatMessage>()
    private lateinit var chatAdapter: ChatAdapter

    private var bitMeConfig = BitMeConfiguration()
    private var baselineConfig: BitMeConfiguration? = null
    private var selectedBitmap: Bitmap? = null

    // ---------------------------------------------------------------------
    // Datenmodelle für den Gesprächsablauf
    // ---------------------------------------------------------------------

    /** Hauptkategorien im Menü. label = Button-Text, title = Name in der Zusammenfassung. */
    private enum class Category(val label: String, val title: String) {
        HAIR("✂️ 1 Frisur", "Frisur"),
        SKIN("🎨 2 Hautfarbe & Kopf", "Haut & Kopf"),
        EYES("👁️ 3 Augen & Gesicht", "Gesicht"),
        TOP("👕 4 Oberkörper", "Oberkörper"),
        BOTTOM("👖 5 Hose", "Hose"),
        SHOES("👟 6 Schuhe", "Schuhe"),
        ACCESSORY("💍 7 Accessoires", "Accessoires")
    }

    /** Wo am Körper sitzt es? Das ist die erste Frage bei Accessoires. */
    private enum class Zone(val label: String, val items: List<String>) {
        HEAD("🧢 Kopf", listOf("Brille", "Kopfbedeckung", "Kopfhörer", "Haargummi")),
        FACE("👂 Ohren & Gesicht", listOf("Ohrringe", "Piercing")),
        NECK("📿 Hals & Nacken", listOf("Kette", "Handtuch")),
        HANDS("✋ Hände & Handgelenke", listOf("Uhr", "Armband", "Schweißband", "Ringe", "Handschuhe")),
        CARRY("🎒 Tragen & Halten", listOf("Rucksack", "Sporttasche", "Trinkflasche"))
    }

    /** Eine Antwortmöglichkeit: Text + was beim Antippen passiert. */
    private class Option(
        val label: String,
        val echoAsUserMessage: Boolean = true,
        val onSelect: () -> Unit
    )

    /**
     * Ein Frage-Schritt. options == null bedeutet: Schritt überspringen
     * (z. B. "offen/geschlossen" nur bei Jacke und Hemd).
     */
    private class Step(
        val key: String,
        val question: (Map<String, String>) -> String,
        val options: (Map<String, String>) -> List<String>?
    )

    /** Eine Kette von Schritten; onDone bekommt alle Antworten (key -> Auswahl). */
    private class Flow(
        val steps: List<Step>,
        val tag: Category? = null,
        val onDone: (Map<String, String>) -> Unit
    )

    /** Ein platziertes Accessoire. slots = belegte Körperstellen (für Konflikte/Ersetzen). */
    private class Placed(val item: String, val desc: String, val slots: List<String>)

    private fun fixedStep(key: String, question: String, options: List<String>) =
        Step(key, { _ -> question }, { _ -> options })

    private fun step(
        key: String,
        question: (Map<String, String>) -> String,
        options: (Map<String, String>) -> List<String>?
    ) = Step(key, question, options)

    // ---------------------------------------------------------------------
    // Auswahllisten
    // ---------------------------------------------------------------------
    private val backLabel = "zurück, zeig mir die vorherige Liste"
    private val paletteLabel = "öffne die Farbpalette"

    private val hairColors = linkedMapOf(
        "Blond" to 0xFFFDD835.toInt(),
        "Brünett" to 0xFF4E342E.toInt(),
        "Schwarz" to 0xFF212121.toInt(),
        "Weiß" to 0xFFFFFFFF.toInt(),
        "Rot" to 0xFFBF360C.toInt(),
        "Blau" to 0xFF2196F3.toInt(),
        "Grün" to 0xFF4CAF50.toInt(),
        "Pink" to 0xFFE91E63.toInt()
    )
    private val hairLengthRes = mapOf(
        "Kurz" to R.drawable.bitme_hair_short,
        "Mittel" to R.drawable.bitme_hair_1,
        "Lang" to R.drawable.bitme_hair_long
    )
    private val hairUpStyles = setOf("Pferdeschwanz", "Halber Zopf", "Geflochtener Zopf", "Dutt")

    private val skinTones = linkedMapOf(
        "Sehr hell" to 0xFFFFE9D6.toInt(),
        "Hell" to 0xFFFFDBAC.toInt(),
        "Mittel" to 0xFFE0AC69.toInt(),
        "Gebräunt" to 0xFFC68642.toInt(),
        "Dunkel" to 0xFF8D5524.toInt(),
        "Sehr dunkel" to 0xFF3C2E23.toInt()
    )

    private val headDrawables = mapOf(
        "Standard" to R.drawable.bitme_head_1,
        "Oval" to R.drawable.bitme_head_oval,
        "Rund" to R.drawable.bitme_head_round,
        "Markant" to R.drawable.bitme_head_2
    )

    // PRÜFEN: Ich gehe davon aus, dass bitme_eyes_1 braun ist. Bitte mit den Grafiken abgleichen.
    private val eyeColors = linkedMapOf(
        "Braun" to R.drawable.bitme_eyes_1,
        "Blau" to R.drawable.bitme_eyes_blue,
        "Grün" to R.drawable.bitme_eyes_green
    )

    private val clothingColors = listOf("Schwarz", "Weiß", "Grau", "Rot", "Blau", "Grün")
    private val fitOptions = listOf("Eng", "Normal", "Locker / Oversized")
    private val topItems = listOf("T-Shirt", "Pullover", "Sport-BH", "Tanktop", "Hemd", "Collegejacke", "Trikot")
    private val bottomItems = listOf("Shorts", "Jogginghose", "Leggings", "Trikot-Shorts")

    private val eyebrowsDrawables = mapOf(
        "Dünn" to R.drawable.bitme_eyebrows_1,
        "Buschig" to R.drawable.bitme_eyebrows_2
    )
    private val noseDrawables = mapOf(
        "Dezent" to R.drawable.bitme_nose_1,
        "Markant" to R.drawable.bitme_nose_2,
        "Breit" to R.drawable.bitme_nose_3
    )
    private val mouthDrawables = mapOf(
        "Neutral" to R.drawable.bitme_mouth_1,
        "Lächeln" to R.drawable.bitme_mouth_smile,
        "Schmal" to R.drawable.bitme_mouth_3
    )
    private val facialHairDrawables = mapOf(
        "Kein Bart" to 0,
        "Dreitagebart" to R.drawable.bitme_facial_hair_1,
        "Vollbart" to R.drawable.bitme_facial_hair_2
    )

    // Nur Farben, für die es eine Grafik gibt (Grau gibt es bei Schuhen noch nicht).
    private val shoeDrawables = linkedMapOf(
        "Schwarz" to R.drawable.bitme_shoes_black,
        "Weiß" to R.drawable.bitme_shoes_white,
        "Rot" to R.drawable.bitme_shoes_red,
        "Blau" to R.drawable.bitme_shoes_blue,
        "Grün" to R.drawable.bitme_shoes_green
    )
    private val sockOptions = listOf(
        "Ohne sichtbare Socken", "Weiße Sneakersocken", "Schwarze Sneakersocken",
        "Hohe weiße Sportsocken", "Hohe schwarze Sportsocken"
    )

    private val metals = listOf("Gold", "Silber", "Roségold", "Schwarz")
    private val sportColors = listOf("Schwarz", "Weiß", "Grau", "Rot", "Blau", "Grün")

    // ---------------------------------------------------------------------
    // Gemerkter Zustand
    // ---------------------------------------------------------------------
    // Alle Antworten je Kategorie. Daraus entsteht die Zusammenfassung ("Anfrage").
    // TODO: Wenn BitMeConfiguration Felder für Oberkörper/Hose/Socken/Frisurstil/Augen-
    // und Accessoire-Platzierung bekommt, hier die Werte dorthin übernehmen.
    private val answersByCategory = linkedMapOf<Category, Map<String, String>>()
    private val placed = mutableListOf<Placed>()
    private var hairLength: String? = null

    // ---------------------------------------------------------------------
    // Galerie / Foto (unverändert)
    // ---------------------------------------------------------------------
    private val galleryPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_IMAGES
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    private val galleryLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            selectedBitmap = loadBitmapFromUri(uri)
            showConfirmationDialog()
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[galleryPermission] == false) {
            Toast.makeText(this, "Galerie-Berechtigung erforderlich", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_bitme_chat_assistant)

        bitMeConfig = PrefsHelper.loadBitMeConfig(this) ?: BitMeConfiguration()
        baselineConfig = bitMeConfig.copy()

        btnBack = findViewById(R.id.btnBack)
        btnGallery = findViewById(R.id.btnGallery)
        btnClearChat = findViewById(R.id.btnClearChat)
        rvChat = findViewById(R.id.rvChat)
        optionsContainer = findViewById(R.id.optionsContainer)
        assistantMainContent = findViewById(R.id.assistantMainContent)
        photoSelectionScreen = findViewById(R.id.photoSelectionScreen)
        btnPhotoBack = findViewById(R.id.btnPhotoBack)
        ivSelectedPhoto = findViewById(R.id.ivSelectedPhoto)
        tvAssistantGreeting = findViewById(R.id.tvAssistantGreeting)
        assistantGreetingBox = findViewById(R.id.assistantGreetingBox)
        btnTaskbarBack = findViewById(R.id.btnTaskbarBack)
        btnTaskbarFinish = findViewById(R.id.btnTaskbarFinish)
        btnTaskbarSave = findViewById(R.id.btnTaskbarSave)
        btnToggleOptions = findViewById(R.id.btnToggleOptions)
        optionsDimmer = findViewById(R.id.optionsDimmer)

        snapHelper.attachToRecyclerView(optionsContainer)

        btnTaskbarBack.setOnClickListener { currentOnBack?.invoke() }
        btnTaskbarFinish.setOnClickListener { showSummary() }
        btnTaskbarSave.setOnClickListener { finishAndSave() }

        btnToggleOptions.setOnClickListener {
            toggleOptions(!isOptionsVisible)
        }

        optionsDimmer.setOnClickListener {
            if (isOptionsVisible) toggleOptions(false)
        }

        // Die Optionen sind nicht mehr Teil der Chat-Nachrichten, daher leere Klick-Lambdas.
        chatAdapter = ChatAdapter(messages, { _ -> }, { /* Long click */ })
        rvChat.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        rvChat.adapter = chatAdapter

        updateGreeting()
        showMainMenu()

        val photoUriString = intent.getStringExtra("EXTRA_PHOTO_URI")
        if (photoUriString != null) {
            val uri = Uri.parse(photoUriString)
            selectedBitmap = loadBitmapFromUri(uri)
            applyPhotoAnalysis()
        }

        btnBack.setOnClickListener { finish() }
        btnClearChat.setOnClickListener { showClearChatDialog() }
        btnPhotoBack.setOnClickListener {
            photoSelectionScreen.isVisible = false
            assistantMainContent.isVisible = true
        }

        btnGallery.setOnClickListener {
            if (selectedBitmap != null) {
                showPhotoSelectionScreen()
            } else {
                if (checkGalleryPermission()) {
                    galleryLauncher.launch("image/*")
                } else {
                    requestPermissionLauncher.launch(arrayOf(galleryPermission))
                }
            }
        }
    }

    private fun updateGreeting() {
        tvAssistantGreeting.text = "Du befindest dich im BitME-Assistent Chat basierenden Chatbot. Mit klick auf das Icon unten rechts mit dem ''A'', werden die Antwortmöglichkeiten geöffnet. Mit erneuten klick, wieder geschlossen. Bitte wähle eine aus um mit dem Prozess zu starten. Anschließen beantworte mit den Antworten die jeweilige Frage vom Assistenten. Wenn alle Angaben eingetragen sind oder keine weiteren Änderungen erwünscht sind, klick auf die Schaltfläche Fertig, um eine Zusammenfassung zu erhalten oder auf Speichern, um den Vorgang abzuschließen."
    }

    private fun showClearChatDialog() {
        AlertDialog.Builder(this)
            .setTitle("Chat leeren?")
            .setMessage("Möchtest du wirklich den gesamten Chatverlauf löschen?")
            .setPositiveButton("Löschen") { _, _ ->
                messages.clear()
                chatAdapter.notifyDataSetChanged()
                showMainMenu() // zeigt bei leerem Chat wieder die Begrüßung
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    // ---------------------------------------------------------------------
    // Chat-Grundfunktionen
    // ---------------------------------------------------------------------

    /** Frage des Assistenten bleibt im Chatverlauf, die Antworten erscheinen unten. */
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

    private fun backOption(onBack: () -> Unit) = Option(backLabel, echoAsUserMessage = false, onSelect = onBack)

    private fun toggleOptions(show: Boolean) {
        if (isOptionsVisible == show) return
        isOptionsVisible = show

        val duration = 400L
        val interpolator = android.view.animation.DecelerateInterpolator()

        if (show) {
            optionsContainer.isVisible = true
            optionsDimmer.isVisible = true
            btnToggleOptions.setImageResource(R.drawable.ic_assistant_close)
            
            // Animation für den Dimmer
            optionsDimmer.animate().alpha(1f).setDuration(duration).start()

            // Animation für das "Rad" (OptionsContainer)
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
        // Extrahiere Back-Option für die Taskbar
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
        optionsContainer.adapter = OptionsAdapter(filteredOptions) { option ->
            toggleOptions(false)
            if (option.echoAsUserMessage) addMessage(ChatMessage(option.label, true))
            option.onSelect()
        }

        // Starte in der Mitte für "unendliches" Scrollen
        val middle = (Int.MAX_VALUE / 2) - ((Int.MAX_VALUE / 2) % filteredOptions.size.coerceAtLeast(1))
        optionsContainer.scrollToPosition(middle)
        
        // Automatisches Snappen auf das erste Element (wichtig für die Führung)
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
                
                // Haptisches Feedback beim Scrollen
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

    private fun updateArcEffect() {
        val containerHeight = optionsContainer.height
        if (containerHeight <= 0) return

        val centerY = containerHeight / 2f
        // Radius verkleinert für ein kompakteres Rad (0.35 statt 0.45)
        val radius = containerHeight * 0.35f 

        for (i in 0 until optionsContainer.childCount) {
            val child = optionsContainer.getChildAt(i)
            val childCenterInContainer = child.top + child.height / 2f
            val dy = childCenterInContainer - centerY
            
            val dist = Math.abs(dy)
            
            if (dist < radius) {
                val dx = Math.sqrt((radius * radius - dy * dy).toDouble()).toFloat()
                
                // Wir schieben die Buttons von rechts nach links
                // maxOffset verkleinert (80dp statt 120dp), damit sie nicht zu weit rausgehen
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

        inner class ViewHolder(view: android.view.View) : RecyclerView.ViewHolder(view) {
            val button: MaterialButton = (view as android.view.ViewGroup).getChildAt(0) as MaterialButton
        }

        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): ViewHolder {
            val density = parent.resources.displayMetrics.density
            
            // Container für die Ausrichtung rechts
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
                setTextColor(android.graphics.Color.WHITE)
                strokeColor = android.content.res.ColorStateList.valueOf(android.graphics.Color.RED)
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

    // ---------------------------------------------------------------------
    // Hauptmenü, Bestätigung, Zusammenfassung
    // ---------------------------------------------------------------------

    private fun isCategoryFinished(cat: Category): Boolean {
        return if (cat == Category.ACCESSORY) {
            placed.isNotEmpty()
        } else {
            answersByCategory.containsKey(cat)
        }
    }

    private fun categoryOptions(): List<Option> {
        val allCats = Category.values()
        val (finished, missing) = allCats.partition { isCategoryFinished(it) }

        val options = mutableListOf<Option>()

        // Zuerst die fehlenden Kategorien für eine klare Führung
        missing.forEach { cat ->
            options.add(Option(cat.label) { showCategory(cat) })
        }

        // Dann die bereits erledigten Kategorien (mit Checkmark)
        finished.forEach { cat ->
            options.add(Option("${cat.label} ✅") { showCategory(cat) })
        }

        return options
    }

    private fun showMainMenu() {
        val missingMandatory = Category.values().filter { it != Category.ACCESSORY && !isCategoryFinished(it) }
        
        val options = mutableListOf<Option>()
        options.addAll(categoryOptions())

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
                else -> "Du hast alle Basis-Kategorien ausgefüllt! Möchtest du noch etwas verfeinern oder die Anfrage speichern?"
            }
            askAi(prompt, options)
        }
    }

    private fun showHowItWorks() {
        askAi(
            "Gut das du fragst. Als der BitMe-Assistent bin ich ein Chat basierender Bot. " +
                    "Du hast zuvor ein Foto ausgewählt. Mit Hilfe von deiner Auswahl, wird dein ganz persönlicher BitME erstellt. " +
                    "Da die Möglichkeit besteht das Du nicht möchtest, dass dein BitME 1:1 so aussieht wie auf dem Foto " +
                    "oder generell Anpassungen getroffen werden sollen, diene ich Dir um dies klar für die Anfrage zusammenzufassen. " +
                    "Wähle dafür gerne eine Sache aus, die besprochen werden soll. " +
                    "Wenn alles soweit passt, klicke einfach auf den Button unten, um die Anfrage einzureichen",
            categoryOptions()
        )
    }

    private fun showConfirmation() {
        val nextMissing = Category.values().firstOrNull { it != Category.ACCESSORY && !isCategoryFinished(it) }
        
        val text = when {
            nextMissing != null -> {
                val suggestion = when(nextMissing) {
                    Category.EYES -> " Deine Augen sind das Fenster zur Seele – wollen wir die Farbe anpassen?"
                    Category.TOP -> " Ein cooles Shirt würde deinem BitME sicher gut stehen!"
                    Category.SHOES -> " Ohne die richtigen Sneaker ist kein Outfit komplett."
                    else -> ""
                }
                "Alles klar, gemerkt! Sollen wir direkt mit ${nextMissing.title} weitermachen?$suggestion"
            }
            placed.isEmpty() -> {
                "Hervorragend! Die Basis steht. Wusstest du, dass ein Rucksack oder eine Uhr deinem BitME mehr Charakter verleihen? Sollen wir mal bei den Accessoires schauen?"
            }
            else -> {
                "Das sieht schon richtig professionell aus! Dein BitME ist fast bereit. Möchtest du noch ein Detail perfektionieren oder die finale Zusammenfassung sehen?"
            }
        }

        askAi(text, categoryOptions())
    }

    private fun buildSummary(): String {
        val lines = mutableListOf<String>()
        for (cat in Category.values()) {
            if (cat == Category.ACCESSORY) {
                if (placed.isNotEmpty()) {
                    lines.add("• ${cat.title}: " + placed.joinToString("; ") { it.desc })
                }
            } else {
                val answers = answersByCategory[cat]
                if (answers != null) {
                    val text = answers.values.filter { it != paletteLabel }.joinToString(", ")
                    lines.add("• ${cat.title}: $text")
                }
            }
        }
        return if (lines.isEmpty()) {
            "Du hast noch nichts angepasst. Dein BitME bleibt so, wie er aus dem Foto entstanden ist."
        } else {
            "Das ist deine Anfrage:\n" + lines.joinToString("\n")
        }
    }

    private fun showSummary() {
        askAi(
            buildSummary() + "\n\nPasst alles? Dann klicke auf Speichern.",
            listOf(
                Option("Noch etwas ändern") { showMainMenu() }
            )
        )
    }

    private fun finishAndSave() {
        val summaryBitmap = generateSummaryBitmap()
        val summaryUri = saveBitmapToCache(summaryBitmap, "bitme_summary.png")
        
        PrefsHelper.saveBitMeConfig(this, bitMeConfig)
        
        // Zurück zur Foto-Activity, aber mit Zusammenfassung
        val intent = android.content.Intent(this, BitMePhotoActivity::class.java).apply {
            putExtra("EXTRA_SUMMARY_URI", summaryUri.toString())
            addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
        finish()
    }

    private fun generateSummaryBitmap(): Bitmap {
        val inflater = android.view.LayoutInflater.from(this)
        // Vermeide null als root
        val root = inflater.inflate(R.layout.layout_bitme_summary_template, android.widget.FrameLayout(this), false)
        
        val ivPhoto = root.findViewById<ImageView>(R.id.ivTemplatePhoto)
        val tvContent = root.findViewById<TextView>(R.id.tvTemplateContent)
        
        ivPhoto.setImageBitmap(selectedBitmap)
        tvContent.text = buildDetailedSummaryText()
        
        // Rendering auf eine feste Breite für gute Qualität
        val width = 1200 
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        
        val bitmap = Bitmap.createBitmap(root.measuredWidth, root.measuredHeight, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.WHITE)
        root.draw(canvas)
        
        return bitmap
    }

    private fun buildDetailedSummaryText(): String {
        val sb = StringBuilder()
        for (cat in Category.values()) {
            val isDone = isCategoryFinished(cat)
            if (isDone) {
                if (cat == Category.ACCESSORY) {
                    sb.append("\n• ACCESSORIES:\n  ")
                    sb.append(placed.joinToString("\n  ") { it.desc })
                } else {
                    val answers = answersByCategory[cat]
                    sb.append("\n• ${cat.title.uppercase()}:\n  ")
                    val filteredAnswers = answers?.values?.filter { it != paletteLabel }
                    sb.append(filteredAnswers?.joinToString(", "))
                }
                sb.append("\n")
            }
        }
        return sb.toString().ifEmpty { "Keine spezifischen Anpassungen vorgenommen." }
    }

    private fun saveBitmapToCache(bitmap: Bitmap, fileName: String): android.net.Uri {
        val file = java.io.File(cacheDir, fileName)
        java.io.FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return androidx.core.content.FileProvider.getUriForFile(
            this, "$packageName.fileprovider", file
        )
    }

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
        
        // Logik zur Erkennung von Änderungen
        val cat = flow.tag
        val prevAnswers = if (cat != null && cat != Category.ACCESSORY) answersByCategory[cat] else null
        val currentVal = prevAnswers?.get(step.key)
        
        val intro = if (currentVal != null) {
            "Bisher hast du '$currentVal' gewählt. Möchtest du dabei bleiben oder doch etwas anderes ausprobieren?"
        } else {
            // Proaktive Vorschläge basierend auf bisherigen Entscheidungen
            when (step.key) {
                "color" -> when {
                    cat == Category.HAIR -> "Blond und Schwarz sind Klassiker, aber wie wäre es mit etwas Mutigem?"
                    answers["item"] == "T-Shirt" -> "Ein klassisches Weiß oder ein kräftiges Rot? Was meinst du?"
                    else -> "Farben beeinflussen die Ausstrahlung – was passt heute zu dir?"
                }
                "fit" -> "Lockerer Fit ist gerade sehr im Trend!"
                "style" -> if (answers["length"] == "Lang") "Lange Haare bieten so viele Möglichkeiten – offen oder geflochten?" else ""
                "beard" -> "Ein Bart kann das Gesicht markanter wirken lassen."
                else -> ""
            }
        }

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
        
        val questionText = if (intro.isNotEmpty()) "$intro\n\n${step.question(answers)}" else step.question(answers)
        askAi(questionText, options)
    }

    private fun showCategory(cat: Category) {
        if (cat == Category.ACCESSORY) {
            showAccessoryHome()
            return
        }
        runFlow(flowFor(cat), 0, emptyMap()) { showMainMenu() }
    }

    private fun doneCategory(cat: Category, answers: Map<String, String>, followUp: () -> Unit = { showConfirmation() }) {
        answersByCategory[cat] = answers
        bitMeConfig = bitMeConfig.copy(isPersonalized = true)
        followUp()
    }

    // ---------------------------------------------------------------------
    // Abläufe der Kategorien 1 bis 6
    // ---------------------------------------------------------------------

    private fun hairStyles(length: String?): List<String> = when (length) {
        "Kurz" -> listOf("Glatt", "Wellig", "Lockig", "Undercut / Fade")
        "Mittel" -> listOf("Glatt", "Wellig", "Lockig", "Pferdeschwanz", "Halber Zopf")
        else -> listOf("Glatt", "Wellig", "Lockig", "Pferdeschwanz", "Geflochtener Zopf", "Dutt")
    }

    private fun flowFor(cat: Category): Flow = when (cat) {

        // Farbe -> Länge -> Stil (die Stil-Auswahl hängt von der Länge ab)
        Category.HAIR -> Flow(
            listOf(
                fixedStep("color", "Welche Haarfarbe soll dein Bitme haben?", hairColors.keys.toList() + paletteLabel),
                step(
                    "length",
                    { a ->
                        val c = a["color"]
                        val intro = if (c != null && c in hairColors) {
                            "Alles klar, $c ist notiert."
                        } else {
                            "Die Farbpalette kommt noch, ich lasse die Farbe vorerst so, wie sie ist."
                        }
                        "$intro Welche Länge sollen die Haare haben?"
                    },
                    { _ -> listOf("Kurz", "Mittel", "Lang") }
                ),
                step(
                    "style",
                    { _ -> "Und wie sollen die Haare getragen werden?" },
                    { a -> hairStyles(a["length"]) }
                )
            ),
            tag = cat
        ) { a ->
            val color = a["color"]?.let { hairColors[it] }
            var res = a["length"]?.let { hairLengthRes[it] }
            
            // Verfeinerung basierend auf Stil
            if (a["style"] == "Lockig") res = R.drawable.bitme_hair_2
            if (a["style"] == "Undercut / Fade") res = R.drawable.bitme_hair_3

            bitMeConfig = bitMeConfig.copy(
                hairColor = color ?: bitMeConfig.hairColor,
                hairResId = res ?: bitMeConfig.hairResId
            )
            hairLength = a["length"]
            doneCategory(cat, a) {
                if (a["style"]?.let { it in hairUpStyles } == true) {
                    addMessage(ChatMessage("Tipp: Für den Zopf kannst du unter Accessoires › Kopf noch einen Haargummi auswählen.", false))
                }
                showConfirmation()
            }
        }

        // Sechs Abstufungen statt nur hell/dunkel + Kopfform
        Category.SKIN -> Flow(
            listOf(
                fixedStep("tone", "Nenn mir bitte die Hautfarbe für dein BitME", skinTones.keys.toList()),
                fixedStep("head", "Welche Kopfform soll dein BitME haben?", headDrawables.keys.toList())
            ),
            tag = cat
        ) { a ->
            bitMeConfig = bitMeConfig.copy(
                skinColor = skinTones[a["tone"]] ?: bitMeConfig.skinColor,
                headResId = headDrawables[a["head"]] ?: bitMeConfig.headResId
            )
            doneCategory(cat, a) {
                addMessage(ChatMessage("Gut ist notiert. Ich zeige dir nun die anderen Anpassungen noch.", false))
                showMainMenu()
            }
        }

        // Neu: eyesResId, eyebrows, nose, mouth, facialHair
        Category.EYES -> Flow(
            listOf(
                fixedStep("color", "Welche Augenfarbe soll dein BitME haben?", eyeColors.keys.toList()),
                fixedStep("eyebrows", "Und die Augenbrauen?", eyebrowsDrawables.keys.toList()),
                fixedStep("nose", "Wie soll die Nase aussehen?", noseDrawables.keys.toList()),
                fixedStep("mouth", "Und der Mund?", mouthDrawables.keys.toList()),
                fixedStep("beard", "Wie sieht es mit Barthaaren aus?", facialHairDrawables.keys.toList())
            ),
            tag = cat
        ) { a ->
            bitMeConfig = bitMeConfig.copy(
                eyesResId = eyeColors[a["color"]] ?: bitMeConfig.eyesResId,
                eyebrowsResId = eyebrowsDrawables[a["eyebrows"]] ?: bitMeConfig.eyebrowsResId,
                noseResId = noseDrawables[a["nose"]] ?: bitMeConfig.noseResId,
                mouthResId = mouthDrawables[a["mouth"]] ?: bitMeConfig.mouthResId,
                facialHairResId = facialHairDrawables[a["beard"]] ?: bitMeConfig.facialHairResId
            )
            doneCategory(cat, a)
        }

        // Teil -> (offen/geschlossen bei Jacke und Hemd) -> Farbe -> Passform
        Category.TOP -> Flow(
            listOf(
                fixedStep("item", "Zeit zum stylen. Was soll dein BitME am Oberkörper tragen?", topItems),
                step(
                    "open",
                    { a ->
                        val name = if (a["item"] == "Hemd") "das Hemd" else "die Collegejacke"
                        "Das ist schick. Wie soll dein BitME $name tragen, offen oder geschlossen?"
                    },
                    { a -> if (a["item"] == "Collegejacke" || a["item"] == "Hemd") listOf("Offen", "Geschlossen") else null }
                ),
                step(
                    "color",
                    { a ->
                        if (a.containsKey("open")) {
                            "Passt. Welche Farbe soll es sein?"
                        } else {
                            "Das ist schick. ${a["item"]} wird aber noch besser wenn wir über das Farbmodell sprechen."
                        }
                    },
                    { _ -> clothingColors }
                ),
                fixedStep("fit", "Wie soll es sitzen?", fitOptions)
            ),
            tag = cat
        ) { a ->
            val item = a["item"]
            bitMeConfig = bitMeConfig.copy(
                shirtResId = if (item == "T-Shirt" || item == "Tanktop" || item == "Trikot" || item == "Sport-BH") 1 else 0,
                pulloverResId = if (item == "Pullover" || item == "Collegejacke") 1 else 0,
                hemdResId = if (item == "Hemd") 1 else 0
            )
            doneCategory(cat, a)
        }

        // Teil -> Farbe -> Passform
        Category.BOTTOM -> Flow(
            listOf(
                fixedStep("item", "Sitzt oder zu locker? Welche Hose solls sein?", bottomItems),
                fixedStep("color", "Alles klar! Welche ist die passende Farbe?", clothingColors),
                fixedStep("fit", "Wie soll sie sitzen?", fitOptions)
            ),
            tag = cat
        ) { a ->
            bitMeConfig = bitMeConfig.copy(pantsResId = 1)
            doneCategory(cat, a)
        }

        // Schuh -> Farbe -> Socken
        Category.SHOES -> Flow(
            listOf(
                // TODO: Weitere Schuhtypen ergänzen, sobald es Grafiken gibt. Dann den Sneaker-Witz anpassen.
                fixedStep("item", "Sollte nicht drücken. Los besprechen wir welche Schuhe es sein sollen.", listOf("Sneaker")),
                fixedStep(
                    "color",
                    "Ich wusste es doch, Sneaker sind immer gut! Haha kleiner Spaß, ich weiß das es keine andere Option gab. Wunschfarbe?",
                    shoeDrawables.keys.toList()
                ),
                fixedStep("socks", "Und welche Socken dazu?", sockOptions)
            ),
            tag = cat
        ) { a ->
            val res = a["color"]?.let { shoeDrawables[it] }
            if (res != null) bitMeConfig = bitMeConfig.copy(feetResId = res)
            doneCategory(cat, a)
        }

        Category.ACCESSORY -> error("Accessoires haben einen eigenen Ablauf (showAccessoryHome)")
    }

    // ---------------------------------------------------------------------
    // Accessoires: erst "Wo sitzt es?", dann Teil, dann Details je nach Teil
    // ---------------------------------------------------------------------

    private fun showAccessoryHome() {
        val intro = "Die Ergänzung zu jedem Outfit. Wo soll das Accessoire sitzen?"
        val text = if (placed.isEmpty()) intro else "$intro\nAktuell dabei: " + placed.joinToString("; ") { it.desc }

        val zoneOptions = Zone.values().map { z -> Option(z.label) { showZone(z) } }
        val removeOption = if (placed.isEmpty()) emptyList() else listOf(Option("🗑️ Accessoire entfernen") { showRemoveAccessory() })

        askAi(text, zoneOptions + removeOption + backOption { showMainMenu() })
    }

    private fun showZone(zone: Zone) {
        val items = zone.items.map { item ->
            Option(item) { runFlow(accessoryFlow(item), 0, emptyMap()) { showZone(zone) } }
        }
        askAi("Welches Accessoire darf es sein?", items + backOption { showAccessoryHome() })
    }

    private fun showRemoveAccessory() {
        val options = placed.toList().map { p ->
            Option("✖ ${p.desc}") {
                placed.remove(p)
                addMessage(ChatMessage("Entfernt: ${p.desc}", false))
                showAccessoryHome()
            }
        }
        askAi("Welches Accessoire soll wieder weg?", options + backOption { showAccessoryHome() })
    }

    /** Linke/rechte Seite aus einem Antworttext ableiten. Seite = Seite des Avatars. */
    private fun sideOf(text: String?): String = if (text?.contains("link", ignoreCase = true) == true) "links" else "rechts"

    /** "Beide ..." belegt links und rechts, sonst nur die genannte Seite. */
    private fun sidesOf(prefix: String, choice: String?): List<String> =
        if (choice?.contains("Beide", ignoreCase = true) == true) {
            listOf("${prefix}_links", "${prefix}_rechts")
        } else {
            listOf("${prefix}_${sideOf(choice)}")
        }

    private fun desc(item: String, vararg parts: String?): String =
        "$item (" + parts.filterNotNull().joinToString(", ") + ")"

    /** Zwei Plätze kollidieren, wenn sie gleich sind oder Handschuhe die Ringe derselben Hand verdecken. */
    private fun slotsConflict(a: String, b: String): Boolean {
        if (a == b) return true
        fun gloveVsRing(glove: String, ring: String): Boolean =
            glove.startsWith("handschuh_") && ring.startsWith("ring_") &&
                    glove.removePrefix("handschuh_") == ring.removePrefix("ring_").substringBefore("_")
        return gloveVsRing(a, b) || gloveVsRing(b, a)
    }

    private fun placeAccessory(desc: String, item: String, slots: List<String>) {
        val replacedList = placed.filter { p -> p.slots.any { s -> slots.any { n -> slotsConflict(s, n) } } }
        placed.removeAll(replacedList)
        placed.add(Placed(item, desc, slots))

        // TODO: accessoryResId kann nur ein Accessoire abbilden. Für mehrere Teile mit Position
        // braucht BitMeConfiguration eine Liste (Teil, Anker, Stil, Farbe).
        bitMeConfig = bitMeConfig.copy(accessoryResId = 1, isPersonalized = true)

        val replacedText = if (replacedList.isEmpty()) "" else " Dafür habe ich ersetzt: " + replacedList.joinToString("; ") { it.desc } + "."
        askAi(
            "Gemerkt: $desc.$replacedText Noch ein Accessoire?",
            listOf(
                Option("➕ Noch ein Accessoire") { showAccessoryHome() },
                Option("Andere Kategorie anpassen") { showMainMenu() }
            )
        )
    }

    private fun accessoryFlow(item: String): Flow = when (item) {

        // Ohr: Seite -> Art -> Material
        "Ohrringe" -> Flow(
            listOf(
                fixedStep("side", "An welchem Ohr sollen die Ohrringe sitzen?", listOf("Linkes Ohr", "Rechtes Ohr", "Beide Ohren")),
                fixedStep("type", "Welche Art von Ohrringen?", listOf("Stecker", "Creolen", "Hänger")),
                fixedStep("color", "Welches Material?", metals)
            ),
            tag = Category.ACCESSORY
        ) { a ->
            placeAccessory(desc(item, a["side"], a["type"], a["color"]), item, sidesOf("ohr", a["side"]))
        }

        // Gesicht: Stelle -> Art -> Material
        "Piercing" -> Flow(
            listOf(
                fixedStep(
                    "pos", "Wo soll das Piercing sitzen?",
                    listOf("Nase", "Augenbraue links", "Augenbraue rechts", "Lippe", "Ohr links (oben)", "Ohr rechts (oben)")
                ),
                fixedStep("type", "Stecker oder Ring?", listOf("Stecker", "Ring")),
                fixedStep("color", "Welches Material?", metals)
            ),
            tag = Category.ACCESSORY
        ) { a ->
            placeAccessory(desc(item, a["pos"], a["type"], a["color"]), item, listOf("piercing_${a["pos"]}"))
        }

        // Finger: Hand -> Finger -> Material
        "Ringe" -> Flow(
            listOf(
                fixedStep("hand", "An welcher Hand soll der Ring sitzen?", listOf("Linke Hand", "Rechte Hand")),
                fixedStep("finger", "An welchem Finger?", listOf("Daumen", "Zeigefinger", "Mittelfinger", "Ringfinger", "Kleiner Finger")),
                fixedStep("color", "Welches Material?", metals)
            ),
            tag = Category.ACCESSORY
        ) { a ->
            val slot = "ring_${sideOf(a["hand"])}_${a["finger"]}"
            placeAccessory(desc("Ring", a["hand"], a["finger"], a["color"]), item, listOf(slot))
        }

        // Handgelenk: Seite -> Art -> Farbe/Material (je nach Art)
        "Armband" -> Flow(
            listOf(
                fixedStep("wrist", "An welchem Handgelenk soll das Armband sitzen?", listOf("Linkes Handgelenk", "Rechtes Handgelenk", "Beide Handgelenke")),
                fixedStep("type", "Welche Art von Armband?", listOf("Fitnessband (Silikon)", "Kette / Metall", "Leder")),
                step(
                    "color",
                    { _ -> "Welche Farbe oder welches Material?" },
                    { a ->
                        when (a["type"]) {
                            "Kette / Metall" -> metals
                            "Leder" -> listOf("Schwarz", "Braun")
                            else -> sportColors
                        }
                    }
                )
            ),
            tag = Category.ACCESSORY
        ) { a ->
            placeAccessory(desc(item, a["wrist"], a["type"], a["color"]), item, sidesOf("armband", a["wrist"]))
        }

        "Uhr" -> Flow(
            listOf(
                fixedStep("wrist", "An welchem Handgelenk trägt dein BitME die Uhr?", listOf("Linkes Handgelenk", "Rechtes Handgelenk")),
                fixedStep("type", "Welche Art von Uhr?", listOf("Sportuhr", "Smartwatch", "Klassische Uhr")),
                step(
                    "color",
                    { _ -> "Welche Farbe?" },
                    { a -> if (a["type"] == "Klassische Uhr") metals else sportColors }
                )
            ),
            tag = Category.ACCESSORY
        ) { a ->
            placeAccessory(desc(item, a["wrist"], a["type"], a["color"]), item, sidesOf("uhr", a["wrist"]))
        }

        "Schweißband" -> Flow(
            listOf(
                fixedStep("wrist", "An welchem Handgelenk soll das Schweißband sitzen?", listOf("Linkes Handgelenk", "Rechtes Handgelenk", "Beide Handgelenke")),
                fixedStep("color", "Welche Farbe?", sportColors)
            ),
            tag = Category.ACCESSORY
        ) { a ->
            placeAccessory(desc(item, a["wrist"], a["color"]), item, sidesOf("schweissband", a["wrist"]))
        }

        // Handschuhe verdecken Ringe an derselben Hand (siehe slotsConflict)
        "Handschuhe" -> Flow(
            listOf(
                fixedStep("hands", "An welcher Hand sollen die Handschuhe sitzen?", listOf("Beide Hände", "Nur linke Hand", "Nur rechte Hand")),
                fixedStep("type", "Halbfinger fürs Training oder Vollfinger?", listOf("Halbfinger (Gym)", "Vollfinger")),
                fixedStep("color", "Welche Farbe?", sportColors)
            ),
            tag = Category.ACCESSORY
        ) { a ->
            placeAccessory(desc(item, a["hands"], a["type"], a["color"]), item, sidesOf("handschuh", a["hands"]))
        }

        // Kopf: Art -> Trageweise (nur Cap) -> Farbe
        "Kopfbedeckung" -> Flow(
            listOf(
                fixedStep("type", "Welche Kopfbedeckung?", listOf("Cap", "Beanie", "Stirnband")),
                step(
                    "dir",
                    { _ -> "Wie herum trägt dein BitME die Cap?" },
                    { a -> if (a["type"] == "Cap") listOf("Nach vorne", "Nach hinten gedreht") else null }
                ),
                fixedStep("color", "Welche Farbe?", sportColors)
            ),
            tag = Category.ACCESSORY
        ) { a ->
            placeAccessory(desc(item, a["type"], a["dir"], a["color"]), item, listOf("kopfbedeckung"))
        }

        // Brille: Art -> Sitz -> Rahmenfarbe
        "Brille" -> Flow(
            listOf(
                fixedStep("type", "Welche Brille?", listOf("Sportbrille", "Sonnenbrille", "Runde Brille", "Eckige Brille")),
                fixedStep("seat", "Wo sitzt die Brille?", listOf("Auf der Nase", "Auf die Stirn geschoben")),
                fixedStep("color", "Welche Rahmenfarbe?", sportColors)
            ),
            tag = Category.ACCESSORY
        ) { a ->
            placeAccessory(desc(item, a["type"], a["seat"], a["color"]), item, listOf("brille"))
        }

        // Kopfhörer: Art -> Sitz (nur Over-Ear) -> Farbe
        "Kopfhörer" -> Flow(
            listOf(
                fixedStep("type", "Welche Kopfhörer?", listOf("Over-Ear", "In-Ear (Earbuds)")),
                step(
                    "seat",
                    { _ -> "Wo sitzen die Kopfhörer gerade?" },
                    { a -> if (a["type"] == "Over-Ear") listOf("Auf den Ohren", "Um den Hals") else null }
                ),
                fixedStep("color", "Welche Farbe?", listOf("Schwarz", "Weiß", "Rot", "Blau"))
            ),
            tag = Category.ACCESSORY
        ) { a ->
            placeAccessory(desc(item, a["type"], a["seat"], a["color"]), item, listOf("kopfhoerer"))
        }

        // Haargummi: hängt von der gewählten Haarlänge ab
        "Haargummi" -> Flow(
            listOf(
                step(
                    "where",
                    { _ ->
                        if (hairLength == "Kurz") {
                            "Deine Haare sind kurz, da hält kein Zopf. Der Haargummi sitzt dann am Handgelenk:"
                        } else {
                            "Wo soll der Haargummi sitzen?"
                        }
                    },
                    { _ ->
                        if (hairLength == "Kurz") listOf("Am Handgelenk")
                        else listOf("Pferdeschwanz hoch", "Pferdeschwanz tief", "Dutt", "Am Handgelenk")
                    }
                ),
                step(
                    "wrist",
                    { _ -> "An welchem Handgelenk?" },
                    { a -> if (a["where"] == "Am Handgelenk") listOf("Links", "Rechts") else null }
                ),
                fixedStep("color", "Welche Farbe?", listOf("Schwarz", "Weiß", "Rot", "Blau", "Pink"))
            ),
            tag = Category.ACCESSORY
        ) { a ->
            val slot = if (a["where"] == "Am Handgelenk") "haargummi_hand_${sideOf(a["wrist"])}" else "haargummi_haar"
            placeAccessory(desc(item, a["where"], a["wrist"], a["color"]), item, listOf(slot))
        }

        // Hals: Länge -> Anhänger -> Material
        "Kette" -> Flow(
            listOf(
                fixedStep("length", "Wie lang soll die Kette sein?", listOf("Kurz (eng am Hals)", "Mittel", "Lang (bis zur Brust)")),
                fixedStep("pendant", "Mit Anhänger?", listOf("Ohne", "Hantel", "Dog Tag (Plakette)", "Herz")),
                fixedStep("color", "Welches Material?", metals)
            ),
            tag = Category.ACCESSORY
        ) { a ->
            placeAccessory(desc(item, a["length"], a["pendant"], a["color"]), item, listOf("kette"))
        }

        "Handtuch" -> Flow(
            listOf(
                fixedStep("where", "Wo trägt dein BitME das Handtuch?", listOf("Um den Nacken", "Über der Schulter")),
                fixedStep("color", "Welche Farbe?", listOf("Weiß", "Grau", "Blau", "Schwarz", "Rot"))
            ),
            tag = Category.ACCESSORY
        ) { a ->
            placeAccessory(desc(item, a["where"], a["color"]), item, listOf("handtuch"))
        }

        // Tragen: Rucksack und Sporttasche teilen sich die Schulter, Tasche/Flasche in der Hand teilen sich die Hand
        "Rucksack" -> Flow(
            listOf(
                fixedStep("how", "Wie trägt dein BitME den Rucksack?", listOf("Auf beiden Schultern", "Auf einer Schulter")),
                fixedStep("color", "Welche Farbe?", sportColors)
            ),
            tag = Category.ACCESSORY
        ) { a ->
            placeAccessory(desc(item, a["how"], a["color"]), item, listOf("tasche_schulter"))
        }

        "Sporttasche" -> Flow(
            listOf(
                fixedStep("how", "Wie trägt dein BitME die Sporttasche?", listOf("Über der Schulter", "In der Hand")),
                step(
                    "hand",
                    { _ -> "In welcher Hand?" },
                    { a -> if (a["how"] == "In der Hand") listOf("Linke Hand", "Rechte Hand") else null }
                ),
                fixedStep("color", "Welche Farbe?", sportColors)
            ),
            tag = Category.ACCESSORY
        ) { a ->
            val slot = if (a["how"] == "In der Hand") "halten_${sideOf(a["hand"])}" else "tasche_schulter"
            placeAccessory(desc(item, a["how"], a["hand"], a["color"]), item, listOf(slot))
        }

        "Trinkflasche" -> Flow(
            listOf(
                fixedStep("hand", "In welcher Hand hält dein BitME die Trinkflasche?", listOf("Linke Hand", "Rechte Hand")),
                fixedStep("color", "Welche Farbe?", listOf("Schwarz", "Weiß", "Blau", "Rot", "Grün"))
            ),
            tag = Category.ACCESSORY
        ) { a ->
            placeAccessory(desc(item, a["hand"], a["color"]), item, listOf("halten_${sideOf(a["hand"])}"))
        }

        else -> error("Kein Ablauf für Accessoire: $item")
    }

    // ---------------------------------------------------------------------
    // Foto-Funktionen (unverändert)
    // ---------------------------------------------------------------------
    private fun checkGalleryPermission() =
        ContextCompat.checkSelfPermission(this, galleryPermission) == PackageManager.PERMISSION_GRANTED

    private fun loadBitmapFromUri(uri: Uri): Bitmap? {
        return try {
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        } catch (e: Exception) {
            null
        }
    }

    private fun showConfirmationDialog() {
        AlertDialog.Builder(this)
            .setTitle("Foto verwenden?")
            .setMessage("Soll dieses Foto als Vorlage für deinen BitMe verwendet werden?")
            .setPositiveButton("Ja") { _, _ -> applyPhotoAnalysis() }
            .setNegativeButton("Nein", null)
            .show()
    }

    private fun showPhotoSelectionScreen() {
        ivSelectedPhoto.setImageBitmap(selectedBitmap)
        assistantMainContent.isVisible = false
        photoSelectionScreen.isVisible = true
    }

    private fun applyPhotoAnalysis() {
        // Dummy KI-Analyse: Zufällige Attribute setzen
        bitMeConfig = bitMeConfig.copy(
            headResId = listOf(R.drawable.bitme_head_1, R.drawable.bitme_head_2, R.drawable.bitme_head_oval, R.drawable.bitme_head_round).random(),
            skinColor = listOf(0xFFFFDBAC.toInt(), 0xFFC68642.toInt(), 0xFF8D5524.toInt()).random(),
            hairResId = listOf(R.drawable.bitme_hair_short, R.drawable.bitme_hair_long, R.drawable.bitme_hair_1, R.drawable.bitme_hair_2).random(),
            hairColor = listOf(0xFFFDD835.toInt(), 0xFF4E342E.toInt(), 0xFF212121.toInt(), 0xFFBF360C.toInt()).random(),
            eyesResId = listOf(R.drawable.bitme_eyes_1, R.drawable.bitme_eyes_2, R.drawable.bitme_eyes_blue, R.drawable.bitme_eyes_green).random(),
            selectedStandardModel = listOf("m1", "m2", "m3", "m4", "m5", "f1", "f2", "f3", "f4", "f5").random(),
            isPersonalized = true
        )
        baselineConfig = bitMeConfig.copy()
        PrefsHelper.saveBitMeConfig(this, bitMeConfig)

        Toast.makeText(this, "Foto analysiert!", Toast.LENGTH_SHORT).show()
    }
}
