package com.example.fitnesskindv6

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import io.github.sceneview.SceneView
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.LightNode
import com.google.android.filament.EntityManager
import com.google.android.filament.LightManager
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Quaternion
import dev.romainguy.kotlin.math.lookAt
import dev.romainguy.kotlin.math.degrees
import kotlinx.coroutines.launch
import com.google.firebase.firestore.FirebaseFirestore

class BitMe3DActivity : AppCompatActivity() {

    private lateinit var sceneView: SceneView
    private lateinit var loadingProgressBar: ProgressBar
    private var currentConfig = BitMeConfiguration()
    
    private val selectionButtons = mutableMapOf<String, TextView>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_bitme_3d)

        currentConfig = PrefsHelper.loadBitMeConfig(this) ?: BitMeConfiguration()

        sceneView = findViewById(R.id.sceneView)
        setupLights()
        loadingProgressBar = findViewById(R.id.loadingProgressBar)
        val btnBack = findViewById<ImageButton>(R.id.btnBack)
        val btnSave = findViewById<ImageButton>(R.id.btnSave)
        val btnPersonalize = findViewById<Button>(R.id.btnPersonalize)

        btnBack.setOnClickListener { finish() }
        
        btnSave.setOnClickListener {
            saveConfiguration()
        }

        btnPersonalize.setOnClickListener {
            val intent = Intent(this, BitMePhotoActivity::class.java)
            startActivity(intent)
        }

        updatePersonalizeButtonBorder(btnPersonalize)
        setupSelectionGrid()
        
        // Modell basierend auf Config laden
        update3DModel()
    }

    private fun setupLights() {
        val lightIntensity = 50_000.0f // Optimized intensity

        // 4 corner light positions for even illumination
        val positions = listOf(
            Float3(-2f, 2f, 2f),   // Top Left Front
            Float3(2f, 2f, 2f),    // Top Right Front
            Float3(-2f, -2f, 2f),  // Bottom Left Front
            Float3(2f, -2f, 2f)    // Bottom Right Front
        )

        positions.forEach { pos ->
            val entity = EntityManager.get().create()
            LightManager.Builder(LightManager.Type.DIRECTIONAL)
                .intensity(lightIntensity)
                .build(sceneView.engine, entity)

            val lightNode = LightNode(sceneView.engine, entity).apply {
                position = pos
                // Point towards the model at (0, 0, -4)
                lookAt(Float3(0f, 0f, -4f))
            }
            sceneView.addChild(lightNode)
        }

        // Top-down light to fill shadows on top of the head/shoulders
        val topEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .intensity(lightIntensity * 0.7f)
            .build(sceneView.engine, topEntity)

        val topLight = LightNode(sceneView.engine, topEntity).apply {
            position = Float3(0f, 5f, -4f)
            lookAt(Float3(0f, 0f, -4f))
        }
        sceneView.addChild(topLight)

        // Subtle back light to separate model from background
        val backEntity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .intensity(lightIntensity * 0.5f)
            .build(sceneView.engine, backEntity)

        val backLight = LightNode(sceneView.engine, backEntity).apply {
            position = Float3(0f, 0f, -8f)
            lookAt(Float3(0f, 0f, -4f))
        }
        sceneView.addChild(backLight)
    }

    private fun updatePersonalizeButtonBorder(button: Button) {
        val hasCamera = androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val hasGallery = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.READ_MEDIA_IMAGES) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else {
            androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.READ_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED
        }

        val color = if (hasCamera && hasGallery) android.graphics.Color.GREEN else android.graphics.Color.RED
        val drawable = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = 12f // Adjust based on your style
            setStroke(4, color)
            setColor(android.graphics.Color.parseColor("#1A1A1A")) // Match button background
        }
        button.background = drawable
    }

    private fun setupSelectionGrid() {
        val ids = mapOf(
            "m1" to R.id.btnM1, "m2" to R.id.btnM2, "m3" to R.id.btnM3, "m4" to R.id.btnM4, "m5" to R.id.btnM5,
            "f1" to R.id.btnF1, "f2" to R.id.btnF2, "f3" to R.id.btnF3, "f4" to R.id.btnF4, "f5" to R.id.btnF5
        )

        ids.forEach { (key, id) ->
            val view = findViewById<TextView>(id)
            selectionButtons[key] = view
            view.setOnClickListener {
                selectModel(key)
            }
        }
        
        updateSelectionUI()
    }

    private fun selectModel(key: String) {
        currentConfig = currentConfig.copy(selectedStandardModel = key)
        updateSelectionUI()
        update3DModel()
    }

    private fun updateSelectionUI() {
        selectionButtons.forEach { (key, view) ->
            view.isSelected = (key == currentConfig.selectedStandardModel.lowercase())
        }
    }

    private fun saveConfiguration() {
        PrefsHelper.saveBitMeConfig(this, currentConfig)
        
        val username = PrefsHelper.getEncryptedPrefs(this).getString("username", null)
        if (username != null) {
            FirebaseFirestore.getInstance().collection("users")
                .document(username)
                .update("bitMeConfig", currentConfig)
                .addOnSuccessListener {
                    Toast.makeText(this, "Gespeichert!", Toast.LENGTH_SHORT).show()
                }
        } else {
            Toast.makeText(this, "Lokal gespeichert!", Toast.LENGTH_SHORT).show()
        }
    }

    private fun update3DModel() {
        // Since BitME_Personalized.glb is not yet implemented/available in assets,
        // we use the selected standard model even if isPersonalized is true.
        val modelName = "BitME_Standard_${currentConfig.selectedStandardModel.uppercase()}.glb"
        load3DModel("models/$modelName")
    }

    private fun load3DModel(modelPath: String) {
        loadingProgressBar.visibility = View.VISIBLE
        
        lifecycleScope.launch {
            try {
                // Remove existing model nodes
                sceneView.children.filterIsInstance<ModelNode>().forEach { sceneView.removeChild(it) }

                val modelNode = ModelNode(
                    sceneView.engine,
                    modelGlbFileLocation = modelPath,
                    onLoaded = { _ ->
                        loadingProgressBar.visibility = View.GONE
                    },
                    onError = { e ->
                        e.printStackTrace()
                        // Fallback logic if personalized model is missing
                        if (modelPath.contains("Personalized")) {
                            val fallbackPath = "models/BitME_Standard_${currentConfig.selectedStandardModel.uppercase()}.glb"
                            load3DModel(fallbackPath)
                        } else {
                            loadingProgressBar.visibility = View.GONE
                        }
                    }
                ).apply {
                    position = Float3(x = 0.0f, y = 0.0f, z = -4.0f) // Moved further back for better visibility
                    scale = Float3(1.0f)
                }
                
                sceneView.addChild(modelNode)
            } catch (e: Exception) {
                e.printStackTrace()
                loadingProgressBar.visibility = View.GONE
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Konfiguration neu laden, falls sie im Chat geändert wurde
        val newConfig = PrefsHelper.loadBitMeConfig(this) ?: BitMeConfiguration()
        if (newConfig != currentConfig) {
            currentConfig = newConfig
            updateSelectionUI()
            update3DModel()
        }
        
        findViewById<Button>(R.id.btnPersonalize)?.let { updatePersonalizeButtonBorder(it) }
    }

    override fun onPause() {
        super.onPause()
    }
}