package com.example.fitnesskindv6.ai

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.LifecycleCoroutineScope
import com.example.fitnesskindv6.R
import kotlinx.coroutines.launch

/**
 * Einheitlicher, fest groessenbegrenzter, scrollbarer Dialog zur Konfiguration
 * der 3 CrownBot-Verbindungsmodi (InternCloud, Cloud via API-Keys, Lokal).
 * Wird gemeinsam von VitalwerteActivity und KiCoachFragment genutzt.
 */
object CrownBotConnectionDialogHelper {

    fun show(
        context: Context,
        lifecycleScope: LifecycleCoroutineScope,
        crownbotClient: CrownbotClient,
        onSaved: (CrownBotConnectionSettings) -> Unit
    ) {
        val current = CrownBotConnectionStore.load(context)
        val density = context.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(14))
        }

        val tvSubtitle = TextView(context).apply {
            text = "Waehle, wie CrownBot verbunden ist und wo gelernt wird. API-Keys werden ausschliesslich lokal auf diesem Geraet gespeichert."
            textSize = 13f
            setTextColor(Color.parseColor("#9CA3AF"))
            setPadding(0, 0, 0, dp(12))
        }
        root.addView(tvSubtitle)

        val radioGroup = RadioGroup(context).apply {
            orientation = RadioGroup.VERTICAL
        }

        val rbIntern = RadioButton(context).apply {
            id = View.generateViewId()
            text = "${CrownBotConnectionMode.INTERN_CLOUD.displayName}\n${CrownBotConnectionMode.INTERN_CLOUD.description}"
            textSize = 13f
            setPadding(dp(8), dp(10), dp(8), dp(10))
        }
        val rbApiKey = RadioButton(context).apply {
            id = View.generateViewId()
            text = "${CrownBotConnectionMode.CLOUD_API_KEY.displayName}\n${CrownBotConnectionMode.CLOUD_API_KEY.description}"
            textSize = 13f
            setPadding(dp(8), dp(10), dp(8), dp(10))
        }
        val rbLocal = RadioButton(context).apply {
            id = View.generateViewId()
            text = "${CrownBotConnectionMode.LOCAL_DEVICE.displayName}\n${CrownBotConnectionMode.LOCAL_DEVICE.description}"
            textSize = 13f
            setPadding(dp(8), dp(10), dp(8), dp(10))
        }

        radioGroup.addView(rbIntern)
        radioGroup.addView(rbApiKey)
        radioGroup.addView(rbLocal)
        root.addView(radioGroup)

        // Konfigurationsbox fuer Cloud via API-Keys
        val apiKeyBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#18202C"))
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), Color.parseColor("#334155"))
            }
        }

        val tvProviderLbl = TextView(context).apply {
            text = "Herausgeber / Cloud-Anbieter"
            textSize = 12f
            setTextColor(Color.parseColor("#CBD5E1"))
        }
        apiKeyBox.addView(tvProviderLbl)

        val providers = ExternalAiProvider.entries
        val spinnerProvider = Spinner(context).apply {
            adapter = ArrayAdapter(
                context,
                android.R.layout.simple_spinner_dropdown_item,
                providers.map { it.displayName }
            )
            setSelection(providers.indexOf(current.provider).coerceAtLeast(0))
        }
        apiKeyBox.addView(spinnerProvider)

        val tvKeyLbl = TextView(context).apply {
            text = "Persoenlicher API-Key (lokal gespeichert · aktuell: ${CrownBotConnectionStore.maskApiKey(current.apiKey)})"
            textSize = 12f
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, dp(10), 0, dp(4))
        }
        apiKeyBox.addView(tvKeyLbl)

        val etApiKey = EditText(context).apply {
            hint = current.provider.keyHint
            setText(current.apiKey)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            textSize = 14f
        }
        apiKeyBox.addView(etApiKey)

        val tvModelLbl = TextView(context).apply {
            text = "Modellname (optional, Standard wird automatisch gesetzt)"
            textSize = 12f
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, dp(8), 0, dp(4))
        }
        apiKeyBox.addView(tvModelLbl)

        val etModel = EditText(context).apply {
            hint = current.provider.defaultModel
            setText(current.customModel)
            textSize = 14f
        }
        apiKeyBox.addView(etModel)

        val tvEndpointLbl = TextView(context).apply {
            text = "Endpunkt-URL (nur bei eigenem Anbieter noetig)"
            textSize = 12f
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, dp(8), 0, dp(4))
        }
        apiKeyBox.addView(tvEndpointLbl)

        val etEndpoint = EditText(context).apply {
            hint = current.provider.defaultEndpoint
            setText(current.customEndpoint)
            textSize = 13f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        apiKeyBox.addView(etEndpoint)

        val tvProviderInfo = TextView(context).apply {
            text = "Im API-Key-Modus nutzt CrownBot direkt die Cloud-Datenbank / das Modell des gewaehlten Herausgebers. Schluessel verlassen dieses Geraet nur fuer Anfragen an diesen Anbieter."
            textSize = 11.5f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, dp(8), 0, 0)
        }
        apiKeyBox.addView(tvProviderInfo)
        root.addView(apiKeyBox)

        // Status- & Test-Bereich
        val tvTestStatus = TextView(context).apply {
            val ts = CrownBotConnectionStore.formatBerlinTimestamp(current.lastTestAtMillis)
            text = if (current.lastTestStatus.isNotBlank()) {
                "Letzter Test ($ts): ${current.lastTestStatus}"
            } else {
                "Status: Noch kein Verbindungstest ausgefuehrt."
            }
            textSize = 12f
            setTextColor(Color.parseColor("#93C5FD"))
            setPadding(0, dp(12), 0, dp(8))
        }
        root.addView(tvTestStatus)

        val btnTest = Button(context).apply {
            text = "Verbindung testen"
            isAllCaps = false
            gravity = Gravity.CENTER
        }
        root.addView(btnTest)

        fun selectedMode(): CrownBotConnectionMode = when (radioGroup.checkedRadioButtonId) {
            rbApiKey.id -> CrownBotConnectionMode.CLOUD_API_KEY
            rbLocal.id -> CrownBotConnectionMode.LOCAL_DEVICE
            else -> CrownBotConnectionMode.INTERN_CLOUD
        }

        fun selectedProvider(): ExternalAiProvider =
            providers.getOrElse(spinnerProvider.selectedItemPosition) { ExternalAiProvider.GEMINI }

        fun syncFieldVisibility() {
            val mode = selectedMode()
            val prov = selectedProvider()
            apiKeyBox.visibility = if (mode == CrownBotConnectionMode.CLOUD_API_KEY) View.VISIBLE else View.GONE
            val showEndpoint = prov == ExternalAiProvider.CUSTOM
            tvEndpointLbl.visibility = if (showEndpoint) View.VISIBLE else View.GONE
            etEndpoint.visibility = if (showEndpoint) View.VISIBLE else View.GONE
            etApiKey.hint = prov.keyHint
            etModel.hint = prov.defaultModel
            etEndpoint.hint = prov.defaultEndpoint
        }

        when (current.mode) {
            CrownBotConnectionMode.INTERN_CLOUD -> radioGroup.check(rbIntern.id)
            CrownBotConnectionMode.CLOUD_API_KEY -> radioGroup.check(rbApiKey.id)
            CrownBotConnectionMode.LOCAL_DEVICE -> radioGroup.check(rbLocal.id)
        }
        syncFieldVisibility()

        radioGroup.setOnCheckedChangeListener { _, _ -> syncFieldVisibility() }
        spinnerProvider.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                syncFieldVisibility()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        btnTest.setOnClickListener {
            CrownBotConnectionStore.save(
                context = context,
                mode = selectedMode(),
                provider = selectedProvider(),
                apiKey = etApiKey.text.toString(),
                customModel = etModel.text.toString(),
                customEndpoint = etEndpoint.text.toString()
            )
            crownbotClient.reloadConnectionSettings()
            btnTest.isEnabled = false
            tvTestStatus.setTextColor(Color.parseColor("#CBD5E1"))
            tvTestStatus.text = "Pruefe Verbindung..."

            lifecycleScope.launch {
                val (ok, msg) = crownbotClient.testConnection()
                val nowStr = CrownBotConnectionStore.formatBerlinTimestamp(System.currentTimeMillis())
                tvTestStatus.setTextColor(if (ok) Color.parseColor("#22C55E") else Color.parseColor("#EF4444"))
                tvTestStatus.text = "Test ($nowStr): $msg"
                btnTest.isEnabled = true
            }
        }

        val scrollContainer = ScrollView(context).apply {
            isFillViewport = true
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(420)
            )
            addView(root)
        }

        AlertDialog.Builder(context, R.style.CustomAlertDialog)
            .setTitle("CrownBot Verbindung")
            .setView(scrollContainer)
            .setPositiveButton("Speichern & Aktivieren") { _, _ ->
                CrownBotConnectionStore.save(
                    context = context,
                    mode = selectedMode(),
                    provider = selectedProvider(),
                    apiKey = etApiKey.text.toString(),
                    customModel = etModel.text.toString(),
                    customEndpoint = etEndpoint.text.toString()
                )
                crownbotClient.reloadConnectionSettings()
                onSaved(CrownBotConnectionStore.load(context))
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }
}
