package com.example.fitnesskindv6

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.card.MaterialCardView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class TrainingFragment : Fragment() {

    private lateinit var db: AppDatabase
    private var btnTrainerSupportCall: View? = null
    private var cvTrainerSupportCard: MaterialCardView? = null
    private var vTrainerSupportStatusDot: View? = null

    private var lastKnownCheckedIn = false
    private var lastKnownStudioName = "Studio"

    companion object {
        private const val CHECKIN_ACTIVE_WINDOW_MS = 4L * 60L * 60L * 1000L
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.fragment_training, container, false)
        db = AppDatabase.getDatabase(requireContext())

        // --- Systemleisten Anpassung (Padding entfernt für Angleichung an CommunityFragment) ---
        // Wir entfernen das programmatische Padding, damit die Überschrift 
        // auf der gleichen Höhe wie im CommunityFragment (XML-basiert) startet.
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(view) { _, windowInsets ->
            windowInsets
        }

        // --- Support-Icon oben links neben „Dein Training“ (Trainer anklingeln via QR-Scan) ---
        btnTrainerSupportCall = view.findViewById(R.id.btnTrainerSupportCall)
        cvTrainerSupportCard = view.findViewById(R.id.cvTrainerSupportCard)
        vTrainerSupportStatusDot = view.findViewById(R.id.vTrainerSupportStatusDot)
        btnTrainerSupportCall?.setOnClickListener { handleTrainerSupportClick() }
        updateSupportStatusUi(isCheckedIn = false)

        // --- Klick-Listener für das neue 2x2 Grid ---
        val btnVital = view.findViewById<View>(R.id.btnVitalwerte)
        btnVital.setOnClickListener {
            val intent = Intent(requireContext(), VitalwerteActivity::class.java)
            startActivity(intent)
        }

        // Führt jetzt zu "Wettkämpfe und Kurse"
        view.findViewById<View>(R.id.btnWettkampf).setOnClickListener {
            val intent = Intent(requireContext(), WettkampfActivity::class.java)
            startActivity(intent)
        }

        view.findViewById<View>(R.id.btnTrainingsplaene).setOnClickListener {
            val intent = Intent(requireContext(), TrainingsplaeneActivity::class.java)
            startActivity(intent)
        }

        // Der Historie-Button steuert den Workout-Verlauf an (Check-In wurde hier integriert)
        val btnHistory = view.findViewById<View>(R.id.btnWorkoutHistory)
        btnHistory.setOnClickListener {
            val intent = Intent(requireContext(), WorkoutHistoryActivity::class.java)
            startActivity(intent)
        }

        lifecycleScope.launch {
            val user = db.userDao().getCurrentUser()
            if (user != null) {
                if (user.isGuest) {
                    val guestOverlay = view.findViewById<View>(R.id.guestOverlay)
                    guestOverlay.visibility = View.VISIBLE
                    view.findViewById<View>(R.id.btnOverlayLogin).setOnClickListener {
                        val intent = Intent(requireContext(), JoinActivity::class.java)
                        startActivity(intent)
                    }
                } else if (!user.isMember) {
                    btnHistory.isEnabled = false
                    btnHistory.alpha = 0.5f
                    // Vitalwerte-Sperre entfernt, damit der Screen sich ohne Störung öffnen lässt
                    btnVital.isEnabled = true
                    btnVital.alpha = 1.0f
                }
            }
            refreshCheckInStatus()
        }

        // Cloud Training-Banner live aus admin_config/global_dashboard beobachten
        val cardTrainingBanner = view.findViewById<View>(R.id.cardTrainingBanner)
        val ivTrainingBanner = view.findViewById<ImageView>(R.id.ivTrainingBanner)
        val tvTrainingBannerText = view.findViewById<TextView>(R.id.tvTrainingBannerText)
        viewLifecycleOwner.lifecycleScope.launch {
            CloudContentSyncManager.dashboardConfig.collectLatest { config ->
                val isOffline = !CloudMediaLoader.isNetworkConnected(requireContext())
                if (config.trainingBannerActive && (config.trainingBannerUrl.isNotBlank() || config.trainingBannerText.isNotBlank() || isOffline)) {
                    cardTrainingBanner.visibility = View.VISIBLE
                    if (config.trainingBannerUrl.isNotBlank() || isOffline) {
                        ivTrainingBanner.visibility = View.VISIBLE
                        CloudMediaLoader.loadBanner(
                            imageView = ivTrainingBanner,
                            rawUrl = config.trainingBannerUrl,
                            fallbackDrawableRes = R.drawable.logo_fitness_kind,
                            centerCrop = true
                        )
                    } else {
                        ivTrainingBanner.visibility = View.GONE
                    }
                    if (config.trainingBannerText.isNotBlank()) {
                        tvTrainingBannerText.text = config.trainingBannerText
                        tvTrainingBannerText.visibility = View.VISIBLE
                    } else {
                        tvTrainingBannerText.visibility = View.GONE
                    }
                } else {
                    cardTrainingBanner.visibility = View.GONE
                }
            }
        }

        return view
    }

    override fun onResume() {
        super.onResume()
        if (::db.isInitialized && view != null) {
            viewLifecycleOwner.lifecycleScope.launch {
                refreshCheckInStatus()
            }
        }
    }

    private fun updateSupportStatusUi(isCheckedIn: Boolean) {
        if (!isAdded) return
        val dotColor = if (isCheckedIn) Color.parseColor("#16A34A") else Color.parseColor("#6B7280")
        val strokeColor = if (isCheckedIn) Color.parseColor("#16A34A") else Color.parseColor("#4D888888")
        vTrainerSupportStatusDot?.backgroundTintList = ColorStateList.valueOf(dotColor)
        cvTrainerSupportCard?.strokeColor = strokeColor
        btnTrainerSupportCall?.contentDescription = if (isCheckedIn) {
            "Trainer rufen – QR-Code scannen (eingecheckt in $lastKnownStudioName)"
        } else {
            "Trainer rufen – bitte zuerst im Studio einchecken"
        }
    }

    private suspend fun resolveActiveCheckIn(): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        // 1. Lokaler aktiver Check-In (Room)
        try {
            val active = db.checkInDao().getActiveCheckIn()
            if (active != null) {
                return@withContext true to active.studioName.ifBlank { "Studio" }
            }
        } catch (_: Exception) {}

        // 2. Cloud-Check (users/{uid}: lastCheckIn / lastCheckInTime innerhalb der letzten 4 Std.)
        try {
            val ctx = context ?: return@withContext false to "Studio"
            val sp = ctx.getSharedPreferences("user_data", Context.MODE_PRIVATE)
            val uid = FirebaseAuth.getInstance().currentUser?.uid
                ?: sp.getString("uid", null)
                ?: return@withContext false to "Studio"
            val doc = FirebaseFirestore.getInstance()
                .collection("users")
                .document(uid)
                .get()
                .await()
            if (doc.exists()) {
                val now = System.currentTimeMillis()
                val lastCheckIn = (doc.getLong("lastCheckIn") ?: 0L)
                    .coerceAtLeast(doc.getLong("lastCheckInTime") ?: 0L)
                val studio = doc.getString("lastCheckInStudio")?.trim().orEmpty()
                    .ifBlank { doc.getString("currentStudio")?.trim().orEmpty() }
                    .ifBlank { "Studio" }
                if (lastCheckIn > 0L && (now - lastCheckIn) < CHECKIN_ACTIVE_WINDOW_MS) {
                    return@withContext true to studio
                }
            }
        } catch (_: Exception) {}

        return@withContext false to "Studio"
    }

    private suspend fun refreshCheckInStatus() {
        val (checkedIn, studio) = resolveActiveCheckIn()
        lastKnownCheckedIn = checkedIn
        lastKnownStudioName = studio
        updateSupportStatusUi(checkedIn)
    }

    private fun handleTrainerSupportClick() {
        val ctx = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val user = withContext(Dispatchers.IO) { db.userDao().getCurrentUser() }
            if (user?.isGuest == true) {
                startActivity(Intent(ctx, JoinActivity::class.java))
                return@launch
            }
            val (checkedIn, studio) = resolveActiveCheckIn()
            lastKnownCheckedIn = checkedIn
            lastKnownStudioName = studio
            updateSupportStatusUi(checkedIn)

            if (!isAdded) return@launch
            if (checkedIn) {
                val intent = Intent(ctx, TrainerSupportQrScannerActivity::class.java).apply {
                    putExtra(TrainerSupportQrScannerActivity.EXTRA_STUDIO_NAME, studio)
                }
                startActivity(intent)
            } else {
                AlertDialog.Builder(ctx)
                    .setTitle("Trainer-Ruf nur eingecheckt möglich")
                    .setMessage(
                        "Um einen Trainer direkt an dein Gerät zu rufen, musst du aktuell im Studio eingecheckt sein.\n\n" +
                            "Checke dich bitte zuerst ein – danach öffnet sich direkt der QR-Code-Scanner."
                    )
                    .setPositiveButton("Check-In öffnen") { _, _ ->
                        if (isAdded) {
                            QrCheckInBottomSheet().show(parentFragmentManager, "QrCheckInBottomSheet")
                        }
                    }
                    .setNegativeButton("Schließen", null)
                    .show()
            }
        }
    }
}