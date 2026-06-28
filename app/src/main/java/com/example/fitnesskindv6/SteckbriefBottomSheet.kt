package com.example.fitnesskindv6

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch

class SteckbriefBottomSheet : BottomSheetDialogFragment() {

    private val db by lazy { AppDatabase.getDatabase(requireContext()) }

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
        return inflater.inflate(R.layout.bottom_sheet_steckbrief, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val etSteckbrief = view.findViewById<EditText>(R.id.etSteckbrief)
        val etInstagram = view.findViewById<EditText>(R.id.etInstagram)
        val etTikTok = view.findViewById<EditText>(R.id.etTikTok)
        val etX = view.findViewById<EditText>(R.id.etXPlatform)
        
        val btnSave = view.findViewById<Button>(R.id.btnSaveSteckbrief)
        val btnCancel = view.findViewById<ImageButton>(R.id.btnCancelSteckbrief)

        val sharedPref = requireActivity().getSharedPreferences("user_data", Context.MODE_PRIVATE)

        // Daten laden
        etSteckbrief.setText(sharedPref.getString("steckbrief", ""))
        
        lifecycleScope.launch {
            val user = findCurrentUser()
            if (user != null) {
                etInstagram.setText(user.instagram)
                etTikTok.setText(user.tiktok)
                etX.setText(user.xPlatform)
            }
        }

        btnSave.setOnClickListener {
            val text = etSteckbrief.text.toString()
            val insta = etInstagram.text.toString().trim().removePrefix("@")
            val tiktok = etTikTok.text.toString().trim().removePrefix("@")
            val xPlat = etX.text.toString().trim().removePrefix("@")

            // Lokal speichern
            sharedPref.edit().putString("steckbrief", text).apply()

            // In DB speichern
            lifecycleScope.launch {
                val user = findCurrentUser()
                if (user != null) {
                    val updatedUser = user.copy(
                        instagram = insta,
                        tiktok = tiktok,
                        xPlatform = xPlat
                    )
                    db.userDao().updateUser(updatedUser)
                    Toast.makeText(context, "Steckbrief und Social Media gespeichert", Toast.LENGTH_SHORT).show()
                    parentFragmentManager.setFragmentResult("profile_updated", Bundle())
                    dismiss()
                } else {
                    Toast.makeText(context, "Fehler beim Speichern", Toast.LENGTH_SHORT).show()
                }
            }
        }

        btnCancel.setOnClickListener { dismiss() }
    }

    private suspend fun findCurrentUser(): User? {
        var user = db.userDao().getCurrentUser()
        if (user == null) {
            val sharedPref = requireActivity().getSharedPreferences("user_data", Context.MODE_PRIVATE)
            val savedUsername = sharedPref.getString("username", null)
            if (savedUsername != null) {
                user = db.userDao().getUserByUsername(savedUsername)
            }
        }
        return user
    }
}