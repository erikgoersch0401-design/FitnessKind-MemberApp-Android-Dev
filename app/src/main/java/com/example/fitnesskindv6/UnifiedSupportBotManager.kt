package com.example.fitnesskindv6

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Einheitlicher FitnessKind Service-Bot & Umfragen-Manager fuer Android (FitnessKindV6).
 *
 * Regeln:
 * - Identische 9-Punkte-Menuestruktur wie WebApp, WhatsApp und Telegram (FKUnifiedBot).
 * - Antworten strikt aus echten Firestore-Daten (studios, courses, memberships, support_tickets)
 *   - niemals erfundene Preise oder Oeffnungszeiten.
 * - Transparente Bot-Kennzeichnung (gibt sich niemals als Mensch aus).
 * - Nur fuer den Kundenservice-Chat; greift niemals auf private Nutzer-Chats zu.
 * - Umfragen live per Firestore-Listener mit Balkendiagramm, Prozent, Stimmenzahl,
 *   Quelle und Europe/Berlin-Zeitstempel. Listener-Fehler sichtbar anzeigen.
 */
object UnifiedSupportBotManager {

    const val APP_STAND_LABEL = "Stand: 17.12.2026 19:30 Uhr MEZ · FitnessKindV6"

    data class BotMenuItem(
        val key: String,
        val label: String,
        val shortHint: String
    )

    val MENU_ITEMS = listOf(
        BotMenuItem("1", "1. Anliegen aufnehmen / Ticket erstellen", "Direkt ein neues Kundenservice-Anliegen erfassen"),
        BotMenuItem("2", "2. Trainingsplan-Beratung anfragen", "Individuelle Beratung mit Trainerteam anfragen"),
        BotMenuItem("3", "3. Öffnungszeiten & Studios", "Echte Studio-Daten aus der Cloud"),
        BotMenuItem("4", "4. Aktuelle Kurse ansehen", "Aktuelle Kurse aus dem Studioplan"),
        BotMenuItem("5", "5. Tarife & Preise ansehen", "Echte Tarife aus der Cloud (keine erfundenen Preise)"),
        BotMenuItem("6", "6. Datenänderung anfragen", "Adresse, Telefon oder SEPA sicher prüfen lassen"),
        BotMenuItem("7", "7. Mein Ticket-Status", "Aktuellen Kundenservice-Status prüfen"),
        BotMenuItem("8", "8. Aktuelle Umfragen", "Direkt im Balkendiagramm abstimmen"),
        BotMenuItem("9", "9. Direkt mit Mitarbeiter verbinden", "Bot pausieren & Team benachrichtigen")
    )

