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
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.firestore
import com.google.firebase.storage.storage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.*

class RegisterActivity : AppCompatActivity() {

    private var currentStep = 1
    private val totalSteps = 7
    private var selectedImageUri: Uri? = null
    private val localDb by lazy { AppDatabase.getDatabase(this) }
    private val db = Firebase.firestore
    private val storage = Firebase.storage

    private lateinit var layouts: List<View>
    private lateinit var tvStepTitle: TextView
    private lateinit var btnNext: Button
    private lateinit var btnStepBack: Button
    
    // Step 1: Name
    private lateinit var etFirstName: EditText
    private lateinit var etLastName: EditText

    // Step 2: Geburtsdatum
    private lateinit var tvSelectedYear: TextView
    private lateinit var tvSelectedMonth: TextView
    private lateinit var tvSelectedDay: TextView
    private lateinit var tvAgePreview: TextView
    private var selYear: Int? = null
    private var selMonth: Int? = null // 0-11
    private var selDay: Int? = null

    // Step 3: Geschlecht
    private lateinit var rgGender: RadioGroup
    private var selectedGender: String = "" // Will be set from strings

    // Step 4: Kontakt
    private lateinit var etEmail: EditText
    private lateinit var tvEmailError: TextView
    private lateinit var etPhoneMobile: EditText
    
    // Step 5: Profilbild
    private lateinit var ivProfilePreview: ImageView
    private var isImageSelected = false

    // Step 6: Sicherheit
    private lateinit var etUsername: EditText
    private var technicalUsername: String = ""
    private lateinit var etDisplayName: EditText
    private lateinit var tvUsernameStatus: TextView
    private lateinit var etPassword: EditText
    private lateinit var etPasswordAgain: EditText
    private lateinit var tvPwCritLength: TextView
    private lateinit var tvPwCritCats: TextView
    private lateinit var tvPwCritMatch: TextView
    private lateinit var btnTogglePw1: ImageButton
    private lateinit var btnTogglePw2: ImageButton
    private lateinit var cbBiometric: CheckBox
    
    // Step 7: Zusammenfassung & AGB
    private lateinit var ivSummaryPic: ImageView
    private lateinit var tvSummaryDetails: TextView
    private lateinit var cbAcceptTerms: CheckBox

