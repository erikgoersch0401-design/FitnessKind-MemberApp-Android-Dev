package com.example.fitnesskindv6

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.textfield.TextInputLayout
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class AvailableLanguageOption(
    val code: String,
    val name: String,
    val nativeName: String,
    val script: String,
    val rtl: Boolean,
    val entryCount: Int = 0
)

data class LanguageManifestState(
    val version: Long = 0L,
    val sourceLanguage: String = "de",
    val enabledLanguages: List<AvailableLanguageOption> = defaultLanguages(),
    val isSyncedFromCloud: Boolean = false,
    val publishedAt: Long = 0L
) {
    companion object {
        fun defaultLanguages(): List<AvailableLanguageOption> = listOf(
            AvailableLanguageOption("de", "Deutsch", "Deutsch", "Lateinisch", false),
            AvailableLanguageOption("en", "Englisch", "English", "Lateinisch", false)
        )
    }
}

data class ResolvedSlotBanner(
    val url: String,
    val active: Boolean,
    val text: String = "",
    val fit: String = "",
    val bgColor: String = ""
)

/**
 * Zentraler Sprach- & Live-Sprachen-Speicher-Manager für FitnessKind Android:
 * - Synchronisiert live mit Firestore `app_i18n_live/manifest` und `app_i18n_live/lang_{code}`
 * - Speichert Sprachpakete lokal offline für sofortigen Start
 * - Übersetzt sowohl `strings.xml`-Keys als auch statische XML-/Kotlin-View-Texte über den
 *   extrahierten Katalog (`assets/i18n/android_text_catalog.json`)
 * - Wendet über `ScriptBidiHelper` sofort RTL, BiDi-Isolation & nicht-lateinische Schrift-Regeln an
 * - Filtert Cloud-Inhalte & Cloud-Banner nach aktiver Sprache (keine deutschen Banner-Wörter auf Arabisch)
 */
object AppLanguageManager {

    private const val TAG = "AppLanguageManager"
    private const val PREFS_NAME = "app_language_prefs"
    private const val KEY_SELECTED_LANG = "selected_language_code"
    private const val KEY_CACHED_MANIFEST = "cached_live_manifest_json"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var catalogLoaded = false

    @Volatile
    private var syncStarted = false

    private var manifestListener: ListenerRegistration? = null
    private var activeLangListener: ListenerRegistration? = null
    private var listenedLangCode: String = ""

    private val _activeLanguage = MutableStateFlow("de")
    val activeLanguage: StateFlow<String> = _activeLanguage.asStateFlow()

    private val _manifestState = MutableStateFlow(LanguageManifestState())
    val manifestState: StateFlow<LanguageManifestState> = _manifestState.asStateFlow()

    // Extrahierter Offline-Basis-Katalog (assets/i18n/android_text_catalog.json)
    private val sourceTextToKey = ConcurrentHashMap<String, String>()
    private val seedEnByKey = ConcurrentHashMap<String, String>()

    // Live-Übersetzungen aus Firestore `app_i18n_live/lang_{code}` (oder lokalem Cache)
    private val livePacks = ConcurrentHashMap<String, Map<String, String>>()

    fun init(context: Context) {
        val appCtx = context.applicationContext
        val saved = getSelectedLanguage(appCtx)
        _activeLanguage.value = saved
        hydrateCachedManifest(appCtx)
        hydrateCachedLangPack(appCtx, saved)
        applyLocaleConfiguration(appCtx, saved)

        scope.launch {
            ensureCatalogLoaded(appCtx)
        }
    }

    fun getSelectedLanguage(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return ScriptBidiHelper.normalizeLangCode(prefs.getString(KEY_SELECTED_LANG, "de") ?: "de")
    }

    fun getActiveLanguage(): String = _activeLanguage.value

    fun getActiveLocale(): Locale = ScriptBidiHelper.localeFor(_activeLanguage.value)

    fun isRtlActive(): Boolean = ScriptBidiHelper.isRtlLanguage(_activeLanguage.value)

