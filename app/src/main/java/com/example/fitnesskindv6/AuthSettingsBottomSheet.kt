package com.example.fitnesskindv6

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class AuthSettingsBottomSheet : BottomSheetDialogFragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.bottom_auth_settings, container, false)

        val etOldPassword = view.findViewById<EditText>(R.id.etOldPassword)
        val etNewPassword = view.findViewById<EditText>(R.id.etNewPassword)
        val btnUpdatePassword = view.findViewById<Button>(R.id.btnUpdatePassword)
        val switchFingerprint = view.findViewById<SwitchCompat>(R.id.switchFingerprint)
        val switchFaceId = view.findViewById<SwitchCompat>(R.id.switchFaceId)
        val btnClose = view.findViewById<Button>(R.id.btnCloseAuthSettings)
        val btnOpenAgilea = view.findViewById<LinearLayout>(R.id.btnOpenAgilea)
        val btnAgileaInfo = view.findViewById<ImageButton>(R.id.btnAgileaInfo)

        btnOpenAgilea.setOnClickListener {
            showAgileaRedirectDialog()
        }

        btnAgileaInfo.setOnClickListener {
            val intent = Intent(requireContext(), AgileaInfoActivity::class.java)
            startActivity(intent)
        }

        val encPrefs = PrefsHelper.getEncryptedPrefs(requireContext())
        val sharedPref = requireActivity().getSharedPreferences("user_data", Context.MODE_PRIVATE)
        val username = sharedPref.getString("username", "") ?: ""

        // Passwort ändern Logik
        btnUpdatePassword.setOnClickListener {
            val oldPw = etOldPassword.text.toString()
            val newPw = etNewPassword.text.toString()
            val savedPw = encPrefs.getString("password_$username", "")

            if (oldPw == savedPw) {
                if (newPw.length >= 4) {
                    encPrefs.edit().putString("password_$username", newPw).apply()
                    Toast.makeText(context, "Passwort erfolgreich aktualisiert", Toast.LENGTH_SHORT).show()
                    etOldPassword.text.clear()
                    etNewPassword.text.clear()
                } else {
                    Toast.makeText(context, "Neues Passwort zu kurz (min. 4 Zeichen)", Toast.LENGTH_SHORT).show()
                }
            } else {
                Toast.makeText(context, "Altes Passwort ist nicht korrekt", Toast.LENGTH_SHORT).show()
            }
        }

        // Biometrie Logik
        val biometricManager = BiometricManager.from(requireContext())
        val canAuthenticate = biometricManager.canAuthenticate(BIOMETRIC_STRONG)

        val isSupported = canAuthenticate == BiometricManager.BIOMETRIC_SUCCESS
        
        switchFingerprint.isEnabled = isSupported
        switchFaceId.isEnabled = isSupported

        if (!isSupported) {
            val msg = when (canAuthenticate) {
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "Keine Hardware vorhanden"
                BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "Hardware nicht verfügbar"
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "Keine Biometrie hinterlegt"
                else -> "Nicht unterstützt"
            }
            switchFingerprint.hint = msg
            switchFaceId.hint = msg
        }

        switchFingerprint.isChecked = encPrefs.getBoolean("use_fingerprint_$username", false)
        switchFaceId.isChecked = encPrefs.getBoolean("use_faceid_$username", false)

        switchFingerprint.setOnClickListener {
            val isChecked = switchFingerprint.isChecked
            if (isChecked) {
                // Falls einschalten -> Erst authentifizieren
                showBiometricPrompt { success ->
                    if (success) {
                        encPrefs.edit().putBoolean("use_fingerprint_$username", true).apply()
                        updateBiometricGlobalFlag(encPrefs, username)
                    } else {
                        switchFingerprint.isChecked = false
                    }
                }
            } else {
                // Ausschalten geht ohne Prompt
                encPrefs.edit().putBoolean("use_fingerprint_$username", false).apply()
                updateBiometricGlobalFlag(encPrefs, username)
            }
        }

        switchFaceId.setOnClickListener {
            val isChecked = switchFaceId.isChecked
            if (isChecked) {
                showBiometricPrompt { success ->
                    if (success) {
                        encPrefs.edit().putBoolean("use_faceid_$username", true).apply()
                        updateBiometricGlobalFlag(encPrefs, username)
                    } else {
                        switchFaceId.isChecked = false
                    }
                }
            } else {
                encPrefs.edit().putBoolean("use_faceid_$username", false).apply()
                updateBiometricGlobalFlag(encPrefs, username)
            }
        }

        btnClose.setOnClickListener { dismiss() }

        return view
    }

    private fun showAgileaRedirectDialog() {
        AlertDialog.Builder(requireContext())
            .setTitle("FitnessKind verlassen")
            .setMessage("Du bist dabei FitnessKind zu verlassen. Du wirst weitergeleitet zu unseren Partner Agilea (https://fitnessking.membr.de/verwaltung/mein-studio). Möchtest du fortfahren?")
            .setPositiveButton("Fortfahren") { _, _ ->
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://fitnessking.membr.de/verwaltung/mein-studio"))
                startActivity(intent)
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun showBiometricPrompt(callback: (Boolean) -> Unit) {
        val executor = ContextCompat.getMainExecutor(requireContext())
        val biometricPrompt = BiometricPrompt(this, executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    Toast.makeText(context, "Fehler: $errString", Toast.LENGTH_SHORT).show()
                    callback(false)
                }

                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    callback(true)
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                    callback(false)
                }
            })

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Biometrische Authentifizierung")
            .setSubtitle("Bestätige deine Identität, um die Funktion zu aktivieren")
            .setNegativeButtonText("Abbrechen")
            .build()

        biometricPrompt.authenticate(promptInfo)
    }

    private fun updateBiometricGlobalFlag(prefs: android.content.SharedPreferences, username: String) {
        val useBio = prefs.getBoolean("use_fingerprint_$username", false) || prefs.getBoolean("use_faceid_$username", false)
        prefs.edit().putBoolean("use_biometric_$username", useBio).apply()
    }
}