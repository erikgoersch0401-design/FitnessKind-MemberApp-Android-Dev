package com.example.fitnesskindv6

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.firebase.Firebase
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * FitnessKind Unified Community Map & Home Studios Map v4.0 (Android Native).
 * - Nutzt CommunityMapCanvasView (echte dunkle Kartenkacheln + OSM-Fallback, nie beige, 0 neue .so-Libs).
 * - Einheitliche Map-Logik fuer Community Map (MODE_COMMUNITY) und Home -> Studios (MODE_STUDIOS).
 * - Eigener BitMe & Freunde-BitMes in einheitlicher Groesse, Live-Updates aus BitMeEditorActivity.
 * - Intelligente Freunde-Cluster mit echter Anzahl, Quelle & Zeitpunkt.
 * - Echte Live-Wetter-Ebene via Open-Meteo (keine Fake-Werte) mit sanfter Animation, abschaltbar.
 * - Anonymisierte Heatmap (server- & clientseitig >= 3 Personen) mit Legende, Quelle & Zeitpunkt.
 * - Stufenloser Zoom Strasse -> Stadt -> Land -> drehbarer 3D-Globus mit Tag/Nacht-Seite.
 * - Ehrliches Opt-in "Entdeckt Prozent" in owner-only Subcollection users/{uid}/private_map/settings.
 * - Datenschutz: Standard "Niemand", Genauigkeit "Ungefaehr" (empfohlen), Geist-Modus sofort,
 *   klare deutsche Erklaerung vor erster Standort-Freigabe.
 * - C.Map-Menue enthaelt ausschliesslich C.Map-Einstellungen (kein allgemeines App-Menue).
 */
class CommunityMapActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_MAP_MODE = "extra_map_mode"
        const val MODE_COMMUNITY = "community"
        const val MODE_STUDIOS = "studios"
        private const val PREFS_MAP = "fk_cmap_v4_prefs"
        private const val MIN_HEATMAP_GROUP = 3
        private const val DACH_REF_CELLS = 12500.0
        private const val WORLD_REF_CELLS = 12750000.0
    }

    data class GymLocation(
        val name: String,
        val shortName: String,
        val address: String,
        val lat: Double,
        val lng: Double,
        val phone: String = "",
        val openingHours: String = "Mo-So: 06:00 - 23:00",
        val occupancy: String = "gut besucht",
        val googleMapsUrl: String = "",
        val reviewUrl: String = "",
        val bannerImageUrl: String = "",
        val updatedAt: Long = System.currentTimeMillis()
    )

    data class StudioStripEntry(
        val key: String,
        val entityId: Int,
        val displayName: String,
        val shortName: String,
        val address: String,
        val lat: Double,
        val lng: Double,
        val isFavorite: Boolean,
        val isSavedInRoom: Boolean,
        val occupancy: String,
        val openingHours: String,
        val phone: String,
        val googleMapsUrl: String,
        val reviewUrl: String,
        val bannerImageUrl: String,
        val updatedAt: Long
    )

    private data class WeatherSnap(
        val ok: Boolean,
        val tempC: Int = 0,
        val condition: String = "",
        val anim: String = "none",
        val source: String = "Open-Meteo",
        val updatedAt: Long = 0L,
        val label: String = ""
    )

    // UI
    private lateinit var mapCanvas: CommunityMapCanvasView
    private lateinit var tvMapStatusMeta: TextView
    private lateinit var tvMapWeatherPill: TextView
    private lateinit var llStudioFilterChips: LinearLayout
    private lateinit var llMapErrorBanner: View
    private lateinit var tvMapListenerError: TextView
    private lateinit var btnMapRetry: TextView
    private lateinit var llMapPermBanner: View
    private lateinit var tvMapPermTitle: TextView
    private lateinit var tvMapPermDetail: TextView
    private lateinit var btnMapPermAction: TextView
    private lateinit var btnMapPermLater: TextView
    private lateinit var tvHeatmapLegend: TextView
    private lateinit var tvDiscoverPill: TextView
    private lateinit var btnBuilding: ImageButton
    private lateinit var btnGlobeToggle: TextView
    private lateinit var btnLayersToggle: ImageButton
    private lateinit var btnGhostMode: ImageButton
    private lateinit var btnCheckInMap: ImageButton
    private lateinit var rvFriendAvatars: RecyclerView
    private lateinit var friendAvatarAdapter: FriendAvatarAdapter
    private lateinit var llSelectedStudiosStripWrap: View
    private lateinit var tvStudiosStripHeader: TextView
    private lateinit var btnManageStudiosStrip: TextView
    private lateinit var rvSelectedStudiosStrip: RecyclerView
    private lateinit var llStudiosTaskbarContent: View
    private lateinit var tvMapCheckInStatus: TextView
    private lateinit var tvMapTaskbarSub: TextView

    // Dienste
    private val dbLocal by lazy { AppDatabase.getDatabase(this) }
    private val dbFirestore = Firebase.firestore
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private val mapPrefs by lazy { getSharedPreferences(PREFS_MAP, MODE_PRIVATE) }
    private val berlinTz: TimeZone = TimeZone.getTimeZone("Europe/Berlin")
    private val mainHandler = Handler(Looper.getMainLooper())
    private val weatherHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    // Modus & Einstellungen (Standard: Niemand, Ungefaehr, Geist-Modus an, Entdeckt aus)
    private var isStudiosMode = false
    private var shareMode: String = "none" // "none" | "friends" | "community"
    private var precision: String = "approx" // "approx" | "exact"
    private var ghostMode: Boolean = true
    private var layerWeather: Boolean = true
    private var layerHeatmap: Boolean = false
    private var layerStudios: Boolean = true
    private var layerFriends: Boolean = true
    private var discoverEnabled: Boolean = false
    private var mapNotifications: Boolean = false
    private var consentAcceptedAt: Long = 0L
    private var settingsUpdatedAt: Long = 0L
    private val discoveredCells = linkedSetOf<String>()

    // Live-Daten
    private var myUid: String = ""
    private var myProfile: UserProfile? = null
    private var ownLat: Double? = null
    private var ownLng: Double? = null
    private var ownLocUpdatedAt: Long = 0L

    private var savedStudios: List<StudioEntity> = emptyList()
    private var cloudCatalogStudios: List<GymLocation> = emptyList()
    private var displayedSelectedStudios: List<StudioStripEntry> = emptyList()
    private var studioFilterKey: String = "all"
    private var focusedStudioKey: String = ""
    private var activeCheckIn: CheckInEntity? = null
    private lateinit var studioStripAdapter: SelectedStudioStripAdapter

    private val friendsList = mutableListOf<UserProfile>()
    private val friendSinceByUid = mutableMapOf<String, Long>()
    private val friendUidsSet = mutableSetOf<String>()
    private val remotePresenceByUid = mutableMapOf<String, CommunityMapCanvasView.MapBitMePin>()
    private var liveHeatmapCells: List<CommunityMapCanvasView.HeatmapCell> = emptyList()

    // Status & Fehler (nie still schlucken!)
    private var studiosSyncedAt: Long = System.currentTimeMillis()
    private var presenceSyncedAt: Long = 0L
    private var heatmapSyncedAt: Long = 0L
    private var studiosError: String = ""
    private var presenceError: String = ""
    private var heatmapError: String = ""
    private var tileError: String = ""
    private var apiKeyError: String = ""
    private var permBannerDismissedAt: Long = 0L
    private var initialCameraPlaced = false

    // Wetter (Open-Meteo, gecacht, 0 Fake-Werte)
    private var weatherView = WeatherSnap(ok = false)
    private var weatherStudio = WeatherSnap(ok = false)
    private val weatherCache = mutableMapOf<String, WeatherSnap>()
    private var weatherDebounceRunnable: Runnable? = null

    // Listener
    private var studiosListenerReg: ListenerRegistration? = null
    private var ownUserListenerReg: ListenerRegistration? = null
    private var friendshipsListenerReg: ListenerRegistration? = null
    private var friendsPresenceListenerReg: ListenerRegistration? = null
    private var communityPresenceListenerReg: ListenerRegistration? = null
    private var heatmapListenerReg: ListenerRegistration? = null

    // Berechtigungs-Launcher (inkl. ehrlicher "Nicht mehr fragen"-Erkennung)
    private val requestLocationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        mapPrefs.edit().putBoolean("perm_asked_location", true).apply()
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            fetchOwnLocation(centerCamera = true)
        } else {
            permBannerDismissedAt = 0L
            updatePermissionBanner()
        }
    }

    private val requestOtherPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        updatePermissionBanner()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_community_map)

        isStudiosMode = intent.getStringExtra(EXTRA_MAP_MODE) == MODE_STUDIOS
        myUid = PrefsHelper.getEncryptedPrefs(this).getString("uid", null).orEmpty().trim()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        CloudContentSyncManager.startRealtimeSync(this)

        loadLocalSettings()
        if (isStudiosMode) layerStudios = true

        bindViews()
        setupCanvasAndControls()
        hydratePrivateMapSettingsFromCloud()
        startCloudListeners()
        refreshActiveCheckIn()
        updatePermissionBanner()

        // Standort-Abruf nur wenn bereits erlaubt (keine heimliche Abfrage vor Erklaerung!)
        if (hasLocationPermission()) {
            fetchOwnLocation(centerCamera = false)
        }
        scheduleWeatherFetch(immediate = true)
    }

    private fun bindViews() {
        mapCanvas = findViewById(R.id.communityMapCanvas)
        tvMapStatusMeta = findViewById(R.id.tvMapStatusMeta)
        tvMapWeatherPill = findViewById(R.id.tvMapWeatherPill)
        llStudioFilterChips = findViewById(R.id.llStudioFilterChips)
        llMapErrorBanner = findViewById(R.id.llMapErrorBanner)
        tvMapListenerError = findViewById(R.id.tvMapListenerError)
        btnMapRetry = findViewById(R.id.btnMapRetry)
        llMapPermBanner = findViewById(R.id.llMapPermBanner)
        tvMapPermTitle = findViewById(R.id.tvMapPermTitle)
        tvMapPermDetail = findViewById(R.id.tvMapPermDetail)
        btnMapPermAction = findViewById(R.id.btnMapPermAction)
        btnMapPermLater = findViewById(R.id.btnMapPermLater)
        tvHeatmapLegend = findViewById(R.id.tvHeatmapLegend)
        tvDiscoverPill = findViewById(R.id.tvDiscoverPill)
        btnBuilding = findViewById(R.id.btnBuilding)
        btnGlobeToggle = findViewById(R.id.btnGlobeToggle)
        btnLayersToggle = findViewById(R.id.btnLayersToggle)
        btnGhostMode = findViewById(R.id.btnGhostMode)
        btnCheckInMap = findViewById(R.id.btnCheckInMap)
        rvFriendAvatars = findViewById(R.id.rvFriendAvatars)
        llSelectedStudiosStripWrap = findViewById(R.id.llSelectedStudiosStripWrap)
        tvStudiosStripHeader = findViewById(R.id.tvStudiosStripHeader)
        btnManageStudiosStrip = findViewById(R.id.btnManageStudiosStrip)
        rvSelectedStudiosStrip = findViewById(R.id.rvSelectedStudiosStrip)
        llStudiosTaskbarContent = findViewById(R.id.llStudiosTaskbarContent)
        tvMapCheckInStatus = findViewById(R.id.tvMapCheckInStatus)
        tvMapTaskbarSub = findViewById(R.id.tvMapTaskbarSub)

        if (isStudiosMode) {
            llSelectedStudiosStripWrap.visibility = View.VISIBLE
            rvFriendAvatars.visibility = View.GONE
            llStudiosTaskbarContent.visibility = View.VISIBLE
            // User- und Community-Buttons auf der reinen Studios-Karte ausblenden
            layerFriends = false
            layerHeatmap = false
            btnGhostMode.visibility = View.GONE
            findViewById<View>(R.id.tvGhostModeLabel)?.visibility = View.GONE
            btnCheckInMap.visibility = View.GONE
            findViewById<View>(R.id.tvCheckInMapLabel)?.visibility = View.GONE
            findViewById<View>(R.id.btnOpenBitMe3D)?.visibility = View.GONE
            findViewById<View>(R.id.tvBitMe3DLabel)?.visibility = View.GONE
            tvDiscoverPill.visibility = View.GONE
            tvHeatmapLegend.visibility = View.GONE
            val menuBtn = findViewById<View>(R.id.btnMenu)
            (menuBtn?.parent as? View)?.visibility = View.GONE
        } else {
            llSelectedStudiosStripWrap.visibility = View.GONE
            rvFriendAvatars.visibility = View.VISIBLE
            llStudiosTaskbarContent.visibility = View.GONE
        }
    }

    private fun setupCanvasAndControls() {
        lifecycleScope.launch {
            CloudContentSyncManager.brandProfile.collectLatest {
                pushMapData()
            }
        }
        lifecycleScope.launch {
            CloudContentSyncManager.mapConfig.collectLatest { cfg ->
                mapCanvas.setMapApiKey(cfg.apiKey)
                apiKeyError = when {
                    !cfg.isLoadedFromCloud -> ""
                    cfg.apiKey.isBlank() -> "Kein CARTO-Schlüssel in Cloud (OSM-Fallback aktiv)."
                    else -> ""
                }
                updateErrorBanner()
            }
        }
        mapCanvas.showStudios = layerStudios
        mapCanvas.showFriends = layerFriends
        mapCanvas.showHeatmap = layerHeatmap
        mapCanvas.showWeather = layerWeather

        mapCanvas.onStudioTapped = { pin ->
            focusedStudioKey = pin.key
            mapCanvas.focusedStudioKey = pin.key
            scrollStripToStudioKey(pin.key)
            showStudioDetailDialog(pin)
        }
        mapCanvas.onBitMeTapped = { pin ->
            showBitMeCommunityCardDialog(pin)
        }
        mapCanvas.onClusterTapped = { cluster ->
            showClusterMembersDialog(cluster)
        }
        mapCanvas.onCameraMoved = { lat, lng, zoom, isGlobe ->
            if (!isGlobe && zoom >= 10.0) {
                recordDiscoveredCell(lat, lng)
            }
            updateDiscoverPill()
            updateMetaAndButtons()
            scheduleWeatherFetch(immediate = false)
        }
        mapCanvas.onTileErrorChanged = { err ->
            tileError = err
            updateErrorBanner()
        }
        mapCanvas.onApiKeyErrorChanged = { err ->
            apiKeyError = err
            updateErrorBanner()
        }

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }
        // WICHTIG (Aufgabe 9): Menue in der C.Map ist NUR C.Map-Einstellungen (KEIN App-Menue!)
        findViewById<ImageButton>(R.id.btnMenu).setOnClickListener {
            showMapSettingsDialog()
        }
        findViewById<TextView>(R.id.btnZoomIn).setOnClickListener { mapCanvas.zoomBy(1.15) }
        findViewById<TextView>(R.id.btnZoomOut).setOnClickListener { mapCanvas.zoomBy(-1.15) }

        findViewById<ImageButton>(R.id.btnCenterLocation).setOnClickListener {
            val lat = ownLat
            val lng = ownLng
            if (lat != null && lng != null) {
                mapCanvas.setCamera(lat, lng, 14.5, notify = true)
            } else {
                startLocationFlowWithConsent(targetShare = shareMode)
            }
        }
        btnBuilding.setOnClickListener {
            val fav = displayedSelectedStudios.firstOrNull { it.isFavorite && (it.lat != 0.0 || it.lng != 0.0) }
                ?: displayedSelectedStudios.firstOrNull { it.lat != 0.0 || it.lng != 0.0 }
            if (fav != null) {
                layerStudios = true
                mapCanvas.showStudios = true
                focusedStudioKey = fav.key
                mapCanvas.focusedStudioKey = fav.key
                mapCanvas.setCamera(fav.lat, fav.lng, 14.0, notify = true)
                persistSettings()
            } else {
                layerStudios = !layerStudios
                mapCanvas.showStudios = layerStudios
                persistSettings()
            }
            updateMetaAndButtons()
        }
        btnGlobeToggle.setOnClickListener {
            mapCanvas.toggleGlobe()
            updateMetaAndButtons()
            updateDiscoverPill()
        }
        btnLayersToggle.setOnClickListener {
            showQuickLayersDialog()
        }
        btnGhostMode.setOnClickListener {
            val currentlyGhost = ghostMode || shareMode == "none"
            if (currentlyGhost) {
                if (consentAcceptedAt <= 0L) {
                    showPrivacyConsentDialog("friends") {
                        ghostMode = false
                        shareMode = "friends"
                        persistSettings()
                        if (hasLocationPermission()) fetchOwnLocation(centerCamera = false)
                        else requestLocationPermissionsSafe()
                        syncOwnPresenceToCloud()
                        updateMetaAndButtons()
                        pushMapData()
                    }
                } else {
                    ghostMode = false
                    if (shareMode == "none") shareMode = "friends"
                    persistSettings()
                    if (ownLat == null && hasLocationPermission()) fetchOwnLocation(centerCamera = false)
                    syncOwnPresenceToCloud()
                    Toast.makeText(
                        this,
                        "Geist-Modus aus — sichtbar fuer: ${if (shareMode == "community") "Community" else "Nur Freunde"}",
                        Toast.LENGTH_SHORT
                    ).show()
                    updateMetaAndButtons()
                    pushMapData()
                }
            } else {
                ghostMode = true
                persistSettings()
                syncOwnPresenceToCloud()
                Toast.makeText(this, "Geist-Modus aktiv — BitMe sofort von fremden Maps entfernt.", Toast.LENGTH_SHORT).show()
                updateMetaAndButtons()
                pushMapData()
            }
        }
        btnCheckInMap.setOnClickListener { handleCheckInAction() }
        findViewById<ImageButton>(R.id.btnOpenBitMe3D).setOnClickListener {
            startActivity(Intent(this, BitMeEditorActivity::class.java))
        }
        tvDiscoverPill.setOnClickListener { showDiscoverExplainDialog() }

        btnMapRetry.setOnClickListener {
            studiosError = ""
            presenceError = ""
            heatmapError = ""
            tileError = ""
            apiKeyError = ""
            CloudContentSyncManager.refreshMapConfigFromServer(this) { fresh ->
                runOnUiThread {
                    mapCanvas.setMapApiKey(fresh.apiKey, forceReload = true)
                    apiKeyError = if (fresh.apiKey.isBlank()) "Karten-API-Key fehlt (CARTO Basemaps)." else ""
                    updateErrorBanner()
                }
            }
            mapCanvas.retryTiles()
            startCloudListeners()
            scheduleWeatherFetch(immediate = true)
            updateErrorBanner()
        }

        btnMapPermLater.setOnClickListener {
            permBannerDismissedAt = System.currentTimeMillis()
            llMapPermBanner.visibility = View.GONE
        }

        friendAvatarAdapter = FriendAvatarAdapter(friendsList) { friend ->
            val live = remotePresenceByUid[friend.uid]
            if (live != null) {
                mapCanvas.setCamera(live.lat, live.lng, 15.5, notify = true)
                showBitMeCommunityCardDialog(live)
            } else {
                Toast.makeText(
                    this,
                    "${friend.view_username.ifBlank { "Freund" }} gibt aktuell keinen Standort frei (weiter in Chat & Profil erreichbar).",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        rvFriendAvatars.adapter = friendAvatarAdapter

        rvSelectedStudiosStrip.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        studioStripAdapter = SelectedStudioStripAdapter(
            onCardClick = { entry -> focusStudioFromStrip(entry) },
            onFavClick = { entry -> setFavoriteStudio(entry) }
        )
        rvSelectedStudiosStrip.adapter = studioStripAdapter

        btnManageStudiosStrip.setOnClickListener { showManageStudiosDialog() }
        llStudiosTaskbarContent.setOnClickListener { showManageStudiosDialog() }

        updateDiscoverPill()
        updateMetaAndButtons()
    }

    // =========================================================================
    // EINSTELLUNGEN & OWNER-ONLY PRIVATE_MAP SUBCOLLECTION
    // =========================================================================
    private fun loadLocalSettings() {
        shareMode = mapPrefs.getString("shareMode", "none").orEmpty().let {
            if (it in listOf("none", "friends", "community")) it else "none"
        }
        precision = if (mapPrefs.getString("precision", "approx") == "exact") "exact" else "approx"
        ghostMode = if (shareMode == "none") true else mapPrefs.getBoolean("ghostMode", true)
        layerWeather = mapPrefs.getBoolean("layerWeather", true)
        layerHeatmap = mapPrefs.getBoolean("layerHeatmap", false)
        layerStudios = mapPrefs.getBoolean("layerStudios", true)
        layerFriends = mapPrefs.getBoolean("layerFriends", true)
        discoverEnabled = mapPrefs.getBoolean("discoverEnabled", false)
        mapNotifications = mapPrefs.getBoolean("mapNotifications", false)
        consentAcceptedAt = mapPrefs.getLong("consentAcceptedAt", 0L)
        settingsUpdatedAt = mapPrefs.getLong("updatedAt", 0L)
        discoveredCells.clear()
        if (discoverEnabled) {
            val savedSet = mapPrefs.getStringSet("discoveredCells", emptySet()).orEmpty()
            discoveredCells.addAll(savedSet.take(500))
        }
    }

    private fun persistSettings() {
        settingsUpdatedAt = System.currentTimeMillis()
        mapPrefs.edit()
            .putString("shareMode", shareMode)
            .putString("precision", precision)
            .putBoolean("ghostMode", ghostMode)
            .putBoolean("layerWeather", layerWeather)
            .putBoolean("layerHeatmap", layerHeatmap)
            .putBoolean("layerStudios", layerStudios)
            .putBoolean("layerFriends", layerFriends)
            .putBoolean("discoverEnabled", discoverEnabled)
            .putBoolean("mapNotifications", mapNotifications)
            .putLong("consentAcceptedAt", consentAcceptedAt)
            .putLong("updatedAt", settingsUpdatedAt)
            .putStringSet("discoveredCells", if (discoverEnabled) discoveredCells.toSet() else emptySet())
            .apply()

        if (myUid.isNotBlank()) {
            val payload = hashMapOf<String, Any>(
                "shareMode" to shareMode,
                "precision" to precision,
                "ghostMode" to (if (shareMode == "none") true else ghostMode),
                "layerWeather" to layerWeather,
                "layerHeatmap" to layerHeatmap,
                "layerStudios" to layerStudios,
                "layerFriends" to layerFriends,
                "discoverEnabled" to discoverEnabled,
                "mapNotifications" to mapNotifications,
                "consentAcceptedAt" to consentAcceptedAt,
                "discoveredCells" to (if (discoverEnabled) discoveredCells.take(500) else emptyList()),
                "updatedAt" to settingsUpdatedAt
            )
            // Strikt owner-only Subcollection (Mitarbeiter haben KEINEN Lesezugriff!)
            dbFirestore.collection("users").document(myUid)
                .collection("private_map").document("settings")
                .set(payload)
        }
    }

    private fun hydratePrivateMapSettingsFromCloud() {
        if (myUid.isBlank()) return
        dbFirestore.collection("users").document(myUid)
            .collection("private_map").document("settings")
            .get()
            .addOnSuccessListener { doc ->
                if (!doc.exists()) return@addOnSuccessListener
                val cloudTs = doc.getLong("updatedAt") ?: 0L
                if (cloudTs > settingsUpdatedAt) {
                    val sm = doc.getString("shareMode").orEmpty()
                    shareMode = if (sm in listOf("none", "friends", "community")) sm else "none"
                    precision = if (doc.getString("precision") == "exact") "exact" else "approx"
                    ghostMode = if (shareMode == "none") true else (doc.getBoolean("ghostMode") ?: true)
                    layerWeather = doc.getBoolean("layerWeather") ?: true
                    layerHeatmap = doc.getBoolean("layerHeatmap") ?: false
                    layerStudios = if (isStudiosMode) true else (doc.getBoolean("layerStudios") ?: true)
                    layerFriends = doc.getBoolean("layerFriends") ?: true
                    discoverEnabled = doc.getBoolean("discoverEnabled") ?: false
                    mapNotifications = doc.getBoolean("mapNotifications") ?: false
                    consentAcceptedAt = doc.getLong("consentAcceptedAt") ?: consentAcceptedAt
                    settingsUpdatedAt = cloudTs
                    if (discoverEnabled) {
                        val cells = (doc.get("discoveredCells") as? List<*>)?.mapNotNull { it?.toString() }.orEmpty()
                        discoveredCells.addAll(cells.take(500))
                    }
                    mapCanvas.showWeather = layerWeather
                    mapCanvas.showHeatmap = layerHeatmap
                    mapCanvas.showStudios = layerStudios
                    mapCanvas.showFriends = layerFriends
                    updateDiscoverPill()
                    updateMetaAndButtons()
                    pushMapData()
                }
            }
    }

    // =========================================================================
    // BERECHTIGUNGEN (Standort, Benachrichtigungen, Kamera, Fotos — ehrlich & sichtbar)
    // =========================================================================
    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    private fun isPermissionPermanentlyDenied(permission: String, askedKey: String): Boolean {
        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) return false
        val wasAsked = mapPrefs.getBoolean(askedKey, false)
        return wasAsked && !ActivityCompat.shouldShowRequestPermissionRationale(this, permission)
    }

    private fun openAppSettings() {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
            startActivity(intent)
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun requestLocationPermissionsSafe() {
        val permDenied = isPermissionPermanentlyDenied(Manifest.permission.ACCESS_FINE_LOCATION, "perm_asked_location")
        if (permDenied) {
            openAppSettings()
            return
        }
        requestLocationPermissionLauncher.launch(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        )
    }

    private fun startLocationFlowWithConsent(targetShare: String) {
        if (consentAcceptedAt <= 0L) {
            showPrivacyConsentDialog(targetShare) {
                if (hasLocationPermission()) {
                    fetchOwnLocation(centerCamera = true)
                } else {
                    requestLocationPermissionsSafe()
                }
            }
        } else {
            if (hasLocationPermission()) {
                fetchOwnLocation(centerCamera = true)
            } else {
                requestLocationPermissionsSafe()
            }
        }
    }

    private fun updatePermissionBanner() {
        val granted = hasLocationPermission()
        if (granted) {
            llMapPermBanner.visibility = View.GONE
            return
        }
        if (permBannerDismissedAt > 0L && (System.currentTimeMillis() - permBannerDismissedAt) < 120_000L) {
            llMapPermBanner.visibility = View.GONE
            return
        }
        val permDenied = isPermissionPermanentlyDenied(Manifest.permission.ACCESS_FINE_LOCATION, "perm_asked_location")
        val nowLbl = formatBerlinTime(System.currentTimeMillis())
        llMapPermBanner.visibility = View.VISIBLE
        if (permDenied) {
            tvMapPermTitle.text = "Standort dauerhaft verweigert (Nicht mehr fragen)"
            tvMapPermDetail.text = "Standort-Berechtigung (ACCESS_FINE_LOCATION) fehlt, deshalb kann dein BitMe nicht auf der Map stehen. Oeffne Einstellungen -> Berechtigungen -> Standort und erlaube den Zugriff wieder. · Stand: $nowLbl Uhr"
            btnMapPermAction.text = "Einstellungen oeffnen"
            btnMapPermAction.setOnClickListener { openAppSettings() }
        } else {
            tvMapPermTitle.text = "Standort ist aus"
            tvMapPermDetail.text = "Standort-Berechtigung (ACCESS_FINE_LOCATION) fehlt, deshalb kann dein BitMe nicht auf der Map stehen. Die Karte funktioniert normal weiter. · Stand: $nowLbl Uhr"
            btnMapPermAction.text = "Standort freigeben"
            btnMapPermAction.setOnClickListener { startLocationFlowWithConsent(shareMode) }
        }
    }

    private fun fetchOwnLocation(centerCamera: Boolean) {
        if (!hasLocationPermission()) return
        try {
            fusedLocationClient.lastLocation
                .addOnSuccessListener { loc ->
                    if (loc != null) {
                        ownLat = loc.latitude
                        ownLng = loc.longitude
                        ownLocUpdatedAt = System.currentTimeMillis()
                        recordDiscoveredCell(loc.latitude, loc.longitude)
                        syncOwnPresenceToCloud()
                        if (centerCamera || !initialCameraPlaced) {
                            initialCameraPlaced = true
                            mapCanvas.setCamera(loc.latitude, loc.longitude, 14.0, notify = true)
                        }
                        pushMapData()
                        updateMetaAndButtons()
                        updatePermissionBanner()
                    }
                }
                .addOnFailureListener { e ->
                    presenceError = "Standortdienst: ${e.message ?: "Fehler"}"
                    updateErrorBanner()
                }
        } catch (se: SecurityException) {
            presenceError = "Standort-Berechtigung fehlt (${se.message ?: "SecurityException"})"
            updateErrorBanner()
            updatePermissionBanner()
        }
    }

    // =========================================================================
    // CLOUD LISTENER (Studios, eigenes BitMe live, Freunde, Presence, Heatmap)
    // =========================================================================
    private fun startCloudListeners() {
        // 1. Studios live aus Firestore ("studios")
        studiosListenerReg?.remove()
        studiosListenerReg = dbFirestore.collection("studios").addSnapshotListener { snap, err ->
            if (err != null) {
                studiosError = "Studios-Cloud: ${err.message ?: "Fehler"}"
                updateErrorBanner()
                return@addSnapshotListener
            }
            if (snap != null) {
                studiosError = ""
                cloudCatalogStudios = snap.documents.mapNotNull { doc ->
                    val name = (doc.getString("name") ?: doc.id).trim()
                    if (name.isBlank()) return@mapNotNull null
                    val lat = doc.getDouble("latitude") ?: doc.getDouble("lat") ?: 0.0
                    val lng = doc.getDouble("longitude") ?: doc.getDouble("lng") ?: 0.0
                    GymLocation(
                        name = name,
                        shortName = name,
                        address = doc.getString("address").orEmpty().trim(),
                        lat = lat,
                        lng = lng,
                        phone = doc.getString("phone").orEmpty().trim(),
                        openingHours = doc.getString("openingHours").orEmpty().ifBlank { "Mo-So: 06:00 - 23:00" },
                        occupancy = doc.getString("occupancy").orEmpty().ifBlank { "gut besucht" },
                        googleMapsUrl = doc.getString("googleMapsUrl").orEmpty().trim(),
                        reviewUrl = (doc.getString("reviewUrl") ?: doc.getString("googleMapsUrl")).orEmpty().trim(),
                        bannerImageUrl = doc.getString("bannerImageUrl").orEmpty().trim(),
                        updatedAt = doc.getLong("updatedAt") ?: System.currentTimeMillis()
                    )
                }.sortedBy { it.shortName.lowercase(Locale.GERMAN) }
                studiosSyncedAt = System.currentTimeMillis()
                rebuildSelectedStudiosStrip()
                rebuildStudioFilterChips()
                placeInitialCameraIfNeeded()
                pushMapData()
                updateErrorBanner()
            }
        }

        // Room Studios beobachten
        lifecycleScope.launch {
            dbLocal.studioDao().getAllStudiosFlow().collectLatest { entities ->
                savedStudios = entities
                studiosSyncedAt = System.currentTimeMillis()
                rebuildSelectedStudiosStrip()
                placeInitialCameraIfNeeded()
                pushMapData()
            }
        }

        if (isStudiosMode) return

        // 2. Eigenes Nutzerprofil live (damit BitMe-Aenderungen aus BitMeEditorActivity SOFORT live erscheinen!)
        if (myUid.isNotBlank()) {
            ownUserListenerReg?.remove()
            ownUserListenerReg = dbFirestore.collection("users").document(myUid).addSnapshotListener { snap, err ->
                if (err != null) {
                    presenceError = "Profil-Sync: ${err.message ?: "Fehler"}"
                    updateErrorBanner()
                    return@addSnapshotListener
                }
                if (snap != null && snap.exists()) {
                    myProfile = UserUIHelper.parseUserProfileDoc(snap)
                    mapCanvas.clearBitMeCache()
                    syncOwnPresenceToCloud()
                    pushMapData()
                }
            }
        }

        // 3. Akzeptierte Freundschaften (fuer Freunde-Leiste + allowedFriendUids + Befreundet seit)
        if (myUid.isNotBlank()) {
            friendshipsListenerReg?.remove()
            friendshipsListenerReg = dbFirestore.collection("friendships")
                .whereArrayContains("users", myUid)
                .whereEqualTo("status", "accepted")
                .addSnapshotListener { snap, err ->
                    if (err != null) {
                        presenceError = "Freunde-Liste: ${err.message ?: "Fehler"}"
                        updateErrorBanner()
                        return@addSnapshotListener
                    }
                    friendUidsSet.clear()
                    friendSinceByUid.clear()
                    friendsList.clear()
                    snap?.documents?.forEach { doc ->
                        val users = (doc.get("users") as? List<*>)?.mapNotNull { it?.toString() }.orEmpty()
                        val otherUid = users.firstOrNull { it != myUid } ?: return@forEach
                        friendUidsSet.add(otherUid)
                        val since = doc.getLong("acceptedAt") ?: doc.getLong("createdAt") ?: doc.getLong("timestamp") ?: 0L
                        if (since > 0L) friendSinceByUid[otherUid] = since
                        val otherName = if (doc.getString("fromUid") == otherUid) {
                            doc.getString("fromName") ?: doc.getString("fromUser")
                        } else {
                            doc.getString("toName") ?: doc.getString("toUser")
                        }.orEmpty().ifBlank { "Freund" }
                        friendsList.add(UserProfile(uid = otherUid, view_username = otherName, save_username = otherName.lowercase(Locale.ROOT)))
                    }
                    friendAvatarAdapter.notifyDataSetChanged()
                    syncOwnPresenceToCloud()
                    pushMapData()
                }
        }

        // 4. Community Map Live-Standorte (nur Freunde + Community mit gueltigem expiresAt)
        if (myUid.isNotBlank()) {
            val nowMs = System.currentTimeMillis()
            friendsPresenceListenerReg?.remove()
            friendsPresenceListenerReg = dbFirestore.collection("community_map_presence")
                .whereArrayContains("allowedFriendUids", myUid)
                .whereEqualTo("shareMode", "friends")
                .whereEqualTo("ghostMode", false)
                .whereGreaterThan("expiresAt", nowMs)
                .limit(150)
                .addSnapshotListener { snap, err ->
                    if (err != null) {
                        presenceError = "Freunde-Standorte: ${err.message ?: "Fehler"}"
                        updateErrorBanner()
                        return@addSnapshotListener
                    }
                    presenceError = ""
                    presenceSyncedAt = System.currentTimeMillis()
                    mergePresenceDocs(snap?.documents.orEmpty(), isFriendSource = true)
                }

            communityPresenceListenerReg?.remove()
            communityPresenceListenerReg = dbFirestore.collection("community_map_presence")
                .whereEqualTo("shareMode", "community")
                .whereEqualTo("ghostMode", false)
                .whereGreaterThan("expiresAt", nowMs)
                .limit(150)
                .addSnapshotListener { snap, err ->
                    if (err != null) {
                        presenceError = "Community-Standorte: ${err.message ?: "Fehler"}"
                        updateErrorBanner()
                        return@addSnapshotListener
                    }
                    presenceError = ""
                    presenceSyncedAt = System.currentTimeMillis()
                    mergePresenceDocs(snap?.documents.orEmpty(), isFriendSource = false)
                }
        }

        // 5. Anonymisierte Heatmap (server- & clientseitig mindestens 3 aktive Personen!)
        heatmapListenerReg?.remove()
        heatmapListenerReg = dbFirestore.collection("community_map_heatmap")
            .whereGreaterThanOrEqualTo("activeCount", MIN_HEATMAP_GROUP)
            .limit(200)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    heatmapError = "Heatmap-Cloud: ${err.message ?: "Fehler"}"
                    updateErrorBanner()
                    return@addSnapshotListener
                }
                heatmapError = ""
                heatmapSyncedAt = System.currentTimeMillis()
                liveHeatmapCells = snap?.documents?.mapNotNull { doc ->
                    val count = (doc.getLong("activeCount") ?: 0L).toInt()
                    if (count < MIN_HEATMAP_GROUP) return@mapNotNull null
                    val cLat = doc.getDouble("cellLat") ?: return@mapNotNull null
                    val cLng = doc.getDouble("cellLng") ?: return@mapNotNull null
                    CommunityMapCanvasView.HeatmapCell(
                        cellId = doc.id,
                        cellLat = cLat,
                        cellLng = cLng,
                        activeCount = count,
                        studioHint = doc.getString("studioHint").orEmpty(),
                        updatedAt = doc.getLong("updatedAt") ?: heatmapSyncedAt
                    )
                }.orEmpty()
                pushMapData()
                updateMetaAndButtons()
                updateErrorBanner()
            }
    }

    private fun mergePresenceDocs(docs: List<com.google.firebase.firestore.DocumentSnapshot>, isFriendSource: Boolean) {
        val nowMs = System.currentTimeMillis()
        for (doc in docs) {
            val uid = doc.id
            if (uid == myUid) continue
            val ghost = doc.getBoolean("ghostMode") ?: true
            val sm = doc.getString("shareMode").orEmpty()
            val exp = doc.getLong("expiresAt") ?: 0L
            val lat = doc.getDouble("lat")
            val lng = doc.getDouble("lng")
            if (ghost || sm == "none" || exp <= nowMs || lat == null || lng == null) {
                remotePresenceByUid.remove(uid)
                continue
            }
            @Suppress("UNCHECKED_CAST")
            val bmMap = doc.get("bitMeProfile") as? Map<String, Any>
            val bmProfile = BitMeProfileData.fromMap(bmMap)
            val name = doc.getString("displayName").orEmpty().ifBlank { "Mitglied" }
            val studio = doc.getString("studio").orEmpty()
            val prec = if (doc.getString("precision") == "exact") "exact" else "approx"
            val updatedAt = doc.getLong("updatedAt") ?: nowMs
            val distKm = if (ownLat != null && ownLng != null) haversineKm(ownLat!!, ownLng!!, lat, lng) else null

            remotePresenceByUid[uid] = CommunityMapCanvasView.MapBitMePin(
                uid = uid,
                isSelf = false,
                isFriend = isFriendSource || uid in friendUidsSet,
                displayName = name.substringBefore(" "),
                fullName = name,
                studio = studio,
                lat = lat,
                lng = lng,
                updatedAt = updatedAt,
                precision = prec,
                ghostMode = false,
                shareMode = sm,
                bitMeProfile = bmProfile,
                friendSince = friendSinceByUid[uid],
                distKm = distKm,
                userProfile = UserProfile(uid = uid, view_username = name, save_username = name.lowercase(Locale.ROOT), currentStudio = studio)
            )
        }
        pushMapData()
        updateMetaAndButtons()
        updateErrorBanner()
    }

    private fun syncOwnPresenceToCloud() {
        if (myUid.isBlank()) return
        val nowMs = System.currentTimeMillis()
        val effectiveGhost = ghostMode || shareMode == "none"
        val user = myProfile
        val displayName = listOf(user?.firstName.orEmpty().trim(), user?.lastName.orEmpty().trim())
            .filter { it.isNotEmpty() }.joinToString(" ")
            .ifBlank { user?.view_username.orEmpty().ifBlank { "Mitglied" } }
            .take(80)
        val studioName = (user?.currentStudio?.ifBlank { user.favoriteStudio }.orEmpty()).take(120)
        val bmProfile = BitMeProfileData.fromMap(user?.bitMeProfile)

        val latOut: Double?
        val lngOut: Double?
        if (effectiveGhost || ownLat == null || ownLng == null) {
            latOut = null
            lngOut = null
        } else if (precision == "approx") {
            // Stadtteil-Genauigkeit (~1,2 km Raster) statt exakter Adresse
            latOut = kotlin.math.round(ownLat!! / 0.012) * 0.012
            lngOut = kotlin.math.round(ownLng!! / 0.015) * 0.015
        } else {
            latOut = ownLat
            lngOut = ownLng
        }

        // Sozialer Graph NUR im Modus "friends" schreiben — nie im Community-Modus!
        val allowedFriends = if (!effectiveGhost && shareMode == "friends") friendUidsSet.take(500) else emptyList()

        val payload = hashMapOf<String, Any?>(
            "uid" to myUid,
            "displayName" to displayName,
            "studio" to studioName,
            "shareMode" to shareMode,
            "precision" to precision,
            "ghostMode" to effectiveGhost,
            "lat" to latOut,
            "lng" to lngOut,
            "areaLabel" to (if (precision == "approx") "Stadtteil (ungefaehr)" else "Genauer Standort"),
            "bitMeProfile" to bmProfile.toFirestoreMap(),
            "bitMeImageUrl" to (user?.bitMeImageUrl.orEmpty().take(2048)),
            "bitMeUpdatedAt" to (user?.bitMeUpdatedAt ?: nowMs),
            "allowedFriendUids" to allowedFriends,
            "expiresAt" to (nowMs + 7_200_000L),
            "updatedAt" to nowMs
        )

        dbFirestore.collection("community_map_presence").document(myUid)
            .set(payload)
            .addOnSuccessListener {
                presenceSyncedAt = System.currentTimeMillis()
                if (!effectiveGhost && ownLat != null && ownLng != null) {
                    reportAnonymizedHeatmapCell(ownLat!!, ownLng!!, studioName)
                }
            }
            .addOnFailureListener { e ->
                presenceError = "Standort-Sync: ${e.message ?: "Fehler"}"
                updateErrorBanner()
            }
    }

    private fun reportAnonymizedHeatmapCell(lat: Double, lng: Double, studioHint: String) {
        val qLat = kotlin.math.round(lat / 0.02) * 0.02
        val qLng = kotlin.math.round(lng / 0.025) * 0.025
        val cellId = String.format(Locale.US, "%.2f_%.2f", qLat, qLng)
        val ref = dbFirestore.collection("community_map_heatmap").document(cellId)
        val nowMs = System.currentTimeMillis()
        dbFirestore.runTransaction { tx ->
            val snap = tx.get(ref)
            if (!snap.exists()) {
                tx.set(
                    ref,
                    hashMapOf(
                        "cellId" to cellId,
                        "cellLat" to qLat,
                        "cellLng" to qLng,
                        "activeCount" to 1,
                        "studioHint" to studioHint.take(120),
                        "source" to "Aggregierte Aktivitaet (anonymisiert)",
                        "updatedAt" to nowMs
                    )
                )
            } else {
                val prevTs = snap.getLong("updatedAt") ?: 0L
                val prevCount = (snap.getLong("activeCount") ?: 0L).toInt()
                val nextCount = if (nowMs - prevTs > 7_200_000L) 1 else (prevCount + 1).coerceAtMost(100_000)
                val upd = mutableMapOf<String, Any>(
                    "activeCount" to nextCount,
                    "updatedAt" to nowMs
                )
                if (snap.getString("studioHint").orEmpty().isBlank() && studioHint.isNotBlank()) {
                    upd["studioHint"] = studioHint.take(120)
                }
                tx.update(ref, upd)
            }
        }
    }

    // =========================================================================
    // LIVE-WETTER (OPEN-METEO — KEINE FAKE-WERTE!)
    // =========================================================================
    private fun scheduleWeatherFetch(immediate: Boolean) {
        weatherDebounceRunnable?.let { mainHandler.removeCallbacks(it) }
        if (!layerWeather) {
            tvMapWeatherPill.visibility = View.GONE
            mapCanvas.weatherAnimKind = "none"
            return
        }
        tvMapWeatherPill.visibility = View.VISIBLE
        val r = Runnable {
            val cLat = mapCanvas.centerLat
            val cLng = mapCanvas.centerLng
            val studioTarget = displayedSelectedStudios.firstOrNull { it.key == focusedStudioKey && (it.lat != 0.0 || it.lng != 0.0) }
                ?: displayedSelectedStudios.firstOrNull { it.isFavorite && (it.lat != 0.0 || it.lng != 0.0) }
                ?: displayedSelectedStudios.firstOrNull { it.lat != 0.0 || it.lng != 0.0 }
            lifecycleScope.launch(Dispatchers.IO) {
                val viewW = fetchOpenMeteoWeather(cLat, cLng, if (mapCanvas.isGlobeMode()) "Erde" else "Ausschnitt")
                val stW = studioTarget?.let { fetchOpenMeteoWeather(it.lat, it.lng, it.shortName) }
                withContext(Dispatchers.Main) {
                    weatherView = viewW
                    if (stW != null) weatherStudio = stW
                    mapCanvas.weatherAnimKind = if (layerWeather && viewW.ok) viewW.anim else "none"
                    renderWeatherPill()
                }
            }
        }
        weatherDebounceRunnable = r
        mainHandler.postDelayed(r, if (immediate) 120L else 650L)
    }

    private fun fetchOpenMeteoWeather(lat: Double, lng: Double, label: String): WeatherSnap {
        val key = String.format(Locale.US, "%.1f_%.1f", lat, lng)
        weatherCache[key]?.let { cached ->
            if (System.currentTimeMillis() - cached.updatedAt < 5 * 60 * 1000L) {
                return cached.copy(label = label)
            }
        }
        return try {
            val url = String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current=temperature_2m,weather_code&timezone=Europe%%2FBerlin",
                lat, lng
            )
            val req = Request.Builder().url(url).build()
            weatherHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return WeatherSnap(ok = false, updatedAt = System.currentTimeMillis(), label = label)
                }
                val json = JSONObject(resp.body?.string().orEmpty())
                val cur = json.optJSONObject("current")
                val temp = cur?.optDouble("temperature_2m") ?: Double.NaN
                if (temp.isNaN()) return WeatherSnap(ok = false, updatedAt = System.currentTimeMillis(), label = label)
                val code = cur?.optInt("weather_code", 0) ?: 0
                val (cond, anim) = classifyOpenMeteo(code)
                val snap = WeatherSnap(
                    ok = true,
                    tempC = temp.roundToInt(),
                    condition = cond,
                    anim = anim,
                    source = "Open-Meteo",
                    updatedAt = System.currentTimeMillis(),
                    label = label
                )
                weatherCache[key] = snap
                snap
            }
        } catch (_: Exception) {
            WeatherSnap(ok = false, updatedAt = System.currentTimeMillis(), label = label)
        }
    }

    private fun classifyOpenMeteo(code: Int): Pair<String, String> = when {
        code == 0 -> "Klar" to "sun"
        code <= 3 -> "Bewoelkt" to "clouds"
        code <= 48 -> "Nebel" to "clouds"
        code <= 57 -> "Nieselregen" to "rain"
        code <= 67 -> "Regen" to "rain"
        code <= 77 -> "Schnee" to "snow"
        code <= 82 -> "Regenschauer" to "rain"
        code <= 86 -> "Schneeschauer" to "snow"
        else -> "Gewitter" to "storm"
    }

    private fun renderWeatherPill() {
        if (!layerWeather) {
            tvMapWeatherPill.visibility = View.GONE
            return
        }
        tvMapWeatherPill.visibility = View.VISIBLE
        if (weatherView.ok) {
            val stPart = if (weatherStudio.ok && weatherStudio.label.isNotBlank()) {
                " · ${weatherStudio.label}: ${weatherStudio.tempC} °C (${weatherStudio.condition})"
            } else ""
            tvMapWeatherPill.text = "${weatherView.label}: ${weatherView.tempC} °C, ${weatherView.condition}$stPart · Quelle: ${weatherView.source} · Stand: ${formatBerlinTime(weatherView.updatedAt)} Uhr"
        } else if (weatherView.updatedAt > 0L) {
            tvMapWeatherPill.text = "Wetter gerade nicht verfuegbar · Quelle: Open-Meteo · Stand: ${formatBerlinTime(weatherView.updatedAt)} Uhr"
        } else {
            tvMapWeatherPill.text = "Wetter wird geladen (Open-Meteo)..."
        }
    }

    // =========================================================================
    // ENTDECKT PROZENT (ehrlich, Opt-in, keine Fake-Prozente)
    // =========================================================================
    private fun recordDiscoveredCell(lat: Double, lng: Double) {
        if (!discoverEnabled) return
        val qLat = kotlin.math.round(lat / 0.02) * 0.02
        val qLng = kotlin.math.round(lng / 0.025) * 0.025
        val id = String.format(Locale.US, "%.2f_%.2f", qLat, qLng)
        if (discoveredCells.add(id)) {
            if (discoveredCells.size > 500) {
                val trim = discoveredCells.drop(discoveredCells.size - 500)
                discoveredCells.clear()
                discoveredCells.addAll(trim)
            }
            persistSettings()
        }
    }

    private fun updateDiscoverPill() {
        if (!discoverEnabled) {
            tvDiscoverPill.text = "Entdeckt: Aus (Opt-in)"
            return
        }
        val count = discoveredCells.size
        val denom = if (mapCanvas.isGlobeMode()) WORLD_REF_CELLS else DACH_REF_CELLS
        val pct = (count.toDouble() / denom) * 100.0
        val fmt = when {
            pct == 0.0 -> "0 %"
            pct < 0.01 -> String.format(Locale.GERMANY, "%.4f %%", pct)
            else -> String.format(Locale.GERMANY, "%.2f %%", pct)
        }
        tvDiscoverPill.text = "$fmt entdeckt ($count Felder)"
    }

    // =========================================================================
    // STUDIOS & KARTEN-DATEN PUSH
    // =========================================================================
    private fun placeInitialCameraIfNeeded() {
        if (initialCameraPlaced) return
        val fav = displayedSelectedStudios.firstOrNull { it.isFavorite && (it.lat != 0.0 || it.lng != 0.0) }
        val first = displayedSelectedStudios.firstOrNull { it.lat != 0.0 || it.lng != 0.0 }
        when {
            fav != null -> {
                initialCameraPlaced = true
                focusedStudioKey = fav.key
                mapCanvas.focusedStudioKey = fav.key
                mapCanvas.setCamera(fav.lat, fav.lng, 13.0, notify = false)
            }
            first != null -> {
                initialCameraPlaced = true
                focusedStudioKey = first.key
                mapCanvas.focusedStudioKey = first.key
                mapCanvas.setCamera(first.lat, first.lng, 11.5, notify = false)
            }
            ownLat != null && ownLng != null -> {
                initialCameraPlaced = true
                mapCanvas.setCamera(ownLat!!, ownLng!!, 13.5, notify = false)
            }
        }
    }

    private fun rebuildSelectedStudiosStrip() {
        val entries = mutableListOf<StudioStripEntry>()
        if (savedStudios.isNotEmpty()) {
            val sorted = savedStudios.sortedWith(
                compareByDescending<StudioEntity> { it.isFavorite }.thenBy { it.name.lowercase(Locale.GERMAN) }
            )
            for (st in sorted) {
                val key = normalizeStudioKey(st.name)
                val cat = cloudCatalogStudios.firstOrNull { normalizeStudioKey(it.shortName) == key }
                val lat = if (st.latitude != 0.0 || st.longitude != 0.0) st.latitude else (cat?.lat ?: 0.0)
                val lng = if (st.latitude != 0.0 || st.longitude != 0.0) st.longitude else (cat?.lng ?: 0.0)
                entries.add(
                    StudioStripEntry(
                        key = key,
                        entityId = st.id,
                        displayName = cat?.name ?: st.name,
                        shortName = cat?.shortName ?: st.name,
                        address = st.address.ifBlank { cat?.address.orEmpty() },
                        lat = lat,
                        lng = lng,
                        isFavorite = st.isFavorite,
                        isSavedInRoom = true,
                        occupancy = cat?.occupancy ?: st.occupancy.ifBlank { "gut besucht" },
                        openingHours = cat?.openingHours ?: "Mo-So: 06:00 - 23:00",
                        phone = st.phone.ifBlank { cat?.phone.orEmpty() },
                        googleMapsUrl = cat?.googleMapsUrl.orEmpty(),
                        reviewUrl = st.reviewUrl.ifBlank { cat?.reviewUrl.orEmpty() },
                        bannerImageUrl = cat?.bannerImageUrl.orEmpty(),
                        updatedAt = cat?.updatedAt ?: studiosSyncedAt
                    )
                )
            }
        } else {
            for (gym in cloudCatalogStudios) {
                entries.add(
                    StudioStripEntry(
                        key = normalizeStudioKey(gym.shortName),
                        entityId = 0,
                        displayName = gym.name,
                        shortName = gym.shortName,
                        address = gym.address,
                        lat = gym.lat,
                        lng = gym.lng,
                        isFavorite = false,
                        isSavedInRoom = false,
                        occupancy = gym.occupancy,
                        openingHours = gym.openingHours,
                        phone = gym.phone,
                        googleMapsUrl = gym.googleMapsUrl,
                        reviewUrl = gym.reviewUrl,
                        bannerImageUrl = gym.bannerImageUrl,
                        updatedAt = gym.updatedAt
                    )
                )
            }
        }
        displayedSelectedStudios = entries
        if (focusedStudioKey.isBlank() || entries.none { it.key == focusedStudioKey }) {
            focusedStudioKey = entries.firstOrNull { it.isFavorite }?.key ?: entries.firstOrNull()?.key.orEmpty()
        }
        studioStripAdapter.submit(entries, focusedStudioKey)
        updateMetaAndButtons()
    }

    private fun rebuildStudioFilterChips() {
        llStudioFilterChips.removeAllViews()
        val d = resources.displayMetrics.density
        val catalog = getMergedStudioCatalog()

        fun addChip(key: String, label: String) {
            val selected = studioFilterKey == key
            val tv = TextView(this).apply {
                text = label
                textSize = 11f
                setTextColor(Color.WHITE)
                setPadding((11 * d).toInt(), (5 * d).toInt(), (11 * d).toInt(), (5 * d).toInt())
                background = GradientDrawable().apply {
                    setColor(if (selected) Color.parseColor("#DC2626") else Color.parseColor("#D9090C14"))
                    cornerRadius = 999f * d
                    setStroke((1 * d).toInt(), if (selected) Color.parseColor("#F87171") else Color.parseColor("#44FFFFFF"))
                }
                val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                lp.marginEnd = (6 * d).toInt()
                layoutParams = lp
                setOnClickListener {
                    studioFilterKey = key
                    rebuildStudioFilterChips()
                    if (key != "all") {
                        val st = catalog.firstOrNull { normalizeStudioKey(it.shortName) == key }
                        if (st != null && (st.lat != 0.0 || st.lng != 0.0)) {
                            focusedStudioKey = key
                            mapCanvas.focusedStudioKey = key
                            mapCanvas.setCamera(st.lat, st.lng, 13.8, notify = true)
                        }
                    }
                    pushMapData()
                }
            }
            llStudioFilterChips.addView(tv)
        }

        addChip("all", "Alle Studios (${catalog.size})")
        catalog.take(8).forEach { gym ->
            addChip(normalizeStudioKey(gym.shortName), gym.shortName)
        }
    }

    private fun pushMapData() {
        val selectedByKey = displayedSelectedStudios.associateBy { it.key }
        val catalog = getMergedStudioCatalog()
        val brand = CloudContentSyncManager.brandProfile.value
        val studioPins = catalog.mapNotNull { gym ->
            val key = normalizeStudioKey(gym.shortName)
            if (studioFilterKey != "all" && key != studioFilterKey) return@mapNotNull null
            val sel = selectedByKey[key]
            val dist = if (ownLat != null && ownLng != null && (gym.lat != 0.0 || gym.lng != 0.0)) {
                haversineKm(ownLat!!, ownLng!!, gym.lat, gym.lng)
            } else null
            CommunityMapCanvasView.MapStudioPin(
                key = key,
                displayName = gym.name,
                shortName = gym.shortName,
                address = gym.address.ifBlank { brand.address },
                lat = gym.lat,
                lng = gym.lng,
                occupancy = sel?.occupancy ?: gym.occupancy,
                openingHours = gym.openingHours.ifBlank { brand.openingHours },
                phone = gym.phone.ifBlank { brand.phone },
                googleMapsUrl = gym.googleMapsUrl,
                reviewUrl = gym.reviewUrl,
                bannerImageUrl = gym.bannerImageUrl.ifBlank { brand.primaryMediaUrl },
                isFavorite = sel?.isFavorite == true,
                isSelected = sel != null,
                updatedAt = gym.updatedAt,
                distKm = dist
            )
        }

        val bitMePins = mutableListOf<CommunityMapCanvasView.MapBitMePin>()
        // 1. Eigener BitMe (bleibt fuer einen selbst immer sichtbar, auch im Geist-Modus!)
        val myLat = ownLat
        val myLng = ownLng
        if (myLat != null && myLng != null) {
            val user = myProfile
            val fullName = listOf(user?.firstName.orEmpty().trim(), user?.lastName.orEmpty().trim())
                .filter { it.isNotEmpty() }.joinToString(" ")
                .ifBlank { user?.view_username.orEmpty().ifBlank { "Ich" } }
            bitMePins.add(
                CommunityMapCanvasView.MapBitMePin(
                    uid = myUid.ifBlank { "me" },
                    isSelf = true,
                    isFriend = false,
                    displayName = "Ich",
                    fullName = fullName,
                    studio = user?.currentStudio?.ifBlank { user.favoriteStudio }.orEmpty(),
                    lat = myLat,
                    lng = myLng,
                    updatedAt = ownLocUpdatedAt,
                    precision = precision,
                    ghostMode = ghostMode || shareMode == "none",
                    shareMode = shareMode,
                    bitMeProfile = BitMeProfileData.fromMap(user?.bitMeProfile),
                    distKm = 0.0,
                    userProfile = user
                )
            )
        }
        // 2. Freunde & Community BitMes
        if (layerFriends) {
            bitMePins.addAll(remotePresenceByUid.values)
        }

        mapCanvas.setData(
            newStudios = studioPins,
            newBitMes = bitMePins,
            newHeatmap = liveHeatmapCells,
            timeLabel = formatBerlinTime(if (presenceSyncedAt > 0L) presenceSyncedAt else System.currentTimeMillis())
        )
    }

    private fun updateMetaAndButtons() {
        val timeLbl = formatBerlinTime(studiosSyncedAt)
        val count = displayedSelectedStudios.size
        val bitMeCount = (if (ownLat != null) 1 else 0) + if (layerFriends) remotePresenceByUid.size else 0
        val title = when {
            mapCanvas.isGlobeMode() -> "Erde (Globus)"
            isStudiosMode -> "Studios-Karte"
            else -> "Community Map"
        }
        if (isStudiosMode) {
            val targetName = displayedSelectedStudios.firstOrNull { it.key == focusedStudioKey }?.shortName
                ?: displayedSelectedStudios.firstOrNull { it.isFavorite }?.shortName
                ?: displayedSelectedStudios.firstOrNull()?.shortName
                ?: "Kein Studio"
            tvMapStatusMeta.text = "$title · $count Studio${if (count == 1) "" else "s"} · Quelle: Cloud · Stand: $timeLbl Uhr"
            tvStudiosStripHeader.text = "Studios ($count) · Quelle: Cloud · Stand: $timeLbl Uhr"
            tvMapCheckInStatus.text = "Studios-Übersicht ($targetName)"
            tvMapTaskbarSub.text = "Studios: $count · Quelle: Cloud · Stand: $timeLbl Uhr"
            btnCheckInMap.setBackgroundResource(R.drawable.bg_circle_red_border)
        } else {
            tvMapStatusMeta.text = "$title · $count Studios · $bitMeCount BitMe · Quelle: Cloud · Stand: $timeLbl Uhr"
            tvStudiosStripHeader.text = "Studios ($count) · Quelle: Cloud (studios) · Stand: $timeLbl Uhr"

            val ci = activeCheckIn
            if (ci != null) {
                tvMapCheckInStatus.text = "Eingecheckt: ${ci.studioName}"
                tvMapTaskbarSub.text = "Aktiv · Tippe auf Check-in zum Auschecken · Stand: $timeLbl Uhr"
                btnCheckInMap.setBackgroundResource(R.drawable.bg_circle_green_border)
            } else {
                val targetName = displayedSelectedStudios.firstOrNull { it.key == focusedStudioKey }?.shortName
                    ?: displayedSelectedStudios.firstOrNull { it.isFavorite }?.shortName
                    ?: displayedSelectedStudios.firstOrNull()?.shortName
                    ?: "Kein Studio"
                tvMapCheckInStatus.text = "Nicht eingecheckt ($targetName)"
                tvMapTaskbarSub.text = "Studios: $count · Quelle: Cloud · Stand: $timeLbl Uhr"
                btnCheckInMap.setBackgroundResource(R.drawable.bg_circle_red_border)
            }
        }

        btnBuilding.setBackgroundResource(if (layerStudios) R.drawable.bg_circle_green_border else R.drawable.bg_circle_red_border)
        val activeGhost = ghostMode || shareMode == "none"
        btnGhostMode.setBackgroundResource(if (activeGhost) R.drawable.bg_circle_red_border else R.drawable.bg_circle_green_border)
        btnGhostMode.setImageResource(if (activeGhost) R.drawable.ic_eye_hidden else R.drawable.ic_eye_visible)
        btnGlobeToggle.setBackgroundResource(if (mapCanvas.isGlobeMode()) R.drawable.bg_circle_green_border else R.drawable.bg_circle_button)

        if (layerHeatmap) {
            val heatCount = liveHeatmapCells.count { it.activeCount >= MIN_HEATMAP_GROUP }
            tvHeatmapLegend.visibility = View.VISIBLE
            tvHeatmapLegend.text = "Heatmap (Blau->Gruen->Gelb->Rot): Aktive Mitglieder ab $MIN_HEATMAP_GROUP Pers. ($heatCount Zonen) · Quelle: Cloud · Stand: ${formatBerlinTime(if (heatmapSyncedAt > 0L) heatmapSyncedAt else System.currentTimeMillis())} Uhr"
        } else {
            tvHeatmapLegend.visibility = View.GONE
        }
    }

    private fun updateErrorBanner() {
        val nowStr = formatBerlinTime(System.currentTimeMillis())
        val mapCfg = CloudContentSyncManager.mapConfig.value
        if (apiKeyError.isNotBlank() && mapCfg.isLoadedFromCloud) {
            if (mapCfg.apiKey.isBlank()) {
                llMapErrorBanner.visibility = View.VISIBLE
                btnMapRetry.text = "Erneut prüfen"
                tvMapListenerError.text =
                    "Hinweis: In der Cloud ist noch kein CARTO-Karten-Key hinterlegt — freie OpenStreetMap-Kartenansicht ist aktiv. ($apiKeyError · Stand: $nowStr Uhr)"
                return
            }
            // Ein Cloud-Key ist bereits hinterlegt: niemals behaupten, ein Admin müsse erst einen Schlüssel hinterlegen!
            val extra = listOf(studiosError, presenceError, heatmapError).filter { it.isNotBlank() }
            if (extra.isNotEmpty()) {
                llMapErrorBanner.visibility = View.VISIBLE
                btnMapRetry.text = "Wiederholen"
                tvMapListenerError.text = "${extra.joinToString(" · ")} · Stand: $nowStr Uhr"
            } else {
                llMapErrorBanner.visibility = View.GONE
            }
            return
        }
        val parts = listOf(studiosError, presenceError, heatmapError, tileError).filter { it.isNotBlank() }
        if (parts.isNotEmpty()) {
            llMapErrorBanner.visibility = View.VISIBLE
            btnMapRetry.text = "Wiederholen"
            tvMapListenerError.text = "${parts.joinToString(" · ")} · Stand: $nowStr Uhr"
        } else {
            llMapErrorBanner.visibility = View.GONE
        }
    }

    // =========================================================================
    // FESTE SCROLLBARE POPUPS (Community-Karte, Cluster, Studio, Datenschutz, Entdeckt, C.Map-Menue)
    // =========================================================================
    private fun showFixedScrollDialog(
        title: String,
        bodyBuilder: (LinearLayout) -> Unit,
        positiveText: String? = null,
        onPositive: (() -> Unit)? = null,
        negativeText: String = "Schließen"
    ): AlertDialog {
        val d = resources.displayMetrics.density
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_bottom_sheet)
            setPadding((20 * d).toInt(), (14 * d).toInt(), (20 * d).toInt(), (20 * d).toInt())
        }
        // Drag Handle
        root.addView(View(this).apply {
            setBackgroundResource(R.drawable.bg_bottom_sheet_handle)
            layoutParams = LinearLayout.LayoutParams((40 * d).toInt(), (4 * d).toInt()).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = (14 * d).toInt()
            }
        })
        root.addView(TextView(this).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 19f
            paint.isFakeBoldText = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (12 * d).toInt() }
        })

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        bodyBuilder(container)
        val scroll = ScrollView(this).apply {
            addView(container)
            isFillViewport = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                val maxH = (resources.displayMetrics.heightPixels * 0.50f).toInt()
                if (container.childCount > 6) height = maxH
                bottomMargin = (14 * d).toInt()
            }
        }
        root.addView(scroll)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val dlg = AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setView(root)
            .create()

        val btnNeg = android.widget.Button(this).apply {
            text = negativeText
            isAllCaps = false
            textSize = 13.5f
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#334155"))
            minHeight = (40 * d).toInt()
            setPadding((16 * d).toInt(), (8 * d).toInt(), (16 * d).toInt(), (8 * d).toInt())
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener { dlg.dismiss() }
        }
        btnRow.addView(btnNeg)

        if (positiveText != null) {
            val btnPos = android.widget.Button(this).apply {
                text = positiveText
                isAllCaps = false
                textSize = 13.5f
                paint.isFakeBoldText = true
                setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(this@CommunityMapActivity, R.color.selected_red))
                minHeight = (40 * d).toInt()
                setPadding((18 * d).toInt(), (8 * d).toInt(), (18 * d).toInt(), (8 * d).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = (10 * d).toInt() }
                setOnClickListener {
                    dlg.dismiss()
                    onPositive?.invoke()
                }
            }
            btnRow.addView(btnPos)
        }
        root.addView(btnRow)

        dlg.show()
        dlg.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        return dlg
    }

    private fun addInfoCard(parent: LinearLayout, heading: String, lines: List<String>, meta: String = "") {
        val d = resources.displayMetrics.density
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((12 * d).toInt(), (10 * d).toInt(), (12 * d).toInt(), (10 * d).toInt())
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E293B"))
                cornerRadius = 11f * d
                setStroke((1 * d).toInt(), Color.parseColor("#2AFFFFFF"))
            }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.bottomMargin = (9 * d).toInt()
            layoutParams = lp
        }
        card.addView(TextView(this).apply {
            text = heading
            setTextColor(Color.WHITE)
            textSize = 13.5f
            paint.isFakeBoldText = true
        })
        lines.forEach { ln ->
            card.addView(TextView(this).apply {
                text = ln
                setTextColor(Color.parseColor("#CBD5E1"))
                textSize = 12.5f
                setPadding(0, (3 * d).toInt(), 0, 0)
            })
        }
        if (meta.isNotBlank()) {
            card.addView(TextView(this).apply {
                text = meta
                setTextColor(Color.parseColor("#94A3B8"))
                textSize = 11f
                setPadding(0, (5 * d).toInt(), 0, 0)
            })
        }
        parent.addView(card)
    }

    private fun showPrivacyConsentDialog(targetShare: String, onAccepted: () -> Unit) {
        showFixedScrollDialog(
            title = "Datenschutz: Standort-Freigabe",
            bodyBuilder = { root ->
                addInfoCard(
                    root,
                    "Wer sieht was?",
                    listOf("Standard ist Niemand. Du waehlst selbst zwischen Niemand, Nur Freunde oder Community. Mitarbeiter sehen niemals private Kundenstandorte, sondern nur eine anonymisierte Heatmap ab $MIN_HEATMAP_GROUP Personen.")
                )
                addInfoCard(
                    root,
                    "Wie genau?",
                    listOf("Empfohlen und voreingestellt ist Ungefaehr (Stadtteil statt genauer Adresse). Genau ist jederzeit optional umschaltbar.")
                )
                addInfoCard(
                    root,
                    "Wie lange & wie abschalten?",
                    listOf("Dein geteilter Standort laeuft automatisch nach 2 Stunden ab. Per Geist-Modus verschwindet dein BitMe sofort von allen fremden Karten. Ein Verlauf (Entdeckt Prozent) wird nur gespeichert, wenn du ihn ausdruecklich aktivierst.")
                )
            },
            positiveText = "Verstanden & fortfahren",
            onPositive = {
                consentAcceptedAt = System.currentTimeMillis()
                if (targetShare != "none") {
                    shareMode = targetShare
                    ghostMode = false
                }
                persistSettings()
                onAccepted()
            },
            negativeText = "Spaeter"
        )
    }

    private fun showBitMeCommunityCardDialog(pin: CommunityMapCanvasView.MapBitMePin) {
        val d = resources.displayMetrics.density
        var dlgRef: AlertDialog? = null
        dlgRef = showFixedScrollDialog(
            title = pin.fullName,
            bodyBuilder = { root ->
                val bmp = BitMeRenderer.render(
                    cfg = pin.bitMeProfile.copy(bgStyle = "transparent"),
                    size = 320,
                    cameraView = "full",
                    overrideBg = "transparent",
                    forceUniformMap = true
                )
                root.addView(ImageView(this).apply {
                    setImageBitmap(bmp)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (165 * d).toInt()).apply {
                        bottomMargin = (8 * d).toInt()
                    }
                })
                val sinceText = when {
                    pin.isSelf -> "Dein eigener BitMe"
                    pin.friendSince != null && pin.friendSince > 0L -> "Befreundet seit ${formatBerlinDate(pin.friendSince)}"
                    pin.isFriend -> "Befreundet"
                    else -> "Community-Mitglied"
                }
                val distText = when {
                    pin.isSelf -> "Sichtbarkeit: ${if (ghostMode || shareMode == "none") "Nur fuer dich (Geist-Modus)" else if (shareMode == "friends") "Nur Freunde" else "Community"}"
                    pin.distKm != null -> "Entfernung: ca. ${formatDistanceKm(pin.distKm)} (${if (pin.precision == "approx") "ungefaehr" else "genau"})"
                    else -> "Entfernung nur bei gegenseitiger Standort-Freigabe"
                }
                addInfoCard(
                    root,
                    pin.fullName,
                    listOf(
                        "Studio: ${pin.studio.ifBlank { "Kein Studio angegeben" }}",
                        sinceText,
                        distText
                    ),
                    "Quelle: ${if (pin.isSelf) "Eigener BitMe / Standort" else "Cloud (community_map_presence)"} · Stand: ${formatBerlinTime(pin.updatedAt)} Uhr"
                )

                val btnRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                }
                if (pin.isSelf) {
                    btnRow.addView(Button(this).apply {
                        text = "BitMe bearbeiten"
                        setOnClickListener {
                            dlgRef?.dismiss()
                            startActivity(Intent(this@CommunityMapActivity, BitMeEditorActivity::class.java))
                        }
                    })
                    btnRow.addView(Button(this).apply {
                        text = "C.Map-Einstellungen"
                        setOnClickListener {
                            dlgRef?.dismiss()
                            showMapSettingsDialog()
                        }
                    })
                } else {
                    btnRow.addView(Button(this).apply {
                        text = "Nachricht"
                        setOnClickListener {
                            dlgRef?.dismiss()
                            val target = pin.userProfile ?: UserProfile(uid = pin.uid, view_username = pin.fullName, save_username = pin.fullName.lowercase(Locale.ROOT))
                            startActivity(Intent(this@CommunityMapActivity, DirectChatActivity::class.java).apply {
                                putExtra("TARGET_USER", target)
                            })
                        }
                    })
                    btnRow.addView(Button(this).apply {
                        text = "Profil"
                        setOnClickListener {
                            dlgRef?.dismiss()
                            startActivity(Intent(this@CommunityMapActivity, OtherUserProfileActivity::class.java).apply {
                                putExtra("target_uid", pin.uid)
                                putExtra("target_name", pin.fullName)
                            })
                        }
                    })
                }
                root.addView(btnRow)
            }
        )
    }

    private fun showClusterMembersDialog(cluster: CommunityMapCanvasView.MapCluster) {
        val d = resources.displayMetrics.density
        var dlgRef: AlertDialog? = null
        dlgRef = showFixedScrollDialog(
            title = "Freunde an diesem Ort (${cluster.members.size})",
            bodyBuilder = { root ->
                root.addView(TextView(this).apply {
                    text = "Quelle: Cloud (community_map_presence) · Stand: ${formatBerlinTime(if (presenceSyncedAt > 0L) presenceSyncedAt else System.currentTimeMillis())} Uhr"
                    setTextColor(Color.parseColor("#94A3B8"))
                    textSize = 11f
                    setPadding(0, 0, 0, (8 * d).toInt())
                })
                for (m in cluster.members) {
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding((10 * d).toInt(), (8 * d).toInt(), (10 * d).toInt(), (8 * d).toInt())
                        background = GradientDrawable().apply {
                            setColor(Color.parseColor("#1E293B"))
                            cornerRadius = 10f * d
                        }
                        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                            bottomMargin = (7 * d).toInt()
                        }
                        setOnClickListener {
                            dlgRef?.dismiss()
                            showBitMeCommunityCardDialog(m)
                        }
                    }
                    val avBmp = BitMeRenderer.render(m.bitMeProfile.copy(bgStyle = "transparent"), 96, "head", "transparent", true)
                    row.addView(ImageView(this).apply {
                        setImageBitmap(avBmp)
                        layoutParams = LinearLayout.LayoutParams((42 * d).toInt(), (42 * d).toInt()).apply { marginEnd = (10 * d).toInt() }
                    })
                    val dist = m.distKm?.let { " · ca. ${formatDistanceKm(it)}" }.orEmpty()
                    row.addView(TextView(this).apply {
                        text = "${m.fullName}\n${m.studio.ifBlank { "Aktiv" }}$dist"
                        setTextColor(Color.WHITE)
                        textSize = 12.5f
                    })
                    root.addView(row)
                }
            }
        )
    }

    private fun showStudioDetailDialog(pin: CommunityMapCanvasView.MapStudioPin) {
        val brand = CloudContentSyncManager.brandProfile.value
        val effectiveBannerUrl = pin.bannerImageUrl.ifBlank { brand.primaryMediaUrl }
        val d = resources.displayMetrics.density
        var dlgRef: AlertDialog? = null
        dlgRef = showFixedScrollDialog(
            title = pin.displayName,
            bodyBuilder = { root ->
                if (effectiveBannerUrl.isNotBlank()) {
                    val ivBanner = ImageView(this).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            (130 * d).toInt()
                        ).apply { bottomMargin = (10 * d).toInt() }
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        setBackgroundColor(Color.parseColor("#111827"))
                    }
                    CloudMediaLoader.loadBanner(
                        imageView = ivBanner,
                        rawUrl = effectiveBannerUrl,
                        fallbackDrawableRes = R.drawable.logo_fitness_kind,
                        centerCrop = true
                    )
                    root.addView(ivBanner)
                }
                val distLine = pin.distKm?.let { "Entfernung: ca. ${formatDistanceKm(it)}" }
                    ?: "Entfernung sichtbar nach Standort-Freigabe"
                val brandLine = if (brand.shortName.isNotBlank()) "Marke: ${brand.shortName}" else ""
                addInfoCard(
                    root,
                    "Adresse & Oeffnungszeiten",
                    listOfNotNull(
                        brandLine.ifBlank { null },
                        pin.address.ifBlank { brand.address.ifBlank { "Keine Adresse hinterlegt" } },
                        "Oeffnungszeiten: ${pin.openingHours.ifBlank { brand.openingHours.ifBlank { "Siehe Studio" } }}",
                        distLine
                    )
                )
                addInfoCard(
                    root,
                    "Auslastung live: ${pin.occupancy}",
                    listOf("Aktueller Stand direkt aus der Studio-Cloud."),
                    "Quelle: Cloud (studios) · Stand: ${formatBerlinTime(pin.updatedAt)} Uhr"
                )
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                }
                row.addView(Button(this).apply {
                    text = "Check-in"
                    setOnClickListener {
                        focusedStudioKey = pin.key
                        dlgRef?.dismiss()
                        handleCheckInAction()
                    }
                })
                row.addView(Button(this).apply {
                    text = "Route starten"
                    setOnClickListener {
                        dlgRef?.dismiss()
                        openExternalRoute(pin)
                    }
                })
                row.addView(Button(this).apply {
                    text = "Google Maps"
                    setOnClickListener {
                        dlgRef?.dismiss()
                        val url = pin.googleMapsUrl.ifBlank {
                            "https://www.google.com/maps/search/?api=1&query=${Uri.encode(pin.address.ifBlank { pin.displayName })}"
                        }
                        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {}
                    }
                })
                root.addView(row)
            }
        )
    }

    private fun showDiscoverExplainDialog() {
        val count = if (discoverEnabled) discoveredCells.size else 0
        val denom = if (mapCanvas.isGlobeMode()) WORLD_REF_CELLS else DACH_REF_CELLS
        val pct = (count.toDouble() / denom) * 100.0
        val fmt = if (pct == 0.0) "0 %" else if (pct < 0.01) String.format(Locale.GERMANY, "%.4f %%", pct) else String.format(Locale.GERMANY, "%.2f %%", pct)
        var dlgRef: AlertDialog? = null
        dlgRef = showFixedScrollDialog(
            title = "Entdeckt Prozent",
            bodyBuilder = { root ->
                addInfoCard(
                    root,
                    if (discoverEnabled) "$fmt entdeckt ($count Felder)" else "Verlauf deaktiviert (0 %)",
                    listOf(
                        "Zaehlgrundlage: Jedes eindeutig besuchte oder erkundete 2-km-Rasterfeld zaehlt genau einmal.",
                        "Bezugsgroesse: ${if (mapCanvas.isGlobeMode()) "Erde Landflaeche (12.750.000 Felder)" else "Region DACH (12.500 Felder)"}. Kein Fake-Prozent."
                    ),
                    "Quelle: ${if (discoverEnabled) "Eigener Opt-in-Verlauf (private_map)" else "Ausgeschaltet"} · Stand: ${formatBerlinTime(System.currentTimeMillis())} Uhr"
                )
                val sw = SwitchCompat(this).apply {
                    text = "Entdeckt Prozent aktivieren"
                    setTextColor(Color.WHITE)
                    isChecked = discoverEnabled
                    setOnCheckedChangeListener { _, isChecked ->
                        discoverEnabled = isChecked
                        if (isChecked && ownLat != null && ownLng != null) recordDiscoveredCell(ownLat!!, ownLng!!)
                        persistSettings()
                        updateDiscoverPill()
                    }
                }
                root.addView(sw)
                root.addView(Button(this).apply {
                    text = "Verlauf loeschen"
                    setOnClickListener {
                        discoveredCells.clear()
                        persistSettings()
                        updateDiscoverPill()
                        Toast.makeText(this@CommunityMapActivity, "Entdeckt-Verlauf geloescht.", Toast.LENGTH_SHORT).show()
                        dlgRef?.dismiss()
                    }
                })
            }
        )
    }

    private fun showQuickLayersDialog() {
        val d = resources.displayMetrics.density
        showFixedScrollDialog(
            title = "Karten-Ebenen",
            bodyBuilder = { root ->
                fun addSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
                    root.addView(SwitchCompat(this).apply {
                        text = label
                        setTextColor(Color.WHITE)
                        textSize = 14f
                        isChecked = checked
                        thumbDrawable = ContextCompat.getDrawable(this@CommunityMapActivity, R.drawable.custom_switch_thumb_red_green)
                        trackDrawable = ContextCompat.getDrawable(this@CommunityMapActivity, R.drawable.custom_switch_track_gray)
                        setPadding(0, (10 * d).toInt(), 0, (10 * d).toInt())
                        setOnCheckedChangeListener { _, isChecked ->
                            onChange(isChecked)
                            persistSettings()
                            updateMetaAndButtons()
                            pushMapData()
                        }
                    })
                }
                addSwitch("Wetter-Ebene (Open-Meteo Live & Animation)", layerWeather) {
                    layerWeather = it
                    mapCanvas.showWeather = it
                    scheduleWeatherFetch(immediate = true)
                }
                if (!isStudiosMode) {
                    addSwitch("Heatmap-Ebene (anonymisiert ab $MIN_HEATMAP_GROUP Pers.)", layerHeatmap) {
                        layerHeatmap = it
                        mapCanvas.showHeatmap = it
                    }
                }
                addSwitch("Studios-Ebene (über Heatmap sichtbar)", layerStudios) {
                    layerStudios = it
                    mapCanvas.showStudios = it
                }
                if (!isStudiosMode) {
                    addSwitch("Freunde-Ebene (freigegebene BitMes)", layerFriends) {
                        layerFriends = it
                        mapCanvas.showFriends = it
                    }
                }
            }
        )
    }

    /**
     * Aufgabe 9: Das Menue in der C.Map enthaelt ausschliesslich C.Map-Einstellungen
     * (kein allgemeines App-, Profil- oder Trainingsmenue!). Zurueck landet exakt auf gleicher Position & Zoomstufe.
     */
    private fun showMapSettingsDialog() {
        val d = resources.displayMetrics.density
        var dlgRef: AlertDialog? = null
        dlgRef = showFixedScrollDialog(
            title = "C.Map-Einstellungen",
            bodyBuilder = { root ->
                // 1. Standort-Freigabe
                addInfoCard(
                    root,
                    "Standort-Freigabe (Standard: Niemand)",
                    listOf("Mitarbeiter sehen keine privaten Kundenstandorte, nur die anonymisierte Heatmap ab $MIN_HEATMAP_GROUP Personen.")
                )
                val shareRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                listOf("none" to "Niemand", "friends" to "Freunde", "community" to "Community").forEach { (key, lbl) ->
                    shareRow.addView(Button(this).apply {
                        text = if (shareMode == key) "[ $lbl ]" else lbl
                        textSize = 11f
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        setOnClickListener {
                            if (key != "none" && consentAcceptedAt <= 0L) {
                                dlgRef?.dismiss()
                                showPrivacyConsentDialog(key) {
                                    shareMode = key
                                    ghostMode = false
                                    persistSettings()
                                    if (hasLocationPermission()) fetchOwnLocation(false) else requestLocationPermissionsSafe()
                                    syncOwnPresenceToCloud()
                                    updateMetaAndButtons()
                                    pushMapData()
                                }
                                return@setOnClickListener
                            }
                            shareMode = key
                            ghostMode = key == "none"
                            persistSettings()
                            if (key != "none" && !hasLocationPermission()) requestLocationPermissionsSafe()
                            syncOwnPresenceToCloud()
                            updateMetaAndButtons()
                            pushMapData()
                            dlgRef?.dismiss()
                            showMapSettingsDialog()
                        }
                    })
                }
                root.addView(shareRow)

                // 2. Genauigkeit
                root.addView(TextView(this).apply {
                    text = "Standort-Genauigkeit: Ungefähr rundet auf ca. 200 m (empfohlen), Genau zeigt deine exakte Position für freigegebene Kontakte."
                    textSize = 11.5f
                    setTextColor(Color.parseColor("#CBD5E1"))
                    setPadding(0, (8 * d).toInt(), 0, (4 * d).toInt())
                })
                val precRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, (2 * d).toInt(), 0, (8 * d).toInt())
                }
                listOf("approx" to "Ungefähr (empf.)", "exact" to "Genau").forEach { (key, lbl) ->
                    precRow.addView(Button(this).apply {
                        text = if (precision == key) "[ $lbl ]" else lbl
                        textSize = 11f
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        setOnClickListener {
                            precision = key
                            persistSettings()
                            syncOwnPresenceToCloud()
                            dlgRef?.dismiss()
                            showMapSettingsDialog()
                        }
                    })
                }
                root.addView(precRow)

                // 3. Geist-Modus, Ebenen, Entdeckt, Benachrichtigungen — jede Einstellung mit 1-Satz-Erklaerung
                fun addToggle(title: String, helpSentence: String, checked: Boolean, onChange: (Boolean) -> Unit) {
                    val box = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(0, (6 * d).toInt(), 0, (6 * d).toInt())
                    }
                    box.addView(SwitchCompat(this).apply {
                        text = title
                        setTextColor(Color.WHITE)
                        isChecked = checked
                        setOnCheckedChangeListener { _, isChecked ->
                            onChange(isChecked)
                            persistSettings()
                            updateMetaAndButtons()
                            updateDiscoverPill()
                            pushMapData()
                        }
                    })
                    box.addView(TextView(this).apply {
                        text = helpSentence
                        textSize = 11f
                        setTextColor(Color.parseColor("#94A3B8"))
                        setPadding(0, (2 * d).toInt(), 0, 0)
                    })
                    root.addView(box)
                }

                addToggle(
                    "Geist-Modus (sofort pausieren)",
                    "Verbirgt deinen Standort sofort vor allen anderen; du selbst siehst dein BitMe weiterhin.",
                    ghostMode || shareMode == "none"
                ) {
                    ghostMode = it
                    if (!it && shareMode == "none") shareMode = "friends"
                    syncOwnPresenceToCloud()
                }
                addToggle(
                    "Ebene: Wetter (Open-Meteo)",
                    "Blendet Live-Temperatur und dezente Wetter-Animationen am Kartenausschnitt ein oder aus.",
                    layerWeather
                ) {
                    layerWeather = it
                    mapCanvas.showWeather = it
                    scheduleWeatherFetch(immediate = true)
                }
                addToggle(
                    "Ebene: Heatmap (anonymisiert ab $MIN_HEATMAP_GROUP)",
                    "Zeigt nur anonyme Aktivitäts-Zonen ab $MIN_HEATMAP_GROUP Personen — niemals einzelne Nutzer.",
                    layerHeatmap
                ) {
                    layerHeatmap = it
                    mapCanvas.showHeatmap = it
                }
                addToggle(
                    "Ebene: Studios",
                    "Zeigt alle Cloud-Studios mit Live-Auslastung, Öffnungszeiten und Route über der Heatmap.",
                    layerStudios
                ) {
                    layerStudios = it
                    mapCanvas.showStudios = it
                }
                addToggle(
                    "Ebene: Freunde",
                    "Zeigt BitMe-Avatare von Freunden, die ihren Standort aktiv für dich freigegeben haben.",
                    layerFriends
                ) {
                    layerFriends = it
                    mapCanvas.showFriends = it
                }
                addToggle(
                    "Entdeckt Prozent (Verlauf)",
                    "Zählt optional deine eindeutig besuchten 2-km-Kartenfelder; jederzeit löschbar.",
                    discoverEnabled
                ) {
                    discoverEnabled = it
                    if (it && ownLat != null && ownLng != null) recordDiscoveredCell(ownLat!!, ownLng!!)
                }
                addToggle(
                    "Benachrichtigungen zur Map",
                    "Informiert dich optional bei neuen Map-Hinweisen; verlangt nur bei Aktivierung die System-Erlaubnis.",
                    mapNotifications
                ) {
                    mapNotifications = it
                    if (it && Build.VERSION.SDK_INT >= 33 &&
                        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        requestOtherPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                // 4. Berechtigungen mit echtem Status + Zeitpunkt + "Einstellungen oeffnen"
                val nowLbl = formatBerlinTime(System.currentTimeMillis())
                val locState = when {
                    hasLocationPermission() -> "Erlaubt"
                    isPermissionPermanentlyDenied(Manifest.permission.ACCESS_FINE_LOCATION, "perm_asked_location") -> "Dauerhaft verweigert"
                    else -> "Nicht freigegeben"
                }
                val notifState = if (Build.VERSION.SDK_INT < 33 ||
                    ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                ) "Erlaubt" else "Nicht freigegeben"
                val camState = if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    "Erlaubt"
                } else "Nicht freigegeben"
                val photoState = if (BuildConfig.IS_PLAY_STORE_BUILD) {
                    "System-Fotoauswahl (kein Dauerzugriff nötig)"
                } else {
                    val mediaPerm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
                    if (ContextCompat.checkSelfPermission(this, mediaPerm) == PackageManager.PERMISSION_GRANTED) {
                        "Erlaubt"
                    } else "Nicht freigegeben"
                }

                addInfoCard(
                    root,
                    "Berechtigungen (Live-Status)",
                    listOf(
                        "Standort: $locState",
                        "Benachrichtigungen: $notifState",
                        "Kamera (Selfie / BitMe): $camState",
                        "Fotos / Medien: $photoState"
                    ),
                    "Quelle: Android System-Berechtigungen · Stand: $nowLbl Uhr"
                )
                val mapCfg = CloudContentSyncManager.mapConfig.value
                val mapApiOk = mapCfg.apiKey.isNotBlank() && apiKeyError.isBlank()
                addInfoCard(
                    root,
                    "Karten-API Status (${mapCfg.providerLabel})",
                    listOf(
                        when {
                            mapApiOk -> "Aktiv — Cloud-Karten-Key hinterlegt, Kartenkacheln werden live geladen (© CARTO · © OpenStreetMap)."
                            mapCfg.apiKey.isNotBlank() -> "Cloud-Karten-Key hinterlegt (${mapCfg.apiKeyMasked.ifBlank { "aktiv" }}) — OpenStreetMap-Fallback aktiv, falls CARTO gerade blockiert."
                            !mapCfg.isLoadedFromCloud -> "Cloud-Konfiguration wird geladen…"
                            else -> "Kein CARTO-Key hinterlegt — freie OpenStreetMap-Kartenansicht aktiv."
                        }
                    ),
                    "Quelle: ${mapCfg.source} · Stand: ${formatBerlinTime(if (mapCfg.lastTestedAt > 0L) mapCfg.lastTestedAt else mapCfg.updatedAt)} Uhr"
                )
                root.addView(Button(this).apply {
                    text = "Einstellungen oeffnen"
                    setOnClickListener { openAppSettings() }
                })
            },
            negativeText = "Zurueck zur Karte"
        )
    }

    // =========================================================================
    // CHECK-IN, STUDIOS AUSWAEHLEN, ROUTE & FAVORIT (bestehende Logik bewahrt)
    // =========================================================================
    private fun openExternalRoute(pin: CommunityMapCanvasView.MapStudioPin) {
        val gmmUri = Uri.parse("google.navigation:q=${pin.lat},${pin.lng}&mode=d")
        val mapIntent = Intent(Intent.ACTION_VIEW, gmmUri).apply { setPackage("com.google.android.apps.maps") }
        if (mapIntent.resolveActivity(packageManager) != null) {
            startActivity(mapIntent)
        } else {
            val webUrl = "https://www.google.com/maps/dir/?api=1&destination=${pin.lat},${pin.lng}"
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(webUrl))) } catch (_: Exception) {}
        }
    }

    private fun focusStudioFromStrip(entry: StudioStripEntry) {
        focusedStudioKey = entry.key
        mapCanvas.focusedStudioKey = entry.key
        studioStripAdapter.setFocusedKey(focusedStudioKey)
        layerStudios = true
        mapCanvas.showStudios = true
        if (entry.lat != 0.0 || entry.lng != 0.0) {
            mapCanvas.setCamera(entry.lat, entry.lng, 14.5, notify = true)
        }
        updateMetaAndButtons()
    }

    private fun scrollStripToStudioKey(studioKey: String) {
        val idx = displayedSelectedStudios.indexOfFirst { it.key == studioKey }
        if (idx >= 0) {
            focusedStudioKey = studioKey
            studioStripAdapter.setFocusedKey(focusedStudioKey)
            rvSelectedStudiosStrip.smoothScrollToPosition(idx)
            updateMetaAndButtons()
        }
    }

    private fun setFavoriteStudio(entry: StudioStripEntry) {
        lifecycleScope.launch(Dispatchers.IO) {
            var targetId = entry.entityId
            if (targetId == 0) {
                val existing = dbLocal.studioDao().getAllStudios().firstOrNull { normalizeStudioKey(it.name) == entry.key }
                targetId = existing?.id ?: run {
                    dbLocal.studioDao().insertStudio(
                        StudioEntity(
                            name = entry.shortName,
                            address = entry.address,
                            latitude = entry.lat,
                            longitude = entry.lng,
                            phone = entry.phone,
                            reviewUrl = entry.reviewUrl,
                            occupancy = entry.occupancy,
                            isFavorite = false
                        )
                    )
                    dbLocal.studioDao().getAllStudios().firstOrNull { normalizeStudioKey(it.name) == entry.key }?.id ?: 0
                }
            }
            if (targetId != 0) {
                dbLocal.studioDao().clearAllFavorites()
                dbLocal.studioDao().setFavorite(targetId)
                syncUserStudiosToCloud(favoriteName = entry.shortName)
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@CommunityMapActivity, "${entry.shortName} als Favorit gesetzt.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private suspend fun syncUserStudiosToCloud(favoriteName: String? = null) {
        try {
            val currentUser = dbLocal.userDao().getCurrentUser() ?: return
            val docId = currentUser.uid.ifEmpty { currentUser.username.lowercase().trim() }
            if (docId.isBlank()) return
            val allNames = dbLocal.studioDao().getAllStudios().map { it.name }
            val payload = hashMapOf<String, Any>("studios" to allNames)
            if (!favoriteName.isNullOrBlank()) payload["favoriteStudio"] = favoriteName
            dbFirestore.collection("users").document(docId).update(payload)
        } catch (_: Exception) {}
    }

    private fun getMergedStudioCatalog(): List<GymLocation> {
        val byKey = LinkedHashMap<String, GymLocation>()
        for (gym in cloudCatalogStudios) {
            val key = normalizeStudioKey(gym.shortName)
            if (key.isNotBlank()) byKey[key] = gym
        }
        for (st in savedStudios) {
            val key = normalizeStudioKey(st.name)
            if (key.isBlank() || byKey.containsKey(key)) continue
            byKey[key] = GymLocation(
                name = st.name,
                shortName = st.name,
                address = st.address,
                lat = st.latitude,
                lng = st.longitude,
                phone = st.phone,
                occupancy = st.occupancy.ifBlank { "gut besucht" },
                reviewUrl = st.reviewUrl
            )
        }
        return byKey.values.sortedBy { it.shortName.lowercase(Locale.GERMAN) }
    }

    private fun showManageStudiosDialog() {
        val d = resources.displayMetrics.density
        val savedKeys = savedStudios.map { normalizeStudioKey(it.name) }.toSet()
        val checkBoxes = mutableListOf<Pair<GymLocation, CheckBox>>()
        val catalogStudios = getMergedStudioCatalog()

        showFixedScrollDialog(
            title = "Studios auswählen",
            bodyBuilder = { root ->
                if (catalogStudios.isEmpty()) {
                    addInfoCard(root, "Keine Studios in der Cloud", listOf("Sobald ein Standort im Studiomanager hinzugefügt wird, erscheint er hier automatisch."))
                } else {
                    val cbTint = ColorStateList(
                        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                        intArrayOf(
                            ContextCompat.getColor(this@CommunityMapActivity, R.color.selected_red),
                            Color.parseColor("#94A3B8")
                        )
                    )
                    for (gym in catalogStudios) {
                        val key = normalizeStudioKey(gym.shortName)
                        val cb = CheckBox(this).apply {
                            text = if (gym.address.isNotBlank()) "${gym.name}\n${gym.address}" else gym.name
                            setTextColor(Color.WHITE)
                            textSize = 13.5f
                            buttonTintList = cbTint
                            isChecked = savedKeys.isEmpty() || key in savedKeys
                            setPadding((8 * d).toInt(), (10 * d).toInt(), (6 * d).toInt(), (10 * d).toInt())
                        }
                        checkBoxes.add(gym to cb)
                        root.addView(cb)
                    }
                }
            },
            positiveText = "Speichern",
            onPositive = {
                if (checkBoxes.isEmpty()) return@showFixedScrollDialog
                lifecycleScope.launch(Dispatchers.IO) {
                    val existing = dbLocal.studioDao().getAllStudios()
                    val existingByKey = existing.associateBy { normalizeStudioKey(it.name) }
                    for ((gym, cb) in checkBoxes) {
                        val key = normalizeStudioKey(gym.shortName)
                        val match = existingByKey[key]
                        if (cb.isChecked && match == null) {
                            dbLocal.studioDao().insertStudio(
                                StudioEntity(
                                    name = gym.shortName,
                                    address = gym.address,
                                    latitude = gym.lat,
                                    longitude = gym.lng,
                                    phone = gym.phone,
                                    reviewUrl = gym.reviewUrl
                                )
                            )
                        } else if (!cb.isChecked && match != null) {
                            dbLocal.studioDao().deleteStudio(match.id)
                        }
                    }
                    syncUserStudiosToCloud()
                }
            },
            negativeText = "Abbrechen"
        )
    }

    private fun refreshActiveCheckIn() {
        lifecycleScope.launch {
            activeCheckIn = dbLocal.checkInDao().getActiveCheckIn()
            updateMetaAndButtons()
        }
    }

    private fun handleCheckInAction() {
        val qrSheet = QrCheckInBottomSheet()
        qrSheet.show(supportFragmentManager, "QrCheckInBottomSheet")
        lifecycleScope.launch {
            if (activeCheckIn == null) {
                val focused = displayedSelectedStudios.firstOrNull { it.key == focusedStudioKey }
                val favorite = dbLocal.studioDao().getFavoriteStudio()
                val targetName = focused?.shortName ?: favorite?.name ?: cloudCatalogStudios.firstOrNull()?.shortName
                if (targetName.isNullOrBlank()) {
                    Toast.makeText(this@CommunityMapActivity, "Noch kein Studio in der Cloud hinterlegt.", Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val now = System.currentTimeMillis()
                dbLocal.checkInDao().insert(CheckInEntity(studioName = targetName, timestampIn = now))
                activeCheckIn = dbLocal.checkInDao().getActiveCheckIn()
                try {
                    val currentUser = dbLocal.userDao().getCurrentUser()
                    if (currentUser != null) {
                        val docId = currentUser.uid.ifEmpty { currentUser.username.lowercase().trim() }
                        if (docId.isNotBlank()) {
                            dbFirestore.collection("users").document(docId)
                                .update(mapOf("lastCheckIn" to now, "currentStudio" to targetName))
                        }
                    }
                } catch (_: Exception) {}
                Toast.makeText(this@CommunityMapActivity, "Eingecheckt in: $targetName", Toast.LENGTH_SHORT).show()
            } else {
                activeCheckIn?.let { ci ->
                    dbLocal.checkInDao().update(ci.copy(timestampOut = System.currentTimeMillis()))
                    activeCheckIn = null
                    try {
                        val currentUser = dbLocal.userDao().getCurrentUser()
                        if (currentUser != null) {
                            val docId = currentUser.uid.ifEmpty { currentUser.username.lowercase().trim() }
                            if (docId.isNotBlank()) dbFirestore.collection("users").document(docId).update("currentStudio", "")
                        }
                    } catch (_: Exception) {}
                    Toast.makeText(this@CommunityMapActivity, "Ausgecheckt aus ${ci.studioName}. Gut gemacht!", Toast.LENGTH_SHORT).show()
                }
            }
            studiosSyncedAt = System.currentTimeMillis()
            updateMetaAndButtons()
        }
    }

    // =========================================================================
    // HILFSFUNKTIONEN & ADAPTER
    // =========================================================================
    private fun normalizeStudioKey(raw: String): String = raw.trim()
        .lowercase(Locale.GERMAN)
        .replace("fitnessking ", "")
        .replace("fitnessqueen ", "")
        .replace("fitnesskind ", "")
        .trim()

    private fun formatBerlinTime(ts: Long): String {
        val safe = if (ts > 0L) ts else System.currentTimeMillis()
        val fmt = SimpleDateFormat("HH:mm", Locale.GERMANY)
        fmt.timeZone = berlinTz
        return fmt.format(Date(safe))
    }

    private fun formatBerlinDate(ts: Long): String {
        val fmt = SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY)
        fmt.timeZone = berlinTz
        return fmt.format(Date(ts))
    }

    private fun haversineKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2) * sin(dLng / 2)
        return r * 2.0 * atan2(sqrt(a), sqrt(1.0 - a))
    }

    private fun formatDistanceKm(km: Double): String {
        if (km < 1.0) return "${max(50, ((km * 20.0).roundToInt() * 50))} m"
        if (km < 10.0) return String.format(Locale.GERMANY, "%.1f km", km)
        return "${km.roundToInt()} km"
    }

    private inner class SelectedStudioStripAdapter(
        private val onCardClick: (StudioStripEntry) -> Unit,
        private val onFavClick: (StudioStripEntry) -> Unit
    ) : RecyclerView.Adapter<SelectedStudioStripAdapter.VH>() {

        private var items: List<StudioStripEntry> = emptyList()
        private var activeKey: String = ""

        fun submit(newItems: List<StudioStripEntry>, focusedKey: String) {
            items = newItems
            activeKey = focusedKey
            notifyDataSetChanged()
        }

        fun setFocusedKey(key: String) {
            activeKey = key
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_studio_map_card, parent, false)
            return VH(v)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            val density = holder.itemView.resources.displayMetrics.density
            val isSelected = item.key == activeKey

            holder.card.background = GradientDrawable().apply {
                setColor(Color.parseColor(if (isSelected) "#261418" else "#16161E"))
                cornerRadius = 14f * density
                setStroke((if (isSelected) 2 * density else 1 * density).toInt(), Color.parseColor(if (isSelected) "#DC2626" else "#333344"))
            }
            holder.tvName.text = item.displayName
            holder.tvAddress.text = item.address
            holder.tvFavBadge.visibility = if (item.isFavorite) View.VISIBLE else View.GONE
            holder.btnFav.setColorFilter(Color.parseColor(if (item.isFavorite) "#FACC15" else "#9CA3AF"))

            val occLower = item.occupancy.lowercase(Locale.GERMAN)
            val (occColor, fillRatio) = when {
                occLower.contains("wenig") || occLower.contains("gering") || occLower.contains("leer") -> Color.parseColor("#22C55E") to 0.25f
                occLower.contains("stark") || occLower.contains("hoch") -> Color.parseColor("#F97316") to 0.80f
                occLower.contains("voll") || occLower.contains("ausgelastet") -> Color.parseColor("#EF4444") to 1.0f
                else -> Color.parseColor("#EAB308") to 0.50f
            }
            holder.tvOccStatus.text = item.occupancy
            holder.viewOccBar.setBackgroundColor(occColor)
            val lp = holder.viewOccBar.layoutParams
            lp.width = ((56f * density) * fillRatio).toInt().coerceAtLeast((10 * density).toInt())
            holder.viewOccBar.layoutParams = lp

            holder.card.setOnClickListener { onCardClick(item) }
            holder.btnFav.setOnClickListener { onFavClick(item) }
        }

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val card: LinearLayout = v.findViewById(R.id.cardStudioMapItem)
            val tvName: TextView = v.findViewById(R.id.tvStudioMapName)
            val tvFavBadge: TextView = v.findViewById(R.id.tvStudioMapFavBadge)
            val btnFav: ImageButton = v.findViewById(R.id.btnStudioMapFav)
            val tvAddress: TextView = v.findViewById(R.id.tvStudioMapAddress)
            val viewOccBar: View = v.findViewById(R.id.viewStudioMapOccBar)
            val tvOccStatus: TextView = v.findViewById(R.id.tvStudioMapOccStatus)
        }
    }

    // Nach Rueckkehr aus Einstellungen oder BitMeEditorActivity SOFORT neu pruefen & aktualisieren!
    override fun onResume() {
        super.onResume()
        updatePermissionBanner()
        if (hasLocationPermission()) {
            fetchOwnLocation(centerCamera = false)
        }
        mapCanvas.clearBitMeCache()
        pushMapData()
        refreshActiveCheckIn()
    }

    override fun onDestroy() {
        weatherDebounceRunnable?.let { mainHandler.removeCallbacks(it) }
        studiosListenerReg?.remove()
        ownUserListenerReg?.remove()
        friendshipsListenerReg?.remove()
        friendsPresenceListenerReg?.remove()
        communityPresenceListenerReg?.remove()
        heatmapListenerReg?.remove()
        mapCanvas.destroyView()
        super.onDestroy()
    }
}