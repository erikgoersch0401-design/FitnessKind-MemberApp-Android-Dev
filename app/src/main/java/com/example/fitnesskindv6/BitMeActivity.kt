package com.example.fitnesskindv6

import android.os.Bundle
import android.widget.Button
import android.widget.ImageView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import com.google.firebase.firestore.FirebaseFirestore

import android.widget.LinearLayout
import androidx.appcompat.widget.LinearLayoutCompat

class BitMeActivity : AppCompatActivity() {

    private lateinit var ivLayerBody: ImageView
    private lateinit var ivLayerHead: ImageView
    private lateinit var ivLayerHair: ImageView
    private lateinit var ivLayerEyes: ImageView
    private lateinit var ivLayerEyebrows: ImageView
    private lateinit var ivLayerNose: ImageView
    private lateinit var ivLayerMouth: ImageView
    private lateinit var ivLayerFacialHair: ImageView
    private lateinit var ivLayerArms: ImageView
    private lateinit var ivLayerLegs: ImageView
    private lateinit var ivLayerFeet: ImageView
    
    private lateinit var ivLayerPants: ImageView
    private lateinit var ivLayerShirt: ImageView
    private lateinit var ivLayerShoes: ImageView
    
    private lateinit var gridOptions: LinearLayoutCompat

    private data class FaceOffsets(val eyesY: Float = 0f, val noseY: Float = 0f, val mouthY: Float = 0f, val hairY: Float = 0f)

    private val headMappings: Map<Int, FaceOffsets> by lazy {
        mapOf(
            R.drawable.bitme_head_zero to FaceOffsets(0f, 0f, 0f, 0f),
            R.drawable.bitme_head_1 to FaceOffsets(0f, 0f, 0f, 0f),
            R.drawable.bitme_head_2 to FaceOffsets(5f, 5f, 5f, 5f),
            R.drawable.bitme_head_oval to FaceOffsets(-45f, -45f, -45f, -45f),
            R.drawable.bitme_head_round to FaceOffsets(-50f, -50f, -50f, -50f)
        )
    }

