package com.example.fitnesskindv6

import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TableLayout
import android.widget.TableRow
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class OwnMembershipDetailsActivity : AppCompatActivity() {

    private lateinit var ivProfilePic: ImageView
    private lateinit var tvLandlineView: TextView

    private val db by lazy { AppDatabase.getDatabase(this) }
    private var currentProfile: UserProfile? = null
    private var profileListener: com.google.firebase.firestore.ListenerRegistration? = null

    // Hält den Umschalt-Zustand für die Buchungstabelle (Letzte vs Alle)
    private var showAllBookings = false

    // Die vier definierten Vertragszustände als Konstanten
    companion object {
        const val STATUS_GUELTIG = "Gültig"
        const val STATUS_GEKUENDIGT = "Bereits Gekündigt"
        const val STATUS_ABGELAUFEN = "Abgelaufen"
        const val STATUS_GESPERRT = "Gesperrt"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_own_membership_details)

        val root = findViewById<View>(android.R.id.content)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom)
            windowInsets
        }

        ivProfilePic = findViewById(R.id.ivProfilePicHome)
        tvLandlineView = findViewById(R.id.tvDataLandline)

        val btnBack = findViewById<ImageButton>(R.id.btnBack)
        val btnJumpPersonal = findViewById<View>(R.id.btnJumpPersonal)
        val btnJumpStudio = findViewById<View>(R.id.btnJumpStudio)
        val btnJumpPayment = findViewById<View>(R.id.btnJumpPayment)
        val btnContract = findViewById<ImageButton>(R.id.btnContract)

        val containerPersonal = findViewById<View>(R.id.containerPersonal)
        val containerStudio = findViewById<View>(R.id.containerStudio)
        val containerPayment = findViewById<View>(R.id.containerPayment)

        btnBack.setOnClickListener { finish() }

        btnContract.setOnClickListener { showContractMenu() }

        btnJumpPersonal.setOnClickListener {
            containerPersonal.visibility = View.VISIBLE
            containerStudio.visibility = View.GONE
            containerPayment.visibility = View.GONE
        }
        btnJumpStudio.setOnClickListener {
            containerPersonal.visibility = View.GONE
            containerStudio.visibility = View.VISIBLE
            containerPayment.visibility = View.GONE
        }
        btnJumpPayment.setOnClickListener {
            containerPersonal.visibility = View.GONE
            containerStudio.visibility = View.GONE
            containerPayment.visibility = View.VISIBLE
        }

        // Klick-Listener für das Umschalt-Icon der Tabelle
        findViewById<ImageButton>(R.id.btnToggleBillingMode).setOnClickListener {
            val profile = currentProfile ?: return@setOnClickListener
            showAllBookings = !showAllBookings

            // Textüberschrift anpassen
            findViewById<TextView>(R.id.tvBillingHeader).text = if (showAllBookings) "Alle Buchungen" else "Letzte Buchungen"

            // Tabelle mit neuem Zustand rendern
            this@OwnMembershipDetailsActivity.renderPaymentsTable(profile)
        }

        loadProfileImage()

        // Lädt und beobachtet die Profildaten live aus der Cloud (Echtzeit-Sync mit WebTool FK)
        lifecycleScope.launch {
            val user = db.userDao().getCurrentUser()
            if (user != null && !user.isGuestAccount) {
                attachProfileListener(user.uid.ifBlank { user.username }, fallbackDocId = user.username)
            }
        }
    }

    private fun attachProfileListener(primaryDocId: String, fallbackDocId: String) {
        if (primaryDocId.isBlank()) return
        profileListener?.remove()
        profileListener = FirebaseFirestore.getInstance()
            .collection("users")
            .document(primaryDocId)
            .addSnapshotListener { document, error ->
                if (error != null) return@addSnapshotListener
                if (document != null && document.exists()) {
                    var profile = document.toObject(UserProfile::class.java)
                    if (profile != null) {
                        val cloudDuration = document.getLong("contractDurationMonths")?.toInt()
                        if (cloudDuration != null && cloudDuration > 0) {
                            profile = profile.copy(contractDurationMonths = cloudDuration)
                        }
                        val cloudStatus = AccountStatus.fromFirestoreDocument(document)
                        profile = profile.copy(
                            accountStatus = cloudStatus,
                            isMember = cloudStatus == AccountStatus.MEMBER,
                            isGuest = cloudStatus == AccountStatus.GUEST
                        )
                        currentProfile = profile
                        updateUI(profile)

                        // Lokalen Room-Nutzer ebenfalls synchron halten
                        lifecycleScope.launch {
                            val localUser = db.userDao().getCurrentUser() ?: return@launch
                            if (localUser.uid == primaryDocId || localUser.uid == profile.uid) {
                                val updated = localUser.copy(
                                    accountStatus = cloudStatus,
                                    isMember = cloudStatus == AccountStatus.MEMBER,
                                    isGuest = cloudStatus == AccountStatus.GUEST
                                )
                                if (updated != localUser) {
                                    db.userDao().updateUser(updated)
                                }
                            }
                        }
                    }
                } else if (fallbackDocId.isNotBlank() && fallbackDocId != primaryDocId) {
                    attachProfileListener(fallbackDocId, "")
                }
            }
    }

    override fun onDestroy() {
        profileListener?.remove()
        profileListener = null
        super.onDestroy()
    }

    // Hilfsfunktion: Extrahiert das Kündigungsdatum aus dem gemappten userLabel String
    private fun getTerminationDateFromLabel(userLabel: String): String {
        if (userLabel.startsWith("Kündigung zum:")) {
            val parts = userLabel.split("|")
            if (parts.isNotEmpty()) {
                return parts[0].replace("Kündigung zum:", "").trim()
            }
        }
        return ""
    }

    // Berechnet den Status absolut sicher basierend auf exakten UserProfile-Feldern
    private fun getCalculatedStatus(profile: UserProfile): String {
        val today = Calendar.getInstance().time
        val hasTerminationRequested = profile.statusList.contains("termination_requested")
        val terminationDateStr = getTerminationDateFromLabel(profile.userLabel)

        if (hasTerminationRequested && terminationDateStr.isNotEmpty()) {
            try {
                val sdf = SimpleDateFormat("dd.MM.yyyy", Locale.GERMAN)
                val termDate = sdf.parse(terminationDateStr)
                if (termDate != null && termDate.before(today)) {
                    return STATUS_ABGELAUFEN
                }
            } catch (e: Exception) {
                // Fallback bei Parsing-Fehlern
            }
        }

        if (profile.statusList.contains("blocked") || profile.starterPackagePrice >= 100.0) {
            return STATUS_GESPERRT
        }

        if (hasTerminationRequested) {
            return STATUS_GEKUENDIGT
        }

        return STATUS_GUELTIG
    }

    private fun showEditSheet(fieldName: String, firestoreKey: String, currentValue: String) {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_sheet_edit_field, null)
        dialog.setContentView(view)

        val tvTitle = view.findViewById<TextView>(R.id.tvSheetTitle)
        val etField = view.findViewById<EditText>(R.id.etEditField)
        val btnSave = view.findViewById<Button>(R.id.btnSaveField)
        val btnClose = view.findViewById<ImageButton>(R.id.btnCloseEditFieldSheet)

        tvTitle.text = "$fieldName ändern"
        etField.setText(currentValue)
        if (firestoreKey == "firstName" || firestoreKey == "lastName") {
            etField.filters = arrayOf(UserUIHelper.latinNameInputFilter())
        }
        etField.requestFocus()

        btnClose.setOnClickListener { dialog.dismiss() }

        // ... (Dein Code für etHouseNumber Logik) ...

        btnSave.setOnClickListener {
            val newValue = etField.text.toString().trim()
            if (newValue.isEmpty()) {
                Toast.makeText(this, "Bitte einen Wert eingeben", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if ((firestoreKey == "firstName" || firestoreKey == "lastName") && !UserUIHelper.isLatinNameOnly(newValue)) {
                Toast.makeText(this, "Vor- und Nachname dürfen ausschließlich Buchstaben des lateinischen Alphabets enthalten.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            // ... (Deine Validierungs-Logik) ...

            // WICHTIG: Hier muss nur die saveFieldToFirestore Funktion aufgerufen werden
            saveFieldToFirestore(firestoreKey, newValue, dialog)
        } // <--- Diese Klammer schließt den OnClickListener

        dialog.show() // <--- Diese Klammer gehört zur Methode showEditSheet
    } // <--- Diese schließt die Methode komplett ab

    private fun showGenderEditSheet(currentGender: String) {
        val dialog = BottomSheetDialog(this)
        val items = listOf("Männlich", "Weiblich", "Divers")

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
            background = getDrawable(R.drawable.bg_bottom_sheet_red_border)
        }

        val title = TextView(this).apply {
            text = "Geschlecht wählen"
            textSize = 20f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, 24)
        }
        container.addView(title)

        items.forEach { gender ->
            val tv = TextView(this).apply {
                text = gender
                textSize = 18f
                setPadding(16, 16, 16, 16)
                setTextColor(if (gender == currentGender) getColor(R.color.selected_red) else Color.WHITE)
                setOnClickListener {
                    saveFieldToFirestore("gender", gender, dialog)
                    dialog.dismiss()
                }
            }
            container.addView(tv)
        }

        dialog.setContentView(container)
        dialog.show()
    }

    private fun saveFieldToFirestore(key: String, value: String, dialog: BottomSheetDialog) {
        val profile = currentProfile ?: return

        FirebaseFirestore.getInstance()
            .collection("users")
            .document(profile.username)
            .update(key, value)
            .addOnSuccessListener {
                Toast.makeText(this, "Gespeichert", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
                refreshProfileData()
            }
            .addOnFailureListener {
                Toast.makeText(this, "Fehler beim Speichern", Toast.LENGTH_SHORT).show()
            }
    }

    private fun refreshProfileData() {
        lifecycleScope.launch {
            val user = db.userDao().getCurrentUser()
            if (user != null) {
                FirebaseFirestore.getInstance()
                    .collection("users")
                    .document(user.username)
                    .get()
                    .addOnSuccessListener { document ->
                        var profile = document.toObject(UserProfile::class.java)
                        if (profile != null) {
                            val cloudDuration = document.getLong("contractDurationMonths")?.toInt()
                            if (cloudDuration != null && cloudDuration > 0) {
                                profile = profile.copy(contractDurationMonths = cloudDuration)
                            }
                            currentProfile = profile
                            updateUI(profile)
                        }
                    }
            }
        }
    }

    private fun showContractMenu() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_sheet_contract_menu, null)
        dialog.setContentView(view)

        // Titel setzen (wurde in XML auf "Mitgliedschaftsvertrag" geändert)
        view.findViewById<TextView>(R.id.tvSheetTitle).text = "Mitgliedschaftsvertrag"

        view.findViewById<View>(R.id.btnDownloadContract).setOnClickListener {
            dialog.dismiss()
            viewContractPdf()
        }

        view.findViewById<View>(R.id.btnTerminateMembership).setOnClickListener {
            dialog.dismiss()
            val profile = currentProfile ?: return@setOnClickListener

            val aktuellerStatus = getCalculatedStatus(profile)

            if (aktuellerStatus == STATUS_GEKUENDIGT || aktuellerStatus == STATUS_ABGELAUFEN) {
                showAlreadyTerminatedSheet()
            } else {
                showTerminationSheet()
            }
        }

        view.findViewById<View>(R.id.btnCloseContractMenuSheet).setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun showAlreadyTerminatedSheet() {
        val dialog = BottomSheetDialog(this)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
            background = getDrawable(R.drawable.bg_bottom_sheet_red_border)
        }

        val handle = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                (40 * resources.displayMetrics.density).toInt(),
                (4 * resources.displayMetrics.density).toInt()
            ).apply {
                gravity = android.view.Gravity.CENTER
                bottomMargin = (24 * resources.displayMetrics.density).toInt()
            }
            background = getDrawable(R.drawable.bg_bubble_input)
        }
        container.addView(handle)

        val tvMessage = TextView(this).apply {
            text = "Du hast bereits eine Kündigung bei uns eingereicht."
            textSize = 16f
            setTextColor(Color.WHITE)
            gravity = android.view.Gravity.CENTER
            setPadding(0, 16, 0, 24)
        }
        container.addView(tvMessage)

        val btnWithdraw = Button(this).apply {
            text = "Kündigung zurückziehen"
            setAllCaps(false)
            textSize = 14f
            setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#E53935"))

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (50 * resources.displayMetrics.density).toInt()
            ).apply {
                bottomMargin = (8 * resources.displayMetrics.density).toInt()
            }

            setOnClickListener {
                val profile = currentProfile ?: return@setOnClickListener

                val updatedStatusList = profile.statusList.toMutableList().apply {
                    remove("termination_requested")
                }

                val updates = mapOf(
                    "statusList" to updatedStatusList,
                    "userLabel" to ""
                )

                FirebaseFirestore.getInstance()
                    .collection("users")
                    .document(profile.username)
                    .update(updates)
                    .addOnSuccessListener {
                        Toast.makeText(this@OwnMembershipDetailsActivity, "Kündigung erfolgreich zurückgezogen!", Toast.LENGTH_LONG).show()
                        dialog.dismiss()
                        refreshProfileData()
                    }
                    .addOnFailureListener {
                        Toast.makeText(this@OwnMembershipDetailsActivity, "Fehler beim Zurückziehen", Toast.LENGTH_SHORT).show()
                    }
            }
        }
        container.addView(btnWithdraw)

        dialog.setContentView(container)
        dialog.show()
    }

    private fun showTerminationSheet() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_sheet_termination, null)
        dialog.setContentView(view)

        val tvDay = view.findViewById<TextView>(R.id.tvTermDay)
        val tvMonth = view.findViewById<TextView>(R.id.tvTermMonth)
        val tvYear = view.findViewById<TextView>(R.id.tvTermYear)
        val rgReason = view.findViewById<RadioGroup>(R.id.rgTermReason)
        val etOther = view.findViewById<EditText>(R.id.etTermOther)
        val btnConfirm = view.findViewById<Button>(R.id.btnConfirmTermination)
        val btnClose = view.findViewById<ImageButton>(R.id.btnCloseTerminationSheet)

        btnClose.setOnClickListener { dialog.dismiss() }

        val profile = currentProfile ?: return
        val sdfDate = SimpleDateFormat("dd.MM.yyyy", Locale.GERMAN)

        // BEREINIGT: Nutzt jetzt strikt die Cloud-Laufzeit ohne Fallback auf die 12
        val dynamicDuration = profile.contractDurationMonths ?: 0

        val contractEndLong = if (profile.contractAcceptedAt > 0L && dynamicDuration > 0) {
            val calcEnd = Calendar.getInstance().apply { timeInMillis = profile.contractAcceptedAt }
            calcEnd.add(Calendar.MONTH, dynamicDuration)
            calcEnd.timeInMillis
        } else 0L

        val minNoticeCal = Calendar.getInstance()
        // Standardmäßig 1 Monat Kündigungsfrist zum Monatsende oder einfach 1 Monat in der Zukunft
        minNoticeCal.add(Calendar.MONTH, 1)

        val finalMinAllowedCal = Calendar.getInstance()
        if (contractEndLong > 0L) {
            val contractEndCal = Calendar.getInstance().apply { timeInMillis = contractEndLong }
            // Wenn das Vertragsende in der Zukunft liegt, ist das der früheste Termin
            if (contractEndCal.after(minNoticeCal)) {
                finalMinAllowedCal.timeInMillis = contractEndLong
            } else {
                // Wenn Vertrag abgelaufen/fast abgelaufen, gilt die reguläre Kündigungsfrist (z.B. 1 Monat)
                finalMinAllowedCal.time = minNoticeCal.time
            }
        } else {
            // Gar keine Laufzeit hinterlegt -> Standard 1 Monat Frist
            finalMinAllowedCal.time = minNoticeCal.time
        }

        var selYear = finalMinAllowedCal.get(Calendar.YEAR)
        var selMonth = finalMinAllowedCal.get(Calendar.MONTH)
        var selDay = finalMinAllowedCal.get(Calendar.DAY_OF_MONTH)

        val tvContractInfo = TextView(this).apply {
            text = if (contractEndLong > 0L) {
                "Die Mindestvertragslaufzeit endet am ${sdfDate.format(Date(contractEndLong))}."
            } else {
                "Keine feste Mindestvertragslaufzeit hinterlegt."
            }
            textSize = 13f
            setTextColor(Color.GRAY)
            setPadding(0, 8, 0, 16)
        }

        val dateRow = tvDay.parent as? LinearLayout
        val parentLayout = dateRow?.parent as? LinearLayout
        val rowIndex = parentLayout?.indexOfChild(dateRow) ?: -1
        if (rowIndex != -1) {
            parentLayout?.addView(tvContractInfo, rowIndex + 1)
        }

        fun updateDateDisplay() {
            tvDay.text = selDay.toString()
            tvMonth.text = (selMonth + 1).toString()
            tvYear.text = selYear.toString()
        }
        updateDateDisplay()

        tvYear.setOnClickListener {
            val years = (selYear..selYear + 5).map { it.toString() }
            showSimpleSelectionSheet("Jahr wählen", years) { year ->
                selYear = year.toInt()
                updateDateDisplay()
            }
        }
        tvMonth.setOnClickListener {
            val months = listOf("Januar", "Februar", "März", "April", "Mai", "Juni", "Juli", "August", "September", "Oktober", "November", "Dezember")
            showSimpleSelectionSheet("Monat wählen", months) { month ->
                selMonth = months.indexOf(month)
                updateDateDisplay()
            }
        }
        tvDay.setOnClickListener {
            val days = (1..31).map { it.toString() }
            showSimpleSelectionSheet("Tag wählen", days) { day ->
                selDay = day.toInt()
                updateDateDisplay()
            }
        }

        btnConfirm.setOnClickListener {
            val reasonId = rgReason.checkedRadioButtonId
            val otherText = etOther.text.toString().trim()

            val finalReason = when {
                reasonId != -1 && otherText.isNotEmpty() -> {
                    val reason = view.findViewById<RadioButton>(reasonId).text.toString()
                    "$reason ($otherText)"
                }
                reasonId != -1 -> view.findViewById<RadioButton>(reasonId).text.toString()
                otherText.isNotEmpty() -> otherText
                else -> {
                    Toast.makeText(this, "Bitte einen Grund auswählen oder unter 'Sonstiges' eintragen", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
            }

            val userSelectedCal = Calendar.getInstance().apply {
                set(selYear, selMonth, selDay, 23, 59, 59)
            }

            if (userSelectedCal.before(finalMinAllowedCal)) {
                val fehlerDatum = sdfDate.format(finalMinAllowedCal.time)
                Toast.makeText(this, "Frühestmögliche Kündigung erst zum $fehlerDatum möglich!", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }

            val terminationDate = "$selDay.${selMonth + 1}.$selYear"

            val updatedStatusList = profile.statusList.toMutableList().apply {
                if (!contains("termination_requested")) add("termination_requested")
            }

            val updates = mapOf(
                "statusList" to updatedStatusList,
                "userLabel" to "Kündigung zum: $terminationDate | Grund: $finalReason"
            )

            FirebaseFirestore.getInstance()
                .collection("users")
                .document(profile.username)
                .update(updates)
                .addOnSuccessListener {
                    Toast.makeText(this, "Kündigungsanfrage gesendet zum $terminationDate", Toast.LENGTH_LONG).show()
                    dialog.dismiss()
                    refreshProfileData()
                }
                .addOnFailureListener {
                    Toast.makeText(this, "Fehler beim Senden", Toast.LENGTH_SHORT).show()
                }
        }

        dialog.show()
    }

    private fun showSimpleSelectionSheet(title: String, items: List<String>, onSelected: (String) -> Unit) {
        val dialog = BottomSheetDialog(this)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
            background = getDrawable(R.drawable.bg_bottom_sheet_red_border)
        }
        val tvTitle = TextView(this).apply {
            text = title; textSize = 20f; setTextColor(Color.WHITE); setPadding(0, 0, 0, 16)
        }
        container.addView(tvTitle)

        val scroll = android.widget.ScrollView(this)
        val innerContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        items.forEach { item ->
            val tv = TextView(this).apply {
                text = item; textSize = 18f; setPadding(16, 16, 16, 16); setTextColor(Color.WHITE)
                setOnClickListener { onSelected(item); dialog.dismiss() }
            }
            innerContainer.addView(tv)
        }
        scroll.addView(innerContainer)
        container.addView(scroll)
        dialog.setContentView(container)
        dialog.show()
    }

    // Generiert die Tabellenzeilen flexibel zur Laufzeit
    fun renderPaymentsTable(profile: UserProfile) {
        val tableLayout = findViewById<TableLayout>(R.id.tablePayments) ?: return

        val childCount = tableLayout.childCount
        if (childCount > 1) {
            tableLayout.removeViews(1, childCount - 1)
        }

        val sdfDate = SimpleDateFormat("dd.MM.yyyy", Locale.GERMAN)
        val contractStartDate = if (profile.contractAcceptedAt > 0) Date(profile.contractAcceptedAt) else Date()
        val density = resources.displayMetrics.density
        val paddingRightDp = (16 * density).toInt()

        val dynamicDuration = profile.contractDurationMonths ?: 0

        // 1. Zeile: Das Starterpaket
        val rowStarter = TableRow(this).apply { setPadding(0, 8, 0, 8) }
        rowStarter.addView(TextView(this).apply { text = "Starterpaket"; setPadding(0, 0, paddingRightDp, 0); setTextColor(Color.WHITE) })
        rowStarter.addView(TextView(this).apply { text = String.format(Locale.GERMAN, "%.2f €", profile.starterPackagePrice); setPadding(0, 0, paddingRightDp, 0); setTextColor(Color.WHITE) })
        rowStarter.addView(TextView(this).apply { text = sdfDate.format(contractStartDate); setPadding(0, 0, paddingRightDp, 0); setTextColor(Color.WHITE) })
        rowStarter.addView(TextView(this).apply { text = "0,00 €"; setPadding(0, 0, paddingRightDp, 0); setTextColor(Color.WHITE) })
        rowStarter.addView(TextView(this).apply { text = "Erfolgreich"; setTextColor(Color.WHITE) })
        tableLayout.addView(rowStarter)

        // 2. Zeile: 1. Monat
        val rowFirstMonth = TableRow(this).apply { setPadding(0, 8, 0, 8) }
        rowFirstMonth.addView(TextView(this).apply { text = "1. Monat Beitragszahlung"; setPadding(0, 0, paddingRightDp, 0); setTextColor(Color.WHITE) })
        rowFirstMonth.addView(TextView(this).apply { text = String.format(Locale.GERMAN, "%.2f €", profile.membershipPrice); setPadding(0, 0, paddingRightDp, 0); setTextColor(Color.WHITE) })
        rowFirstMonth.addView(TextView(this).apply { text = sdfDate.format(contractStartDate); setPadding(0, 0, paddingRightDp, 0); setTextColor(Color.WHITE) })
        rowFirstMonth.addView(TextView(this).apply { text = "0,00 €"; setPadding(0, 0, paddingRightDp, 0); setTextColor(Color.WHITE) })
        rowFirstMonth.addView(TextView(this).apply { text = "Erfolgreich"; setTextColor(Color.WHITE) })
        tableLayout.addView(rowFirstMonth)

        if (showAllBookings && dynamicDuration > 1) {
            val cal = Calendar.getInstance().apply { time = contractStartDate }

            for (i in 2..dynamicDuration) {
                cal.add(Calendar.MONTH, 1)
                val targetDate = cal.time

                val isFuture = targetDate.after(Date())
                val openSum = if (isFuture) String.format(Locale.GERMAN, "%.2f €", profile.membershipPrice) else "0,00 €"
                val statusText = if (isFuture) "Geplant" else "Erfolgreich"

                val rowMonth = TableRow(this).apply { setPadding(0, 8, 0, 8) }
                rowMonth.addView(TextView(this).apply { text = "$i. Monat Beitragszahlung"; setPadding(0, 0, paddingRightDp, 0); setTextColor(Color.WHITE) })
                rowMonth.addView(TextView(this).apply { text = String.format(Locale.GERMAN, "%.2f €", profile.membershipPrice); setPadding(0, 0, paddingRightDp, 0); setTextColor(Color.WHITE) })
                rowMonth.addView(TextView(this).apply { text = sdfDate.format(targetDate); setPadding(0, 0, paddingRightDp, 0); setTextColor(Color.WHITE) })
                rowMonth.addView(TextView(this).apply { text = openSum; setPadding(0, 0, paddingRightDp, 0); setTextColor(Color.WHITE) })
                rowMonth.addView(TextView(this).apply { text = statusText; setTextColor(if (isFuture) Color.GRAY else Color.WHITE) })
                tableLayout.addView(rowMonth)
            }
        }
    }

    private fun updateUI(profile: UserProfile) {
        val sdfMember = SimpleDateFormat("dd. MMMM yy", Locale.GERMAN)

        if (profile.isMemberAccount) {
            findViewById<TextView>(R.id.tvMemberSince).text = "Mitglied seit:\n${sdfMember.format(Date(profile.createdAt))}"
            val durationText = if (profile.contractDurationMonths != null) " (${profile.contractDurationMonths} Monate)" else ""
            val tierText = profile.membershipTier.ifBlank { "Mitgliedschaft aktiv" }
            findViewById<TextView>(R.id.tvContractInfo).text = "Vertrag:\n$tierText$durationText"
        } else {
            val statusLabel = if (profile.isGuestAccount) "Gast" else "Interessent"
            findViewById<TextView>(R.id.tvMemberSince).text = "Status:\n$statusLabel"
            findViewById<TextView>(R.id.tvContractInfo).text = "Vertrag:\nKein aktiver Vertrag"
        }

        val tvGender = findViewById<TextView>(R.id.tvDataGender)
        tvGender.text = profile.gender
        tvGender.setOnClickListener { showGenderEditSheet(profile.gender) }

        val tvFirstName = findViewById<TextView>(R.id.tvDataFirstName)
        tvFirstName.text = profile.firstName
        tvFirstName.setOnClickListener { showEditSheet("Vorname", "firstName", profile.firstName) }

        val tvLastName = findViewById<TextView>(R.id.tvDataLastName)
        tvLastName.text = profile.lastName
        tvLastName.setOnClickListener { showEditSheet("Nachname", "lastName", profile.lastName) }

        findViewById<TextView>(R.id.tvDataBirthDate).text = profile.birthDate

        val tvZip = findViewById<TextView>(R.id.tvDataZip)
        tvZip.text = profile.zipCode
        tvZip.setOnClickListener { showEditSheet("PLZ", "zipCode", profile.zipCode) }

        val tvCity = findViewById<TextView>(R.id.tvDataCity)
        tvCity.text = profile.city
        tvCity.setOnClickListener { showEditSheet("Stadt", "city", profile.city) }

        val tvStreet = findViewById<TextView>(R.id.tvDataStreet)
        tvStreet.text = profile.street
        tvStreet.setOnClickListener { showEditSheet("Straße", "street", profile.street) }

        val tvHouseNumber = findViewById<TextView>(R.id.tvDataHouseNumber)
        tvHouseNumber.text = profile.houseNumber
        tvHouseNumber.setOnClickListener { showEditSheet("Hausnummer", "houseNumber", profile.houseNumber) }

        // E-Mail bearbeitbar
        val tvEmail = findViewById<TextView>(R.id.tvDataEmail)
        tvEmail.text = profile.email
        tvEmail.setOnClickListener { showEditSheet("E-Mail", "email", profile.email) }

        // NEU: view_username anzeigen und bearbeitbar machen (Profilname)
        val tvViewUsername = findViewById<TextView>(R.id.tvDataViewUsername)
        if (tvViewUsername != null) {
            tvViewUsername.text = profile.view_username
            tvViewUsername.setOnClickListener { showEditSheet("Profilname", "view_username", profile.view_username) }
        }

        val tvMobile = findViewById<TextView>(R.id.tvDataMobile)
        tvMobile.text = profile.phoneMobile
        tvMobile.setOnClickListener { showEditSheet("Mobil", "phoneMobile", profile.phoneMobile) }

        // ABSOLUT SICHER: Greift direkt auf die globale Variable zu
        if (profile.phoneLandline.isNullOrBlank()) {
            tvLandlineView.text = "-"
            tvLandlineView.setTextColor(Color.GRAY)
        } else {
            tvLandlineView.text = profile.phoneLandline
            val typedValue = TypedValue()
            theme.resolveAttribute(com.google.android.material.R.attr.colorOnSurface, typedValue, true)
            tvLandlineView.setTextColor(typedValue.data)
        }
        tvLandlineView.setOnClickListener { showEditSheet("Festnetz", "phoneLandline", profile.phoneLandline) }

        val tvFavorite = findViewById<TextView>(R.id.tvStudioFavorite)
        val tvList = findViewById<TextView>(R.id.tvStudioList)

        if (profile.favoriteStudio.isNotEmpty()) {
            tvFavorite.text = profile.favoriteStudio
        } else {
            findViewById<View>(R.id.sectionStudio).visibility = View.GONE
        }

        val otherStudios = profile.studios.filter { it != profile.favoriteStudio }
        if (otherStudios.isNotEmpty()) {
            val studioText = StringBuilder()
            otherStudios.forEachIndexed { index, studio ->
                studioText.append("Nicht Favorit ${index + 1}: $studio\n")
            }
            tvList.text = studioText.toString().trim()
        } else {
            tvList.text = "Keine weiteren Studios"
        }

        val tvPayHolder = findViewById<TextView>(R.id.tvPayHolder)
        tvPayHolder.text = profile.accountHolder
        tvPayHolder.setOnClickListener {
            showEditSheet("Kontoinhaber", "accountHolder", profile.accountHolder)
        }

        val tvPayIban = findViewById<TextView>(R.id.tvPayIban)
        tvPayIban.text = profile.iban
        tvPayIban.setOnClickListener { showEditSheet("IBAN", "iban", profile.iban) }

        val tvPayBic = findViewById<TextView>(R.id.tvPayBic)
        tvPayBic.text = profile.bic
        tvPayBic.setOnClickListener { showEditSheet("BIC", "bic", profile.bic) }

        this@OwnMembershipDetailsActivity.renderPaymentsTable(profile)
    }

    private fun loadProfileImage() {
        val profile = currentProfile ?: return
        if (profile.profilePicUrl != "default" && profile.profilePicUrl.isNotEmpty()) {
            com.bumptech.glide.Glide.with(this)
                .load(profile.profilePicUrl)
                .placeholder(R.drawable.ic_person)
                .circleCrop()
                .into(ivProfilePic)
            ivProfilePic.imageTintList = null
            ivProfilePic.setPadding(0, 0, 0, 0)
        } else {
            setDefaultIcon()
        }
    }

    private fun setDefaultIcon() {
        ivProfilePic.setImageResource(R.drawable.ic_person)
        ivProfilePic.setColorFilter(Color.parseColor("#888888"))
        val padding = (10 * resources.displayMetrics.density).toInt()
        ivProfilePic.setPadding(padding, padding, padding, padding)
    }

    private fun viewContractPdf() {
        lifecycleScope.launch {
            val user = db.userDao().getCurrentUser()
            if (user != null) {
                val docId = user.username.lowercase().trim()
                FirebaseFirestore.getInstance()
                    .collection("users").document(docId).get().addOnSuccessListener { doc ->
                        val profile = doc.toObject(UserProfile::class.java)
                        if (profile != null) {
                            val file = ContractGenerator.generateMembershipContract(this@OwnMembershipDetailsActivity, profile)
                            if (file != null && file.exists()) {
                                val uri = androidx.core.content.FileProvider.getUriForFile(
                                    this@OwnMembershipDetailsActivity,
                                    "${packageName}.fileprovider",
                                    file
                                )
                                val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                                    setDataAndType(uri, "application/pdf")
                                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                startActivity(intent)
                            } else {
                                Toast.makeText(this@OwnMembershipDetailsActivity, "Vertrag konnte nicht geladen werden.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
            }
        }
    }
}