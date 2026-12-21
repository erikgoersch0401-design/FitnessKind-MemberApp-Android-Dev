package com.example.fitnesskindv6

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MarkerOptions
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlin.math.*

class StudiosActivity : AppCompatActivity(), OnMapReadyCallback {

    private val db by lazy { AppDatabase.getDatabase(this) }
    private lateinit var adapter: StudioAdapter
    private var googleMap: GoogleMap? = null
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var activeCheckIn: CheckInEntity? = null
    private lateinit var btnCheckInAction: android.widget.Button
    private lateinit var tvCheckInStatus: android.widget.TextView

    // Legacy-Aktivität leitet direkt an CommunityMapActivity (Live-Firestore "studios") weiter
    private val gymLocations: List<GymLocation> = emptyList()

    data class GymLocation(val name: String, val address: String, val latLng: LatLng, val phone: String = "", val reviewUrl: String = "")

    sealed class StudioListItem {
        data class Header(val title: String) : StudioListItem()
        data class Studio(val studio: StudioEntity) : StudioListItem()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Einheitliche Karten-Anwendung: Home-Studios nutzt ab sofort direkt CommunityMapActivity (keine zweite Map)
        val unifiedIntent = Intent(this, CommunityMapActivity::class.java).apply {
            putExtra(CommunityMapActivity.EXTRA_MAP_MODE, CommunityMapActivity.MODE_STUDIOS)
        }
        startActivity(unifiedIntent)
        finish()
        return
    }

