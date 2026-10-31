package com.example.fitnesskindv6

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LoginActivity : AppCompatActivity() {

    // private lateinit var btnQuickLogin: Button // Nicht mehr benötigt da CardView
    private val db by lazy { AppDatabase.getDatabase(this) }

    private val locationPermissionLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) {}
    private val mapPermissionLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_login)

        checkUserSession()

        val loginRoot = findViewById<View>(R.id.loginRoot)
        ViewCompat.setOnApplyWindowInsetsListener(loginRoot) { view, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
            windowInsets
        }

        val cardAnmelden = findViewById<View>(R.id.cardAnmelden)
        val cardRegistrieren = findViewById<View>(R.id.cardRegistrieren)
        val cardJoin = findViewById<View>(R.id.cardJoin)
        val cardQuickLogin = findViewById<View>(R.id.cardQuickLogin)
        val tvHilfe = findViewById<TextView>(R.id.tvHilfe)
        val btnMenu = findViewById<ImageButton>(R.id.btnMenu)
        val tvAppVersion = findViewById<TextView>(R.id.tvAppVersion)

        setupAppVersionInfo(tvAppVersion)

        cardAnmelden.setOnClickListener {
            startActivity(Intent(this, LoginFormActivity::class.java))
        }

        cardRegistrieren.setOnClickListener {
            startActivity(Intent(this, RegisterActivity::class.java))
        }

        cardJoin.setOnClickListener {
            startActivity(Intent(this, JoinActivity::class.java))
        }

        cardQuickLogin.setOnClickListener {
            handleGuestLogin()
        }

        tvHilfe.setOnClickListener { showHelpBottomSheet() }
        btnMenu.setOnClickListener { showGlobalMenu() }
    }

    private fun setupAppVersionInfo(textView: TextView) {
        try {
            val packageInfo = packageManager.getPackageInfo(packageName, 0)
            val installDate = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale.getDefault())
                .format(java.util.Date(packageInfo.firstInstallTime))
            textView.text = "App Version: Beta $installDate"
        } catch (e: Exception) {
            textView.text = "App Version: Beta"
        }
    }

    private fun handleGuestLogin() {
        lifecycleScope.launch {
            // Lösche vorherige Gäste
            db.userDao().deleteGuests()
            
            val guestUser = User(
                uid = "T-Uid ${System.currentTimeMillis()}",
                save_username = "gast_${System.currentTimeMillis()}",
                view_username = "Gast",
                isGuest = true,
                isAdmin = false,
                userLabel = "temporary User",
                isCurrent = true,
                isMember = false
            )
            db.userDao().insertUser(guestUser)
            
            // Markiere als eingeloggt aber ohne StayLoggedIn (da temporär)
            // Wir nutzen hier false, damit beim nächsten App-Start checkUserSession den Gast löscht
            PrefsHelper.getEncryptedPrefs(this@LoginActivity).edit().putBoolean("stay_logged_in", false).apply()
            
            startActivity(Intent(this@LoginActivity, ProfileActivity::class.java))
            finish()
        }
    }

    private fun checkUserSession() {
        lifecycleScope.launch {
            val user = db.userDao().getCurrentUser()
            if (user != null) {
                if (user.isGuest) {
                    // Gast beim Start immer löschen, wenn er noch da ist
                    db.userDao().deleteGuests()
                    db.userDao().resetCurrentUsers()
                } else if (user.isStayLoggedIn) {
                    startActivity(Intent(this@LoginActivity, ProfileActivity::class.java))
                    finish()
                }
            }
        }
    }



    private fun showGlobalMenu() {
        MenuHelper.showSettingsMenu(this, locationPermissionLauncher, mapPermissionLauncher)
    }


    private fun showHelpBottomSheet() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_sheet_info_support, null)
        val btnClose = view.findViewById<ImageButton>(R.id.btn_close_info)
        val containerStudioCards = view.findViewById<LinearLayout>(R.id.containerStudioCards)

        val items = listOf(
            Triple(view.findViewById<LinearLayout>(R.id.headerAgb), view.findViewById<View>(R.id.contentAgb), view.findViewById<ImageView>(R.id.ivArrowAgb)),
            Triple(view.findViewById<LinearLayout>(R.id.headerPrivacy), view.findViewById<View>(R.id.contentPrivacy), view.findViewById<ImageView>(R.id.ivArrowPrivacy)),
            Triple(view.findViewById<LinearLayout>(R.id.headerHouseRules), view.findViewById<View>(R.id.contentHouseRules), view.findViewById<ImageView>(R.id.ivArrowHouseRules)),
            Triple(view.findViewById<LinearLayout>(R.id.headerImprint), view.findViewById<View>(R.id.contentImprint), view.findViewById<ImageView>(R.id.ivArrowImprint)),
            Triple(view.findViewById<LinearLayout>(R.id.headerContact), view.findViewById<View>(R.id.contentContact), view.findViewById<ImageView>(R.id.ivArrowContact))
        )

        items.forEach { (header, content, arrow) ->
            header?.setOnClickListener {
                if (content?.visibility == View.VISIBLE) {
                    content.visibility = View.GONE
                    arrow?.setImageResource(R.drawable.ic_plus)
                } else {
                    items.forEach {
                        it.second?.visibility = View.GONE
                        it.third?.setImageResource(R.drawable.ic_plus)
                    }
                    content?.visibility = View.VISIBLE
                    arrow?.setImageResource(R.drawable.ic_minus)

                    if (header.id == R.id.headerContact) {
                        setupContactCategory(view)
                        loadStudioContactCards(containerStudioCards)
                    }
                }
            }
        }

        btnClose?.setOnClickListener { dialog.dismiss() }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun setupContactCategory(view: View) {
        val tvEmail = view.findViewById<TextView>(R.id.tvContactEmail)
        val tvWeb = view.findViewById<TextView>(R.id.tvContactWeb)

        tvEmail?.setOnClickListener {
            showExitConfirmation(getString(R.string.topic_email)) {
                val intent = Intent(Intent.ACTION_SENDTO).apply {
                    data = Uri.parse("mailto:service@fitnessking.de")
                    putExtra(Intent.EXTRA_SUBJECT, "Support Anfrage - FitnessKind App")
                }
                startActivity(intent)
            }
        }

        tvWeb?.setOnClickListener {
            showExitConfirmation(getString(R.string.topic_web)) {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.fitnessking.de"))
                startActivity(intent)
            }
        }
    }

    private fun showExitConfirmation(topic: String, onConfirm: () -> Unit) {
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.exit_confirmation_title)
            .setMessage(getString(R.string.exit_confirmation_message, topic))
            .setPositiveButton(R.string.exit_confirmation_yes) { _, _ -> onConfirm() }
            .setNegativeButton(R.string.exit_confirmation_no, null)
            .show()
    }

    private fun loadStudioContactCards(container: LinearLayout?) {
        container?.removeAllViews()
        lifecycleScope.launch(Dispatchers.IO) {
            val studios = db.studioDao().getAllStudios()
            // In LoginActivity sind wir Gast -> A-Z Sortierung
            val sortedStudios = studios.sortedBy { it.name }

            withContext(Dispatchers.Main) {
                sortedStudios.forEach { studio ->
                    val cardView = layoutInflater.inflate(R.layout.item_studio_contact_card, container, false)
                    cardView.findViewById<TextView>(R.id.tvStudioName).text = studio.name
                    cardView.findViewById<TextView>(R.id.tvStudioAddress).text = studio.address

                    val phoneTv = cardView.findViewById<TextView>(R.id.tvPhoneNumber)
                    if (studio.phone.isNotEmpty()) {
                        phoneTv.text = getString(R.string.info_contact_phone, studio.phone)
                        phoneTv.setOnClickListener {
                            showExitConfirmation(getString(R.string.topic_call)) {
                                val intent = Intent(Intent.ACTION_DIAL).apply {
                                    data = Uri.parse("tel:${studio.phone}")
                                }
                                startActivity(intent)
                            }
                        }
                    } else {
                        phoneTv.visibility = View.GONE
                    }

                    cardView.findViewById<TextView>(R.id.btnViewOnMap).setOnClickListener {
                        showExitConfirmation(getString(R.string.topic_map)) {
                            val gmmIntentUri = Uri.parse("geo:0,0?q=${Uri.encode(studio.address)}")
                            val mapIntent = Intent(Intent.ACTION_VIEW, gmmIntentUri)
                            mapIntent.setPackage("com.google.android.apps.maps")
                            startActivity(mapIntent)
                        }
                    }

                    val reviewsBtn = cardView.findViewById<TextView>(R.id.btnReviews)
                    if (studio.reviewUrl.isNotEmpty()) {
                        reviewsBtn.setOnClickListener {
                            showExitConfirmation(getString(R.string.topic_reviews)) {
                                val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(studio.reviewUrl))
                                startActivity(browserIntent)
                            }
                        }
                    } else {
                        reviewsBtn.visibility = View.GONE
                    }
                    container?.addView(cardView)
                }
            }
        }
    }
}
