package com.example.fitnesskindv6

import android.widget.ImageView

object NewsBannerManager {
    fun setBanner(title: String, imageView: ImageView) {
        val resId = when {
            title.contains("Wetter", ignoreCase = true) -> R.drawable.logo_fitness_kind // Platzhalter für Wetter
            title.contains("Gym", ignoreCase = true) || title.contains("Training", ignoreCase = true) -> R.drawable.logo_fitness_kind // Platzhalter für Gym
            title.contains("Tipp", ignoreCase = true) -> R.drawable.logo_fitness_kind // Platzhalter für Tipp
            title.contains("News", ignoreCase = true) -> R.drawable.logo_fitness_kind // Platzhalter für News
            else -> R.drawable.logo_fitness_kind
        }
        imageView.setImageResource(resId)
    }
}