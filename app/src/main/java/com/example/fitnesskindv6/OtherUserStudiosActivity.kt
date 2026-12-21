package com.example.fitnesskindv6

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MarkerOptions
import com.google.firebase.firestore.FirebaseFirestore

class OtherUserStudiosActivity : AppCompatActivity(), OnMapReadyCallback {

    private var googleMap: GoogleMap? = null
    private var username: String = ""
    private var studios: List<String> = emptyList()
    private var favoriteStudio: String = ""
    private var currentStudio: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_other_user_studios)
        supportActionBar?.hide()

        val viewUsername = intent.getStringExtra("view_username") ?: "Nutzer"
        username = viewUsername
        studios = intent.getStringArrayListExtra("studios") ?: arrayListOf()
        favoriteStudio = intent.getStringExtra("favoriteStudio") ?: ""
        currentStudio = intent.getStringExtra("currentStudio") ?: ""

        findViewById<TextView>(R.id.tvTitle).text = "Studios von @$viewUsername"

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.topHotbar)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(0, systemBars.top, 0, 0)
            insets
        }

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
            finish()
        }

        val mapFragment = supportFragmentManager.findFragmentById(R.id.mapFragment) as SupportMapFragment
        mapFragment.getMapAsync(this)

        setupRecyclerView()
    }

    private fun setupRecyclerView() {
        val rv = findViewById<RecyclerView>(R.id.rvOtherStudios)
        val tvEmpty = findViewById<TextView>(R.id.tvEmptyHint)

        if (studios.isEmpty()) {
            tvEmpty.visibility = View.VISIBLE
            rv.visibility = View.GONE
        } else {
            tvEmpty.visibility = View.GONE
            rv.visibility = View.VISIBLE
            
            // Sort: Favorite first, then A-Z
            val sortedList = studios.sortedWith(compareBy({ it != favoriteStudio }, { it }))
            
            rv.layoutManager = LinearLayoutManager(this)
            rv.adapter = OtherStudioAdapter(sortedList, favoriteStudio, currentStudio, username)
        }
    }

    override fun onMapReady(map: GoogleMap) {
        googleMap = map
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(50.9375, 6.9603), 7.5f))

        if (studios.isEmpty()) return

        FirebaseFirestore.getInstance().collection("studios").get()
            .addOnSuccessListener { snap ->
                val coordsByKey = mutableMapOf<String, LatLng>()
                for (doc in snap.documents) {
                    val name = (doc.getString("name") ?: doc.id).trim()
                    val lat = doc.getDouble("latitude") ?: doc.getDouble("lat") ?: 0.0
                    val lng = doc.getDouble("longitude") ?: doc.getDouble("lng") ?: 0.0
                    if (name.isNotBlank() && (lat != 0.0 || lng != 0.0)) {
                        coordsByKey[name.lowercase()] = LatLng(lat, lng)
                    }
                }

                val boundsBuilder = LatLngBounds.Builder()
                var markersCount = 0

                for (studioName in studios) {
                    val coords = coordsByKey[studioName.trim().lowercase()]
                    if (coords != null) {
                        val isCurrent = studioName == currentStudio
                        val markerTitle = if (isCurrent) "$studioName ($username trainiert gerade)" else studioName

                        map.addMarker(
                            MarkerOptions()
                                .position(coords)
                                .title(markerTitle)
                                .icon(BitmapDescriptorFactory.defaultMarker(
                                    if (isCurrent) BitmapDescriptorFactory.HUE_AZURE else BitmapDescriptorFactory.HUE_RED
                                ))
                        )?.apply {
                            if (isCurrent) showInfoWindow()
                        }

                        boundsBuilder.include(coords)
                        markersCount++
                    }
                }

                if (markersCount > 0) {
                    val bounds = boundsBuilder.build()
                    map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 150))
                }
            }
    }

    class OtherStudioViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val card: com.google.android.material.card.MaterialCardView = view as com.google.android.material.card.MaterialCardView
        val tvName: TextView = view.findViewById(R.id.tvStudioName)
        val tvAddress: TextView = view.findViewById(R.id.tvStudioAddress)
        val tvStatus: TextView = view.findViewById(R.id.tvOccupancyStatus)
        val btnFav: ImageButton = view.findViewById(R.id.btnFavoriteStudio)
        val btnDel: ImageButton = view.findViewById(R.id.btnDeleteStudio)
        val viewOccupancyBar: View = view.findViewById(R.id.viewOccupancyBar)
    }

    inner class OtherStudioAdapter(
        private val items: List<String>,
        private val fav: String,
        private val curr: String,
        private val ownerName: String
    ) : RecyclerView.Adapter<OtherStudioViewHolder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): OtherStudioViewHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_studio, parent, false)
            return OtherStudioViewHolder(v)
        }

        override fun onBindViewHolder(holder: OtherStudioViewHolder, position: Int) {
            val name = items[position]
            holder.tvName.text = name
            holder.tvAddress.text = "Studio in deiner Nähe" // Platzhalter
            holder.btnDel.visibility = View.GONE
            holder.viewOccupancyBar.visibility = View.GONE
            
            val isFav = name == fav
            val isCurr = name == curr

            holder.btnFav.setImageResource(
                if (isFav) android.R.drawable.btn_star_big_on 
                else android.R.drawable.btn_star_big_off
            )
            holder.btnFav.setColorFilter(if (isFav) Color.parseColor("#FFD700") else Color.GRAY)
            holder.btnFav.isEnabled = false 

            if (isCurr) {
                // Goldener Rahmen
                holder.card.strokeColor = Color.parseColor("#FFD700")
                holder.card.strokeWidth = (3 * holder.itemView.resources.displayMetrics.density).toInt()
                holder.tvStatus.text = "AKTUELL: @$ownerName trainiert gerade hier!"
                holder.tvStatus.setTextColor(Color.parseColor("#FFD700"))
                holder.tvStatus.visibility = View.VISIBLE
            } else {
                holder.card.strokeWidth = 0
                holder.tvStatus.text = ""
                holder.tvStatus.visibility = View.GONE
            }
        }

        override fun getItemCount() = items.size
    }
}
