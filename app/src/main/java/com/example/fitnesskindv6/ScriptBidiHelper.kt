package com.example.fitnesskindv6

import android.graphics.Typeface
import android.os.Build
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.core.text.BidiFormatter
import androidx.core.text.TextDirectionHeuristicsCompat
import java.text.Normalizer
import java.util.Locale

/**
 * Zentrale Zeichen-, Schrift-, BiDi- und RTL-Logik für nicht-lateinische Schriften
 * (Arabisch, Hebräisch, Kyrillisch, Griechisch, CJK/Mandarin/Kantonesisch, Türkisch usw.).
 *
 * Verhindert typische Android-Darstellungsfehler:
 * - Unterbricht NIEMALS arabische Buchstaben-Verbindungen (letterSpacing = 0f, isAllCaps = false)
 * - Isoliert lateinische Markennamen (FitnessKind, BitMe, CrownBot), @Usernames, Zahlen,
 *   Uhrzeiten, Preise und URLs in RTL-Texten sauber mit Unicode-LTR-Isolates (LRI/PDI)
 * - Prüft Glyphen-Verfügbarkeit via Paint.hasGlyph() und nutzt bei Bedarf System-Noto-Fallback
 * - Setzt textLocale (wichtig für CJK-Han-Varianten & Türkisch) und verhindert Diakritika-Clipping
 */
object ScriptBidiHelper {

    enum class ScriptFamily {
        ARABIC_RTL,
        HEBREW_RTL,
        CYRILLIC,
        GREEK,
        CJK,
        LATIN
    }

    private const val LRI = "\u2066" // Left-to-Right Isolate
    private const val RLI = "\u2067" // Right-to-Left Isolate
    private const val PDI = "\u2069" // Pop Directional Isolate

    private val RTL_LANG_PREFIXES = setOf("ar", "he", "iw", "fa", "ur", "ps", "dv", "yi", "sd")
    private val CYRILLIC_LANG_PREFIXES = setOf("ru", "bg", "uk", "sr", "mk", "be")
    private val GREEK_LANG_PREFIXES = setOf("el")
    private val CJK_LANG_PREFIXES = setOf("zh", "ja", "ko")

    // Gemischte LTR-Tokens innerhalb arabischer/hebräischer Texte (Marken, @Handles, Preise, Zeiten, URLs)
    private val MIXED_LTR_TOKEN_REGEX = Regex(
        """(https?://\S+|@[A-Za-z0-9._-]+|Community Map \(C\.Map\)|FitnessKind|CrownBot|Iron Soul|TwinGym|Matrix G3|Agilea|BitMe|BitME|\b\d+(?:[.,:/x×-]\d+)*(?:\s?(?:€|EUR|kg|km|kcal|bpm|Min|Sek|ms|%|°|dp|px))?)"""
    )

    private val ARABIC_CHAR_REGEX = Regex("""[\u0600-\u06FF\u0750-\u077F\u08A0-\u08FF\uFB50-\uFDFF\uFE70-\uFEFF]""")
    private val HEBREW_CHAR_REGEX = Regex("""[\u0590-\u05FF]""")

    fun normalizeLangCode(raw: String?): String {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return "de"
        return when (clean.lowercase(Locale.ROOT)) {
            "iw" -> "he"
            "zh-cn", "zh_cn", "zh-hans" -> "zh-Hans"
            "zh-tw", "zh-hk", "zh_tw", "zh-hant" -> "zh-Hant"
            "pt-pt", "pt_pt" -> "pt-PT"
            else -> clean
        }
    }

    fun baseLanguageTag(langCode: String?): String {
        return normalizeLangCode(langCode).substringBefore('-').substringBefore('_').lowercase(Locale.ROOT)
    }

    fun isRtlLanguage(langCode: String?): Boolean {
        return baseLanguageTag(langCode) in RTL_LANG_PREFIXES
    }

