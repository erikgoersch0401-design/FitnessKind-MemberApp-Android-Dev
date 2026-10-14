package com.example.fitnesskindv6

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class LoginFormActivity : AppCompatActivity() {

    private val db by lazy { AppDatabase.getDatabase(this) }
    private lateinit var etUsername: EditText
    private lateinit var etPassword: EditText
    private lateinit var btnSubmit: Button
    private lateinit var rvSavedProfiles: RecyclerView
    private lateinit var llSavedProfiles: View
    private lateinit var progressBar: ProgressBar

    private val locationPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    private val mapPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_login_form)

        val root = findViewById<View>(R.id.loginFormRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
            windowInsets
        }

        etUsername = findViewById(R.id.etLoginUsername)
        etPassword = findViewById(R.id.etLoginPassword)
        btnSubmit = findViewById(R.id.btnSubmitLogin)
        val btnBack = findViewById<Button>(R.id.btnBackToLogin)
        val btnMenu = findViewById<ImageButton>(R.id.btnMenu)
        rvSavedProfiles = findViewById(R.id.rvSavedProfiles)
        llSavedProfiles = findViewById(R.id.llSavedProfiles)
        progressBar = findViewById(R.id.progressBarLogin)

        setupInputValidation()
        loadSavedProfiles()

        btnMenu.setOnClickListener {
            MenuHelper.showSettingsMenu(this, locationPermissionLauncher, mapPermissionLauncher)
        }

        btnBack.setOnClickListener {
            finish()
        }

        btnSubmit.setOnClickListener {
            val inputUser = etUsername.text.toString().trim()
            val inputPass = etPassword.text.toString().trim()

            setLoading(true)

            lifecycleScope.launch {
                val allUsersLocal = db.userDao().getAllUsers().first()
                var userLocal = allUsersLocal.find { it.username.equals(inputUser, true) }
                
                val encPrefs = PrefsHelper.getEncryptedPrefs(this@LoginFormActivity)
                
                if (userLocal != null) {
                    val savedPass = encPrefs.getString("password_${userLocal.username}", null)
                    if (inputPass == savedPass) {
                        performLogin(userLocal)
                        return@launch
                    }
                }

                // If not found locally or password mismatch, check Firestore
                try {
                    val userDoc = Firebase.firestore.collection("users")
                        .document(inputUser)
                        .get()
                        .await()
                    
                    if (userDoc.exists()) {
                        val remoteProfile = userDoc.toObject(UserProfile::class.java)
                        if (remoteProfile != null && remoteProfile.password == inputPass) {
                            // Sync to local DB
                            val newUser = User(
                                username = remoteProfile.username,
                                displayName = remoteProfile.profileName,
                                profileImageUri = remoteProfile.profilePicUrl,
                                isCurrent = true,
                                isStayLoggedIn = true
                            )
                            db.userDao().insertUser(newUser)
                            
                            // Save password in encrypted prefs for future offline login
                            encPrefs.edit().putString("password_${remoteProfile.username}", inputPass).apply()
                            
                            performLogin(newUser)
                            return@launch
                        }
                    }
                } catch (e: Exception) {
                    // Log error or handle network issue
                }

                setLoading(false)
                showErrorDialog()
            }
        }
    }

    private fun setLoading(isLoading: Boolean) {
        btnSubmit.isEnabled = !isLoading
        btnSubmit.text = if (isLoading) "" else "Anmelden"
        progressBar.visibility = if (isLoading) View.VISIBLE else View.GONE
    }

    private fun setupInputValidation() {
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val userFilled = etUsername.text.toString().trim().isNotEmpty()
                val passFilled = etPassword.text.toString().trim().isNotEmpty()
                btnSubmit.isEnabled = userFilled && passFilled
                btnSubmit.alpha = if (btnSubmit.isEnabled) 1.0f else 0.5f
            }
            override fun afterTextChanged(s: Editable?) {}
        }
        etUsername.addTextChangedListener(watcher)
        etPassword.addTextChangedListener(watcher)
    }

    private fun loadSavedProfiles() {
        lifecycleScope.launch {
            val users = db.userDao().getAllUsers().first()
                .filter { !it.isGuest }
                .distinctBy { it.username.lowercase() }
            
            val tvNoProfiles = findViewById<TextView>(R.id.tvNoProfiles)
            
            if (users.isEmpty()) {
                rvSavedProfiles.visibility = View.GONE
                tvNoProfiles.visibility = View.VISIBLE
            } else {
                tvNoProfiles.visibility = View.GONE
                rvSavedProfiles.visibility = View.VISIBLE
                rvSavedProfiles.layoutManager = LinearLayoutManager(this@LoginFormActivity, LinearLayoutManager.HORIZONTAL, false)
                rvSavedProfiles.adapter = SavedProfileAdapter(users) { user ->
                    checkBiometricAndLogin(user) {
                        performLogin(user)
                    }
                }
            }
        }
    }

    private fun checkBiometricAndLogin(user: User, onAuthenticated: () -> Unit) {
        val encPrefs = PrefsHelper.getEncryptedPrefs(this)
        val useBiometric = encPrefs.getBoolean("use_biometric_${user.username}", false)

        if (useBiometric) {
            val executor = ContextCompat.getMainExecutor(this)
            val biometricPrompt = BiometricPrompt(this, executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        super.onAuthenticationSucceeded(result)
                        onAuthenticated()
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

    private fun performLogin(user: User) {
        lifecycleScope.launch {
            val guestIdentifier = GuestManager.getOrCreateIdentifier(this@LoginFormActivity)
            val newUserIdentifier = "user_${user.id}"
            
            if (guestIdentifier.startsWith("guest_")) {
                db.contestDao().migrateGuestVouchers(guestIdentifier, newUserIdentifier)
            }

            val updatedUser = user.copy(isCurrent = true, isStayLoggedIn = true)
            db.userDao().setCurrentUser(updatedUser)

            PrefsHelper.getEncryptedPrefs(this@LoginFormActivity).edit().putBoolean("stay_logged_in", true).apply()
            
            getSharedPreferences("user_data", Context.MODE_PRIVATE).edit().apply {
                putString("username", user.username)
                putString("display_name", user.displayName)
                putString("profile_image_uri", user.profileImageUri)
                apply()
            }

            FcmHelper.updateToken(user.username)

            if (intent.getBooleanExtra("FROM_VOUCHER", false)) {
                finish()
            } else {
                val intent = Intent(this@LoginFormActivity, ProfileActivity::class.java)
                startActivity(intent)
                finishAffinity()
            }
        }
    }

    private fun showErrorDialog() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_login_error, null)
        val dialog = AlertDialog.Builder(this)
            .setView(dialogView)
            .setCancelable(false)
            .create()

        dialogView.findViewById<Button>(R.id.btnChangeUsername).setOnClickListener { dialog.dismiss() }
        dialogView.findViewById<Button>(R.id.btnResetPassword).setOnClickListener { dialog.dismiss() }
        dialogView.findViewById<Button>(R.id.btnDialogOk).setOnClickListener { dialog.dismiss() }

        dialog.show()
    }

    inner class SavedProfileAdapter(private val users: List<User>, private val onUserClick: (User) -> Unit) :
        RecyclerView.Adapter<SavedProfileAdapter.VH>() {
        
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val ivPic = v.findViewById<ImageView>(R.id.ivProfilePic)
            val tvName = v.findViewById<TextView>(R.id.tvProfileName)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_saved_profile, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val user = users[position]
            holder.tvName.text = user.displayName
            if (!user.profileImageUri.isNullOrEmpty()) {
                Glide.with(holder.ivPic).load(user.profileImageUri).circleCrop().into(holder.ivPic)
            } else {
                holder.ivPic.setImageResource(R.drawable.bg_profile_circle)
            }
            holder.itemView.setOnClickListener { onUserClick(user) }
        }

        override fun getItemCount() = users.size
    }
}
