package com.example.fitnesskindv6

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.MapsInitializer
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class StudioMapActivity : AppCompatActivity(), OnMapReadyCallback {

    private lateinit var mapView: MapView
    private lateinit var llPermissionInfo: LinearLayout
    private lateinit var btnSaveStudio: Button
    private var googleMap: GoogleMap? = null
    private var selectedMarker: Marker? = null
    private val db by lazy { AppDatabase.getDatabase(this) }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                      permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            showMap()
        } else {
            hideMap()
            Toast.makeText(this, "Standortberechtigung wird benötigt", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        // Einheitliche Karten-Anwendung: keine zweite Map, direkt zu CommunityMapActivity weiterleiten
        val unifiedIntent = android.content.Intent(this, CommunityMapActivity::class.java).apply {
            putExtra(CommunityMapActivity.EXTRA_MAP_MODE, CommunityMapActivity.MODE_STUDIOS)
        }
        startActivity(unifiedIntent)
        finish()
        return
    }

    @Suppress("unused")
    private fun legacyOnCreateUnused(savedInstanceState: Bundle?) {
        
        // Absturzsicherung: Maps vorab initialisieren
        try {
            MapsInitializer.initialize(applicationContext)
        } catch (e: Exception) {
            e.printStackTrace()
        }

        setContentView(R.layout.activity_studio_map)

        mapView = findViewById(R.id.mapView)
        llPermissionInfo = findViewById(R.id.llPermissionInfo)
        btnSaveStudio = findViewById(R.id.btnSaveStudio)
        val btnGrantPermission = findViewById<Button>(R.id.btnGrantPermission)
        val btnBack = findViewById<ImageButton>(R.id.btnBack)

        btnBack.setOnClickListener { finish() }

        btnSaveStudio.setOnClickListener {
            selectedMarker?.let { marker ->
                saveStudio(marker.title ?: "Unbekanntes Studio", marker.position)
            }
        }

        btnGrantPermission.setOnClickListener {
            requestPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }

        // Wichtig: MapView benötigt Lifecycle-Aufrufe
        try {
            mapView.onCreate(savedInstanceState)
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "Fehler beim Laden der Karte", Toast.LENGTH_SHORT).show()
        }

        if (hasLocationPermission()) {
            showMap()
        } else {
            hideMap()
        }
    }

    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun showMap() {
        llPermissionInfo.visibility = View.GONE
        mapView.visibility = View.VISIBLE
        mapView.getMapAsync(this)
    }

    private fun hideMap() {
        llPermissionInfo.visibility = View.VISIBLE
        mapView.visibility = View.GONE
        btnSaveStudio.visibility = View.GONE
    }

    override fun onMapReady(map: GoogleMap) {
        googleMap = map
        
        // Standard-Ausschnitt (Berlin als Fallback)
        val defaultLocation = LatLng(52.5200, 13.4050)
        googleMap?.moveCamera(CameraUpdateFactory.newLatLngZoom(defaultLocation, 12f))
        
        // Demo Studios hinzufügen
        val studios = listOf(
            LatLng(52.5200, 13.4050) to "FitnessKind Hauptstudio",
            LatLng(52.5300, 13.4150) to "FitnessKind Nord",
            LatLng(52.5100, 13.3950) to "FitnessKind Süd"
        )

        for (studio in studios) {
            googleMap?.addMarker(MarkerOptions().position(studio.first).title(studio.second))
        }

        googleMap?.setOnMarkerClickListener { marker ->
            selectedMarker = marker
            btnSaveStudio.visibility = View.VISIBLE
            false
        }

        googleMap?.setOnMapClickListener {
            selectedMarker = null
            btnSaveStudio.visibility = View.GONE
        }

        if (hasLocationPermission()) {
            try {
                googleMap?.isMyLocationEnabled = true
            } catch (e: SecurityException) {
                e.printStackTrace()
            }
        }
    }

    private fun saveStudio(name: String, position: LatLng) {
        lifecycleScope.launch(Dispatchers.IO) {
            val studio = StudioEntity(
                name = name,
                latitude = position.latitude,
                longitude = position.longitude
            )
            db.studioDao().insertStudio(studio)
            
            // Sync with Firestore for own profile visibility
            syncStudiosWithFirestore()

            withContext(Dispatchers.Main) {
                Toast.makeText(this@StudioMapActivity, "$name gespeichert!", Toast.LENGTH_SHORT).show()
                btnSaveStudio.visibility = View.GONE
            }
        }
    }

    private suspend fun syncStudiosWithFirestore() {
        val user = db.userDao().getCurrentUser() ?: return
        val studios = db.studioDao().getAllStudios().map { it.name }
        
        com.google.firebase.firestore.FirebaseFirestore.getInstance()
            .collection("users")
            .document(user.username)
            .update("studios", studios)
    }

    // Unverzichtbare Lifecycle-Methoden für MapView
    override fun onStart() {
        super.onStart()
        if (::mapView.isInitialized) mapView.onStart()
    }

    override fun onResume() {
        super.onResume()
        if (::mapView.isInitialized) mapView.onResume()
    }

    override fun onPause() {
        super.onPause()
        if (::mapView.isInitialized) mapView.onPause()
    }

    override fun onStop() {
        super.onStop()
        if (::mapView.isInitialized) mapView.onStop()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::mapView.isInitialized) mapView.onDestroy()
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (::mapView.isInitialized) mapView.onLowMemory()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::mapView.isInitialized) mapView.onSaveInstanceState(outState)
    }
}