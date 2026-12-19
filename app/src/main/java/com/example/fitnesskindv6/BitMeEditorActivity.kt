package com.example.fitnesskindv6

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.google.firebase.Firebase
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.firestore
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Hochwertiger nativer BitMe Editor & Prompt-Renderer fuer FitnessKindV6 (Android).
 * Kein natives 3D (SceneView/Filament entfernt), einheitliche 512x512 Cloud-Speicherung
 * in Firebase Storage (bitme_renders/{uid}/...) + Firestore (users/{uid}) ohne profilePicUrl zu ueberschreiben.
 */
class BitMeEditorActivity : AppCompatActivity() {

    private var currentConfig = BitMeProfileData()
    private var initialSnapshot = BitMeProfileData()
    private val undoStack = ArrayDeque<BitMeProfileData>()
    private var activeTab = "face" // face | accessories | outfits | background | prompt
    private var previewMode = "standard" // standard | phone | map
    private var currentStoragePath = ""
    private var cloudTemplates: List<Pair<String, BitMeProfileData>> = emptyList()

    private lateinit var ivPreviewMain: ImageView
    private lateinit var ivPreviewMini: ImageView
    private lateinit var tvStatusMeta: TextView
    private lateinit var controlsContainer: LinearLayout
    private lateinit var tabBar: LinearLayout
    private lateinit var btnUndo: Button
    private lateinit var btnSave: Button

