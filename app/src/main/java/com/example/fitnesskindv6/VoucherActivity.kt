package com.example.fitnesskindv6

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.launch

class VoucherActivity : AppCompatActivity() {

    private lateinit var btnTabValid: Button
    private lateinit var btnTabExpired: Button
    private lateinit var tvUserStatus: TextView
    private lateinit var btnBottomLogin: Button
    private lateinit var btnHome: ImageButton
    private var showExpired = false
    private val db by lazy { AppDatabase.getDatabase(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_voucher)

        initViews()
        setupListeners()
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
        setupRecyclerView()
    }

    private fun initViews() {
        btnTabValid = findViewById(R.id.btnTabValid)
        btnTabExpired = findViewById(R.id.btnTabExpired)
        tvUserStatus = findViewById(R.id.tvUserStatus)
        btnBottomLogin = findViewById(R.id.btnBottomLogin)
        btnHome = findViewById(R.id.btnHome)
        
        updateTabStates()
    }

    private fun updateStatus() {
        lifecycleScope.launch {
            val user = db.userDao().getCurrentUser()
            if (user != null) {
                tvUserStatus.text = "Identität: ${user.username}"
                btnBottomLogin.visibility = View.GONE
                btnHome.visibility = View.VISIBLE
                findViewById<View>(R.id.my_afflicationcode).visibility = View.VISIBLE
            } else {
                tvUserStatus.text = "Identität: Gast"
                btnBottomLogin.visibility = View.VISIBLE
                btnHome.visibility = View.GONE
                findViewById<View>(R.id.my_afflicationcode).visibility = View.GONE
            }
        }
    }

    private fun setupListeners() {
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        btnHome.setOnClickListener {
            val intent = android.content.Intent(this, ProfileActivity::class.java)
            intent.flags = android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
            startActivity(intent)
        }

        btnBottomLogin.setOnClickListener {
            val intent = android.content.Intent(this, LoginFormActivity::class.java)
            intent.putExtra("FROM_VOUCHER", true)
            startActivity(intent)
        }

        btnTabValid.setOnClickListener {
            showExpired = false
            updateTabStates()
            setupRecyclerView()
        }

        btnTabExpired.setOnClickListener {
            showExpired = true
            updateTabStates()
            setupRecyclerView()
        }
    }

    private fun updateTabStates() {
        btnTabValid.isSelected = !showExpired
        btnTabExpired.isSelected = showExpired

        val activeColor = ContextCompat.getColor(this, android.R.color.white)
        val inactiveColor = ThemeHelper.getColorFromAttr(this, R.attr.text_secondary)

        btnTabValid.setTextColor(if (!showExpired) activeColor else inactiveColor)
        btnTabExpired.setTextColor(if (showExpired) activeColor else inactiveColor)
    }

    private fun setupRecyclerView() {
        val rvVouchers = findViewById<RecyclerView>(R.id.rvVouchers)
        val tvNoVouchers = findViewById<TextView>(R.id.tvNoVouchers)
        
        rvVouchers.layoutManager = LinearLayoutManager(this)
        
        lifecycleScope.launch {
            // Wir holen den aktuell eingeloggten User (oder null falls Gast)
            val user = db.userDao().getCurrentUser()
            val userIdentifier = if (user != null) "user_${user.id}" else GuestManager.getOrCreateIdentifier(this@VoucherActivity)
            
            val isGuest = userIdentifier.startsWith("guest_")
            val sixtyDaysMillis = 60L * 24 * 60 * 60 * 1000
            val now = System.currentTimeMillis()

            // Lade nur Gutscheine die zum aktuellen User/Gast gehören
            val allWinners = db.contestDao().getWinnersByIdentifier(userIdentifier)
            
            val filteredWinners = allWinners.filter { entry ->
                val isEntryGuest = entry.identifier.startsWith("guest_")
                val isExpired = isEntryGuest && (now - entry.timestamp > sixtyDaysMillis)
                if (showExpired) isExpired else !isExpired
            }
            
            if (filteredWinners.isEmpty()) {
                tvNoVouchers.visibility = View.VISIBLE
                rvVouchers.visibility = View.GONE
            } else {
                tvNoVouchers.visibility = View.GONE
                rvVouchers.visibility = View.VISIBLE
                rvVouchers.adapter = VoucherAdapter(filteredWinners)
            }
        }
    }
}
