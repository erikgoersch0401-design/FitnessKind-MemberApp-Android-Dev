package com.example.fitnesskindv6

import android.os.Bundle
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.bottomsheet.BottomSheetDialog

class DashboardActivity : AppCompatActivity() {

    private val locationPermissionLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) {}
    private val mapPermissionLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        supportActionBar?.hide()

        val btnAnmelden = findViewById<com.google.android.material.card.MaterialCardView>(R.id.cardAnmelden)
        val btnRegistrieren = findViewById<com.google.android.material.card.MaterialCardView>(R.id.cardRegistrieren)
        val textHilfe = findViewById<TextView>(R.id.tvHilfe)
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

        // btnBack is not present in activity_login
        // findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
        //    onBackPressedDispatcher.onBackPressed()
        // }
    }

    private fun showGlobalMenu() {
        MenuHelper.showMainMenu(this, locationPermissionLauncher, mapPermissionLauncher)
    }

    private fun showHelpBottomSheet() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_help_menu, null)
        LegalTextsHelper.bindHelpMenuSheet(this, view, null) { dialog.dismiss() }
        dialog.setContentView(view)
        dialog.show()
    }
}