    fun detectScriptFamily(langCode: String?): ScriptFamily {
        val base = baseLanguageTag(langCode)
        return when {
            base in setOf("ar", "fa", "ur", "ps") -> ScriptFamily.ARABIC_RTL
            base in setOf("he", "iw", "yi") -> ScriptFamily.HEBREW_RTL
            base in CYRILLIC_LANG_PREFIXES -> ScriptFamily.CYRILLIC
            base in GREEK_LANG_PREFIXES -> ScriptFamily.GREEK
            base in CJK_LANG_PREFIXES -> ScriptFamily.CJK
            else -> ScriptFamily.LATIN
        }
    }

    fun containsRtlCharacters(text: CharSequence?): Boolean {
        if (text.isNullOrEmpty()) return false
        return ARABIC_CHAR_REGEX.containsMatchIn(text) || HEBREW_CHAR_REGEX.containsMatchIn(text)
    }

    fun localeFor(langCode: String?): Locale {
        val norm = normalizeLangCode(langCode)
        return Locale.forLanguageTag(norm).takeIf { it.language.isNotBlank() } ?: Locale.GERMAN
    }

    /**
     * Normalisiert Unicode (NFC) und schützt gemischte LTR-Tokens innerhalb von RTL-Texten
     * (z. B. Arabisch + „FitnessKind“ + „@username“ + „29,90 €“ + „18:00“).
     */
    fun formatForDisplay(rawText: String, langCode: String): String {
        if (rawText.isEmpty()) return rawText
        val nfc = runCatching { Normalizer.normalize(rawText, Normalizer.Form.NFC) }.getOrDefault(rawText)
        val rtlContext = isRtlLanguage(langCode) || containsRtlCharacters(nfc)
        if (!rtlContext) return nfc

        // Vermeide doppelte Isolation, falls Text bereits Isolates enthält
        if (nfc.contains(LRI) || nfc.contains(RLI)) return nfc

        val isolated = MIXED_LTR_TOKEN_REGEX.replace(nfc) { m ->
            val token = m.value
            if (token.isBlank()) token else "$LRI$token$PDI"
        }

        // BidiFormatter hält Satzzeichen und Ende-Zeichen bei RTL sauber am richtigen Ende
        val bidi = BidiFormatter.getInstance(true)
        return bidi.unicodeWrap(isolated, TextDirectionHeuristicsCompat.FIRSTSTRONG_RTL, false)
    }

    /**
     * Schützt dynamische Argumente beim Einsetzen in String-Templates (z. B. @username, Studio-Name, Zahl).
     */
    fun wrapArgForTemplate(arg: Any?, langCode: String): String {
        val str = arg?.toString().orEmpty()
        if (str.isEmpty()) return str
        val nfc = runCatching { Normalizer.normalize(str, Normalizer.Form.NFC) }.getOrDefault(str)
        if (!isRtlLanguage(langCode)) return nfc
        val bidi = BidiFormatter.getInstance(true)
        return bidi.unicodeWrap(nfc)
    }

    /**
     * Wendet Layout-Richtung (RTL/LTR), Text-Richtung, sichere Schriftart-Glyphen und
     * Arabisch-/CJK-Typografie-Regeln rekursiv auf eine View-Hierarchie an.
     */
    fun applyToViewTree(root: View?, langCode: String) {
        if (root == null) return
        val rtl = isRtlLanguage(langCode)
        val targetDir = if (rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        if (root.layoutDirection != targetDir) {
            root.layoutDirection = targetDir
        }
        walkView(root, langCode, rtl, detectScriptFamily(langCode), localeFor(langCode))
    }

    private fun walkView(
        view: View,
        langCode: String,
        rtl: Boolean,
        family: ScriptFamily,
        locale: Locale
    ) {
        if (view is TextView) {
            applyToTextView(view, langCode, rtl, family, locale)
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                walkView(view.getChildAt(i), langCode, rtl, family, locale)
            }
        }
    }

