package com.example.fitnesskindv6

import android.content.Intent
import android.location.Geocoder
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.widget.SwitchCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.location.LocationServices
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.*

class SettingsBottomSheet : BottomSheetDialogFragment() {

    private lateinit var locationPermissionLauncher: ActivityResultLauncher<Array<String>>
    private var currentGpsSwitch: SwitchCompat? = null
    private var currentTvLocation: TextView? = null
    private var currentBtnRefresh: ImageButton? = null

    private fun startLiveLocation() {
        if (!hasFineLoc()) return
        currentTvLocation?.visibility = View.VISIBLE
        currentBtnRefresh?.visibility = View.VISIBLE
        val request = com.google.android.gms.location.LocationRequest.Builder(com.google.android.gms.location.Priority.PRIORITY_HIGH_ACCURACY, 5000).build()
        try {
            locationCallback?.let {
                fusedLocationClient.requestLocationUpdates(request, it, android.os.Looper.getMainLooper())
            }
        } catch (e: SecurityException) { android.util.Log.e("Settings", "Loc update failed", e) }
    }

    private fun hasFineLoc() = androidx.core.content.ContextCompat.checkSelfPermission(requireContext(), android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        locationPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
            val fineGranted = results[android.Manifest.permission.ACCESS_FINE_LOCATION] ?: false
            val backgroundGranted = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                results[android.Manifest.permission.ACCESS_BACKGROUND_LOCATION] ?: false
            } else {
                true
            }
            
            val sharedPrefs = requireContext().getSharedPreferences("gps_prefs", android.content.Context.MODE_PRIVATE)
            
            if (fineGranted) {
                currentGpsSwitch?.isChecked = true
                sharedPrefs.edit().putBoolean("gps_checkin_enabled", true).apply()
                startGpsService()
                startLiveLocation()
                
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q && !backgroundGranted) {
                    // Specific toast for Android 11+ to explain background location
                    Toast.makeText(context, "Für autom. Check-Out bitte 'Immer erlauben' in den System-Einstellungen wählen", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(context, "GPS Check-In aktiviert", Toast.LENGTH_SHORT).show()
                }
            } else {
                currentGpsSwitch?.isChecked = false
                sharedPrefs.edit().putBoolean("gps_checkin_enabled", false).apply()
                Toast.makeText(context, "Standort-Berechtigung abgelehnt", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val dialog = dialog as? BottomSheetDialog
        val bottomSheet = dialog?.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)
        if (bottomSheet != null) {
            val behavior = BottomSheetBehavior.from(bottomSheet)
            val displayMetrics = resources.displayMetrics
            val screenHeight = displayMetrics.heightPixels
            behavior.peekHeight = (screenHeight * 0.5).toInt()
            behavior.state = BottomSheetBehavior.STATE_HALF_EXPANDED
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.bottom_sheet_main_menu, container, false)

        val btnClose = view.findViewById<ImageButton>(R.id.btn_close_main_menu)
        val menuAppearance = view.findViewById<LinearLayout>(R.id.menu_appearance)
        val menuCommunication = view.findViewById<LinearLayout>(R.id.menu_communication)
        val menuSystemData = view.findViewById<LinearLayout>(R.id.menu_system_data)
        val menuInfoSupport = view.findViewById<LinearLayout>(R.id.menu_info_support)
        val menuContract = view.findViewById<LinearLayout>(R.id.menu_contract)
        
        // Neue Referral Elemente
        val menuReferral = view.findViewById<LinearLayout>(R.id.menu_referral)
        val dividerReferral = view.findViewById<View>(R.id.divider_referral)
        val menuContest = view.findViewById<View>(R.id.menu_contest)
        val menuVoucher = view.findViewById<View>(R.id.menu_voucher)

        // Check ob wir im Login-Screen sind (kein User eingeloggt)
        lifecycleScope.launch {
            val db = AppDatabase.getDatabase(requireContext())
            val currentUser = db.userDao().getCurrentUser()
            val isGuest = currentUser == null
            val isMember = currentUser?.isMember == true

            activity?.runOnUiThread {
                // Zeige Referral (Ich wurde geworben) IMMER
                menuReferral?.visibility = View.VISIBLE
                dividerReferral?.visibility = View.VISIBLE

                if (isGuest) {
                    // Verstecke was Gäste nicht sehen sollen
                    menuCommunication?.visibility = View.GONE
                    menuSystemData?.visibility = View.GONE
                } else {
                    // Standard-Verhalten für eingeloggte User
                    menuCommunication?.visibility = View.VISIBLE
                    menuSystemData?.visibility = View.VISIBLE
                    
                    if (isMember) {
                        menuContract?.visibility = View.VISIBLE
                    }
                }
            }
        }

        menuAppearance?.setOnClickListener { showAppearanceDialog() }
        menuCommunication?.setOnClickListener { showCommunicationDialog() }
        menuSystemData?.setOnClickListener { showSystemDataDialog() }
        menuInfoSupport?.setOnClickListener { showInfoSupportDialog() }
        
        menuContract?.setOnClickListener {
            viewContractPdf()
        }
        
        menuContest?.setOnClickListener {
            startActivity(Intent(requireContext(), ContestActivity::class.java))
            dismiss()
        }
        
        menuVoucher?.setOnClickListener {
            startActivity(Intent(requireContext(), VoucherActivity::class.java))
            dismiss()
        }

        btnClose?.setOnClickListener { dismiss() }

        return view
    }

