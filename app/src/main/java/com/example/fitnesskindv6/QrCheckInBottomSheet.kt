package com.example.fitnesskindv6

import android.animation.ObjectAnimator
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.ImageView
import android.widget.ProgressBar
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
    private lateinit var pbQrRefreshTimer: ProgressBar
    private val db = FirebaseFirestore.getInstance()
    private var rotationJob: Job? = null
    private var progressAnimator: ObjectAnimator? = null

    companion object {
        private const val REFRESH_INTERVAL_MS = 2500L
        private const val PROGRESS_MAX = 1000
    }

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
        pbQrRefreshTimer = view.findViewById(R.id.pbQrRefreshTimer)
        pbQrRefreshTimer.max = PROGRESS_MAX
        pbQrRefreshTimer.progress = 0
        val btnClose = view.findViewById<android.widget.ImageButton>(R.id.btnCloseQrSheet)

        btnClose.setOnClickListener { dismiss() }

        startQrRotation()
    }

    private fun startQrRotation() {
        val sharedPref = requireActivity().getSharedPreferences("user_data", android.content.Context.MODE_PRIVATE)
        val uid = sharedPref.getString("uid", null) ?: return

        pbLoading.visibility = View.VISIBLE

        rotationJob = viewLifecycleOwner.lifecycleScope.launch {
            while (isActive) {
                val newCode = generateSecureCode(42)

                // Cloud-Update für den Drehkreuz-Scanner dieses Nutzers
                db.collection("users").document(uid)
                    .update("checkInQrCode", newCode)
                    .addOnFailureListener {
                        // Silent fail
                    }

                // QR-Code und 2,5s-Ladebalken aktualisieren
                updateQrImage(newCode)
                pbLoading.visibility = View.GONE
                startRefreshProgressBar()

                delay(REFRESH_INTERVAL_MS)
            }
        }
    }

    private fun startRefreshProgressBar() {
        if (!isAdded) return
        progressAnimator?.cancel()
        pbQrRefreshTimer.progress = 0
        progressAnimator = ObjectAnimator.ofInt(pbQrRefreshTimer, "progress", 0, PROGRESS_MAX).apply {
            duration = REFRESH_INTERVAL_MS
            interpolator = LinearInterpolator()
            start()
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
        progressAnimator?.cancel()
        progressAnimator = null
        rotationJob?.cancel()
    }

    override fun getTheme(): Int = R.style.CustomBottomSheetDialogTheme
}
