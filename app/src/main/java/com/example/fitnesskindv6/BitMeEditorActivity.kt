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

    private var mainTab = "fashion" // fashion | wardrobe | avatar
    private var fashionFilter = "all" // all | sport | street | casual | saved | cloud
    private var wardrobeCat = "top" // top | jacket | bottom | dress | shoes | sport | glasses | headwear | watch | backpack | jewelry
    private var avatarCat = "archetype" // archetype | skin | hair | eyes | brows_nose | mouth | beard | details | poses | scenes
    private var currentStoragePath = ""
    private var cloudTemplates: List<Pair<String, BitMeProfileData>> = emptyList()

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

        // 1. GROSSE ZENTRALE 3D-LOOK VORSCHAU-BUEHNE (~44 % Hoehe)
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

        // Top Overlay: Abbrechen | Zoom | Speichern
        val topOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(10.dpPx(), 8.dpPx(), 10.dpPx(), 8.dpPx())
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP
            )
        }
        val btnCancel = makePillButton("Abbrechen", "#B30F172A", "#F8FAFC") { confirmCancel() }
        zoomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = 6.dpPx()
                marginEnd = 6.dpPx()
            }
        }
        btnSave = makePillButton("Speichern", "#E50914", "#FFFFFF") { saveBitMeToCloud() }
        topOverlay.addView(btnCancel)
        topOverlay.addView(zoomBar)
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

        // 2. DREI KLARE HAUPT-REITER: Fashion | Kleiderschrank | Avatar
        mainTabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#161A24"))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        root.addView(mainTabBar)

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

    private fun refreshAll() {
        ivPreviewMain.setImageBitmap(BitMeRenderer.render(currentConfig, 512, currentConfig.cameraView))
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
        val views = listOf("full" to "Ganz", "upper" to "Ober", "face" to "Kopf", "selfie" to "Selfie")
        for ((id, lbl) in views) {
            val active = currentConfig.cameraView == id
            zoomBar.addView(makePillButton(lbl, if (active) "#E50914" else "#990F172A", "#FFFFFF") {
                currentConfig = currentConfig.copy(cameraView = id)
                ivPreviewMain.setImageBitmap(BitMeRenderer.render(currentConfig, 512, id))
                renderZoomBar()
            })
        }
    }

    private fun renderMainTabs() {
        mainTabBar.removeAllViews()
        val tabs = listOf(
            "fashion" to "Fashion",
            "wardrobe" to "Kleiderschrank",
            "avatar" to "Avatar"
        )
        for ((id, label) in tabs) {
            val active = mainTab == id
            val btn = Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 13.5f
                setTextColor(if (active) Color.WHITE else Color.parseColor("#94A3B8"))
                setBackgroundColor(if (active) Color.parseColor("#24E50914") else Color.TRANSPARENT)
                layoutParams = LinearLayout.LayoutParams(0, 44.dpPx(), 1f)
                setOnClickListener {
                    mainTab = id
                    if (id == "fashion") currentConfig = currentConfig.copy(cameraView = "full")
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
                            ivPreviewMain.setImageBitmap(BitMeRenderer.render(currentConfig, 512, cam))
                            renderZoomBar()
                        }
                        renderSubCatsAndContent()
                    })
                }
                renderWardrobeContent()
            }

            "avatar" -> {
                val subs = listOf(
                    Triple("archetype", "Figur m1-f6", "full"),
                    Triple("skin", "Hautton", "face"),
                    Triple("hair", "Haare", "face"),
                    Triple("eyes", "Augen", "face"),
                    Triple("brows_nose", "Brauen/Nase", "face"),
                    Triple("mouth", "Mund", "face"),
                    Triple("beard", "Bart", "face"),
                    Triple("details", "Details", "face"),
                    Triple("poses", "Posen & Selfie", "full"),
                    Triple("scenes", "Szenerie", "full")
                )
                for ((id, label, cam) in subs) {
                    subCatBar.addView(makeSubChip(label, avatarCat == id) {
                        avatarCat = id
                        currentConfig = currentConfig.copy(cameraView = cam)
                        ivPreviewMain.setImageBitmap(BitMeRenderer.render(currentConfig, 512, cam))
                        renderZoomBar()
                        renderSubCatsAndContent()
                    })
                }
                renderAvatarContent()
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
            "archetype" -> {
                for (a in BitMeRenderer.archetypes) {
                    val pv = currentConfig.copy(
                        archetype = a.id, gender = a.gender, bodyShape = a.bodyShape, heightScale = a.heightScale,
                        skinTone = a.skinTone, hairStyle = a.hairStyle, hairColor = a.hairColor,
                        eyebrowStyle = a.eyebrowStyle, mouthStyle = a.mouthStyle, beardStyle = a.beardStyle
                    )
                    grid.addView(makeVisualTile(a.label, currentConfig.archetype == a.id, pv, "full") {
                        applyChange { pv.copy(savedOutfits = it.savedOutfits) }
                    })
                }
                contentContainer.addView(grid)
                addToggleChipsRow(
                    "Körperform (Community-Karte bleibt einheitlich groß)",
                    BitMeRenderer.bodyShapes.map { it.label to (currentConfig.bodyShape == it.id) }
                ) { idx ->
                    applyChange { it.copy(bodyShape = BitMeRenderer.bodyShapes[idx].id) }
                }
                // Groessen-Regler
                val hBox = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(8.dpPx(), 10.dpPx(), 8.dpPx(), 4.dpPx())
                }
                val hLbl = TextView(this).apply {
                    text = "Größe: ${(currentConfig.heightScale * 100).toInt()} %"
                    setTextColor(Color.parseColor("#CBD5E1"))
                    textSize = 12.5f
                }
                val seek = SeekBar(this).apply {
                    max = 16
                    progress = ((currentConfig.heightScale - 0.92f) * 100f).toInt().coerceIn(0, 16)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = 10.dpPx() }
                    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                            if (fromUser) {
                                val nextScale = 0.92f + p / 100f
                                hLbl.text = "Größe: ${(nextScale * 100).toInt()} %"
                                currentConfig = currentConfig.copy(heightScale = nextScale)
                                ivPreviewMain.setImageBitmap(BitMeRenderer.render(currentConfig, 512, currentConfig.cameraView))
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
            "skin" -> {
                for (st in BitMeRenderer.skinTones) {
                    val pv = currentConfig.copy(skinTone = st.hex)
                    grid.addView(makeVisualTile(st.label, currentConfig.skinTone.equals(st.hex, true), pv, "face") {
                        applyChange { it.copy(skinTone = st.hex) }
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
            "eyes" -> {
                for (es in BitMeRenderer.eyeStyles) {
                    val pv = currentConfig.copy(eyeStyle = es.id, glassesStyle = "none")
                    grid.addView(makeVisualTile(es.label, currentConfig.eyeStyle == es.id, pv, "face") {
                        applyChange { it.copy(eyeStyle = es.id) }
                    })
                }
                contentContainer.addView(grid)
                addColorSwatchRow("Augenfarbe", BitMeRenderer.eyeColors, currentConfig.eyeColor) { hex ->
                    applyChange { it.copy(eyeColor = hex) }
                }
            }
            "brows_nose" -> {
                for (eb in BitMeRenderer.eyebrowStyles) {
                    val pv = currentConfig.copy(eyebrowStyle = eb.id, glassesStyle = "none")
                    grid.addView(makeVisualTile("Braue: ${eb.label}", currentConfig.eyebrowStyle == eb.id, pv, "face") {
                        applyChange { it.copy(eyebrowStyle = eb.id) }
                    })
                }
                for (ns in BitMeRenderer.noseStyles) {
                    val pv = currentConfig.copy(noseStyle = ns.id)
                    grid.addView(makeVisualTile("Nase: ${ns.label}", currentConfig.noseStyle == ns.id, pv, "face") {
                        applyChange { it.copy(noseStyle = ns.id) }
                    })
                }
                contentContainer.addView(grid)
            }
            "mouth" -> {
                for (ms in BitMeRenderer.mouthStyles) {
                    val pv = currentConfig.copy(mouthStyle = ms.id)
                    grid.addView(makeVisualTile(ms.label, currentConfig.mouthStyle == ms.id, pv, "face") {
                        applyChange { it.copy(mouthStyle = ms.id) }
                    })
                }
                contentContainer.addView(grid)
            }
            "beard" -> {
                for (bs in BitMeRenderer.beardStyles) {
                    val pv = currentConfig.copy(beardStyle = bs.id)
                    grid.addView(makeVisualTile(bs.label, currentConfig.beardStyle == bs.id, pv, "face") {
                        applyChange { it.copy(beardStyle = bs.id) }
                    })
                }
                contentContainer.addView(grid)
                addColorSwatchRow("Bartfarbe", BitMeRenderer.hairColors.take(11), currentConfig.beardColor) { hex ->
                    applyChange { it.copy(beardColor = hex) }
                }
            }
            "details" -> {
                addToggleChipsRow(
                    "Gesichts-Details (optional)",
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
            "poses" -> {
                for (ps in BitMeRenderer.poses) {
                    val pv = currentConfig.copy(pose = ps.id)
                    val cam = if (ps.id == "selfie") "selfie" else "full"
                    grid.addView(makeVisualTile(ps.label, currentConfig.pose == ps.id, pv, cam) {
                        applyChange {
                            it.copy(pose = ps.id, cameraView = if (ps.id == "selfie") "selfie" else it.cameraView)
                        }
                    })
                }
                contentContainer.addView(grid)
            }
            "scenes" -> {
                for (sc in BitMeRenderer.scenes) {
                    val pv = currentConfig.copy(bgStyle = sc.id)
                    grid.addView(makeVisualTile(sc.label, currentConfig.bgStyle == sc.id, pv, "full", overrideBg = sc.id) {
                        applyChange { it.copy(bgStyle = sc.id) }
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

    private fun loadCloudTemplates() {
        lifecycleScope.launch {
            try {
                val snap = withContext(Dispatchers.IO) {
                    Firebase.firestore.collection("bitme_templates").limit(20).get().await()
                }
                val parsed = mutableListOf<Pair<String, BitMeProfileData>>()
                for (doc in snap.documents) {
                    @Suppress("UNCHECKED_CAST")
                    val cfgMap = doc.get("config") as? Map<String, Any> ?: continue
                    val name = doc.getString("name")?.takeIf { it.isNotBlank() } ?: "Studio-Vorlage"
                    parsed.add(name to BitMeProfileData.fromMap(cfgMap))
                }
                cloudTemplates = parsed
                if (mainTab == "fashion") renderSubCatsAndContent()
            } catch (_: Exception) {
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
                val pngBytes = withContext(Dispatchers.Default) {
                    val bmp = BitMeRenderer.render(finalCfg, 512, exportCam, forceUniformMap = true)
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
