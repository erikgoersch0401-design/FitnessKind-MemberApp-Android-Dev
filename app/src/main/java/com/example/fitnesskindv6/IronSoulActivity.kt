package com.example.fitnesskindv6

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.google.android.material.card.MaterialCardView
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlin.math.abs

/**
 * FitnessKind "Iron Soul" – Freiwilliges Kennenlernen fuer Trainingspartner und Community-Mitglieder.
 *
 * Exklusiv aus der Community erreichbar (oberster Eintrag im nach oben oeffnenden Plus-Menue).
 * Nutzt das bestehende Profil (Foto/BitMe-Anzeige, Biografie live aus Steckbrief),
 * das bestehende Chat-System (DirectChatActivity) und das serverseitige Tageslimit fuer Superlikes.
 */
class IronSoulActivity : AppCompatActivity() {

    private var currentState: IronSoulApiClient.IronSoulStateResponse? = null
    private val deckCards = mutableListOf<IronSoulApiClient.IronSoulCard>()
    private var availableInterests: List<String> = emptyList()
    private var selectedStudioScope: String = "all"
    private var selectedInterest: String = ""
    private var canUndoPass: Boolean = false
    private var isBusy: Boolean = false
    private var activeTab: String = "discover" // "discover" | "matches"
    private var flipJob: Job? = null