    private fun showAppearanceDialog() {
        val dialog = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_sheet_appearance, null)

        val rgTheme = view.findViewById<RadioGroup>(R.id.rg_theme)
        val btnSave = view.findViewById<Button>(R.id.btn_save_theme)
        // FEHLERBEHEBUNG: Muss ein ImageButton sein, da wir das X-Icon benutzen
        val btnClose = view.findViewById<ImageButton>(R.id.btn_close_appearance)

        val sharedPrefs = requireContext().getSharedPreferences("theme_prefs", android.content.Context.MODE_PRIVATE)
        val currentTheme = sharedPrefs.getString("selected_theme", ThemeHelper.MODE_SYSTEM)

        when (currentTheme) {
            ThemeHelper.MODE_LIGHT -> rgTheme.check(R.id.rb_light)
            ThemeHelper.MODE_DARK -> rgTheme.check(R.id.rb_dark)
            ThemeHelper.MODE_SYSTEM -> rgTheme.check(R.id.rb_system)
        }

        btnSave.setOnClickListener {
            val selectedTheme = when (rgTheme.checkedRadioButtonId) {
                R.id.rb_light -> ThemeHelper.MODE_LIGHT
                R.id.rb_dark -> ThemeHelper.MODE_DARK
                else -> ThemeHelper.MODE_SYSTEM
            }
            ThemeHelper.applyTheme(requireContext(), selectedTheme)
            
            Toast.makeText(context, "Design wird angewendet...", Toast.LENGTH_SHORT).show()
            
            dialog.dismiss()
            dismiss()
            
            // Wichtig: Activity neu starten, um Theme sofort anzuwenden
            requireActivity().recreate()
        }

        btnClose.setOnClickListener { dialog.dismiss() }

