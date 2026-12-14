package com.example.fitnesskindv6

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.bumptech.glide.Glide
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

class HomeFragment : Fragment() {

    private lateinit var ivProfilePic: ImageView
    private lateinit var tvGreeting: TextView
    private lateinit var ivVerified: ImageView
    private lateinit var tvUserLabel: TextView
    private lateinit var btnCheckIn: View
    private val db by lazy { AppDatabase.getDatabase(requireContext()) }

    private var activeCheckIn: CheckInEntity? = null

    // Dashboard Rotator
    private var currentDashboardIndex = 0
    private var dashboardItems = mutableListOf(
        DashboardItem("🔥 Tipp des Tages", "0.5L Wasser vor jeder Mahlzeit!\n\nTrinke mindestens 30 Minuten vor dem Essen ein großes Glas Wasser.", "#2D1E05"),
        DashboardItem("🏋️ Diese Woche", "Lade Daten...\n\nBleib dran, um deine Ziele zu erreichen.", "#1A1A1A"),
        DashboardItem("🏢 Studio Auslastung", "Lade Daten...\n\nWir ermitteln das passende Studio für dich.", "#1A1A1A"),
        DashboardItem("🏋️ Letztes Training", "Lade Daten...\n\nKeine Information verfügbar.", "#1A1A1A"),
        DashboardItem("🔍 Studio Entdecken", "Lade Daten...", "#1A1A1A")
    )
    
    private var studioWeatherItems = mutableListOf<StudioEntity>()
    private var lastLocation: android.location.Location? = null
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var rotatorJob: kotlinx.coroutines.Job? = null
    private var rotatorDurationMs: Long = 5000L
    private var dashboardGestureDetector: android.view.GestureDetector? = null

    data class DashboardItem(
        val title: String,
        val content: String,
        val bgColor: String,
        val studioName: String? = null,
        val imageUrl: String? = null
    )

