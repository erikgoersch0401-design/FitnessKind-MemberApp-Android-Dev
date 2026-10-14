package com.example.fitnesskindv6

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import com.google.firebase.storage.storage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.*

class RegisterActivity : AppCompatActivity() {

    private var currentStep = 1
    private val totalSteps = 6
    private var selectedImageUri: Uri? = null
    private val localDb by lazy { AppDatabase.getDatabase(this) }
    private val db = Firebase.firestore
    private val storage = Firebase.storage

    private lateinit var layouts: List<View>
    private lateinit var tvStepTitle: TextView
    private lateinit var btnNext: Button
    private lateinit var btnStepBack: Button
    
    // Step 1: Identität
    private lateinit var etUsername: EditText
    private lateinit var etDisplayName: EditText
    private lateinit var tvUsernameStatus: TextView
    private lateinit var tvDisplayNameStatus: TextView
    
    // Step 5 (Sicherheit): Passwort
    private lateinit var etPassword: EditText
    private lateinit var etPasswordAgain: EditText
    private lateinit var tvPwCritLength: TextView
    private lateinit var tvPwCritCats: TextView
    private lateinit var tvPwCritMatch: TextView
    private lateinit var cbBiometric: CheckBox
    
    // Step 2: Geburtsdatum (Slide-In)
    private lateinit var tvSelectedYear: TextView
    private lateinit var tvSelectedMonth: TextView
    private lateinit var tvSelectedDay: TextView
    private lateinit var tvAgePreview: TextView
    
    private var selYear: Int? = null
    private var selMonth: Int? = null // 0-11
    private var selDay: Int? = null

    // Step 3: Geschlecht
    private lateinit var rgGender: RadioGroup
    private var selectedGender: String = "keine Angabe"
    
    // Step 4: Profilbild
    private lateinit var ivProfilePreview: ImageView
    private var isImageSelected = false
    
    // Step 6: Zusammenfassung & AGB
    private lateinit var ivSummaryPic: ImageView
    private lateinit var tvSummaryDetails: TextView
    private lateinit var cbAcceptTerms: CheckBox

