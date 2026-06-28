package com.example.fitnesskindv6

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch

class SocialMediaSettingsBottomSheet : BottomSheetDialogFragment() {

    private val db by lazy { AppDatabase.getDatabase(requireContext()) }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.bottom_social_media_settings, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val etTikTok = view.findViewById<EditText>(R.id.etTikTokSet)
        val etInstagram = view.findViewById<EditText>(R.id.etInstagramSet)
        val etX = view.findViewById<EditText>(R.id.etXPlatformSet)
        val btnSave = view.findViewById<Button>(R.id.btnSaveSocialMediaSet)

        lifecycleScope.launch {
            // Versuche den User über das Flag oder den gespeicherten Namen zu finden
            val user = findCurrentUser()
            if (user != null) {
                etTikTok.setText(user.tiktok)
                etInstagram.setText(user.instagram)
                etX.setText(user.xPlatform)
            }
        }

        btnSave.setOnClickListener {
            lifecycleScope.launch {
                val user = findCurrentUser()
                if (user != null) {
                    val updatedUser = user.copy(
                        tiktok = etTikTok.text.toString().trim().removePrefix("@"),
                        instagram = etInstagram.text.toString().trim().removePrefix("@"),
                        xPlatform = etX.text.toString().trim().removePrefix("@"),
                        isCurrent = true // Sicherstellen, dass er als aktiv markiert bleibt
                    )
                    
                    db.userDao().updateUser(updatedUser)
                    Toast.makeText(requireContext(), "Erfolgreich gespeichert", Toast.LENGTH_SHORT).show()
                    parentFragmentManager.setFragmentResult("profile_updated", Bundle())
                    dismiss()
                } else {
                    Toast.makeText(requireContext(), "Fehler: Profil konnte nicht zugeordnet werden. Bitte neu einloggen.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private suspend fun findCurrentUser(): User? {
        // 1. Suche nach dem aktiven Flag
        var user = db.userDao().getCurrentUser()
        
        // 2. Fallback: Suche über den Namen in SharedPreferences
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