        dialog.setContentView(view)
        dialog.show()
    }

    private fun showCommunicationDialog() {
        val dialog = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_sheet_communication, null)

        val sharedPrefs = requireContext().getSharedPreferences("notification_prefs", android.content.Context.MODE_PRIVATE)

        // Profil Switches
        val sFriendRequests = view.findViewById<SwitchCompat>(R.id.switch_friend_requests)
        val sMessages = view.findViewById<SwitchCompat>(R.id.switch_messages)

        // Training Switches
        val sTrainingReminder = view.findViewById<SwitchCompat>(R.id.switch_training_reminder)
        val sTrainingInvites = view.findViewById<SwitchCompat>(R.id.switch_training_invites)

        // Crownbot Switches
        val sLimitReached = view.findViewById<SwitchCompat>(R.id.switch_limit_reached)
        val sPushNotifications = view.findViewById<SwitchCompat>(R.id.switch_push_notifications)

        val btnClose = view.findViewById<ImageButton>(R.id.btn_close_communication)

        // Initialen Status laden
        val isPushGranted = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            androidx.core.content.ContextCompat.checkSelfPermission(
                requireContext(),
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else {
            true // Vor Android 13 immer true für App-Interne Logik
        }

        sFriendRequests?.isChecked = sharedPrefs.getBoolean("notify_friend_requests", true)
        sMessages?.isChecked = sharedPrefs.getBoolean("notify_messages", true)
        sTrainingReminder?.isChecked = sharedPrefs.getBoolean("notify_training_reminder", true)
        sTrainingInvites?.isChecked = sharedPrefs.getBoolean("notify_training_invites", true)
        sLimitReached?.isChecked = sharedPrefs.getBoolean("notify_limit_reached", true)
        sPushNotifications?.isChecked = isPushGranted && sharedPrefs.getBoolean("push_notifications_enabled", true)

        // Listener setzen
        val listener = CompoundButton.OnCheckedChangeListener { buttonView, isChecked ->
            val key = when(buttonView.id) {
                R.id.switch_friend_requests -> "notify_friend_requests"
                R.id.switch_messages -> "notify_messages"
                R.id.switch_training_reminder -> "notify_training_reminder"
                R.id.switch_training_invites -> "notify_training_invites"
                R.id.switch_limit_reached -> "notify_limit_reached"
                R.id.switch_push_notifications -> {
                    if (isChecked) {
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                            if (androidx.core.content.ContextCompat.checkSelfPermission(
                                    requireContext(),
                                    android.Manifest.permission.POST_NOTIFICATIONS
                                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                            ) {
                                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1002)
                            }
                        }
                    } else {
                        // Berechtigung dem System gegenüber "entziehen" (API 33+)
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                            try {
                                requireContext().revokeSelfPermissionsOnKill(listOf(android.Manifest.permission.POST_NOTIFICATIONS))
                                Toast.makeText(context, "Mitteilungen werden nach Neustart deaktiviert", Toast.LENGTH_SHORT).show()
                            } catch (e: Exception) {
                                Log.e("Settings", "Revoke failed", e)
                            }
                        }
                    }
                    "push_notifications_enabled"
                }
                else -> ""
            }
            if (key.isNotEmpty()) {
                sharedPrefs.edit().putBoolean(key, isChecked).apply()
            }
        }

        sFriendRequests?.setOnCheckedChangeListener(listener)
        sMessages?.setOnCheckedChangeListener(listener)
        sTrainingReminder?.setOnCheckedChangeListener(listener)
        sTrainingInvites?.setOnCheckedChangeListener(listener)
        sLimitReached?.setOnCheckedChangeListener(listener)
        sPushNotifications?.setOnCheckedChangeListener(listener)

        btnClose?.setOnClickListener { dialog.dismiss() }

        dialog.setContentView(view)
        dialog.show()
    }

    private var locationCallback: com.google.android.gms.location.LocationCallback? = null
    private lateinit var fusedLocationClient: com.google.android.gms.location.FusedLocationProviderClient

    private fun showSystemDataDialog() {
        val dialog = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_sheet_system_data, null)

        val sharedPrefs = requireContext().getSharedPreferences("gps_prefs", android.content.Context.MODE_PRIVATE)
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())

        val sGps = view.findViewById<SwitchCompat>(R.id.swLocationToggle)
        val btnClose = view.findViewById<ImageButton>(R.id.btn_close_system)
        val tvConnection = view.findViewById<TextView>(R.id.tvConnectionStatus)
        val ivConnection = view.findViewById<ImageView>(R.id.ivConnectionIcon)
        val tvLocation = view.findViewById<TextView>(R.id.tvCurrentAddress)
        val btnRefreshLoc = view.findViewById<ImageButton>(R.id.btnRefreshLocation)
        val layoutLocation = view.findViewById<View>(R.id.layoutCurrentAddress)
        val btnQuickCheckIn = view.findViewById<Button>(R.id.btnQuickCheckIn)

        // Internet Status
        updateInternetStatus(tvConnection, ivConnection)
        val connectivityManager = requireContext().getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { activity?.runOnUiThread { updateInternetStatus(tvConnection, ivConnection) } }
            override fun onLost(network: Network) { activity?.runOnUiThread { updateInternetStatus(tvConnection, ivConnection) } }
        }
        connectivityManager.registerDefaultNetworkCallback(networkCallback)

        // Standort-Logik
        fun hasFineLocLocal() = androidx.core.content.ContextCompat.checkSelfPermission(requireContext(), android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        
        currentGpsSwitch = sGps
        currentTvLocation = tvLocation
        currentBtnRefresh = btnRefreshLoc

        sGps?.isChecked = hasFineLocLocal() && sharedPrefs.getBoolean("gps_checkin_enabled", false)

        // Live Standort-Updates
        locationCallback = object : com.google.android.gms.location.LocationCallback() {
            override fun onLocationResult(result: com.google.android.gms.location.LocationResult) {
                result.lastLocation?.let { location ->
                    updateAddressFromLocation(location, tvLocation)
                    
                    // Studio-Erkennung für die UI
                    lifecycleScope.launch(Dispatchers.IO) {
                        val db = AppDatabase.getDatabase(requireContext())
                        val studios = db.studioDao().getAllStudios()
                        val activeCheckIn = db.checkInDao().getActiveCheckIn()
                        
                        val nearbyStudio = studios.find { studio ->
                            val studioLoc = android.location.Location("").apply {
                                latitude = studio.latitude
                                longitude = studio.longitude
                            }
                            location.distanceTo(studioLoc) < 200 // 200m Radius
                        }
                        
                        activity?.runOnUiThread {
                            if (activeCheckIn != null) {
                                tvLocation?.text = getString(R.string.system_studio_detected, activeCheckIn.studioName)
                                tvLocation?.setTextColor(android.graphics.Color.parseColor("#4CAF50"))
                                btnQuickCheckIn?.visibility = View.GONE
                            } else if (nearbyStudio != null) {
                                tvLocation?.text = getString(R.string.system_studio_detected, nearbyStudio.name)
                                tvLocation?.setTextColor(android.graphics.Color.parseColor("#4CAF50"))
                                btnQuickCheckIn?.visibility = View.VISIBLE
                                btnQuickCheckIn?.setOnClickListener {
                                    val checkInIntent = Intent(requireContext(), CheckInReceiver::class.java).apply {
                                        action = "com.example.fitnesskindv6.ACTION_CHECK_IN"
                                        putExtra("STUDIO_NAME", nearbyStudio.name)
                                    }
                                    requireContext().sendBroadcast(checkInIntent)
                                    btnQuickCheckIn.visibility = View.GONE
                                    Toast.makeText(context, "Check-In gestartet", Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                tvLocation?.setTextColor(android.graphics.Color.GRAY)
                                btnQuickCheckIn?.visibility = View.GONE
                            }
                        }
                    }
                }
            }
        }

        fun startLiveLocation() {
            if (!hasFineLocLocal()) {
                tvLocation?.text = getString(R.string.system_location_disabled)
                return
            }
            layoutLocation?.visibility = View.VISIBLE
            val request = com.google.android.gms.location.LocationRequest.Builder(com.google.android.gms.location.Priority.PRIORITY_HIGH_ACCURACY, 5000).build()
            try {
                fusedLocationClient.requestLocationUpdates(request, locationCallback!!, android.os.Looper.getMainLooper())
            } catch (e: SecurityException) { Log.e("Settings", "Loc update failed", e) }
        }

        if (sGps?.isChecked == true) {
            startLiveLocation()
        } else {
            layoutLocation?.visibility = View.GONE
        }

        btnRefreshLoc?.setOnClickListener {
            val rotate = android.view.animation.RotateAnimation(0f, 360f, android.view.animation.Animation.RELATIVE_TO_SELF, 0.5f, android.view.animation.Animation.RELATIVE_TO_SELF, 0.5f)
            rotate.duration = 800
            btnRefreshLoc.startAnimation(rotate)
            if (hasFineLoc()) {
                fusedLocationClient.lastLocation.addOnSuccessListener { it?.let { updateAddressFromLocation(it, tvLocation) } }
            }
        }

        sGps?.setOnClickListener {
            val isChecked = (it as SwitchCompat).isChecked
            if (isChecked) {
                // System-Anfrage forcieren (ActivityResultLauncher)
                it.isChecked = false 
                val permissions = mutableListOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    permissions.add(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                }
                locationPermissionLauncher.launch(permissions.toTypedArray())
            } else {
                sharedPrefs.edit().putBoolean("gps_checkin_enabled", false).apply()
                requireContext().stopService(Intent(requireContext(), GpsWelcomeService::class.java))
                locationCallback?.let { fusedLocationClient.removeLocationUpdates(it) }
                layoutLocation?.visibility = View.GONE
            }
        }

        dialog.setOnDismissListener {
            connectivityManager.unregisterNetworkCallback(networkCallback)
            locationCallback?.let { fusedLocationClient.removeLocationUpdates(it) }
        }

        btnClose?.setOnClickListener { dialog.dismiss() }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun updateAddressFromLocation(location: android.location.Location, tv: TextView?) {
        val geocoder = Geocoder(requireContext(), Locale.getDefault())
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            geocoder.getFromLocation(location.latitude, location.longitude, 1) { addresses ->
                activity?.runOnUiThread {
                    if (addresses.isNotEmpty()) {
                        val addr = addresses[0]
                        val city = addr.locality ?: addr.subAdminArea ?: "Unbekannt"
                        val street = addr.thoroughfare ?: ""
                        tv?.text = if (street.isNotEmpty()) "$street, $city" else city
                    }
                }
            }
        } else {
            try {
                val addresses = geocoder.getFromLocation(location.latitude, location.longitude, 1)
                if (!addresses.isNullOrEmpty()) {
                    val addr = addresses[0]
                    val city = addr.locality ?: addr.subAdminArea ?: "Unbekannt"
                    val street = addr.thoroughfare ?: ""
                    tv?.text = if (street.isNotEmpty()) "$street, $city" else city
                }
            } catch (e: Exception) { tv?.text = "Fehler bei Ortssuche" }
        }
    }

    private fun updateInternetStatus(tv: TextView?, iv: ImageView?) {
        val cm = requireContext().getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val nw = cm.activeNetwork
        val actNw = cm.getNetworkCapabilities(nw)
        val isConnected = actNw != null && (actNw.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || actNw.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR))
        
        if (isConnected) {
            tv?.text = "Verbunden"
            tv?.setTextColor(resources.getColor(android.R.color.holo_green_dark, null))
            iv?.setImageResource(android.R.drawable.presence_online)
            iv?.setColorFilter(resources.getColor(android.R.color.holo_green_dark, null))
        } else {
            tv?.text = "Getrennt"
            tv?.setTextColor(resources.getColor(android.R.color.holo_red_dark, null))
            iv?.setImageResource(android.R.drawable.presence_offline)
            iv?.setColorFilter(resources.getColor(android.R.color.holo_red_dark, null))
        }
    }

    private fun updateLocationAddress(tv: TextView?) {
        if (androidx.core.content.ContextCompat.checkSelfPermission(requireContext(), android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            tv?.text = "Keine Berechtigung"
            return
        }

        val fusedLocationClient = LocationServices.getFusedLocationProviderClient(requireActivity())
        try {
            fusedLocationClient.lastLocation.addOnSuccessListener { location ->
                if (location != null) {
                    val geocoder = Geocoder(requireContext(), Locale.getDefault())
                    try {
                        val addresses = geocoder.getFromLocation(location.latitude, location.longitude, 1)
                        if (!addresses.isNullOrEmpty()) {
                            val address = addresses[0]
                            val city = address.locality ?: address.subAdminArea ?: "Unbekannter Ort"
                            val street = address.thoroughfare ?: ""
                            tv?.text = if (street.isNotEmpty()) "$street, $city" else city
                        } else {
                            tv?.text = "${location.latitude}, ${location.longitude}"
                        }
                    } catch (e: Exception) {
                        tv?.text = "Ort konnte nicht bestimmt werden"
                    }
                } else {
                    tv?.text = "Standortsuche läuft..."
                    // Optional: Request a fresh location update here
                }
            }
        } catch (e: SecurityException) {
            tv?.text = "Zugriff verweigert"
        }
    }

    private fun showInfoSupportDialog() {
        // ... (existing implementation)
    }

    private fun viewContractPdf() {
        lifecycleScope.launch {
            val db = AppDatabase.getDatabase(requireContext())
            val user = db.userDao().getCurrentUser()
            if (user != null) {
                com.google.firebase.Firebase.firestore.collection("users").document(user.username).get().addOnSuccessListener { doc ->
                    val profile = doc.toObject(UserProfile::class.java)
                    if (profile != null) {
                        val file = ContractGenerator.generateMembershipContract(requireContext(), profile)
                        if (file != null && file.exists()) {
                            val uri = androidx.core.content.FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.fileprovider", file)
                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(uri, "application/pdf")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            startActivity(intent)
                        } else {
                            Toast.makeText(context, "Vertrag konnte nicht geladen werden.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }

    private fun setupContactCategory(view: View) {
        val tvEmail = view.findViewById<TextView>(R.id.tvContactEmail)
        val tvWeb = view.findViewById<TextView>(R.id.tvContactWeb)

        tvEmail?.setOnClickListener {
            showExitConfirmation(getString(R.string.topic_email)) {
                val intent = Intent(Intent.ACTION_SENDTO).apply {
                    data = android.net.Uri.parse("mailto:service@fitnessking.de")
                    putExtra(Intent.EXTRA_SUBJECT, "Support Anfrage - FitnessKind App")
                }
                startActivity(intent)
            }
        }

        tvWeb?.setOnClickListener {
            showExitConfirmation(getString(R.string.topic_web)) {
                val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.fitnessking.de"))
                startActivity(intent)
            }
        }
    }

    private fun showExitConfirmation(topic: String, onConfirm: () -> Unit) {
        androidx.appcompat.app.AlertDialog.Builder(requireContext())
            .setTitle(R.string.exit_confirmation_title)
            .setMessage(getString(R.string.exit_confirmation_message, topic))
            .setPositiveButton(R.string.exit_confirmation_yes) { _, _ -> onConfirm() }
            .setNegativeButton(R.string.exit_confirmation_no, null)
            .show()
    }

    private fun loadStudioContactCards(container: LinearLayout?) {
        container?.removeAllViews()
        lifecycleScope.launch(Dispatchers.IO) {
            val db = AppDatabase.getDatabase(requireContext())
            val studios = db.studioDao().getAllStudios()
            val currentUser = db.userDao().getCurrentUser()
            
            // Wenn kein User da ist (Login Screen), sortiere A-Z
            // Wenn User da ist, Favorit nach oben
            val sortedStudios = if (currentUser == null) {
                studios.sortedBy { it.name }
            } else {
                studios.sortedByDescending { it.isFavorite }
            }

            activity?.runOnUiThread {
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
                                    data = android.net.Uri.parse("tel:${studio.phone}")
                                }
                                startActivity(intent)
                            }
                        }
                    } else {
                        phoneTv.visibility = View.GONE
                    }

                    cardView.findViewById<TextView>(R.id.btnViewOnMap).setOnClickListener {
                        showExitConfirmation(getString(R.string.topic_map)) {
                            val gmmIntentUri = android.net.Uri.parse("geo:0,0?q=${android.net.Uri.encode(studio.address)}")
                            val mapIntent = Intent(Intent.ACTION_VIEW, gmmIntentUri)
                            mapIntent.setPackage("com.google.android.apps.maps")
                            startActivity(mapIntent)
                        }
                    }

                    val reviewsBtn = cardView.findViewById<TextView>(R.id.btnReviews)
                    if (studio.reviewUrl.isNotEmpty()) {
                        reviewsBtn.setOnClickListener {
                            showExitConfirmation(getString(R.string.topic_reviews)) {
                                val browserIntent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(studio.reviewUrl))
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

    private fun startGpsService() {
        val serviceIntent = Intent(requireContext(), GpsWelcomeService::class.java)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            requireContext().startForegroundService(serviceIntent)
        } else {
            requireContext().startService(serviceIntent)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        val sharedPrefsGps = requireContext().getSharedPreferences("gps_prefs", android.content.Context.MODE_PRIVATE)
        val sharedPrefsComm = requireContext().getSharedPreferences("notification_prefs", android.content.Context.MODE_PRIVATE)

        if (requestCode == 1001 && grantResults.isNotEmpty() && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            sharedPrefsGps.edit().putBoolean("gps_checkin_enabled", true).apply()
            startGpsService()
            Toast.makeText(context, "GPS Check-In aktiviert", Toast.LENGTH_SHORT).show()
        } else if (requestCode == 1002 && grantResults.isNotEmpty() && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            sharedPrefsComm.edit().putBoolean("push_notifications_enabled", true).apply()
            Toast.makeText(context, "Benachrichtigungen aktiviert", Toast.LENGTH_SHORT).show()
        }
    }
}