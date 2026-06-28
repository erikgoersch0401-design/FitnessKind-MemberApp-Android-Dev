package com.example.fitnesskindv6

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.Toast
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class MainMenuBottomSheet : BottomSheetDialogFragment() {

    override fun onStart() {
        super.onStart()
        val dialog = dialog as? BottomSheetDialog
        val bottomSheet = dialog?.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)
        if (bottomSheet != null) {
            val behavior = BottomSheetBehavior.from(bottomSheet)
            val displayMetrics = resources.displayMetrics
            val screenHeight = displayMetrics.heightPixels
            behavior.peekHeight = (screenHeight * 0.5).toInt()
            behavior.state = BottomSheetBehavior.STATE_HALF_EXPANDED
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.bottom_sheet_main_menu, container, false)

        // Die Direktnachrichten wurden komplett entfernt!
        val menuAppearance = view.findViewById<LinearLayout>(R.id.menu_appearance)
        val menuCommunication = view.findViewById<LinearLayout>(R.id.menu_communication)
        val menuSystemData = view.findViewById<LinearLayout>(R.id.menu_system_data)
        val menuInfoSupport = view.findViewById<LinearLayout>(R.id.menu_info_support)

        // FEHLERBEHEBUNG: Muss ein ImageButton sein (passt zur XML)
        val btnClose = view.findViewById<ImageButton>(R.id.btn_close_main_menu)

        menuAppearance.setOnClickListener {
            Toast.makeText(context, "Erscheinungsbild...", Toast.LENGTH_SHORT).show()
        }

        menuCommunication.setOnClickListener {
            val settingsSheet = SettingsBottomSheet()
            settingsSheet.show(parentFragmentManager, "SettingsBottomSheet")
            dismiss()
        }

        menuSystemData.setOnClickListener {
            Toast.makeText(context, "System & Daten...", Toast.LENGTH_SHORT).show()
        }

        menuInfoSupport.setOnClickListener {
            Toast.makeText(context, "Info & Support...", Toast.LENGTH_SHORT).show()
        }

        btnClose.setOnClickListener {
            dismiss()
        }

        return view
    }
}