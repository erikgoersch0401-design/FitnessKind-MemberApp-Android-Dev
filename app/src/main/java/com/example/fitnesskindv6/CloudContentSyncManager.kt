package com.example.fitnesskindv6

import android.content.Context
import android.util.Log
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class WidgetApiConfig(
    val weatherProvider: String = "auto",
    val hasWeatherApiKey: Boolean = false,
    val weatherUnits: String = "metric",
    val weatherFallbackToOpenMeteo: Boolean = true,
    val customFeedUrl: String = "",
    val hasCustomFeedApiKey: Boolean = false,
    val weatherProxyBaseUrl: String = "https://fitnesskind-bitme-3d-worker-528142173067.europe-west3.run.app"
)

data class BannerWidgetConfig(
    val id: String = "",
    val enabled: Boolean = true,
    val order: Int = 1,
    val title: String = "",
    val subtitle: String = "",
    val badge: String = "Widget",
    val accentColor: String = "#CC0000",
    val weeklyGoal: Int = 3,
    val customText: String = ""
) {
    companion object {
        fun defaults(): List<BannerWidgetConfig> = listOf(
            BannerWidgetConfig("weather", true, 1, "Studio-Wetter", "Live-Temperatur & Trainingsempfehlung", "Wetter-API", "#2563EB"),
            BannerWidgetConfig("studio_occupancy", true, 2, "Studio-Auslastung", "Aktuelle Auslastung deines Stammstudios", "Live", "#CC0000"),
            BannerWidgetConfig("weekly_training", true, 3, "Diese Woche", "Check-Ins & geplante Workouts", "Wochenziel", "#16A34A", weeklyGoal = 3),
            BannerWidgetConfig("last_workout", true, 4, "Letztes Training", "Deine letzte absolvierte Einheit", "Verlauf", "#EA580C"),
            BannerWidgetConfig("next_course", true, 5, "Nächster Kurs", "Kommende Studio-Kurse aus der Cloud", "Kurse", "#7C3AED"),
            BannerWidgetConfig("discover_studio", true, 6, "Studio Entdecken", "Standorte & Öffnungszeiten vergleichen", "Studios", "#0D9488"),
            BannerWidgetConfig("training_streak", false, 7, "Trainings-Streak", "Deine Trainings-Kontinuität", "Streak", "#DC2626"),
            BannerWidgetConfig("studio_tip", false, 8, "Studio-Hinweis", "Individueller Hinweis aus der Cloud", "Hinweis", "#D97706")
        )
    }
}

data class LocalizedBannerSlot(
    val url: String = "",
    val text: String = "",
    val fit: String = "",
    val bgColor: String = "",
    val active: Boolean = true
)

data class GlobalDashboardConfig(
    val tipOfTheDayTitle: String = "",
    val tipOfTheDayContent: String = "",
    val tipOfTheDayBgColor: String = "#1A1A1A",
    val rotatorIntervalSec: Long = 10L,
    val bannerWidgetDesignModel: String = "fitness_dark",
    val bannerWidgetAccentColor: String = "#CC0000",
    val widgetApiConfig: WidgetApiConfig = WidgetApiConfig(),
    val bannerWidgets: List<BannerWidgetConfig> = BannerWidgetConfig.defaults(),
    val welcomeSubtext: String = "",
    val homeHeroBannerUrl: String = "",
    val homeHeroBannerActive: Boolean = false,
    val trainingBannerUrl: String = "",
    val trainingBannerText: String = "",
    val trainingBannerActive: Boolean = false,
    val communityNoticeTitle: String = "",
    val communityNoticeText: String = "",
    val communityNoticeActive: Boolean = false,
    val voucherPromoTitle: String = "",
    val voucherPromoCode: String = "",
    val voucherPromoDesc: String = "",
    val voucherPromoActive: Boolean = false,
    val topHotbarBannerUrl: String = "",
    val topHotbarBannerActive: Boolean = true,
    val loginBannerUrl: String = "",
    val loginBannerActive: Boolean = true,
    val startupBannerUrl: String = "",
    val startupBannerActive: Boolean = true,
    val startupBannerFit: String = "fit",
    val startupBannerBgColor: String = "#000000",
    val startupDurationMs: Long = 1500L,
    val slotLanguages: Map<String, String> = emptyMap(),
    val localizedSlots: Map<String, Map<String, LocalizedBannerSlot>> = emptyMap(),
    val androidLatestVersionCode: Long = 0L,
    val androidLatestVersionName: String = "",
    val androidReleaseTag: String = "",
    val androidUpdateCommitCount: Int = 0,
    val androidApkDownloadUrl: String = "",
    val androidApkSizeBytes: Long = 0L,
    val androidApkSha256: String = "",
    val androidReleaseNotes: String = "",
    val contentVersion: Long = 0L,
    val updatedAt: Long = 0L,
    val isLoadedFromCloud: Boolean = false
)

data class BrandProfileData(
    val shortName: String = "FitnessKind",
    val companyName: String = "FitnessKind",
    val legalForm: String = "",
    val fullLegalName: String = "FitnessKind",
    val primaryMediaUrl: String = "",
    val primaryMediaType: String = "",
    val street: String = "",
    val houseNumber: String = "",
    val zipCode: String = "",
    val city: String = "",
    val address: String = "",
    val phone: String = "",
    val email: String = "",
    val website: String = "",
    val managingDirector: String = "",
    val commercialRegister: String = "",
    val vatId: String = "",
    val openingHours: String = "",
    val updatedAt: Long = 0L,
    val isLoadedFromCloud: Boolean = false
)

data class LegalTextEntry(
    val key: String = "",
    val title: String = "",
    val content: String = "",
    val versionDate: String = "",
    val active: Boolean = true,
    val webUrl: String = "",
    val updatedAt: Long = 0L,
    val updatedBy: String = ""
)

data class LegalTextsState(
    val docs: Map<String, LegalTextEntry> = emptyMap(),
    val updatedAt: Long = 0L,
    val updatedBy: String = "",
    val source: String = "Noch nicht geladen",
    val isLoadedFromCloud: Boolean = false,
    val isOfflineCache: Boolean = false
)

data class MapApiConfig(
    val provider: String = "carto",
    val providerLabel: String = "CARTO Basemaps",
    val apiKey: String = "",
    val apiKeyMasked: String = "",
    val lastTestOk: Boolean = false,
    val lastTestMessage: String = "",
    val lastTestedAt: Long = 0L,
    val updatedAt: Long = 0L,
    val source: String = "Noch nicht geladen",
    val isLoadedFromCloud: Boolean = false
)

/**
 * Zentraler Echtzeit-Sync-Manager zwischen Firebase Firestore (WebTool FK / fitnessapp-c2e81)
 * und der lokalen Room-Datenbank (AppDatabase) in FitnessKindV6.
 */
object CloudContentSyncManager {

    private const val TAG = "CloudContentSync"
    private const val PREFS_CLOUD_BANNERS = "cloud_banners_cache"
    private const val PREFS_CLOUD_BRAND_LEGAL = "cloud_brand_legal_cache"
    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val listeners = mutableListOf<ListenerRegistration>()

    @Volatile
    private var isStarted = false

    private val _dashboardConfig = MutableStateFlow(GlobalDashboardConfig())
    val dashboardConfig: StateFlow<GlobalDashboardConfig> = _dashboardConfig.asStateFlow()

    private val _brandProfile = MutableStateFlow(BrandProfileData())
    val brandProfile: StateFlow<BrandProfileData> = _brandProfile.asStateFlow()

    private val _legalTexts = MutableStateFlow(LegalTextsState())
    val legalTexts: StateFlow<LegalTextsState> = _legalTexts.asStateFlow()

    private val _mapConfig = MutableStateFlow(MapApiConfig())
    val mapConfig: StateFlow<MapApiConfig> = _mapConfig.asStateFlow()

    private val _hasCloudNews = MutableStateFlow(false)
    val hasCloudNews: StateFlow<Boolean> = _hasCloudNews.asStateFlow()