    fun applyToTextView(
        tv: TextView,
        langCode: String,
        rtl: Boolean = isRtlLanguage(langCode),
        family: ScriptFamily = detectScriptFamily(langCode),
        locale: Locale = localeFor(langCode)
    ) {
        // 1. Text-Locale (entscheidend für CJK-Glyphen und Türkisch İ/ı)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching { tv.textLocale = locale }
        }

        val textIsRtl = rtl || containsRtlCharacters(tv.text) || containsRtlCharacters(tv.hint)
        val isTechnicalInput = tv is EditText && isTechnicalLtrInputType(tv.inputType)

        // 2. Textrichtung & Ausrichtung (technische Felder wie E-Mail/Passwort/Zahlen bleiben LTR)
        if (isTechnicalInput) {
            tv.textDirection = View.TEXT_DIRECTION_LTR
        } else if (textIsRtl) {
            tv.textDirection = View.TEXT_DIRECTION_ANY_RTL
            val hGrav = tv.gravity and Gravity.HORIZONTAL_GRAVITY_MASK
            if (hGrav == Gravity.LEFT || hGrav == Gravity.NO_GRAVITY) {
                val vGrav = tv.gravity and Gravity.VERTICAL_GRAVITY_MASK
                tv.gravity = Gravity.START or (if (vGrav != 0) vGrav else Gravity.CENTER_VERTICAL)
            }
        } else {
            tv.textDirection = View.TEXT_DIRECTION_LOCALE
        }

        // 3. Kritische Regeln für Arabisch / Hebräisch / nicht-lateinische Schriften:
        //    letterSpacing > 0 zerstört arabische Schreibschrift-Verbindungen!
        if (family == ScriptFamily.ARABIC_RTL || family == ScriptFamily.HEBREW_RTL || textIsRtl) {
            if (tv.letterSpacing != 0f) {
                tv.letterSpacing = 0f
            }
            // AllCaps bricht Arabisch/Hebräisch/Griechisch/Türkisch
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                if (tv.isAllCaps) tv.isAllCaps = false
            } else {
                tv.isAllCaps = false
            }
            tv.includeFontPadding = true
            if (tv.lineSpacingMultiplier < 1.12f) {
                tv.setLineSpacing(tv.lineSpacingExtra, 1.14f)
            }
        } else if (family == ScriptFamily.CJK || family == ScriptFamily.CYRILLIC || family == ScriptFamily.GREEK) {
            tv.includeFontPadding = true
            if (family == ScriptFamily.CJK && tv.lineSpacingMultiplier < 1.10f) {
                tv.setLineSpacing(tv.lineSpacingExtra, 1.12f)
            }
        }

        // 4. Glyphen-Check: Falls eine Custom-Schrift ein Zeichen der Zielschrift nicht besitzt -> System-Sans-Fallback (Noto)
        ensureFontSupportsScript(tv, family)
    }

    private fun isTechnicalLtrInputType(inputType: Int): Boolean {
        val cls = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        if (cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE) return true
        if (cls == InputType.TYPE_CLASS_TEXT) {
            return variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_URI ||
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        }
        return false
    }

    private fun ensureFontSupportsScript(tv: TextView, family: ScriptFamily) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val probeGlyph = when (family) {
            ScriptFamily.ARABIC_RTL -> "ع"
            ScriptFamily.HEBREW_RTL -> "א"
            ScriptFamily.CYRILLIC -> "Ж"
            ScriptFamily.GREEK -> "Ω"
            ScriptFamily.CJK -> "中"
            ScriptFamily.LATIN -> return
        }
        val hasGlyph = runCatching { tv.paint.hasGlyph(probeGlyph) }.getOrDefault(true)
        if (!hasGlyph) {
            val style = tv.typeface?.style ?: Typeface.NORMAL
            tv.typeface = Typeface.create(Typeface.SANS_SERIF, style)
        }
    }
}
