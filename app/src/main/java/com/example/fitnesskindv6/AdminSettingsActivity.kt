package com.example.fitnesskindv6

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.example.fitnesskindv6.ai.CrownbotClient
import kotlinx.coroutines.launch

class AdminSettingsActivity : AppCompatActivity() {

    private val crownBot by lazy {
        val apiKey = getString(R.string.gemini_api_key)
        val db = AppDatabase.getDatabase(this)
        CrownbotClient(apiKey, db)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_admin_settings)

        val root = findViewById<android.view.View>(R.id.adminSettingsRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            findViewById<android.view.View>(R.id.adminSettingsHeader).setPadding(0, systemBars.top, 0, 0)
            view.setPadding(systemBars.left, 0, systemBars.right, 0) // Padding bottom removed to avoid double padding if activity uses it
            windowInsets
        }

        val title = intent.getStringExtra("TITLE") ?: "Admin Setting"
        findViewById<TextView>(R.id.tvTitle).text = title
        findViewById<android.view.View>(R.id.btnBack).setOnClickListener { finish() }

        val llCategories = findViewById<LinearLayout>(R.id.llCategories)
        val mode = intent.getStringExtra("MODE") ?: "MAIN"

        when (mode) {
            "MAIN" -> {
                addCategoryButton(llCategories, "App Einstellungen") { openSettings("App Einstellungen", "SUB_APP") }
                addCategoryButton(llCategories, "Profil Einstellungen") { openSettings("Profil Einstellungen", "SUB_PROFILE") }
            }
            "SUB_APP" -> {
                addCategoryButton(llCategories, "Home") { openSettings("Home", "SUB_HOME") }
                addCategoryButton(llCategories, "Training") { openSettings("Training", "SUB_TRAINING") }
                addCategoryButton(llCategories, "Community") { openSettings("Community", "SUB_COMMUNITY") }
                addCategoryButton(llCategories, "CrownBot") { openSettings("CrownBot", "SUB_CROWNBOT") }
                addCategoryButton(llCategories, "Start") { openSettings("Start", "SUB_START") }
            }
            "SUB_TRAINING" -> {
                addCategoryButton(llCategories, "Kurse verwalten") {
                    startActivity(Intent(this, AdminCourseActivity::class.java))
                }
                addCategoryButton(llCategories, "Trainingspläne verwalten") { 
                    startActivity(Intent(this, AdminTrainingPlansActivity::class.java))
                }
                addCategoryButton(llCategories, "Übungen verwalten") {
                    startActivity(Intent(this, AdminExerciseManagementActivity::class.java))
                }
            }
            "SUB_COMMUNITY" -> {
                addCategoryButton(llCategories, "News verwalten") { 
                    startActivity(Intent(this, AdminNewsActivity::class.java))
                }
                addCategoryButton(llCategories, "Gewinnspiele einsehen") { 
                    startActivity(Intent(this, AdminContestActivity::class.java))
                }
            }
            "SUB_CROWNBOT" -> {
                addCategoryButton(llCategories, "KI-Prompts") { openPlaceholder("KI-Prompts") }
                addCategoryButton(llCategories, "Wissensdatenbank") { openPlaceholder("Wissensdatenbank") }
                addCategoryButton(llCategories, "Cloud-Anbindung") { openSettings("Cloud-Anbindung", "SUB_CLOUD") }
            }
            "SUB_CLOUD" -> {
                addCategoryButton(llCategories, "Alles mit Firestore synchronisieren") {
                    lifecycleScope.launch {
                        try {
                            val db = AppDatabase.getDatabase(this@AdminSettingsActivity)
                            
                            // Sync Muscles
                            val muscles = db.muscleDao().getAllMuscles()
                            FirestoreSyncHelper.syncMuscles(muscles)
                            
                            // Sync Training Plans
                            val plans = db.trainingPlanDao().getAllPlans()
                            FirestoreSyncHelper.syncTrainingPlans(plans)
                            
                            // Sync Studios
                            val studios = db.studioDao().getAllStudios()
                            studios.forEach { studio ->
                                val studioData = mutableMapOf<String, Any>(
                                    "name" to studio.name,
                                    "address" to studio.address,
                                    "phone" to studio.phone,
                                    "lastUpdate" to System.currentTimeMillis()
                                )
                                com.google.firebase.firestore.FirebaseFirestore.getInstance()
                                    .collection("studios")
                                    .document(studio.name)
                                    .set(studioData, com.google.firebase.firestore.SetOptions.merge())
                            }

                            Toast.makeText(this@AdminSettingsActivity, "Vollständige Synchronisierung abgeschlossen!", Toast.LENGTH_SHORT).show()
                        } catch (e: Exception) {
                            Toast.makeText(this@AdminSettingsActivity, "Sync-Fehler: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
                addCategoryButton(llCategories, "Standardwerte hochladen (Firestore)") {
                    lifecycleScope.launch {
                        try {
                            crownBot.pushDefaultsToCloud()
                            Toast.makeText(this@AdminSettingsActivity, "Standardwerte erfolgreich hochgeladen!", Toast.LENGTH_SHORT).show()
                        } catch (e: Exception) {
                            Toast.makeText(this@AdminSettingsActivity, "Fehler: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
                addCategoryButton(llCategories, "Konfiguration jetzt synchronisieren") {
                    lifecycleScope.launch {
                        try {
                            crownBot.refreshCloudConfig()
                            Toast.makeText(this@AdminSettingsActivity, "Cloud-Konfiguration aktualisiert!", Toast.LENGTH_SHORT).show()
                        } catch (e: Exception) {
                            Toast.makeText(this@AdminSettingsActivity, "Fehler: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
                addCategoryButton(llCategories, "UID Migration Tool") {
                    startActivity(Intent(this, MigrationActivity::class.java))
                }
            }
            "SUB_HOME" -> {
                addCategoryButton(llCategories, "Studios verwalten") {
                    startActivity(Intent(this, AdminStudioActivity::class.java))
                }
            }
            "SUB_PROFILE" -> {
                addCategoryButton(llCategories, "Nutzer verwalten (Verifizierung)") { 
                    startActivity(Intent(this, AdminUserManagementActivity::class.java))
                }
                addCategoryButton(llCategories, "Support Management") { 
                    startActivity(Intent(this, AdminSupportActivity::class.java))
                }
            }
            "SUB_START" -> {
                addCategoryButton(llCategories, "Anmelden") { openPlaceholder("Anmelden") }
                addCategoryButton(llCategories, "Als Gast fortfahren") { openPlaceholder("Als Gast fortfahren") }
                addCategoryButton(llCategories, "Registrieren als Gast") { openPlaceholder("Registrieren als Gast") }
                addCategoryButton(llCategories, "Mitgliedschaft abschließen") { 
                    startActivity(Intent(this, AdminMembershipActivity::class.java))
                }
            }
            "PLACEHOLDER" -> {
                val tv = TextView(this).apply {
                    text = "Platzhalter für $title"
                    setTextColor(android.graphics.Color.WHITE)
                    textSize = 18f
                }
                llCategories.addView(tv)
            }
        }
    }

    private fun addCategoryButton(container: LinearLayout, text: String, onClick: () -> Unit) {
        val btn = com.google.android.material.button.MaterialButton(this).apply {
            this.text = text
            setAllCaps(false)
            setOnClickListener { onClick() }
            val params = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, resources.getDimensionPixelSize(R.dimen.button_standard_height))
            params.setMargins(0, 8, 0, 8)
            layoutParams = params
            
            // Apply standard style properties manually if not picked up from theme
            setBackgroundTintList(android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#424242"))) // @color/button_grey
            setTextColor(android.graphics.Color.WHITE)
            cornerRadius = resources.getDimensionPixelSize(R.dimen.button_standard_corner_radius)
        }
        container.addView(btn)
    }

    private fun openSettings(title: String, mode: String) {
        val intent = Intent(this, AdminSettingsActivity::class.java).apply {
            putExtra("TITLE", title)
            putExtra("MODE", mode)
        }
        startActivity(intent)
    }

    private fun openPlaceholder(title: String) {
        val intent = Intent(this, AdminSettingsActivity::class.java).apply {
            putExtra("TITLE", title)
            putExtra("MODE", "PLACEHOLDER")
        }
        startActivity(intent)
    }
}
