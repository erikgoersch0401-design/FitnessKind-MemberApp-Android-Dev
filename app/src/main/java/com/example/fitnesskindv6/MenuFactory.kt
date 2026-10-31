package com.example.fitnesskindv6

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

/**
 * Der Menu-Wächter: Stellt sicher, dass jedes BottomSheet in der App
 * exakt den Design-Regeln entspricht (Rote Linie, 50% Höhe).
 */
object MenuFactory {

    fun createStandardMenu(
        context: Context,
        layoutResId: Int,
        configure: (View, BottomSheetDialog) -> Unit
    ): BottomSheetDialog {

        // Regel 1: Immer den Custom-Style mit der roten Linie verwenden
        val dialog = BottomSheetDialog(context, R.style.CustomBottomSheetDialogTheme)
        val view = LayoutInflater.from(context).inflate(layoutResId, null)

        // Tastatur-Anpassung standardmäßig aktivieren
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        // Die individuelle Konfiguration der Activity ausführen
        configure(view, dialog)

        dialog.setContentView(view)

        // Regel 2: Die Höhen-Prüfung und Erzwingung
        dialog.setOnShowListener {
            val bottomSheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            bottomSheet?.let {
                val behavior = BottomSheetBehavior.from(it)
                val displayHeight = context.resources.displayMetrics.heightPixels

                // Erzwinge 95% Bildschirmhöhe für maximale Lesbarkeit
                val targetHeight = (displayHeight * 0.95).toInt()
                it.layoutParams.height = targetHeight
                
                behavior.isFitToContents = false
                behavior.peekHeight = targetHeight
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                
                // Verhindert das "Zusammenfalten" auf eine zu kleine Größe
                behavior.skipCollapsed = true

                // --- NEU: WindowInsets für System Bar Kompatibilität ---
                ViewCompat.setOnApplyWindowInsetsListener(it) { v, insets ->
                    val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
                    v.updatePadding(bottom = systemBars.bottom)
                    insets
                }

                // Optional: Validierung im Log, falls etwas schief läuft
                if (it.background == null) {
                    android.util.Log.e("DesignWächter", "WARNUNG: Menü-Hintergrund fehlt!")
                }
            }
        }

        return dialog
    }
}