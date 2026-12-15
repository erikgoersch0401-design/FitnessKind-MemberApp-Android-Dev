package com.example.fitnesskindv6

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.EditText
import android.widget.Button
import android.view.Gravity
import android.graphics.Color
import android.content.Intent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide

class ChatImageViewerActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_chat_image_viewer)

        val imageUris = intent.getParcelableArrayListExtra<Uri>("imageUris") ?: emptyList<Uri>()
        val mediaUrls = intent.getStringArrayListExtra("mediaUrls") ?: emptyList<String>()
        val overlayJson = intent.getStringExtra("mediaOverlayJson") ?: ""
        val mediaMime = intent.getStringExtra("mediaMime") ?: ""

        val viewerOverlay = findViewById<MediaOverlayView>(R.id.viewerOverlayView)
        if (overlayJson.isNotEmpty()) {
            viewerOverlay.visibility = android.view.View.VISIBLE
            viewerOverlay.isEnabled = false
            viewerOverlay.loadFromJson(overlayJson)
        }

        findViewById<ImageButton>(R.id.btnBackViewer).setOnClickListener { finish() }

        val firstUrl = mediaUrls.firstOrNull() ?: ""
        findViewById<TextView>(R.id.tvViewerTime).text =
            "Erhalten am " + SimpleDateFormat("dd.MM.yyyy, HH:mm", Locale.GERMANY).format(Date())
        findViewById<Button>(R.id.btnViewerDownload).setOnClickListener {
            if (firstUrl.isNotEmpty()) startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(firstUrl)))
        }
        findViewById<Button>(R.id.btnViewerInfo).setOnClickListener {
            android.widget.Toast.makeText(this,
                if (firstUrl.contains(".pdf", true)) "PDF-Datei" else if (firstUrl.contains(".mp4", true)) "Video" else "Bild",
                android.widget.Toast.LENGTH_SHORT).show()
        }
        findViewById<ImageButton>(R.id.btnViewerSend).setOnClickListener { finish() }

        val rv = findViewById<RecyclerView>(R.id.rvImageViewer)
        rv.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        
        val combined = mutableListOf<Any>()
        combined.addAll(imageUris)
        combined.addAll(mediaUrls)
        
        rv.adapter = ViewerAdapter(combined)
        
        val snapHelper = PagerSnapHelper()
        snapHelper.attachToRecyclerView(rv)
    }

    inner class ViewerAdapter(private val items: List<Any>) : RecyclerView.Adapter<ViewerAdapter.ViewHolder>() {
        inner class ViewHolder(val iv: ImageView) : RecyclerView.ViewHolder(iv)
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_viewer_image, parent, false) as ImageView
            return ViewHolder(view)
        }
        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = items[position]
            Glide.with(holder.iv.context).load(item).into(holder.iv)
            val url = item.toString()
            if (url.contains(".pdf", true)) {
                holder.iv.setImageResource(R.drawable.ic_image_placeholder)
                holder.iv.setOnClickListener {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    } catch (_: Exception) {}
                }
                android.widget.Toast.makeText(holder.iv.context, "Tippen um PDF zu öffnen", android.widget.Toast.LENGTH_SHORT).show()
            } else if (url.contains(".mp4", true) || url.contains(".mov", true) || url.contains(".webm", true)) {
                Glide.with(holder.iv.context).load(item)
                    .placeholder(R.drawable.ic_play_arrow)
                    .error(R.drawable.ic_play_arrow)
                    .into(holder.iv)
                holder.iv.setOnClickListener {
                    val ctx = holder.iv.context
                    val videoView = android.widget.VideoView(ctx)
                    val controller = android.widget.MediaController(ctx)
                    controller.setAnchorView(videoView)
                    videoView.setMediaController(controller)
                    videoView.setVideoURI(Uri.parse(url))
                    val dialog = android.app.AlertDialog.Builder(ctx)
                        .setView(videoView)
                        .setPositiveButton("Schliessen") { d, _ -> videoView.stopPlayback(); d.dismiss() }
                        .create()
                    dialog.show()
                    videoView.setOnPreparedListener { it.start() }
                }
                android.widget.Toast.makeText(holder.iv.context, "Tippen zum Abspielen", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        override fun getItemCount() = items.size
    }
}