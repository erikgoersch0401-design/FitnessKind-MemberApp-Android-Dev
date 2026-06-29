package com.example.fitnesskindv6

import android.os.Bundle
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class NewsDetailActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_news_detail)

        val title = intent.getStringExtra("title") ?: "News"
        val content = intent.getStringExtra("content") ?: ""
        
        findViewById<TextView>(R.id.tvNewsTitle).text = title
        findViewById<TextView>(R.id.tvNewsContent).text = content
        
        findViewById<ImageButton>(R.id.btnBackNews).setOnClickListener {
            finish()
        }

        // Banner je nach Titel oder URL anpassen
        val ivBanner = findViewById<ImageView>(R.id.ivNewsBanner)
        val imageUrl = intent.getStringExtra("imageUrl")
        NewsBannerManager.setBanner(title, imageUrl, ivBanner)
    }
}