    fun getLanguageDisplayName(code: String): String {
        val norm = ScriptBidiHelper.normalizeLangCode(code)
        val found = _manifestState.value.enabledLanguages.firstOrNull {
            it.code.equals(norm, ignoreCase = true)
        }
        if (found != null) {
            return if (found.nativeName.equals(found.name, ignoreCase = true)) {
                found.nativeName
            } else {
                "${found.nativeName} (${found.name.substringBefore("–").trim()})"
            }
        }
        return when (norm.lowercase(Locale.ROOT)) {
            "de" -> "Deutsch"
            "en" -> "English (Englisch)"
            "ar" -> "العربية (Arabisch)"
            "he" -> "עברית (Hebräisch)"
            "tr" -> "Türkçe (Türkisch)"
            "ru" -> "Русский (Russisch)"
            "pl" -> "Polski (Polnisch)"
            "fr" -> "Français (Französisch)"
            "es" -> "Español (Spanisch)"
            "it" -> "Italiano (Italienisch)"
            "el" -> "Ελληνικά (Griechisch)"
            "bg" -> "Български (Bulgarisch)"
            "ro" -> "Română (Rumänisch)"
            "hr" -> "Hrvatski (Kroatisch)"
            "pt-pt" -> "Português (Portugiesisch)"
            "zh-hans" -> "简体中文 (Chinesisch)"
            "zh-hant" -> "繁體中文 (Chinesisch)"
            else -> norm.uppercase(Locale.ROOT)
        }
    }

    fun setSelectedLanguage(context: Context, langCode: String, onPackReady: (() -> Unit)? = null) {
        val appCtx = context.applicationContext
        val norm = ScriptBidiHelper.normalizeLangCode(langCode)
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SELECTED_LANG, norm)
            .apply()
        _activeLanguage.value = norm
        hydrateCachedLangPack(appCtx, norm)
        applyLocaleConfiguration(appCtx, norm)
        attachLangPackListener(appCtx, norm)

