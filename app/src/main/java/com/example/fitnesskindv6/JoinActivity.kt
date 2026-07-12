package com.example.fitnesskindv6

import android.app.Activity
import android.content.Intent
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
import com.google.firebase.Firebase
import com.google.firebase.storage.storage
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.*
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MarkerOptions
import android.location.Geocoder
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import com.google.android.gms.location.LocationServices
import java.io.File

class JoinActivity : AppCompatActivity(), OnMapReadyCallback {

    private var googleMap: GoogleMap? = null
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
    private var selectedGender: String = "keine Angabe"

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

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data
            if (uri != null) {
                selectedImageUri = uri
                ivProfilePreview.setImageURI(uri)
                isImageSelected = true
                validateStep()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_join)

        initViews()
        setupListeners()
        updateStepVisibility()
        loadDynamicMemberships()
        initMap()
    }

    private fun initMap() {
        val mapFragment = supportFragmentManager.findFragmentByTag("MAP_TAG") as? SupportMapFragment
            ?: SupportMapFragment.newInstance().also {
                supportFragmentManager.beginTransaction().add(R.id.mapContainer, it, "MAP_TAG").commit()
            }
        mapFragment.getMapAsync(this)
    }

    override fun onMapReady(map: GoogleMap) {
        googleMap = map
        googleMap?.uiSettings?.isScrollGesturesEnabled = false
        googleMap?.uiSettings?.isZoomGesturesEnabled = false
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
                        updateMapMarker(LatLng(location.latitude, location.longitude))
                    }
                } catch (e: Exception) {}
            }
        }
    }

    private fun updateMapMarker(latLng: LatLng) {
        googleMap?.clear()
        googleMap?.addMarker(MarkerOptions().position(latLng).title("Dein Standort"))
        googleMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(latLng, 15f))
        mapContainer.visibility = View.VISIBLE
    }

    private fun loadDynamicMemberships() {
        // Erst lokale Daten als schnellen Fallback zeigen
        lifecycleScope.launch {
            roomDb.membershipDao().getAllMemberships().collectLatest { list ->
                if (allMemberships.isEmpty()) {
                    allMemberships = list
                    renderMembershipBanners(list)
                }
            }
        }

        // Dann ZWINGEND die aktuellen Daten aus der Cloud (Firestore) holen
        firestore.collection("memberships")
            .whereEqualTo("isActive", true)
            .get()
            .addOnSuccessListener { result ->
                val cloudList = mutableListOf<MembershipEntity>()
                for (doc in result) {
                    try {
                        val name = doc.getString("membershipTier") ?: ""
                        val price = doc.getDouble("membershipPrice") ?: 0.0
                        val duration = doc.getLong("contractDurationMonths")?.toInt() ?: 0
                        val starter = doc.getDouble("starterPackagePrice") ?: 0.0
                        val discMonths = doc.getLong("discountedMonthsCount")?.toInt() ?: 0
                        val discPrice = doc.getDouble("discountedPrice") ?: 0.0
                        val isStart = doc.getBoolean("isDiscountAtStart") ?: true
                        val promo = doc.getString("promotionName")
                        val cloudServices = doc.getString("Service") ?: doc.getString("services") ?: "• Inklusive Training\n• Cloud-Synchronisiert"
                        
                        cloudList.add(MembershipEntity(
                            name = name,
                            price = price,
                            minDuration = duration,
                            starterPackagePrice = starter,
                            discountedMonthsCount = discMonths,
                            discountedPrice = discPrice,
                            isDiscountAtStart = isStart,
                            promotionName = promo,
                            services = cloudServices,
                            validFrom = "01.01.2024"
                        ))
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                if (cloudList.isNotEmpty()) {
                    allMemberships = cloudList
                    renderMembershipBanners(cloudList)
                }
            }
    }

    private fun renderMembershipBanners(list: List<MembershipEntity>) {
        membershipContainer.removeAllViews()
        list.forEach { membership ->
            val card = layoutInflater.inflate(R.layout.item_membership_join_banner, membershipContainer, false)
            val tvName = card.findViewById<TextView>(R.id.tvBannerName)
            val tvDuration = card.findViewById<TextView>(R.id.tvBannerDuration)
            val tvPromotion = card.findViewById<TextView>(R.id.tvBannerPromotion)
            
            val root = card.findViewById<RelativeLayout>(R.id.bannerRoot)
            
            tvName.text = membership.name
            tvDuration.text = "Laufzeit: ${membership.minDuration} Monate • ${String.format(Locale.GERMANY, "%.2f€", membership.price)}/Mt."
            
            // Show Services summary if available
            val tvServicesPreview = TextView(this).apply {
                text = membership.services.split("\n").take(2).joinToString("\n")
                setTextColor(Color.LTGRAY)
                textSize = 10f
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                layoutParams = RelativeLayout.LayoutParams(
                    RelativeLayout.LayoutParams.WRAP_CONTENT,
                    RelativeLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    addRule(RelativeLayout.BELOW, R.id.tvBannerName)
                    topMargin = 4.toPx()
                }
            }
            root.addView(tvServicesPreview)
            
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

        // Step 2: Name
        val nameFilter = android.text.InputFilter { source, _, _, _, _, _ ->
            source.filter { it.isLetter() || it.isWhitespace() }
        }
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
                R.id.rbMale -> "Männlich"
                R.id.rbFemale -> "Weiblich"
                R.id.rbDiverse -> "Divers"
                else -> "keine Angabe"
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
                        tvIbanStatus.text = "Erste 2 Zeichen müssen Buchstaben sein"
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
        findViewById<Button>(R.id.btnSelectImage).setOnClickListener { pickImageLauncher.launch(Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)) }
        findViewById<Button>(R.id.btnDefaultImage).setOnClickListener {
            selectedImageUri = null
            ivProfilePreview.setImageResource(R.drawable.ic_person)
            isImageSelected = true
            validateStep()
        }

        // Step 9: Sicherheit
        val usernameWatcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { validateIdentity() }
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
        content.append("Service:\n")
        content.append(membership.services).append("\n\n")
        
        if (membership.starterPackagePrice > 0) {
            content.append("Einmaliges Starterpaket: ").append(String.format(Locale.GERMANY, "%.2f€", membership.starterPackagePrice)).append("\n")
        }
        
        if (membership.discountedMonthsCount > 0 && membership.discountedPrice > 0) {
            val timing = if (membership.isDiscountAtStart) "die ersten" else "ab dem"
            content.append("Aktion: Nur ").append(String.format(Locale.GERMANY, "%.2f€", membership.discountedPrice))
                .append(" für $timing ${membership.discountedMonthsCount} Monate!\n")
            content.append("Danach regulär: ").append(String.format(Locale.GERMANY, "%.2f€", membership.price)).append(" / Monat")
        } else {
            content.append("Preis: ").append(String.format(Locale.GERMANY, "%.2f€", membership.price)).append(" / Monat")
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
        firestore.collection("users").document(name).get().addOnSuccessListener { doc ->
            onResult(!doc.exists())
        }.addOnFailureListener { onResult(true) }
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

    private fun validateIdentity() {
        val user = etUsername.text.toString()
        val userFormatValid = validateUsername(user)
        tvUsernameStatus.setTextColor(if (userFormatValid) Color.GREEN else Color.RED)
        
        if (userFormatValid) {
            isUsernameAvailable(user) { available ->
                runOnUiThread {
                    if (!available) {
                        tvUsernameStatus.text = "Username vergeben"
                        tvUsernameStatus.setTextColor(Color.RED)
                    } else {
                        tvUsernameStatus.text = "Username verfügbar!"
                        tvUsernameStatus.setTextColor(Color.GREEN)
                    }
                    validateStep()
                }
            }
        } else {
            tvUsernameStatus.text = "3-12 Zeichen, Min. 2: Klein, Groß, Zahlen"
            validateStep()
        }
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
            tvAddressStatus.text = "PLZ unvollständig"
            tvAddressStatus.setTextColor(Color.YELLOW)
            return
        }

        if (zip.length == 5 && city.isNotEmpty() && street.isNotEmpty() && nr.isNotEmpty()) {
            tvAddressStatus.text = "Adresse wird geprüft..."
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
                                tvAddressStatus.text = "Stadt '$city' nicht gefunden"
                                tvAddressStatus.setTextColor(Color.RED)
                            } else if (!zipMatch && foundZip.isNotEmpty()) {
                                tvAddressStatus.text = "Postleitzahl gehört nicht zu Stadt"
                                tvAddressStatus.setTextColor(Color.RED)
                            } else if (!streetMatch && foundStreet.isNotEmpty()) {
                                tvAddressStatus.text = "Straße in Stadt, nicht gefunden"
                                tvAddressStatus.setTextColor(Color.RED)
                            } else if (!nrMatch && foundNr.isNotEmpty()) {
                                tvAddressStatus.text = "Hausnummer in Straße, nicht gefunden"
                                tvAddressStatus.setTextColor(Color.YELLOW)
                            } else {
                                tvAddressStatus.text = "✓ Adresse verifiziert"
                                tvAddressStatus.setTextColor(Color.GREEN)
                                updateMapMarker(LatLng(addr.latitude, addr.longitude))
                            }
                        } else {
                            tvAddressStatus.text = "Adresse konnte nicht gefunden werden"
                            tvAddressStatus.setTextColor(Color.RED)
                        }
                        validateStep()
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        tvAddressStatus.text = "Netzwerkfehler bei Prüfung"
                        tvAddressStatus.setTextColor(Color.GRAY)
                        validateStep()
                    }
                }
            }
        } else {
            tvAddressStatus.text = "Bitte vervollständige die Adresse"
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
            2 -> etFirstName.text.isNotEmpty() && etLastName.text.isNotEmpty()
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
                // UI shows clean name (e.g. Max Müller)
                val firstName = etFirstName.text.toString().trim()
                val lastName = etLastName.text.toString().trim()
                etUsername.setText("$firstName $lastName") // Display name with space, no number
                etDisplayName.setText("")
                
                // Technical username for Firestore (no spaces, unique suffix hidden)
                // We generate a base for technical ID: e.g. MaxMueller
                val technicalBase = "$firstName$lastName".filter { it.isLetter() }
                
                // Resolve technical unique username asynchronously
                btnNext.isEnabled = false
                tvUsernameStatus.text = "Username wird generiert..."
                tvUsernameStatus.setTextColor(Color.GRAY)
                
                findAvailableUsername(technicalBase, 1) { uniqueName ->
                    runOnUiThread {
                        technicalUsername = uniqueName
                        // We do NOT show the technicalUsername in etUsername anymore
                        tvUsernameStatus.text = "✓ Name verfügbar"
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
        tvStepTitle.text = "Schritt $currentStep / $totalSteps"
        btnNext.text = if (currentStep == totalSteps) "Mitglied werden" else "Weiter"
        btnStepBack.visibility = if (currentStep == 1) View.INVISIBLE else View.VISIBLE
        validateStep()
    }

    private fun updateSummary() {
        if (selectedImageUri != null) ivSummaryPic.setImageURI(selectedImageUri) else ivSummaryPic.setImageResource(R.drawable.ic_person)
        
        layoutSummarySections.removeAllViews()
        val selectedEntity = allMemberships.find { it.name == selectedMembership }

        // Section: Membership (Step 1)
        addSummarySection("Mitgliedschaft", "${selectedMembership ?: "Keine"}\n${selectedEntity?.minDuration} Monate • ${String.format(Locale.GERMANY, "%.2f€", selectedEntity?.price ?: 0.0)}/Mt.", 1)

        // Section: Personal Data (Steps 2, 3, 4)
        val personal = "${etFirstName.text} ${etLastName.text}\nGeboren: $selDay.${selMonth!! + 1}.$selYear\nGeschlecht: $selectedGender"
        addSummarySection("Persönliche Daten", personal, 2)

        // Section: Address (Step 5)
        val address = "${etStreet.text} ${etHouseNumber.text}\n${etZipCode.text} ${etCity.text}"
        addSummarySection("Anschrift", address, 5)

        // Section: Contact (Step 6)
        val contact = "E-Mail: ${etEmail.text}\nMobil: ${etPhoneMobile.text}"
        addSummarySection("Kontakt", contact, 6)

        // Section: Payment (Step 7)
        val bank = "Inhaber: ${etAccountHolder.text}\nIBAN: ${etIban.text}"
        addSummarySection("Bankverbindung", bank, 7)

        // Section: Security (Step 9)
        addSummarySection("Account", "Nutzername: ${etUsername.text}", 9)
        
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
            tvAgePreview.text = "Du bist: $age Jahre alt"
            
            isMinor = age < 18
            layoutGuardianInfo.visibility = if (isMinor) View.VISIBLE else View.GONE
            layoutGuardianGender.visibility = if (isMinor) View.VISIBLE else View.GONE
        }
    }

    private fun showDocumentsSheet() {
        val docs = listOf("AGB", "Datenschutz", "Mitgliedschaftsvertrag", "Hausordnung")
        showSelectionSheet("Vertrags Dokumente", docs) { doc ->
            Toast.makeText(this, "Öffne $doc (PDF)...", Toast.LENGTH_SHORT).show()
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
        Toast.makeText(this, "Digitaler Mitgliedsvertrag wird generiert und gespeichert...", Toast.LENGTH_LONG).show()
        btnNext.isEnabled = false
        btnNext.text = "Bitte warten..."
        
        val chosenUsername = technicalUsername.trim()
        val chosenProfileName = etDisplayName.text.toString().trim()
        
        val selectedEntity = allMemberships.find { it.name == selectedMembership }
        
        val profile = UserProfile(
            username = chosenUsername, 
            profileName = chosenProfileName,
            firstName = etFirstName.text.toString().trim(),
            lastName = etLastName.text.toString().trim(),
            birthDate = "$selDay.${selMonth!! + 1}.$selYear",
            isMinor = isMinor,
            guardianFirstName = if (isMinor) etGuardianFirstName.text.toString().trim() else "",
            guardianLastName = if (isMinor) etGuardianLastName.text.toString().trim() else "",
            guardianGender = if (isMinor) {
                when(rgGuardianGender.checkedRadioButtonId) {
                    R.id.rbGuardianMale -> "Männlich"
                    R.id.rbGuardianFemale -> "Weiblich"
                    R.id.rbGuardianDiverse -> "Divers"
                    else -> "keine Angabe"
                }
            } else "keine Angabe",
            gender = when (rgGender.checkedRadioButtonId) {
                R.id.rbMale -> "Männlich"
                R.id.rbFemale -> "Weiblich"
                R.id.rbDiverse -> "Divers"
                else -> "keine Angabe"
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
            isMember = true,
            membershipTier = selectedMembership ?: "",
            membershipPrice = selectedMembershipPrice,
            starterPackagePrice = selectedEntity?.starterPackagePrice ?: 0.0,
            discountedMonthsCount = selectedEntity?.discountedMonthsCount ?: 0,
            discountedPrice = selectedEntity?.discountedPrice ?: 0.0,
            isDiscountAtStart = selectedEntity?.isDiscountAtStart ?: true,
            membershipServices = selectedEntity?.services ?: "",
            contractDurationMonths = selectedEntity?.minDuration,
            contractAcceptedAt = System.currentTimeMillis()
        )

        // Generate PDF locally
        val contractFile = ContractGenerator.generateMembershipContract(this, profile)
        if (contractFile != null) {
            uploadContractAndProceed(profile, contractFile)
        } else {
            // Proceed anyway if PDF fails, but notify
            Toast.makeText(this, "Vertrag konnte nicht als PDF gespeichert werden, fahre fort...", Toast.LENGTH_SHORT).show()
            if (selectedImageUri != null) {
                uploadImageAndFinish(profile)
            } else {
                saveToFirestore(profile)
            }
        }
    }

    private fun uploadContractAndProceed(profile: UserProfile, file: File) {
        val ref = storage.reference.child("contracts/${profile.username}_contract.pdf")
        ref.putFile(Uri.fromFile(file)).addOnCompleteListener {
            // Regardless of success, continue with image upload or Firestore
            if (selectedImageUri != null) {
                uploadImageAndFinish(profile)
            } else {
                saveToFirestore(profile)
            }
        }
    }

    private fun uploadImageAndFinish(profile: UserProfile) {
        val ref = storage.reference.child("users/${profile.username}/profile_pic.jpg")
        selectedImageUri?.let { uri ->
            ref.putFile(uri).addOnSuccessListener {
                ref.downloadUrl.addOnSuccessListener { downloadUri ->
                    saveToFirestore(profile.copy(profilePicUrl = downloadUri.toString()))
                }.addOnFailureListener { saveToFirestore(profile) }
            }.addOnFailureListener { saveToFirestore(profile) }
        }
    }

    private fun saveToFirestore(profile: UserProfile) {
        firestore.collection("users").document(profile.username).set(profile).addOnSuccessListener {
            saveLocallyAndFinish(profile)
        }.addOnFailureListener {
            btnNext.isEnabled = true
            btnNext.text = "Mitglied werden"
            Toast.makeText(this, "Fehler beim Speichern: ${it.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveLocallyAndFinish(profile: UserProfile) {
        val localDb = AppDatabase.getDatabase(this)
        lifecycleScope.launch {
            val user = User(
                username = profile.username,
                displayName = profile.profileName,
                profileImageUri = if (profile.profilePicUrl == "default") null else profile.profilePicUrl,
                isCurrent = true,
                isStayLoggedIn = true,
                isMember = true,
                gender = profile.gender,
                userLabel = "Mitglied"
            )
            localDb.userDao().resetCurrentUsers()
            localDb.userDao().insertUser(user)

            try {
                PrefsHelper.getEncryptedPrefs(this@JoinActivity).edit().apply {
                    putString("password_${profile.username}", etPassword.text.toString())
                    apply()
                }
            } catch (e: Exception) {}

            Toast.makeText(this@JoinActivity, "Willkommen als Mitglied!", Toast.LENGTH_LONG).show()
            startActivity(Intent(this@JoinActivity, ProfileActivity::class.java))
            finishAffinity()
        }
    }
}
