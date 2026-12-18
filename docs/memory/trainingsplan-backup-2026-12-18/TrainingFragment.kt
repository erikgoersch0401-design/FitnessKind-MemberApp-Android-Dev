package com.example.fitnesskindv6

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class TrainingFragment : Fragment() {

    private lateinit var db: AppDatabase

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.fragment_training, container, false)
        db = AppDatabase.getDatabase(requireContext())

        // --- Systemleisten Anpassung (Padding entfernt für Angleichung an CommunityFragment) ---
        // Wir entfernen das programmatische Padding, damit die Überschrift 
        // auf der gleichen Höhe wie im CommunityFragment (XML-basiert) startet.
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(view) { _, windowInsets ->
            windowInsets
        }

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
}