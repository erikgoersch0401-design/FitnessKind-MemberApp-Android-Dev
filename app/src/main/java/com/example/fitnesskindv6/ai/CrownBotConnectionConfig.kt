package com.example.fitnesskindv6.ai

import android.content.Context
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class CrownBotConnectionMode(
    val key: String,
    val displayName: String,
    val shortBadge: String,
    val description: String
) {
    INTERN_CLOUD(
        key = "intern_cloud",
        displayName = "InternCloud (FitnessKind)",
        shortBadge = "InternCloud",
        description = "Nutzt die interne FitnessKind-Cloud (Firestore-Wissen, Verlauf & Profilkontext geraeteuebergreifend)."
    ),
    CLOUD_API_KEY(
        key = "cloud_api_key",
        displayName = "Cloud via API-Keys",
        shortBadge = "Cloud API-Key",
        description = "Verbindet CrownBot per eigenem API-Key direkt mit dem gewaehlten Anbieter (Gemini, OpenAI, Anthropic oder Custom) und lernt mit dessen Cloud-Datenbank."
    ),
    LOCAL_DEVICE(
        key = "local_device",
        displayName = "Lokal (nur dieses Geraet)",
        shortBadge = "Lokal",
        description = "Laeuft vollstaendig auf diesem Geraet ohne Cloud-Uebertragung. Gedaechtnis und Vital-Tipps bleiben lokal gespeichert."
    );

    companion object {
        fun fromKey(key: String?): CrownBotConnectionMode =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: INTERN_CLOUD
    }
}

enum class ExternalAiProvider(
    val key: String,
    val displayName: String,
    val defaultModel: String,
    val defaultEndpoint: String,
    val keyHint: String,
    val keyPortalUrl: String,
    val keyPortalLabel: String,
    val billingOrRenewalUrl: String,
    val billingOrRenewalLabel: String,
    val setupSteps: List<String>,
    val renewalHint: String
) {
    GEMINI(
        key = "gemini",
        displayName = "Google Gemini",
        defaultModel = "gemini-2.0-flash",
        defaultEndpoint = "https://generativelanguage.googleapis.com",
        keyHint = "AIza...",
        keyPortalUrl = "https://aistudio.google.com/app/apikey",
        keyPortalLabel = "Google AI Studio (API-Key erstellen)",
        billingOrRenewalUrl = "https://console.cloud.google.com/billing",
        billingOrRenewalLabel = "Google Cloud Abrechnung & Kontingente",
        setupSteps = listOf(
            "1. Google AI Studio ueber den Link unten oeffnen und mit deinem Google-Konto anmelden.",
            "2. Auf 'Create API key' (API-Schluessel erstellen) klicken und dein Google-Cloud-Projekt waehlen.",
            "3. Den erzeugten Schluessel (beginnt mit 'AIza...') kopieren und oben einfuegen.",
            "4. Auf 'Verbindung testen' und danach auf 'Speichern' tippen."
        ),
        renewalHint = "Gueltigkeit & Verlaengerung: Der Gemini-Key laeuft nicht automatisch ab. Bei Limit-Meldungen (HTTP 429) Kontingent/Abrechnung ueber den Billing-Link pruefen oder neuen Key erzeugen."
    ),
    OPENAI(
        key = "openai",
        displayName = "OpenAI (ChatGPT)",
        defaultModel = "gpt-4o-mini",
        defaultEndpoint = "https://api.openai.com/v1/chat/completions",
        keyHint = "sk-...",
        keyPortalUrl = "https://platform.openai.com/api-keys",
        keyPortalLabel = "OpenAI Platform (API-Keys)",
        billingOrRenewalUrl = "https://platform.openai.com/settings/organization/billing/overview",
        billingOrRenewalLabel = "OpenAI Guthaben & Verlaengerung",
        setupSteps = listOf(
            "1. OpenAI Platform ueber den Link unten oeffnen und anmelden.",
            "2. Auf 'Create new secret key' klicken und einen Namen (z. B. FitnessKind) vergeben.",
            "3. Den Schluessel ('sk-...') sofort kopieren (wird nur einmal angezeigt) und oben einfuegen.",
            "4. Auf 'Verbindung testen' und danach auf 'Speichern' tippen."
        ),
        renewalHint = "Gueltigkeit & Verlaengerung: Der API-Key laeuft nicht ab, benoetigt aber aktives API-Guthaben (Prepaid-Credits). Bei HTTP 401/429 Credits im Billing-Link aufladen oder neuen Key anlegen."
    ),
    ANTHROPIC(
        key = "anthropic",
        displayName = "Anthropic (Claude)",
        defaultModel = "claude-3-5-sonnet-latest",
        defaultEndpoint = "https://api.anthropic.com/v1/messages",
        keyHint = "sk-ant-...",
        keyPortalUrl = "https://console.anthropic.com/settings/keys",
        keyPortalLabel = "Anthropic Console (API-Keys)",
        billingOrRenewalUrl = "https://console.anthropic.com/settings/billing",
        billingOrRenewalLabel = "Anthropic Guthaben & Limits",
        setupSteps = listOf(
            "1. Anthropic Console ueber den Link unten oeffnen und anmelden.",
            "2. Unter 'API Keys' auf 'Create Key' klicken und einen Namen vergeben.",
            "3. Den Schluessel ('sk-ant-...') sofort kopieren und oben einfuegen.",
            "4. Auf 'Verbindung testen' und danach auf 'Speichern' tippen."
        ),
        renewalHint = "Gueltigkeit & Verlaengerung: Key bleibt bis zum manuellen Widerruf gueltig. Bei Limit-Fehlern Guthaben/Plan ueber den Billing-Link verlaengern."
    ),
    CUSTOM(
        key = "custom",
        displayName = "Eigener Anbieter (OpenAI-kompatibel)",
        defaultModel = "gpt-4o-mini",
        defaultEndpoint = "https://api.example.com/v1/chat/completions",
        keyHint = "Eigener API-Key",
        keyPortalUrl = "",
        keyPortalLabel = "",
        billingOrRenewalUrl = "",
        billingOrRenewalLabel = "",
        setupSteps = listOf(
            "1. Admin-/Entwickler-Portal deines eigenen KI-Anbieters (z. B. Mistral, Groq, OpenRouter, eigener Server) oeffnen.",
            "2. Neuen API-Token / Bearer-Key erzeugen und oben im API-Key-Feld eintragen.",
            "3. Vollstaendige Chat-Completions-URL (endet meist auf '/v1/chat/completions') und Modellnamen angeben.",
            "4. Auf 'Verbindung testen' und danach auf 'Speichern' tippen."
        ),
        renewalHint = "Gueltigkeit & Verlaengerung: Ablaufdatum und Token-Rotation richten sich nach deinem Anbieter — abgelaufene Tokens im jeweiligen Portal neu erstellen."
    );

    companion object {
        fun fromKey(key: String?): ExternalAiProvider =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: GEMINI
    }
}

