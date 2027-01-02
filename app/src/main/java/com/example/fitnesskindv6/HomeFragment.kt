package com.example.fitnesskindv6

import android.Manifest
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.firebase.Firebase
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class HomeFragment : Fragment() {

    private lateinit var ivProfilePicContainer: View
    private lateinit var ivProfilePic: ImageView
    private lateinit var ivProfileBitMe: ImageView
    private lateinit var tvGreeting: TextView
    private lateinit var ivVerified: ImageView
    private lateinit var btnCheckIn: View
    private lateinit var llHomeProfileSyncErr: View
    private lateinit var tvHomeProfileSyncErr: TextView
    private lateinit var btnRetryHomeProfileSync: Button
    private val db by lazy { AppDatabase.getDatabase(requireContext()) }

    private var activeCheckIn: CheckInEntity? = null

    // Live Cloud-Sync & Coin-Flip State (Foto <-> BitMe)
    private var currentHomeUser: User? = null
    private var cloudPhotoUrl: String = ""
    private var cloudPhotoUpdatedAt: Long = 0L
    private var cloudBitMeUrl: String = ""
    private var cloudBitMeUpdatedAt: Long = 0L
    private var cloudDisplayMode: String = "" // "", "photo", "bitme", "flip"
    private var cloudDisplayModeUpdatedAt: Long = 0L
    private var bitMeLoadFailed: Boolean = false
    private var homeUserListenerReg: ListenerRegistration? = null
    private var observedCloudUid: String = ""
    private var flipJob: Job? = null
    private var scrollPauseJob: Job? = null
    private var isHomePopupOpen: Boolean = false
    private var isHomeTouchingAvatar: Boolean = false
    private var isHomeScrolling: Boolean = false
    private var isCurrentlyShowingBitMe: Boolean = false
    private var hasShownFirstFlip: Boolean = false
    private var activeProfilePopupRefresh: (() -> Unit)? = null

    private val pickHomePhotoLauncher = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val act = activity as? AppCompatActivity
            if (act != null) {
                MenuHelper.handleProfilePicUpload(act, uri)
            }
        }
    }

    // Cloud-Rotator (100% Cloud-News & einheitliche Banner-Widgets)
    private var currentDashboardIndex = 0
    private var dashboardItems = mutableListOf(
        DashboardItem(
            title = "FitnessKind Cloud",
            content = "Lade aktuelle News und Banner-Widgets…",
            bgColor = "#1A1A22",
            badge = "Cloud",
            accentColor = "#CC0000"
        )
    )
    private var cachedCloudNews = listOf<NewsEntity>()
    private var cachedStudiosList = listOf<StudioEntity>()
    private var liveWeatherCacheKey = ""
    private var liveWeatherFetchedAt = 0L
    private var liveWeatherSummary: LiveWeatherSummary? = null
    private val weatherRepository by lazy { WeatherRepository() }

    private var lastLocation: android.location.Location? = null
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var rotatorJob: kotlinx.coroutines.Job? = null
    private var rebuildJob: kotlinx.coroutines.Job? = null
    private var rotatorDurationMs: Long = 8000L
    private var dashboardGestureDetector: android.view.GestureDetector? = null

    data class DashboardItem(
        val title: String,
        val content: String,
        val bgColor: String,
        val studioName: String? = null,
        val imageUrl: String? = null,
        val badge: String = "",
        val accentColor: String = "#CC0000",
        val kpi: String = "",
        val kpiSub: String = ""
    )

    private fun observeStudios() {
        viewLifecycleOwner.lifecycleScope.launch {
            db.studioDao().getAllStudiosFlow().collect { allStudios ->
                cachedStudiosList = allStudios
                scheduleCloudRotatorRebuild()
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            // Alte lokale News-Einträge ohne Cloud-ID bereinigen
            val legacyNews = db.newsDao().getAllNews().filter { it.cloudId.isBlank() }
            for (oldNews in legacyNews) {
                db.newsDao().deleteNews(oldNews)
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            db.newsDao().getAllNewsFlow().collect { allNews ->
                cachedCloudNews = allNews
                scheduleCloudRotatorRebuild()
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            CloudContentSyncManager.dashboardConfig.collectLatest { config ->
                applyCloudDashboardConfig(config)
                scheduleCloudRotatorRebuild(forceWeatherRefresh = true)
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            CloudContentSyncManager.brandProfile.collectLatest { brand ->
                if (brand.isLoadedFromCloud && brand.shortName.isNotBlank()) {
                    if (dashboardItems.size == 1 && dashboardItems[0].title == "FitnessKind Cloud") {
                        dashboardItems[0] = dashboardItems[0].copy(title = "${brand.shortName} Cloud")
                    }
                    scheduleCloudRotatorRebuild()
                }
                applyCloudDashboardConfig(CloudContentSyncManager.dashboardConfig.value)
            }
        }
    }

    private fun applyCloudDashboardConfig(config: GlobalDashboardConfig) {
        val rootView = view
        if (rootView != null && isAdded) {
            val cardHero = rootView.findViewById<View>(R.id.cardHomeHeroBanner)
            val ivHero = rootView.findViewById<ImageView>(R.id.ivHomeHeroBanner)
            val brandPrimaryUrl = CloudContentSyncManager.brandProfile.value.primaryMediaUrl.trim()
            if (cardHero != null && ivHero != null) {
                val resolvedHero = AppLanguageManager.resolveLocalizedSlotBanner(
                    config = config,
                    slotKey = "home_hero",
                    defaultUrl = config.homeHeroBannerUrl,
                    defaultActive = config.homeHeroBannerActive
                )
                val effectiveHeroUrl = if (resolvedHero.active && resolvedHero.url.isNotBlank()) {
                    resolvedHero.url
                } else {
                    brandPrimaryUrl
                }
                if (effectiveHeroUrl.isNotBlank() || (resolvedHero.active && !CloudMediaLoader.isNetworkConnected(requireContext()))) {
                    cardHero.visibility = View.VISIBLE
                    CloudMediaLoader.loadBanner(
                        imageView = ivHero,
                        rawUrl = effectiveHeroUrl,
                        fallbackDrawableRes = R.drawable.logo_fitness_kind,
                        centerCrop = true
                    )
                } else {
                    cardHero.visibility = View.GONE
                }
            }
        }

        if (!config.isLoadedFromCloud) return

        val newDurationMs = config.rotatorIntervalSec.coerceIn(3L, 60L) * 1000L
        val intervalChanged = rotatorDurationMs != newDurationMs
        rotatorDurationMs = newDurationMs

        if (rootView != null && isAdded && intervalChanged) {
            restartRotator(rootView)
        }
    }

    private fun scheduleCloudRotatorRebuild(forceWeatherRefresh: Boolean = false) {
        if (!isAdded) return
        rebuildJob?.cancel()
        rebuildJob = viewLifecycleOwner.lifecycleScope.launch {
            rebuildCloudRotatorItems(forceWeatherRefresh)
        }
    }

    private suspend fun rebuildCloudRotatorItems(forceWeatherRefresh: Boolean = false) {
        if (!isAdded) return
        val config = CloudContentSyncManager.dashboardConfig.value
        val baseAccent = config.bannerWidgetAccentColor.ifBlank { "#CC0000" }
        val now = System.currentTimeMillis()
        val activeLang = AppLanguageManager.getActiveLanguage()
        val rebuilt = mutableListOf<DashboardItem>()

        // 1. 100% Cloud-News & Home-Banner (Firestore Collection "news") – strikt nach aktiver Sprache gefiltert
        val activeNews = cachedCloudNews.filter {
            it.cloudId.isNotBlank() &&
                it.isActive &&
                (it.startTime == 0L || it.startTime <= now) &&
                (it.endTime == 0L || it.endTime >= now) &&
                AppLanguageManager.shouldDisplayCloudItemForActiveLanguage(it.language)
        }
        activeNews.forEach { news ->
            rebuilt.add(
                DashboardItem(
                    title = ScriptBidiHelper.formatForDisplay(news.title.ifBlank { "Studio-News" }, activeLang),
                    content = ScriptBidiHelper.formatForDisplay(news.content, activeLang),
                    bgColor = news.bgColor.ifBlank { "#1A1A22" },
                    imageUrl = news.imageUrl?.ifBlank { null },
                    badge = "Studio-News",
                    accentColor = news.bgColor.takeIf { it.startsWith("#") && !it.equals("#1A1A1A", true) } ?: baseAccent
                )
            )
        }

        // Daten für aktive Banner-Widgets laden
        val allStudios = if (cachedStudiosList.isNotEmpty()) cachedStudiosList else db.studioDao().getAllStudios()
        val hasLocationPerm = ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val favoriteStudio = db.studioDao().getFavoriteStudio()
            ?: if (hasLocationPerm && lastLocation != null) findClosestStudio(allStudios, lastLocation!!) else null
            ?: allStudios.firstOrNull()
        val discoverStudio = favoriteStudio?.let { fav ->
            allStudios.firstOrNull { it.id != fav.id }
        } ?: allStudios.firstOrNull()

        val cal = Calendar.getInstance().apply {
            firstDayOfWeek = Calendar.MONDAY
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val checkInCount = db.checkInDao().getCheckInCountForWeek(cal.timeInMillis)
        val df = SimpleDateFormat("yyyy-MM-dd", Locale.GERMAN)
        val weekPlans = mutableListOf<String>()
        val tempCal = Calendar.getInstance().apply {
            firstDayOfWeek = Calendar.MONDAY
            set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
        }
        for (i in 0 until 7) {
            val plan = db.calendarDao().getPlanForDate(df.format(tempCal.time))
            if (plan != null) {
                val dayShort = SimpleDateFormat("E", Locale.GERMAN).format(tempCal.time)
                weekPlans.add("$dayShort: ${plan.planName}")
            }
            tempCal.add(Calendar.DAY_OF_YEAR, 1)
        }
        val allWorkoutLogs = db.workoutLogDao().getAllLogs()
        val latestWorkout = allWorkoutLogs.firstOrNull()
        val allCourses = db.courseDao().getAllCourses()

        // 2. Einheitliche Cloud-Banner-Widgets (Sortierung & Sichtbarkeit aus WebTool FK)
        val activeWidgets = config.bannerWidgets
            .filter { it.enabled && it.id != "uv_index" && it.id != "air_quality" }
            .sortedBy { it.order }

        for (w in activeWidgets) {
            val accent = w.accentColor.ifBlank { baseAccent }
            val badge = w.badge.ifBlank { "Widget" }
            when (w.id) {
                "weather" -> {
                    val studio = favoriteStudio
                    if (studio != null) {
                        val apiCfg = config.widgetApiConfig
                        val wKey = "${studio.name}|${studio.latitude}|${studio.longitude}|${apiCfg.weatherProvider}|${apiCfg.hasWeatherApiKey}|${apiCfg.weatherUnits}"
                        val isFresh = !forceWeatherRefresh && wKey == liveWeatherCacheKey && (now - liveWeatherFetchedAt < 300_000L) && liveWeatherSummary != null
                        val summary = if (isFresh) {
                            liveWeatherSummary
                        } else {
                            liveWeatherCacheKey = wKey
                            liveWeatherFetchedAt = now
                            weatherRepository.getLiveStudioWeather(studio.latitude, studio.longitude, apiCfg).also {
                                liveWeatherSummary = it
                            }
                        }
                        val titleText = w.title.ifBlank { "🌤️ Studio-Wetter" } + " · ${studio.name}"
                        val bodyText = if (summary != null) {
                            "${summary.condition} · ${summary.fitnessHint}\n\nStandort: FitnessKind ${studio.name}\nWetterlage: ${summary.condition}\nTemperatur: ${summary.tempDisplay}\nQuelle: ${summary.source}"
                        } else {
                            "Standort: ${studio.name} · Wetterdaten über Cloud-API (${apiCfg.weatherProvider})."
                        }
                        rebuilt.add(
                            DashboardItem(
                                title = titleText,
                                content = bodyText,
                                bgColor = "#141D2F",
                                studioName = studio.name,
                                badge = badge,
                                accentColor = accent,
                                kpi = summary?.tempDisplay ?: "—",
                                kpiSub = summary?.source ?: studio.name
                            )
                        )
                    }
                }
                "studio_occupancy" -> {
                    val s = favoriteStudio
                    val status = s?.occupancy?.ifBlank { "keine Live-Daten" } ?: "keine Live-Daten"
                    val tsBerlin = formatHomeBerlinTime(now)
                    val cleanTitle = w.title.replace(Regex("""^[^\p{L}\p{N}]+"""), "").trim().ifBlank { "Studio-Auslastung" }
                    val hoursLine = if (!s?.openingHours.isNullOrBlank()) "\nÖffnungszeiten: ${s?.openingHours}" else ""
                    rebuilt.add(
                        DashboardItem(
                            title = cleanTitle,
                            content = if (s != null) {
                                "${s.name} · Quelle: Cloud (studios) · Stand: $tsBerlin\n\nStandort: ${s.name}\nAdresse: ${s.address}$hoursLine\nAktuelle Auslastung: $status\nQuelle: Cloud (studios) · Stand: $tsBerlin"
                            } else {
                                "Keine Studios aus der Cloud geladen · Stand: $tsBerlin"
                            },
                            bgColor = "#1A1A22",
                            studioName = s?.name,
                            imageUrl = s?.bannerImageUrl?.ifBlank { null },
                            badge = badge,
                            accentColor = accent,
                            kpi = status,
                            kpiSub = s?.name ?: "Studio"
                        )
                    )
                }
                "weekly_training" -> {
                    val goal = w.weeklyGoal.coerceIn(1, 14)
                    val summary = if (weekPlans.isEmpty()) {
                        "$checkInCount von $goal Besuchen diese Woche · ${allWorkoutLogs.size} Workouts\n\nDu warst bisher $checkInCount Mal im Studio. Plane dein nächstes Training im Kalender!"
                    } else {
                        "$checkInCount/$goal Besuchen · Geplant: ${weekPlans.joinToString(", ")}\n\nWochenplan:\n${weekPlans.joinToString("\n")}\n\nGym-Check-Ins diese Woche: $checkInCount"
                    }
                    rebuilt.add(
                        DashboardItem(
                            title = w.title.ifBlank { "🏋️ Diese Woche" },
                            content = summary,
                            bgColor = "#132219",
                            badge = badge,
                            accentColor = accent,
                            kpi = "$checkInCount/$goal",
                            kpiSub = "Wochenziel"
                        )
                    )
                }
                "last_workout" -> {
                    val body = if (latestWorkout != null) {
                        val dateText = SimpleDateFormat("dd.MM.yyyy", Locale.GERMAN).format(Date(latestWorkout.date))
                        "${latestWorkout.planName} (${latestWorkout.durationMinutes} Min.)\n\nDatum: $dateText\nPlan: ${latestWorkout.planName}\nDauer: ${latestWorkout.durationMinutes} Minuten\nGesamtvolumen: ${latestWorkout.totalVolume.toInt()} kg"
                    } else {
                        w.subtitle.ifBlank { "Noch kein Workout protokolliert." } + "\n\nStarte im Reiter Training deine nächste Einheit!"
                    }
                    rebuilt.add(
                        DashboardItem(
                            title = w.title.ifBlank { "💪 Letztes Training" },
                            content = body,
                            bgColor = "#241914",
                            badge = badge,
                            accentColor = accent,
                            kpi = if (latestWorkout != null) "${latestWorkout.durationMinutes} Min" else "Start",
                            kpiSub = if (latestWorkout != null) "Letzte Einheit" else "Bereit"
                        )
                    )
                }
                "next_course" -> {
                    val favName = favoriteStudio?.name.orEmpty()
                    val matchedCourse = allCourses.firstOrNull {
                        it.studio.equals(favName, true) || it.studio.equals("Alle Studios", true)
                    } ?: allCourses.firstOrNull()
                    val body = if (matchedCourse != null) {
                        "${matchedCourse.title} · ${matchedCourse.date} ${matchedCourse.time}\n\nTrainer: ${matchedCourse.instructor}\nStudio: ${matchedCourse.studio.ifBlank { "Alle Studios" }}\nDauer: ${matchedCourse.duration}\n\n${matchedCourse.description}"
                    } else {
                        w.subtitle.ifBlank { "Aktuelle Studio-Kurse in der Cloud ansehen." }
                    }
                    rebuilt.add(
                        DashboardItem(
                            title = w.title.ifBlank { "📅 Nächster Kurs" },
                            content = body,
                            bgColor = "#1F162A",
                            imageUrl = matchedCourse?.bannerImageUrl?.ifBlank { null },
                            badge = badge,
                            accentColor = accent,
                            kpi = matchedCourse?.time?.ifBlank { matchedCourse.date } ?: "Kurse",
                            kpiSub = matchedCourse?.studio?.ifBlank { favName.ifBlank { "Cloud" } } ?: "Cloud"
                        )
                    )
                }
                "discover_studio" -> {
                    val s = discoverStudio
                    if (s != null) {
                        var distInfo = ""
                        if (favoriteStudio != null && favoriteStudio.id != s.id) {
                            val res = FloatArray(1)
                            android.location.Location.distanceBetween(
                                favoriteStudio.latitude, favoriteStudio.longitude,
                                s.latitude, s.longitude, res
                            )
                            distInfo = " (${String.format(Locale.GERMAN, "%.1f", res[0] / 1000f)} km entfernt)"
                        }
                        rebuilt.add(
                            DashboardItem(
                                title = w.title.ifBlank { "🔍 Studio Entdecken" },
                                content = "FitnessKind ${s.name}$distInfo · ${s.occupancy.ifBlank { "Live-Daten" }}\n\nAdresse: ${s.address}\nÖffnungszeiten: ${s.openingHours}\nAktuelle Auslastung: ${s.occupancy.ifBlank { "gut besucht" }}",
                                bgColor = "#122325",
                                studioName = s.name,
                                imageUrl = s.bannerImageUrl.ifBlank { null },
                                badge = badge,
                                accentColor = accent,
                                kpi = s.name,
                                kpiSub = s.occupancy.ifBlank { "Standort" }
                            )
                        )
                    }
                }
                "training_streak" -> {
                    rebuilt.add(
                        DashboardItem(
                            title = w.title.ifBlank { "🔥 Trainings-Streak" },
                            content = "${allWorkoutLogs.size} abgeschlossene Workouts · $checkInCount Check-Ins diese Woche\n\nBleib kontinuierlich am Ball, um deinen Trainings-Streak weiter auszubauen!",
                            bgColor = "#271416",
                            badge = badge,
                            accentColor = accent,
                            kpi = "${allWorkoutLogs.size}×",
                            kpiSub = "Workouts"
                        )
                    )
                }
                "studio_tip" -> {
                    val tipBody = w.customText.ifBlank { config.tipOfTheDayContent }.trim()
                    if (tipBody.isNotBlank()) {
                        rebuilt.add(
                            DashboardItem(
                                title = config.tipOfTheDayTitle.ifBlank { w.title.ifBlank { "💡 Studio-Hinweis" } },
                                content = tipBody,
                                bgColor = config.tipOfTheDayBgColor.ifBlank { "#2D1E05" },
                                badge = badge,
                                accentColor = accent
                            )
                        )
                    }
                }
            }
        }

        if (rebuilt.isEmpty()) {
            rebuilt.add(
                DashboardItem(
                    title = "FitnessKind Cloud",
                    content = "Keine aktiven Banner oder Widgets im Inhalts-Manager aktiviert.\n\nAktiviere Studio-News oder Banner-Widgets im WebTool FK.",
                    bgColor = "#1A1A22",
                    badge = "Cloud",
                    accentColor = baseAccent
                )
            )
        }

        dashboardItems = rebuilt
        if (currentDashboardIndex >= dashboardItems.size) {
            currentDashboardIndex = 0
        }

        val rootView = view ?: return
        if (isAdded) {
            val tvTitle = rootView.findViewById<TextView>(R.id.tvDashboardTitle)
            val tvText = rootView.findViewById<TextView>(R.id.tvTipText)
            val cardTip = rootView.findViewById<View>(R.id.cardTip)
            if (tvTitle != null && tvText != null && cardTip != null) {
                updateDashboardUI(tvTitle, tvText, cardTip)
            }
        }
    }

    private fun findClosestStudio(studios: List<StudioEntity>, location: android.location.Location): StudioEntity? {
        return studios.minByOrNull { studio ->
            val studioLoc = android.location.Location("").apply {
                latitude = studio.latitude
                longitude = studio.longitude
            }
            location.distanceTo(studioLoc)
        }
    }

    private fun requestLocationAndStart() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            fusedLocationClient.lastLocation.addOnSuccessListener { location ->
                lastLocation = location
                scheduleCloudRotatorRebuild()
            }
        }
        view?.let { startDashboardRotator(it) }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.fragment_home, container, false)

        ivProfilePicContainer = view.findViewById(R.id.ivProfilePicContainer)
        ivProfilePic = view.findViewById(R.id.ivProfilePicHome)
        ivProfileBitMe = view.findViewById(R.id.ivProfileBitMeHome)
        tvGreeting = view.findViewById(R.id.tvGreeting)
        ivVerified = view.findViewById(R.id.ivVerifiedHome)
        btnCheckIn = view.findViewById(R.id.btnCheckIn)
        llHomeProfileSyncErr = view.findViewById(R.id.llHomeProfileSyncErr)
        tvHomeProfileSyncErr = view.findViewById(R.id.tvHomeProfileSyncErr)
        btnRetryHomeProfileSync = view.findViewById(R.id.btnRetryHomeProfileSync)
        val btnSteckbrief = view.findViewById<Button>(R.id.btnSteckbrief)
        val tvMemberSince = view.findViewById<TextView>(R.id.tvMemberSince)
        val btnNotifications = view.findViewById<View>(R.id.btnNotifications)
        val nestedScroll = view.findViewById<NestedScrollView>(R.id.homeNestedScroll)

        ivProfilePicContainer.cameraDistance = 8000f * resources.displayMetrics.density

        btnNotifications.setOnClickListener {
            showNotificationsBottomSheet()
        }

        if (btnNotifications is ImageView) {
            viewLifecycleOwner.lifecycleScope.launch {
                val currentUser = db.userDao().getCurrentUser()
                if (currentUser != null && !currentUser.isGuestAccount && currentUser.uid.isNotBlank()) {
                    CloudNotificationManager.startListening(requireContext(), currentUser.uid)
                    db.notificationDao().getUnreadCountFlow(currentUser.uid).collectLatest { unreadCount ->
                        if (unreadCount > 0) {
                            btnNotifications.setColorFilter(Color.parseColor("#EF4444"))
                        } else {
                            btnNotifications.clearColorFilter()
                        }
                    }
                } else {
                    btnNotifications.clearColorFilter()
                }
            }
        }

        btnRetryHomeProfileSync.setOnClickListener {
            val uid = currentHomeUser?.uid?.trim().orEmpty()
            if (uid.isNotEmpty()) {
                setHomeProfileSyncError(null)
                startLiveCloudUserListener(uid, forceRestart = true)
            }
        }

        // Berührung pausiert Drehanimation sofort; Tippen öffnet großes Profilbild & BitMe Popup
        ivProfilePicContainer.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    isHomeTouchingAvatar = true
                    stopAvatarFlipLoop()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isHomeTouchingAvatar = false
                    scheduleAvatarFlipLoop()
                }
            }
            false
        }
        ivProfilePicContainer.setOnClickListener {
            showHomeProfileDisplayDialog()
        }

        nestedScroll?.setOnScrollChangeListener(NestedScrollView.OnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
            if (scrollY != oldScrollY) {
                isHomeScrolling = true
                stopAvatarFlipLoop()
                scrollPauseJob?.cancel()
                scrollPauseJob = viewLifecycleOwner.lifecycleScope.launch {
                    delay(1200L)
                    isHomeScrolling = false
                    scheduleAvatarFlipLoop()
                }
            }
        })

        observeCurrentUser()

        lifecycleScope.launch {
            val user = db.userDao().getCurrentUser()
            if (user != null) {
                if (user.isAdmin || user.isMember) {
                    btnCheckIn.visibility = View.VISIBLE
                    btnCheckIn.setOnClickListener {
                        QrCheckInBottomSheet().show(parentFragmentManager, "qr_checkin")
                    }
                }

                if (user.isMember) {
                    val createdAt = user.account_since_date.let { if (it > 0L) it else System.currentTimeMillis() }
                    val sdf = SimpleDateFormat("dd. MMMM yy", Locale.GERMAN)
                    tvMemberSince.text = "Mitglied seit:\n${sdf.format(Date(createdAt))}"
                    tvMemberSince.visibility = View.VISIBLE
                    btnSteckbrief.visibility = View.VISIBLE
                } else {
                    if (user.isGuest) {
                        tvMemberSince.text = "Mitglied seit:\nnie"
                        tvMemberSince.visibility = View.VISIBLE
                    } else {
                        tvMemberSince.visibility = View.GONE
                    }
                    btnSteckbrief.visibility = View.GONE
                }

                if (user.isGuest) {
                    btnCheckIn.visibility = View.VISIBLE
                    btnCheckIn.setOnClickListener {
                        Toast.makeText(requireContext(), "Check-In exklusiv für Mitglieder.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        view.post {
            if (isAdded) {
                fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireContext())
                requestLocationAndStart()
                observeStudios()
            }
        }

        btnSteckbrief.setOnClickListener {
            showSteckbriefDialog()
        }

        view.findViewById<Button>(R.id.btnStudios).setOnClickListener {
            val mapIntent = Intent(requireContext(), CommunityMapActivity::class.java).apply {
                putExtra(CommunityMapActivity.EXTRA_MAP_MODE, CommunityMapActivity.MODE_STUDIOS)
            }
            startActivity(mapIntent)
        }

        parentFragmentManager.setFragmentResultListener("profile_updated", viewLifecycleOwner) { _, _ ->
            loadProfileImage()
            activeProfilePopupRefresh?.invoke()
        }

        return view
    }


    private fun startDashboardRotator(view: View) {
        val card = view.findViewById<View>(R.id.cardTip) ?: return
        val tvTitle = view.findViewById<TextView>(R.id.tvDashboardTitle) ?: return
        val tvText = view.findViewById<TextView>(R.id.tvTipText) ?: return

        scheduleCloudRotatorRebuild()

        dashboardGestureDetector = android.view.GestureDetector(requireContext(), object : android.view.GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: android.view.MotionEvent): Boolean = true
            override fun onFling(e1: android.view.MotionEvent?, e2: android.view.MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                if (e1 == null) return false
                val deltaX = e2.x - e1.x
                val totalItems = dashboardItems.size
                if (totalItems == 0) return false

                if (Math.abs(deltaX) > 100 && Math.abs(velocityX) > 100) {
                    if (deltaX > 0) {
                        currentDashboardIndex = if (currentDashboardIndex > 0) currentDashboardIndex - 1 else totalItems - 1
                    } else {
                        currentDashboardIndex = (currentDashboardIndex + 1) % totalItems
                    }
                    restartRotator(view)
                    return true
                }
                return false
            }
            override fun onSingleTapUp(e: android.view.MotionEvent): Boolean {
                val width = card.width
                val x = e.x
                val totalItems = dashboardItems.size
                if (totalItems == 0) return true

                if (x < width * 0.25f) {
                    currentDashboardIndex = if (currentDashboardIndex > 0) currentDashboardIndex - 1 else totalItems - 1
                    restartRotator(view)
                } else if (x > width * 0.75f) {
                    currentDashboardIndex = (currentDashboardIndex + 1) % totalItems
                    restartRotator(view)
                } else {
                    card.performClick()
                }
                return true
            }
        })

        card.setOnTouchListener { _, event ->
            dashboardGestureDetector?.onTouchEvent(event) ?: false
            true
        }

        card.setOnClickListener {
            try {
                val item = dashboardItems.getOrNull(currentDashboardIndex) ?: return@setOnClickListener
                val intent = Intent(requireContext(), NewsDetailActivity::class.java).apply {
                    putExtra("title", item.title)
                    putExtra("content", item.content)
                    putExtra("imageUrl", item.imageUrl)
                }
                startActivity(intent)
            } catch (_: Exception) {
            }
        }

        restartRotator(view)
    }

    private fun restartRotator(view: View) {
        rotatorJob?.cancel()
        rotatorJob = lifecycleScope.launch {
            val card = view.findViewById<View>(R.id.cardTip) ?: return@launch
            val tvTitle = view.findViewById<TextView>(R.id.tvDashboardTitle) ?: return@launch
            val tvText = view.findViewById<TextView>(R.id.tvTipText) ?: return@launch
            val progressValue = view.findViewById<View>(R.id.progressValue) ?: return@launch

            while (true) {
                if (!isAdded) return@launch

                val totalItems = dashboardItems.size
                if (totalItems == 0) {
                    delay(1000)
                    continue
                }

                if (currentDashboardIndex >= totalItems) currentDashboardIndex = 0
                card.visibility = View.VISIBLE
                updateDashboardUI(tvTitle, tvText, card)

                val totalSteps = 100
                val duration = rotatorDurationMs.coerceIn(3000L, 60000L)
                val stepDelay = (duration / totalSteps).coerceAtLeast(25L)

                for (i in 0..totalSteps) {
                    if (!isAdded) return@launch
                    val cardProgress = view.findViewById<View>(R.id.cardProgress)
                    val maxWidth = cardProgress?.width ?: 0
                    if (maxWidth > 0) {
                        val params = progressValue.layoutParams
                        params.width = (maxWidth * i) / totalSteps
                        progressValue.layoutParams = params
                    }
                    delay(stepDelay)
                }

                val nextTotalItems = dashboardItems.size
                if (nextTotalItems > 0) {
                    currentDashboardIndex = (currentDashboardIndex + 1) % nextTotalItems
                }
            }
        }
    }

    private fun updateDashboardUI(tvTitle: TextView, tvText: TextView, card: View) {
        if (dashboardItems.isEmpty()) return
        if (currentDashboardIndex >= dashboardItems.size) currentDashboardIndex = 0
        val item = dashboardItems[currentDashboardIndex]
        val config = CloudContentSyncManager.dashboardConfig.value
        val model = config.bannerWidgetDesignModel.ifBlank { "fitness_dark" }
        val accentHex = item.accentColor.ifBlank { config.bannerWidgetAccentColor.ifBlank { "#CC0000" } }
        val accentInt = try { Color.parseColor(accentHex) } catch (_: Exception) { Color.parseColor("#CC0000") }

        tvTitle.text = item.title
        tvText.text = item.content.substringBefore("\n\n")

        val vAccentBar = view?.findViewById<View>(R.id.vWidgetAccentBar)
        val tvBadge = view?.findViewById<TextView>(R.id.tvWidgetBadge)
        val llKpiBox = view?.findViewById<View>(R.id.llWidgetKpiBox)
        val tvKpi = view?.findViewById<TextView>(R.id.tvWidgetKpi)
        val tvKpiSub = view?.findViewById<TextView>(R.id.tvWidgetKpiSub)
        val tvFooter = view?.findViewById<TextView>(R.id.tvDashboardFooter)
        val llFooterBar = view?.findViewById<View>(R.id.llDashboardFooterBar)

        if (tvBadge != null) {
            if (item.badge.isNotBlank()) {
                tvBadge.text = item.badge
                tvBadge.visibility = View.VISIBLE
            } else {
                tvBadge.visibility = View.GONE
            }
        }

        val showKpi = item.kpi.isNotBlank() && (model == "split_kpi" || model == "glass_hero" || model == "fitness_dark")
        if (llKpiBox != null && tvKpi != null && tvKpiSub != null) {
            if (showKpi) {
                tvKpi.text = item.kpi
                tvKpiSub.text = item.kpiSub
                llKpiBox.visibility = View.VISIBLE
            } else {
                llKpiBox.visibility = View.GONE
            }
        }

        if (tvFooter != null) {
            tvFooter.text = "${item.title} (${currentDashboardIndex + 1}/${dashboardItems.size})"
        }

        vAccentBar?.visibility = if (model == "split_kpi") View.VISIBLE else View.GONE
        vAccentBar?.setBackgroundColor(accentInt)

        val isLeftAligned = (model == "split_kpi")
        tvTitle.gravity = if (isLeftAligned) Gravity.START or Gravity.CENTER_VERTICAL else Gravity.CENTER
        tvText.gravity = if (isLeftAligned) Gravity.START or Gravity.CENTER_VERTICAL else Gravity.CENTER

        if (card is com.google.android.material.card.MaterialCardView) {
            val density = resources.displayMetrics.density
            when (model) {
                "glass_hero" -> {
                    card.strokeWidth = (1.5f * density).toInt().coerceAtLeast(1)
                    card.strokeColor = Color.parseColor("#44FFFFFF")
                    card.cardElevation = 6f * density
                }
                "split_kpi" -> {
                    card.strokeWidth = (1.5f * density).toInt().coerceAtLeast(1)
                    card.strokeColor = Color.parseColor("#30FFFFFF")
                    card.cardElevation = 4f * density
                }
                "minimal_clean" -> {
                    card.strokeWidth = (1f * density).toInt().coerceAtLeast(1)
                    card.strokeColor = Color.parseColor("#40888888")
                    card.cardElevation = 1f * density
                }
                else -> {
                    card.strokeWidth = (3f * density).toInt().coerceAtLeast(2)
                    card.strokeColor = accentInt
                    card.cardElevation = 4f * density
                }
            }
        }
        llFooterBar?.setBackgroundColor(
            if (model == "minimal_clean") Color.parseColor("#66000000") else Color.parseColor("#99000000")
        )

        val ivBanner = view?.findViewById<ImageView>(R.id.ivDashboardBanner)
        val vOverlay = view?.findViewById<View>(R.id.vDashboardOverlay)

        if (!item.imageUrl.isNullOrBlank()) {
            ivBanner?.let { NewsBannerManager.setBanner(item.title, item.imageUrl, it) }
            ivBanner?.visibility = View.VISIBLE
            vOverlay?.visibility = View.VISIBLE
        } else if (item.title.contains("Entdecke", ignoreCase = true) && item.studioName != null) {
            val cityName = item.studioName.lowercase().replace(" ", "").replace("-", "")
            val bannerRes = resources.getIdentifier("studio_thema_$cityName", "drawable", requireContext().packageName)
            if (bannerRes != 0) {
                ivBanner?.setImageResource(bannerRes)
                ivBanner?.visibility = View.VISIBLE
                vOverlay?.visibility = View.VISIBLE
            } else {
                ivBanner?.visibility = View.GONE
                vOverlay?.visibility = View.GONE
            }
        } else {
            ivBanner?.visibility = View.GONE
            vOverlay?.visibility = View.GONE
        }

        val theme = DashboardThemes.getThemeForTitle(item.title, item.content)
        val effectiveBgColor = when {
            model == "glass_hero" -> "#1E2230"
            model == "split_kpi" -> "#161822"
            model == "minimal_clean" -> "#1B1B20"
            item.bgColor.isNotBlank() && !item.bgColor.equals("#1A1A1A", ignoreCase = true) -> item.bgColor
            else -> theme.bgColor
        }

        try {
            if (card is androidx.cardview.widget.CardView) {
                card.setCardBackgroundColor(Color.parseColor(effectiveBgColor))
            } else {
                card.setBackgroundColor(Color.parseColor(effectiveBgColor))
            }
            tvTitle.setTextColor(Color.WHITE)
            tvText.setTextColor(Color.parseColor("#F3F4F6"))
        } catch (_: Exception) {
            if (card is androidx.cardview.widget.CardView) card.setCardBackgroundColor(Color.parseColor("#1A1A22"))
        }
    }

    private fun formatHomeBerlinTime(millis: Long): String {
        val safe = if (millis > 0L) millis else System.currentTimeMillis()
        val tz = TimeZone.getTimeZone("Europe/Berlin")
        val sdf = SimpleDateFormat("dd.MM.yyyy, HH:mm", Locale.GERMANY).apply { timeZone = tz }
        val tzShort = if (tz.inDaylightTime(Date(safe))) "MESZ" else "MEZ"
        return "${sdf.format(Date(safe))} Uhr ($tzShort)"
    }

    private fun setHomeProfileSyncError(message: String?) {
        if (!isAdded) return
        if (message.isNullOrBlank()) {
            llHomeProfileSyncErr.visibility = View.GONE
            tvHomeProfileSyncErr.text = ""
        } else {
            tvHomeProfileSyncErr.text = message
            llHomeProfileSyncErr.visibility = View.VISIBLE
        }
    }

    private fun isReducedMotionEnabled(): Boolean {
        return try {
            val scale = Settings.Global.getFloat(
                requireContext().contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
            scale <= 0f
        } catch (_: Exception) {
            false
        }
    }

    private fun appendCacheBust(url: String, ts: Long): String {
        val clean = url.trim()
        if (clean.isEmpty() || ts <= 0L) return clean
        if (!clean.startsWith("http://", true) && !clean.startsWith("https://", true)) return clean
        if (clean.contains("v=")) return clean
        return clean + (if (clean.contains("?")) "&v=" else "?v=") + ts
    }

    private fun effectivePhotoUrl(): String {
        val raw = cloudPhotoUrl.ifBlank { currentHomeUser?.profileImageUri.orEmpty() }.trim()
        if (raw.isEmpty() || raw == "default" || raw == "default_group") return ""
        return appendCacheBust(raw, cloudPhotoUpdatedAt)
    }

    private fun effectiveBitMeUrl(): String {
        if (currentHomeUser?.isGuest == true) return ""
        val raw = cloudBitMeUrl.trim()
        if (raw.isEmpty()) return ""
        return appendCacheBust(raw, cloudBitMeUpdatedAt)
    }

    private fun effectiveDisplayMode(hasBitMe: Boolean): String {
        return when (cloudDisplayMode) {
            "photo", "bitme", "flip" -> cloudDisplayMode
            else -> if (hasBitMe) "flip" else "photo"
        }
    }

    private fun loadCachedHomeAvatarState(uid: String) {
        if (uid.isBlank() || !isAdded) return
        val prefs = requireContext().getSharedPreferences("home_avatar_cache_$uid", Context.MODE_PRIVATE)
        cloudPhotoUrl = prefs.getString("photoUrl", "").orEmpty()
        cloudPhotoUpdatedAt = prefs.getLong("photoUpdatedAt", 0L)
        cloudBitMeUrl = prefs.getString("bitMeUrl", "").orEmpty()
        cloudBitMeUpdatedAt = prefs.getLong("bitMeUpdatedAt", 0L)
        cloudDisplayMode = prefs.getString("displayMode", "").orEmpty()
        cloudDisplayModeUpdatedAt = prefs.getLong("displayModeUpdatedAt", 0L)
    }

    private fun saveCachedHomeAvatarState(uid: String) {
        if (uid.isBlank() || !isAdded) return
        requireContext().getSharedPreferences("home_avatar_cache_$uid", Context.MODE_PRIVATE)
            .edit()
            .putString("photoUrl", cloudPhotoUrl)
            .putLong("photoUpdatedAt", cloudPhotoUpdatedAt)
            .putString("bitMeUrl", cloudBitMeUrl)
            .putLong("bitMeUpdatedAt", cloudBitMeUpdatedAt)
            .putString("displayMode", cloudDisplayMode)
            .putLong("displayModeUpdatedAt", cloudDisplayModeUpdatedAt)
            .apply()
    }

    private fun startLiveCloudUserListener(uid: String, forceRestart: Boolean = false) {
        if (uid.isBlank()) return
        if (!forceRestart && observedCloudUid == uid && homeUserListenerReg != null) return
        homeUserListenerReg?.remove()
        observedCloudUid = uid
        loadCachedHomeAvatarState(uid)
        renderHomeAvatarStage()

        homeUserListenerReg = Firebase.firestore.collection("users").document(uid)
            .addSnapshotListener { snap, err ->
                if (!isAdded) return@addSnapshotListener
                if (err != null) {
                    setHomeProfileSyncError("Profil & BitMe konnten nicht aus der Cloud synchronisiert werden.")
                    return@addSnapshotListener
                }
                setHomeProfileSyncError(null)
                if (snap == null || !snap.exists()) return@addSnapshotListener

                val pic = snap.getString("profilePicUrl").orEmpty().trim()
                val picTs = snap.getLong("photoUpdatedAt") ?: snap.getLong("updatedAt") ?: 0L
                val bmUrl = snap.getString("bitMeImageUrl").orEmpty().trim()
                val bmTs = snap.getLong("bitMeUpdatedAt") ?: 0L
                val modeRaw = snap.getString("profileDisplayMode").orEmpty().trim()
                val mode = if (modeRaw == "photo" || modeRaw == "bitme" || modeRaw == "flip") modeRaw else ""
                val modeTs = snap.getLong("profileDisplayModeUpdatedAt") ?: 0L

                val changed = pic != cloudPhotoUrl ||
                    picTs != cloudPhotoUpdatedAt ||
                    bmUrl != cloudBitMeUrl ||
                    bmTs != cloudBitMeUpdatedAt ||
                    mode != cloudDisplayMode ||
                    modeTs != cloudDisplayModeUpdatedAt

                cloudPhotoUrl = pic
                cloudPhotoUpdatedAt = picTs
                cloudBitMeUrl = bmUrl
                cloudBitMeUpdatedAt = bmTs
                cloudDisplayMode = mode
                cloudDisplayModeUpdatedAt = modeTs
                bitMeLoadFailed = false
                saveCachedHomeAvatarState(uid)

                if (changed) {
                    renderHomeAvatarStage()
                    activeProfilePopupRefresh?.invoke()
                }
            }
    }

    private fun stopAvatarFlipLoop() {
        flipJob?.cancel()
        flipJob = null
    }

    private fun isHomescreenVisibleForFlip(): Boolean {
        return isAdded && isResumed && !isHidden && !isHomePopupOpen && !isHomeTouchingAvatar && !isHomeScrolling
    }

    private fun setFaceImmediately(showBitMe: Boolean) {
        isCurrentlyShowingBitMe = showBitMe
        ivProfilePicContainer.rotationY = 0f
        ivProfilePic.alpha = 1f
        ivProfileBitMe.alpha = 1f
        if (showBitMe) {
            ivProfilePic.visibility = View.GONE
            ivProfileBitMe.visibility = View.VISIBLE
        } else {
            ivProfileBitMe.visibility = View.GONE
            ivProfilePic.visibility = View.VISIBLE
        }
    }

    private fun animateCoinFlipToBitMe(showBitMe: Boolean) {
        if (!isAdded || isCurrentlyShowingBitMe == showBitMe) return
        if (isReducedMotionEnabled()) {
            // Systemeinstellung "Animationen reduzieren" respektieren: ruhiger Ueberblend-Wechsel ohne 3D-Drehung
            val incoming = if (showBitMe) ivProfileBitMe else ivProfilePic
            val outgoing = if (showBitMe) ivProfilePic else ivProfileBitMe
            incoming.alpha = 0f
            incoming.visibility = View.VISIBLE
            incoming.animate().alpha(1f).setDuration(300L).start()
            outgoing.animate().alpha(0f).setDuration(300L).withEndAction {
                outgoing.visibility = View.GONE
                outgoing.alpha = 1f
                isCurrentlyShowingBitMe = showBitMe
            }.start()
            return
        }

        // Ruhige 3D-Muenzen-Drehung nach links um die senkrechte Y-Achse
        ivProfilePicContainer.cameraDistance = 8000f * resources.displayMetrics.density
        val firstHalf = ObjectAnimator.ofFloat(ivProfilePicContainer, "rotationY", 0f, -90f).apply {
            duration = 360L
            interpolator = AccelerateInterpolator()
        }
        val secondHalf = ObjectAnimator.ofFloat(ivProfilePicContainer, "rotationY", 90f, 0f).apply {
            duration = 360L
            interpolator = DecelerateInterpolator()
        }
        firstHalf.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (!isAdded) return
                isCurrentlyShowingBitMe = showBitMe
                ivProfilePic.visibility = if (showBitMe) View.GONE else View.VISIBLE
                ivProfileBitMe.visibility = if (showBitMe) View.VISIBLE else View.GONE
                secondHalf.start()
            }
        })
        firstHalf.start()
    }

    private fun scheduleAvatarFlipLoop() {
        stopAvatarFlipLoop()
        if (!isAdded) return
        val canShowBitMe = effectiveBitMeUrl().isNotBlank() && !bitMeLoadFailed
        val mode = effectiveDisplayMode(canShowBitMe)

        if (!canShowBitMe || mode == "photo") {
            setFaceImmediately(false)
            return
        }
        if (mode == "bitme") {
            setFaceImmediately(true)
            return
        }
        if (!isHomescreenVisibleForFlip()) return

        flipJob = viewLifecycleOwner.lifecycleScope.launch {
            while (isAdded) {
                val waitMs = if (!hasShownFirstFlip) 2600L else 15000L
                delay(waitMs)
                if (!isHomescreenVisibleForFlip()) return@launch
                if (effectiveBitMeUrl().isBlank() || bitMeLoadFailed || effectiveDisplayMode(true) != "flip") {
                    setFaceImmediately(false)
                    return@launch
                }
                hasShownFirstFlip = true
                animateCoinFlipToBitMe(true)
                delay(3600L)
                if (!isAdded) return@launch
                animateCoinFlipToBitMe(false)
            }
        }
    }

    private fun renderHomeAvatarStage() {
        if (!isAdded) return
        val photoUrl = effectivePhotoUrl()
        val bitMeUrl = effectiveBitMeUrl()

        if (photoUrl.isEmpty()) {
            setDefaultIcon()
        } else {
            ivProfilePic.imageTintList = null
            ivProfilePic.colorFilter = null
            ivProfilePic.setPadding(0, 0, 0, 0)
            Glide.with(this@HomeFragment)
                .load(photoUrl)
                .placeholder(R.drawable.ic_person)
                .error(R.drawable.ic_person)
                .circleCrop()
                .into(ivProfilePic)
        }

        if (bitMeUrl.isNotEmpty()) {
            Glide.with(this@HomeFragment)
                .load(bitMeUrl)
                .fitCenter()
                .listener(object : RequestListener<Drawable> {
                    override fun onLoadFailed(
                        e: GlideException?,
                        model: Any?,
                        target: Target<Drawable>,
                        isFirstResource: Boolean
                    ): Boolean {
                        bitMeLoadFailed = true
                        stopAvatarFlipLoop()
                        setFaceImmediately(false)
                        activeProfilePopupRefresh?.invoke()
                        return true
                    }

                    override fun onResourceReady(
                        resource: Drawable,
                        model: Any,
                        target: Target<Drawable>?,
                        dataSource: DataSource,
                        isFirstResource: Boolean
                    ): Boolean {
                        bitMeLoadFailed = false
                        return false
                    }
                })
                .into(ivProfileBitMe)
        } else {
            ivProfileBitMe.setImageDrawable(null)
            bitMeLoadFailed = false
        }

        val canShowBitMe = bitMeUrl.isNotEmpty() && !bitMeLoadFailed
        val mode = effectiveDisplayMode(canShowBitMe)
        setFaceImmediately(canShowBitMe && mode == "bitme")
        scheduleAvatarFlipLoop()
    }

    private fun showHomeProfileDisplayDialog() {
        val ctx = context ?: return
        isHomePopupOpen = true
        stopAvatarFlipLoop()

        MenuFactory.createStandardMenu(ctx, R.layout.dialog_home_profile_display) { sheetView, dialog ->
            val btnClose = sheetView.findViewById<ImageButton>(R.id.btnCloseHomeProfileSheet)
            val ivPhoto = sheetView.findViewById<ImageView>(R.id.ivPopupHomePhoto)
            val ivBitMe = sheetView.findViewById<ImageView>(R.id.ivPopupHomeBitMe)
            val tvPhotoSub = sheetView.findViewById<TextView>(R.id.tvPopupPhotoSub)
            val tvBitMeSub = sheetView.findViewById<TextView>(R.id.tvPopupBitMeSub)
            val tvName = sheetView.findViewById<TextView>(R.id.tvPopupDisplayName)
            val tvFallback = sheetView.findViewById<TextView>(R.id.tvPopupFallbackNotice)
            val optPhoto = sheetView.findViewById<View>(R.id.optHomeModePhoto)
            val optBitMe = sheetView.findViewById<View>(R.id.optHomeModeBitMe)
            val optFlip = sheetView.findViewById<View>(R.id.optHomeModeFlip)
            val rbPhoto = sheetView.findViewById<RadioButton>(R.id.rbHomeModePhoto)
            val rbBitMe = sheetView.findViewById<RadioButton>(R.id.rbHomeModeBitMe)
            val rbFlip = sheetView.findViewById<RadioButton>(R.id.rbHomeModeFlip)
            val tvSaveStatus = sheetView.findViewById<TextView>(R.id.tvPopupSaveStatus)
            val btnRetrySave = sheetView.findViewById<Button>(R.id.btnPopupRetrySave)
            val btnEditBitMe = sheetView.findViewById<Button>(R.id.btnPopupEditBitMe)
            val btnEditPhoto = sheetView.findViewById<Button>(R.id.btnPopupEditPhoto)

            var lastFailedMode: String? = null
            var isSaving = false

            fun refreshPopupUi() {
                if (!isAdded) return
                val user = currentHomeUser
                val isGuest = user?.isGuest == true
                val photoUrl = effectivePhotoUrl()
                val bitMeUrl = effectiveBitMeUrl()
                val hasBitMe = bitMeUrl.isNotEmpty() && !bitMeLoadFailed
                val mode = effectiveDisplayMode(hasBitMe)

                tvName.text = user?.view_username?.ifBlank { "Sportler" } ?: "Sportler"

                if (photoUrl.isEmpty()) {
                    ivPhoto.setImageResource(R.drawable.ic_person)
                    val pad = (22 * resources.displayMetrics.density).toInt()
                    ivPhoto.setPadding(pad, pad, pad, pad)
                    tvPhotoSub.text = "Noch kein eigenes Foto hinterlegt"
                } else {
                    ivPhoto.setPadding(0, 0, 0, 0)
                    Glide.with(this@HomeFragment).load(photoUrl).placeholder(R.drawable.ic_person).circleCrop().into(ivPhoto)
                    tvPhotoSub.text = "Aus der Cloud geladen"
                }

                if (hasBitMe) {
                    ivBitMe.setPadding(4, 4, 4, 4)
                    Glide.with(this@HomeFragment).load(bitMeUrl).fitCenter().into(ivBitMe)
                    tvBitMeSub.text = if (cloudBitMeUpdatedAt > 0L) {
                        "Stand: ${formatHomeBerlinTime(cloudBitMeUpdatedAt)}"
                    } else {
                        "Aus der Cloud geladen"
                    }
                } else {
                    ivBitMe.setImageResource(R.drawable.ic_person)
                    val pad = (22 * resources.displayMetrics.density).toInt()
                    ivBitMe.setPadding(pad, pad, pad, pad)
                    tvBitMeSub.text = if (bitMeLoadFailed) "BitMe aktuell nicht ladbar" else "Noch kein BitMe erstellt"
                }

                if (isGuest) {
                    tvFallback.text = "Im Gast-Modus sind BitMe und Cloud-Speicherung deaktiviert. Melde dich an, um Foto und BitMe geräteübergreifend zu nutzen."
                    tvFallback.visibility = View.VISIBLE
                } else if (!hasBitMe && (mode == "bitme" || mode == "flip")) {
                    tvFallback.text = if (bitMeLoadFailed) {
                        "Dein BitMe konnte gerade nicht geladen werden – auf dem Homescreen wird deshalb ehrlich dein Foto gezeigt."
                    } else {
                        val modeLabel = if (mode == "bitme") "Mein BitMe" else "Abwechselnd"
                        "Du hast „$modeLabel“ gewählt, aber aktuell ist kein BitMe gespeichert. Auf dem Homescreen wird deshalb ehrlich dein Foto gezeigt, bis du einen BitMe erstellst."
                    }
                    tvFallback.visibility = View.VISIBLE
                } else {
                    tvFallback.visibility = View.GONE
                }

                rbPhoto.isChecked = (mode == "photo")
                rbBitMe.isChecked = (mode == "bitme")
                rbFlip.isChecked = (mode == "flip")

                optPhoto.isEnabled = !isGuest && !isSaving
                optBitMe.isEnabled = !isGuest && !isSaving
                optFlip.isEnabled = !isGuest && !isSaving
                btnEditBitMe.text = if (hasBitMe) "BitMe bearbeiten" else "BitMe erstellen"
                btnEditBitMe.isEnabled = !isGuest
                btnEditPhoto.isEnabled = !isGuest

                if (!isSaving && lastFailedMode == null) {
                    btnRetrySave.visibility = View.GONE
                    tvSaveStatus.text = when {
                        isGuest -> "Gast-Modus · keine Cloud-Speicherung"
                        cloudDisplayModeUpdatedAt > 0L -> "Gespeichert · Quelle: Cloud (users) · Stand: ${formatHomeBerlinTime(cloudDisplayModeUpdatedAt)}"
                        else -> "Voreinstellung aktiv (${if (mode == "flip") "Abwechselnd" else "Mein Foto"}) · Quelle: Cloud (users)"
                    }
                }
            }

            fun saveDisplayModeToCloud(targetMode: String) {
                val uid = currentHomeUser?.uid?.trim().orEmpty()
                if (uid.isEmpty() || currentHomeUser?.isGuest == true || isSaving) return
                isSaving = true
                lastFailedMode = null
                btnRetrySave.visibility = View.GONE
                tvSaveStatus.text = "Speichere Auswahl in der Cloud…"
                refreshPopupUi()

                val nowMs = System.currentTimeMillis()
                val payload = mapOf(
                    "profileDisplayMode" to targetMode,
                    "profileDisplayModeUpdatedAt" to nowMs,
                    "useBitMeAvatar" to (targetMode == "bitme"),
                    "updatedAt" to nowMs
                )
                Firebase.firestore.collection("users").document(uid)
                    .set(payload, SetOptions.merge())
                    .addOnSuccessListener {
                        if (!isAdded) return@addOnSuccessListener
                        isSaving = false
                        lastFailedMode = null
                        cloudDisplayMode = targetMode
                        cloudDisplayModeUpdatedAt = nowMs
                        saveCachedHomeAvatarState(uid)
                        renderHomeAvatarStage()
                        refreshPopupUi()
                    }
                    .addOnFailureListener {
                        if (!isAdded) return@addOnFailureListener
                        isSaving = false
                        lastFailedMode = targetMode
                        tvSaveStatus.text = "Auswahl nicht gespeichert: Cloud-Verbindung fehlgeschlagen."
                        btnRetrySave.visibility = View.VISIBLE
                        refreshPopupUi()
                    }
            }

            optPhoto.setOnClickListener { saveDisplayModeToCloud("photo") }
            optBitMe.setOnClickListener { saveDisplayModeToCloud("bitme") }
            optFlip.setOnClickListener { saveDisplayModeToCloud("flip") }
            btnRetrySave.setOnClickListener {
                val m = lastFailedMode ?: return@setOnClickListener
                saveDisplayModeToCloud(m)
            }
            btnEditBitMe.setOnClickListener {
                if (currentHomeUser?.isGuest == true) {
                    Toast.makeText(ctx, "BitMe ist für Gäste nicht verfügbar.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                startActivity(Intent(ctx, BitMeEditorActivity::class.java))
            }
            btnEditPhoto.setOnClickListener {
                if (currentHomeUser?.isGuest == true) {
                    Toast.makeText(ctx, "Für Gäste nicht verfügbar.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                pickHomePhotoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            btnClose.setOnClickListener { dialog.dismiss() }

            activeProfilePopupRefresh = { activity?.runOnUiThread { if (dialog.isShowing) refreshPopupUi() } }
            dialog.setOnDismissListener {
                activeProfilePopupRefresh = null
                isHomePopupOpen = false
                scheduleAvatarFlipLoop()
            }
            refreshPopupUi()
        }.show()
    }

    private fun observeCurrentUser() {
        lifecycleScope.launch {
            db.userDao().getCurrentUserFlow().collectLatest { user ->
                user?.let {
                    currentHomeUser = it
                    // Begrüßung + Verifiziert-Haken (ohne graues Status-Etikett auf dem Homescreen; Daten bleiben in Cloud unverändert!)
                    tvGreeting.text = "${getGreetingTimeText()}, ${it.view_username}"
                    UserUIHelper.applyFitnessKindIdentity(it, tvGreeting, ivVerified, null)

                    // Live Cloud-Sync für Foto, BitMe & profileDisplayMode starten
                    if (!it.isGuest && it.uid.isNotBlank()) {
                        startLiveCloudUserListener(it.uid)
                    } else {
                        homeUserListenerReg?.remove()
                        homeUserListenerReg = null
                        observedCloudUid = ""
                        cloudPhotoUrl = it.profileImageUri.orEmpty()
                        cloudBitMeUrl = ""
                        cloudDisplayMode = "photo"
                        renderHomeAvatarStage()
                    }

                    // Update Buttons Visibility
                    val btnSteckbrief = view?.findViewById<Button>(R.id.btnSteckbrief)
                    val tvMemberSince = view?.findViewById<TextView>(R.id.tvMemberSince)

                    if (it.isAdmin || it.isMember) {
                        btnCheckIn.visibility = View.VISIBLE
                        btnCheckIn.setOnClickListener {
                            QrCheckInBottomSheet().show(parentFragmentManager, "qr_checkin")
                        }
                    }

                    if (it.isMember) {
                        val createdAt = it.account_since_date.let { if (it > 0L) it else System.currentTimeMillis() }
                        val sdf = SimpleDateFormat("dd. MMMM yy", Locale.GERMAN)
                        tvMemberSince?.text = "Mitglied seit:\n${sdf.format(Date(createdAt))}"
                        tvMemberSince?.visibility = View.VISIBLE
                        btnSteckbrief?.visibility = View.VISIBLE
                    } else {
                        if (it.isGuest) {
                            tvMemberSince?.text = "Mitglied seit:\nnie"
                            tvMemberSince?.visibility = View.VISIBLE
                        } else {
                            tvMemberSince?.visibility = View.GONE
                        }
                        btnSteckbrief?.visibility = View.GONE
                    }

                    if (it.isGuest) {
                        btnCheckIn.visibility = View.VISIBLE
                        btnCheckIn.setOnClickListener {
                            Toast.makeText(requireContext(), "Check-In exklusiv für Mitglieder.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }

    private fun updateGreeting() {
        val sharedPref = requireActivity().getSharedPreferences("user_data", Context.MODE_PRIVATE)
        val fastName = sharedPref.getString("display_name", "Sportler")
        tvGreeting.text = "${getGreetingTimeText()}, $fastName"

        lifecycleScope.launch {
            val user = db.userDao().getCurrentUser()
            if (user != null) {
                tvGreeting.text = "${getGreetingTimeText()}, ${user.view_username}"
                sharedPref.edit().putString("display_name", user.view_username).apply()
            }
        }
    }

    private fun getGreetingTimeText(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 6..11 -> "Guten Morgen"
            in 12..16 -> "Guten Mittag"
            in 17..21 -> "Guten Abend"
            else -> "Gute Nacht"
        }
    }

    private fun loadProfileImage() {
        lifecycleScope.launch {
            val user = db.userDao().getCurrentUser()
            if (user != null) {
                currentHomeUser = user
                if (cloudPhotoUrl.isBlank()) {
                    cloudPhotoUrl = user.profileImageUri.orEmpty()
                }
            }
            renderHomeAvatarStage()
        }
    }

    private fun setDefaultIcon() {
        ivProfilePic.setImageResource(R.drawable.ic_person)
        ivProfilePic.imageTintList = android.content.res.ColorStateList.valueOf(
            ThemeHelper.getColorFromAttr(requireContext(), R.attr.text_secondary)
        )
        ivProfilePic.colorFilter = null
        val density = resources.displayMetrics.density
        val padding = (8 * density).toInt()
        ivProfilePic.setPadding(padding, padding, padding, padding)
    }

    private fun showSteckbriefDialog() {
        val context = context ?: return
        MenuFactory.createStandardMenu(context, R.layout.bottom_steckbrief_menu) { view, dialog ->
            val tvSteckbrief = view.findViewById<TextView>(R.id.tvSteckbriefContent)
            val containerTikTok = view.findViewById<View>(R.id.containerTikTokSteckbrief)
            val tvTikTokHandle = view.findViewById<TextView>(R.id.tvTikTokHandle)
            val containerX = view.findViewById<View>(R.id.containerXSteckbrief)
            val tvXHandle = view.findViewById<TextView>(R.id.tvXHandle)
            val containerInstagram = view.findViewById<View>(R.id.containerInstagramSteckbrief)
            val tvInstagramHandle = view.findViewById<TextView>(R.id.tvInstagramHandle)
            val tvNoSocial = view.findViewById<TextView>(R.id.tvNoSocialMedia)
            val llStudiosList = view.findViewById<LinearLayout>(R.id.llStudiosList)

            val sharedPref = requireActivity().getSharedPreferences("user_data", Context.MODE_PRIVATE)
            val steckbriefText = sharedPref.getString("steckbrief", "")
            if (!steckbriefText.isNullOrEmpty()) tvSteckbrief.text = steckbriefText

            lifecycleScope.launch {
                val studios = db.studioDao().getAllStudios()
                llStudiosList.removeAllViews()
                if (studios.isEmpty()) {
                    val tvEmpty = TextView(context)
                    tvEmpty.text = "Noch keine Studios gespeichert"
                    tvEmpty.setTextColor(Color.GRAY)
                    tvEmpty.setPadding(0, 8, 0, 16)
                    llStudiosList.addView(tvEmpty)
                } else {
                    for (studio in studios) {
                        val tv = TextView(context)
                        tv.text = studio.name
                        tv.setTextColor(Color.WHITE)
                        tv.setBackgroundResource(R.drawable.bg_status_input)
                        val params = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                        params.setMargins(0, 0, 0, 8)
                        tv.layoutParams = params
                        tv.setPadding(32, 32, 32, 32)
                        tv.setOnLongClickListener {
                            lifecycleScope.launch {
                                db.studioDao().deleteStudio(studio.id)
                                dialog.dismiss()
                                showSteckbriefDialog()
                            }
                            true
                        }
                        llStudiosList.addView(tv)
                    }
                }
            }

            lifecycleScope.launch {
                val user = db.userDao().getCurrentUser()
                if (user != null) {
                    if (user.tiktok.isNotEmpty()) {
                        containerTikTok.visibility = View.VISIBLE
                        tvTikTokHandle.text = "@${user.tiktok}"
                        containerTikTok.setOnClickListener { showRedirectDialog("TikTok", "https://www.tiktok.com/@${user.tiktok}") }
                    }
                    if (user.xPlatform.isNotEmpty()) {
                        containerX.visibility = View.VISIBLE
                        tvXHandle.text = "@${user.xPlatform}"
                        containerX.setOnClickListener { showRedirectDialog("X", "https://twitter.com/${user.xPlatform}") }
                    }
                    if (user.instagram.isNotEmpty()) {
                        containerInstagram.visibility = View.VISIBLE
                        tvInstagramHandle.text = "@${user.instagram}"
                        containerInstagram.setOnClickListener { showRedirectDialog("Instagram", "https://www.instagram.com/${user.instagram}") }
                    }
                    tvNoSocial.isVisible = user.tiktok.isEmpty() && user.xPlatform.isEmpty() && user.instagram.isEmpty()
                }
            }
            view.findViewById<ImageButton>(R.id.btnCloseSteckbriefSheet).setOnClickListener { dialog.dismiss() }
        }.show()
    }

    private fun showRedirectDialog(platform: String, url: String) {
        AlertDialog.Builder(requireContext())
            .setMessage("Du bist dabei FitnessKind zu verlassen. Du wirst weitergeleitet zu $platform. Möchtest du fortfahren?")
            .setPositiveButton("Fortfahren") { _, _ ->
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: Exception) {}
            }
            .setNegativeButton("Abbrechen", null).show()
    }

    private fun showNotificationsBottomSheet() {
        MenuFactory.createStandardMenu(requireContext(), R.layout.bottom_sheet_notifications) { view, dialog ->
            val tvNoNotifications = view.findViewById<TextView>(R.id.tvNoNotifications)
            val rvNotifications = view.findViewById<RecyclerView>(R.id.rvNotifications)

            val adapter = NotificationAdapter { notification, isProtected ->
                CloudNotificationManager.updateProtection(requireContext(), notification, isProtected)
            }
            rvNotifications.layoutManager = LinearLayoutManager(requireContext())
            rvNotifications.adapter = adapter

            lifecycleScope.launch {
                val currentUser = db.userDao().getCurrentUser() ?: return@launch
                val myUid = currentUser.uid
                CloudNotificationManager.markAllAsRead(requireContext(), myUid)

                // Bereinigung alter Nachrichten (älter als 24 Stunden, falls nicht geschützt)
                val threshold = System.currentTimeMillis() - (24 * 60 * 60 * 1000)
                db.notificationDao().deleteOldNotifications(threshold, myUid)

                db.notificationDao().getAllNotifications(myUid).collectLatest { notifications ->
                    if (notifications.isEmpty()) {
                        tvNoNotifications.visibility = View.VISIBLE
                        rvNotifications.visibility = View.GONE
                    } else {
                        tvNoNotifications.visibility = View.GONE
                        rvNotifications.visibility = View.VISIBLE
                        adapter.submitList(notifications)
                    }
                }
            }

            view.findViewById<ImageButton>(R.id.btnCloseNotifications).setOnClickListener {
                dialog.dismiss()
            }
        }.show()
    }

    override fun onResume() {
        super.onResume()
        scheduleAvatarFlipLoop()
    }

    override fun onPause() {
        super.onPause()
        stopAvatarFlipLoop()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (hidden) stopAvatarFlipLoop() else scheduleAvatarFlipLoop()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        rotatorJob?.cancel()
        stopAvatarFlipLoop()
        scrollPauseJob?.cancel()
        scrollPauseJob = null
        homeUserListenerReg?.remove()
        homeUserListenerReg = null
        observedCloudUid = ""
        activeProfilePopupRefresh = null
    }
}
