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

class OtherUserStudiosActivity : AppCompatActivity(), OnMapReadyCallback {

    private var googleMap: GoogleMap? = null
    private var username: String = ""
    private var studios: List<String> = emptyList()
    private var favoriteStudio: String = ""
    private var currentStudio: String = ""

    private val gymCoordinates = mapOf(
        "Bergheim" to LatLng(50.9575, 6.6570),
        "Euskirchen" to LatLng(50.6558, 6.8045),
        "Lohmar" to LatLng(50.8406, 7.2110),
        "Bendorf" to LatLng(50.4137, 7.5866),
        "Koblenz" to LatLng(50.3606, 7.5878),
        "Mülheim-Kärlich" to LatLng(50.3846, 7.5357),
        "Groß-Gerau / Büttelborn" to LatLng(49.9142, 8.5134),
        "FitnessKind Hauptstudio" to LatLng(52.5200, 13.4050),
        "FitnessKind Nord" to LatLng(52.5300, 13.4150),
        "FitnessKind Süd" to LatLng(52.5100, 13.3950)
    )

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
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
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
        
        if (studios.isEmpty()) {
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(50.5, 7.5), 7f))
            return
        }

        val boundsBuilder = LatLngBounds.Builder()
        var markersCount = 0

        for (studioName in studios) {
            val coords = gymCoordinates[studioName]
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
        } else {
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(50.5, 7.5), 7f))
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
