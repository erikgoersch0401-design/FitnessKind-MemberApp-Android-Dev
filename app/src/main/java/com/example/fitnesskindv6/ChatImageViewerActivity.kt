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

        findViewById<ImageButton>(R.id.btnBackViewer).setOnClickListener { finish() }

        // Obere Leiste wie WhatsApp: Erhalten am, Download, Info
        val root = findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0) as? android.view.ViewGroup
        val firstUrl = mediaUrls.firstOrNull() ?: ""
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.argb(180, 0, 0, 0))
            setPadding(48, 24, 24, 24)
        }
        val timeText = TextView(this).apply {
            text = "Erhalten am " + SimpleDateFormat("dd.MM.yyyy, HH:mm", Locale.GERMANY).format(Date())
            setTextColor(Color.WHITE); textSize = 13f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnDownload = Button(this).apply {
            text = "Download"
            setOnClickListener {
                if (firstUrl.isNotEmpty()) {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(firstUrl)))
                }
            }
        }
        val btnInfo = Button(this).apply {
            text = "Info"
            setOnClickListener {
                android.widget.Toast.makeText(this@ChatImageViewerActivity,
                    if (firstUrl.contains(".pdf", true)) "PDF-Datei" else if (firstUrl.contains(".mp4", true)) "Video" else "Bild",
                    android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        bar.addView(timeText); bar.addView(btnDownload); bar.addView(btnInfo)
        root?.addView(bar, 0)

        // Untere Schreibzeile wie WhatsApp
        val captionBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.argb(180, 0, 0, 0))
            setPadding(24, 16, 24, 16)
        }
        val captionInput = EditText(this).apply {
            hint = "Nachricht schreiben…"
            setTextColor(Color.WHITE); setHintTextColor(Color.LTGRAY)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnSendCaption = Button(this).apply {
            text = "Senden"
            setOnClickListener { finish() }
        }
        captionBar.addView(captionInput); captionBar.addView(btnSendCaption)
        root?.addView(captionBar)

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
            Glide.with(holder.iv.context).load(items[position]).into(holder.iv)
        }
        override fun getItemCount() = items.size
    }
}