data class CrownBotConnectionSettings(
    val mode: CrownBotConnectionMode,
    val provider: ExternalAiProvider,
    val apiKey: String,
    val customModel: String,
    val customEndpoint: String,
    val lastTestStatus: String,
    val lastTestAtMillis: Long,
    val shareCommunityKnowledge: Boolean = false,
    val shareKnowledgeUpdatedAtMillis: Long = 0L
) {
    val effectiveModel: String
        get() = customModel.trim().ifBlank { provider.defaultModel }

    val effectiveEndpoint: String
        get() = customEndpoint.trim().ifBlank { provider.defaultEndpoint }

    val headerLabel: String
        get() = when (mode) {
            CrownBotConnectionMode.INTERN_CLOUD -> "CrownBot · InternCloud"
            CrownBotConnectionMode.CLOUD_API_KEY -> "CrownBot · Cloud API (${provider.displayName})"
            CrownBotConnectionMode.LOCAL_DEVICE -> "CrownBot · Lokal (nur Geraet)"
        }
}

object CrownBotConnectionStore {

    private const val PREFS_NAME = "crownbot_settings"
    private const val KEY_MODE = "connection_mode"
    private const val KEY_PROVIDER = "external_provider"
    private const val KEY_API_KEY = "external_api_key_local_only"
    private const val KEY_CUSTOM_MODEL = "external_custom_model"
    private const val KEY_CUSTOM_ENDPOINT = "external_custom_endpoint"
    private const val KEY_LOCAL_MEMORY = "local_device_memory"
    private const val KEY_LAST_TEST_STATUS = "last_test_status"
    private const val KEY_LAST_TEST_AT = "last_test_at_millis"
    private const val KEY_SHARE_KNOWLEDGE = "share_community_knowledge_opt_in"
    private const val KEY_SHARE_KNOWLEDGE_AT = "share_community_knowledge_updated_at"

