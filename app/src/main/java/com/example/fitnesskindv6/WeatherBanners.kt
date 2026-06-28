package com.example.fitnesskindv6

import android.graphics.Color

object WeatherBanners {
    data class Banner(
        val condition: String,
        val bgColor: String,
        val textColor: String = "#FFFFFF",
        val secondaryColor: String = "#BDBDBD"
    )

    private val banners = mapOf(
        "Heiter" to Banner("Heiter", "#4A90E2"),      // Angenehmes Blau
        "Sonnig" to Banner("Sonnig", "#F5A623"),      // Warmes Orange
        "Regen" to Banner("Regen", "#455A64"),       // Dunkles Blaugrau
        "Wolken" to Banner("Wolken", "#78909C"),      // Hellgrau-Blau
        "Bedeckt" to Banner("Bedeckt", "#546E7A"),    // Etwas dunkleres Grau
        "Gewitter" to Banner("Gewitter", "#37474F"),   // Sehr dunkles Grau
        "Schnee" to Banner("Schnee", "#CFD8DC"),      // Fast Weiß/Hellgrau
        "Nebel" to Banner("Nebel", "#90A4AE"),        // Trübes Grau
        "Default" to Banner("Wetter", "#1A1A1A")      // Standard Dunkel
    )

    /**
     * Sucht anhand des Wetter-Textes das passende Banner-Thema heraus.
     */
    fun getBannerForText(text: String): Banner {
        return banners.entries.find { text.contains(it.key, ignoreCase = true) }?.value ?: banners["Default"]!!
    }
}