    private fun observeStudios() {
        viewLifecycleOwner.lifecycleScope.launch {
            db.studioDao().getAllStudiosFlow().collect { allStudios ->
                updateDashboardWithStudios(allStudios)
                updateDiscoveryDashboard()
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
                updateDashboardWithNews(allNews)
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            CloudContentSyncManager.dashboardConfig.collectLatest { config ->
                applyCloudDashboardConfig(config)
            }
        }
    }

    private fun applyCloudDashboardConfig(config: GlobalDashboardConfig) {
        val rootView = view
        if (rootView != null && isAdded) {
            // Optionaler Home Hero-Banner (inkl. animierter GIFs / fkblob://)
            val cardHero = rootView.findViewById<View>(R.id.cardHomeHeroBanner)
            val ivHero = rootView.findViewById<ImageView>(R.id.ivHomeHeroBanner)
            if (cardHero != null && ivHero != null) {
                if (config.homeHeroBannerActive && (config.homeHeroBannerUrl.isNotBlank() || !CloudMediaLoader.isNetworkConnected(requireContext()))) {
                    cardHero.visibility = View.VISIBLE
                    CloudMediaLoader.loadBanner(
                        imageView = ivHero,
                        rawUrl = config.homeHeroBannerUrl,
                        fallbackDrawableRes = R.drawable.logo_fitness_kind,
                        centerCrop = true
                    )
                } else {
                    cardHero.visibility = View.GONE
                }
            }
        }

        if (!config.isLoadedFromCloud) return

        val tipTitle = config.tipOfTheDayTitle.ifBlank { "🔥 Tipp des Tages" }
        val tipContent = config.tipOfTheDayContent.ifBlank {
            "0.5L Wasser vor jeder Mahlzeit!\n\nTrinke mindestens 30 Minuten vor dem Essen ein großes Glas Wasser."
        }
        val tipBg = config.tipOfTheDayBgColor.ifBlank { "#2D1E05" }
        dashboardItems[0] = DashboardItem(tipTitle, tipContent, tipBg)

        val newDurationMs = config.rotatorIntervalSec.coerceIn(3L, 60L) * 1000L
        val intervalChanged = rotatorDurationMs != newDurationMs
        rotatorDurationMs = newDurationMs

        if (rootView == null || !isAdded) return

        if (currentDashboardIndex == 0) {
            val tvTitle = rootView.findViewById<TextView>(R.id.tvDashboardTitle)
            val tvText = rootView.findViewById<TextView>(R.id.tvTipText)
            val cardTip = rootView.findViewById<View>(R.id.cardTip)
            if (tvTitle != null && tvText != null && cardTip != null) {
                updateDashboardUI(tvTitle, tvText, cardTip)
            }
        }
        if (intervalChanged) {
            restartRotator(rootView)
        }
    }

    private fun updateDashboardWithNews(allNews: List<NewsEntity>) {
        val now = System.currentTimeMillis()
        val activeNews = allNews.filter {
            it.cloudId.isNotBlank() && it.isActive && (it.startTime == 0L || it.startTime <= now) && (it.endTime == 0L || it.endTime >= now)
        }
        
        // Remove old news items (keep only the 5 default ones)
        val defaultCount = 5
        while (dashboardItems.size > defaultCount) {
            dashboardItems.removeAt(defaultCount)
        }
        
        activeNews.forEach { news ->
            dashboardItems.add(
                DashboardItem(
                    title = news.title,
                    content = news.content,
                    bgColor = news.bgColor.ifBlank { "#1A1A1A" },
                    imageUrl = news.imageUrl
                )
            )
        }
        
        // Trigger rotator update if active
        val rootView = view ?: return
        if (isAdded) {
            val totalItems = dashboardItems.size + studioWeatherItems.size
            if (currentDashboardIndex >= totalItems) currentDashboardIndex = 0
            if (currentDashboardIndex < dashboardItems.size) {
                val tvTitle = rootView.findViewById<TextView>(R.id.tvDashboardTitle)
                val tvText = rootView.findViewById<TextView>(R.id.tvTipText)
                val cardTip = rootView.findViewById<View>(R.id.cardTip)
                if (tvTitle != null && tvText != null && cardTip != null) {
                    updateDashboardUI(tvTitle, tvText, cardTip)
                }
            }
        }
    }

    private fun updateDashboardWithStudios(allStudios: List<StudioEntity>) {
        lifecycleScope.launch {
            val favorite = db.studioDao().getFavoriteStudio()
            
            val hasPermission = ContextCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

            studioWeatherItems.clear()
            
            if (allStudios.isNotEmpty()) {
                val selectedStudio = when {
                    favorite != null -> favorite
                    hasPermission && lastLocation != null -> findClosestStudio(allStudios, lastLocation!!)
                    else -> allStudios.firstOrNull()
                }
                
                // Nur hinzufügen, wenn wir entweder Favorit haben oder Berechtigung da ist
                if (favorite != null || hasPermission) {
                    selectedStudio?.let { studioWeatherItems.add(it) }
                }
            }
            
            // UI Update triggern
            val view = view ?: return@launch
            if (isAdded) {
                updateOccupancyDashboard()
                val totalItems = dashboardItems.size + studioWeatherItems.size
                if (currentDashboardIndex >= totalItems) currentDashboardIndex = 0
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
                lifecycleScope.launch {
                    val allStudios = db.studioDao().getAllStudios()
                    updateDashboardWithStudios(allStudios)
                }
            }
        }
        view?.let { startDashboardRotator(it) }
    }

    private fun updateDiscoveryDashboard() {
        lifecycleScope.launch {
            val allStudios = db.studioDao().getAllStudios()
            val favorite = db.studioDao().getFavoriteStudio()

            if (favorite != null && allStudios.size > 1) {
                val otherStudios = allStudios.filter { it.id != favorite.id }
                val targetStudio = otherStudios.random()

                val results = FloatArray(1)
                android.location.Location.distanceBetween(
                    favorite.latitude, favorite.longitude,
                    targetStudio.latitude, targetStudio.longitude,
                    results
                )
                val distanceKm = String.format(Locale.GERMAN, "%.1f", results[0] / 1000f)

                // Random stats for flavor
                val checkIns = (150..400).random()
                val peakTime = listOf("17:00", "18:30", "19:00", "08:00").random()

                val content = "Ey dein ${favorite.name} ist ja ganz cool es verfügt über soviel das einfach nur Kingtastisch ist. " +
                        "Aber check doch mal ${targetStudio.name}, es liegt $distanceKm km von deinem Favorit entfernt.\n\n" +
                        "Hier sind die Top Fakten zu ${targetStudio.name}:\n" +
                        "Adresse: ${targetStudio.address}\n" +
                        "Check-Ins letzte Woche: $checkIns\n" +
                        "Meister Besuch (durchschnitt) um: $peakTime Uhr"

                dashboardItems[4] = DashboardItem(
                    "🔍 Entdecke mal dieses Studio",
                    content,
                    "#1A1A1A",
                    targetStudio.name
                )
            } else {
                dashboardItems[4] = DashboardItem(
                    "🔍 Studio Entdecken",
                    "Speichere mehr Studios, um neue Orte in deiner Nähe zu entdecken!",
                    "#1A1A1A"
                )
            }
        }
    }

    private fun updateOccupancyDashboard() {
        lifecycleScope.launch {
            var selectedStudio = db.studioDao().getFavoriteStudio()
            val allStudios = db.studioDao().getAllStudios()

            if (allStudios.isEmpty()) {
                dashboardItems[2] = DashboardItem("🏢 Studio Auslastung", "Keine Studios gespeichert.\n\nFüge unter 'Studios' deine Lieblingsgyms hinzu.", "#1A1A1A")
                return@launch
            }

            val hasPermission = ContextCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

            if (selectedStudio == null) {
                if (hasPermission && lastLocation != null) {
                    selectedStudio = findClosestStudio(allStudios, lastLocation!!)
                } else {
                    selectedStudio = allStudios.firstOrNull()
                }
            }

            selectedStudio?.let { studio ->
                val status = studio.occupancy.ifBlank { "gut besucht" }
                val hoursLine = if (studio.openingHours.isNotBlank()) "\nÖffnungszeiten: ${studio.openingHours}" else ""
                
                dashboardItems[2] = DashboardItem(
                    "🏢 Studio Auslastung",
                    "${studio.name}: $status\n\nLive-Daten aus der Cloud.$hoursLine",
                    "#1A1A1A",
                    studioName = studio.name,
                    imageUrl = studio.bannerImageUrl.ifBlank { null }
                )
            }
            
            val view = view ?: return@launch
            if (currentDashboardIndex == 2) {
                val tvTitle = view.findViewById<TextView>(R.id.tvDashboardTitle)
                val tvText = view.findViewById<TextView>(R.id.tvTipText)
                val cardTip = view.findViewById<View>(R.id.cardTip)
                if (tvTitle != null && tvText != null && cardTip != null) {
                    updateDashboardUI(tvTitle, tvText, cardTip)
                }
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.fragment_home, container, false)

        ivProfilePic = view.findViewById(R.id.ivProfilePicHome)
        tvGreeting = view.findViewById(R.id.tvGreeting)
        ivVerified = view.findViewById(R.id.ivVerifiedHome)
        tvUserLabel = view.findViewById(R.id.tvUserLabelHome)
        btnCheckIn = view.findViewById(R.id.btnCheckIn)
        val btnSteckbrief = view.findViewById<Button>(R.id.btnSteckbrief)
        val tvMemberSince = view.findViewById<TextView>(R.id.tvMemberSince)
        val btnNotifications = view.findViewById<View>(R.id.btnNotifications)
        val btnBitMe = view.findViewById<View>(R.id.btnBitMe)

        btnNotifications.setOnClickListener {
            showNotificationsBottomSheet()
        }

        btnBitMe.setOnClickListener {
            startActivity(Intent(requireContext(), BitMe3DActivity::class.java))
        }

        // Suche / Freunde direkt öffnen durch Klick auf das Profilbild
        ivProfilePic.setOnClickListener {
            if (activity is AppCompatActivity) {
                FriendSearchHelper.showFriendSearch(activity as AppCompatActivity, onlyAccepted = false)
            }
        }

        // observeCurrentUser handles these
        // loadProfileImage()
        // updateGreeting()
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
                    btnBitMe.alpha = 0.5f
                    btnBitMe.setOnClickListener {
                        Toast.makeText(requireContext(), "BitMe ist für Gäste nicht verfügbar.", Toast.LENGTH_SHORT).show()
                    }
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
            startActivity(Intent(requireContext(), StudiosActivity::class.java))
        }

        parentFragmentManager.setFragmentResultListener("profile_updated", viewLifecycleOwner) { _, _ ->
            loadProfileImage()
        }

        return view
    }


    private fun startDashboardRotator(view: View) {
        val card = view.findViewById<View>(R.id.cardTip) ?: return
        val tvTitle = view.findViewById<TextView>(R.id.tvDashboardTitle) ?: return
        val tvText = view.findViewById<TextView>(R.id.tvTipText) ?: return

        fun refreshData() {
            lifecycleScope.launch {
                val cal = Calendar.getInstance()
                cal.firstDayOfWeek = Calendar.MONDAY
                cal.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                cal.set(Calendar.SECOND, 0)
                val startOfWeek = cal.timeInMillis
                
                val checkInCount = db.checkInDao().getCheckInCountForWeek(startOfWeek)
                
                // Kalender-Planung für diese Woche
                val df = SimpleDateFormat("yyyy-MM-dd", Locale.GERMAN)
                val weekPlans = mutableListOf<String>()
                val tempCal = Calendar.getInstance()
                tempCal.firstDayOfWeek = Calendar.MONDAY
                tempCal.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
                for (i in 0 until 7) {
                    val dateStr = df.format(tempCal.time)
                    val plan = db.calendarDao().getPlanForDate(dateStr)
                    if (plan != null) {
                        val dayNameShort = SimpleDateFormat("E", Locale.GERMAN).format(tempCal.time)
                        weekPlans.add("$dayNameShort: ${plan.planName}")
                    }
                    tempCal.add(Calendar.DAY_OF_YEAR, 1)
                }

                val weekContent = if (weekPlans.isEmpty()) {
                    "Kein Training für diese Woche geplant.\n\nDu warst $checkInCount Mal im Gym."
                } else {
                    "Diese Woche geplant:\n${weekPlans.joinToString("\n")}\n\nGym-Besuche: $checkInCount"
                }

                dashboardItems[1] = DashboardItem("🏋️ Diese Woche", weekContent, "#1A1A1A")

                // Letztes Training (Workout History)
                val lastWorkout = db.calendarDao().getPlanForDate(df.format(Date(System.currentTimeMillis() - 86400000))) // Simple check for yesterday
                if (lastWorkout != null) {
                    dashboardItems[3] = DashboardItem("🏋️ Letztes Training", "Gestern: ${lastWorkout.planName}\n\nSaubere Arbeit! Achte heute auf deine Ernährung.", "#1A1A1A")
                } else {
                    dashboardItems[3] = DashboardItem("🏋️ Letztes Training", "Kein Training gestern.\n\nBereite dich auf deine nächste Session vor!", "#1A1A1A")
                }

                if (currentDashboardIndex == 1 || currentDashboardIndex == 3) {
                    updateDashboardUI(tvTitle, tvText, card)
                }
            }
        }

        refreshData()
        updateOccupancyDashboard()

        dashboardGestureDetector = android.view.GestureDetector(requireContext(), object : android.view.GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: android.view.MotionEvent): Boolean = true
            override fun onFling(e1: android.view.MotionEvent?, e2: android.view.MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                if (e1 == null) return false
                val deltaX = e2.x - e1.x
                val totalItems = dashboardItems.size + studioWeatherItems.size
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
                val totalItems = dashboardItems.size + studioWeatherItems.size
                
                if (x < width * 0.25f) { // Linkes Viertel
                    currentDashboardIndex = if (currentDashboardIndex > 0) currentDashboardIndex - 1 else totalItems - 1
                    restartRotator(view)
                } else if (x > width * 0.75f) { // Rechtes Viertel
                    currentDashboardIndex = (currentDashboardIndex + 1) % totalItems
                    restartRotator(view)
                } else { // Mitte
                    if (currentDashboardIndex < dashboardItems.size) {
                        card.performClick()
                    }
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
                val item = dashboardItems[currentDashboardIndex]
                val intent = Intent(requireContext(), NewsDetailActivity::class.java).apply {
                    putExtra("title", item.title)
                    putExtra("content", item.content)
                    putExtra("imageUrl", item.imageUrl)
                }
                startActivity(intent)
            } catch (e: Exception) {}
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
            val llDashboardContainer = view.findViewById<LinearLayout>(R.id.llDashboardContainer)

            while (true) {
                if (!isAdded) return@launch
                
                val totalItems = dashboardItems.size + studioWeatherItems.size
                if (totalItems == 0) {
                    delay(1000)
                    continue
                }
                
                // Index korrigieren falls sich die Liste verkleinert hat
                if (currentDashboardIndex >= totalItems) currentDashboardIndex = 0

                val isWeatherItem = currentDashboardIndex >= dashboardItems.size
                
                if (isWeatherItem) {
                    val studioIndex = currentDashboardIndex - dashboardItems.size
                    val studio = studioWeatherItems.getOrNull(studioIndex)
                    
                    if (studio != null) {
                        card.visibility = View.GONE
                        val weatherTag = "weather_${studio.id}"
                        
                        // Alle Wetter-Views managen
                        var weatherViewFound = false
                        for (i in 0 until llDashboardContainer.childCount) {
                            val child = llDashboardContainer.getChildAt(i)
                            val tag = child.tag?.toString() ?: ""
                            if (tag.startsWith("weather_")) {
                                if (tag == weatherTag) {
                                    child.visibility = View.VISIBLE
                                    weatherViewFound = true
                                    // Touch Listener für Gestensteuerung auf Wetter-View
                                    child.setOnTouchListener { _, event ->
                                        dashboardGestureDetector?.onTouchEvent(event) ?: false
                                        true
                                    }
                                } else {
                                    child.visibility = View.GONE
                                }
                            }
                        }

                        if (!weatherViewFound) {
                            val newWeatherView = StudioWeatherManager(requireContext()).createWeatherView(llDashboardContainer, studio, lifecycleScope)
                            newWeatherView.tag = weatherTag
                            newWeatherView.setOnTouchListener { _, event ->
                                dashboardGestureDetector?.onTouchEvent(event) ?: false
                                true
                            }
                            llDashboardContainer.addView(newWeatherView, 0)
                        }
                    }
                } else {
                    card.visibility = View.VISIBLE
                    // Alle Wetter-Views verstecken
                    for (i in 0 until llDashboardContainer.childCount) {
                        val child = llDashboardContainer.getChildAt(i)
                        if (child.tag?.toString()?.startsWith("weather_") == true) {
                            child.visibility = View.GONE
                        }
                    }
                    updateDashboardUI(tvTitle, tvText, card)
                }

                val totalSteps = 100
                val duration = if (isWeatherItem) maxOf(rotatorDurationMs, 8000L) else rotatorDurationMs
                val stepDelay = (duration / totalSteps).coerceAtLeast(25L)
                
                // Progress Bar Animation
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
                
                val nextTotalItems = dashboardItems.size + studioWeatherItems.size
                if (nextTotalItems > 0) {
                    currentDashboardIndex = (currentDashboardIndex + 1) % nextTotalItems
                }
            }
        }
    }

    private fun updateDashboardUI(tvTitle: TextView, tvText: TextView, card: View) {
        val item = dashboardItems[currentDashboardIndex]
        tvTitle.text = item.title
        tvText.text = item.content.substringBefore("\n\n")
        
        val ivBanner = view?.findViewById<ImageView>(R.id.ivDashboardBanner)
        val vOverlay = view?.findViewById<View>(R.id.vDashboardOverlay)

        if (item.imageUrl != null) {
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
        val effectiveBgColor = if (item.bgColor.isNotBlank() && !item.bgColor.equals("#1A1A1A", ignoreCase = true)) {
            item.bgColor
        } else {
            theme.bgColor
        }
        
        try {
            if (card is androidx.cardview.widget.CardView) {
                card.setCardBackgroundColor(Color.parseColor(effectiveBgColor))
            } else {
                card.setBackgroundColor(Color.parseColor(effectiveBgColor))
            }
            tvTitle.setTextColor(Color.parseColor(theme.textColor))
            tvText.setTextColor(Color.parseColor(theme.textColor))
        } catch (e: Exception) {
            if (card is androidx.cardview.widget.CardView) card.setCardBackgroundColor(Color.parseColor("#1A1A1A"))
        }
    }

    private fun observeCurrentUser() {
        lifecycleScope.launch {
            db.userDao().getCurrentUserFlow().collectLatest { user ->
                user?.let {
                    // Update Greeting
                    tvGreeting.text = "${getGreetingTimeText()}, ${it.view_username}"
                    
                    // Update Identity (Verified status & Label)
                    UserUIHelper.applyFitnessKindIdentity(it, tvGreeting, ivVerified, tvUserLabel)

                    // Special Label for non-members / non-guests (Interessenten)
                    if (!it.isMember && !it.isGuest && !it.isAdmin) {
                        tvUserLabel.text = "INTERESSENT"
                        tvUserLabel.visibility = View.VISIBLE
                        tvUserLabel.setBackgroundResource(R.drawable.bg_user_label) // Reusing existing background if available
                        tvUserLabel.setTextColor(Color.WHITE)
                    }

                    // Update Profile Image
                    val url = it.profileImageUri
                    val isDefault = url == "default" || url == "default_group" || url.isNullOrEmpty()
                    if (isDefault) {
                        setDefaultIcon()
                    } else {
                        ivProfilePic.imageTintList = null
                        ivProfilePic.colorFilter = null
                        ivProfilePic.setPadding(0, 0, 0, 0)
                        Glide.with(this@HomeFragment)
                            .load(url)
                            .placeholder(R.drawable.ic_person)
                            .circleCrop()
                            .into(ivProfilePic)
                    }

                    // Update Buttons Visibility
                    val btnSteckbrief = view?.findViewById<Button>(R.id.btnSteckbrief)
                    val tvMemberSince = view?.findViewById<TextView>(R.id.tvMemberSince)
                    val btnBitMe = view?.findViewById<View>(R.id.btnBitMe)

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
                        btnBitMe?.alpha = 0.5f
                        btnBitMe?.setOnClickListener {
                            Toast.makeText(requireContext(), "BitMe ist für Gäste nicht verfügbar.", Toast.LENGTH_SHORT).show()
                        }
                        btnCheckIn.visibility = View.VISIBLE
                        btnCheckIn.setOnClickListener {
                            Toast.makeText(requireContext(), "Check-In exklusiv für Mitglieder.", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        btnBitMe?.alpha = 1.0f
                        btnBitMe?.setOnClickListener {
                            startActivity(Intent(requireContext(), BitMe3DActivity::class.java))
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
            val url = user?.profileImageUri
            val isDefault = url == "default" || url == "default_group" || url.isNullOrEmpty()

            if (isDefault) {
                setDefaultIcon()
            } else {
                ivProfilePic.imageTintList = null
                ivProfilePic.colorFilter = null
                ivProfilePic.setPadding(0, 0, 0, 0)
                Glide.with(this@HomeFragment)
                    .load(url)
                    .placeholder(R.drawable.ic_person)
                    .circleCrop()
                    .into(ivProfilePic)
            }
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
                lifecycleScope.launch {
                    db.notificationDao().updateProtection(notification.id, isProtected)
                }
            }
            rvNotifications.layoutManager = LinearLayoutManager(requireContext())
            rvNotifications.adapter = adapter

            lifecycleScope.launch {
                val currentUser = db.userDao().getCurrentUser() ?: return@launch
                val myUid = currentUser.uid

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

    override fun onDestroyView() {
        super.onDestroyView()
        rotatorJob?.cancel()
    }
}