    @Suppress("unused")
    private fun legacyOnCreateUnused(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        setContentView(R.layout.activity_studios)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
        supportActionBar?.hide()

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.topHotbar)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(0, systemBars.top, 0, 0)
            insets
        }

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }

        val mapFragment = supportFragmentManager.findFragmentById(R.id.mapFragment) as SupportMapFragment
        mapFragment.getMapAsync(this)

        val rvStudios = findViewById<RecyclerView>(R.id.rvStudios)
        rvStudios.layoutManager = LinearLayoutManager(this)
        adapter = StudioAdapter(emptyList()) { studio -> deleteStudio(studio) }
        rvStudios.adapter = adapter

        CloudContentSyncManager.startRealtimeSync(this)
        observeStudios()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        checkAndFindNearestStudio()

        btnCheckInAction = findViewById(R.id.btnCheckInActionStudios)
        tvCheckInStatus = findViewById(R.id.tvCheckInStatusStudios)

        btnCheckInAction.setOnClickListener { handleCheckInAction() }
        checkActiveCheckIn()
        NavigationHelper.setupBottomNavigation(this)
    }

    private fun updateCheckInUI() {
        if (activeCheckIn != null) {
            tvCheckInStatus.text = "Eingecheckt in: ${activeCheckIn?.studioName}"
            btnCheckInAction.text = "Auschecken"
        } else {
            tvCheckInStatus.text = "Nicht im Gym"
            btnCheckInAction.text = "Einchecken"
        }
    }

    private fun checkActiveCheckIn() {
        lifecycleScope.launch {
            activeCheckIn = db.checkInDao().getActiveCheckIn()
            updateCheckInUI()
        }
    }

    private fun handleCheckInAction() {
        val qrSheet = QrCheckInBottomSheet()
        qrSheet.show(supportFragmentManager, "QrCheckInBottomSheet")
        
        lifecycleScope.launch {
            if (activeCheckIn == null) {
                val studios = db.studioDao().getAllStudios()
                if (studios.isEmpty()) {
                    return@launch
                }
                val favorite = db.studioDao().getFavoriteStudio()
                val studio = favorite ?: studios[0]
                
                val now = System.currentTimeMillis()
                val newCheckIn = CheckInEntity(studioName = studio.name, timestampIn = now)
                db.checkInDao().insert(newCheckIn)
                activeCheckIn = db.checkInDao().getActiveCheckIn()

                // Update lastCheckIn in Firestore
                try {
                    val currentUser = db.userDao().getCurrentUser()
                    if (currentUser != null) {
                        val docId = currentUser.uid.ifEmpty { currentUser.username.lowercase().trim() }
                        FirebaseFirestore.getInstance()
                            .collection("users")
                            .document(docId)
                            .update("lastCheckIn", now)
                    }
                } catch (e: Exception) { }
            } else {
                activeCheckIn?.let {
                    val updated = it.copy(timestampOut = System.currentTimeMillis())
                    db.checkInDao().update(updated)
                    activeCheckIn = null
                    Toast.makeText(this@StudiosActivity, "Ausgecheckt. Gut gemacht!", Toast.LENGTH_SHORT).show()
                }
            }
            updateCheckInUI()
        }
    }

    private fun checkAndFindNearestStudio() {
        val sharedPrefs = getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        val locationEnabled = sharedPrefs.getBoolean("use_location", false)
        if (!locationEnabled) return

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return

        fusedLocationClient.lastLocation.addOnSuccessListener { location: Location? ->
            location?.let { 
                val currentLatLng = LatLng(it.latitude, it.longitude)
                findNearestGym(currentLatLng) 
                
                // Zoom logic
                lifecycleScope.launch {
                    val favorite = db.studioDao().getFavoriteStudio()
                    if (favorite != null) {
                        googleMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(favorite.latitude, favorite.longitude), 15f))
                    } else {
                        var nearestGym: GymLocation? = null
                        var minDistance = Double.MAX_VALUE
                        for (gym in gymLocations) {
                            val distance = calculateDistance(currentLatLng, gym.latLng)
                            if (distance < minDistance) {
                                minDistance = distance
                                nearestGym = gym
                            }
                        }
                        nearestGym?.let { gym ->
                            googleMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(gym.latLng, 15f))
                        }
                    }
                }
            }
        }
    }

    private fun findNearestGym(currentLocation: LatLng) {
        var nearestGym: GymLocation? = null
        var minDistance = Double.MAX_VALUE
        for (gym in gymLocations) {
            val distance = calculateDistance(currentLocation, gym.latLng)
            if (distance < minDistance) {
                minDistance = distance
                nearestGym = gym
            }
        }
        nearestGym?.let { gym ->
            lifecycleScope.launch {
                val exists = db.studioDao().getAllStudios().any { it.name == gym.name }
                if (!exists) saveStudio(gym)
            }
        }
    }

    private fun calculateDistance(start: LatLng, end: LatLng): Double {
        val earthRadius = 6371000.0
        val dLat = Math.toRadians(end.latitude - start.latitude)
        val dLng = Math.toRadians(end.longitude - start.longitude)
        val a = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(start.latitude)) * cos(Math.toRadians(end.latitude)) * sin(dLng / 2) * sin(dLng / 2)
        return earthRadius * 2 * atan2(sqrt(a), sqrt(1 - a))
    }

    override fun onMapReady(map: GoogleMap) {
        googleMap = map
        lifecycleScope.launch {
            val syncedStudios = db.studioDao().getAllStudios()
            renderMapMarkers(map, syncedStudios)
        }
        map.setOnInfoWindowClickListener { marker ->
            gymLocations.find { it.name == marker.title }?.let { saveStudio(it) }
        }
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(50.5, 7.5), 8f))
    }

    private fun renderMapMarkers(map: GoogleMap, syncedStudios: List<StudioEntity>) {
        map.clear()
        val addedNames = mutableSetOf<String>()
        syncedStudios.forEach { studio ->
            if (studio.latitude != 0.0 || studio.longitude != 0.0) {
                val snippetText = listOf(studio.address, "Auslastung: ${studio.occupancy.ifBlank { "gut besucht" }}")
                    .filter { it.isNotBlank() }
                    .joinToString(" • ")
                map.addMarker(
                    MarkerOptions()
                        .position(LatLng(studio.latitude, studio.longitude))
                        .title(studio.name)
                        .snippet(snippetText)
                )
                addedNames.add(studio.name.lowercase())
            }
        }
        gymLocations.forEach { gym ->
            if (gym.name.lowercase() !in addedNames) {
                map.addMarker(MarkerOptions().position(gym.latLng).title(gym.name).snippet(gym.address))
            }
        }
    }

    private fun saveStudio(gym: GymLocation) {
        lifecycleScope.launch {
            val exists = db.studioDao().getAllStudios().any { it.name == gym.name }
            if (!exists) {
                db.studioDao().insertStudio(StudioEntity(
                    name = gym.name, 
                    address = gym.address,
                    phone = gym.phone,
                    reviewUrl = gym.reviewUrl,
                    latitude = gym.latLng.latitude,
                    longitude = gym.latLng.longitude
                ))
                
                // Neue Logik: Übungen für dieses Studio laden
                try {
                    val studioMuscles = FirestoreSyncHelper.fetchMusclesForStudio(gym.name)
                    if (studioMuscles.isNotEmpty()) {
                        db.muscleDao().deleteMusclesByStudio(gym.name)
                        db.muscleDao().insertMuscles(studioMuscles)
                        Log.d("StudiosActivity", "Synced ${studioMuscles.size} exercises for ${gym.name}")
                    } else if (gym.name == "Lohmar") {
                        // Fallback/Initialisierung für Lohmar, falls Cloud noch leer
                        val lohmar = StudioDataInitializer.getLohmarExercises()
                        db.muscleDao().insertMuscles(lohmar)
                        StudioDataInitializer.syncStudioDataToCloud("Lohmar")
                    }
                } catch (e: Exception) {
                    Log.e("StudiosActivity", "Error syncing studio exercises: ${e.message}")
                }

                loadStudios()
            }
        }
    }

    private fun observeStudios() {
        lifecycleScope.launch {
            db.studioDao().getAllStudiosFlow().collectLatest { allStudios ->
                renderStudioList(allStudios)
                googleMap?.let { map -> renderMapMarkers(map, allStudios) }
            }
        }
    }

    private fun loadStudios() {
        lifecycleScope.launch {
            val allStudios = db.studioDao().getAllStudios()
            renderStudioList(allStudios)
        }
    }

    private fun renderStudioList(allStudios: List<StudioEntity>) {
        val listItems = mutableListOf<StudioListItem>()

        val favorite = allStudios.find { it.isFavorite }
        val others = allStudios.filter { !it.isFavorite }.sortedBy { it.name }

        if (favorite != null) {
            listItems.add(StudioListItem.Header("Favorit"))
            listItems.add(StudioListItem.Studio(favorite))
        }

        if (others.isNotEmpty()) {
            listItems.add(StudioListItem.Header("Weitere Studios"))
            others.forEach { listItems.add(StudioListItem.Studio(it)) }
        }

        adapter.updateItems(listItems)
    }

    private fun deleteStudio(studio: StudioEntity) {
        lifecycleScope.launch {
            db.studioDao().deleteStudio(studio.id)
            loadStudios()
        }
    }

    inner class StudioAdapter(
        private var items: List<StudioListItem>,
        private val onDeleteClick: (StudioEntity) -> Unit
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private val TYPE_HEADER = 0
        private val TYPE_STUDIO = 1

        override fun getItemViewType(position: Int) = when (items[position]) {
            is StudioListItem.Header -> TYPE_HEADER
            is StudioListItem.Studio -> TYPE_STUDIO
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            return if (viewType == TYPE_HEADER) {
                val view = LayoutInflater.from(parent.context).inflate(R.layout.item_studio_header, parent, false)
                HeaderViewHolder(view)
            } else {
                val view = LayoutInflater.from(parent.context).inflate(R.layout.item_studio, parent, false)
                StudioViewHolder(view)
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val item = items[position]
            if (holder is HeaderViewHolder && item is StudioListItem.Header) {
                holder.tvTitle.text = item.title
            } else if (holder is StudioViewHolder && item is StudioListItem.Studio) {
                val studio = item.studio
                holder.tvName.text = studio.name
                holder.tvAddress.text = studio.address

                holder.btnFavorite.setImageResource(if (studio.isFavorite) android.R.drawable.btn_star_big_on else android.R.drawable.btn_star_big_off)
                holder.btnFavorite.setColorFilter(if (studio.isFavorite) android.graphics.Color.parseColor("#FFD700") else android.graphics.Color.parseColor("#808080"))
                holder.btnFavorite.setOnClickListener {
                    lifecycleScope.launch {
                        db.studioDao().clearAllFavorites()
                        db.studioDao().setFavorite(studio.id)
                        
                        // Update favoriteStudio in Firestore
                        try {
                            val currentUser = db.userDao().getCurrentUser()
                            if (currentUser != null) {
                                val docId = currentUser.uid.ifEmpty { currentUser.username.lowercase().trim() }
                                FirebaseFirestore.getInstance()
                                    .collection("users")
                                    .document(docId)
                                    .update("favoriteStudio", studio.name)
                            }
                        } catch (e: Exception) { }

                        loadStudios()
                    }
                }
                holder.btnDelete.setOnClickListener { onDeleteClick(studio) }
                
                // Echte Live-Auslastung aus Room / Firestore (gesteuert via WebTool FK)
                val statusRaw = studio.occupancy.ifBlank { "gut besucht" }
                val statusLower = statusRaw.lowercase()
                val (color, fillRatio) = when {
                    statusLower.contains("wenig") || statusLower.contains("gering") || statusLower.contains("leer") ->
                        android.graphics.Color.GREEN to 0.25f
                    statusLower.contains("gut") || statusLower.contains("mittel") || statusLower.contains("normal") ->
                        android.graphics.Color.YELLOW to 0.50f
                    statusLower.contains("stark") || statusLower.contains("hoch") ->
                        android.graphics.Color.parseColor("#FFA500") to 0.80f
                    statusLower.contains("voll") || statusLower.contains("ausgelastet") ->
                        android.graphics.Color.RED to 1.0f
                    else ->
                        android.graphics.Color.YELLOW to 0.50f
                }
                holder.tvOccupancyStatus.text = statusRaw
                holder.viewOccupancyBar.setBackgroundColor(color)
                val params = holder.viewOccupancyBar.layoutParams
                holder.itemView.post {
                    val maxWidth = (holder.itemView.width - (32 * holder.itemView.resources.displayMetrics.density).toInt()).coerceAtLeast(1)
                    params.width = (maxWidth * fillRatio).toInt().coerceAtLeast(12)
                    holder.viewOccupancyBar.layoutParams = params
                }
            }
        }

        override fun getItemCount() = items.size
        fun updateItems(newItems: List<StudioListItem>) {
            items = newItems
            notifyDataSetChanged()
        }
    }

    class HeaderViewHolder(view: View) : RecyclerView.ViewHolder(view) { val tvTitle: TextView = view.findViewById(R.id.tvHeaderTitle) }
    class StudioViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvStudioName)
        val tvAddress: TextView = view.findViewById(R.id.tvStudioAddress)
        val viewOccupancyBar: View = view.findViewById(R.id.viewOccupancyBar)
        val tvOccupancyStatus: TextView = view.findViewById(R.id.tvOccupancyStatus)
        val btnFavorite: ImageButton = view.findViewById(R.id.btnFavoriteStudio)
        val btnDelete: ImageButton = view.findViewById(R.id.btnDeleteStudio)
    }
}
