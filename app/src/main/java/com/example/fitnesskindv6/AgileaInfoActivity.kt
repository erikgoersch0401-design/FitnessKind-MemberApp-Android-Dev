package com.example.fitnesskindv6

import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

class AgileaInfoActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeHelper.applyTheme(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_agilea_info)

        val root = findViewById<View>(android.R.id.content)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
            windowInsets
        }

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
            finish()
        }

        setupAccordion(
            R.id.headerWasIstAgilea,
            R.id.contentWasIstAgilea,
            R.id.ivArrowWasIst
        )
        setupAccordion(
            R.id.headerRegistrierung,
            R.id.contentRegistrierung,
            R.id.ivArrowRegistrierung
        )
        setupAccordion(
            R.id.headerKategorien,
            R.id.contentKategorien,
            R.id.ivArrowKategorien
        )
    }

    private fun setupAccordion(headerId: Int, contentId: Int, arrowId: Int) {
        val header = findViewById<LinearLayout>(headerId)
        val content = findViewById<TextView>(contentId)
        val arrow = findViewById<ImageView>(arrowId)

        header.setOnClickListener {
            if (content.visibility == View.VISIBLE) {
                content.visibility = View.GONE
                arrow.setImageResource(R.drawable.ic_plus)
            } else {
                content.visibility = View.VISIBLE
                arrow.setImageResource(R.drawable.ic_minus)
            }
        }
    }
}
