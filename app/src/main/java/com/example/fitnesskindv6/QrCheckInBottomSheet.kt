package com.example.fitnesskindv6

import android.animation.ObjectAnimator
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.*
import java.net.URLEncoder
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class QrCheckInBottomSheet : BottomSheetDialogFragment() {

    private lateinit var ivQrCode: ImageView
    private lateinit var pbLoading: ProgressBar
    private lateinit var pbQrRefreshTimer: ProgressBar
    private var ivStudioPhoto: ImageView? = null
    private var tvUserName: TextView? = null
    private var tvPhotoHint: TextView? = null
    private var tvChipStatus: TextView? = null
    private var tvSyncStatus: TextView? = null
    private var cardQrCode: View? = null

    private val db = FirebaseFirestore.getInstance()
    private var rotationJob: Job? = null
    private var progressAnimator: ObjectAnimator? = null
    private var userListener: ListenerRegistration? = null
    private var isAccountBlocked: Boolean = false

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
        ivStudioPhoto = view.findViewById(R.id.ivQrStudioPhoto)
        tvUserName = view.findViewById(R.id.tvQrUserName)
        tvPhotoHint = view.findViewById(R.id.tvQrPhotoHint)
        tvChipStatus = view.findViewById(R.id.tvQrChipStatus)
        tvSyncStatus = view.findViewById(R.id.tvQrSyncStatus)
        cardQrCode = view.findViewById(R.id.cardQrCode)

        pbQrRefreshTimer.max = PROGRESS_MAX
        pbQrRefreshTimer.progress = 0
        val btnClose = view.findViewById<android.widget.ImageButton>(R.id.btnCloseQrSheet)
        btnClose.setOnClickListener { dismiss() }

        observeUserCredentialState()
        startQrRotation()
    }

    private fun formatBerlinTime(ts: Long): String {
        val sdf = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.GERMANY)
        sdf.timeZone = TimeZone.getTimeZone("Europe/Berlin")
        return "${sdf.format(Date(ts))} Uhr"
    }

    private fun maskChipUid(raw: String): String {
        val clean = raw.trim()
        if (clean.isEmpty()) return "—"
        if (clean.length <= 4) return "••••"
        return "••••" + clean.takeLast(4)
    }

    private fun observeUserCredentialState() {
        val sharedPref = requireActivity().getSharedPreferences("user_data", android.content.Context.MODE_PRIVATE)
        val uid = sharedPref.getString("uid", null)
        val fallbackName = sharedPref.getString("view_username", null)
            ?: sharedPref.getString("username", "Mitglied")
            ?: "Mitglied"
        tvUserName?.text = fallbackName

        if (uid.isNullOrBlank()) {
            tvChipStatus?.text = "Backup-Chip: Keine Cloud-UID angemeldet"
            tvSyncStatus?.text = "Quelle: Lokal · Fehler: Keine Cloud-UID gefunden"
            return
        }

        userListener?.remove()
        userListener = db.collection("users").document(uid)
            .addSnapshotListener { snapshot, error ->
                if (!isAdded) return@addSnapshotListener
                if (error != null) {
                    tvSyncStatus?.text = "Listener-Fehler (Cloud users): ${error.localizedMessage ?: "Unbekannt"}"
                    tvSyncStatus?.setTextColor(Color.parseColor("#B91C1C"))
                    return@addSnapshotListener
                }
                if (snapshot == null || !snapshot.exists()) {
                    tvChipStatus?.text = "Backup-Chip: Nicht in Cloud gefunden"
                    return@addSnapshotListener
                }

                val firstName = snapshot.getString("firstName").orEmpty().trim()
                val lastName = snapshot.getString("lastName").orEmpty().trim()
                val fullName = listOf(firstName, lastName).filter { it.isNotEmpty() }.joinToString(" ")
                    .ifEmpty { snapshot.getString("view_username").orEmpty().ifEmpty { fallbackName } }
                tvUserName?.text = fullName

                val internalPhoto = snapshot.getString("internalPhotoUrl").orEmpty().trim()
                val profilePic = snapshot.getString("profilePicUrl").orEmpty().trim()
                val photoUrl = when {
                    internalPhoto.isNotEmpty() && internalPhoto != "default" -> internalPhoto
                    profilePic.isNotEmpty() && profilePic != "default" -> profilePic
                    else -> ""
                }
                tvPhotoHint?.text = if (internalPhoto.isNotEmpty() && internalPhoto != "default") {
                    "Studiofoto aktiv (internes Erkennungsfoto)"
                } else {
                    "Profilfoto (kein internes Studiofoto hinterlegt)"
                }
                ivStudioPhoto?.let { imgView ->
                    if (photoUrl.isNotEmpty()) {
                        Glide.with(this)
                            .load(photoUrl)
                            .circleCrop()
                            .placeholder(R.drawable.ic_person)
                            .error(R.drawable.ic_person)
                            .into(imgView)
                    } else {
                        imgView.setImageResource(R.drawable.ic_person)
                    }
                }

                val chipUid = snapshot.getString("chipUid").orEmpty().trim()
                val chipType = if (snapshot.getString("chipType") == "wristband") "Armband" else "Karte"
                val chipStatus = snapshot.getString("chipStatus").orEmpty().ifEmpty { if (chipUid.isNotEmpty()) "active" else "none" }
                when {
                    chipUid.isEmpty() || chipStatus == "none" -> {
                        tvChipStatus?.text = "Backup-Chip: Nicht hinterlegt (Admin in Stammdaten)"
                        tvChipStatus?.setTextColor(Color.parseColor("#6B7280"))
                    }
                    chipStatus == "blocked" -> {
                        tvChipStatus?.text = "Backup-Chip: GESPERRT ($chipType · ${maskChipUid(chipUid)})"
                        tvChipStatus?.setTextColor(Color.parseColor("#B91C1C"))
                    }
                    else -> {
                        tvChipStatus?.text = "Backup-Chip: Aktiv ($chipType · ${maskChipUid(chipUid)})"
                        tvChipStatus?.setTextColor(Color.parseColor("#15803D"))
                    }
                }

                isAccountBlocked = snapshot.getBoolean("isBlocked") == true
                if (isAccountBlocked) {
                    cardQrCode?.visibility = View.GONE
                    pbQrRefreshTimer.visibility = View.GONE
                    tvSyncStatus?.text = "Zugang gesperrt (Konto blockiert) · Stand: ${formatBerlinTime(System.currentTimeMillis())}"
                    tvSyncStatus?.setTextColor(Color.parseColor("#B91C1C"))
                } else {
                    cardQrCode?.visibility = View.VISIBLE
                    pbQrRefreshTimer.visibility = View.VISIBLE
                }
            }
    }

    private fun startQrRotation() {
        val sharedPref = requireActivity().getSharedPreferences("user_data", android.content.Context.MODE_PRIVATE)
        val authUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
        val uid = if (!authUid.isNullOrBlank()) authUid else (sharedPref.getString("uid", null) ?: return)

        pbLoading.visibility = View.VISIBLE

        rotationJob = viewLifecycleOwner.lifecycleScope.launch {
            while (isActive) {
                if (!isAccountBlocked) {
                    val newCode = generateSecureCode(42)
                    val now = System.currentTimeMillis()

                    // Cloud-Update für den Drehkreuz-Scanner dieses Nutzers
                    db.collection("users").document(uid)
                        .update(
                            mapOf(
                                "checkInQrCode" to newCode,
                                "checkInQrUpdatedAt" to now
                            )
                        )
                        .addOnSuccessListener {
                            if (isAdded && !isAccountBlocked) {
                                tvSyncStatus?.text = "Quelle: Cloud (users) · QR synchronisiert: ${formatBerlinTime(now)}"
                                tvSyncStatus?.setTextColor(Color.parseColor("#15803D"))
                            }
                        }
                        .addOnFailureListener { err ->
                            if (isAdded && !isAccountBlocked) {
                                tvSyncStatus?.text = "QR-Sync-Fehler (Cloud users): ${err.localizedMessage ?: "Offline"}"
                                tvSyncStatus?.setTextColor(Color.parseColor("#B91C1C"))
                            }
                        }

                    // QR-Code und 2,5s-Ladebalken aktualisieren
                    updateQrImage(newCode)
                    pbLoading.visibility = View.GONE
                    startRefreshProgressBar()
                }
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
        val allowedChars = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_"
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
        userListener?.remove()
        userListener = null
        progressAnimator?.cancel()
        progressAnimator = null
        rotationJob?.cancel()
    }

    override fun getTheme(): Int = R.style.CustomBottomSheetDialogTheme
}