    private val dp by lazy { resources.displayMetrics.density }
    private fun Int.dpPx(): Int = (this * dp).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#111216"))
        }
        setContentView(root)

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { confirmCancel() }
        })

        // Top Bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(12.dpPx(), 10.dpPx(), 12.dpPx(), 10.dpPx())
            setBackgroundColor(Color.parseColor("#000000"))
        }
        val btnBack = makeCompactButton("Abbrechen", "#334155") { confirmCancel() }
        val tvTitle = TextView(this).apply {
            text = "BitMe Editor"
            setTextColor(Color.WHITE)
            textSize = 18f
            setTypeface(null, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = 12.dpPx()
            }
        }
        btnUndo = makeCompactButton("Zurück (0)", "#334155") {
            if (undoStack.isNotEmpty()) {
                currentConfig = undoStack.removeLast()
                refreshAll()
            }
        }
        topBar.addView(btnBack)
        topBar.addView(tvTitle)
        topBar.addView(btnUndo)
        root.addView(topBar)

        // Preview Section (fix oben)
        val previewBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(12.dpPx(), 10.dpPx(), 12.dpPx(), 8.dpPx())
            setBackgroundColor(Color.parseColor("#181920"))
        }

        val prevModeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        prevModeRow.addView(makeCompactButton("1:1 Standard", "#CC1818") { previewMode = "standard"; updatePreview() })
        prevModeRow.addView(spaceH(6))
        prevModeRow.addView(makeCompactButton("Handy 9:16", "#334155") { previewMode = "phone"; updatePreview() })
        prevModeRow.addView(spaceH(6))
        prevModeRow.addView(makeCompactButton("Karte & Chat", "#334155") { previewMode = "map"; updatePreview() })
        previewBox.addView(prevModeRow)

        val previewImgRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 8.dpPx(), 0, 4.dpPx())
        }
        ivPreviewMain = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(154.dpPx(), 154.dpPx())
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = borderedBox(Color.parseColor("#242630"), Color.parseColor("#CC1818"), 16f)
        }
        ivPreviewMini = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(58.dpPx(), 58.dpPx()).apply { marginStart = 12.dpPx() }
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = borderedBox(Color.parseColor("#242630"), Color.parseColor("#CC1818"), 29f)
            visibility = View.GONE
        }
        previewImgRow.addView(ivPreviewMain)
        previewImgRow.addView(ivPreviewMini)
        previewBox.addView(previewImgRow)

        tvStatusMeta = TextView(this).apply {
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 11f
            gravity = Gravity.CENTER
        }
        previewBox.addView(tvStatusMeta)

        // Action Row (Zufall, Zuruecksetzen, Loeschen)
        val utilRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 6.dpPx(), 0, 2.dpPx())
        }
        utilRow.addView(makeCompactButton("Zufall", "#334155") {
            pushUndo()
            currentConfig = BitMeRenderer.randomProfile().copy(version = currentConfig.version)
            refreshAll()
        })
        utilRow.addView(spaceH(6))
        utilRow.addView(makeCompactButton("Zurücksetzen", "#334155") {
            pushUndo()
            currentConfig = BitMeProfileData(version = currentConfig.version)
            refreshAll()
        })
        utilRow.addView(spaceH(6))
        utilRow.addView(makeCompactButton("BitMe löschen (Foto)", "#7F1D1D") { confirmDeleteBitMe() })
        previewBox.addView(utilRow)
        root.addView(previewBox)

        // Tabs Bar
        val tabScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Color.parseColor("#111216"))
        }
        tabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(10.dpPx(), 8.dpPx(), 10.dpPx(), 8.dpPx())
        }
        tabScroll.addView(tabBar)
        root.addView(tabScroll)

        // Scrollable Controls
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        controlsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14.dpPx(), 8.dpPx(), 14.dpPx(), 20.dpPx())
        }
        scroll.addView(controlsContainer)
        root.addView(scroll)

        // Bottom Save Button
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(12.dpPx(), 8.dpPx(), 12.dpPx(), 10.dpPx())
            setBackgroundColor(Color.parseColor("#000000"))
        }
        btnSave = Button(this).apply {
            text = "BitMe rendern & in Cloud speichern"
            setTextColor(Color.WHITE)
            background = borderedBox(Color.parseColor("#CC1818"), Color.parseColor("#CC1818"), 10f)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 46.dpPx())
            setOnClickListener { saveBitMeToCloud() }
        }
        bottomBar.addView(btnSave)
        root.addView(bottomBar)

        loadExistingFromCloud()
        loadTemplatesFromCloud()
        refreshAll()
    }

    private fun pushUndo() {
        undoStack.addLast(currentConfig)
        if (undoStack.size > 35) undoStack.removeFirst()
    }

    private fun updateConfig(transform: (BitMeProfileData) -> BitMeProfileData) {
        pushUndo()
        currentConfig = transform(currentConfig)
        refreshAll()
    }

    private fun refreshAll() {
        btnUndo.text = "Zurück (${undoStack.size})"
        btnUndo.isEnabled = undoStack.isNotEmpty()
        btnUndo.alpha = if (undoStack.isNotEmpty()) 1f else 0.5f
        updatePreview()
        renderTabs()
        renderControls()
    }

    private fun updatePreview() {
        val bmp = BitMeRenderer.renderBitmap(currentConfig, 512)
        ivPreviewMain.setImageBitmap(bmp)
        when (previewMode) {
            "phone" -> {
                ivPreviewMain.layoutParams = LinearLayout.LayoutParams(110.dpPx(), 165.dpPx())
                ivPreviewMini.visibility = View.GONE
                tvStatusMeta.text = "Handy-Verhältnis (9:16) · Einheitliche Safe-Zone · Version v${currentConfig.version}"
            }
            "map" -> {
                ivPreviewMain.layoutParams = LinearLayout.LayoutParams(92.dpPx(), 92.dpPx())
                ivPreviewMini.setImageBitmap(bmp)
                ivPreviewMini.visibility = View.VISIBLE
                tvStatusMeta.text = "Community-Karte & Chat-Größe · Alle BitMes gleich groß · v${currentConfig.version}"
            }
            else -> {
                ivPreviewMain.layoutParams = LinearLayout.LayoutParams(154.dpPx(), 154.dpPx())
                ivPreviewMini.visibility = View.GONE
                tvStatusMeta.text = "1:1 Standard (512x512 PNG) · Quelle: Cloud (users / bitme_renders) · v${currentConfig.version}"
            }
        }
    }

    private fun renderTabs() {
        tabBar.removeAllViews()
        val tabs = listOf(
            "face" to "Gesicht & Haare",
            "accessories" to "Accessoires",
            "outfits" to "Klamotten & Outfits",
            "background" to "Hintergrund",
            "prompt" to "Prompt & Vorlagen"
        )
        tabs.forEach { (key, label) ->
            val col = if (activeTab == key) "#CC1818" else "#262936"
            tabBar.addView(makeCompactButton(label, col) {
                activeTab = key
                renderTabs()
                renderControls()
            })
            tabBar.addView(spaceH(6))
        }
    }

    private fun renderControls() {
        controlsContainer.removeAllViews()
        when (activeTab) {
            "face" -> {
                addColorRow("Hautfarbe", BitMeRenderer.SKIN_TONES, currentConfig.skinTone) { hex -> updateConfig { it.copy(skinTone = hex) } }
                addOptionRow("Haare (Form)", BitMeRenderer.HAIR_STYLES, currentConfig.hairStyle) { id -> updateConfig { it.copy(hairStyle = id) } }
                addColorRow("Haarfarbe", BitMeRenderer.HAIR_COLORS, currentConfig.hairColor) { hex -> updateConfig { it.copy(hairColor = hex) } }
                addOptionRow("Augenform", BitMeRenderer.EYE_STYLES, currentConfig.eyeStyle) { id -> updateConfig { it.copy(eyeStyle = id) } }
                addColorRow("Augenfarbe", BitMeRenderer.EYE_COLORS, currentConfig.eyeColor) { hex -> updateConfig { it.copy(eyeColor = hex) } }
                addOptionRow("Mund / Ausdruck", BitMeRenderer.MOUTH_STYLES, currentConfig.mouthStyle) { id -> updateConfig { it.copy(mouthStyle = id) } }
                addOptionRow("Bart", BitMeRenderer.BEARD_STYLES, currentConfig.beardStyle) { id -> updateConfig { it.copy(beardStyle = id) } }
            }
            "accessories" -> {
                addOptionRow("Brille hinzufügen / entfernen", BitMeRenderer.GLASSES_STYLES, currentConfig.glassesStyle) { id -> updateConfig { it.copy(glassesStyle = id) } }
                if (currentConfig.glassesStyle != "none") {
                    addColorRow("Brillenfarbe (Gelb, Schwarz, weitere)", BitMeRenderer.GLASSES_COLORS, currentConfig.glassesColor) { hex -> updateConfig { it.copy(glassesColor = hex) } }
                    addOptionRow(
                        "Brillen-Tönung",
                        listOf(BitMeOption("false", "Ohne Tönung (Klar)"), BitMeOption("true", "Mit Tönung (Sonnenbrille)")),
                        currentConfig.glassesTinted.toString()
                    ) { v -> updateConfig { it.copy(glassesTinted = v == "true") } }
                }
                addOptionRow("Uhr / Tracker (links & rechts)", BitMeRenderer.WATCH_SIDES, currentConfig.watchSide) { id -> updateConfig { it.copy(watchSide = id) } }
                if (currentConfig.watchSide != "none") {
                    addColorRow("Uhr-Farbe", BitMeRenderer.WATCH_COLORS, currentConfig.watchColor) { hex -> updateConfig { it.copy(watchColor = hex) } }
                }
                addOptionRow(
                    "Rucksack / Gym-Bag",
                    listOf(BitMeOption("false", "Ohne Rucksack"), BitMeOption("true", "Mit Rucksack")),
                    currentConfig.hasBackpack.toString()
                ) { v -> updateConfig { it.copy(hasBackpack = v == "true") } }
                if (currentConfig.hasBackpack) {
                    addColorRow("Rucksack-Farbe", BitMeRenderer.BACKPACK_COLORS, currentConfig.backpackColor) { hex -> updateConfig { it.copy(backpackColor = hex) } }
                }
                addOptionRow("Kopf-Accessoire", BitMeRenderer.HEADWEAR_STYLES, currentConfig.headwear) { id -> updateConfig { it.copy(headwear = id) } }
                if (currentConfig.headwear != "none") {
                    addColorRow("Farbe Kopf-Accessoire", BitMeRenderer.CLOTHING_COLORS, currentConfig.headwearColor) { hex -> updateConfig { it.copy(headwearColor = hex) } }
                }
            }
            "outfits" -> {
                addSectionHeader("Studio- & Fitness-Outfits (1-Klick-Presets)")
                val presetScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
                val presetRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                BitMeRenderer.STUDIO_OUTFITS.forEach { preset ->
                    presetRow.addView(makeCompactButton(preset.label, "#7F1D1D") {
                        updateConfig { preset.apply(it) }
                    })
                    presetRow.addView(spaceH(6))
                }
                presetScroll.addView(presetRow)
                controlsContainer.addView(presetScroll)
                controlsContainer.addView(spaceV(10))

                addOptionRow("Oberteil", BitMeRenderer.TOP_STYLES, currentConfig.topStyle) { id -> updateConfig { it.copy(topStyle = id) } }
                addColorRow("Oberteil-Farbe", BitMeRenderer.CLOTHING_COLORS, currentConfig.topColor) { hex -> updateConfig { it.copy(topColor = hex) } }
                addOptionRow("Hose", BitMeRenderer.BOTTOM_STYLES, currentConfig.bottomStyle) { id -> updateConfig { it.copy(bottomStyle = id) } }
                addColorRow("Hosen-Farbe", BitMeRenderer.CLOTHING_COLORS, currentConfig.bottomColor) { hex -> updateConfig { it.copy(bottomColor = hex) } }
                addOptionRow("Schuhe", BitMeRenderer.SHOE_STYLES, currentConfig.shoesStyle) { id -> updateConfig { it.copy(shoesStyle = id) } }
                addColorRow("Schuh-Farbe", BitMeRenderer.CLOTHING_COLORS, currentConfig.shoesColor) { hex -> updateConfig { it.copy(shoesColor = hex) } }
            }
            "background" -> {
                addOptionRow(
                    "Hintergrund (transparent oder Studio-Verlauf)",
                    BitMeRenderer.BG_STYLES.map { BitMeOption(it.first, it.second) },
                    currentConfig.bgStyle
                ) { id -> updateConfig { it.copy(bgStyle = id) } }
                val info = TextView(this).apply {
                    text = "Alle BitMes werden im festen 512x512-Format gerendert und erscheinen auf Community-Karte, Profil, Freunden und Chat exakt gleich groß. Dein normales Community-Profilbild bleibt unverändert erhalten."
                    setTextColor(Color.parseColor("#CBD5E1"))
                    textSize = 12f
                    setPadding(10.dpPx(), 10.dpPx(), 10.dpPx(), 10.dpPx())
                    background = borderedBox(Color.parseColor("#1E293B"), Color.parseColor("#334155"), 10f)
                }
                controlsContainer.addView(info)
            }
            "prompt" -> {
                addSectionHeader("Prompt-Rendersystem (Beschreibung -> BitMe)")
                val etPrompt = EditText(this).apply {
                    hint = "z. B. Blonde lange Haare, gelbe getönte Brille, Uhr rechts, Rucksack, Hoodie"
                    setText(currentConfig.promptUsed)
                    setTextColor(Color.WHITE)
                    setHintTextColor(Color.parseColor("#94A3B8"))
                    setPadding(12.dpPx(), 10.dpPx(), 12.dpPx(), 10.dpPx())
                    background = borderedBox(Color.parseColor("#1E293B"), Color.parseColor("#475569"), 8f)
                }
                controlsContainer.addView(etPrompt)
                controlsContainer.addView(spaceV(8))
                controlsContainer.addView(makeCompactButton("Prompt anwenden & live rendern", "#CC1818") {
                    val txt = etPrompt.text.toString().trim()
                    val (parsed, hits) = BitMeRenderer.parsePrompt(txt, currentConfig)
                    pushUndo()
                    currentConfig = parsed
                    refreshAll()
                    val msg = if (hits.isNotEmpty()) "Erkannt: ${hits.joinToString(", ")}" else "Prompt übernommen."
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                })
                controlsContainer.addView(spaceV(14))
                addSectionHeader("Studio-Vorlagen aus der Cloud (${cloudTemplates.size})")
                if (cloudTemplates.isEmpty()) {
                    val empty = TextView(this).apply {
                        text = "Noch keine Studio-Vorlagen in der Cloud (bitme_templates). Neue Vorlagen werden im WebTool Inhalt-Editor angelegt."
                        setTextColor(Color.parseColor("#94A3B8"))
                        textSize = 12f
                    }
                    controlsContainer.addView(empty)
                } else {
                    val tplScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
                    val tplRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    cloudTemplates.forEach { (name, cfg) ->
                        tplRow.addView(makeCompactButton(name, "#334155") {
                            updateConfig { cfg.copy(version = currentConfig.version) }
                            Toast.makeText(this, "Vorlage „$name“ geladen", Toast.LENGTH_SHORT).show()
                        })
                        tplRow.addView(spaceH(6))
                    }
                    tplScroll.addView(tplRow)
                    controlsContainer.addView(tplScroll)
                }
            }
        }
    }

    private fun addSectionHeader(title: String) {
        val tv = TextView(this).apply {
            text = title
            setTextColor(Color.parseColor("#E2E8F0"))
            textSize = 13f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, 4.dpPx(), 0, 6.dpPx())
        }
        controlsContainer.addView(tv)
    }

    private fun addOptionRow(title: String, items: List<BitMeOption>, selectedId: String, onSelect: (String) -> Unit) {
        addSectionHeader(title)
        val hsv = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        items.forEach { item ->
            val col = if (item.id == selectedId) "#CC1818" else "#262936"
            row.addView(makeCompactButton(item.label, col) { onSelect(item.id) })
            row.addView(spaceH(6))
        }
        hsv.addView(row)
        controlsContainer.addView(hsv)
        controlsContainer.addView(spaceV(10))
    }

    private fun addColorRow(title: String, items: List<BitMeColorOption>, selectedHex: String, onSelect: (String) -> Unit) {
        addSectionHeader(title)
        val hsv = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        items.forEach { item ->
            val isSel = item.hex.equals(selectedHex, ignoreCase = true)
            val swatch = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(34.dpPx(), 34.dpPx())
                contentDescription = item.label
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor(item.hex))
                    setStroke(if (isSel) 3.dpPx() else 1.dpPx(), if (isSel) Color.parseColor("#EF4444") else Color.parseColor("#64748B"))
                }
                setOnClickListener { onSelect(item.hex) }
            }
            row.addView(swatch)
            row.addView(spaceH(8))
        }
        hsv.addView(row)
        controlsContainer.addView(hsv)
        controlsContainer.addView(spaceV(10))
    }

    private fun makeCompactButton(label: String, bgHex: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 12f
            setTextColor(Color.WHITE)
            minimumHeight = 0
            minHeight = 0
            minimumWidth = 0
            minWidth = 0
            setPadding(12.dpPx(), 7.dpPx(), 12.dpPx(), 7.dpPx())
            background = borderedBox(Color.parseColor(bgHex), Color.parseColor("#475569"), 8f)
            setOnClickListener { onClick() }
        }
    }

    private fun borderedBox(fillColor: Int, strokeColor: Int, radiusDp: Float): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * dp
            setColor(fillColor)
            setStroke(1.dpPx(), strokeColor)
        }
    }

    private fun spaceH(dpVal: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(dpVal.dpPx(), 1) }
    private fun spaceV(dpVal: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, dpVal.dpPx()) }

    private fun loadExistingFromCloud() {
        val local = PrefsHelper.loadBitMeProfile(this)
        if (local != null) {
            currentConfig = local
            initialSnapshot = local
        }
        val uid = PrefsHelper.getEncryptedPrefs(this).getString("uid", null)?.trim().orEmpty()
        if (uid.isEmpty()) return
        lifecycleScope.launch {
            try {
                val doc = Firebase.firestore.collection("users").document(uid).get().await()
                @Suppress("UNCHECKED_CAST")
                val map = doc.get("bitMeProfile") as? Map<String, Any>
                currentStoragePath = doc.getString("bitMeImagePath").orEmpty()
                if (map != null) {
                    currentConfig = BitMeProfileData.fromMap(map)
                    initialSnapshot = currentConfig
                    PrefsHelper.saveBitMeProfile(this@BitMeEditorActivity, currentConfig)
                    refreshAll()
                }
            } catch (_: Exception) {}
        }
    }

    private fun loadTemplatesFromCloud() {
        lifecycleScope.launch {
            try {
                val snap = Firebase.firestore.collection("bitme_templates").limit(40).get().await()
                cloudTemplates = snap.documents.mapNotNull { doc ->
                    val name = doc.getString("name")?.trim().orEmpty().ifBlank { "Vorlage" }
                    @Suppress("UNCHECKED_CAST")
                    val cfgMap = doc.get("config") as? Map<String, Any>
                    if (cfgMap != null) name to BitMeProfileData.fromMap(cfgMap) else null
                }
                if (activeTab == "prompt") renderControls()
            } catch (_: Exception) {}
        }
    }

    private fun saveBitMeToCloud() {
        val uid = PrefsHelper.getEncryptedPrefs(this).getString("uid", null)?.trim().orEmpty()
        if (uid.isEmpty()) {
            Toast.makeText(this, "Bitte zuerst anmelden.", Toast.LENGTH_SHORT).show()
            return
        }
        btnSave.isEnabled = false
        btnSave.text = "Rendere & speichere in Cloud…"
        lifecycleScope.launch {
            try {
                val now = System.currentTimeMillis()
                val nextCfg = currentConfig.copy(version = currentConfig.version + 1, updatedAt = now)
                val pngBytes = withContext(Dispatchers.Default) {
                    val bmp = BitMeRenderer.renderBitmap(nextCfg, 512)
                    val baos = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.PNG, 96, baos)
                    baos.toByteArray()
                }
                val storagePath = "bitme_renders/$uid/avatar_$now.png"
                val ref = FirebaseStorage.getInstance().reference.child(storagePath)
                ref.putBytes(pngBytes).await()
                val downloadUrl = ref.downloadUrl.await().toString()

                // WICHTIG: profilePicUrl wird niemals ueberschrieben!
                val payload = mapOf(
                    "bitMeProfile" to nextCfg.toFirestoreMap(),
                    "bitMeImageUrl" to downloadUrl,
                    "bitMeImagePath" to storagePath,
                    "useBitMeAvatar" to true,
                    "bitMeUpdatedAt" to now
                )
                Firebase.firestore.collection("users").document(uid)
                    .set(payload, SetOptions.merge()).await()

                currentConfig = nextCfg
                initialSnapshot = nextCfg
                currentStoragePath = storagePath
                PrefsHelper.saveBitMeProfile(this@BitMeEditorActivity, nextCfg)
                Toast.makeText(this@BitMeEditorActivity, "BitMe v${nextCfg.version} in der Cloud gespeichert!", Toast.LENGTH_SHORT).show()
                finish()
            } catch (e: Exception) {
                btnSave.isEnabled = true
                btnSave.text = "BitMe rendern & in Cloud speichern"
                Toast.makeText(this@BitMeEditorActivity, "Speichern fehlgeschlagen: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun confirmDeleteBitMe() {
        AlertDialog.Builder(this)
            .setTitle("BitMe löschen")
            .setMessage("Dein BitMe wird entfernt und dein normales Community-Profilbild wieder angezeigt. Fortfahren?")
            .setPositiveButton("Löschen") { _, _ -> deleteBitMeInCloud() }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun deleteBitMeInCloud() {
        val uid = PrefsHelper.getEncryptedPrefs(this).getString("uid", null)?.trim().orEmpty()
        if (uid.isEmpty()) return
        lifecycleScope.launch {
            try {
                if (currentStoragePath.isNotBlank()) {
                    try { FirebaseStorage.getInstance().reference.child(currentStoragePath).delete().await() } catch (_: Exception) {}
                }
                Firebase.firestore.collection("users").document(uid).set(
                    mapOf(
                        "useBitMeAvatar" to false,
                        "bitMeImageUrl" to "",
                        "bitMeImagePath" to "",
                        "bitMeUpdatedAt" to System.currentTimeMillis()
                    ),
                    SetOptions.merge()
                ).await()
                PrefsHelper.clearBitMeProfile(this@BitMeEditorActivity)
                Toast.makeText(this@BitMeEditorActivity, "BitMe gelöscht – normales Profilbild ist wieder aktiv.", Toast.LENGTH_SHORT).show()
                finish()
            } catch (e: Exception) {
                Toast.makeText(this@BitMeEditorActivity, "Fehler beim Löschen: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun confirmCancel() {
        if (currentConfig != initialSnapshot) {
            AlertDialog.Builder(this)
                .setTitle("Ungespeicherte Änderungen")
                .setMessage("Du hast ungespeicherte Änderungen am BitMe. Wirklich abbrechen und verwerfen?")
                .setPositiveButton("Verwerfen") { _, _ -> finish() }
                .setNegativeButton("Weiter bearbeiten", null)
                .show()
        } else {
            finish()
        }
    }
}
