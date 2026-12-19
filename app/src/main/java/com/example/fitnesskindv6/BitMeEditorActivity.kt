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
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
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
 * FitnessKind BitMe Avatar Manager v3.0 (Android nativ, 1:1 zu WebApp & Windows Member App).
 * - Grosse zentrale 3D-Look Vorschau (~45 % Screen) mit Zoom (Ganzkoerper / Oberkoerper / Gesicht / Selfie)
 * - 3 Haupt-Reiter: Fashion | Kleiderschrank | Avatar
 * - Echte gerenderte Vorschau-Kacheln fuer Outfits, Kleidung, Haare, Gesicht, Posen, Selfie & Szenerien
 * - Rueckgaengig + Wiederholen, Abbrechen mit Warnung, Speichern in Storage (bitme_renders/{uid}/) + Firestore
 * - Laedt beim Oeffnen immer den letzten gespeicherten Cloud-Stand (profilePicUrl bleibt unberuehrt)
 * - 0 UI-Emojis, kein SceneView/Filament (16-KB-sicher).
 */
class BitMeEditorActivity : AppCompatActivity() {

    private var currentConfig = BitMeProfileData()
    private var savedSnapshot = BitMeProfileData()
    private val undoStack = ArrayDeque<BitMeProfileData>()
    private val redoStack = ArrayDeque<BitMeProfileData>()

    private var mainTab = "fashion" // fashion | cloud_models | wardrobe | avatar | selfie | pet | scene
    private var fashionFilter = "all" // all | sport | street | casual | saved | cloud
    private var wardrobeCat = "top" // top | jacket | bottom | dress | shoes | sport | glasses | headwear | watch | backpack | jewelry
    private var avatarCat = "face_cam" // face_cam | hair | beard_piercing | skin_ears | eyes_brows | nose_mouth | body
    private var selfieCat = "poses" // poses | framing | bg
    private var sceneCat = "places" // places | gradients | poses
    private var currentStoragePath = ""
    private var cloudTemplates: List<Pair<String, BitMeProfileData>> = emptyList()
    private var cloudCatalogResult: BitMeCloudCatalogResult? = null
    private var cloudCatalogLoading: Boolean = false
    private var cloudCategoryFilter: String = "all"

    private lateinit var ivPreviewMain: ImageView
    private lateinit var zoomBar: LinearLayout
    private lateinit var mainTabBar: LinearLayout
    private lateinit var subCatBar: LinearLayout
    private lateinit var contentContainer: LinearLayout
    private lateinit var btnUndo: Button
    private lateinit var btnRedo: Button
    private lateinit var btnSave: Button

    private val dp by lazy { resources.displayMetrics.density }
    private fun Int.dpPx(): Int = (this * dp).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#11141C"))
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