    fun formatBerlinNow(ms: Long = System.currentTimeMillis()): String {
        val sdf = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.GERMANY)
        sdf.timeZone = TimeZone.getTimeZone("Europe/Berlin")
        return "${sdf.format(Date(ms))} Uhr (Europe/Berlin)"
    }

    private fun dp(activity: Activity, value: Int): Int {
        return (value * activity.resources.displayMetrics.density).toInt()
    }

    private fun roundedBox(activity: Activity, bgHex: String, strokeHex: String, radiusDp: Int = 12): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(bgHex))
            cornerRadius = dp(activity, radiusDp).toFloat()
            setStroke(dp(activity, 1), Color.parseColor(strokeHex))
        }
    }

    fun showBotAndSurveysSheet(
        activity: Activity,
        db: FirebaseFirestore,
        myUid: String,
        myName: String,
        activeTicket: SupportTicket?,
        onSendToTicket: (String) -> Unit
    ) {
        val dialog = BottomSheetDialog(activity)
        var surveysReg: ListenerRegistration? = null

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#FFFFFF"))
            setPadding(dp(activity, 18), dp(activity, 16), dp(activity, 18), dp(activity, 16))
        }

        // Header
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val titleCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(activity).apply {
            text = "FitnessKind Service-Bot & Umfragen"
            setTextColor(Color.parseColor("#111827"))
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
        })
        titleCol.addView(TextView(activity).apply {
            text = "Automatischer Service-Bot (keine Person) · $APP_STAND_LABEL"
            setTextColor(Color.parseColor("#4B5563"))
            textSize = 11.5f
        })
        val btnClose = Button(activity).apply {
            text = "Schließen"
            setTextColor(Color.parseColor("#111827"))
            textSize = 12f
            background = roundedBox(activity, "#F3F4F6", "#D1D5DB", 8)
            setPadding(dp(activity, 12), dp(activity, 6), dp(activity, 12), dp(activity, 6))
            setOnClickListener { dialog.dismiss() }
        }
        header.addView(titleCol)
        header.addView(btnClose)
        root.addView(header)

        // Scrollable body with fixed comfortable max height
        val scroll = ScrollView(activity).apply {
            val maxH = (activity.resources.displayMetrics.heightPixels * 0.72f).toInt()
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxH).apply {
                topMargin = dp(activity, 12)
            }
        }
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        scroll.addView(body)
        root.addView(scroll)

        // Greeting & transparency card
        val greetingBox = TextView(activity).apply {
            text = "Hallo ${myName.ifBlank { "Mitglied" }}! Ich bin der automatische FitnessKind Service-Bot. " +
                "Wähle einen Menüpunkt für echte Studio-Daten aus der Cloud oder stimme unten bei laufenden Umfragen ab. " +
                "Für persönliche Anliegen kannst du jederzeit Punkt 9 wählen."
            setTextColor(Color.parseColor("#1F2937"))
            textSize = 13f
            background = roundedBox(activity, "#F9FAFB", "#E5E7EB", 10)
            setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(activity, 12) }
        }
        body.addView(greetingBox)

        // Bot answer preview area
        val answerCard = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBox(activity, "#FEF2F2", "#FECACA", 10)
            setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(activity, 12) }
        }
        val tvAnswerTitle = TextView(activity).apply {
            setTextColor(Color.parseColor("#991B1B"))
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
        }
        val tvAnswerBody = TextView(activity).apply {
            setTextColor(Color.parseColor("#1F2937"))
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(activity, 4) }
        }
        val tvAnswerMeta = TextView(activity).apply {
            setTextColor(Color.parseColor("#6B7280"))
            textSize = 11f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(activity, 6) }
        }
        val btnSendToChat = Button(activity).apply {
            text = "Als Anfrage an den Kundenservice senden"
            setTextColor(Color.WHITE)
            textSize = 12f
            background = roundedBox(activity, "#DC2626", "#B91C1C", 8)
            setPadding(dp(activity, 12), dp(activity, 6), dp(activity, 12), dp(activity, 6))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(activity, 8) }
        }
        var lastSendText = ""
        btnSendToChat.setOnClickListener {
            if (lastSendText.isNotBlank()) {
                dialog.dismiss()
                onSendToTicket(lastSendText)
            }
        }
        answerCard.addView(tvAnswerTitle)
        answerCard.addView(tvAnswerBody)
        answerCard.addView(tvAnswerMeta)
        answerCard.addView(btnSendToChat)
        body.addView(answerCard)

        // Section: 9-item menu
        body.addView(TextView(activity).apply {
            text = "Service-Bot Schnellmenü (9 Punkte · Einheitlich in App, WebApp, WhatsApp, Telegram)"
            setTextColor(Color.parseColor("#111827"))
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(activity, 8) }
        })

        // Surveys container (declared before click listeners so menu item 7 can scroll to it)
        val surveysHeader = TextView(activity).apply {
            text = "Aktive Umfragen (Live aus Cloud)"
            setTextColor(Color.parseColor("#111827"))
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(activity, 14)
                bottomMargin = dp(activity, 6)
            }
        }
        val tvSurveyError = TextView(activity).apply {
            visibility = View.GONE
            setTextColor(Color.parseColor("#991B1B"))
            textSize = 12f
            background = roundedBox(activity, "#FEF2F2", "#FCA5A5", 8)
            setPadding(dp(activity, 10), dp(activity, 8), dp(activity, 10), dp(activity, 8))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(activity, 8) }
        }
        val surveysContainer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val showAnswer: (String, String, String, String) -> Unit = { title, bodyText, source, sendText ->
            tvAnswerTitle.text = "Service-Bot · $title"
            tvAnswerBody.text = bodyText
            tvAnswerMeta.text = "Quelle: $source · Stand: ${formatBerlinNow()}"
            lastSendText = sendText
            answerCard.visibility = View.VISIBLE
            scroll.post { scroll.smoothScrollTo(0, 0) }
        }

        MENU_ITEMS.forEach { item ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = roundedBox(activity, "#FFFFFF", "#D1D5DB", 10)
                setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10))
                isClickable = true
                isFocusable = true
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(activity, 6) }
            }
            row.addView(TextView(activity).apply {
                text = item.label
                setTextColor(Color.parseColor("#111827"))
                textSize = 13.5f
                setTypeface(null, Typeface.BOLD)
            })
            row.addView(TextView(activity).apply {
                text = item.shortHint
                setTextColor(Color.parseColor("#6B7280"))
                textSize = 11.5f
            })
            row.setOnClickListener {
                handleMenuSelection(
                    item = item,
                    db = db,
                    activeTicket = activeTicket,
                    showAnswer = showAnswer,
                    scrollToSurveys = {
                        scroll.post { scroll.smoothScrollTo(0, surveysHeader.top) }
                    },
                    onDirectStaff = {
                        dialog.dismiss()
                        onSendToTicket("Bitte direkt mit einem Mitarbeiter verbinden (Service-Bot pausieren).")
                    }
                )
            }
            body.addView(row)
        }

        body.addView(surveysHeader)
        body.addView(tvSurveyError)
        body.addView(surveysContainer)

        // Live Firestore listener for bot_surveys
        surveysReg = db.collection("bot_surveys")
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    tvSurveyError.visibility = View.VISIBLE
                    tvSurveyError.text = "Listener-Fehler bei Umfragen (Firestore bot_surveys): ${err.localizedMessage ?: "Zugriff fehlgeschlagen"} · ${formatBerlinNow()}"
                    return@addSnapshotListener
                }
                tvSurveyError.visibility = View.GONE
                surveysContainer.removeAllViews()
                val docs = snap?.documents.orEmpty().filter { doc ->
                    val status = (doc.getString("status") ?: "active").lowercase(Locale.ROOT)
                    val channels = (doc.get("channels") as? List<*>)?.map { it.toString().lowercase(Locale.ROOT) }
                        ?: listOf("app", "webapp")
                    status == "active" && (channels.contains("app") || channels.contains("webapp"))
                }
                val loadedAt = formatBerlinNow()
                surveysHeader.text = "Aktive Umfragen (${docs.size} · Quelle: Firestore bot_surveys · Stand: $loadedAt)"

                if (docs.isEmpty()) {
                    surveysContainer.addView(TextView(activity).apply {
                        text = "Aktuell laufen keine aktiven Umfragen."
                        setTextColor(Color.parseColor("#6B7280"))
                        textSize = 13f
                        setPadding(dp(activity, 4), dp(activity, 6), dp(activity, 4), dp(activity, 12))
                    })
                    return@addSnapshotListener
                }

                docs.forEach { doc ->
                    val surveyId = doc.id
                    val question = doc.getString("question").orEmpty().ifBlank { "Umfrage" }
                    val rawOptions = (doc.get("options") as? List<*>).orEmpty()
                    val options = rawOptions.mapIndexedNotNull { idx, entry ->
                        when (entry) {
                            is Map<*, *> -> Pair(
                                (entry["id"] ?: "opt_$idx").toString(),
                                (entry["label"] ?: "Option ${idx + 1}").toString()
                            )
                            is String -> Pair("opt_$idx", entry)
                            else -> null
                        }
                    }
                    val votesByUser = (doc.get("votesByUser") as? Map<*, *>).orEmpty()
                    val showResults = doc.getBoolean("showResults") ?: true
                    val allowVoteChange = doc.getBoolean("allowVoteChange") ?: false
                    val anonymous = doc.getBoolean("anonymous") ?: true
                    val expiresAt = (doc.get("expiresAt") as? Number)?.toLong() ?: 0L
                    val isExpired = expiresAt > 0L && System.currentTimeMillis() > expiresAt

                    val counts = LinkedHashMap<String, Int>()
                    options.forEach { counts[it.first] = 0 }
                    votesByUser.values.forEach { v ->
                        val optId = when (v) {
                            is Map<*, *> -> (v["optionId"] ?: "").toString()
                            is String -> v
                            else -> ""
                        }
                        if (counts.containsKey(optId)) {
                            counts[optId] = (counts[optId] ?: 0) + 1
                        }
                    }
                    val totalVotes = counts.values.sum()
                    val myVoteObj = votesByUser[myUid]
                    val myOptionId = when (myVoteObj) {
                        is Map<*, *> -> (myVoteObj["optionId"] ?: "").toString()
                        is String -> myVoteObj
                        else -> ""
                    }

                    val card = LinearLayout(activity).apply {
                        orientation = LinearLayout.VERTICAL
                        background = roundedBox(activity, "#F9FAFB", "#D1D5DB", 12)
                        setPadding(dp(activity, 12), dp(activity, 12), dp(activity, 12), dp(activity, 12))
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = dp(activity, 10) }
                    }
                    card.addView(TextView(activity).apply {
                        text = question
                        setTextColor(Color.parseColor("#111827"))
                        textSize = 14f
                        setTypeface(null, Typeface.BOLD)
                    })
                    val modeInfo = buildString {
                        append(if (anonymous) "Anonym" else "Namentlich")
                        append(" · ")
                        append(if (allowVoteChange) "Stimme änderbar" else "1 Stimme fest")
                        if (isExpired) append(" · Abgelaufen")
                    }
                    card.addView(TextView(activity).apply {
                        text = "$modeInfo · $totalVotes Stimmen (Quelle: Firestore bot_surveys · Stand: $loadedAt)"
                        setTextColor(Color.parseColor("#4B5563"))
                        textSize = 11.5f
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        ).apply {
                            topMargin = dp(activity, 2)
                            bottomMargin = dp(activity, 8)
                        }
                    })

                    options.forEach { (optId, optLabel) ->
                        val c = counts[optId] ?: 0
                        val pct = if (totalVotes > 0) ((c * 100.0) / totalVotes).toInt() else 0
                        val selected = myOptionId == optId

                        val optWrap = LinearLayout(activity).apply {
                            orientation = LinearLayout.VERTICAL
                            background = roundedBox(
                                activity,
                                if (selected) "#FEF2F2" else "#FFFFFF",
                                if (selected) "#DC2626" else "#D1D5DB",
                                8
                            )
                            setPadding(dp(activity, 10), dp(activity, 8), dp(activity, 10), dp(activity, 8))
                            isClickable = true
                            isFocusable = true
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { bottomMargin = dp(activity, 6) }
                        }

                        val rowTop = LinearLayout(activity).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                        }
                        rowTop.addView(TextView(activity).apply {
                            text = if (selected) "$optLabel (Deine Wahl)" else optLabel
                            setTextColor(if (selected) Color.parseColor("#991B1B") else Color.parseColor("#111827"))
                            textSize = 13f
                            setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
                            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        })
                        if (showResults) {
                            rowTop.addView(TextView(activity).apply {
                                text = "$pct% ($c)"
                                setTextColor(Color.parseColor("#374151"))
                                textSize = 12f
                                setTypeface(null, Typeface.BOLD)
                            })
                        }
                        optWrap.addView(rowTop)

                        if (showResults) {
                            val pb = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
                                max = 100
                                progress = pct
                                layoutParams = LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    dp(activity, 8)
                                ).apply { topMargin = dp(activity, 5) }
                            }
                            optWrap.addView(pb)
                        }

                        optWrap.setOnClickListener {
                            if (myUid.isBlank()) {
                                Toast.makeText(activity, "Bitte anmelden, um abzustimmen.", Toast.LENGTH_SHORT).show()
                                return@setOnClickListener
                            }
                            if (isExpired) {
                                Toast.makeText(activity, "Diese Umfrage ist bereits abgelaufen.", Toast.LENGTH_SHORT).show()
                                return@setOnClickListener
                            }
                            if (myOptionId.isNotBlank() && !allowVoteChange) {
                                Toast.makeText(activity, "Du hast bereits abgestimmt. Stimmänderung ist nicht erlaubt.", Toast.LENGTH_SHORT).show()
                                return@setOnClickListener
                            }
                            val votePayload = mapOf(
                                "optionId" to optId,
                                "votedAt" to System.currentTimeMillis(),
                                "channel" to "app",
                                "voterName" to if (anonymous) "" else myName
                            )
                            db.collection("bot_surveys").document(surveyId)
                                .set(mapOf("votesByUser" to mapOf(myUid to votePayload)), SetOptions.merge())
                                .addOnSuccessListener {
                                    Toast.makeText(activity, "Stimme gespeichert: $optLabel", Toast.LENGTH_SHORT).show()
                                }
                                .addOnFailureListener { e ->
                                    Toast.makeText(activity, "Abstimmen fehlgeschlagen: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                                }
                        }
                        card.addView(optWrap)
                    }
                    surveysContainer.addView(card)
                }
            }

        dialog.setOnDismissListener {
            surveysReg?.remove()
            surveysReg = null
        }
        dialog.setContentView(root)
        dialog.show()
    }

    private fun handleMenuSelection(
        item: BotMenuItem,
        db: FirebaseFirestore,
        activeTicket: SupportTicket?,
        showAnswer: (String, String, String, String) -> Unit,
        scrollToSurveys: () -> Unit,
        onDirectStaff: () -> Unit
    ) {
        when (item.key) {
            "1" -> showAnswer(
                item.label,
                "Beschreibe kurz dein Anliegen — sobald du auf den roten Button tippst, wird dein Vorgang im Kundenservice-Ticket erfasst und unserem Team zugeordnet.",
                "FitnessKind Service-Bot",
                "Neues Anliegen: Bitte helft mir bei folgendem Thema..."
            )

            "2" -> showAnswer(
                item.label,
                "Für eine Trainingsplan-Beratung teile uns bitte dein Ziel, dein bevorzugtes Studio und mögliche Zeiten mit. Ein Trainer meldet sich direkt in deinem Ticket.",
                "FitnessKind Service-Bot",
                "Anfrage Trainingsplan-Beratung: Wunsch-Studio und Wunschtermin"
            )

            "3" -> {
                db.collection("studios").limit(10).get()
                    .addOnSuccessListener { snap ->
                        if (snap.isEmpty) {
                            showAnswer(
                                item.label,
                                "Aktuell sind noch keine Studio-Öffnungszeiten in der Cloud hinterlegt. Unser Team hilft dir gern persönlich weiter.",
                                "Firestore studios (0 Einträge)",
                                "Frage zu Öffnungszeiten & Studios"
                            )
                        } else {
                            val lines = snap.documents.map { d ->
                                val name = d.getString("name").orEmpty().ifBlank { d.id }
                                val addr = d.getString("address").orEmpty()
                                val hours = d.getString("openingHours") ?: d.getString("hours") ?: "Öffnungszeiten bitte im Studio erfragen"
                                "• $name${if (addr.isNotBlank()) " ($addr)" else ""}: $hours"
                            }
                            showAnswer(
                                item.label,
                                lines.joinToString("\n"),
                                "Firestore studios (${snap.size()} Studios)",
                                "Rückfrage zu Öffnungszeiten & Studios"
                            )
                        }
                    }
                    .addOnFailureListener { e ->
                        showAnswer(
                            item.label,
                            "Studio-Daten konnten gerade nicht geladen werden: ${e.localizedMessage}",
                            "Firestore studios (Fehler)",
                            "Frage zu Öffnungszeiten & Studios"
                        )
                    }
            }

            "4" -> {
                db.collection("courses").limit(10).get()
                    .addOnSuccessListener { snap ->
                        if (snap.isEmpty) {
                            showAnswer(
                                item.label,
                                "Der aktuelle Kursplan wird gerade in der Cloud gepflegt. Sende uns gern deine Kursfrage direkt ans Team.",
                                "Firestore courses (0 Einträge)",
                                "Frage zu Kursen & Kursplan"
                            )
                        } else {
                            val lines = snap.documents.map { d ->
                                val name = d.getString("name") ?: d.getString("title") ?: d.id
                                val time = d.getString("time") ?: d.getString("schedule") ?: ""
                                val trainer = d.getString("trainer") ?: ""
                                "• $name${if (time.isNotBlank()) " · $time" else ""}${if (trainer.isNotBlank()) " ($trainer)" else ""}"
                            }
                            showAnswer(
                                item.label,
                                lines.joinToString("\n"),
                                "Firestore courses (${snap.size()} Kurse)",
                                "Rückfrage zum Kursplan"
                            )
                        }
                    }
                    .addOnFailureListener { e ->
                        showAnswer(
                            item.label,
                            "Kursdaten konnten nicht geladen werden: ${e.localizedMessage}",
                            "Firestore courses (Fehler)",
                            "Frage zu Kursen & Kursplan"
                        )
                    }
            }

            "5" -> {
                db.collection("memberships").limit(10).get()
                    .addOnSuccessListener { snap ->
                        if (snap.isEmpty) {
                            showAnswer(
                                item.label,
                                "Konkrete Vertragstarife und Preise sind aktuell nicht als öffentliche Liste hinterlegt. Wir nennen dir niemals geschätzte Preise — sende deine Anfrage direkt an unser Team.",
                                "Firestore memberships (0 Einträge)",
                                "Frage zu Tarifen & Mitgliedschaft"
                            )
                        } else {
                            val lines = snap.documents.map { d ->
                                val name = d.getString("name") ?: d.getString("title") ?: d.id
                                val price = d.get("price")?.toString().orEmpty()
                                val term = d.getString("duration") ?: d.getString("term") ?: ""
                                "• $name${if (price.isNotBlank()) " · $price" else ""}${if (term.isNotBlank()) " ($term)" else ""}"
                            }
                            showAnswer(
                                item.label,
                                lines.joinToString("\n"),
                                "Firestore memberships (${snap.size()} Tarife)",
                                "Frage zu Tarifen & Mitgliedschaft"
                            )
                        }
                    }
                    .addOnFailureListener { e ->
                        showAnswer(
                            item.label,
                            "Mitgliedschaftsdaten konnten nicht geladen werden: ${e.localizedMessage}",
                            "Firestore memberships (Fehler)",
                            "Frage zu Tarifen & Mitgliedschaft"
                        )
                    }
            }

            "6" -> showAnswer(
                item.label,
                "Stammdaten- und SEPA-Änderungen werden sicher über unser Team im Studiomanager geprüft. " +
                    "Bitte sende niemals vollständige Kartennummern oder Sicherheitscodes im Chat.",
                "FitnessKind Datenschutz- & Bezahl-Richtlinie",
                "Anfrage Datenänderung / SEPA-Mandat"
            )

            "7" -> {
                val txt = if (activeTicket != null && !activeTicket.isClosed) {
                    "Dein aktives Ticket lautet #${activeTicket.ticketNumber} (${activeTicket.statusLabel()}). " +
                        "Betreff: ${activeTicket.subject.ifBlank { "Kundenservice-Anfrage" }}."
                } else {
                    "Du hast aktuell kein offenes Ticket. Sobald du eine Nachricht schreibst, wird automatisch ein Ticket angelegt."
                }
                showAnswer(
                    item.label,
                    txt,
                    "Firestore support_tickets",
                    "Rückfrage zu meinem Ticket-Status"
                )
            }

            "8" -> {
                showAnswer(
                    item.label,
                    "Alle aktuell aktiven Umfragen siehst du live unten in diesem Fenster. Tippe einfach auf deine gewünschte Option.",
                    "Firestore bot_surveys",
                    "Frage zu einer Umfrage"
                )
                scrollToSurveys()
            }

            "9" -> onDirectStaff()
        }
    }
}
