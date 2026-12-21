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

        // Regel 2: Die Höhen-Prüfung und Erzwingung (mit sicherem Abstand zu Statusleiste, Kamera & Android-Navigation)
        dialog.setOnShowListener {
            val bottomSheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            bottomSheet?.let {
                val behavior = BottomSheetBehavior.from(it)
                val displayHeight = context.resources.displayMetrics.heightPixels

                // Initiale Höhe konservativ unter Statusleiste, wird per echtem WindowInsets exakt begrenzt
                val targetHeight = (displayHeight * 0.90).toInt()
                it.layoutParams.height = targetHeight
                
                behavior.isFitToContents = false
                behavior.peekHeight = targetHeight
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                
                // Verhindert das "Zusammenfalten" auf eine zu kleine Größe
                behavior.skipCollapsed = true

                // Echte Android-Systemleisten, Kamera-Aussparung & Tastatur beachten
                ViewCompat.setOnApplyWindowInsetsListener(it) { v, insets ->
                    val safeBars = insets.getInsets(
                        WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                    )
                    val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
                    val maxSafeHeight = (displayHeight - safeBars.top).coerceAtLeast((displayHeight * 0.65).toInt())
                    val desiredHeight = kotlin.math.min((displayHeight * 0.92).toInt(), maxSafeHeight)
                    if (v.layoutParams.height != desiredHeight) {
                        v.layoutParams.height = desiredHeight
                        behavior.peekHeight = desiredHeight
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