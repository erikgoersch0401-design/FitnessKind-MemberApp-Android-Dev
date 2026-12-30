package com.example.fitnesskindv6

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Zentrale Cloud-Rechtstexte-Anzeige fuer Android (admin_config/legal_texts + admin_config/brand_profile).
 * Keine hart einprogrammierten FitnessKing-GmbH-Texte oder -Links mehr.
 * Fehlt ein Rechtstext oder ist deaktiviert, erscheint ehrlich:
 * "[Titel] liegt noch nicht vor – bitte an das Studio wenden."
 */
object LegalTextsHelper {

    data class LegalDocDef(val key: String, val defaultTitle: String)

    val LEGAL_DOC_DEFS: List<LegalDocDef> = listOf(
        LegalDocDef("datenschutz", "Datenschutzerklärung"),
        LegalDocDef("agb", "Allgemeine Geschäftsbedingungen (AGB)"),
        LegalDocDef("impressum", "Impressum"),
        LegalDocDef("widerruf", "Widerrufsbelehrung"),
        LegalDocDef("hausordnung", "Hausordnung"),
        LegalDocDef("teilnahmebedingungen", "Teilnahmebedingungen"),
        LegalDocDef("preisliste_hinweise", "Preisliste & Vertragshinweise")
    )

    fun canonicalKey(rawKey: String): String {
        val k = rawKey.trim().lowercase(Locale.GERMANY)
        return when (k) {
            "teilnahme", "teilnahmebedingungen" -> "teilnahmebedingungen"
            "preisliste", "preisliste_hinweise" -> "preisliste_hinweise"
            else -> k
        }
    }

    private fun lookupDoc(state: LegalTextsState, rawKey: String): LegalTextEntry? {
        val canon = canonicalKey(rawKey)
        state.docs[canon]?.let { return it }
        return when (canon) {
            "teilnahmebedingungen" -> state.docs["teilnahme"]
            "preisliste_hinweise" -> state.docs["preisliste"]
            else -> state.docs[rawKey]
        }
    }

    fun titleForKey(key: String): String {
        val canon = canonicalKey(key)
        val state = CloudContentSyncManager.legalTexts.value
        val doc = lookupDoc(state, canon)
        val defaultTitle = LEGAL_DOC_DEFS.firstOrNull { it.key == canon }?.defaultTitle ?: canon
        return doc?.title?.ifBlank { defaultTitle } ?: defaultTitle
    }

    private val REQUIRED_LEGAL_KEYS = setOf("datenschutz", "agb", "impressum")

    fun isVisibleInHelpMenu(key: String): Boolean {
        val canon = canonicalKey(key)
        if (canon in REQUIRED_LEGAL_KEYS) return true
        val state = CloudContentSyncManager.legalTexts.value
        val doc = lookupDoc(state, canon) ?: return false
        return doc.active && doc.content.trim().isNotEmpty()
    }

    fun formatLegalTextBody(key: String): String {
        val canon = canonicalKey(key)
        val state = CloudContentSyncManager.legalTexts.value
        val defTitle = LEGAL_DOC_DEFS.firstOrNull { it.key == canon }?.defaultTitle ?: canon
        val doc = lookupDoc(state, canon)
        val title = doc?.title?.ifBlank { defTitle } ?: defTitle
        val content = doc?.content?.trim().orEmpty()
        val isActive = doc?.active != false

        if (doc == null || !isActive || content.isEmpty()) {
            return "$title liegt noch nicht vor – bitte an das Studio wenden."
        }

        val sb = StringBuilder()
        val metaParts = mutableListOf<String>()
        if (doc.versionDate.isNotBlank()) metaParts.add("Stand: ${doc.versionDate}")
        if (state.isOfflineCache) metaParts.add("Offline-Zwischenspeicher (zuletzt geladen)")
        else if (state.isLoadedFromCloud) metaParts.add("Quelle: Studio-Cloud")
        if (metaParts.isNotEmpty()) {
            sb.append(metaParts.joinToString(" · "))
            sb.append("\n\n")
        }
        sb.append(content)
        if (doc.webUrl.isNotBlank()) {
            sb.append("\n\nWebseite: ").append(doc.webUrl)
        }
        return sb.toString()
    }