    private lateinit var rootContainer: LinearLayout
    private lateinit var bodyContainer: FrameLayout
    private lateinit var tvMatchCountBadge: TextView
    private lateinit var btnTabDiscover: Button
    private lateinit var btnTabMatches: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        buildRootShell()
        loadStateAndDeck()
    }

    override fun onResume() {
        super.onResume()
        if (currentState != null && !isBusy) {
            loadStateAndDeck(silent = true)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        flipJob?.cancel()
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun cardBg(fillHex: String = "#17171D", strokeHex: String = "#2E2E38", radiusDp: Int = 18): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(fillHex))
            cornerRadius = dp(radiusDp).toFloat()
            setStroke(dp(1), Color.parseColor(strokeHex))
        }
    }

    private fun pillBtn(text: String, fillHex: String, textHex: String = "#FFFFFF", strokeHex: String? = null): Button {
        return Button(this).apply {
            this.text = text
            isAllCaps = false
            setTextColor(Color.parseColor(textHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(14), dp(8), dp(14), dp(8))
            minimumHeight = dp(42)
            background = GradientDrawable().apply {
                setColor(Color.parseColor(fillHex))
                cornerRadius = dp(22).toFloat()
                if (strokeHex != null) setStroke(dp(1), Color.parseColor(strokeHex))
            }
        }
    }

    private fun buildRootShell() {
        rootContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0C0C10"))
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        // Top Bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(12), dp(10), dp(10))
            setBackgroundColor(Color.parseColor("#121218"))
        }

        val btnBack = ImageButton(this).apply {
            setImageResource(R.drawable.ic_arrow_back)
            setColorFilter(Color.WHITE)
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = "Zurück zur Community"
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
            setOnClickListener { finish() }
        }
        topBar.addView(btnBack)

        val titleWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val ivEmblem = ImageView(this).apply {
            setImageResource(R.drawable.ic_iron_soul)
            setColorFilter(Color.parseColor("#FF0000"))
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(6) }
            contentDescription = null
        }
        val tvTitle = TextView(this).apply {
            text = "Iron Soul"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.DEFAULT_BOLD
        }
        titleRow.addView(ivEmblem)
        titleRow.addView(tvTitle)
        val tvSub = TextView(this).apply {
            text = "Trainingspartner & Community kennenlernen"
            setTextColor(Color.parseColor("#A5A5B4"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }
        titleWrap.addView(titleRow)
        titleWrap.addView(tvSub)
        topBar.addView(titleWrap)

        val btnSettings = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_preferences)
            setColorFilter(Color.WHITE)
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = "Iron Soul Einstellungen"
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
            setOnClickListener { showSettingsDialog() }
        }
        topBar.addView(btnSettings)
        rootContainer.addView(topBar)

        // Red divider
        rootContainer.addView(View(this).apply {
            setBackgroundColor(Color.parseColor("#FF0000"))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2))
        })

        // Sub-Tabs: Entdecken | Matches (X)
        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(14), dp(8), dp(14), dp(6))
            gravity = Gravity.CENTER_VERTICAL
        }
        btnTabDiscover = pillBtn("Entdecken", "#FF0000", "#FFFFFF").apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(6) }
            setOnClickListener {
                activeTab = "discover"
                renderCurrentView()
            }
        }
        btnTabMatches = pillBtn("Matches (0)", "#1D1D25", "#D0D0DC", "#323240").apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginStart = dp(6) }
            setOnClickListener {
                activeTab = "matches"
                renderCurrentView()
            }
        }
        tvMatchCountBadge = TextView(this).apply { visibility = View.GONE }
        tabRow.addView(btnTabDiscover)
        tabRow.addView(btnTabMatches)
        rootContainer.addView(tabRow)

        bodyContainer = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        rootContainer.addView(bodyContainer)
        setContentView(rootContainer)
    }

    private fun updateTabButtons() {
        val mCount = currentState?.matches?.size ?: 0
        btnTabMatches.text = "Matches ($mCount)"
        if (activeTab == "discover") {
            btnTabDiscover.background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF0000"))
                cornerRadius = dp(20).toFloat()
            }
            btnTabDiscover.setTextColor(Color.WHITE)
            btnTabMatches.background = GradientDrawable().apply {
                setColor(Color.parseColor("#1D1D25"))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.parseColor("#323240"))
            }
            btnTabMatches.setTextColor(Color.parseColor("#D0D0DC"))
        } else {
            btnTabMatches.background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF0000"))
                cornerRadius = dp(20).toFloat()
            }
            btnTabMatches.setTextColor(Color.WHITE)
            btnTabDiscover.background = GradientDrawable().apply {
                setColor(Color.parseColor("#1D1D25"))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.parseColor("#323240"))
            }
            btnTabDiscover.setTextColor(Color.parseColor("#D0D0DC"))
        }
    }

    private fun showLoading(msg: String = "Iron Soul wird geladen...") {
        flipJob?.cancel()
        bodyContainer.removeAllViews()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        box.addView(ProgressBar(this))
        box.addView(TextView(this).apply {
            text = msg
            setTextColor(Color.parseColor("#D0D0DC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(0, dp(12), 0, 0)
        })
        bodyContainer.addView(box)
    }

    private fun showErrorView(message: String, nextStep: String = "Bitte erneut versuchen.") {
        flipJob?.cancel()
        bodyContainer.removeAllViews()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = cardBg("#1B1216", "#FF3B30", 16)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        card.addView(TextView(this).apply {
            text = "Hinweis"
            setTextColor(Color.parseColor("#FF6B6B"))
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        })
        card.addView(TextView(this).apply {
            text = message
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(0, dp(8), 0, dp(6))
        })
        if (nextStep.isNotBlank()) {
            card.addView(TextView(this).apply {
                text = nextStep
                setTextColor(Color.parseColor("#B8B8C8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setPadding(0, 0, 0, dp(12))
            })
        }
        card.addView(pillBtn("Erneut laden", "#FF0000").apply {
            setOnClickListener { loadStateAndDeck() }
        })
        box.addView(card)
        bodyContainer.addView(box)
    }

    private fun loadStateAndDeck(silent: Boolean = false) {
        if (!silent) showLoading()
        isBusy = true
        lifecycleScope.launch {
            try {
                val st = IronSoulApiClient.fetchState()
                currentState = st
                if (!st.ok) {
                    isBusy = false
                    showErrorView(st.errorGerman.ifBlank { "Iron Soul Status konnte nicht geladen werden." })
                    return@launch
                }
                val prof = st.profile
                if (prof != null) {
                    selectedStudioScope = prof.filterStudioScope
                    canUndoPass = prof.canUndoPass
                }
                if (st.enabled && st.eligible && prof?.active == true && !prof.paused && !prof.suspended) {
                    val deck = IronSoulApiClient.fetchDeck(selectedStudioScope, selectedInterest)
                    if (deck.ok) {
                        deckCards.clear()
                        deckCards.addAll(deck.cards)
                        availableInterests = deck.availableInterests
                        canUndoPass = deck.canUndoPass
                    }
                }
                isBusy = false
                renderCurrentView()
            } catch (e: Exception) {
                isBusy = false
                showErrorView("Verbindungsfehler beim Laden von Iron Soul: ${e.localizedMessage ?: "Unbekannter Fehler"}")
            }
        }
    }

    private fun reloadDeckOnly() {
        isBusy = true
        showLoading("Karten werden aktualisiert...")
        lifecycleScope.launch {
            try {
                val deck = IronSoulApiClient.fetchDeck(selectedStudioScope, selectedInterest)
                isBusy = false
                if (!deck.ok) {
                    showErrorView(deck.errorGerman)
                    return@launch
                }
                deckCards.clear()
                deckCards.addAll(deck.cards)
                availableInterests = deck.availableInterests
                canUndoPass = deck.canUndoPass
                renderCurrentView()
            } catch (e: Exception) {
                isBusy = false
                showErrorView("Karten konnten nicht geladen werden: ${e.localizedMessage ?: "Fehler"}")
            }
        }
    }

    private fun renderCurrentView() {
        flipJob?.cancel()
        updateTabButtons()
        val st = currentState ?: run {
            showLoading()
            return
        }
        if (!st.enabled) {
            showErrorView(
                "Iron Soul ist derzeit im Studio Manager deaktiviert.",
                "Sobald dein Studio Iron Soul wieder freischaltet, kannst du hier teilnehmen."
            )
            return
        }
        if (!st.eligible) {
            showErrorView(
                st.eligibilityReasonGerman.ifBlank { "Dein Konto ist aktuell nicht für Iron Soul freigeschaltet." },
                "Iron Soul steht ausschließlich Mitgliedern und Interessenten ab 18 Jahren zur Verfügung."
            )
            return
        }
        val prof = st.profile
        if (prof?.suspended == true) {
            showErrorView(
                "Deine Iron-Soul-Karte wurde durch die Studio-Moderation gesperrt.",
                prof.suspendedReason.ifBlank { "Bitte wende dich bei Rückfragen an den Kundenservice." }
            )
            return
        }
        if (prof == null || !prof.active) {
            renderOptInScreen(st)
            return
        }
        if (activeTab == "matches") {
            renderMatchesScreen(st)
        } else {
            renderDiscoverScreen(st)
        }
    }

    private fun renderOptInScreen(st: IronSoulApiClient.IronSoulStateResponse) {
        bodyContainer.removeAllViews()
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(28))
        }

        val infoCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = cardBg("#16161E", "#FF0000", 18)
        }
        infoCard.addView(TextView(this).apply {
            text = "Willkommen bei Iron Soul"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.DEFAULT_BOLD
        })
        infoCard.addView(TextView(this).apply {
            text = "Lerne Trainingspartner und andere FitnessKind-Mitglieder ab 18 freiwillig kennen.\n\n" +
                "• Deine Teilnahme ist vollständig freiwillig – niemand wird automatisch angezeigt.\n" +
                "• Sichtbar sind nur dein bestehendes Foto/BitMe, Name, Studio, Interessen und deine Steckbrief-Biografie.\n" +
                "• Social-Media-Konten bleiben vor einem Match ausgeblendet.\n" +
                "• Geschrieben wird erst nach gegenseitigem Match über den bestehenden FitnessKind-Chat.\n" +
                "• Du kannst jederzeit pausieren (sofort unsichtbar) oder komplett austreten."
            setTextColor(Color.parseColor("#DCDCE6"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setLineSpacing(dp(2).toFloat(), 1.12f)
            setPadding(0, dp(10), 0, dp(12))
        })

        // Live-Bio-Status aus Steckbrief
        val bioBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = cardBg(if (st.hasValidBio) "#122117" else "#261414", if (st.hasValidBio) "#2E7D32" else "#FF3B30", 12)
        }
        bioBox.addView(TextView(this).apply {
            text = if (st.hasValidBio) "Biografie aus deinem Steckbrief (Live)" else "Biografie im Steckbrief fehlt noch"
            setTextColor(if (st.hasValidBio) Color.parseColor("#81C784") else Color.parseColor("#FF8A80"))
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        })
        bioBox.addView(TextView(this).apply {
            text = if (st.hasValidBio) st.liveBio else "Bitte trage zuerst eine kurze Biografie (mind. 5 Zeichen) in deinem Steckbrief ein. Iron Soul übernimmt sie automatisch live."
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(4), 0, dp(8))
        })
        bioBox.addView(pillBtn(
            if (st.hasValidBio) "Steckbrief bearbeiten" else "Jetzt Steckbrief öffnen",
            if (st.hasValidBio) "#262632" else "#FF0000"
        ).apply {
            setOnClickListener {
                startActivity(Intent(this@IronSoulActivity, ProfileActivity::class.java))
            }
        })
        infoCard.addView(bioBox)

        val cbConsent = CheckBox(this).apply {
            text = "Ich möchte freiwillig an Iron Soul teilnehmen und bin einverstanden, dass meine Community-Karte anderen Teilnehmern ab 18 angezeigt wird."
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(6), dp(14), dp(4), dp(6))
        }
        infoCard.addView(cbConsent)

        var cbAge18: CheckBox? = null
        if (st.ageVerificationMode == "self_confirm_required") {
            cbAge18 = CheckBox(this).apply {
                text = "Ich bestätige verbindlich, dass ich mindestens 18 Jahre alt bin."
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(dp(6), dp(6), dp(4), dp(8))
            }
            infoCard.addView(cbAge18)
        } else {
            infoCard.addView(TextView(this).apply {
                text = "Altersprüfung (18+) über dein gespeichertes Geburtsdatum bestätigt."
                setTextColor(Color.parseColor("#81C784"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(0, dp(6), 0, dp(8))
            })
        }

        val btnActivate = pillBtn("Iron Soul freiwillig aktivieren", "#FF0000").apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply { topMargin = dp(10) }
            isEnabled = st.hasValidBio
            alpha = if (st.hasValidBio) 1f else 0.45f
            setOnClickListener {
                if (!cbConsent.isChecked) {
                    Toast.makeText(this@IronSoulActivity, "Bitte bestätige zuerst deine freiwillige Teilnahme.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val ageOk = cbAge18?.isChecked ?: true
                if (!ageOk) {
                    Toast.makeText(this@IronSoulActivity, "Bitte bestätige, dass du mindestens 18 Jahre alt bist.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                isBusy = true
                showLoading("Iron Soul wird aktiviert...")
                lifecycleScope.launch {
                    try {
                        val res = IronSoulApiClient.optIn(true, ageOk, selectedStudioScope)
                        isBusy = false
                        if (!res.ok) {
                            Toast.makeText(this@IronSoulActivity, res.errorGerman, Toast.LENGTH_LONG).show()
                            loadStateAndDeck()
                        } else {
                            currentState = res
                            reloadDeckOnly()
                        }
                    } catch (e: Exception) {
                        isBusy = false
                        showErrorView("Aktivierung fehlgeschlagen: ${e.localizedMessage ?: "Fehler"}")
                    }
                }
            }
        }
        infoCard.addView(btnActivate)

        col.addView(infoCard)
        scroll.addView(col)
        bodyContainer.addView(scroll)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun renderDiscoverScreen(st: IronSoulApiClient.IronSoulStateResponse) {
        bodyContainer.removeAllViews()
        val prof = st.profile!!

        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(4), dp(14), dp(12))
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        // Filter & Superlike-Status-Zeile
        val filterScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val filterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2), 0, dp(6))
        }
        val btnAllStudios = pillBtn(
            "Alle Studios",
            if (selectedStudioScope == "all") "#FF0000" else "#1D1D26",
            "#FFFFFF",
            if (selectedStudioScope == "all") null else "#323240"
        ).apply {
            minimumHeight = dp(34)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)).apply { marginEnd = dp(6) }
            setOnClickListener {
                if (selectedStudioScope != "all") {
                    selectedStudioScope = "all"
                    lifecycleScope.launch { IronSoulApiClient.updateSettings(studioScope = "all") }
                    reloadDeckOnly()
                }
            }
        }
        val btnOwnStudio = pillBtn(
            "Mein Studio",
            if (selectedStudioScope == "own") "#FF0000" else "#1D1D26",
            "#FFFFFF",
            if (selectedStudioScope == "own") null else "#323240"
        ).apply {
            minimumHeight = dp(34)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)).apply { marginEnd = dp(6) }
            setOnClickListener {
                if (selectedStudioScope != "own") {
                    selectedStudioScope = "own"
                    lifecycleScope.launch { IronSoulApiClient.updateSettings(studioScope = "own") }
                    reloadDeckOnly()
                }
            }
        }
        filterRow.addView(btnAllStudios)
        filterRow.addView(btnOwnStudio)

        if (availableInterests.isNotEmpty()) {
            val btnInterestFilter = pillBtn(
                if (selectedInterest.isBlank()) "Interesse: Alle" else "Interesse: $selectedInterest",
                if (selectedInterest.isBlank()) "#1D1D26" else "#2A161A",
                "#FFFFFF",
                if (selectedInterest.isBlank()) "#323240" else "#FF0000"
            ).apply {
                minimumHeight = dp(34)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34))
                setOnClickListener { showInterestPicker() }
            }
            filterRow.addView(btnInterestFilter)
        }
        filterScroll.addView(filterRow)
        wrap.addView(filterScroll)

        // Superlike Quota Info mit Quelle + Zeitpunkt (Europe/Berlin)
        val q = st.quota
        val quotaLine = TextView(this).apply {
            text = if (q != null) {
                "Superlikes heute: ${q.remaining} von ${q.limit} frei · Quelle: ${q.source} · Stand: ${q.checkedAtBerlin}"
            } else {
                "Superlike-Tageslimit wird serverseitig geprüft."
            }
            setTextColor(Color.parseColor("#A8A8B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dp(2), 0, dp(2), dp(6))
        }
        wrap.addView(quotaLine)

        // Pausiert-Zustand
        if (prof.paused) {
            val pauseCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(20), dp(24), dp(20), dp(24))
                background = cardBg("#181822", "#3A3A4A", 18)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            }
            pauseCard.addView(TextView(this).apply {
                text = "Iron Soul ist pausiert"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
                typeface = Typeface.DEFAULT_BOLD
            })
            pauseCard.addView(TextView(this).apply {
                text = "Deine Karte ist derzeit unsichtbar. Bestehende Matches, Freundschaften und Chats bleiben erhalten."
                setTextColor(Color.parseColor("#C8C8D6"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, dp(16))
            })
            pauseCard.addView(pillBtn("Wieder sichtbar machen", "#FF0000").apply {
                setOnClickListener { togglePause(false) }
            })
            wrap.addView(pauseCard)
            bodyContainer.addView(wrap)
            return
        }

        // Ehrlicher Leerzustand (KEINE Fake-Profile!)
        if (deckCards.isEmpty()) {
            val emptyCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(22), dp(26), dp(22), dp(26))
                background = cardBg("#15151C", "#2C2C38", 18)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            }
            emptyCard.addView(ImageView(this).apply {
                setImageResource(R.drawable.ic_iron_soul)
                setColorFilter(Color.parseColor("#FF0000"))
                layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
                contentDescription = null
            })
            emptyCard.addView(TextView(this).apply {
                text = "Aktuell keine weiteren Profile verfügbar"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, dp(6))
            })
            emptyCard.addView(TextView(this).apply {
                text = "Es gibt derzeit keine weiteren passenden, freiwillig aktivierten Profile für deine Filter. Wir zeigen niemals erfundene Beispiel-Karten."
                setTextColor(Color.parseColor("#B6B6C6"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(16))
            })
            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            if (canUndoPass) {
                btnRow.addView(pillBtn("Letztes Rückgängig", "#262634", "#FFFFFF", "#444458").apply {
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42)).apply { marginEnd = dp(8) }
                    setOnClickListener { performUndoPass() }
                })
            }
            btnRow.addView(pillBtn("Aktualisieren", "#FF0000").apply {
                setOnClickListener { reloadDeckOnly() }
            })
            emptyCard.addView(btnRow)
            wrap.addView(emptyCard)
            bodyContainer.addView(wrap)
            return
        }

        // Aktive Karte (oberste Karte im Stapel)
        val cardData = deckCards.first()
        val cardFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                bottomMargin = dp(10)
            }
        }

        val swipeCard = MaterialCardView(this).apply {
            radius = dp(22).toFloat()
            cardElevation = dp(6).toFloat()
            setCardBackgroundColor(Color.parseColor("#16161E"))
            strokeColor = Color.parseColor("#323242")
            strokeWidth = dp(1)
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        val cardInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        // Bildbereich (Foto / BitMe / Abwechselnd) + Sicherheits-Menue oben rechts + Swipe-Badge
        val mediaWrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.15f)
            setBackgroundColor(Color.parseColor("#101016"))
        }

        val ivCardMedia = ImageView(this).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "Profilbild von ${cardData.displayName}"
        }
        val tvInitialsFallback = TextView(this).apply {
            text = cardData.displayName.take(2).uppercase()
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 44f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#2A1216"), Color.parseColor("#14141D"))
            )
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            visibility = View.GONE
        }
        mediaWrap.addView(tvInitialsFallback)
        mediaWrap.addView(ivCardMedia)
        bindCardMedia(cardData, ivCardMedia, tvInitialsFallback)

        // Swipe-Richtungs-Indikator (live beim Ziehen)
        val tvSwipeBadge = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(14), dp(6), dp(14), dp(6))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.TOP or Gravity.START
                setMargins(dp(14), dp(14), 0, 0)
            }
        }
        mediaWrap.addView(tvSwipeBadge)

        // Sicherheits-Knopf (Melden / Blockieren direkt an der Karte!)
        val btnCardMore = Button(this).apply {
            text = "Melden / Blockieren"
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(4), dp(10), dp(4))
            minimumHeight = dp(32)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#B8000000"))
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.parseColor("#55FFFFFF"))
            }
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)).apply {
                gravity = Gravity.TOP or Gravity.END
                setMargins(0, dp(12), dp(12), 0)
            }
            setOnClickListener { showCardSafetyDialog(cardData) }
        }
        mediaWrap.addView(btnCardMore)
        cardInner.addView(mediaWrap)

        // Text- & Live-Bio-Bereich (scrollbar, niemals abgeschnitten!)
        val infoScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.85f)
        }
        val infoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(14))
        }
        val nameWithAge = if (cardData.age != null) "${cardData.displayName}, ${cardData.age}" else cardData.displayName
        infoCol.addView(TextView(this).apply {
            text = nameWithAge
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
            typeface = Typeface.DEFAULT_BOLD
        })
        if (cardData.studio.isNotBlank()) {
            infoCol.addView(TextView(this).apply {
                text = "Studio: ${cardData.studio}"
                setTextColor(Color.parseColor("#FF6B6B"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, dp(2), 0, dp(6))
            })
        }
        if (cardData.interests.isNotEmpty()) {
            val chipsScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
            val chipsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            cardData.interests.forEach { tag ->
                chipsRow.addView(TextView(this).apply {
                    text = tag
                    setTextColor(Color.parseColor("#ECECF5"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setPadding(dp(10), dp(4), dp(10), dp(4))
                    background = cardBg("#252532", "#3A3A4D", 14)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        marginEnd = dp(6)
                    }
                })
            }
            chipsScroll.addView(chipsRow)
            infoCol.addView(chipsScroll)
        }
        infoCol.addView(TextView(this).apply {
            text = "Biografie (Steckbrief)"
            setTextColor(Color.parseColor("#9A9AAA"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(8), 0, dp(3))
        })
        infoCol.addView(TextView(this).apply {
            text = cardData.bio
            setTextColor(Color.parseColor("#F0F0F5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setLineSpacing(dp(2).toFloat(), 1.12f)
        })
        infoScroll.addView(infoCol)
        cardInner.addView(infoScroll)
        swipeCard.addView(cardInner)

        // Touch-Drag-Geste: Links (Passt nicht), Rechts (Passt), Hoch (Superlike)
        var startX = 0f
        var startY = 0f
        mediaWrap.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = ev.rawX
                    startY = ev.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - startX
                    val dy = ev.rawY - startY
                    swipeCard.translationX = dx
                    swipeCard.translationY = dy * 0.65f
                    swipeCard.rotation = (dx / 28f).coerceIn(-16f, 16f)
                    when {
                        dy < -dp(65) && abs(dy) > abs(dx) -> {
                            tvSwipeBadge.visibility = View.VISIBLE
                            tvSwipeBadge.text = "SUPERLIKE"
                            tvSwipeBadge.setTextColor(Color.WHITE)
                            tvSwipeBadge.background = cardBg("#CC1D6FE2", "#63A4FF", 12)
                        }
                        dx > dp(55) -> {
                            tvSwipeBadge.visibility = View.VISIBLE
                            tvSwipeBadge.text = "PASST"
                            tvSwipeBadge.setTextColor(Color.WHITE)
                            tvSwipeBadge.background = cardBg("#CC1E8E3E", "#52D17A", 12)
                        }
                        dx < -dp(55) -> {
                            tvSwipeBadge.visibility = View.VISIBLE
                            tvSwipeBadge.text = "PASST NICHT"
                            tvSwipeBadge.setTextColor(Color.WHITE)
                            tvSwipeBadge.background = cardBg("#CCC62828", "#FF6B6B", 12)
                        }
                        else -> tvSwipeBadge.visibility = View.GONE
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val dx = ev.rawX - startX
                    val dy = ev.rawY - startY
                    val threshX = dp(95).toFloat()
                    val threshY = dp(95).toFloat()
                    when {
                        dy < -threshY && abs(dy) > abs(dx) -> performSwipe(cardData, "superlike")
                        dx > threshX -> performSwipe(cardData, "like")
                        dx < -threshX -> performSwipe(cardData, "pass")
                        else -> {
                            tvSwipeBadge.visibility = View.GONE
                            swipeCard.animate().translationX(0f).translationY(0f).rotation(0f).setDuration(180).start()
                        }
                    }
                    true
                }
                else -> false
            }
        }

        cardFrame.addView(swipeCard)
        wrap.addView(cardFrame)

        // Barrierefreie, klar beschriftete Aktions-Knoepfe (Links / Rueckgaengig / Superlike / Rechts)
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val btnUndo = pillBtn("Zurück", "#22222C", "#FFFFFF", "#3B3B4C").apply {
            contentDescription = "Letzten Links-Swipe rückgängig machen"
            isEnabled = canUndoPass
            alpha = if (canUndoPass) 1f else 0.35f
            layoutParams = LinearLayout.LayoutParams(0, dp(46), 0.8f).apply { marginEnd = dp(5) }
            setOnClickListener { performUndoPass() }
        }
        val btnPass = pillBtn("Passt nicht", "#2E1518", "#FF8A80", "#C62828").apply {
            contentDescription = "Passt nicht (Links)"
            layoutParams = LinearLayout.LayoutParams(0, dp(46), 1.05f).apply { marginEnd = dp(5) }
            setOnClickListener { performSwipe(cardData, "pass") }
        }
        val btnSuper = pillBtn("Superlike", "#14294A", "#90CAF9", "#2979FF").apply {
            contentDescription = "Superlike senden (Wischen nach oben)"
            layoutParams = LinearLayout.LayoutParams(0, dp(46), 1.0f).apply { marginEnd = dp(5) }
            setOnClickListener { performSwipe(cardData, "superlike") }
        }
        val btnLike = pillBtn("Passt", "#14301E", "#A5D6A7", "#2E7D32").apply {
            contentDescription = "Passt (Rechts)"
            layoutParams = LinearLayout.LayoutParams(0, dp(46), 0.95f)
            setOnClickListener { performSwipe(cardData, "like") }
        }
        actionRow.addView(btnUndo)
        actionRow.addView(btnPass)
        actionRow.addView(btnSuper)
        actionRow.addView(btnLike)
        wrap.addView(actionRow)

        bodyContainer.addView(wrap)
    }

    private fun bindCardMedia(card: IronSoulApiClient.IronSoulCard, iv: ImageView, fallback: TextView) {
        flipJob?.cancel()
        val hasPhoto = card.profilePicUrl.isNotBlank() && card.profilePicUrl != "default"
        val hasBitMe = card.bitMeImageUrl.isNotBlank()

        fun showUrl(url: String) {
            fallback.visibility = View.GONE
            iv.visibility = View.VISIBLE
            Glide.with(this).load(url).centerCrop().into(iv)
        }

        when {
            card.profileDisplayMode == "flip" && hasPhoto && hasBitMe -> {
                showUrl(card.profilePicUrl)
                flipJob = lifecycleScope.launch {
                    var showingBitMe = false
                    while (isActive) {
                        delay(3600L)
                        showingBitMe = !showingBitMe
                        showUrl(if (showingBitMe) card.bitMeImageUrl else card.profilePicUrl)
                    }
                }
            }
            (card.profileDisplayMode == "bitme" || card.useBitMeAvatar) && hasBitMe -> showUrl(card.bitMeImageUrl)
            hasPhoto -> showUrl(card.profilePicUrl)
            hasBitMe -> showUrl(card.bitMeImageUrl)
            else -> {
                iv.visibility = View.GONE
                fallback.visibility = View.VISIBLE
            }
        }
    }

    private fun performSwipe(card: IronSoulApiClient.IronSoulCard, action: String) {
        if (isBusy) return
        isBusy = true
        lifecycleScope.launch {
            try {
                val res = IronSoulApiClient.swipe(card.uid, action)
                isBusy = false
                if (!res.ok) {
                    val msg = buildString {
                        append(res.errorGerman)
                        if (res.nextStepGerman.isNotBlank()) append("\n").append(res.nextStepGerman)
                    }
                    AlertDialog.Builder(this@IronSoulActivity)
                        .setTitle("Iron Soul Hinweis")
                        .setMessage(msg)
                        .setPositiveButton("Verstanden", null)
                        .show()
                    renderCurrentView()
                    return@launch
                }
                if (deckCards.isNotEmpty() && deckCards.first().uid == card.uid) {
                    deckCards.removeAt(0)
                }
                canUndoPass = res.canUndoPass
                if (res.quota != null && currentState != null) {
                    currentState = currentState!!.copy(quota = res.quota)
                }
                if (res.matched && res.match != null) {
                    val updatedMatches = listOf(res.match) + (currentState?.matches ?: emptyList()).filter { it.matchId != res.match.matchId }
                    currentState = currentState?.copy(matches = updatedMatches)
                    showMatchDialog(res.match)
                }
                renderCurrentView()
            } catch (e: Exception) {
                isBusy = false
                Toast.makeText(this@IronSoulActivity, "Fehler beim Speichern: ${e.localizedMessage ?: "Netzwerkfehler"}", Toast.LENGTH_LONG).show()
                renderCurrentView()
            }
        }
    }

    private fun performUndoPass() {
        if (isBusy) return
        isBusy = true
        lifecycleScope.launch {
            try {
                val res = IronSoulApiClient.undoLastPass()
                isBusy = false
                if (!res.ok) {
                    Toast.makeText(this@IronSoulActivity, res.errorGerman.ifBlank { "Rückgängig nicht möglich." }, Toast.LENGTH_LONG).show()
                    return@launch
                }
                canUndoPass = false
                if (res.restoredCard != null) {
                    deckCards.removeAll { it.uid == res.restoredCard.uid }
                    deckCards.add(0, res.restoredCard)
                }
                renderCurrentView()
            } catch (e: Exception) {
                isBusy = false
                Toast.makeText(this@IronSoulActivity, "Fehler bei Rückgängig: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showMatchDialog(match: IronSoulApiClient.IronSoulMatch) {
        val superText = when {
            match.partnerSentSuperlike && match.iSentSuperlike -> "Ihr habt euch beide ein Superlike gesendet."
            match.partnerSentSuperlike -> "${match.partner.displayName} hat dir ein Superlike gesendet."
            match.iSentSuperlike -> "Dein Superlike wurde erwidert."
            else -> "Ihr habt beide „Passt“ gewählt."
        }
        AlertDialog.Builder(this)
            .setTitle("Neues Iron Soul Match!")
            .setMessage("$superText\n\nDu kannst jetzt direkt mit ${match.partner.displayName} im bestehenden FitnessKind-Chat schreiben.")
            .setPositiveButton("Chat öffnen") { _, _ -> openExistingDirectChat(match.partnerUid) }
            .setNegativeButton("Weiter entdecken", null)
            .show()
    }

    private fun renderMatchesScreen(st: IronSoulApiClient.IronSoulStateResponse) {
        bodyContainer.removeAllViews()
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(24))
        }
        col.addView(TextView(this).apply {
            text = "Aktive Matches: ${st.matches.size} · Quelle: ${st.source} · Stand: ${st.checkedAtBerlin}"
            setTextColor(Color.parseColor("#A8A8B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setPadding(dp(2), 0, dp(2), dp(10))
        })

        if (st.matches.isEmpty()) {
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(20), dp(30), dp(20), dp(30))
                background = cardBg("#15151C", "#2C2C38", 18)
            }
            box.addView(TextView(this).apply {
                text = "Noch keine Matches"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
                typeface = Typeface.DEFAULT_BOLD
            })
            box.addView(TextView(this).apply {
                text = "Erst wenn beide Seiten zustimmen, entsteht ein Match und der FitnessKind-Chat wird geöffnet."
                setTextColor(Color.parseColor("#B6B6C6"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, 0)
            })
            col.addView(box)
        } else {
            for (m in st.matches) {
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), dp(14), dp(14), dp(14))
                    background = cardBg("#171720", if (m.wasSuperlike) "#2979FF" else "#2E2E3A", 16)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = dp(10)
                    }
                }
                val top = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val av = ImageView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(50), dp(50)).apply { marginEnd = dp(12) }
                    scaleType = ImageView.ScaleType.CENTER_CROP
                }
                val picUrl = when {
                    m.partner.useBitMeAvatar && m.partner.bitMeImageUrl.isNotBlank() -> m.partner.bitMeImageUrl
                    m.partner.profilePicUrl.isNotBlank() -> m.partner.profilePicUrl
                    else -> m.partner.bitMeImageUrl
                }
                if (picUrl.isNotBlank()) {
                    Glide.with(this).load(picUrl).circleCrop().into(av)
                } else {
                    av.setImageResource(R.drawable.ic_person)
                    av.setColorFilter(Color.parseColor("#B0B0BE"))
                }
                top.addView(av)

                val meta = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                meta.addView(TextView(this).apply {
                    text = m.partner.displayName
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                    typeface = Typeface.DEFAULT_BOLD
                })
                val subParts = mutableListOf<String>()
                if (m.partner.studio.isNotBlank()) subParts.add(m.partner.studio)
                if (m.wasSuperlike) subParts.add("Superlike-Match")
                if (m.matchedAtBerlin.isNotBlank()) subParts.add("Match: ${m.matchedAtBerlin}")
                meta.addView(TextView(this).apply {
                    text = subParts.joinToString(" · ")
                    setTextColor(if (m.wasSuperlike) Color.parseColor("#90CAF9") else Color.parseColor("#A8A8B8"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                })
                top.addView(meta)
                card.addView(top)

                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dp(10), 0, 0)
                }
                row.addView(pillBtn("Chat öffnen", "#FF0000").apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(6) }
                    setOnClickListener { openExistingDirectChat(m.partnerUid) }
                })
                row.addView(pillBtn("Profil", "#252532", "#FFFFFF", "#3B3B4C").apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(38), 0.7f).apply { marginEnd = dp(6) }
                    setOnClickListener {
                        startActivity(Intent(this@IronSoulActivity, OtherUserProfileActivity::class.java).apply {
                            putExtra("target_uid", m.partnerUid)
                            putExtra("target_name", m.partner.displayName)
                        })
                    }
                })
                row.addView(pillBtn("Mehr", "#252532", "#FF8A80", "#4A2A2E").apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(38), 0.65f)
                    setOnClickListener { showMatchSafetyDialog(m) }
                })
                card.addView(row)
                col.addView(card)
            }
        }
        scroll.addView(col)
        bodyContainer.addView(scroll)
    }

    private fun openExistingDirectChat(partnerUid: String) {
        lifecycleScope.launch {
            try {
                val snap = FirebaseFirestore.getInstance().collection("users").document(partnerUid).get().await()
                val profile = snap.toObject(UserProfile::class.java)?.copy(uid = snap.id)
                if (profile == null) {
                    Toast.makeText(this@IronSoulActivity, "Chat-Profil konnte nicht geladen werden.", Toast.LENGTH_LONG).show()
                    return@launch
                }
                startActivity(Intent(this@IronSoulActivity, DirectChatActivity::class.java).apply {
                    putExtra("TARGET_USER", profile)
                })
            } catch (e: Exception) {
                Toast.makeText(this@IronSoulActivity, "Chat konnte nicht geöffnet werden: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showInterestPicker() {
        val items = arrayOf("Alle Interessen") + availableInterests.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Nach Interesse filtern")
            .setItems(items) { _, idx ->
                selectedInterest = if (idx == 0) "" else items[idx]
                reloadDeckOnly()
            }
            .show()
    }

    private fun showCardSafetyDialog(card: IronSoulApiClient.IronSoulCard) {
        val options = arrayOf("Profil melden", "Profil blockieren (nie wieder anzeigen)")
        AlertDialog.Builder(this)
            .setTitle("Sicherheit: ${card.displayName}")
            .setItems(options) { _, which ->
                if (which == 0) showReportDialog(card.uid, card.displayName)
                else confirmBlock(card.uid, card.displayName)
            }
            .show()
    }

    private fun showMatchSafetyDialog(match: IronSoulApiClient.IronSoulMatch) {
        val options = arrayOf("Entmatchen", "Profil melden", "Profil blockieren")
        AlertDialog.Builder(this)
            .setTitle("Match verwalten: ${match.partner.displayName}")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> confirmUnmatch(match)
                    1 -> showReportDialog(match.partnerUid, match.partner.displayName)
                    2 -> confirmBlock(match.partnerUid, match.partner.displayName)
                }
            }
            .show()
    }

    private fun confirmUnmatch(match: IronSoulApiClient.IronSoulMatch) {
        AlertDialog.Builder(this)
            .setTitle("Entmatchen?")
            .setMessage("Das Iron-Soul-Match mit ${match.partner.displayName} wird aufgelöst.")
            .setPositiveButton("Entmatchen") { _, _ ->
                lifecycleScope.launch {
                    val res = IronSoulApiClient.unmatch(match.partnerUid)
                    Toast.makeText(this@IronSoulActivity, if (res.ok) res.messageGerman else res.errorGerman, Toast.LENGTH_LONG).show()
                    loadStateAndDeck()
                }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun confirmBlock(targetUid: String, displayName: String) {
        AlertDialog.Builder(this)
            .setTitle("$displayName blockieren?")
            .setMessage("Diese Person wird sofort ausgeblendet und erscheint dir nicht mehr in Iron Soul.")
            .setPositiveButton("Blockieren") { _, _ ->
                lifecycleScope.launch {
                    val res = IronSoulApiClient.blockUser(targetUid)
                    Toast.makeText(this@IronSoulActivity, if (res.ok) res.messageGerman else res.errorGerman, Toast.LENGTH_LONG).show()
                    deckCards.removeAll { it.uid == targetUid }
                    loadStateAndDeck()
                }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun showReportDialog(targetUid: String, displayName: String) {
        val reasons = listOf(
            "unangemessene_inhalte" to "Unangemessene Inhalte",
            "belaestigung" to "Belästigung oder Respektlosigkeit",
            "fake_profil" to "Fake-Profil / falsche Angaben",
            "spam_werbung" to "Spam oder Werbung",
            "minderjaehrig_verdacht" to "Verdacht auf Minderjährigkeit (< 18)",
            "sonstiges" to "Sonstiger Grund"
        )
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(6))
        }
        val rg = RadioGroup(this)
        reasons.forEachIndexed { idx, (_, label) ->
            rg.addView(RadioButton(this).apply {
                id = idx + 100
                text = label
                isChecked = idx == 0
            })
        }
        val etDetails = EditText(this).apply {
            hint = "Optionaler kurzer Hinweis für die Studio-Moderation"
            maxLines = 3
        }
        wrap.addView(rg)
        wrap.addView(etDetails)

        AlertDialog.Builder(this)
            .setTitle("$displayName melden")
            .setView(wrap)
            .setPositiveButton("Melden & ausblenden") { _, _ ->
                val chosenIdx = (rg.checkedRadioButtonId - 100).coerceIn(0, reasons.lastIndex)
                val reasonKey = reasons[chosenIdx].first
                val details = etDetails.text?.toString().orEmpty().trim()
                lifecycleScope.launch {
                    val res = IronSoulApiClient.reportUser(targetUid, reasonKey, details, alsoBlock = true)
                    Toast.makeText(this@IronSoulActivity, if (res.ok) res.messageGerman else res.errorGerman, Toast.LENGTH_LONG).show()
                    deckCards.removeAll { it.uid == targetUid }
                    loadStateAndDeck()
                }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun togglePause(paused: Boolean) {
        isBusy = true
        showLoading(if (paused) "Iron Soul wird pausiert..." else "Iron Soul wird wieder sichtbar...")
        lifecycleScope.launch {
            try {
                val res = IronSoulApiClient.updateSettings(paused = paused)
                isBusy = false
                if (!res.ok) {
                    Toast.makeText(this@IronSoulActivity, res.errorGerman, Toast.LENGTH_LONG).show()
                }
                loadStateAndDeck()
            } catch (e: Exception) {
                isBusy = false
                showErrorView("Status konnte nicht geändert werden: ${e.localizedMessage}")
            }
        }
    }

    private fun showSettingsDialog() {
        val prof = currentState?.profile
        if (prof == null || !prof.active) {
            AlertDialog.Builder(this)
                .setTitle("Iron Soul")
                .setMessage("Du nimmst aktuell nicht an Iron Soul teil. Deine Daten sind für niemanden sichtbar.")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        val pauseLabel = if (prof.paused) "Wieder sichtbar machen (Pause beenden)" else "Pausieren (sofort unsichtbar)"
        val items = arrayOf(
            pauseLabel,
            "Steckbrief & Biografie bearbeiten",
            "Aus Iron Soul austreten"
        )
        AlertDialog.Builder(this)
            .setTitle("Iron Soul Einstellungen")
            .setItems(items) { _, idx ->
                when (idx) {
                    0 -> togglePause(!prof.paused)
                    1 -> startActivity(Intent(this, ProfileActivity::class.java))
                    2 -> confirmLeaveIronSoul()
                }
            }
            .show()
    }

    private fun confirmLeaveIronSoul() {
        AlertDialog.Builder(this)
            .setTitle("Aus Iron Soul austreten?")
            .setMessage("Deine Iron-Soul-Karte und deine Swipe-Entscheidungen werden dauerhaft entfernt.\n\nBestehende Freundschaften und Chats bleiben vollständig erhalten.")
            .setPositiveButton("Austreten bestätigen") { _, _ ->
                isBusy = true
                showLoading("Austritt wird durchgeführt...")
                lifecycleScope.launch {
                    try {
                        val res = IronSoulApiClient.leave()
                        isBusy = false
                        Toast.makeText(this@IronSoulActivity, if (res.ok) res.messageGerman else res.errorGerman, Toast.LENGTH_LONG).show()
                        deckCards.clear()
                        loadStateAndDeck()
                    } catch (e: Exception) {
                        isBusy = false
                        showErrorView("Austreten fehlgeschlagen: ${e.localizedMessage}")
                    }
                }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }
}
