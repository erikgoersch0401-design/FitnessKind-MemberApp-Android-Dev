package com.example.fitnesskindv6

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.util.TypedValue
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.util.*

class ContestActivity : AppCompatActivity() {

    private var currentStep = 0
    private var luckyNumber: Int? = null
    private var userIdentifier: String = ""
    private var isMember = false
    private var currentUser: User? = null

    private lateinit var tvStepTitle: TextView
    private lateinit var layoutStep0: View
    private lateinit var layoutStep1: View
    private lateinit var layoutStep2: View
    private lateinit var layoutStep3: View
    private lateinit var layoutConfirmAction: View
    private lateinit var layoutWheelArea: View

    private lateinit var etLuckyNumber: EditText
    private lateinit var etName: EditText
    private lateinit var etEmail: EditText
    private lateinit var etPhone: EditText
    private lateinit var layoutContactPermissions: View
    private lateinit var cbWhatsapp: CheckBox
    private lateinit var cbSms: CheckBox

    private lateinit var btnNextStep: Button
    private lateinit var btnPrevStep: Button
    private lateinit var btnBack: ImageButton
    private lateinit var btnCancel: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_contest)

        initViews()
        setupListeners()
        updateStepUI()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (layoutWheelArea.visibility == View.VISIBLE && !btnBack.isEnabled) {
                    // Während der Generierung (Rad dreht sich) ist Zurück gesperrt
                    return
                }

                if (layoutWheelArea.visibility == View.VISIBLE && btnBack.isEnabled) {
                    // Nach der Generierung, aber vor dem Einlösen, darf man zurück/abbrechen
                    // (Teilnahme wird dann nicht gewertet)
                    finish()
                    return
                }

                if (currentStep > 1) {
                    goToPrevStep()
                } else if (currentStep == 1 && isMember) {
                    finish()
                } else if (currentStep == 1) {
                    currentStep = 0
                    updateStepUI()
                } else {
                    finish()
                }
            }
        })
    }

    override fun onResume() {
        super.onResume()
        checkParticipation()
    }

    private fun checkParticipation() {
        lifecycleScope.launch {
            val db = AppDatabase.getDatabase(this@ContestActivity)
            currentUser = db.userDao().getCurrentUser()
            
            if (currentUser != null && !currentUser!!.isGuest) {
                isMember = true
                userIdentifier = currentUser!!.uid
                etName.setText(currentUser!!.view_username)
                if (currentStep == 0) {
                    currentStep = 1
                }
            } else {
                isMember = false
                userIdentifier = GuestManager.getOrCreateIdentifier(this@ContestActivity)
            }

            // Check if already participated in the current contest
            val existingEntry = db.contestDao().getEntryByIdentifierAndCategory(userIdentifier, "Your Luckynumber-Voucher")
            if (existingEntry != null) {
                Toast.makeText(this@ContestActivity, "Bereits Teilgenommen, warte auf das nächste Gewinnspiel", Toast.LENGTH_LONG).show()
                finish()
                return@launch
            }

            updateStepUI()
        }
    }

    private fun initViews() {
        btnBack = findViewById(R.id.btnBack)
        btnCancel = findViewById(R.id.btnCancel)
        tvStepTitle = findViewById(R.id.tvStepTitle)
        layoutStep0 = findViewById(R.id.layoutStep0)
        layoutStep1 = findViewById(R.id.layoutStep1)
        layoutStep2 = findViewById(R.id.layoutStep2)
        layoutStep3 = findViewById(R.id.layoutStep3)

        layoutConfirmAction = findViewById(R.id.layoutConfirmAction)
        layoutWheelArea = findViewById(R.id.layoutWheelArea)

        etLuckyNumber = findViewById(R.id.etLuckyNumber)
        etName = findViewById(R.id.etName)
        etEmail = findViewById(R.id.etEmail)
        etPhone = findViewById(R.id.etPhone)
        layoutContactPermissions = findViewById(R.id.layoutContactPermissions)
        cbWhatsapp = findViewById(R.id.cbWhatsapp)
        cbSms = findViewById(R.id.cbSms)

        btnNextStep = findViewById(R.id.btnNextStep)
        btnPrevStep = findViewById(R.id.btnPrevStep)
    }

    private fun setupListeners() {
        btnBack.setOnClickListener { 
            if (currentStep > 1) {
                goToPrevStep()
            } else if (currentStep == 1 && isMember) {
                finish()
            } else if (currentStep == 1) {
                currentStep = 0
                updateStepUI()
            } else {
                finish()
            }
        }
        btnCancel.setOnClickListener { finish() }

        findViewById<Button>(R.id.btnConfirmLuckyNumber).setOnClickListener {
            validateLuckyNumber()
        }

        findViewById<Button>(R.id.btnHasProfile).setOnClickListener {
            val intent = Intent(this, LoginFormActivity::class.java)
            intent.putExtra("FROM_CONTEST", true)
            startActivity(intent)
        }

        findViewById<Button>(R.id.btnNoProfile).setOnClickListener {
            goToNextStep()
        }

        findViewById<Button>(R.id.btnFinalConfirm).setOnClickListener {
            layoutConfirmAction.visibility = View.GONE
            layoutWheelArea.visibility = View.VISIBLE
            // Disable back button and navigation once wheel starts
            btnPrevStep.visibility = View.GONE
            startWheelSpin()
        }

        btnNextStep.setOnClickListener {
            if (currentStep == 2) {
                validateContactInfo()
            } else {
                goToNextStep()
            }
        }

        btnPrevStep.setOnClickListener {
            goToPrevStep()
        }

        etPhone.addTextChangedListener {
            layoutContactPermissions.visibility = if (it.isNullOrEmpty()) View.GONE else View.VISIBLE
        }
    }

    private fun validateLuckyNumber() {
        val input = etLuckyNumber.text.toString()
        val num = input.toIntOrNull()
        if (num != null && num in 1..100) {
            luckyNumber = num
            Toast.makeText(this, "Glückszahl $num gespeichert!", Toast.LENGTH_SHORT).show()
            goToNextStep()
        } else {
            Toast.makeText(this, "Zahl nicht möglich. Bitte wähle 1-100", Toast.LENGTH_SHORT).show()
        }
    }

    private fun validateContactInfo() {
        val name = etName.text.toString().trim()
        val email = etEmail.text.toString().trim()
        val phone = etPhone.text.toString().trim()

        if (name.isEmpty()) {
            Toast.makeText(this, "Bitte gib deinen Namen an", Toast.LENGTH_SHORT).show()
            return
        }

        // Name validation: Letters, Umlauts and hyphens
        val nameRegex = "^[a-zA-ZäöüÄÖÜß\\s-]+$".toRegex()
        if (!name.matches(nameRegex)) {
            Toast.makeText(this, "Name enthält ungültige Zeichen", Toast.LENGTH_SHORT).show()
            return
        }

        if (email.isEmpty() && phone.isEmpty()) {
            Toast.makeText(this, "Bitte gib Email oder Telefonnummer an", Toast.LENGTH_SHORT).show()
            return
        }

        if (email.isNotEmpty()) {
            if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                Toast.makeText(this, "Bitte gib eine gültige Email-Adresse an", Toast.LENGTH_SHORT).show()
                return
            }
        }

        if (phone.isNotEmpty()) {
            if (!cbWhatsapp.isChecked && !cbSms.isChecked) {
                Toast.makeText(this, "Bitte wähle mindestens einen Kontaktweg (WhatsApp/SMS)", Toast.LENGTH_SHORT).show()
                return
            }
        }

        goToNextStep()
    }

    private fun goToNextStep() {
        if (currentStep < 3) {
            currentStep++
            
            // Member skips Step 2 (Contact Info) because we already have their data
            if (isMember && currentStep == 2) {
                currentStep++
            }
            
            updateStepUI()
        }
    }

    private fun goToPrevStep() {
        if (currentStep > 1) {
            currentStep--
            
            // Member skips Step 2 (Contact Info) backwards
            if (isMember && currentStep == 2) {
                currentStep--
            }
            
            // Member cannot go back to Step 0
            if (isMember && currentStep <= 0) {
                currentStep = 1
            }

            updateStepUI()
        }
    }

    private fun updateStepUI() {
        val totalSteps = if (isMember) 2 else 3
        val displayStep = if (isMember) {
            if (currentStep == 3) 2 else 1
        } else {
            currentStep
        }

        if (currentStep == 0) {
            tvStepTitle.text = "Gewinnspiel"
        } else {
            tvStepTitle.text = "Schritt $displayStep / $totalSteps"
        }

        layoutStep0.visibility = if (currentStep == 0) View.VISIBLE else View.GONE
        layoutStep1.visibility = if (currentStep == 1) View.VISIBLE else View.GONE
        layoutStep2.visibility = if (currentStep == 2) View.VISIBLE else View.GONE
        layoutStep3.visibility = if (currentStep == 3) View.VISIBLE else View.GONE

        // When entering Step 3, show confirm action first
        if (currentStep == 3) {
            layoutConfirmAction.visibility = View.VISIBLE
            layoutWheelArea.visibility = View.GONE
        }

        btnPrevStep.visibility = if (currentStep in 1..3) View.VISIBLE else View.GONE
        btnNextStep.visibility = if (currentStep == 2) View.VISIBLE else View.GONE // Step 1 uses specific button
        
        // Hide bottom controls in Step 0
        if (currentStep == 0) {
            findViewById<View>(R.id.bottomControl).visibility = View.GONE
        } else {
            findViewById<View>(R.id.bottomControl).visibility = View.VISIBLE
        }
    }

    private fun startWheelSpin() {
        btnBack.isEnabled = false
        btnBack.alpha = 0.5f
        btnCancel.isEnabled = false
        btnCancel.alpha = 0.5f

        val tvWheelNumber = findViewById<TextView>(R.id.tvWheelNumber)
        val tvWheelStatus = findViewById<TextView>(R.id.tvWheelStatus)
        val pbWheel = findViewById<ProgressBar>(R.id.pbWheel)
        val layoutResult = findViewById<View>(R.id.layoutResult)
        val tvResultMessage = findViewById<TextView>(R.id.tvResultMessage)
        val btnRedeem = findViewById<Button>(R.id.btnRedeem)

        var counter = 0
        val totalTicks = 44 // 4.4 seconds / 100ms
        val handler = Handler(Looper.getMainLooper())
        
        val runnable = object : Runnable {
            override fun run() {
                if (counter < totalTicks) {
                    val randomNum = (1..100).random()
                    tvWheelNumber.text = randomNum.toString()
                    counter++
                    handler.postDelayed(this, 100)
                } else {
                    // Result logic
                    pbWheel.visibility = View.GONE
                    tvWheelStatus.text = "Das Rad steht still!"
                    
                    val winProbability = (1..100).random()
                    val isWin = winProbability <= 70
                    
                    val finalNumber = if (isWin) luckyNumber ?: 7 else (1..100).filter { it != luckyNumber }.random()
                    tvWheelNumber.text = finalNumber.toString()

                    val prizeName = when (finalNumber) {
                        12, 66, 67, 78 -> "1 Monat gratis Training"
                        9, 13, 24, 92 -> "2 Wochen gratis Training"
                        else -> "1 Woche gratis Training"
                    }

                    layoutResult.visibility = View.VISIBLE
                    if (finalNumber == luckyNumber) {
                        tvResultMessage.text = "GEWONNEN! Deine Glückszahl $finalNumber wurde getroffen.\nGewinn: $prizeName!"
                    } else {
                        tvResultMessage.text = "Leider kein Treffer. Die Zahl ist $finalNumber.\nDeine Glückszahl war $luckyNumber.\nDu erhälst dennoch einen Trostpreis: $prizeName!"
                    }
                    btnRedeem.visibility = View.VISIBLE

                    // Buttons wieder aktivieren, falls der User doch abbrechen will (Teilnahme dann nicht gewertet)
                    btnBack.isEnabled = true
                    btnBack.alpha = 1.0f
                    btnCancel.isEnabled = true
                    btnCancel.alpha = 1.0f

                    btnRedeem.setOnClickListener {
                        lifecycleScope.launch {
                            val db = AppDatabase.getDatabase(this@ContestActivity)
                            
                            val finalName = if (isMember) currentUser?.view_username ?: "Member" else etName.text.toString().trim()
                            val finalEmail = if (isMember) currentUser?.save_username ?: "" else etEmail.text.toString().trim()

                            val definitiveIdentifier = GuestManager.getOrCreateIdentifier(this@ContestActivity)

                            val entry = ContestEntry(
                                name = finalName,
                                email = finalEmail.ifEmpty { finalName },
                                phone = etPhone.text.toString().trim(),
                                luckyNumber = luckyNumber ?: 0,
                                winningNumber = finalNumber,
                                prizeName = prizeName,
                                identifier = definitiveIdentifier,
                                prizeCategory = "Your Luckynumber-Voucher",
                                isWinner = true,
                                whatsappConsent = cbWhatsapp.isChecked,
                                smsConsent = cbSms.isChecked,
                                isV2 = true
                            )
                            db.contestDao().insertEntry(entry)
                            FirestoreSyncHelper.syncContestEntry(entry)

                            val intent = Intent(this@ContestActivity, VoucherActivity::class.java)
                            startActivity(intent)
                            finish()
                        }
                    }
                }
            }
        }
        handler.post(runnable)
    }
}