    fun resolveKey(nameOrKey: String): String {
        val n = nameOrKey.trim().lowercase(Locale.GERMANY)
        return when {
            n.contains("datenschutz") || n.contains("privacy") -> "datenschutz"
            n.contains("agb") || n.contains("geschäfts") -> "agb"
            n.contains("impressum") || n.contains("imprint") -> "impressum"
            n.contains("widerruf") -> "widerruf"
            n.contains("hausordnung") || n.contains("house") -> "hausordnung"
            n.contains("teilnahme") -> "teilnahmebedingungen"
            n.contains("preis") -> "preisliste_hinweise"
            else -> canonicalKey(n)
        }
    }

    fun formatBerlinDateTime(ms: Long): String {
        if (ms <= 0L) return "Noch nicht synchronisiert"
        return try {
            val sdf = SimpleDateFormat("dd.MM.yyyy, HH:mm", Locale.GERMANY)
            sdf.timeZone = TimeZone.getTimeZone("Europe/Berlin")
            sdf.format(Date(ms)) + " Uhr (MEZ)"
        } catch (_: Exception) {
            "Unbekannt"
        }
    }

    /**
     * Befuellt bottom_sheet_info_support.xml (MenuHelper & LoginActivity) dynamisch aus der Cloud.
     * Entfernt alle hart einprogrammierten FitnessKing-Texte und -Kontaktlinks.
     */
    fun bindInfoSupportSheet(context: Context, rootView: View) {
        rootView.findViewById<TextView>(R.id.contentAgb)?.text = formatLegalTextBody("agb")
        rootView.findViewById<TextView>(R.id.contentPrivacy)?.text = formatLegalTextBody("datenschutz")
        rootView.findViewById<TextView>(R.id.contentImprint)?.text = formatLegalTextBody("impressum")

        // Hausordnung (XML-Block) nur anzeigen, wenn in der Cloud aktiv & befüllt
        val headerHouseRules = rootView.findViewById<View>(R.id.headerHouseRules)
        val contentHouseRules = rootView.findViewById<TextView>(R.id.contentHouseRules)
        val showHouseRules = isVisibleInHelpMenu("hausordnung")
        headerHouseRules?.visibility = if (showHouseRules) View.VISIBLE else View.GONE
        if (showHouseRules) {
            contentHouseRules?.text = formatLegalTextBody("hausordnung")
        } else {
            contentHouseRules?.visibility = View.GONE
        }
        val houseParent = contentHouseRules?.parent as? LinearLayout
        if (houseParent != null) {
            val divIdx = houseParent.indexOfChild(contentHouseRules) + 1
            if (divIdx in 1 until houseParent.childCount) {
                houseParent.getChildAt(divIdx)?.visibility = if (showHouseRules) View.VISIBLE else View.GONE
            }
        }

        // Weitere Cloud-Rechtstexte (Widerruf, Teilnahmebedingungen, Preisliste) + Stand-Hinweis ergaenzen
        val imprintView = rootView.findViewById<View>(R.id.contentImprint)
        val parentList = imprintView?.parent as? LinearLayout
        if (parentList != null) {
            parentList.findViewWithTag<View>("fk_extra_legal_wrap")?.let { parentList.removeView(it) }
            val insertIdx = (parentList.indexOfChild(imprintView) + 2).coerceAtMost(parentList.childCount)
            val d = context.resources.displayMetrics.density
            val extraWrap = LinearLayout(context).apply {
                tag = "fk_extra_legal_wrap"
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            listOf("widerruf", "teilnahmebedingungen", "preisliste_hinweise")
                .filter { isVisibleInHelpMenu(it) }
                .forEach { key ->
                    val title = titleForKey(key)
                    val body = formatLegalTextBody(key)
                    val bodyTv = TextView(context).apply {
                        text = body
                        textSize = 14f
                        setTextColor(Color.parseColor("#CBD5E1"))
                        setTextIsSelectable(true)
                        setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (12 * d).toInt())
                        visibility = View.GONE
                    }
                    val headerTv = TextView(context).apply {
                        text = "+ $title"
                        textSize = 18f
                        setTextColor(Color.WHITE)
                        setPadding((12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt())
                        setOnClickListener {
                            val opening = bodyTv.visibility != View.VISIBLE
                            bodyTv.visibility = if (opening) View.VISIBLE else View.GONE
                            text = (if (opening) "- " else "+ ") + title
                        }
                    }
                    val div = View(context).apply {
                        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (1 * d).toInt())
                        setBackgroundColor(Color.parseColor("#334155"))
                    }
                    extraWrap.addView(headerTv)
                    extraWrap.addView(bodyTv)
                    extraWrap.addView(div)
                }
            val legalState = CloudContentSyncManager.legalTexts.value
            val metaTv = TextView(context).apply {
                text = "Rechtstexte · Quelle: ${legalState.source} · Stand: ${formatBerlinDateTime(legalState.updatedAt)}"
                textSize = 11f
                setTextColor(Color.parseColor("#94A3B8"))
                setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt())
            }
            extraWrap.addView(metaTv)
            parentList.addView(extraWrap, insertIdx)
        }