        // 1. GROSSE ZENTRALE 3D-LOOK VORSCHAU-BUEHNE (~44 % Hoehe, Kopf frei von Buttons!)
        val stageFrame = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#0B111C"))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                0.44f
            )
        }

        ivPreviewMain = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        stageFrame.addView(ivPreviewMain)

        // Saubere obere Leiste: nur Abbrechen links und Speichern rechts (niemals ueber dem Kopf!)
        val topOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(12.dpPx(), 10.dpPx(), 12.dpPx(), 6.dpPx())
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            )
        }
        val btnCancel = makePillButton("Abbrechen", "#CC0F172A", "#F8FAFC") { confirmCancel() }
        val topSpacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }
        btnSave = makePillButton("Speichern", "#E50914", "#FFFFFF") { saveBitMeToCloud() }
        topOverlay.addView(btnCancel)
        topOverlay.addView(topSpacer)
        topOverlay.addView(btnSave)
        stageFrame.addView(topOverlay)

        // Bottom Overlay auf der Buehne: Undo / Redo links | Zufall / Standard / Foto rechts
        val bottomOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(10.dpPx(), 6.dpPx(), 10.dpPx(), 8.dpPx())
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        }
        btnUndo = makePillButton("Zurück", "#CC0F172A", "#E2E8F0") {
            if (undoStack.isNotEmpty()) {
                redoStack.addLast(currentConfig)
                currentConfig = undoStack.removeLast()
                refreshAll()
            }
        }
        btnRedo = makePillButton("Vor", "#CC0F172A", "#E2E8F0") {
            if (redoStack.isNotEmpty()) {
                undoStack.addLast(currentConfig)
                currentConfig = redoStack.removeLast()
                refreshAll()
            }
        }
        val spacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }
        val btnRandom = makePillButton("Zufall", "#CC0F172A", "#F8FAFC") {
            applyChange { BitMeRenderer.randomize(it) }
        }
        val btnReset = makePillButton("Standard", "#CC0F172A", "#F8FAFC") {
            applyChange { BitMeProfileData(savedOutfits = it.savedOutfits) }
        }
        val btnPhoto = makePillButton("Foto", "#CC7F1D1D", "#FECACA") {
            confirmDeleteBitMe()
        }
        bottomOverlay.addView(btnUndo)
        bottomOverlay.addView(btnRedo)
        bottomOverlay.addView(spacer)
        bottomOverlay.addView(btnRandom)
        bottomOverlay.addView(btnReset)
        bottomOverlay.addView(btnPhoto)
        stageFrame.addView(bottomOverlay)
        root.addView(stageFrame)

        // 1b. KOMPAKTE ZOOM-LEISTE DIREKT UNTER DER BUEHNE (0 Ueberlappung mit der Figur!)
        zoomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0F131C"))
            setPadding(8.dpPx(), 5.dpPx(), 8.dpPx(), 5.dpPx())
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        root.addView(zoomBar)

        // 2. KLARE HAUPT-REITER (horizontal scrollbar): Fashion | Kleiderschrank | Avatar | Selfie | Haustier | Szenerie
        val mainTabScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Color.parseColor("#161A24"))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        mainTabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        mainTabScroll.addView(mainTabBar)
        root.addView(mainTabScroll)

        // 3. UNTERKATEGORIEN (horizontal scrollbar)
        val subScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Color.parseColor("#131720"))
            setPadding(8.dpPx(), 7.dpPx(), 8.dpPx(), 7.dpPx())
        }
        subCatBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        subScroll.addView(subCatBar)
        root.addView(subScroll)

        // 4. SCROLLBARER KACHEL- & FARBBEREICH (~56 % Hoehe)
        val bodyScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.56f)
            setBackgroundColor(Color.parseColor("#11141C"))
        }
        contentContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(10.dpPx(), 10.dpPx(), 10.dpPx(), 20.dpPx())
        }
        bodyScroll.addView(contentContainer)
        root.addView(bodyScroll)

        refreshAll()
        loadLatestSavedBitMeFromCloud()
        loadCloudTemplates()
    }

    private fun applyChange(mutator: (BitMeProfileData) -> BitMeProfileData) {
        undoStack.addLast(currentConfig)
        if (undoStack.size > 40) undoStack.removeFirst()
        redoStack.clear()
        currentConfig = mutator(currentConfig)
        refreshAll()
    }

    private fun renderMainPreview(cam: String = currentConfig.cameraView) {
        val snapCfg = currentConfig
        ivPreviewMain.setImageBitmap(BitMeRenderer.render(snapCfg, 512, cam))
        val url = BitMeCloudCatalog.selectSpriteUrlForView(snapCfg, cam)
        if (url.isNotEmpty() && BitMeCloudCatalog.getCachedSprite(url) == null) {
            lifecycleScope.launch {
                val bmp = BitMeCloudCatalog.loadSpriteBitmap(this@BitMeEditorActivity, url)
                if (bmp != null && currentConfig.cloudSpriteFullUrl == snapCfg.cloudSpriteFullUrl) {
                    ivPreviewMain.setImageBitmap(
                        BitMeRenderer.render(currentConfig, 512, currentConfig.cameraView, cloudSpriteBitmap = bmp)
                    )
                }
            }
        }
    }

    private fun refreshAll() {
        renderMainPreview(currentConfig.cameraView)
        btnUndo.isEnabled = undoStack.isNotEmpty()
        btnUndo.alpha = if (undoStack.isNotEmpty()) 1f else 0.45f
        btnRedo.isEnabled = redoStack.isNotEmpty()
        btnRedo.alpha = if (redoStack.isNotEmpty()) 1f else 0.45f
        renderZoomBar()
        renderMainTabs()
        renderSubCatsAndContent()
    }

    private fun renderZoomBar() {
        zoomBar.removeAllViews()
        val views = listOf("full" to "Ganzkörper", "upper" to "Oberkörper", "face" to "Gesicht", "selfie" to "Selfie")
        for ((id, lbl) in views) {
            val active = currentConfig.cameraView == id
            zoomBar.addView(makePillButton(lbl, if (active) "#E50914" else "#1E2534", "#FFFFFF") {
                currentConfig = currentConfig.copy(cameraView = id)
                renderMainPreview(id)
                renderZoomBar()
            })
        }
    }

    private fun renderMainTabs() {
        mainTabBar.removeAllViews()
        val cloudCount = cloudCatalogResult?.models?.size ?: 0
        val cloudLabel = if (cloudCount > 0) "Cloud-Sprites ($cloudCount)" else "Cloud-Sprites"
        val tabs = listOf(
            "cloud_models" to cloudLabel,
            "fashion" to "Fashion",
            "wardrobe" to "Kleiderschrank",
            "avatar" to "Avatar",
            "selfie" to "Selfie",
            "pet" to "Haustier",
            "scene" to "Szenerie"
        )
        for ((id, label) in tabs) {
            val active = mainTab == id
            val btn = Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 13f
                setPadding(14.dpPx(), 0, 14.dpPx(), 0)
                setTextColor(if (active) Color.WHITE else Color.parseColor("#94A3B8"))
                setBackgroundColor(if (active) Color.parseColor("#24E50914") else Color.TRANSPARENT)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 42.dpPx())
                setOnClickListener {
                    mainTab = id
                    val nextCam = when (id) {
                        "cloud_models", "fashion", "pet", "scene" -> "full"
                        "selfie" -> "selfie"
                        "avatar" -> if (avatarCat == "body") "full" else "face"
                        else -> currentConfig.cameraView
                    }
                    currentConfig = currentConfig.copy(cameraView = nextCam)
                    refreshAll()
                }
            }
            mainTabBar.addView(btn)
        }
    }

    private fun renderSubCatsAndContent() {
        subCatBar.removeAllViews()
        contentContainer.removeAllViews()

        when (mainTab) {
            "cloud_models" -> {
                val cats = listOf(
                    "all" to "Alle Cloud-Modelle",
                    "female" to "Damen",
                    "male" to "Herren",
                    "coach" to "Coach & Personal",
                    "anatomie" to "Anatomie"
                )
                for ((id, lbl) in cats) {
                    subCatBar.addView(makeSubChip(lbl, cloudCategoryFilter == id) {
                        cloudCategoryFilter = id
                        renderSubCatsAndContent()
                    })
                }
                renderCloudModelsContent()
            }

            "fashion" -> {
                val subs = mutableListOf(
                    "all" to "Alle Styles",
                    "sport" to "Sport & Fitness",
                    "street" to "Streetwear",
                    "casual" to "Casual",
                    "saved" to "Meine (${currentConfig.savedOutfits.size})"
                )
                if (cloudTemplates.isNotEmpty()) subs.add("cloud" to "Studio (${cloudTemplates.size})")
                for ((id, label) in subs) {
                    subCatBar.addView(makeSubChip(label, fashionFilter == id) {
                        fashionFilter = id
                        renderSubCatsAndContent()
                    })
                }
                renderFashionContent()
            }

            "wardrobe" -> {
                val subs = listOf(
                    Triple("top", "Oberteil", "upper"),
                    Triple("jacket", "Jacke", "upper"),
                    Triple("bottom", "Hose", "lower"),
                    Triple("dress", "Rock/Kleid", "full"),
                    Triple("shoes", "Schuhe", "shoes"),
                    Triple("sport", "Sport-Outfit", "full"),
                    Triple("glasses", "Brille", "face"),
                    Triple("headwear", "Hut", "face"),
                    Triple("watch", "Uhr", "upper"),
                    Triple("backpack", "Rucksack", "upper"),
                    Triple("jewelry", "Schmuck", "face")
                )
                for ((id, label, cam) in subs) {
                    subCatBar.addView(makeSubChip(label, wardrobeCat == id) {
                        wardrobeCat = id
                        if (cam in listOf("face", "upper", "full")) {
                            currentConfig = currentConfig.copy(cameraView = cam)
                            renderMainPreview(cam)
                            renderZoomBar()
                        }
                        renderSubCatsAndContent()
                    })
                }
                renderWardrobeContent()
            }

            "avatar" -> {
                val subs = listOf(
                    Triple("face_cam", "Kamera / Gesicht", "face"),
                    Triple("hair", "Haare & Farben", "face"),
                    Triple("beard_piercing", "Bart & Piercings", "face"),
                    Triple("skin_ears", "Haut & Ohren", "face"),
                    Triple("eyes_brows", "Augen & Brauen", "face"),
                    Triple("nose_mouth", "Nase & Mund", "face"),
                    Triple("body", "Körperbau", "full")
                )
                for ((id, label, cam) in subs) {
                    subCatBar.addView(makeSubChip(label, avatarCat == id) {
                        avatarCat = id
                        currentConfig = currentConfig.copy(cameraView = cam)
                        renderMainPreview(cam)
                        renderZoomBar()
                        renderSubCatsAndContent()
                    })
                }
                renderAvatarContent()
            }

            "selfie" -> {
                val subs = listOf(
                    "poses" to "Selfie-Posen",
                    "framing" to "Kamera-Ausschnitt",
                    "bg" to "Selfie-Hintergründe"
                )
                for ((id, label) in subs) {
                    subCatBar.addView(makeSubChip(label, selfieCat == id) {
                        selfieCat = id
                        renderSubCatsAndContent()
                    })
                }
                renderSelfieContent()
            }

            "pet" -> {
                subCatBar.addView(makeSubChip("Haustier neben der Figur (einheitliche Größe)", true) {})
                renderPetContent()
            }

            "scene" -> {
                val subs = listOf(
                    "places" to "Szenerien & Orte",
                    "gradients" to "Farbverläufe",
                    "poses" to "Posen (Stand / Sitz / Sport)"
                )
                for ((id, label) in subs) {
                    subCatBar.addView(makeSubChip(label, sceneCat == id) {
                        sceneCat = id
                        renderSubCatsAndContent()
                    })
                }
                renderScenePoseContent()
            }
        }
    }

    private fun renderFashionContent() {
        // Eigenes Outfit benennen & speichern
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 10.dpPx())
        }
        val etName = EditText(this).apply {
            hint = "Aktuelles Outfit benennen…"
            setHintTextColor(Color.parseColor("#94A3B8"))
            setTextColor(Color.WHITE)
            textSize = 13f
            setBackgroundColor(Color.parseColor("#1A202D"))
            setPadding(10.dpPx(), 8.dpPx(), 10.dpPx(), 8.dpPx())
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = 8.dpPx() }
        }
        val btnSaveOutfit = makePillButton("Outfit sichern", "#E50914", "#FFFFFF") {
            val name = etName.text.toString().trim().ifBlank { "Mein Outfit ${currentConfig.savedOutfits.size + 1}" }
            val patch = mapOf<String, Any>(
                "topStyle" to currentConfig.topStyle, "topColor" to currentConfig.topColor,
                "jacketStyle" to currentConfig.jacketStyle, "jacketColor" to currentConfig.jacketColor,
                "bottomStyle" to currentConfig.bottomStyle, "bottomColor" to currentConfig.bottomColor,
                "shoesStyle" to currentConfig.shoesStyle, "shoesColor" to currentConfig.shoesColor,
                "glassesStyle" to currentConfig.glassesStyle, "glassesColor" to currentConfig.glassesColor, "glassesTinted" to currentConfig.glassesTinted,
                "headwear" to currentConfig.headwear, "headwearColor" to currentConfig.headwearColor,
                "watchSide" to currentConfig.watchSide, "watchColor" to currentConfig.watchColor,
                "hasBackpack" to currentConfig.hasBackpack, "backpackColor" to currentConfig.backpackColor,
                "jewelry" to currentConfig.jewelry
            )
            val newOutfit = SavedBitMeOutfit("uo_${System.currentTimeMillis()}", name, patch)
            applyChange { it.copy(savedOutfits = (listOf(newOutfit) + it.savedOutfits).take(20)) }
            Toast.makeText(this, "Outfit „$name“ vorgemerkt (Speichern sichert es in die Cloud).", Toast.LENGTH_SHORT).show()
        }
        row.addView(etName)
        row.addView(btnSaveOutfit)
        contentContainer.addView(row)

        val grid = makeTileGrid()
        when (fashionFilter) {
            "saved" -> {
                if (currentConfig.savedOutfits.isEmpty()) {
                    addInfoLabel("Noch keine eigenen Outfits gespeichert. Kombiniere Teile im Kleiderschrank und sichere sie oben mit Namen.")
                    return
                }
                for (o in currentConfig.savedOutfits) {
                    val previewCfg = BitMeProfileData.fromMap(currentConfig.toFirestoreMap() + o.patch)
                    grid.addView(makeVisualTile(o.name, false, previewCfg, "full") {
                        applyChange { previewCfg.copy(savedOutfits = it.savedOutfits) }
                    })
                }
            }
            "cloud" -> {
                for ((name, tplCfg) in cloudTemplates) {
                    grid.addView(makeVisualTile(name, false, tplCfg, "full") {
                        applyChange { tplCfg.copy(savedOutfits = it.savedOutfits) }
                    })
                }
            }
            else -> {
                val list = BitMeRenderer.fashionPresets.filter { fashionFilter == "all" || it.group == fashionFilter }
                for (preset in list) {
                    val previewCfg = preset.apply(currentConfig)
                    val selected = previewCfg.topStyle == currentConfig.topStyle && previewCfg.jacketStyle == currentConfig.jacketStyle && previewCfg.bottomStyle == currentConfig.bottomStyle
                    grid.addView(makeVisualTile(preset.label, selected, previewCfg, "full") {
                        applyChange { preset.apply(it) }
                    })
                }
            }
        }
        contentContainer.addView(grid)
    }

    private fun renderCloudModelsContent() {
        val res = cloudCatalogResult
        val statusBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(12.dpPx(), 10.dpPx(), 12.dpPx(), 10.dpPx())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#181D29"))
                setStroke(1.dpPx(), Color.parseColor("#2A3244"))
                cornerRadius = 12.dpPx().toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 10.dpPx() }
        }

        val count = res?.models?.size ?: 0
        val headerLine = when {
            cloudCatalogLoading -> "Lade BitMe Cloud-Sprites live aus der Cloud…"
            res != null && res.errorGerman.isNotEmpty() -> "Cloud-Ladefehler (0 Modelle geladen)"
            else -> "Cloud-Sprites: $count Modelle synchronisiert (einheitlich 512x512 PNG, kein 3D in der App)"
        }
        statusBox.addView(TextView(this).apply {
            text = headerLine
            setTextColor(Color.WHITE)
            textSize = 13f
            setTypeface(null, android.graphics.Typeface.BOLD)
        })

        val metaText = buildString {
            append("Quelle: ")
            append(res?.sourceLabel?.ifBlank { "Cloud Firestore (bitme_templates) + Firebase Storage" }
                ?: "Cloud Firestore (bitme_templates) + Firebase Storage")
            if (!res?.catalogVersion.isNullOrBlank()) {
                append(" · Version: ${res?.catalogVersion}")
            }
            if (!res?.syncedAtBerlin.isNullOrBlank()) {
                append("\nStand Cloud-Sync: ${res?.syncedAtBerlin}")
            }
            if (!res?.fetchedAtBerlin.isNullOrBlank()) {
                append(" · Abgerufen: ${res?.fetchedAtBerlin}")
            }
            append("\nHinweis: Nur Anzeige & Auswahl. Modelle austauschen dürfen ausschließlich Admins im Studio Manager.")
        }
        statusBox.addView(TextView(this).apply {
            text = metaText
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 11.5f
            setPadding(0, 4.dpPx(), 0, 8.dpPx())
        })

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        btnRow.addView(makePillButton(
            if (cloudCatalogLoading) "Lädt…" else "Cloud neu laden",
            "#E50914",
            "#FFFFFF"
        ) {
            if (!cloudCatalogLoading) loadCloudTemplates(forceServer = true)
        })
        if (currentConfig.cloudSpriteFullUrl.isNotBlank()) {
            btnRow.addView(makePillButton("Zurück zu 2D-BitMe", "#2A3244", "#F8FAFC") {
                applyChange {
                    it.copy(
                        cloudModelId = "",
                        cloudModelTitle = "",
                        cloudSpriteFullUrl = "",
                        cloudSpriteHeadUrl = "",
                        cloudCatalogVersion = "",
                        cloudSyncedAtBerlin = ""
                    )
                }
                Toast.makeText(this, "Eigener 2D-BitMe wieder aktiv.", Toast.LENGTH_SHORT).show()
            })
        }
        statusBox.addView(btnRow)
        contentContainer.addView(statusBox)

        if (res != null && res.errorGerman.isNotEmpty()) {
            val errBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(12.dpPx(), 10.dpPx(), 12.dpPx(), 10.dpPx())
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#2A1318"))
                    setStroke(1.dpPx(), Color.parseColor("#DC2626"))
                    cornerRadius = 12.dpPx().toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 10.dpPx() }
            }
            errBox.addView(TextView(this).apply {
                text = res.errorGerman
                setTextColor(Color.parseColor("#FCA5A5"))
                textSize = 12.5f
                setTypeface(null, android.graphics.Typeface.BOLD)
            })
            if (res.nextStepGerman.isNotEmpty()) {
                errBox.addView(TextView(this).apply {
                    text = "Nächster Schritt: ${res.nextStepGerman}"
                    setTextColor(Color.parseColor("#FECACA"))
                    textSize = 11.5f
                    setPadding(0, 4.dpPx(), 0, 0)
                })
            }
            contentContainer.addView(errBox)
            return
        }

        val allModels = res?.models.orEmpty()
        if (allModels.isEmpty()) {
            addInfoLabel(if (cloudCatalogLoading) "Cloud-Modelle werden geladen…" else "Noch keine Cloud-Sprites verfügbar.")
            return
        }

        val filtered = allModels.filter { m ->
            when (cloudCategoryFilter) {
                "female" -> m.category.startsWith("female") || m.profileData.gender == "f"
                "male" -> m.category.startsWith("male")
                "coach" -> m.category == "coach" || m.category == "personal"
                "anatomie" -> m.category == "anatomie"
                else -> true
            }
        }
        if (filtered.isEmpty()) {
            addInfoLabel("Keine Cloud-Modelle in dieser Kategorie gefunden.")
            return
        }

        val grid = makeTileGrid()
        for (model in filtered) {
            val isSel = currentConfig.cloudModelId.isNotBlank() && currentConfig.cloudModelId == model.id
            grid.addView(makeCloudSpriteTile(model, isSel))
        }
        contentContainer.addView(grid)
    }

    private fun makeCloudSpriteTile(model: BitMeCloudModel, selected: Boolean): View {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            setPadding(6.dpPx(), 6.dpPx(), 6.dpPx(), 6.dpPx())
            background = GradientDrawable().apply {
                setColor(Color.parseColor(if (selected) "#231922" else "#1A202D"))
                setStroke(if (selected) 2.dpPx() else 1.dpPx(), Color.parseColor(if (selected) "#E50914" else "#2B3447"))
                cornerRadius = 12.dpPx().toFloat()
            }
            layoutParams = GridLayout.LayoutParams().apply {
                width = 0
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(4.dpPx(), 4.dpPx(), 4.dpPx(), 4.dpPx())
            }
        }

        val iv = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(96.dpPx(), 96.dpPx())
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.parseColor("#111722"))
        }
        val cached = BitMeCloudCatalog.getCachedSprite(model.spriteFullUrl)
        if (cached != null) {
            iv.setImageBitmap(BitMeRenderer.render(model.profileData, 160, "full", overrideBg = "studio", cloudSpriteBitmap = cached))
        } else {
            iv.setImageBitmap(BitMeRenderer.render(model.profileData.copy(cloudSpriteFullUrl = "", cloudSpriteHeadUrl = ""), 128, "full", overrideBg = "studio"))
            lifecycleScope.launch {
                val bmp = BitMeCloudCatalog.loadSpriteBitmap(this@BitMeEditorActivity, model.spriteFullUrl)
                if (bmp != null) {
                    iv.setImageBitmap(BitMeRenderer.render(model.profileData, 160, "full", overrideBg = "studio", cloudSpriteBitmap = bmp))
                }
            }
        }
        tile.addView(iv)

        tile.addView(TextView(this).apply {
            text = "#%02d %s".format(model.index, model.title)
            setTextColor(Color.WHITE)
            textSize = 10.5f
            maxLines = 2
            gravity = android.view.Gravity.CENTER
            setPadding(0, 4.dpPx(), 0, 0)
        })
        tile.addView(TextView(this).apply {
            text = buildString {
                if (model.meshyDate.isNotEmpty()) append(model.meshyDate)
                if (model.hasStlReference) append(" · STL-Ref")
            }.ifEmpty { "Cloud-Sprite" }
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 9.5f
            maxLines = 1
            gravity = android.view.Gravity.CENTER
        })

        tile.setOnClickListener {
            applyChange { prev ->
                model.profileData.copy(
                    bgStyle = prev.bgStyle,
                    selfieBg = prev.selfieBg,
                    cameraView = prev.cameraView,
                    savedOutfits = prev.savedOutfits
                )
            }
            // Auch Kopf-Sprite vorab laden fuer Selfie / Community-Karte
            lifecycleScope.launch {
                BitMeCloudCatalog.loadSpriteBitmap(this@BitMeEditorActivity, model.spriteFullUrl)
                BitMeCloudCatalog.loadSpriteBitmap(this@BitMeEditorActivity, model.spriteHeadUrl)
                renderMainPreview(currentConfig.cameraView)
            }
            Toast.makeText(this, "Cloud-Sprite „${model.title}“ ausgewählt.", Toast.LENGTH_SHORT).show()
        }
        return tile
    }

    private fun renderWardrobeContent() {
        val grid = makeTileGrid()
        when (wardrobeCat) {
            "top" -> {
                for (item in BitMeRenderer.topStyles) {
                    val pv = currentConfig.copy(topStyle = item.id, jacketStyle = "none")
                    grid.addView(makeVisualTile(item.label, currentConfig.topStyle == item.id, pv, "upper") {
                        applyChange { it.copy(topStyle = item.id) }
                    })
                }
                contentContainer.addView(grid)
                addColorSwatchRow("Oberteil-Farbe", BitMeRenderer.clothingColors, currentConfig.topColor) { hex ->
                    applyChange { it.copy(topColor = hex) }
                }
            }
            "jacket" -> {
                for (item in BitMeRenderer.jacketStyles) {
                    val pv = currentConfig.copy(jacketStyle = item.id)
                    grid.addView(makeVisualTile(item.label, currentConfig.jacketStyle == item.id, pv, "upper") {
                        applyChange { it.copy(jacketStyle = item.id) }
                    })
                }
                contentContainer.addView(grid)
                addColorSwatchRow("Jacken-Farbe", BitMeRenderer.clothingColors, currentConfig.jacketColor) { hex ->
                    applyChange { it.copy(jacketColor = hex) }
                }
            }
            "bottom" -> {
                for (item in BitMeRenderer.pantsStyles) {
                    val pv = currentConfig.copy(bottomStyle = item.id)
                    grid.addView(makeVisualTile(item.label, currentConfig.bottomStyle == item.id, pv, "lower") {
                        applyChange { it.copy(bottomStyle = item.id) }
                    })
                }
                contentContainer.addView(grid)
                addColorSwatchRow("Hosen-Farbe", BitMeRenderer.clothingColors, currentConfig.bottomColor) { hex ->
                    applyChange { it.copy(bottomColor = hex) }
                }
            }
            "dress" -> {
                for (item in BitMeRenderer.dressStyles) {
                    val pv = currentConfig.copy(bottomStyle = item.id, jacketStyle = "none")
                    grid.addView(makeVisualTile(item.label, currentConfig.bottomStyle == item.id, pv, "full") {
                        applyChange { it.copy(bottomStyle = item.id, jacketStyle = if (item.id.contains("dress")) "none" else it.jacketStyle) }
                    })
                }
                contentContainer.addView(grid)
                addColorSwatchRow("Rock / Kleid Farbe", BitMeRenderer.clothingColors, currentConfig.bottomColor) { hex ->
                    applyChange { it.copy(bottomColor = hex) }
                }
            }
            "shoes" -> {
                for (item in BitMeRenderer.shoeStyles) {
                    val pv = currentConfig.copy(shoesStyle = item.id)
                    grid.addView(makeVisualTile(item.label, currentConfig.shoesStyle == item.id, pv, "shoes") {
                        applyChange { it.copy(shoesStyle = item.id) }
                    })
                }
                contentContainer.addView(grid)
                addColorSwatchRow("Schuh-Farbe", BitMeRenderer.clothingColors, currentConfig.shoesColor) { hex ->
                    applyChange { it.copy(shoesColor = hex) }
                }
            }
            "sport" -> {
                for (preset in BitMeRenderer.fashionPresets.filter { it.group == "sport" }) {
                    val pv = preset.apply(currentConfig)
                    val sel = pv.topStyle == currentConfig.topStyle && pv.bottomStyle == currentConfig.bottomStyle
                    grid.addView(makeVisualTile(preset.label, sel, pv, "full") {
                        applyChange { preset.apply(it) }
                    })
                }
                contentContainer.addView(grid)
            }
            "glasses" -> {
                for (item in BitMeRenderer.glassesStyles) {
                    val pv = currentConfig.copy(glassesStyle = item.id)
                    grid.addView(makeVisualTile(item.label, currentConfig.glassesStyle == item.id, pv, "face") {
                        applyChange { it.copy(glassesStyle = item.id) }
                    })
                }
                contentContainer.addView(grid)
                addColorSwatchRow("Brillen-Farbe", BitMeRenderer.accColors, currentConfig.glassesColor) { hex ->
                    applyChange { it.copy(glassesColor = hex, glassesStyle = if (it.glassesStyle == "none") "wayfarer" else it.glassesStyle) }
                }
                addToggleChipsRow(
                    "Gläser-Tönung",
                    listOf("Ohne Tönung" to !currentConfig.glassesTinted, "Mit Tönung (Sonnenbrille)" to currentConfig.glassesTinted)
                ) { idx ->
                    applyChange { it.copy(glassesTinted = idx == 1, glassesStyle = if (it.glassesStyle == "none") "wayfarer" else it.glassesStyle) }
                }
            }
            "headwear" -> {
                for (item in BitMeRenderer.headwearStyles) {
                    val pv = currentConfig.copy(headwear = item.id)
                    grid.addView(makeVisualTile(item.label, currentConfig.headwear == item.id, pv, "face") {
                        applyChange { it.copy(headwear = item.id) }
                    })
                }
                contentContainer.addView(grid)
                addColorSwatchRow("Kopfbedeckung-Farbe", BitMeRenderer.accColors, currentConfig.headwearColor) { hex ->
                    applyChange { it.copy(headwearColor = hex, headwear = if (it.headwear == "none") "cap" else it.headwear) }
                }
            }
            "watch" -> {
                for (item in BitMeRenderer.watchSides) {
                    val pv = currentConfig.copy(watchSide = item.id)
                    grid.addView(makeVisualTile(item.label, currentConfig.watchSide == item.id, pv, "upper") {
                        applyChange { it.copy(watchSide = item.id) }
                    })
                }
                contentContainer.addView(grid)
                addColorSwatchRow("Uhr-Farbe", BitMeRenderer.accColors, currentConfig.watchColor) { hex ->
                    applyChange { it.copy(watchColor = hex, watchSide = if (it.watchSide == "none") "left" else it.watchSide) }
                }
            }
            "backpack" -> {
                grid.addView(makeVisualTile("Ohne Rucksack", !currentConfig.hasBackpack, currentConfig.copy(hasBackpack = false), "upper") {
                    applyChange { it.copy(hasBackpack = false) }
                })
                grid.addView(makeVisualTile("Mit Rucksack", currentConfig.hasBackpack, currentConfig.copy(hasBackpack = true), "upper") {
                    applyChange { it.copy(hasBackpack = true) }
                })
                contentContainer.addView(grid)
                addColorSwatchRow("Rucksack-Farbe", BitMeRenderer.accColors, currentConfig.backpackColor) { hex ->
                    applyChange { it.copy(backpackColor = hex, hasBackpack = true) }
                }
            }
            "jewelry" -> {
                for (item in BitMeRenderer.jewelryStyles) {
                    val pv = currentConfig.copy(jewelry = item.id)
                    grid.addView(makeVisualTile(item.label, currentConfig.jewelry == item.id, pv, "upper") {
                        applyChange { it.copy(jewelry = item.id) }
                    })
                }
                contentContainer.addView(grid)
            }
        }
    }

    private fun renderAvatarContent() {
        val grid = makeTileGrid()
        when (avatarCat) {
            "face_cam" -> {
                for (fs in BitMeRenderer.faceShapes) {
                    val pv = currentConfig.copy(faceShape = fs.id, glassesStyle = "none")
                    grid.addView(makeVisualTile("Gesicht: ${fs.label}", currentConfig.faceShape == fs.id, pv, "face") {
                        applyChange { it.copy(faceShape = fs.id) }
                    })
                }
                for (a in BitMeRenderer.archetypes) {
                    val pv = currentConfig.copy(
                        archetype = a.id, gender = a.gender, bodyShape = a.bodyShape, heightScale = a.heightScale,
                        skinTone = a.skinTone, hairStyle = a.hairStyle, hairColor = a.hairColor,
                        eyebrowStyle = a.eyebrowStyle, mouthStyle = a.mouthStyle, beardStyle = a.beardStyle
                    )
                    grid.addView(makeVisualTile(a.label, currentConfig.archetype == a.id, pv, "face") {
                        applyChange { pv.copy(savedOutfits = it.savedOutfits) }
                    })
                }
                contentContainer.addView(grid)
            }
            "hair" -> {
                for (hs in BitMeRenderer.hairStyles) {
                    val pv = currentConfig.copy(hairStyle = hs.id, headwear = "none")
                    grid.addView(makeVisualTile(hs.label, currentConfig.hairStyle == hs.id, pv, "face") {
                        applyChange { it.copy(hairStyle = hs.id) }
                    })
                }
                contentContainer.addView(grid)
                addColorSwatchRow("Haarfarbe", BitMeRenderer.hairColors, currentConfig.hairColor) { hex ->
                    applyChange { it.copy(hairColor = hex) }
                }
                addColorSwatchRow("Strähnen (optional)", BitMeRenderer.highlightColors, currentConfig.hairHighlightColor) { hex ->
                    applyChange { it.copy(hairHighlightColor = hex) }
                }
            }
            "beard_piercing" -> {
                for (bs in BitMeRenderer.beardStyles) {
                    val pv = currentConfig.copy(beardStyle = bs.id)
                    grid.addView(makeVisualTile(bs.label, currentConfig.beardStyle == bs.id, pv, "face") {
                        applyChange { it.copy(beardStyle = bs.id) }
                    })
                }
                for (pe in BitMeRenderer.piercingEarStyles) {
                    val pv = currentConfig.copy(piercingEar = pe.id)
                    grid.addView(makeVisualTile(pe.label, currentConfig.piercingEar == pe.id, pv, "face") {
                        applyChange { it.copy(piercingEar = pe.id) }
                    })
                }
                for (pn in BitMeRenderer.piercingNoseStyles) {
                    val pv = currentConfig.copy(piercingNose = pn.id)
                    grid.addView(makeVisualTile(pn.label, currentConfig.piercingNose == pn.id, pv, "face") {
                        applyChange { it.copy(piercingNose = pn.id) }
                    })
                }
                for (pb in BitMeRenderer.piercingBrowStyles) {
                    val pv = currentConfig.copy(piercingBrow = pb.id, glassesStyle = "none")
                    grid.addView(makeVisualTile(pb.label, currentConfig.piercingBrow == pb.id, pv, "face") {
                        applyChange { it.copy(piercingBrow = pb.id) }
                    })
                }
                contentContainer.addView(grid)
                addColorSwatchRow("Bartfarbe", BitMeRenderer.hairColors.take(11), currentConfig.beardColor) { hex ->
                    applyChange { it.copy(beardColor = hex) }
                }
                addColorSwatchRow("Piercing-Farbe", BitMeRenderer.piercingColors, currentConfig.piercingColor) { hex ->
                    applyChange { it.copy(piercingColor = hex) }
                }
                addToggleChipsRow(
                    "Brille & Tönung (Schnellwahl)",
                    BitMeRenderer.glassesStyles.map { it.label to (currentConfig.glassesStyle == it.id) } +
                        listOf((if (currentConfig.glassesTinted) "Tönung: An" else "Tönung: Aus") to currentConfig.glassesTinted)
                ) { idx ->
                    if (idx < BitMeRenderer.glassesStyles.size) {
                        val gs = BitMeRenderer.glassesStyles[idx].id
                        applyChange { it.copy(glassesStyle = gs) }
                    } else {
                        applyChange { it.copy(glassesTinted = !it.glassesTinted, glassesStyle = if (it.glassesStyle == "none") "wayfarer" else it.glassesStyle) }
                    }
                }
            }
            "skin_ears" -> {
                for (st in BitMeRenderer.skinTones) {
                    val pv = currentConfig.copy(skinTone = st.hex)
                    grid.addView(makeVisualTile(st.label, currentConfig.skinTone.equals(st.hex, true), pv, "face") {
                        applyChange { it.copy(skinTone = st.hex) }
                    })
                }
                for (ea in BitMeRenderer.earStyles) {
                    val pv = currentConfig.copy(earStyle = ea.id, headwear = "none")
                    grid.addView(makeVisualTile("Ohren: ${ea.label}", currentConfig.earStyle == ea.id, pv, "face") {
                        applyChange { it.copy(earStyle = ea.id) }
                    })
                }
                for (ec in BitMeRenderer.earAccessories) {
                    val pv = currentConfig.copy(earAccessory = ec.id, headwear = "none")
                    grid.addView(makeVisualTile(ec.label, currentConfig.earAccessory == ec.id, pv, "face") {
                        applyChange { it.copy(earAccessory = ec.id) }
                    })
                }
                contentContainer.addView(grid)
                addToggleChipsRow(
                    "Haut-Details (optional)",
                    listOf(
                        "Sommersprossen: ${if (currentConfig.hasFreckles) "An" else "Aus"}" to currentConfig.hasFreckles,
                        "Charakter-Falten: ${if (currentConfig.hasWrinkles) "An" else "Aus"}" to currentConfig.hasWrinkles
                    )
                ) { idx ->
                    applyChange {
                        if (idx == 0) it.copy(hasFreckles = !it.hasFreckles) else it.copy(hasWrinkles = !it.hasWrinkles)
                    }
                }
            }
            "eyes_brows" -> {
                for (es in BitMeRenderer.eyeStyles) {
                    val pv = currentConfig.copy(eyeStyle = es.id, glassesStyle = "none")
                    grid.addView(makeVisualTile("Auge: ${es.label}", currentConfig.eyeStyle == es.id, pv, "face") {
                        applyChange { it.copy(eyeStyle = es.id) }
                    })
                }
                for (eb in BitMeRenderer.eyebrowStyles) {
                    val pv = currentConfig.copy(eyebrowStyle = eb.id, glassesStyle = "none")
                    grid.addView(makeVisualTile("Braue: ${eb.label}", currentConfig.eyebrowStyle == eb.id, pv, "face") {
                        applyChange { it.copy(eyebrowStyle = eb.id) }
                    })
                }
                contentContainer.addView(grid)
                addColorSwatchRow("Augenfarbe", BitMeRenderer.eyeColors, currentConfig.eyeColor) { hex ->
                    applyChange { it.copy(eyeColor = hex) }
                }
            }
            "nose_mouth" -> {
                for (ns in BitMeRenderer.noseStyles) {
                    val pv = currentConfig.copy(noseStyle = ns.id)
                    grid.addView(makeVisualTile("Nase: ${ns.label}", currentConfig.noseStyle == ns.id, pv, "face") {
                        applyChange { it.copy(noseStyle = ns.id) }
                    })
                }
                for (ms in BitMeRenderer.mouthStyles) {
                    val pv = currentConfig.copy(mouthStyle = ms.id)
                    grid.addView(makeVisualTile("Mund: ${ms.label}", currentConfig.mouthStyle == ms.id, pv, "face") {
                        applyChange { it.copy(mouthStyle = ms.id) }
                    })
                }
                contentContainer.addView(grid)
            }
            "body" -> {
                for (bs in BitMeRenderer.bodyShapes) {
                    val pv = currentConfig.copy(bodyShape = bs.id)
                    grid.addView(makeVisualTile(bs.label, currentConfig.bodyShape == bs.id, pv, "full") {
                        applyChange { it.copy(bodyShape = bs.id) }
                    })
                }
                contentContainer.addView(grid)
                val hBox = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(8.dpPx(), 10.dpPx(), 8.dpPx(), 4.dpPx())
                }
                val hLbl = TextView(this).apply {
                    text = "Größe: ${(currentConfig.heightScale * 100).toInt()} % (Karte bleibt einheitlich)"
                    setTextColor(Color.parseColor("#CBD5E1"))
                    textSize = 12f
                }
                val seek = SeekBar(this).apply {
                    max = 16
                    progress = ((currentConfig.heightScale - 0.92f) * 100f).toInt().coerceIn(0, 16)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = 10.dpPx() }
                    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                            if (fromUser) {
                                val nextScale = 0.92f + p / 100f
                                hLbl.text = "Größe: ${(nextScale * 100).toInt()} % (Karte bleibt einheitlich)"
                                currentConfig = currentConfig.copy(heightScale = nextScale)
                                renderMainPreview(currentConfig.cameraView)
                            }
                        }
                        override fun onStartTrackingTouch(sb: SeekBar?) {}
                        override fun onStopTrackingTouch(sb: SeekBar?) {}
                    })
                }
                hBox.addView(hLbl)
                hBox.addView(seek)
                contentContainer.addView(hBox)
            }
        }
    }

    private fun renderSelfieContent() {
        val grid = makeTileGrid()
        when (selfieCat) {
            "poses" -> {
                for (sp in BitMeRenderer.selfiePoses) {
                    val pv = currentConfig.copy(selfiePose = sp.id, pose = sp.pose, mouthStyle = sp.mouth, eyeStyle = sp.eye)
                    grid.addView(makeVisualTile(sp.label, currentConfig.selfiePose == sp.id, pv, "selfie") {
                        applyChange { it.copy(selfiePose = sp.id, pose = sp.pose, mouthStyle = sp.mouth, eyeStyle = sp.eye, cameraView = "selfie") }
                    })
                }
                contentContainer.addView(grid)
            }
            "framing" -> {
                val opts = listOf("face" to "Gesicht (Nah)", "upper" to "Oberkörper & Pose")
                for ((id, lbl) in opts) {
                    val pv = currentConfig.copy(selfieCamera = id)
                    grid.addView(makeVisualTile(lbl, currentConfig.selfieCamera == id, pv, "selfie") {
                        applyChange { it.copy(selfieCamera = id, cameraView = "selfie") }
                    })
                }
                contentContainer.addView(grid)
            }
            "bg" -> {
                val list = listOf(BitMeOption("use_scene", "Wie Szenerie")) + BitMeRenderer.scenes
                for (sc in list) {
                    val effBg = if (sc.id == "use_scene") currentConfig.bgStyle else sc.id
                    val pv = currentConfig.copy(selfieBg = sc.id, bgStyle = effBg)
                    grid.addView(makeVisualTile(sc.label, currentConfig.selfieBg == sc.id, pv, "selfie", overrideBg = effBg) {
                        applyChange { it.copy(selfieBg = sc.id, cameraView = "selfie") }
                    })
                }
                contentContainer.addView(grid)
            }
        }
    }

    private fun renderPetContent() {
        val grid = makeTileGrid()
        for (ps in BitMeRenderer.petStyles) {
            val pv = currentConfig.copy(petStyle = ps.id)
            grid.addView(makeVisualTile(ps.label, currentConfig.petStyle == ps.id, pv, "full") {
                applyChange { it.copy(petStyle = ps.id, cameraView = "full") }
            })
        }
        contentContainer.addView(grid)
        addColorSwatchRow("Haustier-Farbe", BitMeRenderer.petColors, currentConfig.petColor) { hex ->
            applyChange { it.copy(petColor = hex, petStyle = if (it.petStyle == "none") "dog_puppy" else it.petStyle, cameraView = "full") }
        }
    }

    private fun renderScenePoseContent() {
        val grid = makeTileGrid()
        when (sceneCat) {
            "places" -> {
                for (sc in BitMeRenderer.scenesPlaces) {
                    val pv = currentConfig.copy(bgStyle = sc.id)
                    grid.addView(makeVisualTile(sc.label, currentConfig.bgStyle == sc.id, pv, "full", overrideBg = sc.id) {
                        applyChange { it.copy(bgStyle = sc.id) }
                    })
                }
                contentContainer.addView(grid)
            }
            "gradients" -> {
                for (sc in BitMeRenderer.scenesGradients) {
                    val pv = currentConfig.copy(bgStyle = sc.id)
                    grid.addView(makeVisualTile(sc.label, currentConfig.bgStyle == sc.id, pv, "full", overrideBg = sc.id) {
                        applyChange { it.copy(bgStyle = sc.id) }
                    })
                }
                contentContainer.addView(grid)
            }
            "poses" -> {
                for (ps in BitMeRenderer.poses) {
                    val pv = currentConfig.copy(pose = ps.id)
                    grid.addView(makeVisualTile(ps.label, currentConfig.pose == ps.id, pv, "full") {
                        applyChange { it.copy(pose = ps.id) }
                    })
                }
                contentContainer.addView(grid)
            }
        }
    }

    private fun makeTileGrid(): GridLayout = GridLayout(this).apply {
        columnCount = 3
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun makeVisualTile(
        label: String,
        selected: Boolean,
        previewCfg: BitMeProfileData,
        cam: String,
        overrideBg: String? = "gradient_slate",
        onClick: () -> Unit
    ): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(6.dpPx(), 6.dpPx(), 6.dpPx(), 6.dpPx())
            background = GradientDrawable().apply {
                setColor(Color.parseColor(if (selected) "#2A151B" else "#1A202D"))
                cornerRadius = 12.dpPx().toFloat()
                setStroke(2.dpPx(), Color.parseColor(if (selected) "#E50914" else "#283244"))
            }
            val lp = GridLayout.LayoutParams().apply {
                width = 0
                height = ViewGroup.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(4.dpPx(), 4.dpPx(), 4.dpPx(), 4.dpPx())
            }
            layoutParams = lp
            setOnClickListener { onClick() }
        }
        val iv = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(82.dpPx(), 82.dpPx())
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(BitMeRenderer.render(previewCfg, 128, cam, overrideBg = overrideBg))
        }
        val tv = TextView(this).apply {
            text = label
            setTextColor(if (selected) Color.WHITE else Color.parseColor("#CBD5E1"))
            textSize = 11f
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(0, 4.dpPx(), 0, 0)
        }
        card.addView(iv)
        card.addView(tv)
        return card
    }

    private fun addColorSwatchRow(title: String, list: List<BitMeOption>, activeHex: String, onPick: (String) -> Unit) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(10.dpPx(), 10.dpPx(), 10.dpPx(), 10.dpPx())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#181D29"))
                cornerRadius = 12.dpPx().toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = 10.dpPx()
            }
        }
        box.addView(TextView(this).apply {
            text = title
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 11.5f
            setPadding(0, 0, 0, 8.dpPx())
        })
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (item in list) {
            val sel = activeHex.equals(item.hex, ignoreCase = true)
            val sw = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(32.dpPx(), 32.dpPx()).apply { marginEnd = 8.dpPx() }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (item.hex.isNotBlank()) Color.parseColor(item.hex) else Color.parseColor("#334155"))
                    setStroke(if (sel) 3.dpPx() else 1.dpPx(), if (sel) Color.parseColor("#E50914") else Color.parseColor("#64748B"))
                }
                setOnClickListener { onPick(item.hex) }
            }
            row.addView(sw)
        }
        scroll.addView(row)
        box.addView(scroll)
        contentContainer.addView(box)
    }

    private fun addToggleChipsRow(title: String, items: List<Pair<String, Boolean>>, onPick: (Int) -> Unit) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(10.dpPx(), 10.dpPx(), 10.dpPx(), 10.dpPx())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#181D29"))
                cornerRadius = 12.dpPx().toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = 10.dpPx()
            }
        }
        box.addView(TextView(this).apply {
            text = title
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 11.5f
            setPadding(0, 0, 0, 8.dpPx())
        })
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        items.forEachIndexed { idx, (lbl, active) ->
            row.addView(makeSubChip(lbl, active) { onPick(idx) })
        }
        scroll.addView(row)
        box.addView(scroll)
        contentContainer.addView(box)
    }

    private fun addInfoLabel(msg: String) {
        contentContainer.addView(TextView(this).apply {
            text = msg
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 13f
            setPadding(8.dpPx(), 12.dpPx(), 8.dpPx(), 12.dpPx())
        })
    }

    private fun makePillButton(label: String, bgHex: String, textHex: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 11.5f
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setTextColor(Color.parseColor(textHex))
            setPadding(10.dpPx(), 6.dpPx(), 10.dpPx(), 6.dpPx())
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = 20.dpPx().toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = 4.dpPx()
            }
            setOnClickListener { onClick() }
        }

    private fun makeSubChip(label: String, active: Boolean, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 12f
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setTextColor(if (active) Color.WHITE else Color.parseColor("#CBD5E1"))
            setPadding(11.dpPx(), 6.dpPx(), 11.dpPx(), 6.dpPx())
            background = GradientDrawable().apply {
                setColor(Color.parseColor(if (active) "#E50914" else "#1D2433"))
                cornerRadius = 10.dpPx().toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = 6.dpPx()
            }
            setOnClickListener { onClick() }
        }

    private fun loadLatestSavedBitMeFromCloud() {
        val uid = getSharedPreferences("user_data", MODE_PRIVATE).getString("uid", null)?.trim().orEmpty()
        if (uid.isEmpty()) return
        lifecycleScope.launch {
            try {
                val doc = withContext(Dispatchers.IO) {
                    Firebase.firestore.collection("users").document(uid).get().await()
                }
                if (doc.exists()) {
                    @Suppress("UNCHECKED_CAST")
                    val map = doc.get("bitMeProfile") as? Map<String, Any>
                    currentStoragePath = doc.getString("bitMeImagePath") ?: ""
                    if (map != null) {
                        val loaded = BitMeProfileData.fromMap(map)
                        currentConfig = loaded
                        savedSnapshot = loaded
                        undoStack.clear()
                        redoStack.clear()
                        refreshAll()
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun loadCloudTemplates(forceServer: Boolean = false) {
        cloudCatalogLoading = true
        if (mainTab == "cloud_models") renderSubCatsAndContent()
        lifecycleScope.launch {
            val result = BitMeCloudCatalog.loadCatalog(this@BitMeEditorActivity, forceServer)
            cloudCatalogLoading = false
            cloudCatalogResult = result
            cloudTemplates = result.models.map { it.name to it.profileData }
            renderMainTabs()
            if (mainTab == "cloud_models" || mainTab == "fashion") {
                renderSubCatsAndContent()
            }
            if (forceServer && result.errorGerman.isEmpty()) {
                Toast.makeText(
                    this@BitMeEditorActivity,
                    "${result.models.size} Cloud-Sprites frisch geladen (${result.syncedAtBerlin}).",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun saveBitMeToCloud() {
        val uid = getSharedPreferences("user_data", MODE_PRIVATE).getString("uid", null)?.trim().orEmpty()
        if (uid.isEmpty()) {
            Toast.makeText(this, "Bitte zuerst anmelden, um deinen BitMe zu speichern.", Toast.LENGTH_LONG).show()
            return
        }
        btnSave.isEnabled = false
        btnSave.text = "Speichert…"

        lifecycleScope.launch {
            try {
                val nextVer = (currentConfig.version + 1).coerceAtLeast(3)
                val now = System.currentTimeMillis()
                val finalCfg = currentConfig.copy(version = nextVer, updatedAt = now)
                // Einheitliche 512x512 Groesse fuer Profil, Freunde, Chat & Community-Karte!
                val exportCam = if (finalCfg.cameraView == "selfie") "selfie" else "full"
                val activeSprite = BitMeCloudCatalog.loadActiveSpriteForProfile(
                    this@BitMeEditorActivity,
                    finalCfg,
                    exportCam
                )
                val pngBytes = withContext(Dispatchers.Default) {
                    val bmp = BitMeRenderer.render(
                        finalCfg,
                        512,
                        exportCam,
                        forceUniformMap = true,
                        cloudSpriteBitmap = activeSprite
                    )
                    val baos = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
                    baos.toByteArray()
                }

                val storagePath = "bitme_renders/$uid/bitme_v${nextVer}_$now.png"
                val downloadUrl = withContext(Dispatchers.IO) {
                    val ref = FirebaseStorage.getInstance().reference.child(storagePath)
                    ref.putBytes(pngBytes).await()
                    ref.downloadUrl.await().toString()
                }

                withContext(Dispatchers.IO) {
                    // profilePicUrl wird NIEMALS ueberschrieben!
                    val payload = mapOf(
                        "bitMeProfile" to finalCfg.toFirestoreMap(),
                        "bitMeImageUrl" to downloadUrl,
                        "bitMeImagePath" to storagePath,
                        "useBitMeAvatar" to true,
                        "bitMeUpdatedAt" to now
                    )
                    Firebase.firestore.collection("users").document(uid)
                        .set(payload, SetOptions.merge()).await()
                }

                PrefsHelper.saveBitMeProfile(this@BitMeEditorActivity, finalCfg)
                currentConfig = finalCfg
                savedSnapshot = finalCfg
                currentStoragePath = storagePath
                undoStack.clear()
                redoStack.clear()
                refreshAll()
                Toast.makeText(this@BitMeEditorActivity, "BitMe gespeichert & auf Profil/Karte aktiv!", Toast.LENGTH_SHORT).show()
                finish()
            } catch (e: Exception) {
                Toast.makeText(this@BitMeEditorActivity, "Speichern fehlgeschlagen: ${e.localizedMessage ?: "Cloud-Fehler"}", Toast.LENGTH_LONG).show()
            } finally {
                btnSave.isEnabled = true
                btnSave.text = "Speichern"
            }
        }
    }

    private fun confirmDeleteBitMe() {
        AlertDialog.Builder(this)
            .setTitle("BitMe entfernen?")
            .setMessage("Dein BitMe wird deaktiviert und dein normales Profilfoto bleibt unverändert erhalten.")
            .setPositiveButton("Foto nutzen") { _, _ -> deleteBitMeKeepPhoto() }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun deleteBitMeKeepPhoto() {
        val uid = getSharedPreferences("user_data", MODE_PRIVATE).getString("uid", null)?.trim().orEmpty()
        if (uid.isEmpty()) return
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (currentStoragePath.isNotBlank()) {
                        try { FirebaseStorage.getInstance().reference.child(currentStoragePath).delete().await() } catch (_: Exception) {}
                    }
                    Firebase.firestore.collection("users").document(uid)
                        .set(mapOf("useBitMeAvatar" to false, "bitMeImageUrl" to "", "bitMeImagePath" to "", "bitMeUpdatedAt" to System.currentTimeMillis()), SetOptions.merge())
                        .await()
                }
                PrefsHelper.clearBitMeProfile(this@BitMeEditorActivity)
                Toast.makeText(this@BitMeEditorActivity, "BitMe deaktiviert – dein Profilfoto ist wieder aktiv.", Toast.LENGTH_SHORT).show()
                finish()
            } catch (e: Exception) {
                Toast.makeText(this@BitMeEditorActivity, "Fehler: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun confirmCancel() {
        if (currentConfig != savedSnapshot) {
            AlertDialog.Builder(this)
                .setTitle("Änderungen verwerfen?")
                .setMessage("Du hast ungespeicherte Änderungen an deinem BitMe. Möchtest du wirklich abbrechen?")
                .setPositiveButton("Verwerfen") { _, _ -> finish() }
                .setNegativeButton("Weiter bearbeiten", null)
                .show()
        } else {
            finish()
        }
    }
}