    private val _hasCloudCourses = MutableStateFlow(false)
    val hasCloudCourses: StateFlow<Boolean> = _hasCloudCourses.asStateFlow()

    private val _hasCloudChallenges = MutableStateFlow(false)
    val hasCloudChallenges: StateFlow<Boolean> = _hasCloudChallenges.asStateFlow()

    private val _hasCloudStudios = MutableStateFlow(false)
    val hasCloudStudios: StateFlow<Boolean> = _hasCloudStudios.asStateFlow()

    private val _hasCloudMemberships = MutableStateFlow(false)
    val hasCloudMemberships: StateFlow<Boolean> = _hasCloudMemberships.asStateFlow()

    private val _hasCloudPlans = MutableStateFlow(false)
    val hasCloudPlans: StateFlow<Boolean> = _hasCloudPlans.asStateFlow()

    @Synchronized
    fun startRealtimeSync(context: Context) {
        if (isStarted) return
        isStarted = true

        val appContext = context.applicationContext
        val roomDb = AppDatabase.getDatabase(appContext)
        val firestore = FirebaseFirestore.getInstance()

        // Zuletzt gecachte System-Banner, Brand-Profil, Rechtstexte & Karten-API-Konfig sofort bereitstellen
        hydrateCachedSystemBanners(appContext)
        hydrateCachedBrandAndLegal(appContext)

        Log.d(TAG, "Starting Firestore realtime sync listeners...")

        listenNews(firestore, roomDb)
        listenGlobalDashboard(appContext, firestore)
        listenBrandProfile(appContext, firestore)
        listenLegalTexts(appContext, firestore)
        listenMapConfig(appContext, firestore)
        listenCourses(firestore, roomDb)
        listenChallenges(firestore, roomDb)
        listenMemberships(firestore, roomDb)
        listenStudios(firestore, roomDb)
        listenTrainingPlans(firestore, roomDb)
    }

    @Synchronized
    fun stopRealtimeSync() {
        listeners.forEach { runCatching { it.remove() } }
        listeners.clear()
        isStarted = false
    }

    // 1. Collection: news
    private fun listenNews(firestore: FirebaseFirestore, roomDb: AppDatabase) {
        val reg = firestore.collection("news").addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.w(TAG, "news listener error: ${error.message}")
                return@addSnapshotListener
            }
            if (snapshot == null) return@addSnapshotListener
            _hasCloudNews.value = true

