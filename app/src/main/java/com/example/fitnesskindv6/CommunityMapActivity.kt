package com.example.fitnesskindv6

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MarkerOptions
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.toObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.graphics.drawable.Drawable
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition

class CommunityMapActivity : AppCompatActivity(), OnMapReadyCallback {

    private lateinit var mapView: MapView
    private var googleMap: GoogleMap? = null
    private val dbLocal by lazy { AppDatabase.getDatabase(this) }
    private val dbFirestore = Firebase.firestore
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var compassView: CompassView
    private lateinit var layoutRouteInfo: View
    private lateinit var tvRouteInstructions: android.widget.TextView
    private lateinit var layoutRouteButtons: View
    private lateinit var btnRouteYes: android.widget.Button
    private lateinit var btnRouteNo: android.widget.Button
    private lateinit var rvFriendAvatars: androidx.recyclerview.widget.RecyclerView
    private lateinit var friendAvatarAdapter: FriendAvatarAdapter
    private val friendsList = mutableListOf<UserProfile>()

    private var isStudiosVisible = false
    private var isRoutePlannerActive = false
    private var selectedTargetStudio: GymLocation? = null

    private val studioMarkers = mutableListOf<com.google.android.gms.maps.model.Marker>()
    private var myLocationMarker: com.google.android.gms.maps.model.Marker? = null

    private data class GymLocation(
        val name: String,
        val address: String,
        val latLng: LatLng,
        val phone: String = "",
        val reviewUrl: String = ""
    )