    private val locationPermissionLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) {}
    private val mapPermissionLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) {}

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedImageUri = uri
            ivProfilePreview.setImageURI(uri)
            ivProfilePreview.imageTintList = null
            ivProfilePreview.setPadding(0, 0, 0, 0)
            isImageSelected = true
            validateStep()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_register)

        val registerRoot = findViewById<View>(R.id.registerRoot)
        ViewCompat.setOnApplyWindowInsetsListener(registerRoot) { view, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
            windowInsets
        }

        selectedGender = getString(R.string.register_please_choose)
        initViews()
        setupListeners()
        updateStepVisibility()

        findViewById<Button>(R.id.btnCancel).setOnClickListener { finish() }
        findViewById<ImageButton>(R.id.btnMenu).setOnClickListener { showGlobalMenu() }
        btnNext.setOnClickListener { handleNext() }
        btnStepBack.setOnClickListener { handleBack() }
    }

    private fun initViews() {
        layouts = listOf(
            findViewById(R.id.layoutStep1),
            findViewById(R.id.layoutStep2),
            findViewById(R.id.layoutStep3),
            findViewById(R.id.layoutStep4),
            findViewById(R.id.layoutStep5),
            findViewById(R.id.layoutStep6),
            findViewById(R.id.layoutStep7)
        )

        tvStepTitle = findViewById(R.id.tvStepTitle)
        btnNext = findViewById(R.id.btnNext)
        btnStepBack = findViewById(R.id.btnStepBack)

        // Step 1: Name
        etFirstName = findViewById(R.id.etFirstName)
        etLastName = findViewById(R.id.etLastName)

        // Step 2: DOB
        tvSelectedYear = findViewById(R.id.tvSelectedYear)
        tvSelectedMonth = findViewById(R.id.tvSelectedMonth)
        tvSelectedDay = findViewById(R.id.tvSelectedDay)
        tvAgePreview = findViewById(R.id.tvAgePreview)

        // Step 3: Gender
        rgGender = findViewById(R.id.rgGender)

        // Step 4: Contact
        etEmail = findViewById(R.id.etEmail)
        tvEmailError = findViewById(R.id.tvEmailError)
        etPhoneMobile = findViewById(R.id.etPhoneMobile)

        // Step 5: Profile Pic
        ivProfilePreview = findViewById(R.id.ivProfilePreview)

        // Step 6: Security
        etUsername = findViewById(R.id.etUsername)
        etUsername.isEnabled = false
        etUsername.alpha = 0.7f
        tvUsernameStatus = findViewById(R.id.tvUsernameStatus)
        etDisplayName = findViewById(R.id.etDisplayName)
        etPassword = findViewById(R.id.etPassword)
        etPasswordAgain = findViewById(R.id.etPasswordAgain)
        tvPwCritLength = findViewById(R.id.tvPwCritLength)
        tvPwCritCats = findViewById(R.id.tvPwCritCats)
        tvPwCritMatch = findViewById(R.id.tvPwCritMatch)
        btnTogglePw1 = findViewById(R.id.btnTogglePw1)
        btnTogglePw2 = findViewById(R.id.btnTogglePw2)
        cbBiometric = findViewById(R.id.cbBiometric)

        // Step 7: Summary
        ivSummaryPic = findViewById(R.id.ivSummaryPic)
        tvSummaryDetails = findViewById(R.id.tvSummaryDetails)
        cbAcceptTerms = findViewById(R.id.cbAcceptTerms)
    }

    private fun setupListeners() {
        val genericWatcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { validateStep() }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }

        // Step 1
        etFirstName.addTextChangedListener(genericWatcher)
        etLastName.addTextChangedListener(genericWatcher)

        // Step 2
        tvSelectedYear.setOnClickListener { showYearPicker() }
        tvSelectedMonth.setOnClickListener { if (selYear != null) showMonthPicker() }
        tvSelectedDay.setOnClickListener { if (selYear != null && selMonth != null) showDayPicker() }

        // Step 3
        rgGender.setOnCheckedChangeListener { _, checkedId ->
            selectedGender = when(checkedId) {
                R.id.rbMale -> getString(R.string.register_gender_male)
                R.id.rbFemale -> getString(R.string.register_gender_female)
                R.id.rbDiverse -> getString(R.string.register_gender_diverse)
                else -> getString(R.string.register_please_choose)
            }
            validateStep()
        }

        // Step 4
        etEmail.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val email = s.toString()
                val isValid = android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()
                tvEmailError.visibility = if (isValid || email.isEmpty()) View.GONE else View.VISIBLE
                validateStep()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
        etPhoneMobile.addTextChangedListener(genericWatcher)

        // Step 5
        findViewById<Button>(R.id.btnSelectImage).setOnClickListener { 
            pickImageLauncher.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) 
        }
        findViewById<Button>(R.id.btnDefaultImage).setOnClickListener {
            selectedImageUri = null
            ivProfilePreview.setImageResource(R.drawable.ic_person)
            isImageSelected = true
            validateStep()
        }

        // Step 6
        etDisplayName.addTextChangedListener(genericWatcher)
        val passwordWatcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                updatePasswordUI()
                validateStep()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }
        etPassword.addTextChangedListener(passwordWatcher)
        etPasswordAgain.addTextChangedListener(passwordWatcher)
        btnTogglePw1.setOnClickListener { togglePasswordVisibility(etPassword, btnTogglePw1) }
        btnTogglePw2.setOnClickListener { togglePasswordVisibility(etPasswordAgain, btnTogglePw2) }
        cbBiometric.setOnCheckedChangeListener { _, isChecked -> if (isChecked) checkBiometricSupport() }

        // Step 7
        cbAcceptTerms.setOnCheckedChangeListener { _, _ -> validateStep() }
        findViewById<Button>(R.id.btnShowAGB).setOnClickListener { showLegalSheet("AGB") }
        findViewById<Button>(R.id.btnShowPrivacy).setOnClickListener { showLegalSheet("Datenschutz") }
    }

    private fun togglePasswordVisibility(editText: EditText, button: ImageButton) {
        if (editText.inputType == (android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD)) {
            editText.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            button.setImageResource(R.drawable.ic_eye_hidden)
        } else {
            editText.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            button.setImageResource(R.drawable.ic_eye_visible)
        }
        editText.setSelection(editText.text.length)
    }

    private fun validateDisplayName(name: String): Boolean {
        return name.length in 3..20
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
        val normalized = name.lowercase().replace(" ", "")
        lifecycleScope.launch {
            val bridgeResult = FitnessKindAuthBridge.checkUsernameAvailable(normalized)
            if (bridgeResult != null) {
                onResult(bridgeResult)
            } else {
                db.collection("users")
                    .whereEqualTo("save_username", normalized)
                    .limit(1)
                    .get()
                    .addOnSuccessListener { query -> onResult(query.isEmpty) }
                    .addOnFailureListener { onResult(true) }
            }
        }
    }

    private fun findAvailableUsername(base: String, suffix: Int, onResult: (String) -> Unit) {
        val candidate = if (suffix == 1) base else "$base$suffix"
        isUsernameAvailable(candidate) { available ->
            if (available) {
                onResult(candidate)
            } else {
                findAvailableUsername(base, suffix + 1, onResult)
            }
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
        showSelectionSheet(getString(R.string.register_year), years) { year ->
            selYear = year.toInt()
            tvSelectedYear.text = year
            selMonth = null
            selDay = null
            tvSelectedMonth.text = getString(R.string.register_please_choose)
            tvSelectedDay.text = getString(R.string.register_please_choose)
            validateStep()
        }
    }

    private fun showMonthPicker() {
        val months = listOf("Januar", "Februar", "März", "April", "Mai", "Juni", "Juli", "August", "September", "Oktober", "November", "Dezember")
        showSelectionSheet(getString(R.string.register_month), months) { month ->
            selMonth = months.indexOf(month)
            tvSelectedMonth.text = month
            selDay = null
            tvSelectedDay.text = getString(R.string.register_please_choose)
            validateStep()
        }
    }

    private fun showDayPicker() {
        val cal = Calendar.getInstance().apply { set(selYear!!, selMonth!!, 1) }
        val maxDays = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val days = (1..maxDays).map { it.toString() }
        showSelectionSheet(getString(R.string.register_day), days) { day ->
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
            tvAgePreview.text = getString(R.string.register_summary_age_preview, calculateAge(selYear!!, selMonth!!, selDay!!))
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
        findViewById<Button>(R.id.btnSelectImage).setOnClickListener { pickImageLauncher.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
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
        tvPwCritLength.text = if (lengthValid) getString(R.string.join_pw_crit_length_ok) else getString(R.string.join_pw_crit_length)
        tvPwCritLength.setTextColor(if (lengthValid) Color.GREEN else Color.RED)
        var cats = 0
        if (p1.any { it.isLowerCase() }) cats++
        if (p1.any { it.isUpperCase() }) cats++
        if (p1.any { it.isDigit() }) cats++
        if (p1.any { "!@#$%^&*()_+-=".contains(it) }) cats++
        val catsValid = cats >= 2
        tvPwCritCats.text = if (catsValid) getString(R.string.join_pw_crit_cats_ok) else getString(R.string.join_pw_crit_cats)
        tvPwCritCats.setTextColor(if (catsValid) Color.GREEN else Color.RED)
        val matchValid = p1 == p2 && p1.isNotEmpty()
        tvPwCritMatch.text = if (matchValid) getString(R.string.join_pw_crit_match_ok) else getString(R.string.join_pw_crit_match)
        tvPwCritMatch.setTextColor(if (matchValid) Color.GREEN else Color.RED)
    }

    private fun checkBiometricSupport() {
        val biometricManager = androidx.biometric.BiometricManager.from(this)
        when (biometricManager.canAuthenticate(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG)) {
            androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS -> {}
            else -> {
                Toast.makeText(this, getString(R.string.register_biometric_unsupported), Toast.LENGTH_SHORT).show()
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
        LegalTextsHelper.bindHelpMenuSheet(this, view, title) { dialog.dismiss() }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun updateSummary() {
        if (selectedImageUri != null) ivSummaryPic.setImageURI(selectedImageUri) else ivSummaryPic.setImageResource(R.drawable.ic_person)
        val details = StringBuilder()
        details.append(getString(R.string.register_summary_name, etFirstName.text, etLastName.text))
        details.append(getString(R.string.register_summary_dob, "$selDay.${selMonth!! + 1}.$selYear", tvAgePreview.text))
        details.append(getString(R.string.register_summary_gender, selectedGender))
        details.append(getString(R.string.register_summary_email, etEmail.text))
        details.append(getString(R.string.register_summary_username, technicalUsername))
        tvSummaryDetails.text = details.toString()
    }

    private fun validateStep() {
        val isValid = when (currentStep) {
            1 -> etFirstName.text.isNotEmpty() && etLastName.text.isNotEmpty()
            2 -> selYear != null && selMonth != null && selDay != null
            3 -> rgGender.checkedRadioButtonId != -1
            4 -> android.util.Patterns.EMAIL_ADDRESS.matcher(etEmail.text).matches() && etPhoneMobile.text.isNotEmpty()
            5 -> isImageSelected
            6 -> technicalUsername.isNotEmpty() && validateDisplayName(etDisplayName.text.toString()) && isPwValid()
            7 -> cbAcceptTerms.isChecked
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
            if (currentStep == 6) {
                val firstName = etFirstName.text.toString().trim()
                val lastName = etLastName.text.toString().trim()
                
                val technicalBase = "$firstName$lastName".filter { it.isLetter() }
                
                btnNext.isEnabled = false
                tvUsernameStatus.text = getString(R.string.register_generating_username)
                tvUsernameStatus.setTextColor(Color.GRAY)
                
                findAvailableUsername(technicalBase, 1) { uniqueName ->
                    runOnUiThread {
                        technicalUsername = uniqueName
                        etUsername.setText(uniqueName)
                        tvUsernameStatus.text = getString(R.string.register_username_available)
                        tvUsernameStatus.setTextColor(Color.GREEN)
                        validateStep()
                    }
                }
            }
            if (currentStep == 7) updateSummary()
            updateStepVisibility()
        } else {
            finalizeRegistration()
        }
    }

    private fun handleBack() { if (currentStep > 1) { currentStep--; updateStepVisibility() } }

    private fun finalizeRegistration() {
        // watchdogErstellung: sichtbare Meldung statt endlos laden
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            if (!isFinishing) Toast.makeText(this, "Erstellung dauert zu lange. Cloud antwortet nicht, bitte erneut versuchen.", Toast.LENGTH_LONG).show()
        }, 20000)
        btnNext.isEnabled = false
        btnNext.text = "..."
        val firstName = etFirstName.text.toString().trim()
        val lastName = etLastName.text.toString().trim()
        val displayName = etDisplayName.text.toString().trim()
        val birthDate = "$selDay.${selMonth!! + 1}.$selYear"
        val age = calculateAge(selYear!!, selMonth!!, selDay!!)

        lifecycleScope.launch {
            try {
                // Auth-Bridge (Admin SDK) übernimmt Registrierung & Custom-Token-Sign-In sicher serverseitig.
                // Direkte Client-Zugriffe auf staff-only `metadata`/`uid_registry` vermeiden, damit es nie zu PERMISSION_DENIED kommt.
                val now = System.currentTimeMillis()
                val nextUid = "SeS UID $now"
                val profile = UserProfile(
                    uid = nextUid,
                    save_username = technicalUsername.lowercase().replace(" ", ""),
                    view_username = displayName,
                    profileName = displayName,
                    firstName = firstName,
                    lastName = lastName,
                    birthDate = birthDate,
                    age = age,
                    gender = selectedGender,
                    email = etEmail.text.toString().trim(),
                    phoneMobile = etPhoneMobile.text.toString().trim(),
                    accountStatus = AccountStatus.PROSPECT,
                    accountStatusUpdatedAt = now,
                    accountStatusUpdatedBy = "app_register",
                    isMember = false,
                    isGuest = false,
                    userLabel = "Second_Stage User",
                    password = SecurityHelper.hashPassword(etPassword.text.toString()),
                    createdAt = now,
                    account_since_date = now,
                    isDiscoverable = true,
                    showStatus = false
                )

                saveToFirestore(profile)
            } catch (e: Exception) {
                Log.e("Register", "Fehler bei Registrierung", e)
                btnNext.isEnabled = true
                btnNext.text = getString(R.string.register_btn_finish)
                Toast.makeText(this@RegisterActivity, getString(R.string.register_error_generic, e.message), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private suspend fun getNextSequentialUid(prefix: String, counterDoc: String): String {
        val counterRef = db.collection("metadata").document(counterDoc)
        return kotlinx.coroutines.withTimeoutOrNull(10000) { db.runTransaction { transaction ->
            val snapshot = transaction.get(counterRef)
            val currentMax = snapshot.getLong("currentMax") ?: 0L
            val next = currentMax + 1
            
            transaction.set(counterRef, mapOf("currentMax" to next), com.google.firebase.firestore.SetOptions.merge())
            
            val fullUid = "$prefix$next"
            val registryRef = db.collection("uid_registry").document(fullUid)
            transaction.set(registryRef, mapOf(
                "assignedAt" to FieldValue.serverTimestamp(),
                "status" to "reserved"
            ))

            fullUid
        }.await() } ?: (prefix + System.currentTimeMillis())
    }

    private fun compressProfileImage(uri: Uri): ByteArray? {
        return try {
            val rawBytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            if (rawBytes.isEmpty()) return null
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            val maxDim = 1024
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxDim * 2 || bounds.outHeight / sampleSize > maxDim * 2) {
                sampleSize *= 2
            }
            val decodeOpts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = android.graphics.BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                ?: return null
            val scale = minOf(1f, maxDim.toFloat() / maxOf(decoded.width, decoded.height).toFloat())
            val scaled = if (scale < 1f) {
                android.graphics.Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).toInt().coerceAtLeast(1),
                    (decoded.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else decoded
            val out = java.io.ByteArrayOutputStream()
            scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out)
            if (scaled !== decoded) decoded.recycle()
            scaled.recycle()
            out.toByteArray().takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    private fun uploadImageAndFinish(profile: UserProfile) {
        saveToFirestore(profile)
    }

    private fun saveToFirestore(profile: UserProfile) {
        val timeoutHandler = android.os.Handler(android.os.Looper.getMainLooper())
        val timeoutRunnable = Runnable {
            if (!isFinishing && !isDestroyed) {
                btnNext.isEnabled = true
                btnNext.text = getString(R.string.register_btn_finish)
                Toast.makeText(this, "Cloud antwortet nicht. Bitte Internet prüfen und erneut versuchen.", Toast.LENGTH_LONG).show()
            }
        }
        timeoutHandler.postDelayed(timeoutRunnable, 30000)

        fun cancelTimeout() {
            timeoutHandler.removeCallbacks(timeoutRunnable)
        }

        lifecycleScope.launch {
            try {
                val res = FitnessKindAuthBridge.registerAndSignIn(
                    uid = profile.uid,
                    saveUsername = profile.save_username,
                    viewUsername = profile.view_username,
                    passwordHash = profile.password,
                    firstName = profile.firstName,
                    lastName = profile.lastName,
                    email = profile.email,
                    gender = profile.gender,
                    birthDate = profile.birthDate,
                    favoriteStudio = profile.favoriteStudio
                )
                if (!res.ok) {
                    cancelTimeout()
                    btnNext.isEnabled = true
                    btnNext.text = getString(R.string.register_btn_finish)
                    Toast.makeText(this@RegisterActivity, res.errorGerman.ifBlank { "Registrierung fehlgeschlagen." }, Toast.LENGTH_LONG).show()
                    return@launch
                }
                val finalProfile = if (res.uid.isNotBlank() && res.uid != profile.uid) {
                    profile.copy(uid = res.uid)
                } else profile

                val imgUri = selectedImageUri
                if (imgUri != null) {
                    val compressed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        compressProfileImage(imgUri)
                    }
                    val ref = storage.reference.child("profile_pics/${finalProfile.uid}/avatar_${System.currentTimeMillis()}.jpg")
                    val metadata = com.google.firebase.storage.StorageMetadata.Builder()
                        .setContentType("image/jpeg")
                        .build()
                    val uploadTask = if (compressed != null) {
                        ref.putBytes(compressed, metadata)
                    } else {
                        ref.putFile(imgUri, metadata)
                    }
                    uploadTask
                        .addOnSuccessListener {
                            ref.downloadUrl
                                .addOnSuccessListener { downloadUri ->
                                    val picUrl = downloadUri.toString()
                                    db.collection("users").document(finalProfile.uid)
                                        .update("profilePicUrl", picUrl)
                                        .addOnFailureListener { }
                                    cancelTimeout()
                                    saveLocallyAndFinish(finalProfile.copy(profilePicUrl = picUrl))
                                }
                                .addOnFailureListener {
                                    cancelTimeout()
                                    saveLocallyAndFinish(finalProfile)
                                }
                        }
                        .addOnFailureListener { e ->
                            cancelTimeout()
                            Toast.makeText(this@RegisterActivity, "Profilbild konnte nicht hochgeladen werden: ${e.localizedMessage ?: "Fehler"}", Toast.LENGTH_SHORT).show()
                            saveLocallyAndFinish(finalProfile)
                        }
                } else {
                    cancelTimeout()
                    saveLocallyAndFinish(finalProfile)
                }
            } catch (e: Exception) {
                cancelTimeout()
                btnNext.isEnabled = true
                btnNext.text = getString(R.string.register_btn_finish)
                Toast.makeText(this@RegisterActivity, getString(R.string.register_error_firestore, e.message), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun saveLocallyAndFinish(profile: UserProfile) {
        lifecycleScope.launch {
            val guestIdentifier = GuestManager.getOrCreateIdentifier(this@RegisterActivity)
            val user = User(
                uid = profile.uid,
                save_username = profile.save_username,
                view_username = profile.view_username,
                profileImageUri = if (profile.profilePicUrl == "default") null else profile.profilePicUrl,
                isCurrent = true,
                isStayLoggedIn = true,
                accountStatus = AccountStatus.PROSPECT,
                isMember = false,
                isGuest = false,
                isAdmin = profile.isAdmin,
                gender = profile.gender,
                userLabel = "Second_Stage User",
                account_since_date = profile.account_since_date
            )
            localDb.userDao().resetCurrentUsers()
            val newUserId = localDb.userDao().insertUser(user)
            val newUserIdentifier = profile.uid // Use the permanent UID instead of local primary key

            // Migration entfernt für strikte Trennung zwischen Gast und Profil
            /*
            if (guestIdentifier.startsWith("guest_")) {
                localDb.contestDao().migrateGuestVouchers(guestIdentifier, newUserIdentifier)
                // Sync migrated entries to Firestore
                val migratedEntries = localDb.contestDao().getAllEntries().filter { it.identifier == newUserIdentifier }
                migratedEntries.forEach { entry ->
                    FirestoreSyncHelper.syncContestEntry(entry)
                }
            }
            */
            try {
                // Öffentliches, PII-freies Suchprofil für Freundessuche anlegen (kein E-Mail/Telefon/Adresse/Passwort!)
                val publicProfileData = hashMapOf<String, Any>(
                    "uid" to profile.uid,
                    "save_username" to profile.save_username.take(64),
                    "view_username" to profile.view_username.take(80),
                    "profileName" to profile.profileName.take(80),
                    "profilePicUrl" to profile.profilePicUrl.ifBlank { "default" },
                    "userLabel" to "",
                    "bio" to profile.bio.take(300),
                    "favStudio" to profile.favoriteStudio.take(100),
                    "isVerified" to false,
                    "isMember" to false,
                    "isDiscoverable" to true,
                    "isOnline" to true,
                    "showStatus" to false,
                    "updatedAt" to System.currentTimeMillis()
                )
                db.collection("public_profiles").document(profile.uid).set(publicProfileData)
            } catch (_: Exception) {}
            try {
                PrefsHelper.getEncryptedPrefs(this@RegisterActivity).edit().apply {
                    putBoolean("stay_logged_in", true)
                    putBoolean("use_biometric_${profile.uid}", cbBiometric.isChecked)
                    putString("password_${profile.uid}", etPassword.text.toString())
                    apply()
                }

                getSharedPreferences("user_data", Context.MODE_PRIVATE).edit().apply {
                    putString("uid", profile.uid)
                    putString("save_username", profile.save_username)
                    putString("view_username", profile.view_username)
                    putString("display_name", profile.view_username)
                    putString("profile_image_uri", if (profile.profilePicUrl == "default") null else profile.profilePicUrl)
                    apply()
                }
            } catch (e: Exception) { Log.e("Register", "Prefs error", e) }
            FcmHelper.updateToken(profile.uid)
            Toast.makeText(this@RegisterActivity, getString(R.string.register_finish_success), Toast.LENGTH_SHORT).show()
            startActivity(Intent(this@RegisterActivity, ProfileActivity::class.java))
            finishAffinity()
        }
    }

    private fun updateStepVisibility() {
        layouts.forEach { it.visibility = View.GONE }
        layouts[currentStep - 1].visibility = View.VISIBLE
        tvStepTitle.text = getString(R.string.register_step_format, currentStep, totalSteps)
        btnNext.text = if (currentStep == totalSteps) getString(R.string.register_btn_finish) else getString(R.string.register_btn_next)
        btnStepBack.visibility = if (currentStep == 1) View.INVISIBLE else View.VISIBLE
        btnStepBack.text = getString(R.string.register_btn_back)
        validateStep()
    }

    private fun showGlobalMenu() {
        MenuHelper.showSettingsMenu(this, locationPermissionLauncher, mapPermissionLauncher)
    }

}
