package com.example.fitnesskindv6

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class BitMeChatAssistantActivity : AppCompatActivity() {

    private lateinit var btnBack: ImageButton
    private lateinit var btnGallery: ImageButton
    private lateinit var rvChat: RecyclerView
    private lateinit var optionsContainer: View
    private lateinit var assistantMainContent: View
    private lateinit var photoSelectionScreen: View
    private lateinit var btnPhotoBack: ImageButton
    private lateinit var ivSelectedPhoto: ImageView
    
    private lateinit var btnClearChat: ImageButton
    private lateinit var tvAssistantGreeting: TextView
    private lateinit var llOptionsList: LinearLayout
    
    private val messages = mutableListOf<ChatMessage>()
    private lateinit var chatAdapter: ChatAdapter
    
    private var bitMeConfig = BitMeConfiguration()
    private var selectedBitmap: Bitmap? = null
    
    private enum class ChatLevel { MAIN, SUB, CONFIRM }
    private var currentLevel = ChatLevel.MAIN
    private var lastMainOption: String? = null
    private val universalBack = "zurück, zeig mir die vorherige Liste"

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_bitme_chat_assistant)

        bitMeConfig = PrefsHelper.loadBitMeConfig(this) ?: BitMeConfiguration()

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
        llOptionsList = findViewById(R.id.llOptionsList)
        
        setupCrownbotButtons()
        updateGreeting()

        chatAdapter = ChatAdapter(messages, { option -> handleOptionClick(option) }, { /* Long click */ })
        rvChat.layoutManager = LinearLayoutManager(this)
        rvChat.adapter = chatAdapter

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

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[galleryPermission] == false) {
            Toast.makeText(this, "Galerie-Berechtigung erforderlich", Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateGreeting() {
        val username = PrefsHelper.getEncryptedPrefs(this).getString("username", null) ?: "Sportler"
        tvAssistantGreeting.text = "Hallo $username!\nIch bin der BitME-Assistent."
    }

    private fun showClearChatDialog() {
        AlertDialog.Builder(this)
            .setTitle("Chat leeren?")
            .setMessage("Möchtest du wirklich den gesamten Chatverlauf löschen?")
            .setPositiveButton("Löschen") { _, _ ->
                messages.clear()
                chatAdapter.notifyDataSetChanged()
                showMainMenu()
                rvChat.isVisible = false
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun setupCrownbotButtons() {
        showMainMenu()
    }

    private fun updateBottomOptions(options: List<String>) {
        llOptionsList.removeAllViews()
        val density = resources.displayMetrics.density
        
        for (option in options) {
            val btn = com.google.android.material.button.MaterialButton(this).apply {
                text = option
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    (48 * density).toInt()
                ).apply { 
                    setMargins(0, 0, 0, (12 * density).toInt())
                }
                isAllCaps = false
                textSize = 14f
                cornerRadius = (24 * density).toInt()
                setBackgroundColor(0xFF1A1A1A.toInt())
                setTextColor(Color.WHITE)
                strokeColor = ColorStateList.valueOf(Color.RED)
                strokeWidth = (1 * density).toInt()
                setPadding((24 * density).toInt(), 0, (24 * density).toInt(), 0)
                setOnClickListener {
                    if (currentLevel == ChatLevel.MAIN) {
                        handleCrownbotOption(option)
                    } else {
                        handleOptionClick(option)
                    }
                }
            }
            llOptionsList.addView(btn)
        }
    }

    private fun handleCrownbotOption(option: String, isBack: Boolean = false) {
        if (!isBack) {
            addMessage(ChatMessage(option, true))
        }
        
        lastMainOption = option
        currentLevel = ChatLevel.SUB
        
        val aiText = when {
            option.contains("Assistent funktioniert") -> "Gut das du fragst. Als der BitMe-Assistent bin ich ein Chat basierender Bot. Du hast zuvor ein Foto ausgewählt. Mit Hilfe von deiner Auswahl, wird dein ganz persönlicher BitME erstellt. Da die Möglichkeit besteht das Du nicht möchtest, dass dein BitME 1:1 so aussieht wie auf dem Foto oder generell Anpassungen getroffen werden sollen, diene ich Dir um dies klar für die Anfrage zusammenzufassen. Wähle dafür gerne eine Sache aus, die besprochen werden soll. Wenn alles soweit passt, klicke einfach auf den Button unten, um die Anfrage einzureichen"
            option.contains("1 Frisur") -> "Welche Haarfarbe soll dein Bitme haben?"
            option.contains("2 Hautfarbe") -> "Nenn mir bitte die Hautfarbe für dein BitME"
            option.contains("3 Oberkörper") -> "Zeit zum stylen. Was soll dein BitME am Oberkörper tragen?"
            option.contains("4 Hose") -> "Sitzt oder zu locker? Welche Hose solls sein?"
            option.contains("5 Schuhe") -> "Sollte nicht drücken. Los besprechen wir welche Schuhe es sein sollen."
            option.contains("6 Accessoire") -> "Die Ergänzung zum jeden Outfit. Was ist dein Stil?"
            else -> "Was möchtest du anpassen?"
        }

        val subOptions = when {
            option.contains("1 Frisur") -> listOf("Blond", "Brünett", "Schwarz", "Weiß", "Rot", "Blau", "Grün", "Pink", "öffne die Farbpalette", universalBack)
            option.contains("2 Hautfarbe") -> listOf("Hellerfarbton", "dunklerfarbton", universalBack)
            option.contains("3 Oberkörper") -> listOf("T-Shirt", "Pullover", "Sport-BH", "Tanktop", "Hemd", "Collegejacke", "Trikot", universalBack)
            option.contains("4 Hose") -> listOf("Schorts", "Jogginghose", "Leggings", "Trikot-Shorts", universalBack)
            option.contains("5 Schuhe") -> listOf("Sneaker", universalBack)
            option.contains("6 Accessoire") -> listOf("Uhr", "Armband", "Haargummi", "Rucksack", "Ringe", "Piercing", "Brille", "Kopfbedeckung", "Kette", universalBack)
            else -> listOf(universalBack, "Fertig & Speichern")
        }
        
        addMessage(ChatMessage(aiText, false))
        updateBottomOptions(subOptions)
        
        rvChat.isVisible = true
    }

    private fun checkGalleryPermission() = ContextCompat.checkSelfPermission(this, galleryPermission) == PackageManager.PERMISSION_GRANTED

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
        PrefsHelper.saveBitMeConfig(this, bitMeConfig)
        
        Toast.makeText(this, "Foto analysiert!", Toast.LENGTH_SHORT).show()
        // Nach der Analyse bleiben wir im Assistenten-View. 
        // Der Foto-Screen wird nur durch expliziten Klick auf das Galerie-Icon geöffnet.
    }

    private fun addMessage(msg: ChatMessage) {
        messages.add(msg)
        chatAdapter.notifyItemInserted(messages.size - 1)
        rvChat.postDelayed({
            rvChat.scrollToPosition(messages.size - 1)
        }, 100)
    }

    private fun handleOptionClick(option: String) {
        if (option == universalBack) {
            when (currentLevel) {
                ChatLevel.CONFIRM -> {
                    lastMainOption?.let { handleCrownbotOption(it, isBack = true) } ?: showMainMenu()
                }
                ChatLevel.SUB, ChatLevel.MAIN -> {
                    showMainMenu()
                }
            }
            return
        }

        addMessage(ChatMessage(option, true))
        
        when (option) {
            "Fertig & Speichern" -> {
                PrefsHelper.saveBitMeConfig(this, bitMeConfig)
                Toast.makeText(this, "BitMe personalisiert und gespeichert!", Toast.LENGTH_SHORT).show()
                finish()
            }
            "Blond", "Brünett", "Schwarz", "Weiß", "Rot", "Blau", "Grün", "Pink" -> {
                val color = when(option) {
                    "Schwarz" -> 0xFF212121.toInt()
                    "Blond" -> 0xFFFDD835.toInt()
                    "Brünett" -> 0xFF4E342E.toInt()
                    "Rot" -> 0xFFBF360C.toInt()
                    "Weiß" -> 0xFFFFFFFF.toInt()
                    "Blau" -> 0xFF2196F3.toInt()
                    "Grün" -> 0xFF4CAF50.toInt()
                    "Pink" -> 0xFFE91E63.toInt()
                    else -> bitMeConfig.hairColor
                }
                bitMeConfig = bitMeConfig.copy(hairColor = color, isPersonalized = true)
                showConfirmationMessage()
            }
            "Hellerfarbton", "dunklerfarbton" -> {
                val color = when(option) {
                    "Hellerfarbton" -> 0xFFFFDBAC.toInt()
                    "dunklerfarbton" -> 0xFF3C2E23.toInt()
                    else -> bitMeConfig.skinColor
                }
                bitMeConfig = bitMeConfig.copy(skinColor = color, isPersonalized = true)
                showConfirmationMessage()
            }
            "T-Shirt" -> {
                bitMeConfig = bitMeConfig.copy(shirtResId = 1, pulloverResId = 0, hemdResId = 0, isPersonalized = true)
                showConfirmationMessage()
            }
            "Pullover" -> {
                bitMeConfig = bitMeConfig.copy(shirtResId = 0, pulloverResId = 1, hemdResId = 0, isPersonalized = true)
                showConfirmationMessage()
            }
            "Hemd" -> {
                bitMeConfig = bitMeConfig.copy(shirtResId = 0, pulloverResId = 0, hemdResId = 1, isPersonalized = true)
                showConfirmationMessage()
            }
            "Sport-BH", "Tanktop", "Collegejacke", "Trikot" -> {
                bitMeConfig = bitMeConfig.copy(shirtResId = 1, isPersonalized = true)
                showConfirmationMessage()
            }
            "Schorts", "Trikot-Shorts" -> {
                bitMeConfig = bitMeConfig.copy(pantsResId = 1, lowerBodyResId = 1, isPersonalized = true)
                showConfirmationMessage()
            }
            "Jogginghose", "Leggings" -> {
                bitMeConfig = bitMeConfig.copy(pantsResId = 2, lowerBodyResId = 2, isPersonalized = true)
                showConfirmationMessage()
            }
            "Sneaker" -> {
                bitMeConfig = bitMeConfig.copy(feetResId = R.drawable.bitme_shoes_black, isPersonalized = true)
                showConfirmationMessage()
            }
            "Uhr", "Armband", "Haargummi", "Rucksack", "Ringe", "Piercing", "Brille", "Kopfbedeckung", "Kette" -> {
                bitMeConfig = bitMeConfig.copy(accessoryResId = 1, isPersonalized = true)
                showConfirmationMessage()
            }
            "öffne die Farbpalette" -> {
                addMessage(ChatMessage("Ich öffne die Farbpalette für dich...", false))
                showConfirmationMessage()
            }
            else -> {
                showConfirmationMessage()
            }
        }
    }

    private fun showConfirmationMessage() {
        currentLevel = ChatLevel.CONFIRM
        addMessage(ChatMessage("Alles klar, gemerkt! Möchtest du noch etwas anpassen?", false))
        updateBottomOptions(listOf(universalBack, "Fertig & Speichern"))
    }

    private fun showMainMenu() {
        currentLevel = ChatLevel.MAIN
        lastMainOption = null
        val mainOptions = listOf(
            "❓ 0 Wie der Assistent funktioniert",
            "✂️ 1 Frisur",
            "🎨 2 Hautfarbe",
            "👕 3 Oberkörper Kleidung",
            "👖 4 Hose",
            "👟 5 Schuhe",
            "👓 6 Accessoire"
        )
        updateBottomOptions(mainOptions)
    }
}
