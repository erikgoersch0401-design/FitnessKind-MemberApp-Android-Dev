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
import com.google.firebase.firestore.Source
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
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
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

        findViewById<TextView>(R.id.tvForgotPassword)?.setOnClickListener {
            showPasswordRescueDialog()
        }

        btnSubmit.setOnClickListener {
            val inputUser = etUsername.text.toString().replace(" ", "").lowercase()
            val inputPass = etPassword.text.toString().trim()

            lifecycleScope.launch {
                val localUser = db.userDao().getUserByUsername(inputUser)
                val encPrefs = PrefsHelper.getEncryptedPrefs(this@LoginFormActivity)
                val useBio = localUser != null && (encPrefs.getBoolean("use_biometric_${localUser.uid}", false) || 
                             encPrefs.getBoolean("use_biometric_${localUser.save_username}", false))

                if (useBio && inputPass.isEmpty()) {
                    checkBiometricAndLogin(localUser!!) {
                        val savedHash = encPrefs.getString("password_${localUser.uid}", 
                                        encPrefs.getString("password_${localUser.save_username}", ""))
                        if (!savedHash.isNullOrEmpty()) {
                            performManualLogin(
                                localUser.save_username,
                                savedHash,
                                isAlreadyHashed = true,
                                offlineFallbackUser = localUser
                            )
                        } else {
                            etPassword.requestFocus()
                            Toast.makeText(this@LoginFormActivity, "Biometrie aktiv, aber Passwort erforderlich", Toast.LENGTH_SHORT).show()
                        }
                    }
                } else {
                    performManualLogin(inputUser, inputPass, isAlreadyHashed = false)
                }
            }
        }
    }

    private fun showPasswordRescueDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
        }
        val infoTv = TextView(this).apply {
            text = "Gib deine hinterlegte E-Mail-Adresse ein. Du erhältst einen zeitlich begrenzten Einmal-Link zum Zurücksetzen (mind. 6 Zeichen, Groß-/Kleinbuchstabe, Zahl oder Sonderzeichen). Aus Sicherheitsgründen wird nie verraten, ob ein Konto existiert."
            textSize = 13f
            setPadding(0, 0, 0, (12 * resources.displayMetrics.density).toInt())
        }
        val emailEt = EditText(this).apply {
            hint = "Hinterlegte E-Mail-Adresse"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        container.addView(infoTv)
        container.addView(emailEt)

        AlertDialog.Builder(this)
            .setTitle("Passwort-Rettung")
            .setView(container)
            .setNegativeButton("Abbrechen", null)
            .setPositiveButton("Einmal-Link anfordern") { _, _ ->
                val email = emailEt.text.toString().trim()
                if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                    Toast.makeText(this, "Bitte eine gültige E-Mail-Adresse eingeben.", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val prefs = getSharedPreferences("fk_pw_rescue_rate", Context.MODE_PRIVATE)
                val now = System.currentTimeMillis()
                val windowStart = prefs.getLong("win_start", 0L)
                val count = if (now - windowStart > 600_000L) 0 else prefs.getInt("win_count", 0)
                if (count >= 5) {
                    Toast.makeText(this, "Zu viele Versuche. Bitte warte kurz (Schutz vor Missbrauch).", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                prefs.edit()
                    .putLong("win_start", if (count == 0) now else windowStart)
                    .putInt("win_count", count + 1)
                    .apply()

                try {
                    com.google.firebase.auth.FirebaseAuth.getInstance().sendPasswordResetEmail(email)
                } catch (_: Exception) {
                    // Bewusst still: nie verraten ob E-Mail im System existiert
                }
                Toast.makeText(
                    this,
                    "Wenn zu dieser E-Mail ein Konto hinterlegt ist, wurde ein zeitlich begrenzter Einmal-Rücksetzlink gesendet. Alte Sitzungen werden nach Änderung beendet.",
                    Toast.LENGTH_LONG
                ).show()
            }
            .show()
    }

    private fun performManualLogin(
        inputUser: String,
        inputPass: String,
        isAlreadyHashed: Boolean = false,
        offlineFallbackUser: User? = null
    ) {
        if (inputUser.isEmpty() || (!isAlreadyHashed && inputPass.isEmpty())) {
            showErrorDialog()
            return
        }
        
        setLoading(true)

        lifecycleScope.launch {
            // Regel: Bei manueller Eingabe ZUERST ueber die Firebase Custom-Token Auth Bridge anmelden,
            // damit request.auth != null fuer alle gehaerteten firestore.rules & storage.rules aktiv ist.
            try {
                val hashedInput = if (isAlreadyHashed) inputPass else SecurityHelper.hashPassword(inputPass)
                val authRes = FitnessKindAuthBridge.loginAndSignIn(
                    username = inputUser,
                    password = inputPass,
                    isAlreadyHashed = isAlreadyHashed
                )
                if (!authRes.ok) {
                    if (authRes.reason == "blocked") {
                        setLoading(false)
                        Toast.makeText(this@LoginFormActivity, "Dieses Konto wurde gesperrt.", Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    if (authRes.reason == "not_found" || authRes.reason == "wrong_password") {
                        if (offlineFallbackUser != null && authRes.reason == "not_found") {
                            db.userDao().deleteUser(offlineFallbackUser)
                            loadSavedProfiles()
                            setLoading(false)
                            Toast.makeText(this@LoginFormActivity, "Dieses Konto existiert nicht mehr in der Datenbank.", Toast.LENGTH_LONG).show()
                            return@launch
                        }
                        setLoading(false)
                        showErrorDialog()
                        return@launch
                    }
                    throw IllegalStateException(authRes.errorGerman.ifBlank { "Auth-Bridge nicht erreichbar" })
                }

                val targetDocId = authRes.docId.ifBlank { authRes.uid }
                val userDoc = Firebase.firestore.collection("users")
                    .document(targetDocId)
                    .get(Source.SERVER)
                    .await()

                if (userDoc.exists()) {
                    if (userDoc.getBoolean("isBlocked") == true) {
                        setLoading(false)
                        Toast.makeText(this@LoginFormActivity, "Dieses Konto wurde gesperrt.", Toast.LENGTH_LONG).show()
                        return@launch
                    }
                    val remoteProfile = userDoc.toObject(UserProfile::class.java)
                    if (remoteProfile != null) {
                        val userUid = if (remoteProfile.uid.isEmpty()) userDoc.id else remoteProfile.uid
                        val existingUser = db.userDao().getUserByUid(userUid)

                        // Single Source of Truth: Status ausschließlich aus `accountStatus` lesen.
                        val cloudAccountStatus = AccountStatus.fromFirestoreDocument(userDoc)
                        val derivedIsMember = cloudAccountStatus == AccountStatus.MEMBER
                        val derivedIsGuest = cloudAccountStatus == AccountStatus.GUEST

                        val newUser = User(
                            id = existingUser?.id ?: 0,
                            uid = userUid,
                            save_username = remoteProfile.save_username,
                            view_username = remoteProfile.view_username,
                            profileImageUri = remoteProfile.profilePicUrl,
                            isCurrent = true,
                            isStayLoggedIn = true,
                            isAdmin = if (userDoc.contains("rolesList") || userDoc.contains("isAdmin")) {
                                remoteProfile.rolesList.contains("admin") || remoteProfile.isAdmin || remoteProfile.save_username.lowercase() == "admin"
                            } else {
                                existingUser?.isAdmin ?: (remoteProfile.save_username.lowercase() == "admin")
                            },
                            accountStatus = cloudAccountStatus,
                            isMember = derivedIsMember,
                            isGuest = derivedIsGuest,
                            userLabel = remoteProfile.userLabel,
                            isVerified = remoteProfile.isVerified,
                            gender = remoteProfile.gender,
                            favoriteStudio = remoteProfile.favoriteStudio,
                            account_since_date = remoteProfile.account_since_date
                        )
                        val newId = db.userDao().insertUser(newUser)

                        // Passwort verschlüsselt speichern (lokal verschlüsselt, Cloud gehasht)
                        val encPrefs = PrefsHelper.getEncryptedPrefs(this@LoginFormActivity)
                        encPrefs.edit().putString("password_$userUid", hashedInput).apply()

                        performLogin(newUser.copy(id = newId.toInt()))
                        return@launch
                    }
                }
            } catch (e: Exception) {
                if (offlineFallbackUser != null) {
                    // Offline-Fallback bei Cloud-Fehler: Kein Zurücksetzen auf "prospect"
                    val fallbackStatus = offlineFallbackUser.effectiveAccountStatus
                    performLogin(
                        offlineFallbackUser.copy(
                            accountStatus = fallbackStatus,
                            isMember = fallbackStatus == AccountStatus.MEMBER,
                            isGuest = fallbackStatus == AccountStatus.GUEST
                        )
                    )
                    return@launch
                }
                // Bei manueller Eingabe kein lokaler Fallback erwünscht
            }

            setLoading(false)
            showErrorDialog()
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
                .filter { !it.isGuestAccount }
                .distinctBy { it.save_username.lowercase() }
            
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
                        val encPrefs = PrefsHelper.getEncryptedPrefs(this@LoginFormActivity)
                        val savedHash = encPrefs.getString("password_${user.uid}", 
                                        encPrefs.getString("password_${user.save_username}", ""))
                        
                        if (!savedHash.isNullOrEmpty()) {
                            performManualLogin(
                                user.save_username,
                                savedHash,
                                isAlreadyHashed = true,
                                offlineFallbackUser = user
                            )
                        } else {
                            // Fallback auf doc-get falls kein Hash da
                            lifecycleScope.launch {
                                setLoading(true)
                                try {
                                    var doc = Firebase.firestore.collection("users").document(user.uid).get(Source.SERVER).await()
                                    if (!doc.exists()) {
                                        val byUid = Firebase.firestore.collection("users").whereEqualTo("uid", user.uid).limit(1).get(Source.SERVER).await()
                                        if (!byUid.isEmpty) doc = byUid.documents[0]
                                    }
                                    if (!doc.exists()) {
                                        db.userDao().deleteUser(user)
                                        loadSavedProfiles()
                                        setLoading(false)
                                        Toast.makeText(this@LoginFormActivity, "Dieses Konto existiert nicht mehr in der Datenbank.", Toast.LENGTH_LONG).show()
                                        return@launch
                                    }
                                    if (doc.getBoolean("isBlocked") == true) {
                                        setLoading(false)
                                        Toast.makeText(this@LoginFormActivity, "Dieses Konto wurde gesperrt.", Toast.LENGTH_LONG).show()
                                        return@launch
                                    }
                                    if (doc.exists()) {
                                        val remote = doc.toObject(UserProfile::class.java)
                                        if (remote != null) {
                                            val finalUid = if (remote.uid.isEmpty()) doc.id else remote.uid
                                            // Single Source of Truth: Status ausschließlich aus `accountStatus` lesen.
                                            // Fehlt das Feld (noch nicht migriert), gilt "prospect" – nichts wird zurückgeschrieben.
                                            val cloudAccountStatus = AccountStatus.fromFirestoreDocument(doc)
                                            val updatedUser = user.copy(
                                                uid = finalUid,
                                                view_username = remote.view_username,
                                                save_username = remote.save_username,
                                                profileImageUri = remote.profilePicUrl,
                                                isAdmin = if (doc.contains("rolesList") || doc.contains("isAdmin")) {
                                                    remote.rolesList.contains("admin") || remote.isAdmin || remote.save_username.lowercase() == "admin"
                                                } else {
                                                    user.isAdmin
                                                },
                                                accountStatus = cloudAccountStatus,
                                                isMember = cloudAccountStatus == AccountStatus.MEMBER,
                                                isGuest = cloudAccountStatus == AccountStatus.GUEST,
                                                userLabel = remote.userLabel,
                                                isVerified = remote.isVerified,
                                                gender = remote.gender,
                                                favoriteStudio = remote.favoriteStudio,
                                                account_since_date = remote.account_since_date
                                            )
                                            db.userDao().insertUser(updatedUser)
                                            performLogin(updatedUser)
                                            return@launch
                                        }
                                    }
                                } catch (e: Exception) {
                                    // Offline-Fallback: letzten bekannten accountStatus unverändert beibehalten
                                }
                                val fallbackStatus = user.effectiveAccountStatus
                                performLogin(
                                    user.copy(
                                        accountStatus = fallbackStatus,
                                        isMember = fallbackStatus == AccountStatus.MEMBER,
                                        isGuest = fallbackStatus == AccountStatus.GUEST
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun checkBiometricAndLogin(user: User, onAuthenticated: () -> Unit) {
        val encPrefs = PrefsHelper.getEncryptedPrefs(this)
        // Prüfe primär UID-basierten Key, Fallback auf Username-basierten Key für Alt-Daten
        val useBiometric = encPrefs.getBoolean("use_biometric_${user.uid}", 
                           encPrefs.getBoolean("use_biometric_${user.save_username}", false))

        if (useBiometric) {
            val executor = ContextCompat.getMainExecutor(this)
            val biometricPrompt = BiometricPrompt(this, executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        super.onAuthenticationSucceeded(result)
                        // Wenn erfolgreich und noch alter Key genutzt wird, auf UID migrieren
                        if (!encPrefs.contains("use_biometric_${user.uid}") && encPrefs.contains("use_biometric_${user.save_username}")) {
                            encPrefs.edit()
                                .putBoolean("use_biometric_${user.uid}", true)
                                .remove("use_biometric_${user.save_username}")
                                .apply()
                        }
                        onAuthenticated()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        super.onAuthenticationError(errorCode, errString)
                        // Bei Abbruch Felder füllen für manuellen Login
                        fillUserFields(user)
                    }
                })

            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle("Biometrisches Login")
                .setSubtitle("Melde dich mit deinem Fingerabdruck oder Gesicht an")
                .setNegativeButtonText("Passwort nutzen")
                .build()

            biometricPrompt.authenticate(promptInfo)
        } else {
            fillUserFields(user)
        }
    }

    private fun fillUserFields(user: User) {
        etUsername.setText(user.save_username)
        etPassword.setText("")
        etPassword.requestFocus()
    }

    private fun performLogin(user: User) {
        lifecycleScope.launch {
            val guestIdentifier = GuestManager.getOrCreateIdentifier(this@LoginFormActivity)
            val newUserIdentifier = user.uid
            
            // Migration entfernt für strikte Trennung zwischen Gast und Profil
            /*
            if (guestIdentifier.startsWith("guest_")) {
                db.contestDao().migrateGuestVouchers(guestIdentifier, newUserIdentifier)
            }
            */

            val updatedUser = user.copy(isCurrent = true, isStayLoggedIn = true)
            db.userDao().setCurrentUser(updatedUser)

            PrefsHelper.getEncryptedPrefs(this@LoginFormActivity).edit().putBoolean("stay_logged_in", true).apply()
            
            getSharedPreferences("user_data", Context.MODE_PRIVATE).edit().apply {
                putString("uid", updatedUser.uid)
                putString("save_username", updatedUser.save_username)
                putString("view_username", updatedUser.view_username)
                putString("display_name", updatedUser.view_username)
                putString("profile_image_uri", updatedUser.profileImageUri)
                apply()
            }

            FcmHelper.updateToken(user.uid)
            AccountSessionMonitor.startMonitoring(this@LoginFormActivity)

            if (intent.getBooleanExtra("FROM_VOUCHER", false) || intent.getBooleanExtra("FROM_CONTEST", false)) {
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
            holder.tvName.text = user.view_username
            val isDefault = user.profileImageUri.isNullOrEmpty() || user.profileImageUri == "default"
            
            if (!isDefault) {
                holder.ivPic.imageTintList = null
                holder.ivPic.colorFilter = null
                holder.ivPic.setPadding(0, 0, 0, 0)
                Glide.with(holder.ivPic).load(user.profileImageUri).circleCrop().into(holder.ivPic)
            } else {
                holder.ivPic.setImageResource(R.drawable.ic_person)
                holder.ivPic.imageTintList = android.content.res.ColorStateList.valueOf(
                    ThemeHelper.getColorFromAttr(holder.itemView.context, R.attr.text_secondary)
                )
                holder.ivPic.colorFilter = null
                val density = holder.itemView.context.resources.displayMetrics.density
                val padding = (8 * density).toInt()
                holder.ivPic.setPadding(padding, padding, padding, padding)
            }
            holder.itemView.setOnClickListener { onUserClick(user) }
        }

        override fun getItemCount() = users.size
    }
}
