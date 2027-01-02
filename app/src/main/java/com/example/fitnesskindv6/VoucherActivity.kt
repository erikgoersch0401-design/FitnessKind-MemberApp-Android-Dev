package com.example.fitnesskindv6

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.*

class VoucherActivity : AppCompatActivity() {

    private lateinit var btnTabValid: Button
    private lateinit var btnTabExpired: Button
    private var showExpired = false
    private val db by lazy { AppDatabase.getDatabase(this) }
    private val TAG = "VoucherActivity"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_voucher)

        initViews()
        setupListeners()
        observeVoucherPromo()
    }

    private fun observeVoucherPromo() {
        CloudContentSyncManager.startRealtimeSync(this)
        val cardPromo = findViewById<View>(R.id.cardVoucherPromo) ?: return
        val tvTitle = findViewById<TextView>(R.id.tvVoucherPromoTitle)
        val tvCode = findViewById<TextView>(R.id.tvVoucherPromoCode)
        val tvDesc = findViewById<TextView>(R.id.tvVoucherPromoDesc)

        lifecycleScope.launch {
            CloudContentSyncManager.dashboardConfig.collectLatest { config ->
                val activeLang = AppLanguageManager.getActiveLanguage()
                val promoAllowed = AppLanguageManager.shouldDisplayCloudItemForActiveLanguage(config.slotLanguages["voucher_promo"])
                if (promoAllowed && config.voucherPromoActive && (config.voucherPromoTitle.isNotBlank() || config.voucherPromoCode.isNotBlank() || config.voucherPromoDesc.isNotBlank())) {
                    cardPromo.visibility = View.VISIBLE
                    tvTitle.text = ScriptBidiHelper.formatForDisplay(config.voucherPromoTitle.ifBlank { "Aktuelle Studio-Aktion" }, activeLang)
                    ScriptBidiHelper.applyToTextView(tvTitle, activeLang)
                    if (config.voucherPromoCode.isNotBlank()) {
                        tvCode.text = ScriptBidiHelper.formatForDisplay("Code: ${config.voucherPromoCode}", activeLang)
                        ScriptBidiHelper.applyToTextView(tvCode, activeLang)
                        tvCode.visibility = View.VISIBLE
                        cardPromo.setOnClickListener {
                            val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Promo-Code", config.voucherPromoCode))
                            Toast.makeText(this@VoucherActivity, "Code '${config.voucherPromoCode}' kopiert", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        tvCode.visibility = View.GONE
                        cardPromo.setOnClickListener(null)
                    }
                    if (config.voucherPromoDesc.isNotBlank()) {
                        tvDesc.text = ScriptBidiHelper.formatForDisplay(config.voucherPromoDesc, activeLang)
                        ScriptBidiHelper.applyToTextView(tvDesc, activeLang)
                        tvDesc.visibility = View.VISIBLE
                    } else {
                        tvDesc.visibility = View.GONE
                    }
                } else {
                    cardPromo.visibility = View.GONE
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        loadVouchers()
    }

    private fun initViews() {
        btnTabValid = findViewById(R.id.btnTabValid)
        btnTabExpired = findViewById(R.id.btnTabExpired)
        updateTabStates()
    }

    private fun setupListeners() {
        findViewById<View>(R.id.btnBack).setOnClickListener {
            lifecycleScope.launch {
                val user = db.userDao().getCurrentUser()
                if (user == null || user.isGuest) {
                    val intent = Intent(this@VoucherActivity, LoginActivity::class.java)
                    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    startActivity(intent)
                    finish()
                } else {
                    val intent = Intent(this@VoucherActivity, ProfileActivity::class.java)
                    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    startActivity(intent)
                    finish()
                }
            }
        }

        btnTabValid.setOnClickListener {
            showExpired = false
            updateTabStates()
            loadVouchers()
        }

        btnTabExpired.setOnClickListener {
            showExpired = true
            updateTabStates()
            loadVouchers()
        }
    }

    private fun updateTabStates() {
        btnTabValid.isSelected = !showExpired
        btnTabExpired.isSelected = showExpired

        val activeColor = ThemeHelper.getColorFromAttr(this, R.attr.text_primary)
        val inactiveColor = ThemeHelper.getColorFromAttr(this, R.attr.text_secondary)

        btnTabValid.setTextColor(if (!showExpired) activeColor else inactiveColor)
        btnTabValid.setTypeface(null, if (!showExpired) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)

        btnTabExpired.setTextColor(if (showExpired) activeColor else inactiveColor)
        btnTabExpired.setTypeface(null, if (showExpired) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
    }

    private fun loadVouchers() {
        val rvVouchers = findViewById<RecyclerView>(R.id.rvVouchers)
        val tvNoVouchers = findViewById<TextView>(R.id.tvNoVouchers)
        
        rvVouchers.layoutManager = LinearLayoutManager(this)
        
        lifecycleScope.launch {
            val userIdentifier = GuestManager.getOrCreateIdentifier(this@VoucherActivity)
            val currentUser = db.userDao().getCurrentUser()

            // 1. Load local winners immediately
            val allLocal = db.contestDao().getAllEntries()
            Log.d(TAG, "All local entries: ${allLocal.size}")
            
            // Retroactive fix: Mark all entries as winners so they appear in the list
            val winnersToFix = allLocal.filter { !it.isWinner }
            winnersToFix.forEach { 
                it.isWinner = true
                db.contestDao().deleteEntry(it) // Re-insert with same ID doesn't work well without @Update, so we replace
                db.contestDao().insertEntry(it) 
            }

            var winners = db.contestDao().getWinnersByIdentifier(userIdentifier)
            Log.d(TAG, "Winners for $userIdentifier: ${winners.size}")
            updateUI(winners, rvVouchers, tvNoVouchers)

            // 2. Cloud Sync for logged in Users
            if (currentUser != null && !currentUser.isGuest) {
                try {
                    val snapshot = Firebase.firestore
                        .collection("contest_entries")
                        .whereEqualTo("identifier", currentUser.uid)
                        .get()
                        .await()
                    
                    if (!snapshot.isEmpty) {
                        var hasNew = false
                        for (doc in snapshot.documents) {
                            try {
                                val remote = doc.toObject(ContestEntry::class.java)
                                if (remote != null) {
                                    // Match by timestamp AND identifier (since identifier might have changed during migration)
                                    // or just rely on Firestore doc structure
                                    val exists = winners.any { 
                                        it.timestamp == remote.timestamp && it.prizeName == remote.prizeName 
                                    }
                                    if (!exists) {
                                        // Ensure isWinner is set if it came from Firestore winners collection
                                        remote.isWinner = true
                                        db.contestDao().insertEntry(remote)
                                        hasNew = true
                                    }
                                }
                            } catch (e: Exception) {
                                Log.e(TAG, "Error parsing remote entry: ${e.message}")
                            }
                        }
                        if (hasNew) {
                            winners = db.contestDao().getWinnersByIdentifier(userIdentifier)
                            updateUI(winners, rvVouchers, tvNoVouchers)
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Cloud sync failed: ${e.message}")
                }
            }
        }
    }

    private fun updateUI(allWinners: List<ContestEntry>, rv: RecyclerView, tvEmpty: TextView) {
        val now = System.currentTimeMillis()
        val sixtyDaysMillis = 60L * 24 * 60 * 60 * 1000

        // Delete logic for non-V2 expired vouchers (triggered when viewing expired tab)
        if (showExpired) {
            val toDelete = allWinners.filter { entry ->
                val isExpired = (now - entry.timestamp > sixtyDaysMillis)
                isExpired && !entry.isV2
            }
            if (toDelete.isNotEmpty()) {
                lifecycleScope.launch {
                    toDelete.forEach { db.contestDao().deleteEntry(it) }
                }
            }
        }

        val filtered = allWinners.filter { entry ->
            val isGuest = entry.identifier.startsWith("guest_")
            val sixtyDaysMillis = 60L * 24 * 60 * 60 * 1000
            val isExpired = isGuest && (now - entry.timestamp > sixtyDaysMillis)
            
            if (showExpired) {
                // In History, we show expired Guest vouchers (V2 only) 
                // Members don't have expired vouchers in this logic
                isExpired && entry.isV2
            } else {
                // In Valid, we show all non-expired vouchers (all Member vouchers + fresh Guest ones)
                !isExpired
            }
        }

        if (filtered.isEmpty()) {
            tvEmpty.visibility = View.VISIBLE
            rv.visibility = View.GONE
        } else {
            tvEmpty.visibility = View.GONE
            rv.visibility = View.VISIBLE
            rv.adapter = VoucherAdapter(filtered) { entry ->
                val intent = Intent(this, NewsDetailActivity::class.java).apply {
                    putExtra("title", entry.prizeName)
                    val sdf = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
                    val dateStr = sdf.format(Date(entry.timestamp))
                    
                    val content = StringBuilder()
                    content.append("Herzlichen Glückwunsch!\n\n")
                    content.append("Du hast am $dateStr folgenden Gutschein erhalten:\n\n")
                    content.append("${entry.prizeName}\n\n")
                    
                    if (entry.identifier.startsWith("guest_")) {
                        val sixtyDaysMillis = 60L * 24 * 60 * 60 * 1000
                        val expiryDate = sdf.format(Date(entry.timestamp + sixtyDaysMillis))
                        content.append("Gültig bis: $expiryDate (Gast-Status)\n\n")
                    } else {
                        content.append("Status: Member (Unlimitiert gültig)\n\n")
                    }
                    
                    content.append("Zeige diesen Screen beim Einlösen im Studio vor.")
                    
                    putExtra("content", content.toString())
                    // Optional: set a specific banner for vouchers if needed
                }
                startActivity(intent)
            }
        }
    }
}