            val docs = snapshot.documents
            syncScope.launch {
                try {
                    val newsDao = roomDb.newsDao()
                    val existingList = newsDao.getAllNews()
                    val activeCloudIds = mutableSetOf<String>()

                    for (doc in docs) {
                        val isActive = doc.getBoolFlex("isActive", true)
                        val cloudId = doc.getStringFlex("id").ifEmpty { doc.id }
                        if (!isActive) {
                            newsDao.deleteByCloudId(cloudId)
                            continue
                        }

                        activeCloudIds.add(cloudId)
                        val existing = existingList.firstOrNull { it.cloudId == cloudId }
                            ?: existingList.firstOrNull { it.cloudId.isEmpty() && it.title == doc.getStringFlex("title") }

                        val entity = NewsEntity(
                            id = existing?.id ?: 0,
                            title = doc.getStringFlex("title"),
                            content = doc.getStringFlex("content"),
                            imageUrl = doc.getStringFlex("imageUrl").ifEmpty { null },
                            startTime = doc.getLongFlex("startTime", 0L),
                            endTime = doc.getLongFlex("endTime", 0L),
                            isActive = true,
                            createdAt = doc.getLongFlex("createdAt", existing?.createdAt ?: System.currentTimeMillis()),
                            cloudId = cloudId,
                            bgColor = doc.getStringFlex("bgColor", "#1A1A1A").ifEmpty { "#1A1A1A" },
                            theme = doc.getStringFlex("theme", "Gym").ifEmpty { "Gym" },
                            language = doc.getStringFlex("language")
                        )
                        newsDao.insertNews(entity)
                    }

                    // Entferne alle alten lokalen News (ohne cloudId) oder News, die in Firestore gelöscht/deaktiviert wurden
                    for (local in existingList) {
                        if (local.cloudId.isEmpty() || local.cloudId !in activeCloudIds) {
                            newsDao.deleteNews(local)
                        }
                    }
                    Log.d(TAG, "Synced ${activeCloudIds.size} active news from Firestore")
                } catch (e: Exception) {
                    Log.e(TAG, "Error syncing news to Room: ${e.message}", e)
                }
            }
        }
        listeners.add(reg)
    }

    private fun hydrateCachedSystemBanners(appContext: Context) {
        val prefs = appContext.getSharedPreferences(PREFS_CLOUD_BANNERS, Context.MODE_PRIVATE)
        val cachedTop = prefs.getString("topHotbarBannerUrl", "") ?: ""
        val cachedLogin = prefs.getString("loginBannerUrl", "") ?: ""
        val cachedStartup = prefs.getString("startupBannerUrl", "") ?: ""
        val cachedStartupFit = prefs.getString("startupBannerFit", "fit") ?: "fit"
        val cachedStartupBg = prefs.getString("startupBannerBgColor", "#000000") ?: "#000000"
        val cachedHomeHeroUrl = prefs.getString("homeHeroBannerUrl", "") ?: ""
        val cachedHomeHeroActive = prefs.getBoolean("homeHeroBannerActive", false)
        val cachedTrainingUrl = prefs.getString("trainingBannerUrl", "") ?: ""
        val cachedTrainingText = prefs.getString("trainingBannerText", "") ?: ""
        val cachedTrainingActive = prefs.getBoolean("trainingBannerActive", false)
        if (cachedTop.isNotEmpty() || cachedLogin.isNotEmpty() || cachedStartup.isNotEmpty() ||
            cachedHomeHeroActive || cachedTrainingActive
        ) {
            _dashboardConfig.value = _dashboardConfig.value.copy(
                homeHeroBannerUrl = cachedHomeHeroUrl,
                homeHeroBannerActive = cachedHomeHeroActive,
                trainingBannerUrl = cachedTrainingUrl,
                trainingBannerText = cachedTrainingText,
                trainingBannerActive = cachedTrainingActive,
                topHotbarBannerUrl = cachedTop,
                topHotbarBannerActive = prefs.getBoolean("topHotbarBannerActive", true),
                loginBannerUrl = cachedLogin,
                loginBannerActive = prefs.getBoolean("loginBannerActive", true),
                startupBannerUrl = cachedStartup,
                startupBannerActive = prefs.getBoolean("startupBannerActive", true),
                startupBannerFit = cachedStartupFit,
                startupBannerBgColor = cachedStartupBg,
                startupDurationMs = prefs.getLong("startupDurationMs", 1500L).coerceIn(800L, 5000L)
            )
        }
    }

    // 2. Document: admin_config/global_dashboard
    private fun listenGlobalDashboard(appContext: Context, firestore: FirebaseFirestore) {
        val reg = firestore.collection("admin_config")
            .document("global_dashboard")
            .addSnapshotListener { doc, error ->
                if (error != null) {
                    Log.w(TAG, "global_dashboard listener error: ${error.message}")
                    return@addSnapshotListener
                }
                if (doc == null || !doc.exists()) return@addSnapshotListener

                val intervalSec = doc.getLongFlex("rotatorIntervalSec", 10L).coerceIn(3L, 60L)
                val topHotbarUrl = doc.getStringFlex("topHotbarBannerUrl")
                val topHotbarActive = doc.getBoolFlex("topHotbarBannerActive", true)
                val loginUrl = doc.getStringFlex("loginBannerUrl")
                val loginActive = doc.getBoolFlex("loginBannerActive", true)
                val startupUrl = doc.getStringFlex("startupBannerUrl")
                val startupActive = doc.getBoolFlex("startupBannerActive", true)
                val startupFit = doc.getStringFlex("startupBannerFit", "fit").ifEmpty { "fit" }
                val startupBgColor = doc.getStringFlex("startupBannerBgColor", "#000000").ifEmpty { "#000000" }
                val startupDuration = doc.getLongFlex("startupDurationMs", 1500L).coerceIn(800L, 5000L)

                val rawApiMap = doc.get("widgetApiConfig") as? Map<*, *>
                val parsedApiConfig = if (rawApiMap != null) {
                    val prov = (rawApiMap["weatherProvider"]?.toString()?.trim().orEmpty())
                        .let { if (it in listOf("auto", "openweathermap", "open-meteo")) it else "auto" }
                    val units = (rawApiMap["weatherUnits"]?.toString()?.trim().orEmpty())
                        .let { if (it == "imperial") "imperial" else "metric" }
                    val fallback = when (val f = rawApiMap["weatherFallbackToOpenMeteo"]) {
                        is Boolean -> f
                        is Number -> f.toInt() != 0
                        is String -> !f.equals("false", ignoreCase = true)
                        else -> true
                    }
                    val hasWeatherKey = when (val h = rawApiMap["hasWeatherApiKey"]) {
                        is Boolean -> h
                        is Number -> h.toInt() != 0
                        is String -> h.equals("true", ignoreCase = true)
                        else -> false
                    }
                    val hasFeedKey = when (val h = rawApiMap["hasCustomFeedApiKey"]) {
                        is Boolean -> h
                        is Number -> h.toInt() != 0
                        is String -> h.equals("true", ignoreCase = true)
                        else -> false
                    }
                    val proxyBase = rawApiMap["weatherProxyBaseUrl"]?.toString()?.trim().orEmpty()
                        .ifBlank { "https://fitnesskind-bitme-3d-worker-528142173067.europe-west3.run.app" }
                    WidgetApiConfig(
                        weatherProvider = prov,
                        hasWeatherApiKey = hasWeatherKey,
                        weatherUnits = units,
                        weatherFallbackToOpenMeteo = fallback,
                        customFeedUrl = rawApiMap["customFeedUrl"]?.toString()?.trim().orEmpty(),
                        hasCustomFeedApiKey = hasFeedKey,
                        weatherProxyBaseUrl = proxyBase
                    )
                } else {
                    WidgetApiConfig()
                }

                val rawWidgetsList = doc.get("bannerWidgets") as? List<*>
                val parsedWidgets = if (rawWidgetsList != null && rawWidgetsList.isNotEmpty()) {
                    val defaultsById = BannerWidgetConfig.defaults().associateBy { it.id }
                    val mapped = rawWidgetsList.mapIndexedNotNull { idx, item ->
                        val m = item as? Map<*, *> ?: return@mapIndexedNotNull null
                        val wid = m["id"]?.toString()?.trim().orEmpty()
                        if (wid.isBlank() || wid == "uv_index" || wid == "air_quality") return@mapIndexedNotNull null
                        val def = defaultsById[wid]
                        val enabled = when (val ev = m["enabled"]) {
                            is Boolean -> ev
                            is Number -> ev.toInt() != 0
                            is String -> !ev.equals("false", ignoreCase = true) && ev != "0"
                            else -> def?.enabled ?: true
                        }
                        val order = (m["order"] as? Number)?.toInt()
                            ?: m["order"]?.toString()?.toIntOrNull()
                            ?: (idx + 1)
                        val goal = ((m["weeklyGoal"] as? Number)?.toInt()
                            ?: m["weeklyGoal"]?.toString()?.toIntOrNull()
                            ?: def?.weeklyGoal ?: 3).coerceIn(1, 14)
                        BannerWidgetConfig(
                            id = wid,
                            enabled = enabled,
                            order = order,
                            title = m["title"]?.toString()?.trim()?.ifBlank { def?.title ?: wid } ?: (def?.title ?: wid),
                            subtitle = m["subtitle"]?.toString()?.trim().orEmpty().ifBlank { def?.subtitle ?: "" },
                            badge = m["badge"]?.toString()?.trim()?.ifBlank { def?.badge ?: "Widget" } ?: (def?.badge ?: "Widget"),
                            accentColor = m["accentColor"]?.toString()?.trim()?.ifBlank { def?.accentColor ?: "#CC0000" } ?: (def?.accentColor ?: "#CC0000"),
                            weeklyGoal = goal,
                            customText = m["customText"]?.toString()?.trim().orEmpty()
                        )
                    }.sortedBy { it.order }
                    if (mapped.isNotEmpty()) mapped else BannerWidgetConfig.defaults()
                } else {
                    BannerWidgetConfig.defaults()
                }

                val rawDesignModel = doc.getStringFlex("bannerWidgetDesignModel", "fitness_dark")
                    .let { if (it in listOf("fitness_dark", "glass_hero", "split_kpi", "minimal_clean")) it else "fitness_dark" }
                val rawWidgetAccent = doc.getStringFlex("bannerWidgetAccentColor", "#CC0000").ifEmpty { "#CC0000" }

                val parsedSlotLanguages = mutableMapOf<String, String>()
                (doc.get("slotLanguages") as? Map<*, *>)?.forEach { (k, v) ->
                    val ks = k?.toString()?.trim().orEmpty()
                    val vs = v?.toString()?.trim().orEmpty()
                    if (ks.isNotEmpty() && vs.isNotEmpty()) parsedSlotLanguages[ks] = vs
                }

                val parsedLocalizedSlots = mutableMapOf<String, Map<String, LocalizedBannerSlot>>()
                (doc.get("localizedSlots") as? Map<*, *>)?.forEach { (langK, slotMapAny) ->
                    val langCode = langK?.toString()?.trim().orEmpty()
                    val slotMap = slotMapAny as? Map<*, *> ?: return@forEach
                    if (langCode.isEmpty()) return@forEach
                    val inner = mutableMapOf<String, LocalizedBannerSlot>()
                    slotMap.forEach { (slotK, entryAny) ->
                        val sk = slotK?.toString()?.trim().orEmpty()
                        val em = entryAny as? Map<*, *> ?: return@forEach
                        if (sk.isEmpty()) return@forEach
                        val isAct = when (val av = em["active"]) {
                            is Boolean -> av
                            is Number -> av.toInt() != 0
                            is String -> !av.equals("false", ignoreCase = true)
                            else -> true
                        }
                        inner[sk] = LocalizedBannerSlot(
                            url = em["url"]?.toString()?.trim().orEmpty(),
                            text = em["text"]?.toString()?.trim().orEmpty(),
                            fit = em["fit"]?.toString()?.trim().orEmpty(),
                            bgColor = em["bgColor"]?.toString()?.trim().orEmpty(),
                            active = isAct
                        )
                    }
                    if (inner.isNotEmpty()) parsedLocalizedSlots[langCode] = inner
                }

                val config = GlobalDashboardConfig(
                    tipOfTheDayTitle = doc.getStringFlex("tipOfTheDayTitle"),
                    tipOfTheDayContent = doc.getStringFlex("tipOfTheDayContent"),
                    tipOfTheDayBgColor = doc.getStringFlex("tipOfTheDayBgColor", "#1A1A1A").ifEmpty { "#1A1A1A" },
                    rotatorIntervalSec = intervalSec,
                    bannerWidgetDesignModel = rawDesignModel,
                    bannerWidgetAccentColor = rawWidgetAccent,
                    widgetApiConfig = parsedApiConfig,
                    bannerWidgets = parsedWidgets,
                    welcomeSubtext = doc.getStringFlex("welcomeSubtext"),
                    homeHeroBannerUrl = doc.getStringFlex("homeHeroBannerUrl"),
                    homeHeroBannerActive = doc.getBoolFlex("homeHeroBannerActive", false),
                    trainingBannerUrl = doc.getStringFlex("trainingBannerUrl"),
                    trainingBannerText = doc.getStringFlex("trainingBannerText"),
                    trainingBannerActive = doc.getBoolFlex("trainingBannerActive", false),
                    communityNoticeTitle = doc.getStringFlex("communityNoticeTitle"),
                    communityNoticeText = doc.getStringFlex("communityNoticeText"),
                    communityNoticeActive = doc.getBoolFlex("communityNoticeActive", false),
                    voucherPromoTitle = doc.getStringFlex("voucherPromoTitle"),
                    voucherPromoCode = doc.getStringFlex("voucherPromoCode"),
                    voucherPromoDesc = doc.getStringFlex("voucherPromoDesc"),
                    voucherPromoActive = doc.getBoolFlex("voucherPromoActive", false),
                    topHotbarBannerUrl = topHotbarUrl,
                    topHotbarBannerActive = topHotbarActive,
                    loginBannerUrl = loginUrl,
                    loginBannerActive = loginActive,
                    startupBannerUrl = startupUrl,
                    startupBannerActive = startupActive,
                    startupBannerFit = startupFit,
                    startupBannerBgColor = startupBgColor,
                    startupDurationMs = startupDuration,
                    slotLanguages = parsedSlotLanguages,
                    localizedSlots = parsedLocalizedSlots,
                    androidLatestVersionCode = doc.getLongFlex("androidLatestVersionCode", 0L),
                    androidLatestVersionName = doc.getStringFlex("androidLatestVersionName"),
                    androidReleaseTag = doc.getStringFlex("androidReleaseTag"),
                    androidUpdateCommitCount = doc.getLongFlex("androidUpdateCommitCount", 0L).toInt().coerceAtLeast(0),
                    androidApkDownloadUrl = doc.getStringFlex("androidApkDownloadUrl"),
                    androidApkSizeBytes = doc.getLongFlex("androidApkSizeBytes", 0L),
                    androidApkSha256 = doc.getStringFlex("androidApkSha256"),
                    androidReleaseNotes = doc.getStringFlex("androidReleaseNotes"),
                    contentVersion = doc.getLongFlex("contentVersion", 0L),
                    updatedAt = doc.getLongFlex("updatedAt", 0L),
                    isLoadedFromCloud = true
                )
                _dashboardConfig.value = config
                AppUpdateHelper.applyCloudConfigSnapshot(appContext, config)

                // System-Banner lokal cachen + fkblob GIFs vorladen für den nächsten App-Neustart
                appContext.getSharedPreferences(PREFS_CLOUD_BANNERS, Context.MODE_PRIVATE).edit()
                    .putString("homeHeroBannerUrl", config.homeHeroBannerUrl)
                    .putBoolean("homeHeroBannerActive", config.homeHeroBannerActive)
                    .putString("trainingBannerUrl", config.trainingBannerUrl)
                    .putString("trainingBannerText", config.trainingBannerText)
                    .putBoolean("trainingBannerActive", config.trainingBannerActive)
                    .putString("topHotbarBannerUrl", topHotbarUrl)
                    .putBoolean("topHotbarBannerActive", topHotbarActive)
                    .putString("loginBannerUrl", loginUrl)
                    .putBoolean("loginBannerActive", loginActive)
                    .putString("startupBannerUrl", startupUrl)
                    .putBoolean("startupBannerActive", startupActive)
                    .putString("startupBannerFit", startupFit)
                    .putString("startupBannerBgColor", startupBgColor)
                    .putLong("startupDurationMs", startupDuration)
                    .putString("bannerWidgetDesignModel", rawDesignModel)
                    .putString("bannerWidgetAccentColor", rawWidgetAccent)
                    .remove("weatherApiKey")
                    .putBoolean("hasWeatherApiKey", parsedApiConfig.hasWeatherApiKey)
                    .apply()

                CloudMediaLoader.prefetch(appContext, topHotbarUrl)
                CloudMediaLoader.prefetch(appContext, loginUrl)
                CloudMediaLoader.prefetch(appContext, startupUrl)

                Log.d(TAG, "Updated GlobalDashboardConfig v${config.contentVersion}")
            }
        listeners.add(reg)
    }

    // 3. Collection: courses
    private fun listenCourses(firestore: FirebaseFirestore, roomDb: AppDatabase) {
        val reg = firestore.collection("courses").addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.w(TAG, "courses listener error: ${error.message}")
                return@addSnapshotListener
            }
            if (snapshot == null) return@addSnapshotListener
            _hasCloudCourses.value = true

            val docs = snapshot.documents
            syncScope.launch {
                try {
                    val courseDao = roomDb.courseDao()
                    val existingList = courseDao.getAllCourses()
                    val activeCloudIds = mutableSetOf<String>()

                    for (doc in docs) {
                        val isActive = doc.getBoolFlex("isActive", true)
                        val cloudId = doc.getStringFlex("id").ifEmpty { doc.id }
                        if (!isActive) {
                            courseDao.deleteByCloudId(cloudId)
                            continue
                        }

                        val title = doc.getStringFlex("title").ifEmpty { doc.getStringFlex("name") }
                        if (title.isEmpty()) continue

                        activeCloudIds.add(cloudId)
                        val existing = existingList.firstOrNull { it.cloudId == cloudId }
                            ?: existingList.firstOrNull { it.cloudId.isEmpty() && it.title.equals(title, ignoreCase = true) }

                        val instructor = doc.getStringFlex("instructor")
                            .ifEmpty { doc.getStringFlex("trainer") }
                        val studio = doc.getStringFlex("studio")
                            .ifEmpty { doc.getStringFlex("studioName", "Alle Studios") }
                            .ifEmpty { "Alle Studios" }

                        val entity = CourseEntity(
                            id = existing?.id ?: 0,
                            title = title,
                            instructor = instructor,
                            date = doc.getStringFlex("date", existing?.date ?: ""),
                            time = doc.getStringFlex("time", existing?.time ?: ""),
                            duration = doc.getStringFlex("duration", "60 Min").ifEmpty { "60 Min" },
                            description = doc.getStringFlex("description"),
                            bannerImageUrl = doc.getStringFlex("bannerImageUrl")
                                .ifEmpty { doc.getStringFlex("imageUrl") },
                            bannerColor = doc.getStringFlex("bannerColor", "#4444FF").ifEmpty { "#4444FF" },
                            participants = doc.getIntFlex("participants", existing?.participants ?: 0),
                            maxParticipants = doc.getIntFlex("maxParticipants", 20).coerceAtLeast(1),
                            isSubscribed = existing?.isSubscribed ?: false,
                            detailsJson = existing?.detailsJson ?: "",
                            cloudId = cloudId,
                            studio = studio,
                            language = doc.getStringFlex("language")
                        )
                        courseDao.insertCourse(entity)
                    }

                    // Gelöschte oder deaktivierte Cloud-Kurse entfernen
                    for (local in existingList) {
                        if (local.cloudId.isNotEmpty() && local.cloudId !in activeCloudIds) {
                            courseDao.deleteCourse(local)
                        } else if (activeCloudIds.isNotEmpty() && local.cloudId.isEmpty() && isSeededCourse(local.title)) {
                            // Alte Hardcoded-Seeds entfernen sobald echte Cloud-Kurse vorhanden sind
                            courseDao.deleteCourse(local)
                        }
                    }
                    Log.d(TAG, "Synced ${activeCloudIds.size} active courses from Firestore")
                } catch (e: Exception) {
                    Log.e(TAG, "Error syncing courses to Room: ${e.message}", e)
                }
            }
        }
        listeners.add(reg)
    }

    // 4. Collection: challenges
    private fun listenChallenges(firestore: FirebaseFirestore, roomDb: AppDatabase) {
        val reg = firestore.collection("challenges").addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.w(TAG, "challenges listener error: ${error.message}")
                return@addSnapshotListener
            }
            if (snapshot == null) return@addSnapshotListener
            _hasCloudChallenges.value = true

            val docs = snapshot.documents
            syncScope.launch {
                try {
                    val challengeDao = roomDb.challengeDao()
                    val existingList = challengeDao.getAllChallenges()
                    val activeCloudIds = mutableSetOf<String>()

                    for (doc in docs) {
                        val isActive = doc.getBoolFlex("isActive", true)
                        val cloudId = doc.getStringFlex("id").ifEmpty { doc.id }
                        if (!isActive) {
                            challengeDao.deleteByCloudId(cloudId)
                            continue
                        }

                        val title = doc.getStringFlex("title").ifEmpty { doc.getStringFlex("name") }
                        if (title.isEmpty()) continue

                        activeCloudIds.add(cloudId)
                        val existing = existingList.firstOrNull { it.cloudId == cloudId }
                            ?: existingList.firstOrNull { it.cloudId.isEmpty() && it.title.equals(title, ignoreCase = true) }

                        val description = doc.getStringFlex("description")
                            .ifEmpty { doc.getStringFlex("info") }
                        val studio = doc.getStringFlex("studio")
                            .ifEmpty { doc.getStringFlex("studioName", "Alle Studios") }
                            .ifEmpty { "Alle Studios" }

                        val entity = ChallengeEntity(
                            id = existing?.id ?: 0,
                            title = title,
                            description = description,
                            category = doc.getStringFlex("category", "Wettkampf").ifEmpty { "Wettkampf" },
                            date = doc.getStringFlex("date", existing?.date ?: ""),
                            bannerImageUrl = doc.getStringFlex("bannerImageUrl")
                                .ifEmpty { doc.getStringFlex("imageUrl") },
                            bannerColor = doc.getStringFlex("bannerColor", "#FF4444").ifEmpty { "#FF4444" },
                            duration = doc.getStringFlex("duration"),
                            difficulty = doc.getStringFlex("difficulty", "Mittel"),
                            participants = doc.getIntFlex("participants", existing?.participants ?: 0),
                            isSubscribed = existing?.isSubscribed ?: false,
                            detailsJson = existing?.detailsJson ?: "",
                            cloudId = cloudId,
                            studio = studio,
                            language = doc.getStringFlex("language")
                        )
                        challengeDao.insertChallenge(entity)
                    }

                    // Gelöschte oder deaktivierte Cloud-Challenges entfernen
                    for (local in existingList) {
                        if (local.cloudId.isNotEmpty() && local.cloudId !in activeCloudIds) {
                            challengeDao.deleteChallenge(local)
                        } else if (activeCloudIds.isNotEmpty() && local.cloudId.isEmpty() && isSeededChallenge(local.title)) {
                            challengeDao.deleteChallenge(local)
                        }
                    }
                    Log.d(TAG, "Synced ${activeCloudIds.size} active challenges from Firestore")
                } catch (e: Exception) {
                    Log.e(TAG, "Error syncing challenges to Room: ${e.message}", e)
                }
            }
        }
        listeners.add(reg)
    }

    // 5. Collection: memberships (nur aktive Tarife laden, konform zu firestore.rules)
    private fun listenMemberships(firestore: FirebaseFirestore, roomDb: AppDatabase) {
        val reg = firestore.collection("memberships")
            .whereEqualTo("isActive", true)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "memberships listener error: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot == null) return@addSnapshotListener
                applyMembershipsSnapshot(snapshot.documents, roomDb)
            }
        listeners.add(reg)
    }

    fun refreshMembershipsOnce(context: Context) {
        val appContext = context.applicationContext
        val roomDb = AppDatabase.getDatabase(appContext)
        val firestore = FirebaseFirestore.getInstance()
        firestore.collection("memberships")
            .whereEqualTo("isActive", true)
            .get()
            .addOnSuccessListener { snapshot ->
                if (snapshot != null) {
                    applyMembershipsSnapshot(snapshot.documents, roomDb)
                }
            }
            .addOnFailureListener { error ->
                Log.w(TAG, "memberships one-shot refresh error: ${error.message}")
            }
    }

    private fun applyMembershipsSnapshot(
        docs: List<com.google.firebase.firestore.DocumentSnapshot>,
        roomDb: AppDatabase
    ) {
        _hasCloudMemberships.value = true
        syncScope.launch {
            try {
                val membershipDao = roomDb.membershipDao()
                val existingList = membershipDao.getAllMembershipsList()
                val presentCloudIds = mutableSetOf<String>()

                for (doc in docs) {
                    val cloudId = doc.id
                    val name = doc.getStringFlex("name")
                        .ifEmpty { doc.getStringFlex("membershipTier") }
                        .ifEmpty { doc.id }
                    if (name.isEmpty()) continue

                    presentCloudIds.add(cloudId)
                    val existing = existingList.firstOrNull { it.cloudId == cloudId }
                        ?: existingList.firstOrNull { it.cloudId.isEmpty() && it.name.equals(name, ignoreCase = true) }

                    val price = doc.getDoubleFlex("price", doc.getDoubleFlex("membershipPrice", 0.0))
                    val minDuration = doc.getIntFlex("minDuration", doc.getIntFlex("contractDurationMonths", 12))
                    val services = doc.getStringFlex("services")
                        .ifEmpty { doc.getStringFlex("Service") }
                    val validUntil = doc.getStringFlex("validUntil").ifEmpty { null }
                    val promotionName = doc.getStringFlex("promotionName").ifEmpty { null }
                    val baseContractName = doc.getStringFlex("baseContractName").ifEmpty { null }

                    val rawStudioId = doc.getStringFlex("studioId").trim()
                    val rawStudioIds = (doc.get("studioIds") as? List<*>)
                        ?.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
                        ?: emptyList()
                    val resolvedStudioId = rawStudioId.ifEmpty { rawStudioIds.firstOrNull().orEmpty() }
                    val rawScope = doc.getStringFlex("scope").trim().lowercase()
                    val resolvedScope = if (rawScope == "studio" && resolvedStudioId.isNotEmpty()) "studio" else "global"

                    val entity = MembershipEntity(
                        id = existing?.id ?: 0,
                        name = name,
                        price = price,
                        starterPackagePrice = doc.getDoubleFlex("starterPackagePrice", 0.0),
                        discountedMonthsCount = doc.getIntFlex("discountedMonthsCount", 0),
                        discountedPrice = doc.getDoubleFlex("discountedPrice", 0.0),
                        isDiscountAtStart = doc.getBoolFlex("isDiscountAtStart", true),
                        minDuration = minDuration,
                        services = services,
                        validFrom = doc.getStringFlex("validFrom"),
                        validUntil = validUntil,
                        promotionName = promotionName,
                        orderIndex = doc.getIntFlex("orderIndex", existing?.orderIndex ?: 0),
                        isActive = doc.getBoolFlex("isActive", true),
                        cloudId = cloudId,
                        baseContractName = baseContractName,
                        category = doc.getStringFlex("category", "Mitglieder").ifEmpty { "Mitglieder" },
                        scope = resolvedScope,
                        studioId = if (resolvedScope == "studio") resolvedStudioId else ""
                    )
                    membershipDao.insertMembership(entity)
                }

                // Alle deaktivierten, gelöschten oder lokalen Alt-Verträge ohne cloudId aus Room entfernen
                for (local in existingList) {
                    if (local.cloudId.isEmpty() || local.cloudId !in presentCloudIds) {
                        membershipDao.deleteMembership(local)
                    }
                }
                Log.d(TAG, "Synced ${presentCloudIds.size} active memberships from Firestore")
            } catch (e: Exception) {
                Log.e(TAG, "Error syncing memberships to Room: ${e.message}", e)
            }
        }
    }

    // 6. Collection: studios
    private fun listenStudios(firestore: FirebaseFirestore, roomDb: AppDatabase) {
        val reg = firestore.collection("studios").addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.w(TAG, "studios listener error: ${error.message}")
                return@addSnapshotListener
            }
            if (snapshot == null) return@addSnapshotListener
            _hasCloudStudios.value = true

            val docs = snapshot.documents
            syncScope.launch {
                try {
                    val studioDao = roomDb.studioDao()
                    val existingList = studioDao.getAllStudios()
                    val presentNames = mutableSetOf<String>()

                    for (doc in docs) {
                        val name = doc.getStringFlex("name").ifEmpty { doc.id }
                        if (name.isEmpty()) continue

                        presentNames.add(name.lowercase())
                        val existing = existingList.firstOrNull { it.name.equals(name, ignoreCase = true) }

                        val occupancy = doc.getStringFlex("occupancy")
                            .ifEmpty { doc.getStringFlex("status", "gut besucht") }
                            .ifEmpty { "gut besucht" }

                        val latVal = doc.getDoubleFlex("latitude", 0.0).let { if (it != 0.0) it else doc.getDoubleFlex("lat", existing?.latitude ?: 0.0) }
                        val lngVal = doc.getDoubleFlex("longitude", 0.0).let { if (it != 0.0) it else doc.getDoubleFlex("lng", existing?.longitude ?: 0.0) }

                        val entity = StudioEntity(
                            id = existing?.id ?: 0,
                            name = name,
                            address = doc.getStringFlex("address", existing?.address ?: ""),
                            latitude = latVal,
                            longitude = lngVal,
                            isFavorite = existing?.isFavorite ?: false,
                            phone = doc.getStringFlex("phone", existing?.phone ?: ""),
                            reviewUrl = doc.getStringFlex("reviewUrl", existing?.reviewUrl ?: ""),
                            googleMapsUrl = doc.getStringFlex("googleMapsUrl", existing?.googleMapsUrl ?: ""),
                            occupancy = occupancy,
                            openingHours = doc.getStringFlex("openingHours", existing?.openingHours ?: ""),
                            bannerImageUrl = doc.getStringFlex("bannerImageUrl", existing?.bannerImageUrl ?: "")
                        )
                        studioDao.insertStudio(entity)
                    }

                    if (presentNames.isNotEmpty() || !snapshot.metadata.isFromCache) {
                        for (local in existingList) {
                            if (local.name.lowercase() !in presentNames) {
                                studioDao.deleteStudio(local.id)
                            }
                        }
                    }
                    Log.d(TAG, "Synced ${presentNames.size} studios from Firestore")
                } catch (e: Exception) {
                    Log.e(TAG, "Error syncing studios to Room: ${e.message}", e)
                }
            }
        }
        listeners.add(reg)
    }

    // 7. Collection: training_plans
    private fun listenTrainingPlans(firestore: FirebaseFirestore, roomDb: AppDatabase) {
        val reg = firestore.collection("training_plans").addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.w(TAG, "training_plans listener error: ${error.message}")
                return@addSnapshotListener
            }
            if (snapshot == null) return@addSnapshotListener
            _hasCloudPlans.value = true

            val docs = snapshot.documents
            syncScope.launch {
                try {
                    val planDao = roomDb.trainingPlanDao()
                    val existingList = planDao.getAllPlans()
                    val presentCloudIds = mutableSetOf<String>()

                    for (doc in docs) {
                        val cloudId = doc.id
                        val name = doc.getStringFlex("name").ifEmpty { doc.getStringFlex("title") }
                        if (name.isEmpty()) continue

                        val isActive = doc.getBoolFlex("isActive", true)
                        if (!isActive) {
                            planDao.deleteByCloudId(cloudId)
                            continue
                        }

                        presentCloudIds.add(cloudId)
                        val existing = existingList.firstOrNull { it.cloudId == cloudId }
                            ?: existingList.firstOrNull {
                                it.cloudId.isEmpty() && !it.isCustom && it.name.equals(name, ignoreCase = true)
                            }

                        val isOfficial = doc.getBoolFlex("isOfficial", true)
                        val exercisesJson = doc.getStringFlex("exercisesJson", existing?.exercisesJson ?: "[]")
                            .ifEmpty { "[]" }

                        val entity = TrainingPlanEntity(
                            id = existing?.id ?: 0L,
                            name = name,
                            category = doc.getStringFlex("category", "Ganzkörper").ifEmpty { "Ganzkörper" },
                            description = doc.getStringFlex("description", existing?.description ?: ""),
                            creatorUid = existing?.creatorUid ?: "",
                            creatorName = doc.getStringFlex("creatorName", "FitnessKind Studio").ifEmpty { "FitnessKind Studio" },
                            publishDate = existing?.publishDate ?: "",
                            location = doc.getStringFlex("location", "Alle Studios").ifEmpty { "Alle Studios" },
                            exercisesJson = exercisesJson,
                            musclesJson = existing?.musclesJson ?: "",
                            warmupMinutes = doc.getIntFlex("warmupMinutes", existing?.warmupMinutes ?: 5),
                            cooldownMinutes = doc.getIntFlex("cooldownMinutes", existing?.cooldownMinutes ?: 5),
                            restBasicSeconds = doc.getIntFlex("restBasicSeconds", existing?.restBasicSeconds ?: 120),
                            restIsoSeconds = doc.getIntFlex("restIsoSeconds", existing?.restIsoSeconds ?: 60),
                            restSeconds = existing?.restSeconds ?: 60,
                            originalJson = existing?.originalJson,
                            isSubscribed = existing?.isSubscribed ?: false,
                            isCustom = existing?.isCustom ?: false,
                            metricsGoal = existing?.metricsGoal ?: "",
                            averageSetDurationMs = existing?.averageSetDurationMs ?: 0L,
                            autoAdvanceEnabled = existing?.autoAdvanceEnabled ?: false,
                            isAutoAdvanceCalibrationActive = existing?.isAutoAdvanceCalibrationActive ?: false,
                            weekdaysJson = existing?.weekdaysJson ?: "[]",
                            cloudId = cloudId,
                            isOfficial = isOfficial
                        )
                        planDao.insertPlan(entity)
                    }

                    // Gelöschte offizielle Cloud-Pläne entfernen (eigene/lokale Pläne nicht anfassen)
                    for (local in existingList) {
                        if (local.cloudId.isNotEmpty() && local.isOfficial && !local.isCustom && local.cloudId !in presentCloudIds) {
                            planDao.deletePlan(local)
                        }
                    }
                    Log.d(TAG, "Synced ${presentCloudIds.size} training plans from Firestore")
                } catch (e: Exception) {
                    Log.e(TAG, "Error syncing training plans to Room: ${e.message}", e)
                }
            }
        }
        listeners.add(reg)
    }

    private fun composeBrandAddress(street: String, houseNumber: String, zipCode: String, city: String, fallback: String): String {
        val line1 = listOf(street.trim(), houseNumber.trim()).filter { it.isNotEmpty() }.joinToString(" ")
        val line2 = listOf(zipCode.trim(), city.trim()).filter { it.isNotEmpty() }.joinToString(" ")
        val joined = listOf(line1, line2).filter { it.isNotEmpty() }.joinToString(", ")
        return joined.ifBlank { fallback.trim() }
    }

    private fun hydrateCachedBrandAndLegal(appContext: Context) {
        val prefs = appContext.getSharedPreferences(PREFS_CLOUD_BRAND_LEGAL, Context.MODE_PRIVATE)
        val cachedShort = prefs.getString("shortName", "") ?: ""
        val cachedPrim = prefs.getString("primaryMediaUrl", "") ?: ""
        if (cachedShort.isNotBlank() || cachedPrim.isNotBlank()) {
            val st = prefs.getString("street", "") ?: ""
            val hn = prefs.getString("houseNumber", "") ?: ""
            val zp = prefs.getString("zipCode", "") ?: ""
            val ct = prefs.getString("city", "") ?: ""
            val rawAddr = prefs.getString("address", "") ?: ""
            _brandProfile.value = BrandProfileData(
                shortName = cachedShort.ifBlank { "FitnessKind" },
                companyName = (prefs.getString("companyName", "") ?: "").ifBlank { cachedShort.ifBlank { "FitnessKind" } },
                legalForm = prefs.getString("legalForm", "") ?: "",
                fullLegalName = (prefs.getString("fullLegalName", "") ?: "").ifBlank { cachedShort.ifBlank { "FitnessKind" } },
                primaryMediaUrl = cachedPrim,
                primaryMediaType = prefs.getString("primaryMediaType", "") ?: "",
                street = st,
                houseNumber = hn,
                zipCode = zp,
                city = ct,
                address = composeBrandAddress(st, hn, zp, ct, rawAddr),
                phone = prefs.getString("phone", "") ?: "",
                email = prefs.getString("email", "") ?: "",
                website = prefs.getString("website", "") ?: "",
                managingDirector = prefs.getString("managingDirector", "") ?: "",
                commercialRegister = prefs.getString("commercialRegister", "") ?: "",
                vatId = prefs.getString("vatId", "") ?: "",
                openingHours = prefs.getString("openingHours", "") ?: "",
                updatedAt = prefs.getLong("brandUpdatedAt", 0L),
                isLoadedFromCloud = false
            )
        }
        val cachedLegalJson = prefs.getString("legalTextsJson", "") ?: ""
        if (cachedLegalJson.isNotBlank()) {
            try {
                val root = org.json.JSONObject(cachedLegalJson)
                val map = linkedMapOf<String, LegalTextEntry>()
                val docsObj = root.optJSONObject("docs")
                if (docsObj != null) {
                    val keys = docsObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val item = docsObj.optJSONObject(k) ?: continue
                        map[k] = LegalTextEntry(
                            key = k,
                            title = item.optString("title", ""),
                            content = item.optString("content", ""),
                            versionDate = item.optString("versionDate", ""),
                            active = item.optBoolean("active", true),
                            webUrl = item.optString("webUrl", ""),
                            updatedAt = item.optLong("updatedAt", 0L),
                            updatedBy = item.optString("updatedBy", "")
                        )
                    }
                }
                _legalTexts.value = LegalTextsState(
                    docs = map,
                    updatedAt = root.optLong("updatedAt", 0L),
                    updatedBy = root.optString("updatedBy", ""),
                    source = "Offline-Cache (admin_config/legal_texts)",
                    isLoadedFromCloud = false,
                    isOfflineCache = true
                )
            } catch (e: Exception) {
                Log.w(TAG, "Failed to parse cached legal texts: ${e.message}")
            }
        }
    }

    // 8. Zentrale Studio-Identität („Mein Fitnessstudio“): admin_config/brand_profile
    private fun listenBrandProfile(appContext: Context, firestore: FirebaseFirestore) {
        val reg = firestore.collection("admin_config").document("brand_profile")
            .addSnapshotListener { doc, error ->
                if (error != null) {
                    Log.w(TAG, "brand_profile listener error: ${error.message}")
                    return@addSnapshotListener
                }
                if (doc == null || !doc.exists()) return@addSnapshotListener
                val shortName = doc.getStringFlex("shortName", "FitnessKind").ifBlank { "FitnessKind" }
                val companyName = doc.getStringFlex("companyName", shortName).ifBlank { shortName }
                val legalForm = doc.getStringFlex("legalForm", "")
                val fullLegalName = doc.getStringFlex("fullLegalName", "")
                    .ifBlank { listOf(companyName, legalForm).filter { it.isNotBlank() }.joinToString(" ") }
                    .ifBlank { shortName }

                // Fallback fuer primaryMediaUrl & primaryMediaType aus mediaItems / primaryMediaId (heilt aeltere Dokumente)
                var primaryMediaUrl = doc.getStringFlex("primaryMediaUrl", "")
                var primaryMediaType = doc.getStringFlex("primaryMediaType", "")
                val primaryMediaId = doc.getStringFlex("primaryMediaId", "")
                val rawMedia = doc.get("mediaItems") as? List<*>
                if ((primaryMediaUrl.isBlank() || primaryMediaType.isBlank()) && !rawMedia.isNullOrEmpty()) {
                    val maps = rawMedia.mapNotNull { it as? Map<*, *> }
                    val picked = maps.firstOrNull { (it["id"]?.toString() ?: "") == primaryMediaId && primaryMediaId.isNotBlank() }
                        ?: maps.firstOrNull { (it["url"]?.toString() ?: "").isNotBlank() }
                    if (picked != null) {
                        if (primaryMediaUrl.isBlank()) primaryMediaUrl = picked["url"]?.toString()?.trim().orEmpty()
                        if (primaryMediaType.isBlank()) primaryMediaType = picked["type"]?.toString()?.trim().orEmpty()
                    }
                }

                val street = doc.getStringFlex("street", "")
                val houseNumber = doc.getStringFlex("houseNumber", "")
                val zipCode = doc.getStringFlex("zipCode", "")
                val city = doc.getStringFlex("city", "")
                val composedAddr = composeBrandAddress(street, houseNumber, zipCode, city, doc.getStringFlex("address", ""))
                val phone = doc.getStringFlex("phone", "")
                val email = doc.getStringFlex("email", "")
                val website = doc.getStringFlex("website", "")
                val managingDirector = doc.getStringFlex("managingDirector", "")
                val commercialRegister = doc.getStringFlex("commercialRegister", "")
                val vatId = doc.getStringFlex("vatId", "")
                val openingHours = doc.getStringFlex("openingHours", "")
                val updatedAt = doc.getLongFlex("updatedAt", System.currentTimeMillis())

                _brandProfile.value = BrandProfileData(
                    shortName = shortName,
                    companyName = companyName,
                    legalForm = legalForm,
                    fullLegalName = fullLegalName,
                    primaryMediaUrl = primaryMediaUrl,
                    primaryMediaType = primaryMediaType,
                    street = street,
                    houseNumber = houseNumber,
                    zipCode = zipCode,
                    city = city,
                    address = composedAddr,
                    phone = phone,
                    email = email,
                    website = website,
                    managingDirector = managingDirector,
                    commercialRegister = commercialRegister,
                    vatId = vatId,
                    openingHours = openingHours,
                    updatedAt = updatedAt,
                    isLoadedFromCloud = true
                )

                appContext.getSharedPreferences(PREFS_CLOUD_BRAND_LEGAL, Context.MODE_PRIVATE).edit()
                    .putString("shortName", shortName)
                    .putString("companyName", companyName)
                    .putString("legalForm", legalForm)
                    .putString("fullLegalName", fullLegalName)
                    .putString("primaryMediaUrl", primaryMediaUrl)
                    .putString("primaryMediaType", primaryMediaType)
                    .putString("street", street)
                    .putString("houseNumber", houseNumber)
                    .putString("zipCode", zipCode)
                    .putString("city", city)
                    .putString("address", composedAddr)
                    .putString("phone", phone)
                    .putString("email", email)
                    .putString("website", website)
                    .putString("managingDirector", managingDirector)
                    .putString("commercialRegister", commercialRegister)
                    .putString("vatId", vatId)
                    .putString("openingHours", openingHours)
                    .putLong("brandUpdatedAt", updatedAt)
                    .apply()

                if (primaryMediaUrl.isNotBlank()) {
                    CloudMediaLoader.prefetch(appContext, primaryMediaUrl)
                }
            }
        listeners.add(reg)
    }

    // 9. Zentrale Rechtstexte aus der Cloud (admin_config/legal_texts) — 0% Hardcoding
    private fun listenLegalTexts(appContext: Context, firestore: FirebaseFirestore) {
        val reg = firestore.collection("admin_config").document("legal_texts")
            .addSnapshotListener { doc, error ->
                if (error != null) {
                    Log.w(TAG, "legal_texts listener error: ${error.message}")
                    return@addSnapshotListener
                }
                if (doc == null || !doc.exists()) {
                    _legalTexts.value = LegalTextsState(
                        docs = emptyMap(),
                        updatedAt = System.currentTimeMillis(),
                        source = "Cloud (admin_config/legal_texts · noch leer)",
                        isLoadedFromCloud = true,
                        isOfflineCache = false
                    )
                    return@addSnapshotListener
                }
                val rawTexts = doc.get("texts") as? Map<*, *> ?: emptyMap<Any, Any>()
                val parsed = linkedMapOf<String, LegalTextEntry>()
                val cacheDocs = org.json.JSONObject()
                for ((kAny, vAny) in rawTexts) {
                    val rawKey = kAny?.toString()?.trim().orEmpty()
                    val m = vAny as? Map<*, *> ?: continue
                    if (rawKey.isEmpty()) continue
                    val key = when (rawKey.lowercase(java.util.Locale.ROOT)) {
                        "teilnahme" -> "teilnahmebedingungen"
                        "preisliste" -> "preisliste_hinweise"
                        else -> rawKey
                    }
                    val entry = LegalTextEntry(
                        key = key,
                        title = m["title"]?.toString()?.trim().orEmpty(),
                        content = m["content"]?.toString()?.trim().orEmpty(),
                        versionDate = m["versionDate"]?.toString()?.trim().orEmpty(),
                        active = (m["active"] as? Boolean) ?: true,
                        webUrl = m["webUrl"]?.toString()?.trim().orEmpty(),
                        updatedAt = (m["updatedAt"] as? Number)?.toLong() ?: 0L,
                        updatedBy = m["updatedBy"]?.toString()?.trim().orEmpty()
                    )
                    parsed[key] = entry
                    cacheDocs.put(
                        key,
                        org.json.JSONObject()
                            .put("title", entry.title)
                            .put("content", entry.content)
                            .put("versionDate", entry.versionDate)
                            .put("active", entry.active)
                            .put("webUrl", entry.webUrl)
                            .put("updatedAt", entry.updatedAt)
                            .put("updatedBy", entry.updatedBy)
                    )
                }
                val updatedAt = doc.getLongFlex("updatedAt", System.currentTimeMillis())
                val updatedBy = doc.getStringFlex("updatedBy", "")
                _legalTexts.value = LegalTextsState(
                    docs = parsed,
                    updatedAt = updatedAt,
                    updatedBy = updatedBy,
                    source = "Cloud (admin_config/legal_texts)",
                    isLoadedFromCloud = true,
                    isOfflineCache = false
                )

                val cacheRoot = org.json.JSONObject()
                    .put("updatedAt", updatedAt)
                    .put("updatedBy", updatedBy)
                    .put("docs", cacheDocs)
                appContext.getSharedPreferences(PREFS_CLOUD_BRAND_LEGAL, Context.MODE_PRIVATE).edit()
                    .putString("legalTextsJson", cacheRoot.toString())
                    .apply()
            }
        listeners.add(reg)
    }

    // 10. Zentrale Karten-API-Konfiguration (admin_config/map_config) — live fuer C.Map, Home-Map & Join-Karte
    // Sicherheit: Key wird NIEMALS im Klartext in SharedPreferences gecacht (Alt-Klartext-Key wird sofort entfernt, Key nur im RAM).
    private fun listenMapConfig(appContext: Context, firestore: FirebaseFirestore) {
        val prefs = appContext.getSharedPreferences(PREFS_CLOUD_BRAND_LEGAL, Context.MODE_PRIVATE)
        if (prefs.contains("mapApiKey")) {
            prefs.edit().remove("mapApiKey").apply()
        }

        val reg = firestore.collection("admin_config").document("map_config")
            .addSnapshotListener { doc, error ->
                if (error != null) {
                    Log.w(TAG, "map_config listener error: ${error.message}")
                    return@addSnapshotListener
                }
                applyMapConfigDoc(appContext, doc)
            }
        listeners.add(reg)
    }

    fun refreshMapConfigFromServer(context: Context, onDone: ((MapApiConfig) -> Unit)? = null) {
        val appContext = context.applicationContext
        val firestore = FirebaseFirestore.getInstance()
        firestore.collection("admin_config").document("map_config")
            .get(com.google.firebase.firestore.Source.SERVER)
            .addOnSuccessListener { doc ->
                val cfg = applyMapConfigDoc(appContext, doc)
                onDone?.invoke(cfg)
            }
            .addOnFailureListener {
                onDone?.invoke(_mapConfig.value)
            }
    }

    private fun applyMapConfigDoc(appContext: Context, doc: DocumentSnapshot?): MapApiConfig {
        val prefs = appContext.getSharedPreferences(PREFS_CLOUD_BRAND_LEGAL, Context.MODE_PRIVATE)
        if (prefs.contains("mapApiKey")) {
            prefs.edit().remove("mapApiKey").apply()
        }
        if (doc == null || !doc.exists()) {
            val emptyCfg = MapApiConfig(
                provider = "carto",
                providerLabel = "CARTO Basemaps",
                apiKey = "",
                apiKeyMasked = "",
                lastTestOk = false,
                lastTestMessage = "Karten-API-Key noch nicht im Studio Manager eingerichtet.",
                lastTestedAt = 0L,
                updatedAt = System.currentTimeMillis(),
                source = "Cloud (admin_config/map_config · noch nicht eingerichtet)",
                isLoadedFromCloud = true
            )
            _mapConfig.value = emptyCfg
            prefs.edit()
                .remove("mapApiKey")
                .remove("mapApiKeyMasked")
                .putBoolean("mapApiLastTestOk", false)
                .apply()
            return emptyCfg
        }
        val apiKey = doc.getStringFlex("apiKey", "")
        val masked = doc.getStringFlex("apiKeyMasked", "").ifBlank {
            if (apiKey.length > 8) "${apiKey.take(4)}…${apiKey.takeLast(4)}" else if (apiKey.isNotEmpty()) "****" else ""
        }
        val cfg = MapApiConfig(
            provider = doc.getStringFlex("provider", "carto").ifBlank { "carto" },
            providerLabel = doc.getStringFlex("providerLabel", "CARTO Basemaps").ifBlank { "CARTO Basemaps" },
            apiKey = apiKey,
            apiKeyMasked = masked,
            lastTestOk = doc.getBoolFlex("lastTestOk", false),
            lastTestMessage = doc.getStringFlex("lastTestMessage", ""),
            lastTestedAt = doc.getLongFlex("lastTestedAt", 0L),
            updatedAt = doc.getLongFlex("updatedAt", System.currentTimeMillis()),
            source = "Cloud (admin_config/map_config)",
            isLoadedFromCloud = true
        )
        _mapConfig.value = cfg
        // Nur maskierte Status-Metadaten (niemals Klartext-API-Key!) lokal ablegen
        prefs.edit()
            .remove("mapApiKey")
            .putString("mapApiProvider", cfg.provider)
            .putString("mapApiProviderLabel", cfg.providerLabel)
            .putString("mapApiKeyMasked", cfg.apiKeyMasked)
            .putBoolean("mapApiLastTestOk", cfg.lastTestOk)
            .putString("mapApiLastTestMessage", cfg.lastTestMessage)
            .putLong("mapApiLastTestedAt", cfg.lastTestedAt)
            .putLong("mapApiUpdatedAt", cfg.updatedAt)
            .apply()
        return cfg
    }

    private fun isSeededCourse(title: String): Boolean {
        return title in setOf("Yoga Flow", "HIIT Blast", "Rücken-Fit")
    }

    private fun isSeededChallenge(title: String): Boolean {
        return title in setOf("Bauch Beine Po", "1000 Liegestütze", "Marathon Hero")
    }

    // --- Flexible Firestore-Typ-Konvertierung (schützt vor String/Number/Boolean Mismatches aus JS) ---

    private fun DocumentSnapshot.getStringFlex(field: String, default: String = ""): String {
        val raw = get(field) ?: return default
        return raw.toString().trim()
    }

    private fun DocumentSnapshot.getBoolFlex(field: String, default: Boolean): Boolean {
        val raw = get(field) ?: return default
        return when (raw) {
            is Boolean -> raw
            is Number -> raw.toInt() != 0
            is String -> raw.equals("true", ignoreCase = true) || raw == "1"
            else -> default
        }
    }

    private fun DocumentSnapshot.getLongFlex(field: String, default: Long): Long {
        val raw = get(field) ?: return default
        return when (raw) {
            is Number -> raw.toLong()
            is String -> raw.trim().toLongOrNull() ?: raw.trim().toDoubleOrNull()?.toLong() ?: default
            is com.google.firebase.Timestamp -> raw.toDate().time
            else -> default
        }
    }

    private fun DocumentSnapshot.getIntFlex(field: String, default: Int): Int {
        val raw = get(field) ?: return default
        return when (raw) {
            is Number -> raw.toInt()
            is String -> raw.trim().toIntOrNull() ?: raw.trim().toDoubleOrNull()?.toInt() ?: default
            else -> default
        }
    }

    private fun DocumentSnapshot.getDoubleFlex(field: String, default: Double): Double {
        val raw = get(field) ?: return default
        return when (raw) {
            is Number -> raw.toDouble()
            is String -> raw.trim().replace(",", ".").toDoubleOrNull() ?: default
            else -> default
        }
    }
}