    private val gymLocations = listOf(
        GymLocation("FitnessKing Bergheim", "Fischbachstraße 31, 50127 Bergheim", LatLng(50.9575, 6.6570), "02271 7552597", "https://www.google.com/maps/place/FitnessKing+Bergheim/@50.9342676,6.6975376,438m/data=!3m2!1e3!5s0x47bf3891f62c1a87:0x802a21564c2f7cea!4m8!3m7!1s0x47bf3891ec0036b9:0x24c88e02e4df2743!8m2!3d50.9342676!4d6.7001125!9m1!1b1!16s%2Fg%2F1tgpm4pl?hl=de-DE&entry=ttu&g_ep=EgoyMDI2MDUxMC4wIKXMDSoASAFQAw%3D%3D"),
        GymLocation("FitnessKing Euskirchen", "Roitzheimer Straße 190, 53879 Euskirchen", LatLng(50.6558, 6.8045), "02251 7747122", "https://www.google.com/maps/place/FitnessKing+Euskirchen/@50.6515676,6.7995029,440m/data=!3m1!1e3!4m8!3m7!1s0x47bf101c17463a0f:0x63626e5d3fe46462!8m2!3d50.6515676!4d6.8020778!9m1!1b1!16s%2Fg%2F1tdn_ll9?hl=de-DE&entry=ttu&g_ep=EgoyMDI2MDUxMC4wIKXMDSoASAFQAw%3D%3D"),
        GymLocation("FitnessKing Lohmar", "Walterscheid-Müller-Straße 14, 53797 Lohmar", LatLng(50.8406, 7.2110), "02246 9499606", "https://www.google.com/maps/place/FitnessKing+Euskirchen/@50.6515676,6.7995029,440m/data=!3m1!1e3!4m8!3m7!1s0x47bf101c17463a0f:0x63626e5d3fe46462!8m2!3d50.6515676!4d6.8020778!9m1!1b1!16s%2Fg%2F1tdn_ll9?hl=de-DE&entry=ttu&g_ep=EgoyMDI2MDUxMC4wIKXMDSoASAFQAw%3D%3D"),
        GymLocation("FitnessKing Bendorf", "Dr.-Otto-Siedlung 50, 56170 Bendorf", LatLng(50.4137, 7.5866), "02622 9222903", "https://www.google.com/maps/place/FitnessKing+Bendorf/@50.4131011,7.5791959,442m/data=!3m1!1e3!4m8!3m7!1s0x47be62b821463935:0x85daed50c8c3924b!8m2!3d50.4131011!4d7.5817708!9m1!1b1!16s%2Fg%2F11gbgx0qr0?hl=de-DE&entry=ttu&g_ep=EgoyMDI2MDUxMC4wIKXMDSoASAFQAw%3D%3D"),
        GymLocation("FitnessQueen Koblenz", "Moselring 23, 56070 Koblenz (FitnessQueen)", LatLng(50.3606, 7.5878), "02622 9222903", "https://www.google.com/maps/place/FitnessKing+Koblenz/@50.3591347,7.5856997,443m/data=!3m2!1e3!5s0x47be7cae014c0f0d:0xc22503a9d4209dff!4m24!1m15!4m14!1m6!1m2!1s0x47be7cae019fde0d:0xab4b230176d78281!2sFitnessKing+Koblenz,+Moselring+23,+56073+Koblenz!2m2!1d7.5878823!2d50.3591345!1m6!1m2!1s0x47be7cae019fde0d:0xab4b230176d78281!2sFitnessKing+Koblenz,+Moselring+23,+56073+Koblenz!2m2!1d7.5878823!2d50.3591345!3m7!1s0x47be7cae019fde0d:0xab4b230176d78281!8m2!3d50.3591178!4d7.5878206!9m1!1b1!16s%2Fg%2F11c1qj3p2n?hl=de-DE&entry=ttu&g_ep=EgoyMDI2MDUxMC4wIKXMDSoASAFQAw%3D%3D"),
        GymLocation("FitnessKing Mülheim-Kärlich", "Industriestraße 4, 56218 Mülheim-Kärlich", LatLng(50.3846, 7.5357), "0261 92166950", "https://www.google.com/maps/place/FitnessKing+M%C3%BClheim-K%C3%A4rlich/@50.3947073,7.5332016,443m/data=!3m1!1e3!4m8!3m7!1s0x47be625516df2725:0xe8d44d33ca03f43a!8m2!3d50.3947073!4d7.5357765!9m1!1b1!16s%2Fg%2F11c1tsvn02?hl=de-DE&entry=ttu&g_ep=EgoyMDI2MDUxMC4wIKXMDSoASAFQAw%3D%3D"),
        GymLocation("FitnessKing Groß-Gerau / Büttelborn", "Helvetia Straße 5, 64521 Groß-Gerau", LatLng(49.9142, 8.5134), "06152 1871719", "https://www.google.com/maps/place/FitnessKing+Gro%C3%9F-Gerau+%2F+B%C3%BCttelborn/@49.9096373,8.4958002,447m/data=!3m2!1e3!5s0x47bd9d7e45210f03:0x9967d64af355cb72!4m8!3m7!1s0x47bd9d7e18f75d33:0xd8cc66097ac950c5!8m2!3d49.9096373!4d8.4983751!9m1!1b1!16s%2Fg%2F11c6127hk0?hl=de-DE&entry=ttu&g_ep=EgoyMDI2MDUxMC4wIKXMDSoASAFQAw%3D%3D")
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

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        mapView = findViewById(R.id.communityMapView)
        val btnBack = findViewById<ImageButton>(R.id.btnBack)
        val btnMenu = findViewById<ImageButton>(R.id.btnMenu)
        val btnCenterLocation = findViewById<ImageButton>(R.id.btnCenterLocation)
        compassView = findViewById(R.id.btnCompass)
        val btnBuilding = findViewById<ImageButton>(R.id.btnBuilding)
        val btnRoutePlanner = findViewById<ImageButton>(R.id.btnRoutePlanner)
        val btnOpenBitMe3D = findViewById<ImageButton>(R.id.btnOpenBitMe3D)
        layoutRouteInfo = findViewById(R.id.layoutRouteInfo)
        tvRouteInstructions = findViewById(R.id.tvRouteInstructions)
        layoutRouteButtons = findViewById(R.id.layoutRouteButtons)
        btnRouteYes = findViewById(R.id.btnRouteYes)
        btnRouteNo = findViewById(R.id.btnRouteNo)
        rvFriendAvatars = findViewById(R.id.rvFriendAvatars)

        friendAvatarAdapter = FriendAvatarAdapter(friendsList) { friend ->
            val lat = friend.latitude
            val lon = friend.longitude
            if (lat != null && lon != null) {
                googleMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(lat, lon), 17f))
            }
        }
        rvFriendAvatars.adapter = friendAvatarAdapter

        btnBack.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        compassView.setOnClickListener {
            // Wenn man auf den Kompass klickt, die Karte wieder nach Norden ausrichten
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
            // Öffnet das Hauptmenü
            MenuHelper.showMainMenu(this, requestPermissionLauncher, requestPermissionLauncher)
        }

        btnCenterLocation.setOnClickListener {
            // Zentriert die Karte auf die aktuelle Position (wenn verfügbar)
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                googleMap?.isMyLocationEnabled = true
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

        btnOpenBitMe3D.setOnClickListener {
            val intent = android.content.Intent(this, BitMeChatAssistantActivity::class.java)
            startActivity(intent)
        }

        btnRouteYes.setOnClickListener {
            openGoogleMaps()
        }

        btnRouteNo.setOnClickListener {
            resetRoutePlanner()
        }

        mapView.onCreate(savedInstanceState)
        mapView.getMapAsync(this)
    }

    private fun toggleStudios(btnBuilding: ImageButton) {
        isStudiosVisible = !isStudiosVisible
        updateStudioMarkersVisibility()
        if (isStudiosVisible) {
            btnBuilding.setBackgroundResource(R.drawable.bg_circle_green_border)
        } else {
            btnBuilding.setBackgroundResource(R.drawable.bg_circle_red_border)
        }
    }

    private fun toggleRoutePlanner(btnBuilding: ImageButton) {
        isRoutePlannerActive = !isRoutePlannerActive
        if (isRoutePlannerActive) {
            layoutRouteInfo.visibility = View.VISIBLE
            tvRouteInstructions.text = "Bitte wähle ein Studio aus"
            layoutRouteButtons.visibility = View.GONE
            
            // Stellt die Gebäude Funktion auf grün um, falls noch nicht passiert
            if (!isStudiosVisible) {
                toggleStudios(btnBuilding)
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
        val mapIntent = android.content.Intent(android.content.Intent.ACTION_VIEW, gmmIntentUri)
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
        
        // UI Einstellungen anpassen
        googleMap?.uiSettings?.isMapToolbarEnabled = false // Entfernt Navigations-Buttons unten rechts (bei Marker-Klick)
        googleMap?.uiSettings?.isCompassEnabled = false    // Entfernt Standard-Google-Kompass
        googleMap?.uiSettings?.isMyLocationButtonEnabled = false // Entfernt Standard-Standort-Button oben rechts

        // Marker Click Listener für Routenplaner
        googleMap?.setOnMarkerClickListener { marker ->
            val gym = gymLocations.find { it.name == marker.title }
            if (isRoutePlannerActive && gym != null) {
                selectedTargetStudio = gym
                tvRouteInstructions.text = "Zu (${gym.name}) navigieren?"
                layoutRouteButtons.visibility = View.VISIBLE
            }
            false
        }

        // Standard-Ausschnitt (wird in moveToStartingPosition überschrieben)
        val defaultLocation = LatLng(50.3567, 7.5995) 
        googleMap?.moveCamera(CameraUpdateFactory.newLatLngZoom(defaultLocation, 10f))

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            enableMyLocation()
            moveToStartingPosition()
        } else {
            requestPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION))
        }

        loadStudios()
        loadCommunity()
        loadFriends()
    }

    private fun loadFriends() {
        val currentUsername = PrefsHelper.getEncryptedPrefs(this).getString("username", null) ?: return
        
        dbFirestore.collection("friendships")
            .whereArrayContains("users", currentUsername)
            .whereEqualTo("status", "accepted")
            .addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                
                val friendUsernames = mutableListOf<String>()
                snapshot?.documents?.forEach { doc ->
                    val users = doc.get("users") as? List<String>
                    users?.forEach { user ->
                        if (user != currentUsername) friendUsernames.add(user)
                    }
                }

                if (friendUsernames.isNotEmpty()) {
                    dbFirestore.collection("users")
                        .whereIn("username", friendUsernames)
                        .get()
                        .addOnSuccessListener { userSnapshot ->
                            friendsList.clear()
                            userSnapshot.documents.forEach { doc ->
                                val friend = doc.toObject(UserProfile::class.java)
                                if (friend != null) friendsList.add(friend)
                            }
                            friendAvatarAdapter.notifyDataSetChanged()
                        }
                }
            }
    }

    private fun moveToStartingPosition() {
        lifecycleScope.launch(Dispatchers.IO) {
            val favoriteStudio = dbLocal.studioDao().getFavoriteStudio()
            
            withContext(Dispatchers.Main) {
                if (favoriteStudio != null) {
                    val latLng = LatLng(favoriteStudio.latitude, favoriteStudio.longitude)
                    googleMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(latLng, 15f))
                    
                    // Marker des Favoriten immer anzeigen
                    val marker = studioMarkers.find { it.title?.contains(favoriteStudio.name, ignoreCase = true) == true }
                    marker?.isVisible = true
                } else {
                    // Kein Favorit: Nächstgelegenes Studio suchen
                    if (ContextCompat.checkSelfPermission(this@CommunityMapActivity, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                        fusedLocationClient.lastLocation.addOnSuccessListener { location ->
                            location?.let { loc ->
                                val currentLatLng = LatLng(loc.latitude, loc.longitude)
                                val nearest = gymLocations.minByOrNull { gym ->
                                    calculateDistance(currentLatLng, gym.latLng)
                                }
                                nearest?.let { nearestGym ->
                                    googleMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(nearestGym.latLng, 15f))
                                    
                                    // Markierung explizit anzeigen, auch wenn Gebäude-Modus aus ist
                                    val marker = studioMarkers.find { it.title == nearestGym.name }
                                    marker?.isVisible = true
                                }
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
        studioMarkers.forEach { marker ->
            val isFavorite = marker.tag as? Boolean ?: false
            if (!isFavorite) {
                marker.isVisible = isStudiosVisible
            }
        }
    }

    private fun loadStudios() {
        lifecycleScope.launch(Dispatchers.IO) {
            val favoriteStudio = dbLocal.studioDao().getFavoriteStudio()
            withContext(Dispatchers.Main) {
                gymLocations.forEach { gym ->
                    // Konsequenter Filter auf FitnessKing / FitnessQueen
                    if (gym.name.contains("FitnessKing", ignoreCase = true) || 
                        gym.name.contains("FitnessQueen", ignoreCase = true)) {
                        
                        val isFavorite = favoriteStudio?.name?.let { favName -> gym.name.contains(favName, ignoreCase = true) } ?: false
                        val marker = googleMap?.addMarker(
                            MarkerOptions()
                                .position(gym.latLng)
                                .title(gym.name)
                                .snippet(gym.address)
                                .icon(BitmapDescriptorFactory.defaultMarker(
                                    if (isFavorite) BitmapDescriptorFactory.HUE_YELLOW else BitmapDescriptorFactory.HUE_RED
                                ))
                        )
                        marker?.let {
                            it.tag = isFavorite
                            it.isVisible = isFavorite || isStudiosVisible
                            studioMarkers.add(it)
                        }
                    }
                }
            }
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
                    val name = user.username
                    val isMember = user.isMember

                    // Prioritize BitMe avatar for all users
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
                            .title(user.username)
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
                            .title(user.username)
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

        // Weißer Hintergrund-Kreis mit Schatten (Bitmoji Style)
        paint.color = Color.WHITE
        paint.setShadowLayer(4f, 0f, 2f, Color.GRAY)
        canvas.drawCircle(size / 2f, size / 2f, size / 2.2f, paint)
        paint.clearShadowLayer()

        // Skaliertes Profilbild/Bitmoji einfügen
        val padding = 15
        val destSize = size - (padding * 2)
        val scaledBitmap = Bitmap.createScaledBitmap(bitmap, destSize, destSize, false)
        canvas.drawBitmap(scaledBitmap, padding.toFloat(), padding.toFloat(), paint)

        return output
    }

    private fun enableMyLocation() {
        try {
            googleMap?.isMyLocationEnabled = false // Disable default blue dot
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
                val username = PrefsHelper.getEncryptedPrefs(this).getString("username", null)
                
                if (username != null) {
                    dbFirestore.collection("users").document(username).get().addOnSuccessListener { doc ->
                        val user = doc.toObject(UserProfile::class.java)
                        val markerIcon = if (user?.bitMeConfig != null) {
                            createBitMeMarker(user.bitMeConfig)
                        } else {
                            // Standard blue marker if no BitMe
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

        // Background circle
        val paint = Paint().apply {
            color = Color.WHITE
            isAntiAlias = true
            setShadowLayer(4f, 0f, 2f, Color.GRAY)
        }
        canvas.drawCircle(size / 2f, size / 2f, size / 2.2f, paint)

        // Asset rendering order: Feet > Legs > Arms > Body > Head > Features
        val layers = listOf(
            config.feetResId to null,
            config.legsResId to null,
            config.armsResId to config.skinColor,
            config.bodyResId to config.skinColor,
            config.headResId to config.skinColor
        ).toMutableList()

        // Face Offsets (same as in BitMeChatAssistantActivity)
        val headOffset = when (config.headResId) {
            R.drawable.bitme_head_oval -> -45f
            R.drawable.bitme_head_round -> -50f
            else -> 0f
        }

        // Features with offsets
        val features = listOf(
            config.hairResId to config.hairColor to headOffset,
            config.eyesResId to null to headOffset,
            config.eyebrowsResId to config.hairColor to headOffset,
            config.noseResId to config.skinColor to headOffset,
            config.mouthResId to null to headOffset,
            config.facialHairResId to config.hairColor to headOffset
        )

        // Draw base layers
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

        // Draw feature layers with vertical offset
        features.forEach { (resAndTint, offset) ->
            val (resId, tint) = resAndTint
            if (resId != 0 && resId != 1) {
                val drawable = ContextCompat.getDrawable(this, resId)
                drawable?.let {
                    if (tint != null) it.setTint(tint)
                    // Apply vertical offset (scaled from dp to pixels approximately for marker size)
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

    override fun onResume() { 
        super.onResume()
        mapView.onResume()
        compassView.startListening()
        updateMyLocationMarker()
    }
    override fun onPause() { 
        super.onPause()
        mapView.onPause()
        compassView.stopListening()
    }
    override fun onDestroy() { super.onDestroy(); mapView.onDestroy() }
    override fun onLowMemory() { super.onLowMemory(); mapView.onLowMemory() }
}