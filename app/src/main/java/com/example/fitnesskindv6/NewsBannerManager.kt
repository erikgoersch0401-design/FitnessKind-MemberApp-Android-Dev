package com.example.fitnesskindv6

import android.widget.ImageView

object NewsBannerManager {
    fun setBanner(title: String, imageUrl: String?, imageView: ImageView) {
        if (!imageUrl.isNullOrBlank()) {
            CloudMediaLoader.loadBanner(
                imageView = imageView,
                rawUrl = imageUrl,
                fallbackDrawableRes = R.drawable.logo_fitness_kind,
                centerCrop = true
            )
        } else {
            val resId = when {
                title.contains("Wetter", ignoreCase = true) -> R.drawable.logo_fitness_kind
                title.contains("Gym", ignoreCase = true) || title.contains("Training", ignoreCase = true) -> R.drawable.logo_fitness_kind
                title.contains("Tipp", ignoreCase = true) -> R.drawable.logo_fitness_kind
                title.contains("News", ignoreCase = true) -> R.drawable.logo_fitness_kind
                else -> R.drawable.logo_fitness_kind
            }
            imageView.tag = ""
            imageView.setImageResource(resId)
        }
    }

    // Abwärtskompatibilität
    fun setBanner(title: String, imageView: ImageView) {
        setBanner(title, null, imageView)
    }
}
