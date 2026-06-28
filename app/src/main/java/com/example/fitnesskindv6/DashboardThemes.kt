package com.example.fitnesskindv6

import android.graphics.Color

object DashboardThemes {
    data class Theme(
        val title: String,
        val bgColor: String,
        val progressColor: String = "#FFFFFF",
        val textColor: String = "#FFFFFF"
    )

    private val themes = mapOf(
        "Gym" to Theme("Gym", "#1A1A1A"),
        "Ernährung" to Theme("Ernährung", "#2D1E05"),
        "Motivation" to Theme("Motivation", "#052D1E"),
        "Community" to Theme("Community", "#1E052D"),
        "Default" to Theme("Info", "#1A1A1A")
    )

    fun getThemeForTitle(title: String, content: String = ""): Theme {
        if (title.contains("Wetter", ignoreCase = true)) {
            val weatherBanner = WeatherBanners.getBannerForText(content)
            return Theme("Wetter", weatherBanner.bgColor, "#FFFFFF", weatherBanner.textColor)
        }
        return themes.entries.find { title.contains(it.key, ignoreCase = true) }?.value ?: themes["Default"]!!
    }
}
