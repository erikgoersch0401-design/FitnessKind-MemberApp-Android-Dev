package com.example.fitnesskindv6

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

class AdminSettingsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_admin_settings)

        val root = findViewById<android.view.View>(R.id.adminSettingsRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            findViewById<android.view.View>(R.id.adminSettingsHeader).setPadding(0, systemBars.top, 0, 0)
            view.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom)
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
                addCategoryButton(llCategories, "Übungen verwalten") { openPlaceholder("Übungen verwalten") }
            }
            "SUB_COMMUNITY" -> {
                addCategoryButton(llCategories, "News verwalten") { openPlaceholder("News verwalten") }
                addCategoryButton(llCategories, "Gewinnspiele einsehen") { 
                    startActivity(Intent(this, AdminContestActivity::class.java))
                }
            }
            "SUB_CROWNBOT" -> {
                addCategoryButton(llCategories, "KI-Prompts") { openPlaceholder("KI-Prompts") }
                addCategoryButton(llCategories, "Wissensdatenbank") { openPlaceholder("Wissensdatenbank") }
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
        val btn = Button(this).apply {
            this.text = text
            setAllCaps(false)
            setOnClickListener { onClick() }
            val params = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            params.setMargins(0, 8, 0, 8)
            layoutParams = params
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
