package com.example.fitnesskindv6

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class EditMembershipActivity : AppCompatActivity() {

    private lateinit var etName: EditText
    private lateinit var etPrice: EditText
    private lateinit var etStarterPrice: EditText
    private lateinit var etDuration: EditText
    private lateinit var layoutDiscount: View
    private lateinit var etDiscountMonths: EditText
    private lateinit var etDiscountPrice: EditText
    private lateinit var tvDiscountPercent: TextView
    private lateinit var rgDiscountTiming: RadioGroup
    private lateinit var rbDiscountStart: RadioButton
    private lateinit var etServices: EditText
    private lateinit var etValidFrom: EditText
    private lateinit var etValidUntil: EditText
    private lateinit var etActionName: EditText
    private lateinit var tvActionNameLabel: TextView
    private lateinit var btnSave: Button
    private lateinit var btnSaveAsAction: Button
    private lateinit var btnToggleActive: Button
    private lateinit var btnDelete: Button
    private lateinit var layoutAdminExtraActions: View

    private val db by lazy { AppDatabase.getDatabase(this) }
    private var membershipId: Int = -1
    private var existingMembership: MembershipEntity? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_edit_membership)

        val root = findViewById<View>(R.id.editMembershipRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime())

            findViewById<View>(R.id.editMembershipHeader).setPadding(0, systemBars.top, 0, 0)

            view.setPadding(
                systemBars.left,
                0,
                systemBars.right,
                kotlin.math.max(systemBars.bottom, ime.bottom)
            )
            windowInsets
        }

        membershipId = intent.getIntExtra("ID", -1)

        etName = findViewById(R.id.etName)
        etPrice = findViewById(R.id.etPrice)
        etStarterPrice = findViewById(R.id.etStarterPrice)
        etDuration = findViewById(R.id.etDuration)
        layoutDiscount = findViewById(R.id.layoutDiscount)
        etDiscountMonths = findViewById(R.id.etDiscountMonths)
        etDiscountPrice = findViewById(R.id.etDiscountPrice)
        tvDiscountPercent = findViewById(R.id.tvDiscountPercent)
        rgDiscountTiming = findViewById(R.id.rgDiscountTiming)
        rbDiscountStart = findViewById(R.id.rbDiscountStart)
        etServices = findViewById(R.id.etServices)
        etValidFrom = findViewById(R.id.etValidFrom)
        etValidUntil = findViewById(R.id.etValidUntil)
        etActionName = findViewById(R.id.etActionName)
        tvActionNameLabel = findViewById(R.id.tvActionNameLabel)
        btnSave = findViewById(R.id.btnSave)
        btnSaveAsAction = findViewById(R.id.btnSaveAsAction)
        btnToggleActive = findViewById(R.id.btnToggleActive)
        btnDelete = findViewById(R.id.btnDelete)
        layoutAdminExtraActions = findViewById(R.id.layoutAdminExtraActions)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        setupServicesEditor()
        setupDiscountLogic()
        setupDateFormatting()
        setupValidityWatcher()

        if (membershipId != -1) {
            loadMembership()
            btnSaveAsAction.visibility = View.VISIBLE
            layoutAdminExtraActions.visibility = View.VISIBLE
        }

        btnSave.setOnClickListener { saveMembership(false) }
        btnSaveAsAction.setOnClickListener { saveMembership(true) }
        btnToggleActive.setOnClickListener { toggleMembershipActive() }
        btnDelete.setOnClickListener { deleteMembership() }
    }

    private fun toggleMembershipActive() {
        val membership = existingMembership ?: return
        lifecycleScope.launch {
            val updated = membership.copy(isActive = !membership.isActive)
            db.membershipDao().updateMembership(updated)

            // Firebase-Update für die Aktivierung (Optional, falls global synchronisiert)
            try {
                FirebaseFirestore.getInstance()
                    .collection("memberships")
                    .document(membership.name)
                    .update("isActive", updated.isActive).await()
            } catch (e: Exception) {
                // Background-Fehler abfangen
            }

            finish()
        }
    }

    private fun deleteMembership() {
        val membership = existingMembership ?: return
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Vertrag löschen?")
            .setMessage("Möchtest du diesen Vertrag und alle zugehörigen Aktionen unwiderruflich löschen?")
            .setPositiveButton("Löschen") { _, _ ->
                lifecycleScope.launch {
                    db.membershipDao().deleteMembershipsByName(membership.name)

                    // Aus Firebase löschen
                    try {
                        FirebaseFirestore.getInstance()
                            .collection("memberships")
                            .document(membership.name)
                            .delete().await()
                    } catch (e: Exception) { }

                    finish()
                }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun setupDiscountLogic() {
        val watcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                calculateDiscountPercent()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }
        etPrice.addTextChangedListener(watcher)
        etDiscountPrice.addTextChangedListener(watcher)

        etDuration.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val duration = s.toString().toIntOrNull() ?: 0
                layoutDiscount.visibility = if (duration > 1) View.VISIBLE else View.GONE
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
    }

    private fun setupServicesEditor() {
        etServices.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val text = s.toString()
                if (text.endsWith("\n") && !text.endsWith("• ")) {
                    etServices.append("• ")
                }
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
        if (etServices.text.isEmpty()) {
            etServices.setText("• ")
        }
    }

    private fun setupValidityWatcher() {
        val watcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                tvActionNameLabel.visibility = if (membershipId != -1) View.VISIBLE else View.GONE
                etActionName.visibility = if (membershipId != -1) View.VISIBLE else View.GONE
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }
        etValidUntil.addTextChangedListener(watcher)
    }

    private fun calculateDiscountPercent() {
        val base = etPrice.text.toString().toDoubleOrNull() ?: 0.0
        val disc = etDiscountPrice.text.toString().toDoubleOrNull() ?: 0.0
        if (base > 0 && disc > 0) {
            val saving = 100 - (disc / base * 100)
            tvDiscountPercent.text = "Ersparnis: ${String.format("%.1f", saving)}%"
        } else {
            tvDiscountPercent.text = "Ersparnis: 0%"
        }
    }

    private fun setupDateFormatting() {
        val dateWatcher = object : TextWatcher {
            private var current = ""
            private val ddmmyyyy = "DDMMYYYY"
            private val cal = Calendar.getInstance()

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (s.toString() != current) {
                    var clean = s.toString().replace("[^\\d]".toRegex(), "")
                    val cleanC = current.replace("[^\\d]".toRegex(), "")

                    val cl = clean.length
                    var sel = cl
                    var i = 2
                    while (i <= cl && i < 6) {
                        sel++
                        i += 2
                    }
                    if (clean == cleanC) sel--

                    if (clean.length < 8) {
                        clean = clean + ddmmyyyy.substring(clean.length)
                    } else {
                        var day = Integer.parseInt(clean.substring(0, 2))
                        var mon = Integer.parseInt(clean.substring(2, 4))
                        var year = Integer.parseInt(clean.substring(4, 8))

                        if (mon > 12) mon = 12
                        cal.set(Calendar.MONTH, mon - 1)
                        year = if (year < 1900) 1900 else if (year > 2100) 2100 else year
                        cal.set(Calendar.YEAR, year)
                        day = if (day > cal.getActualMaximum(Calendar.DATE)) cal.getActualMaximum(Calendar.DATE) else day
                        clean = String.format("%02d%02d%02d", day, mon, year)
                    }

                    clean = String.format("%s.%s.%s", clean.substring(0, 2),
                        clean.substring(2, 4),
                        clean.substring(4, 8))

                    sel = if (sel < 0) 0 else sel
                    current = clean
                    val et = if (etValidFrom.hasFocus()) etValidFrom else etValidUntil
                    et.setText(current)
                    et.setSelection(if (sel < current.length) sel else current.length)
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        }
        etValidFrom.addTextChangedListener(dateWatcher)
        etValidUntil.addTextChangedListener(dateWatcher)
    }

    private fun loadMembership() {
        lifecycleScope.launch {
            val list = db.membershipDao().getAllMemberships().first()
            existingMembership = list.find { it.id == membershipId }
            existingMembership?.let {
                etName.setText(it.name)
                etPrice.setText(it.price.toString())
                etStarterPrice.setText(it.starterPackagePrice.toString())
                etDuration.setText(it.minDuration.toString())
                etDiscountMonths.setText(it.discountedMonthsCount.toString())
                etDiscountPrice.setText(it.discountedPrice.toString())
                if (it.isDiscountAtStart) rbDiscountStart.isChecked = true else findViewById<RadioButton>(R.id.rbDiscountEnd).isChecked = true
                etServices.setText(it.services)
                etValidFrom.setText(it.validFrom)
                etValidUntil.setText(it.validUntil ?: "")
                etActionName.setText(it.promotionName ?: "")
                btnToggleActive.text = if (it.isActive) "Deaktivieren" else "Aktivieren"
            }
        }
    }

    private fun isValidDate(dateStr: String): Boolean {
        if (dateStr.length != 10) return false
        val sdf = SimpleDateFormat("dd.MM.yyyy", Locale.GERMAN)
        sdf.isLenient = false
        return try {
            sdf.parse(dateStr)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun saveMembership(asAction: Boolean) {
        val name = etName.text.toString().trim()
        val price = etPrice.text.toString().toDoubleOrNull() ?: 0.0
        val starterPrice = etStarterPrice.text.toString().toDoubleOrNull() ?: 0.0
        val duration = etDuration.text.toString().toIntOrNull() ?: 0
        val discMonths = etDiscountMonths.text.toString().toIntOrNull() ?: 0
        val discPrice = etDiscountPrice.text.toString().toDoubleOrNull() ?: 0.0
        val services = etServices.text.toString()
        val validFrom = etValidFrom.text.toString()
        val validUntil = etValidUntil.text.toString().replace("D", "").replace("M", "").replace("Y", "").replace(".", "").let {
            if (it.isEmpty()) null else etValidUntil.text.toString()
        }
        val actionName = etActionName.text.toString().ifEmpty { null }

        if (name.isEmpty() || price <= 0.0 || duration < 1 || !isValidDate(validFrom)) {
            Toast.makeText(this, "Bitte alle Pflichtfelder korrekt ausfüllen (Datum: TT.MM.JJJJ)", Toast.LENGTH_SHORT).show()
            return
        }

        if (validUntil != null && !isValidDate(validUntil)) {
            Toast.makeText(this, "Ungültiges 'Gültig bis' Datum", Toast.LENGTH_SHORT).show()
            return
        }

        if (asAction && (validUntil == null || actionName == null)) {
            Toast.makeText(this, "Für eine Aktion sind 'Gültig bis' and 'Aktionname' zwingend erforderlich", Toast.LENGTH_SHORT).show()
            return
        }

        lifecycleScope.launch {
            val existingWithName = db.membershipDao().getMembershipByName(name)
            if (existingWithName != null && (membershipId == -1 || (membershipId != -1 && existingWithName.id != membershipId && !asAction))) {
                Toast.makeText(this@EditMembershipActivity, "Ein Vertrag mit diesem Namen existiert bereits.", Toast.LENGTH_SHORT).show()
                return@launch
            }

            val maxIndex = db.membershipDao().getMaxOrderIndex() ?: 0
            val newMembership = MembershipEntity(
                id = if (membershipId == -1 || asAction) 0 else membershipId,
                name = name,
                price = price,
                starterPackagePrice = starterPrice,
                minDuration = duration,
                discountedMonthsCount = if (duration > 1) discMonths else 0,
                discountedPrice = if (duration > 1) discPrice else 0.0,
                isDiscountAtStart = rbDiscountStart.isChecked,
                services = services,
                validFrom = validFrom,
                validUntil = validUntil,
                promotionName = actionName,
                orderIndex = if (asAction) maxIndex + 1 else (existingMembership?.orderIndex ?: (maxIndex + 1)),
                isActive = existingMembership?.isActive ?: true
            )

            // 1. Lokal in SQLite sichern
            if (membershipId == -1 || asAction) {
                db.membershipDao().insertMembership(newMembership)
            } else {
                db.membershipDao().updateMembership(newMembership)
            }

            // 2. NEU: Hochladen zu Firebase Firestore in eine zentrale 'memberships'-Collection
            // Hier wird das kritische Feld 'contractDurationMonths' als echte Number übergeben!
            val firebaseData = mapOf(
                "membershipTier" to name,
                "membershipPrice" to price,
                "starterPackagePrice" to starterPrice,
                "contractDurationMonths" to duration,
                "discountedMonthsCount" to if (duration > 1) discMonths else 0,
                "discountedPrice" to if (duration > 1) discPrice else 0.0,
                "isDiscountAtStart" to rbDiscountStart.isChecked,
                "Service" to services, // Changed field name to "Service"
                "validFrom" to validFrom,
                "validUntil" to validUntil,
                "promotionName" to actionName,
                "isActive" to (existingMembership?.isActive ?: true)
            )

            try {
                // Nutzt den Vertragsnamen als eindeutige Dokumenten-ID
                FirebaseFirestore.getInstance()
                    .collection("memberships")
                    .document(name)
                    .set(firebaseData)
                    .await()

                Toast.makeText(this@EditMembershipActivity, "Erfolgreich lokal und in Firebase gespeichert!", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this@EditMembershipActivity, "Lokal gespeichert, aber Firebase-Fehler: ${e.message}", Toast.LENGTH_LONG).show()
            }

            finish()
        }
    }
}