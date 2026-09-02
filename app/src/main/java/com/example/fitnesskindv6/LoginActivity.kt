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

    private lateinit var btnQuickLogin: Button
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

        val btnAnmelden = findViewById<Button>(R.id.btnAnmelden)
        val btnRegistrieren = findViewById<Button>(R.id.btnRegistrieren)
        val btnJoin = findViewById<Button>(R.id.btnJoin)
        val tvHilfe = findViewById<TextView>(R.id.tvHilfe)
        val btnMenu = findViewById<ImageButton>(R.id.btnMenu)
        btnQuickLogin = findViewById(R.id.btnQuickLogin)

        checkExistingProfiles()

        btnAnmelden.setOnClickListener {
            startActivity(Intent(this, LoginFormActivity::class.java))
        }

        btnRegistrieren.setOnClickListener {
            startActivity(Intent(this, RegisterActivity::class.java))
        }

        btnJoin.setOnClickListener {
            startActivity(Intent(this, JoinActivity::class.java))
        }

        btnQuickLogin.setOnClickListener {
            handleGuestLogin()
        }

        tvHilfe.setOnClickListener { showHelpBottomSheet() }
        btnMenu.setOnClickListener { showGlobalMenu() }
    }

    private fun handleGuestLogin() {
        lifecycleScope.launch {
            // Lösche vorherige Gäste
            db.userDao().deleteGuests()
            
            val guestUser = User(
                username = "Gast_${System.currentTimeMillis()}",
                displayName = "Gast",
                isGuest = true,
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

    private fun checkExistingProfiles() {
        // Der Button ist jetzt immer sichtbar als "Als Gast fortfahren"
        btnQuickLogin.visibility = View.VISIBLE
    }

    private fun showQuickLoginBottomSheet() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_quick_login, null)
        val rv = view.findViewById<RecyclerView>(R.id.rvQuickLoginProfiles)
        val btnClose = view.findViewById<ImageButton>(R.id.btnCloseQuickLoginSheet)

        lifecycleScope.launch {
            val users = db.userDao().getAllUsers().first()
            rv.layoutManager = LinearLayoutManager(this@LoginActivity)
            rv.adapter = QuickLoginAdapter(users) { user ->
                checkBiometricAndLogin(user) {
                    performQuickLogin(user)
                    dialog.dismiss()
                }
            }
        }

        btnClose.setOnClickListener { dialog.dismiss() }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun checkBiometricAndLogin(user: User, onAuthenticated: () -> Unit) {
        val encPrefs = PrefsHelper.getEncryptedPrefs(this)
        val useBiometric = encPrefs.getBoolean("use_biometric_${user.username}", false)

        if (useBiometric) {
            val executor = ContextCompat.getMainExecutor(this)
            val biometricPrompt = BiometricPrompt(this, executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        super.onAuthenticationError(errorCode, errString)
                        Toast.makeText(this@LoginActivity, "Fehler: $errString", Toast.LENGTH_SHORT).show()
                    }

                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        super.onAuthenticationSucceeded(result)
                        onAuthenticated()
                    }

                    override fun onAuthenticationFailed() {
                        super.onAuthenticationFailed()
                        Toast.makeText(this@LoginActivity, "Authentifizierung fehlgeschlagen", Toast.LENGTH_SHORT).show()
                    }
                })

            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle("Biometrisches Login")
                .setSubtitle("Melde dich mit deinem Fingerabdruck oder Gesicht an")
                .setNegativeButtonText("Abbrechen")
                .build()

            biometricPrompt.authenticate(promptInfo)
        } else {
            onAuthenticated()
        }
    }

    private fun performQuickLogin(user: User) {
        lifecycleScope.launch {
            db.userDao().setCurrentUser(user)
            PrefsHelper.getEncryptedPrefs(this@LoginActivity).edit().putBoolean("stay_logged_in", true).apply()

            getSharedPreferences("user_data", Context.MODE_PRIVATE).edit().apply {
                putString("username", user.username)
                putString("display_name", user.displayName)
                putString("profile_image_uri", user.profileImageUri)
                apply()
            }
            
            FcmHelper.updateToken(user.username)
            
            startActivity(Intent(this@LoginActivity, ProfileActivity::class.java))
            finishAffinity()
        }
    }

    inner class QuickLoginAdapter(private val users: List<User>, private val onUserClick: (User) -> Unit) :
        RecyclerView.Adapter<QuickLoginAdapter.VH>() {
        
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val tvName = v.findViewById<TextView>(android.R.id.text1)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(android.R.layout.simple_list_item_1, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val user = users[position]
            holder.tvName.text = user.displayName
            holder.tvName.setTextColor(Color.WHITE)
            holder.itemView.setOnClickListener { onUserClick(user) }
        }

        override fun getItemCount() = users.size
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