    private val BERLIN_ZONE: ZoneId = ZoneId.of("Europe/Berlin")
    private val TIMESTAMP_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm 'Uhr'", Locale.GERMAN)
    private val TIME_ONLY_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm 'Uhr'", Locale.GERMAN)

    fun formatBerlinTimestamp(millis: Long): String {
        if (millis <= 0L) return "Noch nicht geprueft"
        return Instant.ofEpochMilli(millis).atZone(BERLIN_ZONE).format(TIMESTAMP_FMT)
    }

    fun formatBerlinTimeOnly(millis: Long): String {
        if (millis <= 0L) return "--:-- Uhr"
        return Instant.ofEpochMilli(millis).atZone(BERLIN_ZONE).format(TIME_ONLY_FMT)
    }

    fun maskApiKey(key: String): String {
        val clean = key.trim()
        if (clean.isEmpty()) return "Kein Key hinterlegt"
        if (clean.length <= 8) return "********"
        return "${clean.take(4)}...${clean.takeLast(4)}"
    }

    fun load(context: Context): CrownBotConnectionSettings {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val mode = CrownBotConnectionMode.fromKey(prefs.getString(KEY_MODE, CrownBotConnectionMode.INTERN_CLOUD.key))
        val provider = ExternalAiProvider.fromKey(prefs.getString(KEY_PROVIDER, ExternalAiProvider.GEMINI.key))
        return CrownBotConnectionSettings(
            mode = mode,
            provider = provider,
            apiKey = prefs.getString(KEY_API_KEY, "") ?: "",
            customModel = prefs.getString(KEY_CUSTOM_MODEL, "") ?: "",
            customEndpoint = prefs.getString(KEY_CUSTOM_ENDPOINT, "") ?: "",
            lastTestStatus = prefs.getString(KEY_LAST_TEST_STATUS, "") ?: "",
            lastTestAtMillis = prefs.getLong(KEY_LAST_TEST_AT, 0L),
            shareCommunityKnowledge = prefs.getBoolean(KEY_SHARE_KNOWLEDGE, false),
            shareKnowledgeUpdatedAtMillis = prefs.getLong(KEY_SHARE_KNOWLEDGE_AT, 0L)
        )
    }

    fun save(
        context: Context,
        mode: CrownBotConnectionMode,
        provider: ExternalAiProvider,
        apiKey: String,
        customModel: String,
        customEndpoint: String,
        shareCommunityKnowledge: Boolean? = null
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
            .putString(KEY_MODE, mode.key)
            .putString(KEY_PROVIDER, provider.key)
            .putString(KEY_API_KEY, apiKey.trim())
            .putString(KEY_CUSTOM_MODEL, customModel.trim())
            .putString(KEY_CUSTOM_ENDPOINT, customEndpoint.trim())
        if (shareCommunityKnowledge != null) {
            val effectiveShare = if (mode == CrownBotConnectionMode.LOCAL_DEVICE) false else shareCommunityKnowledge
            editor.putBoolean(KEY_SHARE_KNOWLEDGE, effectiveShare)
            editor.putLong(KEY_SHARE_KNOWLEDGE_AT, System.currentTimeMillis())
        }
        editor.apply()
    }

    fun saveLastTestResult(context: Context, status: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_LAST_TEST_STATUS, status)
            .putLong(KEY_LAST_TEST_AT, System.currentTimeMillis())
            .apply()
    }

    fun getLocalMemory(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_LOCAL_MEMORY, "") ?: ""
    }

    fun appendLocalMemory(context: Context, fact: String): String {
        val clean = fact.trim()
        if (clean.isEmpty()) return getLocalMemory(context)
        val existing = getLocalMemory(context)
        val updated = if (existing.isBlank()) "- $clean" else "$existing\n- $clean"
        val trimmed = updated.takeLast(1500)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_LOCAL_MEMORY, trimmed).apply()
        return trimmed
    }

    fun clearLocalMemory(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_LOCAL_MEMORY).apply()
    }
}
