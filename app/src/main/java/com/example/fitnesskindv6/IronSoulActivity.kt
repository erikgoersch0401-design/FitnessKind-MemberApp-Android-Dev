package com.example.fitnesskindv6

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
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
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * FitnessKind "Iron Soul" – Freiwilliges Kennenlernen fuer Trainingspartner und Community-Mitglieder.
 *
 * Exklusiv aus der Community erreichbar (oberster Eintrag im nach oben oeffnenden Plus-Menue).
 * - Volle Systemleisten-, Kamera-Cutout-, Gesten-, 3-Knopf- & Tastatur-Absicherung (SystemBarInsetsHelper)
 * - Grosses Tinder-Karten-Gefuehl mit 2-Karten-Stapel, Neigung, Richtungs-Stempeln, Ausflug-Animation
 *   und drei runden Aktions-Knoepfen (X, Stern, Herz) ohne UI-Emojis
 * - Ehrliche wischbare Leer-Karte bei 0 echten Profilen (ohne Fake-Profile, ohne Server-Aktionen)
 * - Bisheriger Leerzustand-Text bewusst im Code hinter SHOW_LEGACY_EMPTY_STATE_TEXT gespeichert
 * - Keine Streaks, keine Punkte, keine Kauf-/Gold-/Boost-Banner
 */
class IronSoulActivity : AppCompatActivity() {

    companion object {
        /**
         * Gespeicherter bisheriger Leerzustand (Aufgabe 3, 21.12.2026):
         * Text & Ansicht bleiben vollstaendig im Code erhalten und koennen ueber diesen Schalter
         * bei Bedarf wieder eingeblendet werden. Standard ist false (wischbare ehrliche Leer-Karte).
         */
        const val SHOW_LEGACY_EMPTY_STATE_TEXT: Boolean = false
        const val LEGACY_EMPTY_STATE_TITLE: String = "Aktuell keine weiteren Profile verfügbar"
        const val LEGACY_EMPTY_STATE_BODY: String =
            "Es gibt derzeit keine weiteren passenden, freiwillig aktivierten Profile für deine Filter. Wir zeigen niemals erfundene Beispiel-Karten."
        const val LEGACY_EMPTY_STATE_BUTTON: String = "Aktualisieren"
        const val EXTRA_TEST_PREVIEW_EMPTY: String = "EXTRA_TEST_PREVIEW_EMPTY"
    }

    private var currentState: IronSoulApiClient.IronSoulStateResponse? = null
    private val deckCards = mutableListOf<IronSoulApiClient.IronSoulCard>()
    private var availableInterests: List<String> = emptyList()
    private var selectedStudioScope: String = "all"
    private var selectedInterest: String = ""
    private var canUndoPass: Boolean = false
    private var isBusy: Boolean = false
    private var isAnimatingCard: Boolean = false
    private var filtersExpanded: Boolean = false
    private var activeTab: String = "discover" // "discover" | "matches"
    private var emptyCardCycleIndex: Int = 0
    private var flipJob: Job? = null

    private lateinit var rootContainer: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var bodyContainer: FrameLayout
    private lateinit var btnTabDiscover: Button
    private lateinit var btnTabMatches: Button
    private lateinit var btnFilterToggle: ImageButton
    private lateinit var filterActiveDot: View

