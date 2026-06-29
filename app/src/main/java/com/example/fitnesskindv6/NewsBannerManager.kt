package com.example.fitnesskindv6

import android.widget.ImageView
import com.bumptech.glide.Glide

object NewsBannerManager {
    fun setBanner(title: String, imageUrl: String?, imageView: ImageView) {
        if (!imageUrl.isNullOrEmpty()) {
            Glide.with(imageView.context)
                .load(imageUrl)
                .centerCrop()
                .placeholder(R.drawable.logo_fitness_kind)
                .error(R.drawable.logo_fitness_kind)
                .into(imageView)
        } else {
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

    // Abwärtskompatibilität
    fun setBanner(title: String, imageView: ImageView) {
        setBanner(title, null, imageView)
    }
}
