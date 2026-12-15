package com.example.fitnesskindv6

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.bumptech.glide.Glide

class MediaPreviewActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = Uri.parse(intent.getStringExtra("MEDIA_URI") ?: run { finish(); return })
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF000000.toInt())
            setPadding(24, 120, 24, 120)
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnClose = Button(this).apply { text = "X" }
        btnClose.setOnClickListener { finish() }
        val title = TextView(this).apply {
            text = "Vorschau"
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 20f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        top.addView(btnClose); top.addView(title)
        root.addView(top)

        val isVideo = contentResolver.getType(uri)?.startsWith("video") == true ||
            uri.toString().contains(".mp4", true)
        if (isVideo) {
            val vv = VideoView(this)
            vv.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            val mc = MediaController(this)
            mc.setAnchorView(vv)
            vv.setMediaController(mc)
            vv.setVideoURI(uri)
            vv.setOnPreparedListener { it.start() }
            root.addView(vv)
        } else {
            val iv = ImageView(this)
            iv.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            iv.scaleType = ImageView.ScaleType.FIT_CENTER
            Glide.with(this).load(uri).into(iv)
            root.addView(iv)
        }

        val caption = EditText(this).apply {
            hint = "Bildunterschrift hinzufuegen ..."
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFFAAAAAA.toInt())
        }
        root.addView(caption)

        val btnSend = Button(this).apply { text = "Senden" }
        btnSend.setOnClickListener {
            val result = Intent().apply {
                putExtra("MEDIA_URI", uri.toString())
                putExtra("CAPTION", caption.text.toString())
            }
            setResult(Activity.RESULT_OK, result)
            finish()
        }
        root.addView(btnSend)
        setContentView(root)
    }
}