        // Sofort Live-Sprachpaket abrufen (falls noch nicht im Speicher) und Callback ausführen
        if (norm == "de" || livePacks.containsKey(norm)) {
            onPackReady?.invoke()
            return
        }
        runCatching {
            FirebaseFirestore.getInstance()
                .collection("app_i18n_live")
                .document("lang_$norm")
                .get()
                .addOnSuccessListener { doc ->
                    if (doc != null && doc.exists()) {
                        parseAndStoreLangPack(appCtx, norm, doc.data)
                    }
                    onPackReady?.invoke()
                }
                .addOnFailureListener {
                    onPackReady?.invoke()
                }
        }.onFailure {
            onPackReady?.invoke()
        }
    }

    private fun applyLocaleConfiguration(context: Context, langCode: String) {
        val locale = ScriptBidiHelper.localeFor(langCode)
        Locale.setDefault(locale)
        runCatching {
            val locales = LocaleListCompat.forLanguageTags(ScriptBidiHelper.normalizeLangCode(langCode))
            if (AppCompatDelegate.getApplicationLocales() != locales) {
                AppCompatDelegate.setApplicationLocales(locales)
            }
        }
        runCatching {
            val res = context.resources
            val cfg = Configuration(res.configuration)
            cfg.setLocale(locale)
            cfg.setLayoutDirection(locale)
            @Suppress("DEPRECATION")
            res.updateConfiguration(cfg, res.displayMetrics)
        }
    }

    @Synchronized
    fun startRealtimeSync(context: Context) {
        if (syncStarted) return
        syncStarted = true
        val appCtx = context.applicationContext
        init(appCtx)

        val firestore = runCatching { FirebaseFirestore.getInstance() }.getOrNull() ?: return
        manifestListener = firestore.collection("app_i18n_live")
            .document("manifest")
            .addSnapshotListener { doc, error ->
                if (error != null) {
                    Log.w(TAG, "i18n manifest listener error: ${error.message}")
                    return@addSnapshotListener
                }
                if (doc == null || !doc.exists()) return@addSnapshotListener
                parseAndStoreManifest(appCtx, doc.data)
                attachLangPackListener(appCtx, _activeLanguage.value)
            }

        attachLangPackListener(appCtx, _activeLanguage.value)
    }

    @Synchronized
    private fun attachLangPackListener(appCtx: Context, langCode: String) {
        val norm = ScriptBidiHelper.normalizeLangCode(langCode)
        if (norm == listenedLangCode && activeLangListener != null) return
        activeLangListener?.remove()
        activeLangListener = null
        listenedLangCode = norm

        val firestore = runCatching { FirebaseFirestore.getInstance() }.getOrNull() ?: return
        activeLangListener = firestore.collection("app_i18n_live")
            .document("lang_$norm")
            .addSnapshotListener { doc, error ->
                if (error != null) {
                    Log.w(TAG, "i18n lang_$norm listener error: ${error.message}")
                    return@addSnapshotListener
                }
                if (doc != null && doc.exists()) {
                    parseAndStoreLangPack(appCtx, norm, doc.data)
                }
            }
    }

    private fun parseAndStoreManifest(appCtx: Context, raw: Map<String, Any>?) {
        if (raw == null) return
        val version = (raw["version"] as? Number)?.toLong() ?: 1L
        val sourceLang = ScriptBidiHelper.normalizeLangCode(raw["sourceLanguage"]?.toString() ?: "de")
        val publishedAt = (raw["publishedAt"] as? Number)?.toLong() ?: 0L
        val rawLangs = raw["enabledLanguages"] as? List<*>
        val parsedLangs = mutableListOf<AvailableLanguageOption>()
        rawLangs?.forEach { item ->
            val m = item as? Map<*, *> ?: return@forEach
            val code = ScriptBidiHelper.normalizeLangCode(m["code"]?.toString())
            if (code.isBlank()) return@forEach
            val name = m["name"]?.toString()?.trim().orEmpty().ifBlank { code.uppercase(Locale.ROOT) }
            val nativeName = m["nativeName"]?.toString()?.trim().orEmpty().ifBlank { name }
            val script = m["script"]?.toString()?.trim().orEmpty().ifBlank { "Lateinisch" }
            val rtl = (m["rtl"] as? Boolean) ?: ScriptBidiHelper.isRtlLanguage(code)
            val cnt = (m["entryCount"] as? Number)?.toInt() ?: 0
            parsedLangs.add(AvailableLanguageOption(code, name, nativeName, script, rtl, cnt))
        }
        if (parsedLangs.none { it.code.equals("de", ignoreCase = true) }) {
            parsedLangs.add(0, AvailableLanguageOption("de", "Deutsch (Ausgangssprache)", "Deutsch", "Lateinisch", false))
        }
        val state = LanguageManifestState(
            version = version,
            sourceLanguage = sourceLang,
            enabledLanguages = parsedLangs,
            isSyncedFromCloud = true,
            publishedAt = publishedAt
        )
        _manifestState.value = state

        // Lokal cachen
        runCatching {
            val obj = JSONObject()
            obj.put("version", version)
            obj.put("sourceLanguage", sourceLang)
            obj.put("publishedAt", publishedAt)
            val arr = JSONArray()
            parsedLangs.forEach { l ->
                arr.put(JSONObject().apply {
                    put("code", l.code)
                    put("name", l.name)
                    put("nativeName", l.nativeName)
                    put("script", l.script)
                    put("rtl", l.rtl)
                    put("entryCount", l.entryCount)
                })
            }
            obj.put("enabledLanguages", arr)
            appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CACHED_MANIFEST, obj.toString())
                .apply()
        }
    }

    private fun hydrateCachedManifest(appCtx: Context) {
        val raw = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CACHED_MANIFEST, null) ?: return
        runCatching {
            val obj = JSONObject(raw)
            val arr = obj.optJSONArray("enabledLanguages") ?: return
            val list = mutableListOf<AvailableLanguageOption>()
            for (i in 0 until arr.length()) {
                val it = arr.optJSONObject(i) ?: continue
                val code = ScriptBidiHelper.normalizeLangCode(it.optString("code"))
                if (code.isBlank()) continue
                list.add(
                    AvailableLanguageOption(
                        code = code,
                        name = it.optString("name", code),
                        nativeName = it.optString("nativeName", code),
                        script = it.optString("script", "Lateinisch"),
                        rtl = it.optBoolean("rtl", ScriptBidiHelper.isRtlLanguage(code)),
                        entryCount = it.optInt("entryCount", 0)
                    )
                )
            }
            if (list.isNotEmpty()) {
                _manifestState.value = LanguageManifestState(
                    version = obj.optLong("version", 0L),
                    sourceLanguage = obj.optString("sourceLanguage", "de"),
                    enabledLanguages = list,
                    isSyncedFromCloud = obj.optLong("version", 0L) > 0L,
                    publishedAt = obj.optLong("publishedAt", 0L)
                )
            }
        }
    }

    private fun parseAndStoreLangPack(appCtx: Context, langCode: String, raw: Map<String, Any>?) {
        if (raw == null) return
        val rawEntries = raw["entries"] as? Map<*, *> ?: return
        val clean = HashMap<String, String>(rawEntries.size)
        rawEntries.forEach { (k, v) ->
            val ks = k?.toString()?.trim().orEmpty()
            val vs = v?.toString()?.trim().orEmpty()
            if (ks.isNotEmpty() && vs.isNotEmpty()) {
                clean[ks] = vs
            }
        }
        if (clean.isEmpty()) return
        livePacks[langCode] = clean

        scope.launch {
            runCatching {
                val dir = File(appCtx.filesDir, "i18n").apply { mkdirs() }
                val file = File(dir, "lang_${langCode.replace(Regex("[^A-Za-z0-9_-]"), "_")}.json")
                val json = JSONObject()
                clean.forEach { (k, v) -> json.put(k, v) }
                file.writeText(json.toString(), Charsets.UTF_8)
            }
        }
    }

    private fun hydrateCachedLangPack(appCtx: Context, langCode: String) {
        if (livePacks.containsKey(langCode)) return
        runCatching {
            val file = File(File(appCtx.filesDir, "i18n"), "lang_${langCode.replace(Regex("[^A-Za-z0-9_-]"), "_")}.json")
            if (!file.exists()) return
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            val map = HashMap<String, String>(obj.length())
            val it = obj.keys()
            while (it.hasNext()) {
                val k = it.next()
                val v = obj.optString(k, "")
                if (v.isNotEmpty()) map[k] = v
            }
            if (map.isNotEmpty()) livePacks[langCode] = map
        }
    }

    private fun ensureCatalogLoaded(appCtx: Context) {
        if (catalogLoaded) return
        synchronized(this) {
            if (catalogLoaded) return
            runCatching {
                val raw = appCtx.assets.open("i18n/android_text_catalog.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
                val root = JSONObject(raw)
                val arr = root.optJSONArray("entries") ?: return
                for (i in 0 until arr.length()) {
                    val e = arr.optJSONObject(i) ?: continue
                    val key = e.optString("key", "").trim()
                    val src = e.optString("sourceText", "").trim()
                    if (key.isEmpty() || src.isEmpty()) continue
                    sourceTextToKey.putIfAbsent(src, key)
                    val seeds = e.optJSONObject("seedTranslations")
                    val enSeed = seeds?.optString("en", "").orEmpty().trim()
                    if (enSeed.isNotEmpty()) {
                        seedEnByKey[key] = enSeed
                    }
                }
            }.onFailure {
                Log.w(TAG, "Offline text catalog load failed: ${it.message}")
            }
            catalogLoaded = true
        }
    }

    /**
     * Löst einen Katalog-Key (z. B. `str.system_languages_title`) gegen den Live-Sprachen-Speicher auf
     * und formatiert das Ergebnis mit voller Zeichen-/BiDi-/RTL-Logik.
     */
    fun translateByKey(key: String, fallback: String): String {
        val lang = _activeLanguage.value
        val pack = livePacks[lang]
        val hit = pack?.get(key)?.takeIf { it.isNotBlank() }
            ?: if (lang.equals("en", ignoreCase = true)) seedEnByKey[key] else null
        val chosen = hit ?: fallback
        return ScriptBidiHelper.formatForDisplay(chosen, lang)
    }

    /**
     * Übersetzt beliebigen statischen UI-Text (aus XML oder Kotlin) anhand der exakten
     * Reverse-Lookup-Tabelle des extrahierten Katalogs. Cloud-Anzeigen sind darin nicht enthalten.
     */
    fun translateText(context: Context, originalText: CharSequence?): CharSequence {
        if (originalText.isNullOrBlank()) return originalText ?: ""
        ensureCatalogLoaded(context.applicationContext)
        val rawStr = originalText.toString()
        val trimmed = rawStr.trim()
        val lang = _activeLanguage.value
        val key = sourceTextToKey[trimmed]
        if (key != null) {
            val translated = translateByKey(key, rawStr)
            return translated
        }
        return ScriptBidiHelper.formatForDisplay(rawStr, lang)
    }

    /**
     * Wendet Live-Übersetzungen + RTL/BiDi/Schrift-Regeln auf eine komplette Activity an.
     */
    fun applyToActivity(activity: Activity) {
        val lang = _activeLanguage.value
        val root = activity.window?.decorView ?: return
        applyToViewTree(activity, root, lang)
    }

    /**
     * Wendet Live-Übersetzungen + RTL/BiDi/Schrift-Regeln auf einen beliebigen View-Baum
     * (z. B. BottomSheetDialog, Dialog, Fragment) an.
     */
    fun applyToViewTree(context: Context, root: View?, langCode: String = _activeLanguage.value) {
        if (root == null) return
        ensureCatalogLoaded(context.applicationContext)
        val rtl = ScriptBidiHelper.isRtlLanguage(langCode)
        val dir = if (rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        if (root.layoutDirection != dir) {
            root.layoutDirection = dir
        }
        translateAndStyleRecursive(context.applicationContext, root, langCode)
    }

    private fun translateAndStyleRecursive(appCtx: Context, view: View, langCode: String) {
        if (view is TextInputLayout) {
            val curHint = view.hint?.toString().orEmpty()
            if (curHint.isNotBlank()) {
                val origHint = resolveStaticOriginal(
                    view = view,
                    currentText = curHint,
                    origTagId = R.id.tag_fk_orig_hint,
                    appliedTagId = R.id.tag_fk_applied_hint
                )
                if (origHint != null) {
                    val tr = translateText(appCtx, origHint).toString()
                    if (curHint != tr) view.hint = tr
                    view.setTag(R.id.tag_fk_applied_hint, tr)
                }
            }
        } else if (view is BottomNavigationView) {
            val menu = view.menu
            for (i in 0 until menu.size()) {
                val item = menu.getItem(i)
                val title = item.title?.toString().orEmpty()
                if (title.isNotBlank() && sourceTextToKey.containsKey(title.trim())) {
                    val tr = translateText(appCtx, title)
                    if (tr.toString() != title) item.title = tr
                }
            }
        } else if (view is TextView) {
            // Niemals Benutzereingaben in EditText übersetzen — nur statische TextViews!
            if (view !is android.widget.EditText) {
                val curText = view.text?.toString().orEmpty()
                if (curText.isNotBlank()) {
                    val origText = resolveStaticOriginal(
                        view = view,
                        currentText = curText,
                        origTagId = R.id.tag_fk_orig_text,
                        appliedTagId = R.id.tag_fk_applied_text
                    )
                    if (origText != null) {
                        val tr = translateText(appCtx, origText).toString()
                        if (curText != tr) view.text = tr
                        view.setTag(R.id.tag_fk_applied_text, tr)
                    }
                }
            }
            val curHint = view.hint?.toString().orEmpty()
            if (curHint.isNotBlank()) {
                val origHint = resolveStaticOriginal(
                    view = view,
                    currentText = curHint,
                    origTagId = R.id.tag_fk_orig_hint,
                    appliedTagId = R.id.tag_fk_applied_hint
                )
                if (origHint != null) {
                    val trH = translateText(appCtx, origHint).toString()
                    if (curHint != trH) view.hint = trH
                    view.setTag(R.id.tag_fk_applied_hint, trH)
                }
            }
            ScriptBidiHelper.applyToTextView(view, langCode)
        }

        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                translateAndStyleRecursive(appCtx, view.getChildAt(i), langCode)
            }
        }
    }

    /**
     * Liefert nur dann den statischen Quelltext zurück, wenn der aktuelle Text entweder
     * direkt im extrahierten statischen Katalog steht oder exakt dem zuletzt angewendeten
     * statischen Text entspricht. Dynamisch gesetzte Cloud-/Nutzerdaten werden NIE überschrieben.
     */
    private fun resolveStaticOriginal(
        view: View,
        currentText: String,
        origTagId: Int,
        appliedTagId: Int
    ): String? {
        val trimmed = currentText.trim()
        if (sourceTextToKey.containsKey(trimmed)) {
            view.setTag(origTagId, currentText)
            return currentText
        }
        val prevOrig = view.getTag(origTagId) as? String
        val prevApplied = view.getTag(appliedTagId) as? String
        if (!prevOrig.isNullOrBlank() && (currentText == prevApplied || currentText == prevOrig)) {
            return prevOrig
        }
        // Dynamischer Inhalt (z. B. Username, Cloud-News, Messwerte) -> Tags entfernen, nicht anfassen
        if (prevOrig != null || prevApplied != null) {
            view.setTag(origTagId, null)
            view.setTag(appliedTagId, null)
        }
        return null
    }

    // =========================================================================
    // CLOUD-INHALTE & CLOUD-BANNER SPRACH-FILTERUNG
    // Verhindert deutsche Wörter in Cloud-Bannern bei z. B. arabischer App-Sprache
    // =========================================================================

    fun shouldDisplayCloudItemForActiveLanguage(itemLanguage: String?): Boolean {
        val active = ScriptBidiHelper.baseLanguageTag(_activeLanguage.value)
        val raw = itemLanguage?.trim().orEmpty()
        if (raw.equals("all", ignoreCase = true)) return true
        if (raw.isEmpty()) {
            // Unsortierte Bestandsinhalte gelten als Ausgangssprache Deutsch -> bei z. B. Arabisch NICHT zeigen!
            return active == "de"
        }
        val normItem = ScriptBidiHelper.normalizeLangCode(raw)
        val normActive = ScriptBidiHelper.normalizeLangCode(_activeLanguage.value)
        if (normItem.equals(normActive, ignoreCase = true)) return true
        return ScriptBidiHelper.baseLanguageTag(normItem) == active
    }

    fun resolveLocalizedSlotBanner(
        config: GlobalDashboardConfig,
        slotKey: String,
        defaultUrl: String,
        defaultActive: Boolean,
        defaultText: String = "",
        defaultFit: String = "",
        defaultBgColor: String = ""
    ): ResolvedSlotBanner {
        val active = ScriptBidiHelper.normalizeLangCode(_activeLanguage.value)
        val activeBase = ScriptBidiHelper.baseLanguageTag(active)

        // 1. Prüfe gezielt hinterlegten sprachspezifischen Banner-Slot (z. B. localizedSlots["ar"]["home_hero"])
        val localizedMap = config.localizedSlots[active]
            ?: config.localizedSlots.entries.firstOrNull { ScriptBidiHelper.baseLanguageTag(it.key) == activeBase }?.value
        val localizedSlot = localizedMap?.get(slotKey)
        if (localizedSlot != null && localizedSlot.active && (localizedSlot.url.isNotBlank() || localizedSlot.text.isNotBlank())) {
            return ResolvedSlotBanner(
                url = localizedSlot.url,
                active = true,
                text = ScriptBidiHelper.formatForDisplay(localizedSlot.text, active),
                fit = localizedSlot.fit.ifBlank { defaultFit },
                bgColor = localizedSlot.bgColor.ifBlank { defaultBgColor }
            )
        }

        // 2. Prüfe Sprache des Standard-Slots: nur anzeigen, wenn sprachneutral ("all") oder passend zur App-Sprache!
        val slotLang = config.slotLanguages[slotKey]?.trim().orEmpty()
        val allowed = shouldDisplayCloudItemForActiveLanguage(slotLang)
        if (!allowed) {
            return ResolvedSlotBanner(url = "", active = false, text = "", fit = defaultFit, bgColor = defaultBgColor)
        }

        return ResolvedSlotBanner(
            url = defaultUrl,
            active = defaultActive,
            text = ScriptBidiHelper.formatForDisplay(defaultText, active),
            fit = defaultFit,
            bgColor = defaultBgColor
        )
    }
}
