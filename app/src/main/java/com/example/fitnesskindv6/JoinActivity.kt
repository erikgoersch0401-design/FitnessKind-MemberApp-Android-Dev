package com.example.fitnesskindv6

import android.app.Activity
import android.content.Intent
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import com.google.firebase.Firebase
import com.google.firebase.storage.storage
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.*
import android.location.Geocoder
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import com.google.android.gms.location.LocationServices
import java.io.File

class JoinActivity : AppCompatActivity() {

    private var joinMapView: CommunityMapCanvasView? = null
    private var joinMapHintTv: TextView? = null
    private val locationPermissionRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
        if (permissions.getOrDefault(Manifest.permission.ACCESS_FINE_LOCATION, false) ||
            permissions.getOrDefault(Manifest.permission.ACCESS_COARSE_LOCATION, false)) {
            fetchCurrentLocation()
        }
    }

    private var currentStep = 1
    private val totalSteps = 10
    private var selectedImageUri: Uri? = null
    private val firestore = Firebase.firestore
    private val storage = Firebase.storage
    private val roomDb by lazy { AppDatabase.getDatabase(this) }

    private lateinit var layouts: List<View>
    private lateinit var tvStepTitle: TextView
    private lateinit var btnNext: Button
    private lateinit var btnStepBack: Button

    // Step 1: Membership
    private var selectedMembership: String? = null
    private var selectedMembershipPrice: Double = 0.0
    private lateinit var membershipContainer: LinearLayout
    private var allMemberships = listOf<MembershipEntity>()

    // Step 2: Name
    private lateinit var etFirstName: EditText
    private lateinit var etLastName: EditText

    // Step 3: Geburtsdatum
    private lateinit var tvSelectedYear: TextView
    private lateinit var tvSelectedMonth: TextView
    private lateinit var tvSelectedDay: TextView
    private lateinit var tvAgePreview: TextView
    private lateinit var layoutGuardianInfo: View
    private lateinit var etGuardianFirstName: EditText
    private lateinit var etGuardianLastName: EditText
    private var selYear: Int? = null
    private var selMonth: Int? = null
    private var selDay: Int? = null
    private var isMinor = false

    // Step 4: Geschlecht
    private lateinit var rgGender: RadioGroup
    private lateinit var layoutGuardianGender: View
    private lateinit var rgGuardianGender: RadioGroup
    private var selectedGender: String = "" // Will be initialized in onCreate or on step change

    // Step 5: Adresse
    private lateinit var etCity: EditText
    private lateinit var etZipCode: EditText
    private lateinit var etStreet: EditText
    private lateinit var etHouseNumber: EditText
    private lateinit var tvAddressStatus: TextView
    private lateinit var mapContainer: FrameLayout

    // Step 6: Kontakt
    private lateinit var etEmail: EditText
    private lateinit var tvEmailError: TextView
    private lateinit var etPhoneMobile: EditText
    private lateinit var etPhoneLandline: EditText

    // Step 7: Bankverbindung
    private lateinit var etAccountHolder: EditText
    private lateinit var etIban: EditText
    private lateinit var etBic: EditText
    private lateinit var tvIbanStatus: TextView

    // Step 8: Profilbild
    private lateinit var ivProfilePreview: ImageView
    private var isImageSelected = false

    // Step 9: Sicherheit
    private lateinit var etUsername: EditText
    private var technicalUsername: String = ""
    private var isProgrammaticUsernameUpdate: Boolean = false
    private lateinit var tvUsernameStatus: TextView
    private lateinit var etDisplayName: EditText
    private lateinit var etPassword: EditText
    private lateinit var etPasswordAgain: EditText
    private lateinit var tvPwCritLength: TextView
    private lateinit var tvPwCritCats: TextView
    private lateinit var tvPwCritMatch: TextView
    private lateinit var btnTogglePw1: ImageButton
    private lateinit var btnTogglePw2: ImageButton

    // Step 10: Zusammenfassung
    private lateinit var ivSummaryPic: ImageView
    private lateinit var layoutSummarySections: LinearLayout
    private lateinit var tvSummaryDetails: TextView
    private lateinit var btnDocuments: Button
    private lateinit var layoutMinorConsent: View
    private lateinit var btnMinorOpen: Button
    private lateinit var cbAcceptTerms: CheckBox

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedImageUri = uri
            ivProfilePreview.setImageURI(uri)
            isImageSelected = true
            validateStep()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_join)

        selectedGender = getString(R.string.join_gender_none)

        initViews()
        setupListeners()
        updateStepVisibility()
        loadDynamicMemberships()
        initMap()
    }

    private fun initMap() {
        mapContainer.removeAllViews()
        val mv = CommunityMapCanvasView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setMapApiKey(CloudContentSyncManager.mapConfig.value.apiKey, forceReload = false)
        }
        val hintTv = TextView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = android.view.Gravity.BOTTOM
                val m = (8 * resources.displayMetrics.density).toInt()
                setMargins(m, m, m, m)
            }
            setBackgroundColor(Color.parseColor("#E67F1D1D"))
            setTextColor(Color.WHITE)
            textSize = 11.5f
            val p = (8 * resources.displayMetrics.density).toInt()
            setPadding(p, p, p, p)
            visibility = View.GONE
        }
        mv.onApiKeyErrorChanged = { errMsg ->
            runOnUiThread {
                if (errMsg.isNotBlank()) {
                    hintTv.text = "Karte kann nicht laden: $errMsg Admin richtet den Schlüssel im Studio Manager unter Mein Fitnessstudio → Karten & API ein."
                    hintTv.visibility = View.VISIBLE
                } else {
                    hintTv.visibility = View.GONE
                }
            }
        }
        mapContainer.addView(mv)
        mapContainer.addView(hintTv)
        joinMapView = mv
        joinMapHintTv = hintTv

        lifecycleScope.launch {
            CloudContentSyncManager.mapConfig.collectLatest { cfg ->
                joinMapView?.setMapApiKey(cfg.apiKey, forceReload = false)
            }
        }
    }

    private fun fetchCurrentLocation() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        val fusedClient = LocationServices.getFusedLocationProviderClient(this)
        fusedClient.lastLocation.addOnSuccessListener { location ->
            if (location != null) {
                val geocoder = Geocoder(this, Locale.getDefault())
                try {
                    val addresses = geocoder.getFromLocation(location.latitude, location.longitude, 1)
                    if (!addresses.isNullOrEmpty()) {
                        val addr = addresses[0]
                        etCity.setText(addr.locality)
                        etZipCode.setText(addr.postalCode)
                        etStreet.setText(addr.thoroughfare)
                        etHouseNumber.setText(addr.subThoroughfare)
                        updateMapMarker(location.latitude, location.longitude)
                    }
                } catch (e: Exception) {}
            }
        }
    }

    private fun updateMapMarker(lat: Double, lng: Double) {
        val addrLabel = listOf(
            listOf(etStreet.text?.toString()?.trim().orEmpty(), etHouseNumber.text?.toString()?.trim().orEmpty()).filter { it.isNotBlank() }.joinToString(" "),
            listOf(etZipCode.text?.toString()?.trim().orEmpty(), etCity.text?.toString()?.trim().orEmpty()).filter { it.isNotBlank() }.joinToString(" ")
        ).filter { it.isNotBlank() }.joinToString(", ")
        val pin = CommunityMapCanvasView.MapStudioPin(
            key = "join_address_pin",
            displayName = "Dein Standort",
            shortName = "Standort",
            address = addrLabel,
            lat = lat,
            lng = lng,
            occupancy = "",
            openingHours = "",
            phone = "",
            googleMapsUrl = "",
            reviewUrl = "",
            bannerImageUrl = "",
            isFavorite = false,
            isSelected = true,
            updatedAt = System.currentTimeMillis()
        )
        joinMapView?.setData(listOf(pin), emptyList(), emptyList(), "")
        joinMapView?.setCamera(lat, lng, 15.0, notify = false)
        mapContainer.visibility = View.VISIBLE
    }

    private fun loadDynamicMemberships() {
        CloudContentSyncManager.startRealtimeSync(this)
        CloudContentSyncManager.refreshMembershipsOnce(this)

        // Live-Flow aus Room beobachten (wird durch CloudContentSyncManager in Echtzeit aus Firestore 'memberships' gefüttert)
        // Filtert automatisch auf isActive == true und sortiert nach orderIndex ASC
        lifecycleScope.launch {
            roomDb.membershipDao().getActiveMembershipsFlow().collectLatest { activeList ->
                allMemberships = activeList
                renderMembershipBanners(activeList)
            }
        }
    }

    private fun renderMembershipBanners(list: List<MembershipEntity>) {
        membershipContainer.removeAllViews()
        if (list.isEmpty()) {
            renderNoMembershipsFallback()
            return
        }
        list.forEach { membership ->
            val card = layoutInflater.inflate(R.layout.item_membership_join_banner, membershipContainer, false)
            val tvName = card.findViewById<TextView>(R.id.tvBannerName)
            val tvScope = card.findViewById<TextView>(R.id.tvBannerScope)
            val tvServices = card.findViewById<TextView>(R.id.tvBannerServices)
            val tvDuration = card.findViewById<TextView>(R.id.tvBannerDuration)
            val tvPromotion = card.findViewById<TextView>(R.id.tvBannerPromotion)
            val root = card.findViewById<LinearLayout>(R.id.bannerRoot)

            tvName.text = membership.name
            tvDuration.text = getString(
                R.string.join_membership_duration_price,
                membership.minDuration,
                String.format(Locale.GERMANY, "%.2f€", membership.price)
            )
            tvScope.text = if (membership.scope == "studio" && membership.studioId.isNotBlank()) {
                "Nur ${membership.studioId}"
            } else {
                "Alle Studios"
            }

            val servicesPreview = membership.services.split("\n")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .take(2)
                .joinToString("\n")
            if (servicesPreview.isNotEmpty()) {
                tvServices.text = servicesPreview
                tvServices.visibility = View.VISIBLE
            } else {
                tvServices.visibility = View.GONE
            }

            if (selectedMembership == membership.name) {
                root.setBackgroundResource(R.drawable.bg_membership_selected)
            } else {
                root.setBackgroundResource(R.drawable.bg_membership_unselected)
            }

            if (!membership.promotionName.isNullOrEmpty()) {
                tvPromotion.text = membership.promotionName
                tvPromotion.visibility = View.VISIBLE
            } else {
                tvPromotion.visibility = View.GONE
            }

            card.setOnClickListener { showMembershipDetails(membership) }
            membershipContainer.addView(card)
        }
    }

    private fun renderNoMembershipsFallback() {
        membershipContainer.removeAllViews()
        firestore.collection("studios").get()
            .addOnSuccessListener { snap ->
                if (allMemberships.isNotEmpty()) return@addOnSuccessListener
                val items = snap.documents.mapNotNull { doc ->
                    val name = (doc.getString("name") ?: doc.id).trim()
                    val address = (doc.getString("address") ?: "").trim()
                    val hours = (doc.getString("openingHours") ?: "").trim()
                    val phone = (doc.getString("phone") ?: "").trim()
                    val email = (doc.getString("email") ?: "").trim()
                    if (name.isBlank() && address.isBlank()) null
                    else Triple(
                        name,
                        address,
                        listOfNotNull(
                            hours.takeIf { it.isNotBlank() }?.let { "Öffnungszeiten: $it" },
                            phone.takeIf { it.isNotBlank() }?.let { "Telefon: $it" },
                            email.takeIf { it.isNotBlank() }?.let { "E-Mail: $it" }
                        ).joinToString("\n")
                    )
                }
                if (items.isNotEmpty()) {
                    renderStudioFallbackUi(items)
                } else {
                    renderLoadErrorUi()
                }
            }
            .addOnFailureListener {
                if (allMemberships.isNotEmpty()) return@addOnFailureListener
                renderLoadErrorUi()
            }
    }

    private fun renderStudioFallbackUi(studios: List<Triple<String, String, String>>) {
        membershipContainer.removeAllViews()
        membershipContainer.addView(TextView(this).apply {
            text = "Aktuell keine Verträge verfügbar"
            setTextColor(Color.WHITE)
            textSize = 17f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 12.toPx(), 0, 10.toPx())
        })
        studios.forEach { (name, address, details) ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_membership_unselected)
                val p = 14.toPx()
                setPadding(p, p, p, p)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 8.toPx() }
            }
            card.addView(TextView(this).apply {
                text = name
                setTextColor(Color.WHITE)
                textSize = 16f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
            })
            if (address.isNotBlank()) {
                card.addView(TextView(this).apply {
                    text = address
                    setTextColor(Color.LTGRAY)
                    textSize = 13f
                    setPadding(0, 4.toPx(), 0, 0)
                })
            }
            if (details.isNotBlank()) {
                card.addView(TextView(this).apply {
                    text = details
                    setTextColor(Color.LTGRAY)
                    textSize = 12f
                    setPadding(0, 4.toPx(), 0, 0)
                })
            }
            membershipContainer.addView(card)
        }
    }

    private fun renderLoadErrorUi() {
        membershipContainer.removeAllViews()
        membershipContainer.addView(TextView(this).apply {
            text = "Ladefehler. Versuche es später noch mal bitte."
            setTextColor(Color.LTGRAY)
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(16.toPx(), 24.toPx(), 16.toPx(), 24.toPx())
            setBackgroundResource(R.drawable.bg_membership_unselected)
        })
    }

    private fun initViews() {
        membershipContainer = findViewById(R.id.membershipContainer)
        layouts = listOf(
            findViewById(R.id.layoutStep0),
            findViewById(R.id.layoutStep1),
            findViewById(R.id.layoutStep2),
            findViewById(R.id.layoutStep3),
            findViewById(R.id.layoutStep4),
            findViewById(R.id.layoutStep5),
            findViewById(R.id.layoutStep6),
            findViewById(R.id.layoutStep7),
            findViewById(R.id.layoutStep8),
            findViewById(R.id.layoutStep9)
        )

        tvStepTitle = findViewById(R.id.tvStepTitle)
        btnNext = findViewById(R.id.btnNext)
        btnStepBack = findViewById(R.id.btnStepBack)

        // Step 1: Membership - handled dynamically via membershipContainer

        // Step 2: Name
        etFirstName = findViewById(R.id.etFirstName)
        etLastName = findViewById(R.id.etLastName)

        // Step 3: Geburtsdatum
        tvSelectedYear = findViewById(R.id.tvSelectedYear)
        tvSelectedMonth = findViewById(R.id.tvSelectedMonth)
        tvSelectedDay = findViewById(R.id.tvSelectedDay)
        tvAgePreview = findViewById(R.id.tvAgePreview)
        layoutGuardianInfo = findViewById(R.id.layoutGuardianInfo)
        etGuardianFirstName = findViewById(R.id.etGuardianFirstName)
        etGuardianLastName = findViewById(R.id.etGuardianLastName)

        // Step 4: Geschlecht
        rgGender = findViewById(R.id.rgGender)
        layoutGuardianGender = findViewById(R.id.layoutGuardianGender)
        rgGuardianGender = findViewById(R.id.rgGuardianGender)

        // Step 5: Adresse
        etCity = findViewById(R.id.etCity)
        etZipCode = findViewById(R.id.etZipCode)
        etStreet = findViewById(R.id.etStreet)
        etHouseNumber = findViewById(R.id.etHouseNumber)
        tvAddressStatus = findViewById(R.id.tvAddressStatus)
        mapContainer = findViewById(R.id.mapContainer)

        // Step 6: Kontakt
        etEmail = findViewById(R.id.etEmail)
        tvEmailError = findViewById(R.id.tvEmailError)
        etPhoneMobile = findViewById(R.id.etPhoneMobile)
        etPhoneLandline = findViewById(R.id.etPhoneLandline)

        // Step 7: Bankverbindung
        etAccountHolder = findViewById(R.id.etAccountHolder)
        etIban = findViewById(R.id.etIban)
        etBic = findViewById(R.id.etBic)
        tvIbanStatus = findViewById(R.id.tvIbanStatus)

        // Step 8: Profilbild
        ivProfilePreview = findViewById(R.id.ivProfilePreview)

        // Step 9: Sicherheit
        etUsername = findViewById(R.id.etUsername)
        etUsername.isEnabled = false // Username cannot be changed manually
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

        // Step 10: Zusammenfassung
        ivSummaryPic = findViewById(R.id.ivSummaryPic)
        layoutSummarySections = findViewById(R.id.layoutSummarySections)
        tvSummaryDetails = findViewById(R.id.tvSummaryDetails)
        btnDocuments = findViewById(R.id.btnDocuments)
        layoutMinorConsent = findViewById(R.id.layoutMinorConsent)
        btnMinorOpen = findViewById(R.id.btnMinorOpen)
        cbAcceptTerms = findViewById(R.id.cbAcceptTerms)
    }

    private fun setupListeners() {
        findViewById<Button>(R.id.btnCancel).setOnClickListener { finish() }
        btnNext.setOnClickListener { handleNext() }
        btnStepBack.setOnClickListener { handleBack() }

        val genericWatcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { validateStep() }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }

        // Step 1: Membership
        // Banners are dynamic now

        // Step 2: Name (ausschließlich Buchstaben des lateinischen Alphabets)
        val nameFilter = UserUIHelper.latinNameInputFilter()
        etFirstName.filters = arrayOf(nameFilter)
        etLastName.filters = arrayOf(nameFilter)
        
        val capitalizeWatcherFirstName = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                if (s != null && s.isNotEmpty() && s[0].isLowerCase()) {
                    val capitalized = s.toString().replaceFirstChar { it.uppercase() }
                    etFirstName.removeTextChangedListener(this)
                    etFirstName.setText(capitalized)
                    etFirstName.setSelection(capitalized.length)
                    etFirstName.addTextChangedListener(this)
                }
                validateStep()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }
        val capitalizeWatcherLastName = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                if (s != null && s.isNotEmpty() && s[0].isLowerCase()) {
                    val capitalized = s.toString().replaceFirstChar { it.uppercase() }
                    etLastName.removeTextChangedListener(this)
                    etLastName.setText(capitalized)
                    etLastName.setSelection(capitalized.length)
                    etLastName.addTextChangedListener(this)
                }
                validateStep()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }

        etFirstName.addTextChangedListener(capitalizeWatcherFirstName)
        etLastName.addTextChangedListener(capitalizeWatcherLastName)

        // Step 3
        tvSelectedYear.setOnClickListener { showYearPicker() }
        tvSelectedMonth.setOnClickListener { if (selYear != null) showMonthPicker() }
        tvSelectedDay.setOnClickListener { if (selYear != null && selMonth != null) showDayPicker() }
        etGuardianFirstName.addTextChangedListener(genericWatcher)
        etGuardianLastName.addTextChangedListener(genericWatcher)

        // Step 4
        rgGender.setOnCheckedChangeListener { _, checkedId ->
            selectedGender = when(checkedId) {
                R.id.rbMale -> getString(R.string.join_gender_male)
                R.id.rbFemale -> getString(R.string.join_gender_female)
                R.id.rbDiverse -> getString(R.string.join_gender_diverse)
                else -> getString(R.string.join_gender_none)
            }
            validateStep()
        }
        rgGuardianGender.setOnCheckedChangeListener { _, _ -> validateStep() }

        // Step 5: Adresse
        val cityFilter = android.text.InputFilter { source, _, _, _, _, _ ->
            source.filter { it.isLetter() || it.isWhitespace() }
        }
        etCity.filters = arrayOf(cityFilter)

        val cityWatcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                if (s != null && s.isNotEmpty() && s[0].isLowerCase()) {
                    val capitalized = s.toString().replaceFirstChar { it.uppercase() }
                    etCity.removeTextChangedListener(this)
                    etCity.setText(capitalized)
                    etCity.setSelection(capitalized.length)
                    etCity.addTextChangedListener(this)
                }
                checkAddressValidity()
                validateStep()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }
        val streetWatcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                if (s != null && s.isNotEmpty() && s[0].isLowerCase()) {
                    val capitalized = s.toString().replaceFirstChar { it.uppercase() }
                    etStreet.removeTextChangedListener(this)
                    etStreet.setText(capitalized)
                    etStreet.setSelection(capitalized.length)
                    etStreet.addTextChangedListener(this)
                }
                checkAddressValidity()
                validateStep()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }
        etCity.addTextChangedListener(cityWatcher)
        etStreet.addTextChangedListener(streetWatcher)
        etZipCode.addTextChangedListener(genericWatcher)
        etHouseNumber.addTextChangedListener(genericWatcher)

        // Address Field Progression
        etZipCode.isEnabled = false
        etStreet.isEnabled = false
        etHouseNumber.isEnabled = false

        val addressFieldWatcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                etZipCode.isEnabled = etCity.text.isNotEmpty()
                etStreet.isEnabled = etZipCode.text.length == 5
                etHouseNumber.isEnabled = etStreet.text.isNotEmpty()
                
                etZipCode.alpha = if (etZipCode.isEnabled) 1.0f else 0.5f
                etStreet.alpha = if (etStreet.isEnabled) 1.0f else 0.5f
                etHouseNumber.alpha = if (etHouseNumber.isEnabled) 1.0f else 0.5f
                
                checkAddressValidity()
                validateStep()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }
        etCity.addTextChangedListener(addressFieldWatcher)
        etZipCode.addTextChangedListener(addressFieldWatcher)
        etStreet.addTextChangedListener(addressFieldWatcher)
        etHouseNumber.addTextChangedListener(addressFieldWatcher)

        // Step 6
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
        etEmail.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                getSystemService(android.view.autofill.AutofillManager::class.java)?.requestAutofill(v)
            }
        }
        etPhoneMobile.addTextChangedListener(genericWatcher)
        etPhoneMobile.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                getSystemService(android.view.autofill.AutofillManager::class.java)?.requestAutofill(v)
            }
        }

        // Step 7
        etAccountHolder.setOnFocusChangeListener { v, hasFocus ->
            if (hasFocus && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                getSystemService(android.view.autofill.AutofillManager::class.java)?.requestAutofill(v)
            }
        }
        etIban.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val input = s.toString()
                if (input.contains(" ")) {
                    etIban.setText(input.replace(" ", ""))
                    etIban.setSelection(etIban.text.length)
                    return
                }
                
                val iban = etIban.text.toString().uppercase()
                if (iban.length >= 2) {
                    val countryCode = iban.substring(0, 2)
                    if (countryCode.any { it !in 'A'..'Z' }) {
                        tvIbanStatus.text = getString(R.string.join_iban_invalid_start)
                        tvIbanStatus.visibility = View.VISIBLE
                        tvIbanStatus.setTextColor(Color.RED)
                    } else {
                        tvIbanStatus.visibility = View.GONE
                        val isSepa = isSepaIban(iban)
                        etBic.isEnabled = !isSepa && iban.isNotEmpty()
                        etBic.alpha = if (etBic.isEnabled) 1.0f else 0.5f
                    }
                }
                validateStep()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
        etAccountHolder.addTextChangedListener(genericWatcher)
        etBic.addTextChangedListener(genericWatcher)

        // Step 8
        findViewById<Button>(R.id.btnSelectImage).setOnClickListener { pickImageLauncher.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        findViewById<Button>(R.id.btnDefaultImage).setOnClickListener {
            selectedImageUri = null
            ivProfilePreview.setImageResource(R.drawable.ic_person)
            isImageSelected = true
            validateStep()
        }

        // Step 9: Sicherheit
        val usernameWatcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                if (!isProgrammaticUsernameUpdate) validateIdentity()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }
        etUsername.addTextChangedListener(usernameWatcher)

        val displayNameWatcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { validateStep() }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }
        etDisplayName.addTextChangedListener(displayNameWatcher)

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

        // Step 10
        btnMinorOpen.setOnClickListener { showMinorConsentDocuments() }
        btnDocuments.setOnClickListener { showDocumentsSheet() }
        cbAcceptTerms.setOnCheckedChangeListener { _, _ -> validateStep() }
    }

    private fun selectMembership(type: String) {
        selectedMembership = type
        validateStep()
    }

    private fun showMembershipDetails(membership: MembershipEntity) {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.sheet_membership_details, null)
        
        val tvTitle = view.findViewById<TextView>(R.id.tvSheetTitle)
        val tvContent = view.findViewById<TextView>(R.id.tvSheetContent)
        val btnClose = view.findViewById<Button>(R.id.btnSheetClose)
        val btnSelect = view.findViewById<Button>(R.id.btnSheetSelect)

        tvTitle.text = membership.name
        
        val content = StringBuilder()
        content.append(getString(R.string.join_membership_services_label))
        content.append(membership.services).append("\n\n")
        
        if (membership.starterPackagePrice > 0) {
            content.append(getString(R.string.join_membership_starter_package, String.format(Locale.GERMANY, "%.2f€", membership.starterPackagePrice)))
        }
        
        if (membership.discountedMonthsCount > 0 && membership.discountedPrice > 0) {
            val timing = if (membership.isDiscountAtStart) getString(R.string.join_timing_start) else getString(R.string.join_timing_after)
            content.append(getString(R.string.join_membership_discount_promo, 
                String.format(Locale.GERMANY, "%.2f€", membership.discountedPrice),
                timing,
                membership.discountedMonthsCount))
            content.append("\n")
            content.append(getString(R.string.join_membership_regular_price, String.format(Locale.GERMANY, "%.2f€", membership.price)))
        } else {
            content.append(getString(R.string.join_membership_price_label, String.format(Locale.GERMANY, "%.2f€", membership.price)))
        }
        
        tvContent.text = content.toString()

        btnClose.setOnClickListener { dialog.dismiss() }
        btnSelect.setOnClickListener {
            selectedMembership = membership.name
            selectedMembershipPrice = membership.price
            renderMembershipBanners(allMemberships) // Refresh selection UI
            dialog.dismiss()
            validateStep()
        }

        dialog.setContentView(view)
        dialog.show()
    }

    private fun validateDisplayName(name: String): Boolean {
        return name.length in 3..20 // Profile name allows special chars, just length check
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
            val available = FitnessKindAuthBridge.checkUsernameAvailable(normalized) ?: true
            onResult(available)
        }
    }

    private suspend fun getNextSequentialUid(prefix: String, counterDoc: String): String {
        val counterRef = firestore.collection("metadata").document(counterDoc)
        return kotlinx.coroutines.withTimeoutOrNull(10000) { firestore.runTransaction { transaction ->
            val snapshot = transaction.get(counterRef)
            val currentMax = snapshot.getLong("currentMax") ?: 0L
            val next = currentMax + 1
            
            transaction.set(counterRef, mapOf("currentMax" to next), SetOptions.merge())
            
            val fullUid = "$prefix$next"
            val registryRef = firestore.collection("uid_registry").document(fullUid)
            transaction.set(registryRef, mapOf(
                "assignedAt" to FieldValue.serverTimestamp(),
                "status" to "reserved"
            ))

            fullUid
        }.await() } ?: (prefix + System.currentTimeMillis())
    }

    private fun findAvailableUsername(base: String, suffix: Int, onResult: (String) -> Unit) {
        if (suffix > 10) {
            onResult("$base${(100..999).random()}")
            return
        }
        val candidate = if (suffix == 1) base else "$base$suffix"
        isUsernameAvailable(candidate) { available ->
            if (available) {
                onResult(candidate)
            } else {
                findAvailableUsername(base, suffix + 1, onResult)
            }
        }
    }

    private fun validateIdentity() {
        val user = etUsername.text.toString()
        val userFormatValid = validateUsername(user)
        tvUsernameStatus.setTextColor(if (userFormatValid) Color.GREEN else Color.RED)
        
        if (userFormatValid) {
            isUsernameAvailable(user) { available ->
                runOnUiThread {
                    if (!available) {
                        tvUsernameStatus.text = getString(R.string.join_username_taken)
                        tvUsernameStatus.setTextColor(Color.RED)
                    } else {
                        tvUsernameStatus.text = getString(R.string.join_username_available)
                        tvUsernameStatus.setTextColor(Color.GREEN)
                    }
                    validateStep()
                }
            }
        } else {
            tvUsernameStatus.text = getString(R.string.join_username_rules)
            validateStep()
        }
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

    private fun showMinorConsentDocuments() {
        val docs = listOf("Einverständniserklärung Erziehungsberechtigter", "Zusatzvereinbarung Minderjährige")
        showSelectionSheet("Vertragszustimmung", docs) { doc ->
            Toast.makeText(this, "Öffne $doc...", Toast.LENGTH_SHORT).show()
        }
    }

    private fun checkAddressValidity() {
        val zip = etZipCode.text.toString()
        val city = etCity.text.toString().trim()
        val street = etStreet.text.toString().trim()
        val nr = etHouseNumber.text.toString().trim()

        if (city.isEmpty()) {
            tvAddressStatus.visibility = View.GONE
            return
        }

        tvAddressStatus.visibility = View.VISIBLE
        
        // Basic local check for immediate feedback
        if (zip.isNotEmpty() && zip.length < 5) {
            tvAddressStatus.text = getString(R.string.join_address_incomplete)
            tvAddressStatus.setTextColor(Color.YELLOW)
            return
        }

        if (zip.length == 5 && city.isNotEmpty() && street.isNotEmpty() && nr.isNotEmpty()) {
            tvAddressStatus.text = getString(R.string.join_address_verifying)
            tvAddressStatus.setTextColor(Color.GRAY)
            
            lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    val geocoder = Geocoder(this@JoinActivity, Locale.getDefault())
                    val fullAddress = "$street $nr, $zip $city"
                    val results = geocoder.getFromLocationName(fullAddress, 1)
                    
                    runOnUiThread {
                        if (!results.isNullOrEmpty()) {
                            val addr = results[0]
                            val foundCity = addr.locality ?: addr.subAdminArea ?: ""
                            val foundZip = addr.postalCode ?: ""
                            val foundStreet = addr.thoroughfare ?: ""
                            val foundNr = addr.subThoroughfare ?: ""
                            
                            // Check hierarchy
                            val cityMatch = foundCity.equals(city, ignoreCase = true) || city.contains(foundCity, ignoreCase = true) || foundCity.contains(city, ignoreCase = true)
                            val zipMatch = foundZip == zip
                            val streetMatch = foundStreet.isNotEmpty() && (foundStreet.contains(street, ignoreCase = true) || street.contains(foundStreet, ignoreCase = true))
                            val nrMatch = foundNr.isNotEmpty() && (foundNr.contains(nr, ignoreCase = true) || nr.contains(foundNr, ignoreCase = true))

                            if (!cityMatch) {
                                tvAddressStatus.text = getString(R.string.join_address_city_not_found, city)
                                tvAddressStatus.setTextColor(Color.RED)
                            } else if (!zipMatch && foundZip.isNotEmpty()) {
                                tvAddressStatus.text = getString(R.string.join_address_zip_mismatch)
                                tvAddressStatus.setTextColor(Color.RED)
                            } else if (!streetMatch && foundStreet.isNotEmpty()) {
                                tvAddressStatus.text = getString(R.string.join_address_street_not_found)
                                tvAddressStatus.setTextColor(Color.RED)
                            } else if (!nrMatch && foundNr.isNotEmpty()) {
                                tvAddressStatus.text = getString(R.string.join_address_nr_not_found)
                                tvAddressStatus.setTextColor(Color.YELLOW)
                            } else {
                                tvAddressStatus.text = getString(R.string.join_address_verified)
                                tvAddressStatus.setTextColor(Color.GREEN)
                                updateMapMarker(addr.latitude, addr.longitude)
                            }
                        } else {
                            tvAddressStatus.text = getString(R.string.join_address_not_found)
                            tvAddressStatus.setTextColor(Color.RED)
                        }
                        validateStep()
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        tvAddressStatus.text = getString(R.string.join_address_network_error)
                        tvAddressStatus.setTextColor(Color.GRAY)
                        validateStep()
                    }
                }
            }
        } else {
            tvAddressStatus.text = getString(R.string.join_address_fill_all)
            tvAddressStatus.setTextColor(Color.GRAY)
        }
    }

    private fun isSepaIban(iban: String): Boolean {
        if (iban.length < 2) return true
        val countryCode = iban.substring(0, 2).uppercase()
        val sepaCountries = listOf("AT", "BE", "BG", "CY", "CZ", "DE", "DK", "EE", "ES", "FI", "FR", "GB", "GR", "HU", "IE", "IT", "LT", "LU", "LV", "MT", "NL", "PL", "PT", "RO", "SE", "SI", "SK", "HR", "IS", "LI", "NO", "CH", "MC", "SM")
        return sepaCountries.contains(countryCode)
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

    private fun validateStep() {
        val isValid = when (currentStep) {
            1 -> selectedMembership != null
            2 -> UserUIHelper.isLatinNameOnly(etFirstName.text.toString()) &&
                UserUIHelper.isLatinNameOnly(etLastName.text.toString())
            3 -> selYear != null && selMonth != null && selDay != null && (!isMinor || (etGuardianFirstName.text.isNotEmpty() && etGuardianLastName.text.isNotEmpty()))
            4 -> rgGender.checkedRadioButtonId != -1 && (!isMinor || rgGuardianGender.checkedRadioButtonId != -1)
            5 -> etCity.text.isNotEmpty() && etZipCode.text.length == 5 && etStreet.text.isNotEmpty() && etHouseNumber.text.isNotEmpty() && etHouseNumber.text.any { it.isDigit() } && tvAddressStatus.text.startsWith("✓")
            6 -> android.util.Patterns.EMAIL_ADDRESS.matcher(etEmail.text).matches() && etPhoneMobile.text.isNotEmpty()
            7 -> etAccountHolder.text.isNotEmpty() && etIban.text.length >= 15 && (isSepaIban(etIban.text.toString()) || etBic.text.isNotEmpty())
            8 -> isImageSelected
            9 -> technicalUsername.isNotEmpty() && validateDisplayName(etDisplayName.text.toString()) && isPwValid()
            10 -> cbAcceptTerms.isChecked
            else -> false
        }
        btnNext.isEnabled = isValid
        btnNext.alpha = if (isValid) 1.0f else 0.5f
    }

    private fun handleNext() {
        if (currentStep < totalSteps) {
            currentStep++
            if (currentStep == 5) {
                locationPermissionRequest.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }

            if (currentStep == 9) {
                // UI zeigt initial den Namen an
                val firstName = etFirstName.text.toString().trim()
                val lastName = etLastName.text.toString().trim()
                isProgrammaticUsernameUpdate = true
                etUsername.setText("$firstName $lastName")
                isProgrammaticUsernameUpdate = false
                etDisplayName.setText("")
                
                val technicalBase = "$firstName$lastName".filter { it.isLetter() }
                
                btnNext.isEnabled = false
                tvUsernameStatus.text = getString(R.string.join_username_generating)
                tvUsernameStatus.setTextColor(Color.GRAY)
                
                findAvailableUsername(technicalBase, 1) { uniqueName ->
                    runOnUiThread {
                        technicalUsername = uniqueName
                        // Wenn eine Zahl angehängt wurde oder der Name angepasst werden musste,
                        // zeigen wir diesen direkt im Feld an, wie gewünscht.
                        isProgrammaticUsernameUpdate = true
                        etUsername.setText(uniqueName)
                        isProgrammaticUsernameUpdate = false
                        tvUsernameStatus.text = getString(R.string.join_username_available)
                        tvUsernameStatus.setTextColor(Color.GREEN)
                        validateStep()
                    }
                }
            }
            if (currentStep == 10) updateSummary()
            updateStepVisibility()
        } else {
            finalizeRegistration()
        }
    }

    private fun handleBack() {
        if (currentStep > 1) {
            currentStep--
            updateStepVisibility()
        }
    }

    private fun updateStepVisibility() {
        layouts.forEach { it.visibility = View.GONE }
        layouts[currentStep - 1].visibility = View.VISIBLE
        tvStepTitle.text = getString(R.string.join_step_format, currentStep, totalSteps)
        btnNext.text = if (currentStep == totalSteps) getString(R.string.join_btn_finish) else getString(R.string.join_btn_next)
        btnStepBack.visibility = if (currentStep == 1) View.INVISIBLE else View.VISIBLE
        validateStep()
    }

    private fun updateSummary() {
        if (selectedImageUri != null) ivSummaryPic.setImageURI(selectedImageUri) else ivSummaryPic.setImageResource(R.drawable.ic_person)
        
        layoutSummarySections.removeAllViews()
        val selectedEntity = allMemberships.find { it.name == selectedMembership }

        // Section: Membership (Step 1)
        addSummarySection(getString(R.string.join_summary_membership), getString(R.string.join_summary_item_membership_detail, selectedEntity?.minDuration ?: 0, String.format(Locale.GERMANY, "%.2f€", selectedEntity?.price ?: 0.0)), 1)

        // Section: Personal Data (Steps 2, 3, 4)
        val personal = getString(R.string.join_summary_personal_detail, etFirstName.text, etLastName.text, selDay, selMonth!! + 1, selYear, selectedGender)
        addSummarySection(getString(R.string.join_summary_personal), personal, 2)

        // Section: Address (Step 5)
        val address = getString(R.string.join_summary_address_detail, etStreet.text, etHouseNumber.text, etZipCode.text, etCity.text)
        addSummarySection(getString(R.string.join_summary_address), address, 5)

        // Section: Contact (Step 6)
        val contact = getString(R.string.join_summary_contact_detail, etEmail.text, etPhoneMobile.text)
        addSummarySection(getString(R.string.join_summary_contact), contact, 6)

        // Section: Payment (Step 7)
        val bank = getString(R.string.join_summary_payment_detail, etAccountHolder.text, etIban.text)
        addSummarySection(getString(R.string.join_summary_payment), bank, 7)

        // Section: Security (Step 9)
        addSummarySection(getString(R.string.join_summary_account), getString(R.string.join_summary_account_detail, etUsername.text), 9)
        
        layoutMinorConsent.visibility = if (isMinor) View.VISIBLE else View.GONE
    }

    private fun addSummarySection(title: String, content: String, targetStep: Int) {
        val view = layoutInflater.inflate(android.R.layout.simple_list_item_2, layoutSummarySections, false)
        val text1 = view.findViewById<TextView>(android.R.id.text1)
        val text2 = view.findViewById<TextView>(android.R.id.text2)
        
        text1.text = title
        text1.setTextColor(resources.getColor(R.color.active_green, theme))
        text1.textSize = 16f
        
        text2.text = content
        text2.setTextColor(Color.WHITE)
        text2.textSize = 14f
        
        view.setPadding(0, 16, 0, 16)
        view.setOnClickListener {
            currentStep = targetStep
            updateStepVisibility()
        }
        layoutSummarySections.addView(view)
        
        // Add divider
        val divider = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
            setBackgroundColor(Color.DKGRAY)
        }
        layoutSummarySections.addView(divider)
    }

    private fun showYearPicker() {
        val maxYear = Calendar.getInstance().get(Calendar.YEAR)
        val years = (maxYear downTo 1930).map { it.toString() }
        showSelectionSheet("Jahr wählen", years) { year ->
            selYear = year.toInt()
            tvSelectedYear.text = year
            selMonth = null; selDay = null
            tvSelectedMonth.text = "Monat wählen..."; tvSelectedDay.text = "Tag wählen..."
            calculateAgePreview()
            validateStep()
        }
    }

    private fun showMonthPicker() {
        val months = listOf("Januar", "Februar", "März", "April", "Mai", "Juni", "Juli", "August", "September", "Oktober", "November", "Dezember")
        showSelectionSheet("Monat wählen", months) { month ->
            selMonth = months.indexOf(month)
            tvSelectedMonth.text = month
            selDay = null; tvSelectedDay.text = "Tag wählen..."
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

    private fun calculateAgePreview() {
        if (selYear != null && selMonth != null && selDay != null) {
            val today = Calendar.getInstance()
            var age = today.get(Calendar.YEAR) - selYear!!
            if (today.get(Calendar.MONTH) < selMonth!! || (today.get(Calendar.MONTH) == selMonth!! && today.get(Calendar.DAY_OF_MONTH) < selDay!!)) age--
            tvAgePreview.text = getString(R.string.join_age_preview, age)
            
            isMinor = age < 18
            layoutGuardianInfo.visibility = if (isMinor) View.VISIBLE else View.GONE
            layoutGuardianGender.visibility = if (isMinor) View.VISIBLE else View.GONE
        }
    }

    private fun showDocumentsSheet() {
        val docs = listOf("AGB", "Datenschutz", "Impressum", "Widerrufsbelehrung", "Hausordnung", "Mitgliedschaftsvertrag")
        showSelectionSheet("Vertrags Dokumente", docs) { doc ->
            if (doc == "Mitgliedschaftsvertrag") {
                val brand = CloudContentSyncManager.brandProfile.value
                val brandLong = brand.fullLegalName.ifBlank { brand.shortName.ifBlank { "Studio" } }
                val addr = brand.address.ifBlank { "" }
                val contractText = buildString {
                    appendLine("MITGLIEDSCHAFTSVERTRAG")
                    appendLine(if (addr.isNotBlank()) "$brandLong · $addr" else brandLong)
                    appendLine()
                    appendLine("Mitglied: ${etFirstName.text.toString().trim()} ${etLastName.text.toString().trim()}")
                    appendLine("Anschrift: ${etStreet.text.toString().trim()} ${etHouseNumber.text.toString().trim()}, ${etZipCode.text.toString().trim()} ${etCity.text.toString().trim()}")
                    appendLine("Tarif: ${selectedMembership ?: "Noch nicht gewählt"}")
                    appendLine("Monatlicher Beitrag: ${String.format(java.util.Locale.GERMANY, "%.2f €", selectedMembershipPrice)}")
                    appendLine()
                    appendLine("Mit Abschluss dieses Vertrages gelten die aktuellen AGB und die Hausordnung des Studios.")
                }
                LegalTextsHelper.showSingleDocumentDialog(this, doc, contractText)
            } else {
                LegalTextsHelper.showSingleDocumentDialog(this, doc)
            }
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
            text = title; textSize = 22f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; setPadding(0, 0, 0, 24.toPx())
        }
        container.addView(titleTv)
        val rv = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@JoinActivity)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 300.toPx())
        }
        rv.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val tv = TextView(parent.context).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    setPadding(16.toPx(), 16.toPx(), 16.toPx(), 16.toPx()); textSize = 18f; setTextColor(Color.WHITE)
                }
                return object : RecyclerView.ViewHolder(tv) {}
            }
            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                (holder.itemView as TextView).text = items[position]
                holder.itemView.setOnClickListener { onSelected(items[position]); dialog.dismiss() }
            }
            override fun getItemCount() = items.size
        }
        container.addView(rv)
        dialog.setContentView(container)
        dialog.show()
    }

    private fun Int.toPx() = (this * resources.displayMetrics.density).toInt()

    private fun finalizeRegistration() {
        // watchdogErstellung: sichtbare Meldung statt endlos laden
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            if (!isFinishing) Toast.makeText(this, "Erstellung dauert zu lange. Cloud antwortet nicht, bitte erneut versuchen.", Toast.LENGTH_LONG).show()
        }, 20000)
        Toast.makeText(this, getString(R.string.join_pdf_generating), Toast.LENGTH_LONG).show()
        btnNext.isEnabled = false
        btnNext.text = getString(R.string.join_please_wait)
        
        lifecycleScope.launch {
            try {
                // Bestehende UID erhalten, wenn ein angemeldeter Nicht-Gast (z.B. Interessent) beitritt.
                // Direkte Client-Zugriffe auf staff-only `metadata`/`uid_registry` vor dem Auth-Bridge-Login vermeiden (verhindert PERMISSION_DENIED).
                val now = System.currentTimeMillis()
                val existingLocalUser = roomDb.userDao().getCurrentUser()
                    ?.takeIf { !it.isGuestAccount && it.uid.isNotBlank() }
                val targetUid = existingLocalUser?.uid ?: "FS-UID $now"
                val chosenUsername = technicalUsername.trim().lowercase().replace(" ", "")
                val chosenProfileName = etDisplayName.text.toString().trim()
                
                val selectedEntity = allMemberships.find { it.name == selectedMembership }
                
                val profile = UserProfile(
                    uid = targetUid,
                    save_username = chosenUsername,
                    view_username = chosenProfileName,
                    profileName = chosenProfileName,
                    firstName = etFirstName.text.toString().trim(),
                    lastName = etLastName.text.toString().trim(),
                    birthDate = "$selDay.${selMonth!! + 1}.$selYear",
                    isMinor = isMinor,
                    guardianFirstName = if (isMinor) etGuardianFirstName.text.toString().trim() else "",
                    guardianLastName = if (isMinor) etGuardianLastName.text.toString().trim() else "",
                    guardianGender = if (isMinor) {
                        when(rgGuardianGender.checkedRadioButtonId) {
                            R.id.rbGuardianMale -> getString(R.string.join_gender_male)
                            R.id.rbGuardianFemale -> getString(R.string.join_gender_female)
                            R.id.rbGuardianDiverse -> getString(R.string.join_gender_diverse)
                            else -> getString(R.string.join_gender_none)
                        }
                    } else getString(R.string.join_gender_none),
                    gender = when (rgGender.checkedRadioButtonId) {
                        R.id.rbMale -> getString(R.string.join_gender_male)
                        R.id.rbFemale -> getString(R.string.join_gender_female)
                        R.id.rbDiverse -> getString(R.string.join_gender_diverse)
                        else -> getString(R.string.join_gender_none)
                    },
                    city = etCity.text.toString().trim(),
                    zipCode = etZipCode.text.toString().trim(),
                    street = etStreet.text.toString().trim(),
                    houseNumber = etHouseNumber.text.toString().trim(),
                    email = etEmail.text.toString().trim(),
                    phoneMobile = etPhoneMobile.text.toString().trim(),
                    phoneLandline = etPhoneLandline.text.toString().trim(),
                    accountHolder = etAccountHolder.text.toString().trim(),
                    iban = etIban.text.toString().trim(),
                    bic = etBic.text.toString().trim(),
                    accountStatus = AccountStatus.MEMBER,
                    accountStatusUpdatedAt = now,
                    accountStatusUpdatedBy = "app_join",
                    isMember = true,
                    isGuest = false,
                    userLabel = "First_Level User",
                    membershipTier = selectedMembership ?: "",
                    membershipPrice = selectedMembershipPrice,
                    starterPackagePrice = selectedEntity?.starterPackagePrice ?: 0.0,
                    discountedMonthsCount = selectedEntity?.discountedMonthsCount ?: 0,
                    discountedPrice = selectedEntity?.discountedPrice ?: 0.0,
                    isDiscountAtStart = selectedEntity?.isDiscountAtStart ?: true,
                    membershipServices = selectedEntity?.services ?: "",
                    contractDurationMonths = selectedEntity?.minDuration,
                    contractAcceptedAt = now,
                    password = SecurityHelper.hashPassword(etPassword.text.toString())
                )

                // Sicherstellen, dass eine echte Firebase-Auth-Sitzung aktiv ist, bevor Storage/Firestore beschrieben werden
                val currentAuth = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                var resolvedProfile = profile
                if (currentAuth == null && existingLocalUser == null) {
                    val regResult = FitnessKindAuthBridge.registerAndSignIn(
                        uid = profile.uid,
                        saveUsername = profile.save_username,
                        viewUsername = profile.view_username,
                        passwordHash = profile.password,
                        firstName = profile.firstName,
                        lastName = profile.lastName,
                        email = profile.email,
                        gender = profile.gender,
                        birthDate = profile.birthDate
                    )
                    if (!regResult.ok) {
                        btnNext.isEnabled = true
                        btnNext.text = getString(R.string.join_btn_finish)
                        Toast.makeText(
                            this@JoinActivity,
                            regResult.errorGerman.ifBlank { "Registrierung fehlgeschlagen." },
                            Toast.LENGTH_LONG
                        ).show()
                        return@launch
                    }
                    if (regResult.uid.isNotBlank() && regResult.uid != profile.uid) {
                        resolvedProfile = profile.copy(uid = regResult.uid)
                    }
                }

                // Generate PDF locally
                val contractFile = ContractGenerator.generateMembershipContract(this@JoinActivity, resolvedProfile)
                if (contractFile != null) {
                    uploadContractAndProceed(resolvedProfile, contractFile, existingLocalUser)
                } else {
                    Toast.makeText(this@JoinActivity, "Vertrag konnte nicht als PDF gespeichert werden, fahre fort...", Toast.LENGTH_SHORT).show()
                    if (selectedImageUri != null) {
                        uploadImageAndFinish(resolvedProfile, existingLocalUser)
                    } else {
                        saveToFirestore(resolvedProfile, existingLocalUser)
                    }
                }
            } catch (e: Exception) {
                btnNext.isEnabled = true
                btnNext.text = getString(R.string.join_btn_finish)
                Toast.makeText(this@JoinActivity, getString(R.string.join_error_uid, e.message), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun uploadContractAndProceed(profile: UserProfile, file: File, existingLocalUser: User?) {
        val ref = storage.reference.child("contracts/${profile.uid}_contract.pdf")
        ref.putFile(Uri.fromFile(file)).addOnCompleteListener {
            if (selectedImageUri != null) {
                uploadImageAndFinish(profile, existingLocalUser)
            } else {
                saveToFirestore(profile, existingLocalUser)
            }
        }
    }

    private fun uploadImageAndFinish(profile: UserProfile, existingLocalUser: User?) {
        val ref = storage.reference.child("profile_pics/${profile.uid}/avatar_${System.currentTimeMillis()}.jpg")
        selectedImageUri?.let { uri ->
            ref.putFile(uri).addOnSuccessListener {
                ref.downloadUrl.addOnSuccessListener { downloadUri ->
                    saveToFirestore(profile.copy(profilePicUrl = downloadUri.toString()), existingLocalUser)
                }.addOnFailureListener { saveToFirestore(profile, existingLocalUser) }
            }.addOnFailureListener { saveToFirestore(profile, existingLocalUser) }
        }
    }

    private fun saveToFirestore(profile: UserProfile, existingLocalUser: User?) {
        val userRef = firestore.collection("users").document(profile.uid)
        // Vertrag + Statusänderung atomar in derselben Firestore-Transaktion schreiben; bestehende UID bleibt erhalten
        firestore.runTransaction { transaction ->
            val existingDoc = transaction.get(userRef)
            if (existingDoc.exists()) {
                val contractAndStatusUpdates = hashMapOf<String, Any?>(
                    "uid" to profile.uid,
                    "save_username" to profile.save_username,
                    "view_username" to profile.view_username,
                    "profileName" to profile.profileName,
                    "firstName" to profile.firstName,
                    "lastName" to profile.lastName,
                    "birthDate" to profile.birthDate,
                    "isMinor" to profile.isMinor,
                    "guardianFirstName" to profile.guardianFirstName,
                    "guardianLastName" to profile.guardianLastName,
                    "guardianGender" to profile.guardianGender,
                    "gender" to profile.gender,
                    "city" to profile.city,
                    "zipCode" to profile.zipCode,
                    "street" to profile.street,
                    "houseNumber" to profile.houseNumber,
                    "email" to profile.email,
                    "phoneMobile" to profile.phoneMobile,
                    "phoneLandline" to profile.phoneLandline,
                    "accountHolder" to profile.accountHolder,
                    "iban" to profile.iban,
                    "bic" to profile.bic,
                    "accountStatus" to AccountStatus.MEMBER,
                    "accountStatusUpdatedAt" to profile.accountStatusUpdatedAt,
                    "accountStatusUpdatedBy" to "app_join",
                    "isMember" to true,
                    "isGuest" to false,
                    "userLabel" to profile.userLabel,
                    "membershipTier" to profile.membershipTier,
                    "membershipPrice" to profile.membershipPrice,
                    "starterPackagePrice" to profile.starterPackagePrice,
                    "discountedMonthsCount" to profile.discountedMonthsCount,
                    "discountedPrice" to profile.discountedPrice,
                    "isDiscountAtStart" to profile.isDiscountAtStart,
                    "membershipServices" to profile.membershipServices,
                    "contractDurationMonths" to profile.contractDurationMonths,
                    "contractAcceptedAt" to profile.contractAcceptedAt,
                    "password" to profile.password
                )
                if (profile.profilePicUrl != "default") {
                    contractAndStatusUpdates["profilePicUrl"] = profile.profilePicUrl
                }
                transaction.set(userRef, contractAndStatusUpdates, SetOptions.merge())
            } else {
                transaction.set(userRef, profile)
            }
        }.addOnSuccessListener {
            saveLocallyAndFinish(profile, existingLocalUser)
        }.addOnFailureListener {
            btnNext.isEnabled = true
            btnNext.text = getString(R.string.join_btn_finish)
            Toast.makeText(this, getString(R.string.join_error_save, it.message), Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveLocallyAndFinish(profile: UserProfile, existingLocalUser: User?) {
        val localDb = AppDatabase.getDatabase(this)
        lifecycleScope.launch {
            val guestIdentifier = GuestManager.getOrCreateIdentifier(this@JoinActivity)
            val user = User(
                id = existingLocalUser?.id ?: 0,
                uid = profile.uid,
                save_username = profile.save_username,
                view_username = profile.view_username,
                profileImageUri = if (profile.profilePicUrl == "default") existingLocalUser?.profileImageUri else profile.profilePicUrl,
                isCurrent = true,
                isStayLoggedIn = true,
                accountStatus = AccountStatus.MEMBER,
                isMember = true,
                isGuest = false,
                isAdmin = existingLocalUser?.isAdmin ?: profile.isAdmin,
                gender = profile.gender,
                userLabel = "First_Level User",
                account_since_date = existingLocalUser?.account_since_date?.takeIf { it > 0L } ?: profile.account_since_date
            )
            localDb.userDao().resetCurrentUsers()
            localDb.userDao().insertUser(user)
            val newUserIdentifier = profile.uid
            
            // Migration entfernt für strikte Trennung zwischen Gast und Profil
            /*
            if (guestIdentifier.startsWith("guest_")) {
                localDb.contestDao().migrateGuestVouchers(guestIdentifier, newUserIdentifier)
            }
            */

            try {
                PrefsHelper.getEncryptedPrefs(this@JoinActivity).edit().apply {
                    putBoolean("stay_logged_in", true)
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
            } catch (e: Exception) {
                android.util.Log.e("JoinActivity", "Prefs error", e)
            }

            FcmHelper.updateToken(profile.uid)
            Toast.makeText(this@JoinActivity, getString(R.string.join_welcome_msg), Toast.LENGTH_LONG).show()
            startActivity(Intent(this@JoinActivity, ProfileActivity::class.java))
            finishAffinity()
        }
    }
}
