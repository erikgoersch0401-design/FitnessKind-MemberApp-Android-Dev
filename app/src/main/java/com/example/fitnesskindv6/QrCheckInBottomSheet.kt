package com.example.fitnesskindv6

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.*
import java.net.URLEncoder
import java.security.SecureRandom

class QrCheckInBottomSheet : BottomSheetDialogFragment() {

    private lateinit var ivQrCode: ImageView
    private lateinit var pbLoading: ProgressBar
    private lateinit var tvQrHint: TextView
    private val db = FirebaseFirestore.getInstance()
    private var rotationJob: Job? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.bottom_sheet_qr_checkin, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        ivQrCode = view.findViewById(R.id.ivQrCode)
        pbLoading = view.findViewById(R.id.pbLoading)
        tvQrHint = view.findViewById(R.id.tvQrHint)
        val btnClose = view.findViewById<android.widget.ImageButton>(R.id.btnCloseQrSheet)

        btnClose.setOnClickListener { dismiss() }

        startQrRotation()
    }

    private fun startQrRotation() {
        val sharedPref = requireActivity().getSharedPreferences("user_data", android.content.Context.MODE_PRIVATE)
        val username = sharedPref.getString("username", null) ?: return

        pbLoading.visibility = View.VISIBLE

        rotationJob = viewLifecycleOwner.lifecycleScope.launch {
            while (isActive) {
                val newCode = generateSecureCode(42)
                
                // Update Firestore so the scanner can verify it for this specific user
                db.collection("users").document(username)
                    .update("checkInQrCode", newCode)
                    .addOnFailureListener {
                        // Silent fail or log
                    }

                // Update UI locally
                updateQrImage(newCode)
                tvQrHint.text = getString(R.string.qr_security_code, newCode.take(8)) + "\n" + getString(R.string.qr_update_interval)
                pbLoading.visibility = View.GONE

                delay(2600)
            }
        }
    }

    private fun generateSecureCode(length: Int): String {
        val allowedChars = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789!@#$%^*()-_=+[]{}|;:,.<>?"
        val random = SecureRandom()
        return (1..length)
            .map { allowedChars[random.nextInt(allowedChars.length)] }
            .joinToString("")
    }

    private fun updateQrImage(data: String) {
        try {
            val encodedData = URLEncoder.encode(data, "UTF-8")
            val qrUrl = "https://api.qrserver.com/v1/create-qr-code/?size=400x400&data=$encodedData"
            
            if (isAdded) {
                Glide.with(this)
                    .load(qrUrl)
                    .diskCacheStrategy(DiskCacheStrategy.NONE)
                    .skipMemoryCache(true)
                    .into(ivQrCode)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        rotationJob?.cancel()
    }

    override fun getTheme(): Int = R.style.CustomBottomSheetDialogTheme
}
