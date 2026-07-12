package com.example.fitnesskindv6

import android.Manifest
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CommunityMapActivity : AppCompatActivity(), OnMapReadyCallback {

    private lateinit var mapView: MapView
    private var googleMap: GoogleMap? = null
    private val dbLocal by lazy { AppDatabase.getDatabase(this) }
    private val dbFirestore = Firebase.firestore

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

        mapView = findViewById(R.id.communityMapView)
        val btnBack = findViewById<ImageButton>(R.id.btnBack)

        btnBack.setOnClickListener { finish() }

        mapView.onCreate(savedInstanceState)
        mapView.getMapAsync(this)
    }

    override fun onMapReady(map: GoogleMap) {
        googleMap = map
        
        // Custom Styling or Default
        val defaultLocation = LatLng(50.3567, 7.5995) // Region Koblenz/Euskirchen als Mitte
        googleMap?.moveCamera(CameraUpdateFactory.newLatLngZoom(defaultLocation, 10f))

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            enableMyLocation()
        } else {
            requestPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION))
        }

        loadStudios()
        loadCommunity()
    }

    private fun enableMyLocation() {
        try {
            googleMap?.isMyLocationEnabled = true
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }

    private fun loadStudios() {
        lifecycleScope.launch(Dispatchers.IO) {
            val studios = dbLocal.studioDao().getAllStudios()
            withContext(Dispatchers.Main) {
                studios.forEach { studio ->
                    googleMap?.addMarker(
                        MarkerOptions()
                            .position(LatLng(studio.latitude, studio.longitude))
                            .title(studio.name)
                            .snippet(studio.address)
                            .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_RED))
                    )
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
                    val lat = user.latitude
                    val lon = user.longitude
                    val name = user.username
                    val isMember = user.isMember

                    if (lat != null && lon != null) {
                        val markerIcon = if (user.bitMeConfig != null) {
                            createBitMeMarker(user.bitMeConfig)
                        } else {
                            createColoredMarker(if (isMember) Color.BLUE else Color.CYAN)
                        }

                        googleMap?.addMarker(
                            MarkerOptions()
                                .position(LatLng(lat, lon))
                                .title(name)
                                .snippet(if (isMember) "Mitglied" else "Interessent")
                                .icon(markerIcon)
                        )
                    }
                }
            }
    }

    private fun createBitMeMarker(config: BitMeConfiguration): BitmapDescriptor {
        val size = 120
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Draw a background circle
        val paint = Paint().apply {
            color = Color.WHITE
            isAntiAlias = true
            setShadowLayer(4f, 0f, 2f, Color.GRAY)
        }
        canvas.drawCircle(size / 2f, size / 2f, size / 2.2f, paint)

        // Render the BitMe layers onto the bitmap
        val layers = listOfNotNull(
            config.bodyResId, config.headResId, config.hairResId,
            config.eyesResId, config.eyebrowsResId, config.noseResId, config.mouthResId
        )

        layers.forEach { resId ->
            if (resId != 0) {
                val drawable = ContextCompat.getDrawable(this, resId)
                drawable?.setBounds(20, 20, size - 20, size - 20)
                drawable?.draw(canvas)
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

    override fun onResume() { super.onResume(); mapView.onResume() }
    override fun onPause() { super.onPause(); mapView.onPause() }
    override fun onDestroy() { super.onDestroy(); mapView.onDestroy() }
    override fun onLowMemory() { super.onLowMemory(); mapView.onLowMemory() }
}