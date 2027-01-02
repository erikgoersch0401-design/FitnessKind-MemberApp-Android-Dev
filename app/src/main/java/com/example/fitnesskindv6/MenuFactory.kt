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

        // Live-Sprachen-Speicher + RTL/BiDi/Zeichenlogik auf jedes BottomSheet anwenden
        AppLanguageManager.applyToViewTree(context, view)

        dialog.setContentView(view)

        // Regel 2: Die Höhen-Prüfung und Erzwingung (mit sicherem Abstand zu Statusleiste, Kamera & Android-Navigation)
        dialog.setOnShowListener {
            val bottomSheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            bottomSheet?.let {
                val behavior = BottomSheetBehavior.from(it)
                val displayHeight = context.resources.displayMetrics.heightPixels

                // Unten bündig am Bildschirmrand halten, oben sicher unter der Statusleiste begrenzen
                val targetHeight = (displayHeight * 0.88).toInt()
                it.layoutParams.height = targetHeight

                behavior.isFitToContents = true
                behavior.skipCollapsed = true
                behavior.state = BottomSheetBehavior.STATE_EXPANDED

                // Echte Android-Systemleisten, Kamera-Aussparung & Tastatur beachten
                ViewCompat.setOnApplyWindowInsetsListener(it) { v, insets ->
                    val safeBars = insets.getInsets(
                        WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                    )
                    val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
                    val parentHeight = (v.parent as? View)?.height?.takeIf { h -> h > 0 } ?: displayHeight
                    val maxSafeHeight = (parentHeight - safeBars.top).coerceAtLeast((parentHeight * 0.65).toInt())
                    val desiredHeight = kotlin.math.min((parentHeight * 0.88).toInt(), maxSafeHeight)
                    if (v.layoutParams.height != desiredHeight) {
                        v.layoutParams.height = desiredHeight
                        v.requestLayout()
                    }
                    v.updatePadding(
                        left = safeBars.left,
                        right = safeBars.right,
                        bottom = kotlin.math.max(safeBars.bottom, ime.bottom)
                    )
                    insets
                }
                ViewCompat.requestApplyInsets(it)

                // Optional: Validierung im Log, falls etwas schief läuft
                if (it.background == null) {
                    android.util.Log.e("DesignWächter", "WARNUNG: Menü-Hintergrund fehlt!")
                }
            }
        }

        return dialog
    }
}