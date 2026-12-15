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
            Glide.with(holder.iv.context).load(items[position]).into(holder.iv)
        }
        override fun getItemCount() = items.size
    }
}