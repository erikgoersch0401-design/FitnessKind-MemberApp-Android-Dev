package com.example.fitnesskindv6

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.firebase.Firebase
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class CommunityMapActivity : AppCompatActivity(), OnMapReadyCallback {

    companion object {
        const val EXTRA_MAP_MODE = "extra_map_mode"
        const val MODE_COMMUNITY = "community"
        const val MODE_STUDIOS = "studios"
    }

    private lateinit var mapView: MapView
    private var googleMap: GoogleMap? = null
    private val dbLocal by lazy { AppDatabase.getDatabase(this) }
    private val dbFirestore = Firebase.firestore
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var compassView: CompassView
    private lateinit var layoutRouteInfo: View
    private lateinit var tvRouteInstructions: TextView
    private lateinit var layoutRouteButtons: View
    private lateinit var btnRouteYes: android.widget.Button
    private lateinit var btnRouteNo: android.widget.Button
    private lateinit var btnBuilding: ImageButton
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
    private lateinit var tvMapStatusMeta: TextView
    private lateinit var tvMapListenerError: TextView

    private val friendsList = mutableListOf<UserProfile>()
    private var friendsListenerReg: ListenerRegistration? = null

    private var isStudiosMode = false
    private var isStudiosVisible = false
    private var isRoutePlannerActive = false
    private var selectedTargetStudio: GymLocation? = null
    private var activeCheckIn: CheckInEntity? = null
    private var focusedStudioKey: String = ""
    private var studiosSyncedAt: Long = System.currentTimeMillis()
    private var mapListenerError: String = ""

    private var savedStudios: List<StudioEntity> = emptyList()
    private var cloudCatalogStudios: List<GymLocation> = emptyList()
    private var studiosCatalogListenerReg: ListenerRegistration? = null
    private var displayedSelectedStudios: List<StudioStripEntry> = emptyList()
    private lateinit var studioStripAdapter: SelectedStudioStripAdapter

    private val studioMarkers = mutableListOf<Marker>()
    private val markerByStudioKey = mutableMapOf<String, Marker>()
    private var myLocationMarker: Marker? = null

    private val berlinTz: TimeZone = TimeZone.getTimeZone("Europe/Berlin")

    data class GymLocation(
        val name: String,
        val shortName: String,
        val address: String,
        val latLng: LatLng,
        val phone: String = "",
        val reviewUrl: String = ""
    )

    data class StudioStripEntry(
        val key: String,
        val entityId: Int,
        val displayName: String,
        val shortName: String,
        val address: String,
        val latLng: LatLng,
        val isFavorite: Boolean,
        val isSavedInRoom: Boolean,
        val occupancy: String,
        val phone: String,
        val reviewUrl: String
    )

    private val gymLocations = listOf(
        GymLocation("FitnessKing Bergheim", "Bergheim", "Fischbachstraße 31, 50127 Bergheim", LatLng(50.9575, 6.6570), "02271 7552597", "https://www.google.com/maps/place/FitnessKing+Bergheim/@50.9342676,6.6975376,438m/data=!3m2!1e3!5s0x47bf3891f62c1a87:0x802a21564c2f7cea!4m8!3m7!1s0x47bf3891ec0036b9:0x24c88e02e4df2743!8m2!3d50.9342676!4d6.7001125!9m1!1b1!16s%2Fg%2F1tgpm4pl?hl=de-DE&entry=ttu&g_ep=EgoyMDI2MDUxMC4wIKXMDSoASAFQAw%3D%3D"),
        GymLocation("FitnessKing Euskirchen", "Euskirchen", "Roitzheimer Straße 190, 53879 Euskirchen", LatLng(50.6558, 6.8045), "02251 7747122", "https://www.google.com/maps/place/FitnessKing+Euskirchen/@50.6515676,6.7995029,440m/data=!3m1!1e3!4m8!3m7!1s0x47bf101c17463a0f:0x63626e5d3fe46462!8m2!3d50.6515676!4d6.8020778!9m1!1b1!16s%2Fg%2F1tdn_ll9?hl=de-DE&entry=ttu&g_ep=EgoyMDI2MDUxMC4wIKXMDSoASAFQAw%3D%3D"),
        GymLocation("FitnessKing Lohmar", "Lohmar", "Walterscheid-Müller-Straße 14, 53797 Lohmar", LatLng(50.8406, 7.2110), "02246 9499606", "https://www.google.com/maps/place/FitnessKing+Euskirchen/@50.6515676,6.7995029,440m/data=!3m1!1e3!4m8!3m7!1s0x47bf101c17463a0f:0x63626e5d3fe46462!8m2!3d50.6515676!4d6.8020778!9m1!1b1!16s%2Fg%2F1tdn_ll9?hl=de-DE&entry=ttu&g_ep=EgoyMDI2MDUxMC4wIKXMDSoASAFQAw%3D%3D"),
        GymLocation("FitnessKing Bendorf", "Bendorf", "Dr.-Otto-Siedlung 50, 56170 Bendorf", LatLng(50.4137, 7.5866), "02622 9222903", "https://www.google.com/maps/place/FitnessKing+Bendorf/@50.4131011,7.5791959,442m/data=!3m1!1e3!4m8!3m7!1s0x47be62b821463935:0x85daed50c8c3924b!8m2!3d50.4131011!4d7.5817708!9m1!1b1!16s%2Fg%2F11gbgx0qr0?hl=de-DE&entry=ttu&g_ep=EgoyMDI2MDUxMC4wIKXMDSoASAFQAw%3D%3D"),
        GymLocation("FitnessQueen Koblenz", "Koblenz", "Moselring 23, 56070 Koblenz (FitnessQueen)", LatLng(50.3606, 7.5878), "02622 9222903", "https://www.google.com/maps/place/FitnessKing+Koblenz/@50.3591347,7.5856997,443m/data=!3m2!1e3!5s0x47be7cae014c0f0d:0xc22503a9d4209dff!4m24!1m15!4m14!1m6!1m2!1s0x47be7cae019fde0d:0xab4b230176d78281!2sFitnessKing+Koblenz,+Moselring+23,+56073+Koblenz!2m2!1d7.5878823!2d50.3591345!1m6!1m2!1s0x47be7cae019fde0d:0xab4b230176d78281!2sFitnessKing+Koblenz,+Moselring+23,+56073+Koblenz!2m2!1d7.5878823!2d50.3591345!3m7!1s0x47be7cae019fde0d:0xab4b230176d78281!8m2!3d50.3591178!4d7.5878206!9m1!1b1!16s%2Fg%2F11c1qj3p2n?hl=de-DE&entry=ttu&g_ep=EgoyMDI2MDUxMC4wIKXMDSoASAFQAw%3D%3D"),
        GymLocation("FitnessKing Mülheim-Kärlich", "Mülheim-Kärlich", "Industriestraße 4, 56218 Mülheim-Kärlich", LatLng(50.3846, 7.5357), "0261 92166950", "https://www.google.com/maps/place/FitnessKing+M%C3%BClheim-K%C3%A4rlich/@50.3947073,7.5332016,443m/data=!3m1!1e3!4m8!3m7!1s0x47be625516df2725:0xe8d44d33ca03f43a!8m2!3d50.3947073!4d7.5357765!9m1!1b1!16s%2Fg%2F11c1tsvn02?hl=de-DE&entry=ttu&g_ep=EgoyMDI2MDUxMC4wIKXMDSoASAFQAw%3D%3D"),
        GymLocation("FitnessKing Groß-Gerau / Büttelborn", "Groß-Gerau / Büttelborn", "Helvetia Straße 5, 64521 Groß-Gerau", LatLng(49.9142, 8.5134), "06152 1871719", "https://www.google.com/maps/place/FitnessKing+Gro%C3%9F-Gerau+%2F+B%C3%BCttelborn/@49.9096373,8.4958002,447m/data=!3m2!1e3!5s0x47bd9d7e45210f03:0x9967d64af355cb72!4m8!3m7!1s0x47bd9d7e18f75d33:0xd8cc66097ac950c5!8m2!3d49.9096373!4d8.4983751!9m1!1b1!16s%2Fg%2F11c6127hk0?hl=de-DE&entry=ttu&g_ep=EgoyMDI2MDUxMC4wIKXMDSoASAFQAw%3D%3D")
    )

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            enableMyLocation()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_community_map)

        isStudiosMode = intent.getStringExtra(EXTRA_MAP_MODE) == MODE_STUDIOS
        if (isStudiosMode) {
            isStudiosVisible = true
        }

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        CloudContentSyncManager.startRealtimeSync(this)

        mapView = findViewById(R.id.communityMapView)
        val btnBack = findViewById<ImageButton>(R.id.btnBack)
        val btnMenu = findViewById<ImageButton>(R.id.btnMenu)
        val btnCenterLocation = findViewById<ImageButton>(R.id.btnCenterLocation)
        compassView = findViewById(R.id.btnCompass)
        btnBuilding = findViewById(R.id.btnBuilding)
        val btnRoutePlanner = findViewById<ImageButton>(R.id.btnRoutePlanner)
        btnCheckInMap = findViewById(R.id.btnCheckInMap)
        val btnOpenBitMe3D = findViewById<ImageButton>(R.id.btnOpenBitMe3D)
        layoutRouteInfo = findViewById(R.id.layoutRouteInfo)
        tvRouteInstructions = findViewById(R.id.tvRouteInstructions)
        layoutRouteButtons = findViewById(R.id.layoutRouteButtons)
        btnRouteYes = findViewById(R.id.btnRouteYes)
        btnRouteNo = findViewById(R.id.btnRouteNo)
        rvFriendAvatars = findViewById(R.id.rvFriendAvatars)
        llSelectedStudiosStripWrap = findViewById(R.id.llSelectedStudiosStripWrap)
        tvStudiosStripHeader = findViewById(R.id.tvStudiosStripHeader)
        btnManageStudiosStrip = findViewById(R.id.btnManageStudiosStrip)
        rvSelectedStudiosStrip = findViewById(R.id.rvSelectedStudiosStrip)
        llStudiosTaskbarContent = findViewById(R.id.llStudiosTaskbarContent)
        tvMapCheckInStatus = findViewById(R.id.tvMapCheckInStatus)
        tvMapTaskbarSub = findViewById(R.id.tvMapTaskbarSub)
        tvMapStatusMeta = findViewById(R.id.tvMapStatusMeta)
        tvMapListenerError = findViewById(R.id.tvMapListenerError)

        // Modus-spezifische Sichtbarkeit (Community Map bleibt unverändert, Home-Studios nutzt exakt dieselbe Map + Studio-Leiste)
        if (isStudiosMode) {
            btnBuilding.setBackgroundResource(R.drawable.bg_circle_green_border)
            llSelectedStudiosStripWrap.visibility = View.VISIBLE
            rvFriendAvatars.visibility = View.GONE
            llStudiosTaskbarContent.visibility = View.VISIBLE
            tvMapStatusMeta.visibility = View.VISIBLE
        } else {
            btnBuilding.setBackgroundResource(R.drawable.bg_circle_red_border)
            llSelectedStudiosStripWrap.visibility = View.GONE
            rvFriendAvatars.visibility = View.VISIBLE
            llStudiosTaskbarContent.visibility = View.GONE
            tvMapStatusMeta.visibility = View.GONE
        }

        friendAvatarAdapter = FriendAvatarAdapter(friendsList) { friend ->
            val lat = friend.latitude
            val lon = friend.longitude
            if (lat != null && lon != null) {
                googleMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(lat, lon), 17f))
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

        btnBack.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        compassView.setOnClickListener {
            googleMap?.let { map ->
                val currentCamera = map.cameraPosition
                val newCamera = com.google.android.gms.maps.model.CameraPosition.builder(currentCamera)
                    .bearing(0f)
                    .tilt(0f)
                    .build()
                map.animateCamera(CameraUpdateFactory.newCameraPosition(newCamera))
            }
        }

        btnMenu.setOnClickListener {
            MenuHelper.showMainMenu(this, requestPermissionLauncher, requestPermissionLauncher)
        }

        btnCenterLocation.setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                googleMap?.isMyLocationEnabled = false
                fusedLocationClient.lastLocation.addOnSuccessListener { location ->
                    location?.let {
                        val latLng = LatLng(it.latitude, it.longitude)
                        googleMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(latLng, 15f))
                    } ?: run {
                        Toast.makeText(this, "Standort nicht gefunden", Toast.LENGTH_SHORT).show()
                    }
                }
            } else {
                requestPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION))
            }
        }

        btnBuilding.setOnClickListener {
            toggleStudios(btnBuilding)
        }

        btnRoutePlanner.setOnClickListener {
            toggleRoutePlanner(btnBuilding)
        }

        // Neuer eigener Check-in-Button in vertikaler Anordnung -> vorhandene Check-in-Logik
        btnCheckInMap.setOnClickListener {
            handleCheckInAction()
        }

        btnOpenBitMe3D.setOnClickListener {
            val intent = Intent(this, BitMeChatAssistantActivity::class.java)
            startActivity(intent)
        }

        btnRouteYes.setOnClickListener {
            openGoogleMaps()
        }

        btnRouteNo.setOnClickListener {
            resetRoutePlanner()
        }

        observeSelectedStudios()
        refreshActiveCheckIn()

        mapView.onCreate(savedInstanceState)
        mapView.getMapAsync(this)
    }

    private fun normalizeStudioKey(raw: String): String {
        return raw.trim()
            .lowercase(Locale.GERMAN)
            .replace("fitnessking ", "")
            .replace("fitnessqueen ", "")
            .trim()
    }

    private fun formatBerlinTime(ts: Long): String {
        val safe = if (ts > 0L) ts else System.currentTimeMillis()
        val fmt = SimpleDateFormat("HH:mm", Locale.GERMANY)
        fmt.timeZone = berlinTz
        return fmt.format(Date(safe))
    }

    private fun updateMetaAndErrorBars() {
        val timeLbl = formatBerlinTime(studiosSyncedAt)
        val count = displayedSelectedStudios.size
        val sourceLbl = if (savedStudios.isNotEmpty()) "Room/Cloud (studios)" else "Katalog (FitnessKing)"

        tvStudiosStripHeader.text = "Ausgewählte Studios ($count) · Quelle: $sourceLbl · Stand: $timeLbl Uhr"
        tvMapStatusMeta.text = "Studios: $count markiert · Quelle: $sourceLbl · Stand: $timeLbl Uhr"

        val ci = activeCheckIn
        if (ci != null) {
            tvMapCheckInStatus.text = "Eingecheckt: ${ci.studioName}"
            tvMapTaskbarSub.text = "Status: Aktiv · Tippe auf Check-in zum Auschecken · Stand: $timeLbl Uhr"
            btnCheckInMap.setBackgroundResource(R.drawable.bg_circle_green_border)
            btnCheckInMap.contentDescription = "Auschecken (${ci.studioName})"
        } else {
            val targetName = displayedSelectedStudios.firstOrNull { it.key == focusedStudioKey }?.shortName
                ?: displayedSelectedStudios.firstOrNull { it.isFavorite }?.shortName
                ?: displayedSelectedStudios.firstOrNull()?.shortName
                ?: "Studio"
            tvMapCheckInStatus.text = "Nicht eingecheckt ($targetName)"
            tvMapTaskbarSub.text = "Ausgewählte Studios: $count · Quelle: $sourceLbl · Stand: $timeLbl Uhr"
            btnCheckInMap.setBackgroundResource(R.drawable.bg_circle_red_border)
            btnCheckInMap.contentDescription = "Einchecken ($targetName)"
        }

        if (mapListenerError.isNotBlank()) {
            tvMapListenerError.visibility = View.VISIBLE
            tvMapListenerError.text = "Listener-Fehler: $mapListenerError · Stand: $timeLbl Uhr"
        } else {
            tvMapListenerError.visibility = View.GONE
        }
    }

    private fun observeSelectedStudios() {
        studiosCatalogListenerReg?.remove()
        studiosCatalogListenerReg = dbFirestore.collection("studios").addSnapshotListener { snap, err ->
            if (err != null) {
                mapListenerError = "Studios-Cloud: ${err.message ?: "Fehler"}"
                updateMetaAndErrorBars()
                return@addSnapshotListener
            }
            if (snap != null) {
                val list = snap.documents.mapNotNull { doc ->
                    val name = (doc.getString("name") ?: doc.id).trim()
                    if (name.isBlank()) return@mapNotNull null
                    val key = normalizeStudioKey(name)
                    val fb = gymLocations.firstOrNull { normalizeStudioKey(it.shortName) == key || normalizeStudioKey(it.name) == key }
                    val lat = doc.getDouble("latitude") ?: doc.getDouble("lat") ?: fb?.latLng?.latitude ?: 50.6558
                    val lng = doc.getDouble("longitude") ?: doc.getDouble("lng") ?: fb?.latLng?.longitude ?: 6.8045
                    GymLocation(
                        name = name,
                        shortName = name,
                        address = (doc.getString("address") ?: fb?.address ?: "").trim(),
                        latLng = LatLng(if (lat != 0.0 || lng != 0.0) lat else (fb?.latLng?.latitude ?: 50.6558), if (lat != 0.0 || lng != 0.0) lng else (fb?.latLng?.longitude ?: 6.8045)),
                        phone = (doc.getString("phone") ?: fb?.phone ?: "").trim(),
                        reviewUrl = (doc.getString("reviewUrl") ?: fb?.reviewUrl ?: "").trim()
                    )
                }.sortedBy { it.shortName.lowercase(Locale.GERMAN) }
                cloudCatalogStudios = list
                studiosSyncedAt = System.currentTimeMillis()
                rebuildSelectedStudiosStrip()
                if (googleMap != null) {
                    renderStudioMarkers()
                }
            }
        }
        lifecycleScope.launch {
            dbLocal.studioDao().getAllStudiosFlow().collectLatest { entities ->
                savedStudios = entities
                studiosSyncedAt = System.currentTimeMillis()
                rebuildSelectedStudiosStrip()
                if (googleMap != null) {
                    renderStudioMarkers()
                }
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
                val catalog = gymLocations.firstOrNull { normalizeStudioKey(it.shortName) == key || normalizeStudioKey(it.name) == key }
                val lat = if (st.latitude != 0.0 || st.longitude != 0.0) st.latitude else (catalog?.latLng?.latitude ?: 50.6558)
                val lng = if (st.latitude != 0.0 || st.longitude != 0.0) st.longitude else (catalog?.latLng?.longitude ?: 6.8045)
                entries.add(
                    StudioStripEntry(
                        key = key,
                        entityId = st.id,
                        displayName = catalog?.name ?: st.name,
                        shortName = catalog?.shortName ?: st.name,
                        address = st.address.ifBlank { catalog?.address.orEmpty() },
                        latLng = LatLng(lat, lng),
                        isFavorite = st.isFavorite,
                        isSavedInRoom = true,
                        occupancy = st.occupancy.ifBlank { "gut besucht" },
                        phone = st.phone.ifBlank { catalog?.phone.orEmpty() },
                        reviewUrl = st.reviewUrl.ifBlank { catalog?.reviewUrl.orEmpty() }
                    )
                )
            }
        } else {
            // Fallback: alle FitnessKing/FitnessQueen Studios anzeigen, damit Home -> Studios sofort alle anzeigt
            for (gym in gymLocations) {
                entries.add(
                    StudioStripEntry(
                        key = normalizeStudioKey(gym.shortName),
                        entityId = 0,
                        displayName = gym.name,
                        shortName = gym.shortName,
                        address = gym.address,
                        latLng = gym.latLng,
                        isFavorite = false,
                        isSavedInRoom = false,
                        occupancy = "gut besucht",
                        phone = gym.phone,
                        reviewUrl = gym.reviewUrl
                    )
                )
            }
        }

        displayedSelectedStudios = entries
        if (focusedStudioKey.isBlank() || entries.none { it.key == focusedStudioKey }) {
            focusedStudioKey = entries.firstOrNull { it.isFavorite }?.key ?: entries.firstOrNull()?.key.orEmpty()
        }
        studioStripAdapter.submit(entries, focusedStudioKey)
        updateMetaAndErrorBars()
    }

    private fun focusStudioFromStrip(entry: StudioStripEntry) {
        focusedStudioKey = entry.key
        studioStripAdapter.setFocusedKey(focusedStudioKey)
        updateMetaAndErrorBars()

        if (!isStudiosVisible) {
            isStudiosVisible = true
            btnBuilding.setBackgroundResource(R.drawable.bg_circle_green_border)
            updateStudioMarkersVisibility()
        }
        googleMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(entry.latLng, 15f))
        markerByStudioKey[entry.key]?.let { marker ->
            marker.isVisible = true
            marker.showInfoWindow()
        }
        if (isRoutePlannerActive) {
            selectedTargetStudio = GymLocation(entry.displayName, entry.shortName, entry.address, entry.latLng, entry.phone, entry.reviewUrl)
            tvRouteInstructions.text = "Zu (${entry.displayName}) navigieren?"
            layoutRouteButtons.visibility = View.VISIBLE
        }
    }

    private fun scrollStripToStudioKey(studioKey: String) {
        val idx = displayedSelectedStudios.indexOfFirst { it.key == studioKey }
        if (idx >= 0) {
            focusedStudioKey = studioKey
            studioStripAdapter.setFocusedKey(focusedStudioKey)
            rvSelectedStudiosStrip.smoothScrollToPosition(idx)
            updateMetaAndErrorBars()
        }
    }

    private fun setFavoriteStudio(entry: StudioStripEntry) {
        lifecycleScope.launch(Dispatchers.IO) {
            var targetId = entry.entityId
            if (targetId == 0) {
                val existing = dbLocal.studioDao().getAllStudios().firstOrNull { normalizeStudioKey(it.name) == entry.key }
                if (existing != null) {
                    targetId = existing.id
                } else {
                    dbLocal.studioDao().insertStudio(
                        StudioEntity(
                            name = entry.shortName,
                            address = entry.address,
                            latitude = entry.latLng.latitude,
                            longitude = entry.latLng.longitude,
                            phone = entry.phone,
                            reviewUrl = entry.reviewUrl,
                            occupancy = entry.occupancy,
                            isFavorite = false
                        )
                    )
                    targetId = dbLocal.studioDao().getAllStudios().firstOrNull { normalizeStudioKey(it.name) == entry.key }?.id ?: 0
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
            if (!favoriteName.isNullOrBlank()) {
                payload["favoriteStudio"] = favoriteName
            }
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
            val fallback = gymLocations.firstOrNull { normalizeStudioKey(it.shortName) == key || normalizeStudioKey(it.name) == key }
            val lat = if (st.latitude != 0.0 || st.longitude != 0.0) st.latitude else (fallback?.latLng?.latitude ?: 50.6558)
            val lng = if (st.latitude != 0.0 || st.longitude != 0.0) st.longitude else (fallback?.latLng?.longitude ?: 6.8045)
            byKey[key] = GymLocation(
                name = st.name,
                shortName = st.name,
                address = st.address.ifBlank { fallback?.address.orEmpty() },
                latLng = LatLng(lat, lng),
                phone = st.phone.ifBlank { fallback?.phone.orEmpty() },
                reviewUrl = st.reviewUrl.ifBlank { fallback?.reviewUrl.orEmpty() }
            )
        }
        if (byKey.isEmpty()) {
            for (gym in gymLocations) {
                byKey[normalizeStudioKey(gym.shortName)] = gym
            }
        }
        return byKey.values.sortedBy { it.shortName.lowercase(Locale.GERMAN) }
    }

    private fun showManageStudiosDialog() {
        val density = resources.displayMetrics.density
        val pad = (16 * density).toInt()
        val listLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        val savedKeys = savedStudios.map { normalizeStudioKey(it.name) }.toMutableSet()
        val checkBoxes = mutableListOf<Pair<GymLocation, CheckBox>>()
        val catalogStudios = getMergedStudioCatalog()

        for (gym in catalogStudios) {
            val key = normalizeStudioKey(gym.shortName)
            val cb = CheckBox(this).apply {
                text = if (gym.address.isNotBlank()) "${gym.name}\n${gym.address}" else gym.name
                textSize = 13.5f
                isChecked = savedKeys.isEmpty() || key in savedKeys
                setPadding((8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt())
            }
            checkBoxes.add(gym to cb)
            listLayout.addView(cb)
        }

        val scroll = ScrollView(this).apply {
            addView(listLayout)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (360 * density).toInt()
            )
        }

        AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle("Studios auswählen")
            .setView(scroll)
            .setNegativeButton("Abbrechen", null)
            .setPositiveButton("Speichern") { _, _ ->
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
                                    latitude = gym.latLng.latitude,
                                    longitude = gym.latLng.longitude,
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
            }
            .show()
    }

    private fun refreshActiveCheckIn() {
        lifecycleScope.launch {
            activeCheckIn = dbLocal.checkInDao().getActiveCheckIn()
            updateMetaAndErrorBars()
        }
    }

    // Vorhandene Check-in-Logik (QrCheckInBottomSheet + Room checkInDao + Firestore lastCheckIn/check_ins)
    private fun handleCheckInAction() {
        val qrSheet = QrCheckInBottomSheet()
        qrSheet.show(supportFragmentManager, "QrCheckInBottomSheet")

        lifecycleScope.launch {
            if (activeCheckIn == null) {
                val focused = displayedSelectedStudios.firstOrNull { it.key == focusedStudioKey }
                val favorite = dbLocal.studioDao().getFavoriteStudio()
                val allSaved = dbLocal.studioDao().getAllStudios()
                val targetName = focused?.shortName
                    ?: favorite?.name
                    ?: allSaved.firstOrNull()?.name
                    ?: gymLocations.first().shortName

                val now = System.currentTimeMillis()
                dbLocal.checkInDao().insert(CheckInEntity(studioName = targetName, timestampIn = now))
                activeCheckIn = dbLocal.checkInDao().getActiveCheckIn()

                try {
                    val currentUser = dbLocal.userDao().getCurrentUser()
                    if (currentUser != null) {
                        val docId = currentUser.uid.ifEmpty { currentUser.username.lowercase().trim() }
                        if (docId.isNotBlank()) {
                            dbFirestore.collection("users").document(docId)
                                .update(
                                    mapOf(
                                        "lastCheckIn" to now,
                                        "currentStudio" to targetName
                                    )
                                )
                            dbFirestore.collection("users").document(docId).get()
                                .addOnSuccessListener { userSnap ->
                                    val first = userSnap.getString("firstName").orEmpty().trim()
                                    val last = userSnap.getString("lastName").orEmpty().trim()
                                    val displayName = listOf(first, last).filter { it.isNotEmpty() }.joinToString(" ")
                                        .ifEmpty { userSnap.getString("view_username").orEmpty().ifEmpty { currentUser.username } }
                                    val internalPhoto = userSnap.getString("internalPhotoUrl").orEmpty().trim()
                                    val profilePic = userSnap.getString("profilePicUrl").orEmpty().trim()
                                    val studioPhoto = when {
                                        internalPhoto.isNotEmpty() && internalPhoto != "default" -> internalPhoto
                                        profilePic.isNotEmpty() && profilePic != "default" -> profilePic
                                        else -> ""
                                    }
                                    val eventPayload = hashMapOf<String, Any>(
                                        "timestamp" to now,
                                        "studio" to targetName,
                                        "turnstileId" to "",
                                        "turnstileName" to "Android App QR-Check-in",
                                        "entrance" to "Haupteingang",
                                        "method" to "qr",
                                        "result" to "allowed",
                                        "reason" to "App QR-Check-in",
                                        "userType" to "kunde",
                                        "userUid" to docId,
                                        "userName" to displayName,
                                        "studioPhotoUrl" to studioPhoto,
                                        "chipType" to "",
                                        "credentialHint" to "QR-Code"
                                    )
                                    dbFirestore.collection("access_checkin_events").add(eventPayload)
                                }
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
                            if (docId.isNotBlank()) {
                                dbFirestore.collection("users").document(docId)
                                    .update("currentStudio", "")
                            }
                        }
                    } catch (_: Exception) {}
                    Toast.makeText(this@CommunityMapActivity, "Ausgecheckt aus ${ci.studioName}. Gut gemacht!", Toast.LENGTH_SHORT).show()
                }
            }
            studiosSyncedAt = System.currentTimeMillis()
            updateMetaAndErrorBars()
        }
    }

    private fun toggleStudios(btn: ImageButton) {
        isStudiosVisible = !isStudiosVisible
        updateStudioMarkersVisibility()
        if (isStudiosVisible) {
            btn.setBackgroundResource(R.drawable.bg_circle_green_border)
        } else {
            btn.setBackgroundResource(R.drawable.bg_circle_red_border)
        }
    }

    private fun toggleRoutePlanner(btn: ImageButton) {
        isRoutePlannerActive = !isRoutePlannerActive
        if (isRoutePlannerActive) {
            layoutRouteInfo.visibility = View.VISIBLE
            tvRouteInstructions.text = "Bitte wähle ein Studio aus"
            layoutRouteButtons.visibility = View.GONE

            if (!isStudiosVisible) {
                toggleStudios(btn)
            }
        } else {
            resetRoutePlanner()
        }
    }

    private fun resetRoutePlanner() {
        isRoutePlannerActive = false
        selectedTargetStudio = null
        layoutRouteInfo.visibility = View.GONE
    }

    private fun openGoogleMaps() {
        val target = selectedTargetStudio ?: return
        val gmmIntentUri = android.net.Uri.parse("google.navigation:q=${target.latLng.latitude},${target.latLng.longitude}&mode=d")
        val mapIntent = Intent(Intent.ACTION_VIEW, gmmIntentUri)
        mapIntent.setPackage("com.google.android.apps.maps")
        if (mapIntent.resolveActivity(packageManager) != null) {
            startActivity(mapIntent)
            resetRoutePlanner()
        } else {
            Toast.makeText(this, "Google Maps nicht installiert", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onMapReady(map: GoogleMap) {
        googleMap = map

        googleMap?.uiSettings?.isMapToolbarEnabled = false
        googleMap?.uiSettings?.isCompassEnabled = false
        googleMap?.uiSettings?.isMyLocationButtonEnabled = false

        googleMap?.setOnMarkerClickListener { marker ->
            val tagKey = (marker.tag as? String).orEmpty()
            val entry = displayedSelectedStudios.firstOrNull { it.key == tagKey }
            if (entry != null) {
                // Marker-Klick scrollt zum passenden Studio-Item in der horizontalen Leiste
                scrollStripToStudioKey(entry.key)
            }
            val gym = gymLocations.find { it.name == marker.title || normalizeStudioKey(it.shortName) == tagKey }
            if (isRoutePlannerActive && gym != null) {
                selectedTargetStudio = gym
                tvRouteInstructions.text = "Zu (${gym.name}) navigieren?"
                layoutRouteButtons.visibility = View.VISIBLE
            }
            false
        }

        val defaultLocation = LatLng(50.6558, 6.8045)
        googleMap?.moveCamera(CameraUpdateFactory.newLatLngZoom(defaultLocation, 9.5f))

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            enableMyLocation()
            moveToStartingPosition()
        } else {
            moveToStartingPosition()
            requestPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION))
        }

        renderStudioMarkers()
        loadCommunity()
        if (!isStudiosMode) {
            loadFriends()
        }
    }

    private fun loadFriends() {
        val currentUid = PrefsHelper.getEncryptedPrefs(this).getString("uid", null) ?: return
        friendsListenerReg?.remove()
        friendsListenerReg = dbFirestore.collection("friendships")
            .whereArrayContains("users", currentUid)
            .whereEqualTo("status", "accepted")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    mapListenerError = "Freunde-Listener: ${error.message ?: "Fehler"}"
                    updateMetaAndErrorBars()
                    return@addSnapshotListener
                }
                mapListenerError = ""
                val friendUids = mutableListOf<String>()
                snapshot?.documents?.forEach { doc ->
                    val users = doc.get("users") as? List<*>
                    users?.mapNotNull { it?.toString() }?.forEach { uid ->
                        if (uid != currentUid) friendUids.add(uid)
                    }
                }

                if (friendUids.isNotEmpty()) {
                    dbFirestore.collection("users")
                        .whereIn("uid", friendUids.take(10))
                        .get()
                        .addOnSuccessListener { userSnapshot ->
                            friendsList.clear()
                            userSnapshot.documents.forEach { doc ->
                                val friend = doc.toObject(UserProfile::class.java)
                                if (friend != null) friendsList.add(friend)
                            }
                            friendAvatarAdapter.notifyDataSetChanged()
                        }
                        .addOnFailureListener { e ->
                            mapListenerError = "Freunde-Profile: ${e.message ?: "Fehler"}"
                            updateMetaAndErrorBars()
                        }
                }
            }
    }

    private fun moveToStartingPosition() {
        lifecycleScope.launch(Dispatchers.IO) {
            val favoriteStudio = dbLocal.studioDao().getFavoriteStudio()
            withContext(Dispatchers.Main) {
                if (favoriteStudio != null && (favoriteStudio.latitude != 0.0 || favoriteStudio.longitude != 0.0)) {
                    val latLng = LatLng(favoriteStudio.latitude, favoriteStudio.longitude)
                    googleMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(latLng, 14f))
                    val favKey = normalizeStudioKey(favoriteStudio.name)
                    markerByStudioKey[favKey]?.isVisible = true
                    scrollStripToStudioKey(favKey)
                } else if (displayedSelectedStudios.isNotEmpty()) {
                    val first = displayedSelectedStudios.first()
                    googleMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(first.latLng, 12f))
                } else if (ContextCompat.checkSelfPermission(this@CommunityMapActivity, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                    fusedLocationClient.lastLocation.addOnSuccessListener { location ->
                        location?.let { loc ->
                            val currentLatLng = LatLng(loc.latitude, loc.longitude)
                            val nearest = gymLocations.minByOrNull { gym -> calculateDistance(currentLatLng, gym.latLng) }
                            nearest?.let { nearestGym ->
                                googleMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(nearestGym.latLng, 14f))
                                markerByStudioKey[normalizeStudioKey(nearestGym.shortName)]?.isVisible = true
                            }
                        }
                    }
                }
            }
        }
    }

    private fun calculateDistance(start: LatLng, end: LatLng): Float {
        val results = FloatArray(1)
        android.location.Location.distanceBetween(start.latitude, start.longitude, end.latitude, end.longitude, results)
        return results[0]
    }

    private fun updateStudioMarkersVisibility() {
        val favKeys = displayedSelectedStudios.filter { it.isFavorite }.map { it.key }.toSet()
        studioMarkers.forEach { marker ->
            val key = (marker.tag as? String).orEmpty()
            val isFavorite = key in favKeys
            if (!isFavorite) {
                marker.isVisible = isStudiosVisible
            }
        }
    }

    private fun renderStudioMarkers() {
        val map = googleMap ?: return
        studioMarkers.forEach { it.remove() }
        studioMarkers.clear()
        markerByStudioKey.clear()

        val selectedByKey = displayedSelectedStudios.associateBy { it.key }
        val renderedKeys = mutableSetOf<String>()

        // 1. Alle ausgewählten Studios prominent markieren
        for (entry in displayedSelectedStudios) {
            val snippet = listOf(entry.address, "Auslastung: ${entry.occupancy}").filter { it.isNotBlank() }.joinToString(" · ")
            val hue = when {
                entry.isFavorite -> BitmapDescriptorFactory.HUE_YELLOW
                else -> BitmapDescriptorFactory.HUE_RED
            }
            val marker = map.addMarker(
                MarkerOptions()
                    .position(entry.latLng)
                    .title(entry.displayName)
                    .snippet(snippet)
                    .icon(BitmapDescriptorFactory.defaultMarker(hue))
            )
            if (marker != null) {
                marker.tag = entry.key
                marker.isVisible = entry.isFavorite || isStudiosVisible
                studioMarkers.add(marker)
                markerByStudioKey[entry.key] = marker
                renderedKeys.add(entry.key)
            }
        }

        // 2. Weitere Cloud-/Katalog-Studios (falls Nutzer nur Teilmenge ausgewählt hat) ebenfalls sichtbar/klickbar
        for (gym in getMergedStudioCatalog()) {
            val key = normalizeStudioKey(gym.shortName)
            if (key in renderedKeys) continue
            val marker = map.addMarker(
                MarkerOptions()
                    .position(gym.latLng)
                    .title(gym.name)
                    .snippet(gym.address)
                    .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE))
            )
            if (marker != null) {
                marker.tag = key
                marker.isVisible = isStudiosVisible
                studioMarkers.add(marker)
                markerByStudioKey[key] = marker
            }
        }

        // Aktiven Marker im Studios-Modus ggf. hervorheben
        if (isStudiosMode && selectedByKey.containsKey(focusedStudioKey)) {
            markerByStudioKey[focusedStudioKey]?.isVisible = true
        }
    }

    private fun loadCommunity() {
        dbFirestore.collection("users")
            .whereEqualTo("showOnMap", true)
            .get()
            .addOnSuccessListener { querySnapshot ->
                for (doc in querySnapshot.documents) {
                    val user = doc.toObject(UserProfile::class.java) ?: continue
                    val lat = user.latitude ?: continue
                    val lon = user.longitude ?: continue
                    val name = user.view_username
                    val isMember = user.isMember

                    if (user.bitMeConfig != null) {
                        googleMap?.addMarker(
                            MarkerOptions()
                                .position(LatLng(lat, lon))
                                .title(name)
                                .snippet(if (isMember) "Mitglied" else "Interessent")
                                .icon(createBitMeMarker(user.bitMeConfig))
                        )
                    } else if (user.profilePicUrl != "default" && user.profilePicUrl.isNotEmpty()) {
                        loadUserMarkerWithGlide(user, LatLng(lat, lon))
                    } else {
                        googleMap?.addMarker(
                            MarkerOptions()
                                .position(LatLng(lat, lon))
                                .title(name)
                                .snippet(if (isMember) "Mitglied" else "Interessent")
                                .icon(createColoredMarker(if (isMember) Color.BLUE else Color.CYAN))
                        )
                    }
                }
            }
            .addOnFailureListener { e ->
                mapListenerError = "Community-Nutzer: ${e.message ?: "Fehler"}"
                updateMetaAndErrorBars()
            }
    }

    private fun loadUserMarkerWithGlide(user: UserProfile, position: LatLng) {
        Glide.with(this)
            .asBitmap()
            .load(user.profilePicUrl)
            .circleCrop()
            .into(object : CustomTarget<Bitmap>() {
                override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                    val markerBitmap = createCircularMarkerBitmap(resource)
                    googleMap?.addMarker(
                        MarkerOptions()
                            .position(position)
                            .title(user.view_username)
                            .snippet(if (user.isMember) "Mitglied" else "Interessent")
                            .icon(BitmapDescriptorFactory.fromBitmap(markerBitmap))
                    )
                }
                override fun onLoadCleared(placeholder: Drawable?) {}
                override fun onLoadFailed(errorDrawable: Drawable?) {
                    val markerIcon = if (user.bitMeConfig != null) {
                        createBitMeMarker(user.bitMeConfig)
                    } else {
                        createColoredMarker(if (user.isMember) Color.BLUE else Color.CYAN)
                    }
                    googleMap?.addMarker(
                        MarkerOptions()
                            .position(position)
                            .title(user.view_username)
                            .snippet(if (user.isMember) "Mitglied" else "Interessent")
                            .icon(markerIcon)
                    )
                }
            })
    }

    private fun createCircularMarkerBitmap(bitmap: Bitmap): Bitmap {
        val size = 120
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint().apply { isAntiAlias = true }

        paint.color = Color.WHITE
        paint.setShadowLayer(4f, 0f, 2f, Color.GRAY)
        canvas.drawCircle(size / 2f, size / 2f, size / 2.2f, paint)
        paint.clearShadowLayer()

        val padding = 15
        val destSize = size - (padding * 2)
        val scaledBitmap = Bitmap.createScaledBitmap(bitmap, destSize, destSize, false)
        canvas.drawBitmap(scaledBitmap, padding.toFloat(), padding.toFloat(), paint)

        return output
    }

    private fun enableMyLocation() {
        try {
            googleMap?.isMyLocationEnabled = false
            updateMyLocationMarker()
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }

    private fun updateMyLocationMarker() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return

        fusedLocationClient.lastLocation.addOnSuccessListener { location ->
            location?.let { loc ->
                val latLng = LatLng(loc.latitude, loc.longitude)
                val uid = PrefsHelper.getEncryptedPrefs(this).getString("uid", null)

                if (uid != null) {
                    dbFirestore.collection("users").document(uid).get().addOnSuccessListener { doc ->
                        val user = doc.toObject(UserProfile::class.java)
                        val markerIcon = if (user?.bitMeConfig != null) {
                            createBitMeMarker(user.bitMeConfig)
                        } else {
                            createColoredMarker(Color.BLUE)
                        }

                        if (myLocationMarker == null) {
                            myLocationMarker = googleMap?.addMarker(
                                MarkerOptions()
                                    .position(latLng)
                                    .title("Ich")
                                    .icon(markerIcon)
                            )
                        } else {
                            myLocationMarker?.position = latLng
                            myLocationMarker?.setIcon(markerIcon)
                        }
                    }
                }
            }
        }
    }

    private fun createBitMeMarker(config: BitMeConfiguration): BitmapDescriptor {
        val size = 120
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val paint = Paint().apply {
            color = Color.WHITE
            isAntiAlias = true
            setShadowLayer(4f, 0f, 2f, Color.GRAY)
        }
        canvas.drawCircle(size / 2f, size / 2f, size / 2.2f, paint)

        val layers = listOf(
            config.feetResId to null,
            config.legsResId to null,
            config.armsResId to config.skinColor,
            config.bodyResId to config.skinColor,
            config.headResId to config.skinColor
        )

        val headOffset = when (config.headResId) {
            R.drawable.bitme_head_oval -> -45f
            R.drawable.bitme_head_round -> -50f
            else -> 0f
        }

        val features = listOf(
            config.hairResId to config.hairColor to headOffset,
            config.eyesResId to null to headOffset,
            config.eyebrowsResId to config.hairColor to headOffset,
            config.noseResId to config.skinColor to headOffset,
            config.mouthResId to null to headOffset,
            config.facialHairResId to config.hairColor to headOffset
        )

        layers.forEach { (resId, tint) ->
            if (resId != 0 && resId != 1) {
                val drawable = ContextCompat.getDrawable(this, resId)
                drawable?.let {
                    if (tint != null) it.setTint(tint)
                    it.setBounds(20, 20, size - 20, size - 20)
                    it.draw(canvas)
                }
            }
        }

        features.forEach { (resAndTint, offset) ->
            val (resId, tint) = resAndTint
            if (resId != 0 && resId != 1) {
                val drawable = ContextCompat.getDrawable(this, resId)
                drawable?.let {
                    if (tint != null) it.setTint(tint)
                    val pxOffset = (offset * (size / 300f)).toInt()
                    it.setBounds(20, 20 + pxOffset, size - 20, 20 + (size - 40) + pxOffset)
                    it.draw(canvas)
                }
            }
        }

        return BitmapDescriptorFactory.fromBitmap(bitmap)
    }

    private fun createColoredMarker(color: Int): BitmapDescriptor {
        val size = 60
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint().apply {
            this.color = color
            isAntiAlias = true
        }
        canvas.drawCircle(size / 2f, size / 2f, size / 2.5f, paint)
        paint.apply {
            this.color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        canvas.drawCircle(size / 2f, size / 2f, size / 2.5f, paint)
        return BitmapDescriptorFactory.fromBitmap(bitmap)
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
                setStroke(
                    (if (isSelected) 2 * density else 1 * density).toInt(),
                    Color.parseColor(if (isSelected) "#DC2626" else "#333344")
                )
            }

            holder.tvName.text = item.displayName
            holder.tvAddress.text = item.address
            holder.tvFavBadge.visibility = if (item.isFavorite) View.VISIBLE else View.GONE
            holder.btnFav.setColorFilter(Color.parseColor(if (item.isFavorite) "#FACC15" else "#9CA3AF"))

            val occLower = item.occupancy.lowercase(Locale.GERMAN)
            val (occColor, fillRatio) = when {
                occLower.contains("wenig") || occLower.contains("gering") || occLower.contains("leer") ->
                    Color.parseColor("#22C55E") to 0.25f
                occLower.contains("stark") || occLower.contains("hoch") ->
                    Color.parseColor("#F97316") to 0.80f
                occLower.contains("voll") || occLower.contains("ausgelastet") ->
                    Color.parseColor("#EF4444") to 1.0f
                else ->
                    Color.parseColor("#EAB308") to 0.50f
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

    override fun onResume() {
        super.onResume()
        mapView.onResume()
        compassView.startListening()
        updateMyLocationMarker()
        refreshActiveCheckIn()
    }

    override fun onPause() {
        super.onPause()
        mapView.onPause()
        compassView.stopListening()
    }

    override fun onDestroy() {
        friendsListenerReg?.remove()
        friendsListenerReg = null
        studiosCatalogListenerReg?.remove()
        studiosCatalogListenerReg = null
        super.onDestroy()
        mapView.onDestroy()
    }

    override fun onLowMemory() {
        super.onLowMemory()
        mapView.onLowMemory()
    }
}