    private val locationPermissionLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) {}
    private val mapPermissionLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) {}

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data
            if (uri != null) {
                selectedImageUri = uri
                ivProfilePreview.setImageURI(uri)
                ivProfilePreview.imageTintList = null
                ivProfilePreview.setPadding(0, 0, 0, 0)
                isImageSelected = true
                validateStep()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_register)

        val registerRoot = findViewById<View>(R.id.registerRoot)
        ViewCompat.setOnApplyWindowInsetsListener(registerRoot) { view, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
            windowInsets
        }

        initViews()
        setupStep1() // Identität
        setupStep2() // Geburtsdatum (Slide-In)
        setupStep3() // Geschlecht
        setupStep4() // Profilbild
        setupStep5() // Passwort / Sicherheit
        setupStep6() // Review / AGB

        findViewById<Button>(R.id.btnCancel).setOnClickListener { finish() }
        findViewById<ImageButton>(R.id.btnMenu).setOnClickListener { showGlobalMenu() }
        btnNext.setOnClickListener { handleNext() }
        btnStepBack.setOnClickListener { handleBack() }

        updateStepVisibility()
    }

    private fun initViews() {
        layouts = listOf(
            findViewById(R.id.layoutStep1),
            findViewById(R.id.layoutStep2),
            findViewById(R.id.layoutStep3),
            findViewById(R.id.layoutStep4),
            findViewById(R.id.layoutStep5),
            findViewById(R.id.layoutStep6)
        )

        tvStepTitle = findViewById(R.id.tvStepTitle)
        btnNext = findViewById(R.id.btnNext)
        btnStepBack = findViewById(R.id.btnStepBack)

        etUsername = findViewById(R.id.etUsername)
        etDisplayName = findViewById(R.id.etDisplayName)
        tvUsernameStatus = findViewById(R.id.tvUsernameStatus)
        tvDisplayNameStatus = findViewById(R.id.tvDisplayNameStatus)

        etPassword = findViewById(R.id.etPassword)
        etPasswordAgain = findViewById(R.id.etPasswordAgain)
        tvPwCritLength = findViewById(R.id.tvPwCritLength)
        tvPwCritCats = findViewById(R.id.tvPwCritCats)
        tvPwCritMatch = findViewById(R.id.tvPwCritMatch)
        cbBiometric = findViewById(R.id.cbBiometric)

        tvSelectedYear = findViewById(R.id.tvSelectedYear)
        tvSelectedMonth = findViewById(R.id.tvSelectedMonth)
        tvSelectedDay = findViewById(R.id.tvSelectedDay)
        tvAgePreview = findViewById(R.id.tvAgePreview)

        rgGender = findViewById(R.id.rgGender)

        ivProfilePreview = findViewById(R.id.ivProfilePreview)

        ivSummaryPic = findViewById(R.id.ivSummaryPic)
        tvSummaryDetails = findViewById(R.id.tvSummaryDetails)
        cbAcceptTerms = findViewById(R.id.cbAcceptTerms)
    }

    private fun setupStep1() {
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { validateIdentity() }
            override fun afterTextChanged(s: Editable?) {}
        }
        etUsername.addTextChangedListener(watcher)
        etDisplayName.addTextChangedListener(watcher)
    }

    private fun validateUsername(name: String): Boolean {
        if (name.length !in 3..12) return false
        var categories = 0
        if (name.any { it.isLowerCase() }) categories++
        if (name.any { it.isUpperCase() }) categories++
        if (name.any { it.isDigit() }) categories++
        return categories >= 2
    }

    private fun isUsernameAvailable(name: String, onResult: (Boolean) -> Unit) {
        db.collection("users").document(name).get().addOnSuccessListener { doc ->
            onResult(!doc.exists())
        }.addOnFailureListener { onResult(true) }
    }

    private fun validateIdentity() {
        val user = etUsername.text.toString()
        val display = etDisplayName.text.toString()
        val userFormatValid = validateUsername(user)
        tvUsernameStatus.setTextColor(if (userFormatValid) Color.GREEN else Color.RED)
        val displayValid = display.length in 3..15
        tvDisplayNameStatus.setTextColor(if (displayValid) Color.GREEN else Color.RED)
        
        if (userFormatValid) {
            isUsernameAvailable(user) { available ->
                runOnUiThread {
                    if (!available) {
                        tvUsernameStatus.text = "Name online vergeben"
                        tvUsernameStatus.setTextColor(Color.RED)
                    } else {
                        lifecycleScope.launch {
                            val existsLocally = localDb.userDao().getAllUsers().first().any { it.username.equals(user, true) }
                            if (existsLocally) {
                                tvUsernameStatus.text = "Name lokal vergeben"
                                tvUsernameStatus.setTextColor(Color.RED)
                            } else {
                                tvUsernameStatus.text = "Username verfügbar!"
                                tvUsernameStatus.setTextColor(Color.GREEN)
                            }
                            validateStep()
                        }
                    }
                    validateStep()
                }
            }
        } else {
            tvUsernameStatus.text = "3-12 Zeichen, Min. 2: Klein, Groß, Zahlen"
            validateStep()
        }
    }

    private fun setupStep2() {
        tvSelectedYear.setOnClickListener { showYearPicker() }
        tvSelectedMonth.setOnClickListener { if (selYear != null) showMonthPicker() }
        tvSelectedDay.setOnClickListener { if (selYear != null && selMonth != null) showDayPicker() }
    }

    private fun showYearPicker() {
        val maxYear = Calendar.getInstance().get(Calendar.YEAR) - 14
        val years = (maxYear downTo 1930).map { it.toString() }
        showSelectionSheet("Jahr wählen", years) { year ->
            selYear = year.toInt()
            tvSelectedYear.text = year
            selMonth = null
            selDay = null
            tvSelectedMonth.text = "Bitte wählen..."
            tvSelectedDay.text = "Bitte wählen..."
            validateStep()
        }
    }

    private fun showMonthPicker() {
        val months = listOf("Januar", "Februar", "März", "April", "Mai", "Juni", "Juli", "August", "September", "Oktober", "November", "Dezember")
        showSelectionSheet("Monat wählen", months) { month ->
            selMonth = months.indexOf(month)
            tvSelectedMonth.text = month
            selDay = null
            tvSelectedDay.text = "Bitte wählen..."
            validateStep()
        }
    }

    private fun showDayPicker() {
        val cal = Calendar.getInstance().apply { set(selYear!!, selMonth!!, 1) }
        val maxDays = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val days = (1..maxDays).map { it.toString() }
        showSelectionSheet("Tag wählen", days) { day ->
            selDay = day.toInt()
            tvSelectedDay.text = day
            calculateAgePreview()
            validateStep()
        }
    }

    private fun showSelectionSheet(title: String, items: List<String>, onSelected: (String) -> Unit) {
        val dialog = BottomSheetDialog(this)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24.toPx(), 24.toPx(), 24.toPx(), 24.toPx())
            background = getDrawable(R.drawable.bg_bottom_sheet)
        }
        
        val titleTv = TextView(this).apply {
            text = title
            textSize = 22f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 24.toPx())
        }
        container.addView(titleTv)
        
        val rv = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@RegisterActivity)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 300.toPx())
        }
        
        rv.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val tv = TextView(parent.context).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    setPadding(16.toPx(), 16.toPx(), 16.toPx(), 16.toPx())
                    textSize = 18f
                    setTextColor(Color.WHITE)
                }
                return object : RecyclerView.ViewHolder(tv) {}
            }
            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                (holder.itemView as TextView).text = items[position]
                holder.itemView.setOnClickListener {
                    onSelected(items[position])
                    dialog.dismiss()
                }
            }
            override fun getItemCount() = items.size
        }
        container.addView(rv)
        
        val closeBtn = Button(this).apply {
            text = "Schließen"
            setBackgroundColor(Color.GRAY) // Simple fallback
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 60.toPx()).apply { topMargin = 24.toPx() }
            setOnClickListener { dialog.dismiss() }
        }
        container.addView(closeBtn)
        
        dialog.setContentView(container)
        dialog.show()
    }

    private fun Int.toPx() = (this * resources.displayMetrics.density).toInt()

    private fun calculateAge(year: Int, month: Int, day: Int): Int {
        val today = Calendar.getInstance()
        var age = today.get(Calendar.YEAR) - year
        if (today.get(Calendar.MONTH) < month || (today.get(Calendar.MONTH) == month && today.get(Calendar.DAY_OF_MONTH) < day)) age--
        return age
    }

    private fun calculateAgePreview() {
        if (selYear != null && selMonth != null && selDay != null) {
            tvAgePreview.text = "Du bist: ${calculateAge(selYear!!, selMonth!!, selDay!!)} Jahre alt"
        }
    }

    private fun setupStep3() {
        rgGender.setOnCheckedChangeListener { _, checkedId ->
            selectedGender = when (checkedId) {
                R.id.rbMale -> "männlich"
                R.id.rbFemale -> "weiblich"
                R.id.rbDiverse -> "divers"
                else -> "keine Angabe"
            }
            validateStep()
        }
    }

    private fun setupStep4() {
        findViewById<Button>(R.id.btnSelectImage).setOnClickListener { pickImageLauncher.launch(Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)) }
        findViewById<Button>(R.id.btnDefaultImage).setOnClickListener {
            selectedImageUri = null
            ivProfilePreview.setImageResource(R.drawable.ic_person)
            isImageSelected = true
            validateStep()
        }
    }

    private fun setupStep5() {
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                updatePasswordUI()
                validateStep()
            }
            override fun afterTextChanged(s: Editable?) {}
        }
        etPassword.addTextChangedListener(watcher)
        etPasswordAgain.addTextChangedListener(watcher)
        cbBiometric.setOnCheckedChangeListener { _, isChecked -> if (isChecked) checkBiometricSupport() }
    }

    private fun updatePasswordUI() {
        val p1 = etPassword.text.toString()
        val p2 = etPasswordAgain.text.toString()
        val lengthValid = p1.length in 4..24
        tvPwCritLength.text = if (lengthValid) "[✓] 4 bis 24 Zeichen" else "[ ] 4 bis 24 Zeichen"
        tvPwCritLength.setTextColor(if (lengthValid) Color.GREEN else Color.RED)
        var cats = 0
        if (p1.any { it.isLowerCase() }) cats++
        if (p1.any { it.isUpperCase() }) cats++
        if (p1.any { it.isDigit() }) cats++
        if (p1.any { "!@#$%^&*()_+-=".contains(it) }) cats++
        val catsValid = cats >= 2
        tvPwCritCats.text = if (catsValid) "[✓] Mind. 2 Kategorien" else "[ ] Mind. 2 Kategorien"
        tvPwCritCats.setTextColor(if (catsValid) Color.GREEN else Color.RED)
        val matchValid = p1 == p2 && p1.isNotEmpty()
        tvPwCritMatch.text = if (matchValid) "[✓] Passwort stimmt überein" else "[ ] Passwort stimmt überein"
        tvPwCritMatch.setTextColor(if (matchValid) Color.GREEN else Color.RED)
    }

    private fun checkBiometricSupport() {
        val biometricManager = androidx.biometric.BiometricManager.from(this)
        when (biometricManager.canAuthenticate(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG)) {
            androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS -> {}
            else -> {
                Toast.makeText(this, "Biometrie nicht unterstützt", Toast.LENGTH_SHORT).show()
                cbBiometric.isChecked = false
            }
        }
    }

    private fun isPwValid(): Boolean {
        val p1 = etPassword.text.toString()
        val p2 = etPasswordAgain.text.toString()
        var cats = 0
        if (p1.any { it.isLowerCase() }) cats++
        if (p1.any { it.isUpperCase() }) cats++
        if (p1.any { it.isDigit() }) cats++
        if (p1.any { "!@#$%^&*()_+-=".contains(it) }) cats++
        return p1.length in 4..24 && cats >= 2 && p1 == p2
    }

    private fun setupStep6() {
        cbAcceptTerms.setOnCheckedChangeListener { _, _ -> validateStep() }
        findViewById<Button>(R.id.btnShowAGB).setOnClickListener { showLegalSheet("AGB") }
        findViewById<Button>(R.id.btnShowPrivacy).setOnClickListener { showLegalSheet("Datenschutz") }
    }

    private fun showLegalSheet(title: String) {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_help_menu, null)
        dialog.setContentView(view)
        dialog.show()
    }

    private fun updateSummary() {
        if (selectedImageUri != null) ivSummaryPic.setImageURI(selectedImageUri) else ivSummaryPic.setImageResource(R.drawable.ic_person)
        tvSummaryDetails.text = "Nutzer: ${etUsername.text}\nProfil: ${etDisplayName.text}\n${tvAgePreview.text}"
    }

    private fun validateStep() {
        val isValid = when (currentStep) {
            1 -> validateUsername(etUsername.text.toString()) &&
                    etDisplayName.text.length in 3..15 &&
                    tvUsernameStatus.currentTextColor == Color.GREEN
            2 -> selYear != null && selMonth != null && selDay != null
            3 -> rgGender.checkedRadioButtonId != -1
            4 -> isImageSelected
            5 -> isPwValid()
            6 -> cbAcceptTerms.isChecked
            else -> false
        }
        runOnUiThread {
            btnNext.isEnabled = isValid
            btnNext.alpha = if (isValid) 1.0f else 0.5f
        }
    }

    private fun handleNext() {
        if (currentStep < totalSteps) {
            currentStep++
            if (currentStep == 6) updateSummary()
            updateStepVisibility()
        } else {
            finalizeRegistration()
        }
    }

    private fun handleBack() { if (currentStep > 1) { currentStep--; updateStepVisibility() } }

    private fun finalizeRegistration() {
        btnNext.isEnabled = false
        btnNext.text = "Bitte warten..."
        val username = etUsername.text.toString()
        val displayName = etDisplayName.text.toString()
        val birthDate = "$selDay.${selMonth!! + 1}.$selYear"
        val age = calculateAge(selYear!!, selMonth!!, selDay!!)

        if (selectedImageUri != null && selectedImageUri.toString() != "default") {
            uploadImageAndFinish(username, displayName, birthDate, age)
        } else {
            val profile = UserProfile(
                username = username,
                profileName = displayName,
                birthDate = birthDate,
                age = age,
                height = 170, 
                weight = 70.0,
                profilePicUrl = "default",
                password = etPassword.text.toString(),
                createdAt = System.currentTimeMillis(),
                isDiscoverable = true,
                showStatus = false, // Online status initially deactivated
                gender = selectedGender,
                contractDurationMonths = null
            )
            saveToFirestore(profile)
        }
    }

    private fun uploadImageAndFinish(username: String, displayName: String, birthDate: String, age: Int) {
        val ref = storage.reference.child("profile_pics/$username.jpg")
        selectedImageUri?.let { uri ->
            ref.putFile(uri)
                .addOnSuccessListener {
                    ref.downloadUrl.addOnSuccessListener { downloadUri: Uri ->
                        val profile = UserProfile(
                            username = username,
                            profileName = displayName,
                            birthDate = birthDate,
                            age = age,
                            height = 170,
                            weight = 70.0,
                            profilePicUrl = downloadUri.toString(),
                            password = etPassword.text.toString(),
                            createdAt = System.currentTimeMillis(),
                            isDiscoverable = true,
                            showStatus = false, // Online status initially deactivated
                            gender = selectedGender,
                            contractDurationMonths = null
                        )
                        saveToFirestore(profile)
                    }.addOnFailureListener { e ->
                        Log.e("Register", "Failed to get download URL", e)
                        val profile = UserProfile(
                            username = username,
                            profileName = displayName,
                            birthDate = birthDate,
                            age = age,
                            height = 170,
                            weight = 70.0,
                            profilePicUrl = "default",
                            password = etPassword.text.toString(),
                            createdAt = System.currentTimeMillis(),
                            isDiscoverable = true,
                            showStatus = false, // Online status initially deactivated
                            gender = selectedGender,
                            contractDurationMonths = null
                        )
                        saveToFirestore(profile)
                    }
                }
                .addOnFailureListener { e: Exception ->
                    Log.e("Register", "Image upload failed", e)
                    Toast.makeText(this, "Bild-Upload fehlgeschlagen: ${e.message}", Toast.LENGTH_SHORT).show()
                    val profile = UserProfile(
                        username = username,
                        profileName = displayName,
                        birthDate = birthDate,
                        age = age,
                        height = 170,
                        weight = 70.0,
                        profilePicUrl = "default",
                    password = etPassword.text.toString(),
                        createdAt = System.currentTimeMillis(),
                        isDiscoverable = true,
                        showStatus = false, // Online status initially deactivated
                        gender = selectedGender,
                        contractDurationMonths = null
                    )
                    saveToFirestore(profile)
                }
        }
    }

    private fun saveToFirestore(profile: UserProfile) {
        db.collection("users").document(profile.username).set(profile)
            .addOnSuccessListener { saveLocallyAndFinish(profile) }
            .addOnFailureListener { e: Exception ->
                btnNext.isEnabled = true
                btnNext.text = "Registrieren"
                Toast.makeText(this, "Firestore Fehler: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    private fun saveLocallyAndFinish(profile: UserProfile) {
        lifecycleScope.launch {
            // 0. Migriere Gast-Gutscheine bevor wir den User einloggen
            val guestIdentifier = GuestManager.getOrCreateIdentifier(this@RegisterActivity)
            
            val savedImagePath = profile.profilePicUrl
            
            val user = User(
                username = profile.username, 
                displayName = profile.profileName, 
                profileImageUri = savedImagePath, 
                isCurrent = true,
                isStayLoggedIn = true
            )
            
            localDb.userDao().resetCurrentUsers()
            val newUserId = localDb.userDao().insertUser(user)
            val newUserIdentifier = "user_$newUserId"
            
            if (guestIdentifier.startsWith("guest_")) {
                localDb.contestDao().migrateGuestVouchers(guestIdentifier, newUserIdentifier)
            }
            
            try {
                PrefsHelper.getEncryptedPrefs(this@RegisterActivity).edit().apply {
                    putBoolean("stay_logged_in", true)
                    putBoolean("use_biometric_${profile.username}", cbBiometric.isChecked)
                    putString("password_${profile.username}", etPassword.text.toString())
                    apply()
                }
            } catch (e: Exception) { Log.e("Register", "Prefs error", e) }
            
            getSharedPreferences("user_data", Context.MODE_PRIVATE).edit().apply {
                putString("username", profile.username)
                putString("display_name", profile.profileName)
                putString("profile_image_uri", savedImagePath)
                apply()
            }

            FcmHelper.updateToken(profile.username)

            Toast.makeText(this@RegisterActivity, "Registrierung abgeschlossen!", Toast.LENGTH_SHORT).show()
            startActivity(Intent(this@RegisterActivity, ProfileActivity::class.java))
            finishAffinity()
        }
    }

    private fun updateStepVisibility() {
        layouts.forEach { it.visibility = View.GONE }
        layouts[currentStep - 1].visibility = View.VISIBLE
        tvStepTitle.text = "Schritt $currentStep / $totalSteps"
        btnNext.text = if (currentStep == totalSteps) "Registrieren" else "Weiter"
        btnStepBack.visibility = if (currentStep == 1) View.INVISIBLE else View.VISIBLE
        validateStep()
    }

    private fun showGlobalMenu() {
        MenuHelper.showSettingsMenu(this, locationPermissionLauncher, mapPermissionLauncher)
    }

}
