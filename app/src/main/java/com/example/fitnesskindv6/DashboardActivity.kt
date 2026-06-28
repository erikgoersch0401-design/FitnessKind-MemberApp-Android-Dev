package com.example.fitnesskindv6

import android.os.Bundle
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.bottomsheet.BottomSheetDialog

class DashboardActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_dashboard)

        supportActionBar?.hide()

        val btnAnmelden = findViewById<Button>(R.id.btnAnmelden)
        val btnRegistrieren = findViewById<Button>(R.id.btnRegistrieren)
        val textHilfe = findViewById<TextView>(R.id.textHilfe)
        val btnMenu = findViewById<ImageButton>(R.id.btnMenu)

        btnAnmelden.setOnClickListener {
            Toast.makeText(this, "Anmeldung öffnet...", Toast.LENGTH_SHORT).show()
        }

        btnRegistrieren.setOnClickListener {
            Toast.makeText(this, "Registrierung öffnet...", Toast.LENGTH_SHORT).show()
        }

        textHilfe.setOnClickListener {
            showHelpBottomSheet()
        }

        btnMenu.setOnClickListener {
            showGlobalMenu()
        }

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }
    }

    private fun showGlobalMenu() {
        SettingsBottomSheet().show(supportFragmentManager, "SettingsBottomSheet")
    }

    private fun showHelpBottomSheet() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_help_menu, null)
        dialog.setContentView(view)
        dialog.show()
    }
}