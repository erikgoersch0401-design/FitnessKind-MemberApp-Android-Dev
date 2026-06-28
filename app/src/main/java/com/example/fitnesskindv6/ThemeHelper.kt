package com.example.fitnesskindv6

import android.app.Activity
import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

object ThemeHelper {
    private const val PREFS_NAME = "theme_prefs"
    private const val KEY_THEME = "selected_theme"

    const val MODE_LIGHT = "light"
    const val MODE_DARK = "dark"
    const val MODE_SYSTEM = "system"

    /**
     * Wendet den gespeicherten Theme-Modus global an.
     * Sollte in Application.onCreate() und vor setContentView() in Activities aufgerufen werden.
     */
    fun applyTheme(context: Context) {
        val sharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val themeMode = sharedPreferences.getString(KEY_THEME, MODE_SYSTEM) ?: MODE_SYSTEM
        applyThemeLogic(themeMode)
    }

    /**
     * Speichert einen neuen Theme-Modus und wendet ihn sofort an.
     */
    fun applyTheme(context: Context, themeMode: String) {
        val sharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        sharedPreferences.edit().putString(KEY_THEME, themeMode).apply()
        applyThemeLogic(themeMode)
    }

    private fun applyThemeLogic(themeMode: String) {
        when (themeMode) {
            MODE_LIGHT -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            MODE_DARK -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            else -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        }
    }

    /**
     * Gibt zurück, ob der Dark Mode aktuell aktiv ist (auch bei System-Einstellung).
     */
    fun isDarkMode(context: Context): Boolean {
        val sharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val themeMode = sharedPreferences.getString(KEY_THEME, MODE_SYSTEM)
        return when (themeMode) {
            MODE_DARK -> true
            MODE_LIGHT -> false
            else -> {
                val nightModeFlags = context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
                nightModeFlags == android.content.res.Configuration.UI_MODE_NIGHT_YES
            }
        }
    }
    /**
     * Liest eine Farbe aus den aktuellen Theme-Attributen aus (z.B. R.attr.selected_red).
     */
    @androidx.annotation.ColorInt
    fun getColorFromAttr(context: Context, @androidx.annotation.AttrRes attr: Int): Int {
        val typedValue = android.util.TypedValue()
        context.theme.resolveAttribute(attr, typedValue, true)
        return typedValue.data
    }
}