    private var currentConfig = BitMeConfiguration()
    private val db = FirebaseFirestore.getInstance()
    private var username: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_bit_me)

        username = PrefsHelper.getEncryptedPrefs(this).getString("username", null)

        ivLayerBody = findViewById(R.id.ivLayerBody)
        ivLayerHead = findViewById(R.id.ivLayerHead)
        ivLayerHair = findViewById(R.id.ivLayerHair)
        ivLayerEyes = findViewById(R.id.ivLayerEyes)
        ivLayerEyebrows = findViewById(R.id.ivLayerEyebrows)
        ivLayerNose = findViewById(R.id.ivLayerNose)
        ivLayerMouth = findViewById(R.id.ivLayerMouth)
        ivLayerFacialHair = findViewById(R.id.ivLayerFacialHair)
        ivLayerHair = findViewById(R.id.ivLayerHair)
        ivLayerArms = findViewById(R.id.ivLayerArms)
        ivLayerLegs = findViewById(R.id.ivLayerLegs)
        ivLayerFeet = findViewById(R.id.ivLayerFeet)
        
        ivLayerPants = findViewById(R.id.ivLayerPants)
        ivLayerShirt = findViewById(R.id.ivLayerShirt)
        ivLayerShoes = findViewById(R.id.ivLayerShoes)
        
        gridOptions = findViewById(R.id.gridOptions)

        val toolbar = findViewById<Toolbar>(R.id.toolbarBitMe)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        toolbar.setNavigationOnClickListener { finish() }

        // Sofort Zero-Hülle laden
        renderAvatar()

        loadBitMeConfig()
        setupCategoryButtons()
    }

    private fun loadBitMeConfig() {
        val currentUsername = username ?: return
        db.collection("users").document(currentUsername)
            .get()
            .addOnSuccessListener { document ->
                if (document?.exists() == true) {
                    val user = document.toObject(UserProfile::class.java)
                    user?.bitMeConfig?.let {
                        currentConfig = it
                        renderAvatar()
                    }
                } else {
                    // Default setzen beim ersten Mal (Zero Hülle)
                    currentConfig = BitMeConfiguration()
                    renderAvatar()
                    saveBitMeConfig()
                }
            }
    }

    private fun saveBitMeConfig() {
        val currentUsername = username ?: return
        db.collection("users").document(currentUsername)
            .update("bitMeConfig", currentConfig)
    }

    private fun renderAvatar() {
        val offsets = headMappings[currentConfig.headResId] ?: FaceOffsets()

        updateLayer(ivLayerFeet, currentConfig.feetResId)
        updateLayer(ivLayerLegs, currentConfig.legsResId)
        updateLayer(ivLayerArms, currentConfig.armsResId, currentConfig.skinColor)
        updateLayer(ivLayerBody, currentConfig.bodyResId, currentConfig.skinColor)
        
        // Kleidung
        updateLayer(ivLayerPants, currentConfig.pantsResId)
        updateLayer(ivLayerShirt, currentConfig.shirtResId)
        updateLayer(ivLayerShoes, currentConfig.feetResId) // Füße-ResId wird für Schuhe genutzt
        
        updateLayer(ivLayerHead, currentConfig.headResId, currentConfig.skinColor)
        
        // Gesichtszüge mit Mapping-Offsets
        updateLayer(ivLayerHair, currentConfig.hairResId, currentConfig.hairColor, offsets.hairY)
        updateLayer(ivLayerEyes, currentConfig.eyesResId, null, offsets.eyesY)
        updateLayer(ivLayerEyebrows, currentConfig.eyebrowsResId, currentConfig.hairColor, offsets.eyesY)
        updateLayer(ivLayerNose, currentConfig.noseResId, currentConfig.skinColor, offsets.noseY)
        updateLayer(ivLayerMouth, currentConfig.mouthResId, null, offsets.mouthY)
        updateLayer(ivLayerFacialHair, currentConfig.facialHairResId, currentConfig.hairColor, offsets.mouthY)
    }

    private fun updateLayer(imageView: ImageView, resId: Int, tintColor: Int? = null, translationY: Float = 0f) {
        imageView.translationY = translationY * resources.displayMetrics.density
        if (resId != 0) {
            imageView.setImageResource(resId)
            if (tintColor != null && tintColor != 0) {
                imageView.setColorFilter(tintColor, android.graphics.PorterDuff.Mode.MULTIPLY)
            } else {
                imageView.clearColorFilter()
            }
            imageView.visibility = android.view.View.VISIBLE
        } else {
            imageView.visibility = android.view.View.GONE
        }
    }

    private fun setupCategoryButtons() {
        // Körperteile (Links)
        findViewById<Button>(R.id.btnFrisur).setOnClickListener { showOptions("hair") }
        findViewById<Button>(R.id.btnKopf).setOnClickListener { showOptions("head") }
        findViewById<Button>(R.id.btnAugen).setOnClickListener { showOptions("eyes") }
        findViewById<Button>(R.id.btnNase).setOnClickListener { showOptions("nose") }
        findViewById<Button>(R.id.btnMund).setOnClickListener { showOptions("mouth") }
        findViewById<Button>(R.id.btnGesichtbehaarung).setOnClickListener { showOptions("facialHair") }
        findViewById<Button>(R.id.btnAugenbraun).setOnClickListener { showOptions("eyebrows") }
        findViewById<Button>(R.id.btnKoerper).setOnClickListener { showOptions("body") }
        findViewById<Button>(R.id.btnArme).setOnClickListener { showOptions("arms") }
        findViewById<Button>(R.id.btnBeine).setOnClickListener { showOptions("legs") }
        findViewById<Button>(R.id.btnHautfarbe).setOnClickListener { showOptions("skinColor") }
        findViewById<Button>(R.id.btnHaarfarbe).setOnClickListener { showOptions("hairColor") }
        findViewById<Button>(R.id.btnHautmerkmale).setOnClickListener { showOptions("skinFeatures") }

        // Kleidung (Rechts)
        findViewById<Button>(R.id.btnTshirt).setOnClickListener { showOptions("shirt") }
        findViewById<Button>(R.id.btnPullover).setOnClickListener { showOptions("pullover") }
        findViewById<Button>(R.id.btnHemd).setOnClickListener { showOptions("hemd") }
        findViewById<Button>(R.id.btnHose).setOnClickListener { showOptions("pants") }
        findViewById<Button>(R.id.btnSchuhe).setOnClickListener { showOptions("shoes") }

        showOptions("hair")
    }

    private fun showOptions(category: String) {
        gridOptions.removeAllViews()

        // Prüfe Voraussetzungen: Kopf, Körper, Arme, Beine müssen vom Nutzer definiert sein (nicht mehr Zero)
        val isBaseDefined = currentConfig.headResId != R.drawable.bitme_head_zero &&
                currentConfig.bodyResId != R.drawable.bitme_body_zero &&
                currentConfig.armsResId != R.drawable.bitme_arms_zero &&
                currentConfig.legsResId != R.drawable.bitme_legs_zero

        val baseCategories = listOf("head", "body", "arms", "legs")
        
        if (!isBaseDefined && !baseCategories.contains(category)) {
            // Zeige Hinweis oder lass Grid leer
            return
        }

        val items = when (category) {
            "hair" -> listOf(0, R.drawable.bitme_hair_1, R.drawable.bitme_hair_2, R.drawable.bitme_hair_3)
            "head" -> listOf(R.drawable.bitme_head_zero, R.drawable.bitme_head_1, R.drawable.bitme_head_2, R.drawable.bitme_head_oval, R.drawable.bitme_head_round)
            "eyes" -> listOf(0, R.drawable.bitme_eyes_1, R.drawable.bitme_eyes_blue, R.drawable.bitme_eyes_green)
            "nose" -> listOf(0, R.drawable.bitme_nose_1, R.drawable.bitme_nose_2, R.drawable.bitme_nose_3)
            "mouth" -> listOf(0, R.drawable.bitme_mouth_1, R.drawable.bitme_mouth_2, R.drawable.bitme_mouth_3)
            "facialHair" -> listOf(0, R.drawable.bitme_facial_hair_1)
            "eyebrows" -> listOf(0, R.drawable.bitme_eyebrows_1)
            "body" -> listOf(R.drawable.bitme_body_zero, R.drawable.bitme_body_1, R.drawable.bitme_body_2)
            "arms" -> listOf(R.drawable.bitme_arms_zero, R.drawable.bitme_arms_1, R.drawable.bitme_arms_2)
            "legs" -> listOf(R.drawable.bitme_legs_zero, R.drawable.bitme_legs_1, R.drawable.bitme_legs_2)
            "shoes" -> listOf(
                R.drawable.bitme_feet_zero,
                R.drawable.bitme_shoes_white,
                R.drawable.bitme_shoes_black,
                R.drawable.bitme_shoes_pink,
                R.drawable.bitme_shoes_red,
                R.drawable.bitme_shoes_blue,
                R.drawable.bitme_shoes_green
            )
            "pants" -> listOf(0)
            "shirt" -> listOf(0)
            "pullover" -> listOf(0)
            "hemd" -> listOf(0)
            "skinColor" -> listOf(
                R.drawable.skincolor_picture_light,
                R.drawable.skincolor_picture_medium_light,
                R.drawable.skincolor_picture_medium,
                R.drawable.skincolor_picture_medium_dark,
                R.drawable.skincolor_picture_dark
            )
            "hairColor" -> listOf(
                R.drawable.haircolor_picture_brunette,
                R.drawable.haircolor_picture_blonde,
                R.drawable.haircolor_picture_black,
                R.drawable.haircolor_picture_red,
                R.drawable.haircolor_picture_grey
            )
            "skinFeatures" -> emptyList<Int>()
            else -> emptyList()
        }

        var currentRow: LinearLayout? = null
        items.forEachIndexed { index, item ->
            if (index % 3 == 0) {
                currentRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                }
                gridOptions.addView(currentRow)
            }

            val view = ImageView(this).apply {
                val size = resources.displayMetrics.widthPixels / 4
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    setMargins(8, 8, 8, 8)
                }
                setBackgroundResource(R.drawable.bg_bitme_preview)
                
                if (item == 0 || item == R.drawable.bitme_head_zero || item == R.drawable.bitme_body_zero || 
                    item == R.drawable.bitme_arms_zero || item == R.drawable.bitme_legs_zero || item == R.drawable.bitme_feet_zero) {
                    setImageResource(R.drawable.ic_bitme_zero_option)
                } else {
                    setImageResource(item)
                    // Apply tint in preview for specific categories
                    if (category == "hair") {
                        setColorFilter(currentConfig.hairColor, android.graphics.PorterDuff.Mode.MULTIPLY)
                    } else if (category == "nose") {
                        setColorFilter(currentConfig.skinColor, android.graphics.PorterDuff.Mode.MULTIPLY)
                    }
                }
                
                setOnClickListener {
                    currentConfig = when (category) {
                        "hair" -> currentConfig.copy(hairResId = item)
                        "head" -> currentConfig.copy(headResId = item)
                        "eyes" -> currentConfig.copy(eyesResId = item)
                        "nose" -> currentConfig.copy(noseResId = item)
                        "mouth" -> currentConfig.copy(mouthResId = item)
                        "facialHair" -> currentConfig.copy(facialHairResId = item)
                        "eyebrows" -> currentConfig.copy(eyebrowsResId = item)
                        "body" -> currentConfig.copy(bodyResId = item)
                        "arms" -> currentConfig.copy(armsResId = item)
                        "legs" -> currentConfig.copy(legsResId = item)
                        "shoes" -> currentConfig.copy(feetResId = item)
                        "pants" -> currentConfig.copy(pantsResId = item)
                        "shirt" -> currentConfig.copy(shirtResId = item)
                        "pullover" -> currentConfig.copy(pulloverResId = item)
                        "hemd" -> currentConfig.copy(hemdResId = item)
                        "skinColor" -> {
                            val color = when(item) {
                                R.drawable.skincolor_picture_light -> 0xFFFFDBAC.toInt()
                                R.drawable.skincolor_picture_medium_light -> 0xFFEAB38F.toInt()
                                R.drawable.skincolor_picture_medium -> 0xFFC68642.toInt()
                                R.drawable.skincolor_picture_medium_dark -> 0xFF8D5524.toInt()
                                R.drawable.skincolor_picture_dark -> 0xFF3C2E23.toInt()
                                else -> currentConfig.skinColor
                            }
                            currentConfig.copy(skinColor = color)
                        }
                        "hairColor" -> {
                            val color = when(item) {
                                R.drawable.haircolor_picture_brunette -> 0xFF4E342E.toInt()
                                R.drawable.haircolor_picture_blonde -> 0xFFFDD835.toInt()
                                R.drawable.haircolor_picture_black -> 0xFF212121.toInt()
                                R.drawable.haircolor_picture_red -> 0xFFBF360C.toInt()
                                R.drawable.haircolor_picture_grey -> 0xFF9E9E9E.toInt()
                                else -> currentConfig.hairColor
                            }
                            currentConfig.copy(hairColor = color)
                        }
                        else -> currentConfig
                    }
                    renderAvatar()
                    saveBitMeConfig()
                    // Refresh current options to reflect new color choice if needed
                    if (category == "skinColor" || category == "hairColor") {
                        showOptions(category)
                    }
                }
            }
            currentRow?.addView(view)
        }
    }
}