        // Dynamische Kontakt-Anzeige (E-Mail & Webseite aus admin_config/brand_profile, niemals FitnessKing-Hardcode)
        val brand = CloudContentSyncManager.brandProfile.value
        val tvEmail = rootView.findViewById<TextView>(R.id.tvContactEmail)
        val tvWeb = rootView.findViewById<TextView>(R.id.tvContactWeb)
        if (tvEmail != null) {
            tvEmail.text = if (brand.email.isNotBlank()) "E-Mail: ${brand.email}" else "E-Mail: Noch nicht vom Studio hinterlegt"
        }
        if (tvWeb != null) {
            tvWeb.text = if (brand.website.isNotBlank()) "Webseite: ${brand.website}" else "Webseite: Noch nicht vom Studio hinterlegt"
        }
    }

    /**
     * Befuellt bottom_help_menu.xml (RegisterActivity & DashboardActivity) dynamisch aus der Cloud.
     */
    fun bindHelpMenuSheet(context: Context, rootView: View, focusSection: String? = null, onClose: (() -> Unit)? = null) {
        val brand = CloudContentSyncManager.brandProfile.value
        val brandName = brand.fullLegalName.ifBlank { brand.shortName.ifBlank { "Studio" } }

        rootView.findViewById<View>(R.id.btnCloseHelpSheet)?.setOnClickListener { onClose?.invoke() }

        val contentAbout = rootView.findViewById<TextView>(R.id.contentAbout)
        val contentPrivacy = rootView.findViewById<TextView>(R.id.contentPrivacy)
        val contentImpressum = rootView.findViewById<TextView>(R.id.contentImpressum)

        contentAbout?.text = buildString {
            append(brandName)
            if (brand.address.isNotBlank()) append("\n").append(brand.address)
            if (brand.openingHours.isNotBlank()) append("\nÖffnungszeiten: ").append(brand.openingHours)
        }
        contentPrivacy?.text = formatLegalTextBody("datenschutz")
        contentImpressum?.text = formatLegalTextBody("impressum")

        // Aufklapp-Logik fuer alle Bereiche
        val pairs = mutableListOf<Pair<View?, View?>>(
            rootView.findViewById<View>(R.id.headerAbout) to contentAbout,
            rootView.findViewById<View>(R.id.headerAboutApp) to rootView.findViewById<View>(R.id.contentAboutApp),
            rootView.findViewById<View>(R.id.headerPrivacy) to contentPrivacy,
            rootView.findViewById<View>(R.id.headerImpressum) to contentImpressum,
            rootView.findViewById<View>(R.id.headerContact) to rootView.findViewById<View>(R.id.contentContact)
        )

        // AGB (Pflicht) sowie aktive optionale Rechtstexte dynamisch ergaenzen
        val parentList = contentPrivacy?.parent as? LinearLayout
        var agbBodyRef: TextView? = null
        if (parentList != null) {
            parentList.findViewWithTag<View>("fk_help_agb_wrap")?.let { parentList.removeView(it) }
            val d = context.resources.displayMetrics.density
            val insertIdx = parentList.indexOfChild(rootView.findViewById(R.id.headerPrivacy)).coerceAtLeast(0)
            val wrap = LinearLayout(context).apply {
                tag = "fk_help_agb_wrap"
                orientation = LinearLayout.VERTICAL
            }
            listOf("agb", "widerruf", "hausordnung", "teilnahmebedingungen", "preisliste_hinweise")
                .filter { isVisibleInHelpMenu(it) }
                .forEach { key ->
                    val title = titleForKey(key)
                    val bodyTv = TextView(context).apply {
                        text = formatLegalTextBody(key)
                        textSize = 14f
                        setTextColor(Color.parseColor("#CBD5E1"))
                        setTextIsSelectable(true)
                        setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (12 * d).toInt())
                        visibility = View.GONE
                    }
                    if (key == "agb") agbBodyRef = bodyTv
                    val hdr = TextView(context).apply {
                        text = title
                        textSize = 18f
                        setTextColor(Color.WHITE)
                        setPadding((12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt())
                    }
                    val div = View(context).apply {
                        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (1 * d).toInt())
                        setBackgroundColor(Color.parseColor("#334155"))
                    }
                    pairs.add(hdr to bodyTv)
                    wrap.addView(hdr)
                    wrap.addView(bodyTv)
                    wrap.addView(div)
                }
            parentList.addView(wrap, insertIdx)
        }

        pairs.forEach { (hdr, body) ->
            hdr?.setOnClickListener {
                val show = body?.visibility != View.VISIBLE
                pairs.forEach { it.second?.visibility = View.GONE }
                if (show) body?.visibility = View.VISIBLE
            }
        }

        // Dynamische Kontakt-Buttons
        rootView.findViewById<Button>(R.id.btnEmail)?.setOnClickListener {
            if (brand.email.isBlank()) {
                Toast.makeText(context, "Kontakt-E-Mail liegt noch nicht vor – bitte an das Studio wenden.", Toast.LENGTH_LONG).show()
            } else {
                try {
                    context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${brand.email}")))
                } catch (_: Exception) {}
            }
        }
        rootView.findViewById<Button>(R.id.btnPhone)?.setOnClickListener {
            if (brand.phone.isBlank()) {
                Toast.makeText(context, "Telefonnummer liegt noch nicht vor – bitte an das Studio wenden.", Toast.LENGTH_LONG).show()
            } else {
                try {
                    context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${brand.phone}")))
                } catch (_: Exception) {}
            }
        }

        // Gewuenschten Bereich direkt aufklappen (z. B. AGB oder Datenschutz in RegisterActivity)
        val focusKey = focusSection?.let { resolveKey(it) }
        when (focusKey) {
            "agb" -> agbBodyRef?.visibility = View.VISIBLE
            "datenschutz" -> contentPrivacy?.visibility = View.VISIBLE
            "impressum" -> contentImpressum?.visibility = View.VISIBLE
        }
    }

    /**
     * Zeigt einen einzelnen Rechtstext oder eine Vertrags-Vorschau in einem festen, scrollbaren Dialog.
     */
    fun showSingleDocumentDialog(context: Context, docNameOrKey: String, customContractText: String? = null) {
        val d = context.resources.displayMetrics.density
        val key = resolveKey(docNameOrKey)
        val isContract = docNameOrKey.contains("vertrag", ignoreCase = true)
        val title = if (isContract) docNameOrKey else titleForKey(key)
        val body = if (isContract && !customContractText.isNullOrBlank()) customContractText else formatLegalTextBody(key)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding((16 * d).toInt(), (14 * d).toInt(), (16 * d).toInt(), (14 * d).toInt())
        }
        val tvTitle = TextView(context).apply {
            text = title
            textSize = 17f
            setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0, 0, 0, (10 * d).toInt())
        }
        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (context.resources.displayMetrics.heightPixels * 0.56f).toInt()
            )
        }
        val tvBody = TextView(context).apply {
            text = body
            textSize = 13.5f
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextIsSelectable(true)
            setLineSpacing(4f, 1.15f)
        }
        scroll.addView(tvBody)

        val btnClose = Button(context).apply {
            text = "Schließen"
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (10 * d).toInt() }
        }
        root.addView(tvTitle)
        root.addView(scroll)
        root.addView(btnClose)

        val dlg = AlertDialog.Builder(context).setView(root).create()
        btnClose.setOnClickListener { dlg.dismiss() }
        dlg.show()
    }
}