    // Aktive Referenzen auf den 2-Karten-Stapel fuer einheitliche Swipe- und Knopf-Animation
    private var activeTopCard: MaterialCardView? = null
    private var activeUnderCard: MaterialCardView? = null
    private var activeStampPass: TextView? = null
    private var activeStampLike: TextView? = null
    private var activeStampSuper: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        buildRootShell()
        if (BuildConfig.DEBUG && intent.getBooleanExtra(EXTRA_TEST_PREVIEW_EMPTY, false)) {
            currentState = IronSoulApiClient.IronSoulStateResponse(
                ok = true,
                enabled = true,
                dailySuperlikeLimit = 1,
                eligible = true,
                eligibilityCode = "eligible",
                eligibilityReasonGerman = "",
                ageVerificationMode = "dob_verified",
                hasValidBio = true,
                liveBio = "Test-Biografie fuer den automatisierten UI-Durchlauf.",
                profile = IronSoulApiClient.IronSoulProfileState(
                    active = true,
                    paused = false,
                    suspended = false,
                    suspendedReason = "",
                    age18Confirmed = true,
                    ageVerificationMode = "dob_verified",
                    filterStudioScope = "all",
                    filterInterests = emptyList(),
                    canUndoPass = false,
                    updatedAtBerlin = "21.12.2026 06:20 MEZ"
                ),
                quota = IronSoulApiClient.SuperlikeQuota(
                    dayKey = "2026-12-21",
                    used = 0,
                    limit = 1,
                    remaining = 1,
                    resetLabelBerlin = "Morgen 00:00 Uhr MEZ",
                    source = "Firestore Server-Tageslimit (Test-Vorschau)",
                    checkedAtBerlin = "21.12.2026 06:20 MEZ"
                ),
                matches = emptyList(),
                checkedAtBerlin = "21.12.2026 06:20 MEZ",
                source = "Debug UI-Durchlauf"
            )
            availableInterests = listOf("Krafttraining", "Laufen", "Hyrox")
            deckCards.clear()
            renderCurrentView()
            return
        }
        loadStateAndDeck()
    }

    override fun onResume() {
        super.onResume()
        if (BuildConfig.DEBUG && intent.getBooleanExtra(EXTRA_TEST_PREVIEW_EMPTY, false)) return
        if (currentState != null && !isBusy && !isAnimatingCard) {
            loadStateAndDeck(silent = true)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        flipJob?.cancel()
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun isReducedMotionEnabled(): Boolean {
        return try {
            Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        } catch (_: Exception) {
            false
        }
    }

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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12), dp(6), dp(12), dp(6))
            minimumHeight = dp(36)
            minHeight = dp(36)
            background = GradientDrawable().apply {
                setColor(Color.parseColor(fillHex))
                cornerRadius = dp(20).toFloat()
                if (strokeHex != null) setStroke(dp(1), Color.parseColor(strokeHex))
            }
        }
    }

    private fun roundActionButton(
        iconRes: Int,
        iconTintHex: String,
        fillHex: String,
        ringHex: String,
        sizeDp: Int,
        iconSizeDp: Int,
        description: String,
        onClick: () -> Unit
    ): FrameLayout {
        val sizePx = dp(sizeDp)
        val iconPx = dp(iconSizeDp)
        val circleBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor(fillHex))
            setStroke(dp(2), Color.parseColor(ringHex))
        }
        val wrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
            background = circleBg
            elevation = dp(6).toFloat()
            isClickable = true
            isFocusable = true
            contentDescription = description
        }
        val iv = ImageView(this).apply {
            setImageResource(iconRes)
            setColorFilter(Color.parseColor(iconTintHex))
            layoutParams = FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER)
            contentDescription = null
        }
        wrap.addView(iv)
        wrap.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (!isReducedMotionEnabled()) {
                        v.animate().scaleX(0.90f).scaleY(0.90f).setDuration(90).start()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!isReducedMotionEnabled()) {
                        v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                    }
                }
            }
            false
        }
        wrap.setOnClickListener { onClick() }
        return wrap
    }

    private fun buildRootShell() {
        rootContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B0B10"))
            clipChildren = false
            clipToPadding = false
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // Schlanke Kopfzeile (erhaelt echte Statusleisten- & Kamera-Cutout-Insets!)
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(Color.parseColor("#111118"))
        }

        val btnBack = ImageButton(this).apply {
            setImageResource(R.drawable.ic_arrow_back)
            setColorFilter(Color.WHITE)
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = "Zurück zur Community"
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            setOnClickListener { finish() }
        }
        topBar.addView(btnBack)

        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleRow.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_iron_soul)
            setColorFilter(Color.parseColor("#FF0000"))
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(6) }
            contentDescription = null
        })
        titleRow.addView(TextView(this).apply {
            text = "Iron Soul"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        topBar.addView(titleRow)

        // Filter-Schalter mit Aktiv-Punkt (klappt Filter auf/zu, damit die Karte gross bleibt)
        val filterBtnHost = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
        }
        btnFilterToggle = ImageButton(this).apply {
            setImageResource(R.drawable.ic_iron_soul_filter)
            setColorFilter(Color.WHITE)
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = "Filter und Superlike-Limit ein- oder ausblenden"
            layoutParams = FrameLayout.LayoutParams(dp(44), dp(44))
            setOnClickListener {
                filtersExpanded = !filtersExpanded
                renderCurrentView()
            }
        }
        filterActiveDot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#FF0000"))
            }
            layoutParams = FrameLayout.LayoutParams(dp(8), dp(8), Gravity.TOP or Gravity.END).apply {
                setMargins(0, dp(8), dp(8), 0)
            }
            visibility = View.GONE
        }
        filterBtnHost.addView(btnFilterToggle)
        filterBtnHost.addView(filterActiveDot)
        topBar.addView(filterBtnHost)

        val btnSettings = ImageButton(this).apply {
            setImageResource(R.drawable.ic_settings_white)
            setColorFilter(Color.WHITE)
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = "Iron Soul Einstellungen"
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
            setOnClickListener { showSettingsDialog() }
        }
        topBar.addView(btnSettings)
        rootContainer.addView(topBar)

        // Rote FitnessKind-Akzentlinie
        rootContainer.addView(View(this).apply {
            setBackgroundColor(Color.parseColor("#FF0000"))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2))
        })

        // Kompakte Sub-Tabs: Entdecken | Matches (X)
        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(6), dp(12), dp(4))
            gravity = Gravity.CENTER_VERTICAL
        }
        btnTabDiscover = pillBtn("Entdecken", "#FF0000", "#FFFFFF").apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(6) }
            setOnClickListener {
                if (activeTab != "discover") {
                    activeTab = "discover"
                    renderCurrentView()
                }
            }
        }
        btnTabMatches = pillBtn("Matches (0)", "#1B1B24", "#D0D0DC", "#2F2F3E").apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginStart = dp(6) }
            setOnClickListener {
                if (activeTab != "matches") {
                    activeTab = "matches"
                    renderCurrentView()
                }
            }
        }
        tabRow.addView(btnTabDiscover)
        tabRow.addView(btnTabMatches)
        rootContainer.addView(tabRow)

        bodyContainer = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        rootContainer.addView(bodyContainer)
        setContentView(rootContainer)

        // Echte Android Systemleisten-, Kamera-Cutout-, Navigationsleisten- & Tastatur-Insets
        SystemBarInsetsHelper.applyEdgeToEdgePadding(
            activity = this,
            rootView = rootContainer,
            topTarget = topBar,
            bottomTarget = bodyContainer,
            includeIme = true
        )
        // Helle Statusleisten-Symbole ueber dem dunklen Iron-Soul-Kopf (auch im hellen App-Design)
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
    }

    private fun updateTabButtons() {
        val mCount = currentState?.matches?.size ?: 0
        btnTabMatches.text = "Matches ($mCount)"
        val hasCustomFilter = selectedStudioScope != "all" || selectedInterest.isNotBlank()
        filterActiveDot.visibility = if (hasCustomFilter) View.VISIBLE else View.GONE
        btnFilterToggle.setColorFilter(
            if (filtersExpanded || hasCustomFilter) Color.parseColor("#FF4757") else Color.WHITE
        )

        if (activeTab == "discover") {
            btnTabDiscover.background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF0000"))
                cornerRadius = dp(18).toFloat()
            }
            btnTabDiscover.setTextColor(Color.WHITE)
            btnTabMatches.background = GradientDrawable().apply {
                setColor(Color.parseColor("#1B1B24"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.parseColor("#2F2F3E"))
            }
            btnTabMatches.setTextColor(Color.parseColor("#D0D0DC"))
        } else {
            btnTabMatches.background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF0000"))
                cornerRadius = dp(18).toFloat()
            }
            btnTabMatches.setTextColor(Color.WHITE)
            btnTabDiscover.background = GradientDrawable().apply {
                setColor(Color.parseColor("#1B1B24"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.parseColor("#2F2F3E"))
            }
            btnTabDiscover.setTextColor(Color.parseColor("#D0D0DC"))
        }
    }

    private fun showLoading(msg: String = "Iron Soul wird geladen...") {
        flipJob?.cancel()
        clearActiveCardRefs()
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
        clearActiveCardRefs()
        bodyContainer.removeAllViews()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(22), dp(22), dp(22), dp(22))
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = cardBg("#1B1216", "#FF3B30", 18)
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

    private fun clearActiveCardRefs() {
        activeTopCard = null
        activeUnderCard = null
        activeStampPass = null
        activeStampLike = null
        activeStampSuper = null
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
                    if (!deck.ok) {
                        isBusy = false
                        showErrorView(
                            deck.errorGerman.ifBlank { "Profile konnten aktuell nicht geladen werden." },
                            "Bitte Internetverbindung prüfen und erneut laden."
                        )
                        return@launch
                    }
                    deckCards.clear()
                    deckCards.addAll(deck.cards)
                    availableInterests = deck.availableInterests
                    canUndoPass = deck.canUndoPass
                }
                isBusy = false
                renderCurrentView()
            } catch (e: Exception) {
                isBusy = false
                showErrorView(
                    "Verbindungsfehler beim Laden von Iron Soul: ${e.localizedMessage ?: "Unbekannter Fehler"}",
                    "Bitte Internetverbindung prüfen und erneut laden."
                )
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
                    showErrorView(
                        deck.errorGerman.ifBlank { "Karten konnten nicht geladen werden." },
                        "Bitte Internetverbindung prüfen und erneut laden."
                    )
                    return@launch
                }
                deckCards.clear()
                deckCards.addAll(deck.cards)
                availableInterests = deck.availableInterests
                canUndoPass = deck.canUndoPass
                renderCurrentView()
            } catch (e: Exception) {
                isBusy = false
                showErrorView(
                    "Karten konnten nicht geladen werden: ${e.localizedMessage ?: "Fehler"}",
                    "Bitte Internetverbindung prüfen und erneut laden."
                )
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
        clearActiveCardRefs()
        bodyContainer.removeAllViews()
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(24))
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
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)).apply { topMargin = dp(10) }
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

    /**
     * Gespeicherter bisheriger Leerzustand (Aufgabe 3):
     * Wird angezeigt, wenn SHOW_LEGACY_EMPTY_STATE_TEXT auf true gestellt wird.
     */
    private fun buildLegacyEmptyStateView(): View {
        val emptyCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(22), dp(26), dp(22), dp(26))
            background = cardBg("#15151C", "#2C2C38", 22)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        emptyCard.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_iron_soul)
            setColorFilter(Color.parseColor("#FF0000"))
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
            contentDescription = null
        })
        emptyCard.addView(TextView(this).apply {
            text = LEGACY_EMPTY_STATE_TITLE
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17.5f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(6))
        })
        emptyCard.addView(TextView(this).apply {
            text = LEGACY_EMPTY_STATE_BODY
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
        btnRow.addView(pillBtn(LEGACY_EMPTY_STATE_BUTTON, "#FF0000").apply {
            setOnClickListener { reloadDeckOnly() }
        })
        emptyCard.addView(btnRow)
        return emptyCard
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun renderDiscoverScreen(st: IronSoulApiClient.IronSoulStateResponse) {
        clearActiveCardRefs()
        bodyContainer.removeAllViews()
        val prof = st.profile!!

        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(dp(12), dp(2), dp(12), dp(10))
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        // Sehr schlanke Superlike-Status-Zeile (Tippen oeffnet/schliesst Filter, verkleinert Karte nicht)
        val q = st.quota
        val scopeLabel = if (selectedStudioScope == "own") "Mein Studio" else "Alle Studios"
        val interestSuffix = if (selectedInterest.isNotBlank()) " · $selectedInterest" else ""
        val compactStatusText = if (q != null) {
            "Superlikes: ${q.remaining}/${q.limit} (${q.source}, ${q.checkedAtBerlin}) · $scopeLabel$interestSuffix"
        } else {
            "Superlike-Limit serverseitig · $scopeLabel$interestSuffix"
        }
        val tvCompactStatus = TextView(this).apply {
            text = compactStatusText
            setTextColor(Color.parseColor("#9C9CAE"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(4), dp(2), dp(4), dp(5))
            setOnClickListener {
                filtersExpanded = !filtersExpanded
                renderCurrentView()
            }
        }
        wrap.addView(tvCompactStatus)

        // Einklappbares Filter-Panel (nur bei Bedarf geoeffnet -> grosse Tinder-Karte!)
        if (filtersExpanded) {
            val filterPanel = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), dp(8), dp(10), dp(8))
                background = cardBg("#15151E", "#2C2C3A", 14)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(8)
                }
            }
            val filterScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
            val filterRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            filterRow.addView(pillBtn(
                "Alle Studios",
                if (selectedStudioScope == "all") "#FF0000" else "#20202C",
                "#FFFFFF",
                if (selectedStudioScope == "all") null else "#363646"
            ).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)).apply { marginEnd = dp(6) }
                setOnClickListener {
                    if (selectedStudioScope != "all") {
                        selectedStudioScope = "all"
                        lifecycleScope.launch { IronSoulApiClient.updateSettings(studioScope = "all") }
                        reloadDeckOnly()
                    }
                }
            })
            filterRow.addView(pillBtn(
                "Mein Studio",
                if (selectedStudioScope == "own") "#FF0000" else "#20202C",
                "#FFFFFF",
                if (selectedStudioScope == "own") null else "#363646"
            ).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)).apply { marginEnd = dp(6) }
                setOnClickListener {
                    if (selectedStudioScope != "own") {
                        selectedStudioScope = "own"
                        lifecycleScope.launch { IronSoulApiClient.updateSettings(studioScope = "own") }
                        reloadDeckOnly()
                    }
                }
            })
            if (availableInterests.isNotEmpty()) {
                filterRow.addView(pillBtn(
                    if (selectedInterest.isBlank()) "Interesse: Alle" else "Interesse: $selectedInterest",
                    if (selectedInterest.isBlank()) "#20202C" else "#2D161A",
                    "#FFFFFF",
                    if (selectedInterest.isBlank()) "#363646" else "#FF0000"
                ).apply {
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)).apply { marginEnd = dp(6) }
                    setOnClickListener { showInterestPicker() }
                })
            }
            filterRow.addView(pillBtn("Neu laden", "#20202C", "#D8D8E6", "#363646").apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34))
                setOnClickListener { reloadDeckOnly() }
            })
            filterScroll.addView(filterRow)
            filterPanel.addView(filterScroll)
            if (q != null) {
                filterPanel.addView(TextView(this).apply {
                    text = "Superlikes heute: ${q.remaining} von ${q.limit} frei · Quelle: ${q.source} · Stand: ${q.checkedAtBerlin}"
                    setTextColor(Color.parseColor("#B4B4C6"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    setPadding(dp(2), dp(6), dp(2), 0)
                })
            }
            wrap.addView(filterPanel)
        }

        // Pausiert-Zustand
        if (prof.paused) {
            val pauseCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(22), dp(24), dp(22), dp(24))
                background = cardBg("#181822", "#3A3A4A", 22)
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

        // Optionaler Rueckfall auf gespeicherten bisherigen Leerzustand (nur wenn Schalter aktiv)
        if (deckCards.isEmpty() && SHOW_LEGACY_EMPTY_STATE_TEXT) {
            wrap.addView(buildLegacyEmptyStateView())
            bodyContainer.addView(wrap)
            return
        }

        // 2-Karten-Stapel (echte Profile ODER ehrliche wischbare Leer-Karten!)
        val isEmptyDeck = deckCards.isEmpty()
        val topCardData = deckCards.firstOrNull()
        val nextCardData = if (deckCards.size > 1) deckCards[1] else null

        val cardStack = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                bottomMargin = dp(10)
            }
        }

        // Naechste Karte dahinter (waechst beim Wischen sichtbar nach vorne!)
        val underCard: MaterialCardView? = when {
            isEmptyDeck -> buildEmptySwipeCard(isUnderCard = true)
            nextCardData != null -> buildRealProfileCard(nextCardData, isTopCard = false)
            else -> buildEmptySwipeCard(isUnderCard = true)
        }
        if (underCard != null) {
            underCard.scaleX = 0.94f
            underCard.scaleY = 0.94f
            underCard.translationY = dp(10).toFloat()
            underCard.alpha = 0.86f
            cardStack.addView(underCard)
            activeUnderCard = underCard
        }

        // Oberste aktive Karte (echtes Profil oder ehrliche Leer-Karte)
        val topCard: MaterialCardView = if (topCardData != null) {
            buildRealProfileCard(topCardData, isTopCard = true)
        } else {
            buildEmptySwipeCard(isUnderCard = false)
        }
        attachSwipeTouchHandler(topCard, topCardData)
        cardStack.addView(topCard)
        activeTopCard = topCard

        wrap.addView(cardStack)

        // 3 grosse runde Aktions-Knoepfe (X rot, Stern blau, Herz gruen) + optionales kleines Zurueck
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            clipChildren = false
            clipToPadding = false
            setPadding(0, dp(2), 0, dp(2))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        if (canUndoPass) {
            val btnUndo = roundActionButton(
                iconRes = R.drawable.ic_iron_soul_undo,
                iconTintHex = "#F5C542",
                fillHex = "#1B1A22",
                ringHex = "#4A4430",
                sizeDp = 46,
                iconSizeDp = 22,
                description = "Letzten Links-Swipe rückgängig machen"
            ) { performUndoPass() }.apply {
                (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(14)
            }
            actionRow.addView(btnUndo)
        }

        val btnPass = roundActionButton(
            iconRes = R.drawable.ic_close,
            iconTintHex = "#FF4757",
            fillHex = "#1D1317",
            ringHex = "#FF4757",
            sizeDp = 62,
            iconSizeDp = 30,
            description = "Passt nicht (Links wischen)"
        ) { triggerSwipeAction(topCardData, "pass") }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(18)
        }

        val btnSuper = roundActionButton(
            iconRes = R.drawable.ic_iron_soul_star,
            iconTintHex = "#3898FF",
            fillHex = "#111A29",
            ringHex = "#3898FF",
            sizeDp = 54,
            iconSizeDp = 26,
            description = "Superlike (Nach oben wischen)"
        ) { triggerSwipeAction(topCardData, "superlike") }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(18)
        }

        val btnLike = roundActionButton(
            iconRes = R.drawable.ic_iron_soul_heart,
            iconTintHex = "#26DE81",
            fillHex = "#112219",
            ringHex = "#26DE81",
            sizeDp = 62,
            iconSizeDp = 30,
            description = "Passt (Rechts wischen)"
        ) { triggerSwipeAction(topCardData, "like") }

        actionRow.addView(btnPass)
        actionRow.addView(btnSuper)
        actionRow.addView(btnLike)
        wrap.addView(actionRow)

        bodyContainer.addView(wrap)
    }

    /**
     * Erzeugt die ehrliche wischbare Leer-Karte (Aufgabe 3):
     * Kein erfundener Name, kein Alter, kein Menschenfoto, keine Beispiel-Bio.
     * Laesst sich mit demselben Tinder-Gefuehl wischen und loest keinerlei Server-Aktionen aus.
     */
    private fun buildEmptySwipeCard(isUnderCard: Boolean): MaterialCardView {
        val card = MaterialCardView(this).apply {
            radius = dp(24).toFloat()
            cardElevation = if (isUnderCard) dp(4).toFloat() else dp(10).toFloat()
            setCardBackgroundColor(Color.parseColor("#13131B"))
            strokeColor = Color.parseColor(if (isUnderCard) "#242432" else "#353548")
            strokeWidth = dp(1)
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        val root = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#1C1419"),
                    Color.parseColor("#13131B"),
                    Color.parseColor("#0D0D13")
                )
            )
        }

        // Ruhige neutrale Silhouette im Hintergrund (kein echtes/erfundenes Personenfoto, sauber dezent mit 8% Deckkraft)
        root.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_person)
            setColorFilter(Color.WHITE)
            alpha = 0.08f
            layoutParams = FrameLayout.LayoutParams(dp(190), dp(190), Gravity.CENTER).apply {
                bottomMargin = dp(42)
            }
            contentDescription = null
        })

        // Zentraler FitnessKind-Kreis + ehrlicher kurzer Text
        val centerCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(28), dp(28), dp(28))
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
        }

        val emblemRing = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(84), dp(84))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#1F1216"))
                setStroke(dp(2), Color.parseColor("#AAFF0000"))
            }
        }
        emblemRing.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_iron_soul)
            setColorFilter(Color.parseColor("#FF2A2A"))
            layoutParams = FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER)
            contentDescription = null
        })
        centerCol.addView(emblemRing)

        centerCol.addView(TextView(this).apply {
            text = "Noch leer – hier erscheint später ein Profil"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setLineSpacing(dp(2).toFloat(), 1.12f)
            setPadding(0, dp(22), 0, dp(10))
        })

        centerCol.addView(TextView(this).apply {
            text = "Du kannst diese Karte nach links, rechts oder oben wischen – dabei wird nichts gespeichert und kein Superlike verbraucht."
            setTextColor(Color.parseColor("#A4A4B6"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            setLineSpacing(dp(2).toFloat(), 1.15f)
        })

        root.addView(centerCol)

        // Subtile FitnessKind-Markierung unten links
        root.addView(TextView(this).apply {
            text = "IRON SOUL · LEERE KARTE"
            setTextColor(Color.parseColor("#66FFFFFF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.12f
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                bottomMargin = dp(18)
            }
        })

        if (!isUnderCard) {
            attachDirectionalStamps(root)
        }
        card.addView(root)
        return card
    }

    /**
     * Vollflaechige Profilkarte im Tinder-Stil mit weichem dunklen Verlauf unten,
     * klaren Daten (Name, Studio, Interessen, gekuerzte Live-Bio mit Tippen fuer Volltext),
     * ohne Social-Media-Handles vor dem Match und ohne Entfernung.
     */
    private fun buildRealProfileCard(cardData: IronSoulApiClient.IronSoulCard, isTopCard: Boolean): MaterialCardView {
        val card = MaterialCardView(this).apply {
            radius = dp(24).toFloat()
            cardElevation = if (isTopCard) dp(10).toFloat() else dp(4).toFloat()
            setCardBackgroundColor(Color.parseColor("#14141C"))
            strokeColor = Color.parseColor(if (isTopCard) "#343446" else "#242432")
            strokeWidth = dp(1)
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }

        val frame = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundColor(Color.parseColor("#101016"))
        }

        // Vollflaechiges Foto / BitMe / Abwechselnd
        val tvInitialsFallback = TextView(this).apply {
            text = cardData.displayName.take(2).uppercase()
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 52f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#2B1318"), Color.parseColor("#12121B"))
            )
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            visibility = View.GONE
        }
        val ivCardMedia = ImageView(this).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "Profilbild von ${cardData.displayName}"
        }
        frame.addView(tvInitialsFallback)
        frame.addView(ivCardMedia)
        bindCardMedia(cardData, ivCardMedia, tvInitialsFallback, enableFlip = isTopCard)

        // Weicher dunkler Verlauf unten fuer optimale Lesbarkeit ueber jedem Bild
        frame.addView(View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#00000000"),
                    Color.parseColor("#3308080C"),
                    Color.parseColor("#C808080C"),
                    Color.parseColor("#F508080C")
                )
            )
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(250), Gravity.BOTTOM)
        })

        // Sicherheits-Knopf oben rechts (nur auf aktiver Karte klickbar)
        if (isTopCard) {
            val btnCardMore = Button(this).apply {
                text = "Melden / Blockieren"
                isAllCaps = false
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(11), dp(4), dp(11), dp(4))
                minimumHeight = dp(32)
                minHeight = dp(32)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#AD000000"))
                    cornerRadius = dp(16).toFloat()
                    setStroke(dp(1), Color.parseColor("#55FFFFFF"))
                }
                layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32), Gravity.TOP or Gravity.END).apply {
                    setMargins(0, dp(12), dp(12), 0)
                }
                setOnClickListener { showCardSafetyDialog(cardData) }
            }
            frame.addView(btnCardMore)
        }

        // Info-Overlay unten ueber dem dunklen Verlauf
        val infoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(16))
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
        }

        val nameWithAge = if (cardData.age != null) "${cardData.displayName}, ${cardData.age}" else cardData.displayName
        infoCol.addView(TextView(this).apply {
            text = nameWithAge
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })

        if (cardData.studio.isNotBlank()) {
            infoCol.addView(TextView(this).apply {
                text = cardData.studio
                setTextColor(Color.parseColor("#FF6B6B"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(0, dp(2), 0, dp(6))
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
        }

        if (cardData.interests.isNotEmpty()) {
            val chipsScroll = HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(6)
                }
            }
            val chipsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            cardData.interests.take(6).forEach { tag ->
                chipsRow.addView(TextView(this).apply {
                    text = tag
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setPadding(dp(10), dp(4), dp(10), dp(4))
                    background = cardBg("#99181822", "#55FFFFFF", 14)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        marginEnd = dp(6)
                    }
                })
            }
            chipsScroll.addView(chipsRow)
            infoCol.addView(chipsScroll)
        }

        if (cardData.bio.isNotBlank()) {
            infoCol.addView(TextView(this).apply {
                text = cardData.bio
                setTextColor(Color.parseColor("#ECECF4"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.END
                setLineSpacing(dp(2).toFloat(), 1.12f)
            })
            if (isTopCard && cardData.bio.length > 110) {
                infoCol.addView(TextView(this).apply {
                    text = "Vollständige Biografie lesen"
                    setTextColor(Color.parseColor("#FF8A80"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(0, dp(5), 0, 0)
                    setOnClickListener {
                        AlertDialog.Builder(this@IronSoulActivity)
                            .setTitle(nameWithAge)
                            .setMessage(cardData.bio)
                            .setPositiveButton("Schließen", null)
                            .show()
                    }
                })
            }
        }

        frame.addView(infoCol)
        if (isTopCard) {
            attachDirectionalStamps(frame)
        }
        card.addView(frame)
        return card
    }

    private fun makeStampView(label: String, strokeHex: String, fillHex: String, tiltDeg: Float): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(Color.parseColor(strokeHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
            setPadding(dp(14), dp(6), dp(14), dp(6))
            rotation = tiltDeg
            alpha = 0f
            visibility = View.INVISIBLE
            background = GradientDrawable().apply {
                setColor(Color.parseColor(fillHex))
                cornerRadius = dp(10).toFloat()
                setStroke(dp(3), Color.parseColor(strokeHex))
            }
        }
    }

    private fun attachDirectionalStamps(parent: FrameLayout) {
        val stampLike = makeStampView("PASST", "#26DE81", "#B00B2216", -14f).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply {
                setMargins(dp(18), dp(28), 0, 0)
            }
        }
        val stampPass = makeStampView("PASST NICHT", "#FF4757", "#B02A0D12", 14f).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
                setMargins(0, dp(28), dp(18), 0)
            }
        }
        val stampSuper = makeStampView("SUPERLIKE", "#3898FF", "#B00B1C30", 0f).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                setMargins(0, dp(56), 0, 0)
            }
        }
        parent.addView(stampLike)
        parent.addView(stampPass)
        parent.addView(stampSuper)
        activeStampLike = stampLike
        activeStampPass = stampPass
        activeStampSuper = stampSuper
    }

    private fun updateDragFeedback(dx: Float, dy: Float, cardWidth: Float, cardHeight: Float) {
        val threshX = max(dp(92).toFloat(), cardWidth * 0.27f)
        val threshY = max(dp(92).toFloat(), cardHeight * 0.22f)

        val progress = min(1f, hypot(dx.toDouble(), dy.toDouble()).toFloat() / max(threshX, 1f))
        activeUnderCard?.let { under ->
            val sc = 0.94f + 0.06f * progress
            under.scaleX = sc
            under.scaleY = sc
            under.translationY = dp(10).toFloat() * (1f - progress)
            under.alpha = 0.86f + 0.14f * progress
        }

        val superRatio = if (dy < -dp(24) && abs(dy) > abs(dx) * 1.05f) min(1f, (-dy - dp(24)) / threshY) else 0f
        val likeRatio = if (superRatio == 0f && dx > dp(20)) min(1f, (dx - dp(20)) / threshX) else 0f
        val passRatio = if (superRatio == 0f && dx < -dp(20)) min(1f, (-dx - dp(20)) / threshX) else 0f

        activeStampSuper?.apply {
            visibility = if (superRatio > 0.02f) View.VISIBLE else View.INVISIBLE
            alpha = superRatio
        }
        activeStampLike?.apply {
            visibility = if (likeRatio > 0.02f) View.VISIBLE else View.INVISIBLE
            alpha = likeRatio
        }
        activeStampPass?.apply {
            visibility = if (passRatio > 0.02f) View.VISIBLE else View.INVISIBLE
            alpha = passRatio
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachSwipeTouchHandler(cardView: MaterialCardView, cardData: IronSoulApiClient.IronSoulCard?) {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var dragging = false

        cardView.setOnTouchListener { v, ev ->
            if (isAnimatingCard || isBusy) return@setOnTouchListener false
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (!dragging && hypot(dx.toDouble(), dy.toDouble()) > touchSlop) {
                        dragging = true
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    if (dragging) {
                        val w = max(v.width.toFloat(), dp(300).toFloat())
                        val h = max(v.height.toFloat(), dp(420).toFloat())
                        v.translationX = dx
                        v.translationY = dy * 0.72f
                        v.rotation = ((dx / w) * 18f).coerceIn(-16f, 16f)
                        updateDragFeedback(dx, dy, w, h)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!dragging) {
                        return@setOnTouchListener false
                    }
                    dragging = false
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    val w = max(v.width.toFloat(), dp(300).toFloat())
                    val h = max(v.height.toFloat(), dp(420).toFloat())
                    val threshX = max(dp(92).toFloat(), w * 0.27f)
                    val threshY = max(dp(92).toFloat(), h * 0.22f)

                    when {
                        dy < -threshY && abs(dy) > abs(dx) -> triggerSwipeAction(cardData, "superlike")
                        dx > threshX -> triggerSwipeAction(cardData, "like")
                        dx < -threshX -> triggerSwipeAction(cardData, "pass")
                        else -> snapCardBack(v)
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun snapCardBack(cardView: View) {
        val duration = if (isReducedMotionEnabled()) 0L else 220L
        activeStampLike?.apply { alpha = 0f; visibility = View.INVISIBLE }
        activeStampPass?.apply { alpha = 0f; visibility = View.INVISIBLE }
        activeStampSuper?.apply { alpha = 0f; visibility = View.INVISIBLE }

        cardView.animate()
            .translationX(0f)
            .translationY(0f)
            .rotation(0f)
            .setDuration(duration)
            .setInterpolator(OvershootInterpolator(1.05f))
            .start()

        activeUnderCard?.animate()
            ?.scaleX(0.94f)
            ?.scaleY(0.94f)
            ?.translationY(dp(10).toFloat())
            ?.alpha(0.86f)
            ?.setDuration(duration)
            ?.setInterpolator(DecelerateInterpolator())
            ?.start()
    }

    /**
     * Einheitliche Ausflug-Animation fuer Wisch-Geste UND die 3 runden Knoepfe.
     * - Bei echter Karte: Karte fliegt raus, naechste Karte kommt hoch, dann Server-Swipe.
     * - Bei ehrlicher Leer-Karte (cardData == null): exakt dasselbe Wischgefuehl,
     *   aber NULL Server-Anfragen, NULL Likes/Matches, NULL Superlike-Verbrauch!
     */
    private fun triggerSwipeAction(cardData: IronSoulApiClient.IronSoulCard?, action: String) {
        if (isAnimatingCard || isBusy) return
        val topCard = activeTopCard ?: run {
            if (cardData != null) performSwipe(cardData, action)
            return
        }
        isAnimatingCard = true

        // Passenden Richtungs-Stempel sichtbar einblenden (wichtig beim Knopf-Klick)
        activeStampLike?.apply {
            visibility = if (action == "like") View.VISIBLE else View.INVISIBLE
            alpha = if (action == "like") 1f else 0f
        }
        activeStampPass?.apply {
            visibility = if (action == "pass") View.VISIBLE else View.INVISIBLE
            alpha = if (action == "pass") 1f else 0f
        }
        activeStampSuper?.apply {
            visibility = if (action == "superlike") View.VISIBLE else View.INVISIBLE
            alpha = if (action == "superlike") 1f else 0f
        }

        val screenW = resources.displayMetrics.widthPixels.toFloat()
        val screenH = resources.displayMetrics.heightPixels.toFloat()
        val targetX = when (action) {
            "like" -> screenW * 1.35f
            "pass" -> -screenW * 1.35f
            else -> topCard.translationX * 0.4f
        }
        val targetY = when (action) {
            "superlike" -> -screenH * 1.15f
            else -> topCard.translationY + dp(24)
        }
        val targetRot = when (action) {
            "like" -> 18f
            "pass" -> -18f
            else -> 0f
        }

        val reduced = isReducedMotionEnabled()
        val duration = if (reduced) 0L else 260L

        // Naechste Karte dahinter sanft nach vorne holen
        activeUnderCard?.animate()
            ?.scaleX(1f)
            ?.scaleY(1f)
            ?.translationY(0f)
            ?.alpha(1f)
            ?.setDuration(duration)
            ?.setInterpolator(DecelerateInterpolator())
            ?.start()

        if (reduced) {
            isAnimatingCard = false
            onCardFlyOutFinished(cardData, action)
            return
        }

        topCard.animate()
            .translationX(targetX)
            .translationY(targetY)
            .rotation(targetRot)
            .alpha(0.25f)
            .setDuration(duration)
            .setInterpolator(DecelerateInterpolator(1.3f))
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    topCard.animate().setListener(null)
                    isAnimatingCard = false
                    onCardFlyOutFinished(cardData, action)
                }
            })
            .start()
    }

    private fun onCardFlyOutFinished(cardData: IronSoulApiClient.IronSoulCard?, action: String) {
        if (cardData == null) {
            // Ehrliche wischbare Leer-Karte: keinerlei API-Aufruf, kein Superlike-Verbrauch!
            emptyCardCycleIndex++
            renderCurrentView()
            return
        }
        performSwipe(cardData, action)
    }

    private fun bindCardMedia(
        card: IronSoulApiClient.IronSoulCard,
        iv: ImageView,
        fallback: TextView,
        enableFlip: Boolean
    ) {
        if (enableFlip) flipJob?.cancel()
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
                if (enableFlip) {
                    flipJob = lifecycleScope.launch {
                        var showingBitMe = false
                        while (isActive) {
                            delay(3600L)
                            showingBitMe = !showingBitMe
                            showUrl(if (showingBitMe) card.bitMeImageUrl else card.profilePicUrl)
                        }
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
        if (isBusy || isAnimatingCard) return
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
        clearActiveCardRefs()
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
