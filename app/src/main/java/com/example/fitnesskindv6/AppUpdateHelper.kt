package com.example.fitnesskindv6

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.google.firebase.Firebase
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class AndroidUpdateState(
    val ok: Boolean = true,
    val currentVersionName: String = "2.1",
    val currentVersionCode: Long = 1L,
    val currentCommitSha: String = "",
    val remoteVersionName: String = "",
    val remoteVersionCode: Long = 0L,
    val remoteTagName: String = "",
    val remoteCommitSha: String = "",
    val hasUpdate: Boolean = false,
    val updateCount: Int = 0,
    val sourceLabel: String = "",
    val publishedAtBerlin: String = "",
    val apkDownloadUrl: String = "",
    val apkFileName: String = "",
    val apkSizeBytes: Long = 0L,
    val apkSha256: String = "",
    val releasePageUrl: String = "https://github.com/erikgoersch0401-design/FitnessKindV6/releases/latest",
    val releaseNotes: String = "",
    val statusMessage: String = "Aktuellster Stand installiert.",
    val errorMessage: String = "",
    val checkedAtMillis: Long = 0L
)

private data class ApkDownloadProgress(
    val phase: String,
    val percent: Int,
    val downloadedBytes: Long,
    val totalBytes: Long
)

private sealed class ApkDownloadResult {
    data class Success(
        val apkFile: File,
        val actualSizeBytes: Long,
        val actualSha256: String
    ) : ApkDownloadResult()

    data class Error(
        val germanMessage: String
    ) : ApkDownloadResult()

    object Canceled : ApkDownloadResult()
}

object AppUpdateHelper {

    private const val GITHUB_REPO = "erikgoersch0401-design/FitnessKindV6"
    private const val GITHUB_RELEASES_API = "https://api.github.com/repos/$GITHUB_REPO/releases/latest"
    private const val GITHUB_RELEASES_PAGE = "https://github.com/$GITHUB_REPO/releases/latest"

    private const val PREFS_UPDATE_NOTIFY = "app_update_notify_prefs"
    private const val KEY_LAST_NOTIFIED_SIG = "last_notified_version_sig"
    private const val KEY_LAST_CHECKED_AT = "last_checked_at_millis"

    // Rückkehr-nach-Installation & Installations-Erlaubnis Status
    private const val KEY_PENDING_TARGET_CODE = "pending_install_target_code"
    private const val KEY_PENDING_TARGET_NAME = "pending_install_target_name"
    private const val KEY_PENDING_FROM_CODE = "pending_install_from_code"
    private const val KEY_PENDING_STARTED_AT = "pending_install_started_at"
    private const val KEY_PENDING_APK_PATH = "pending_install_apk_path"
    private const val KEY_PENDING_WAITING_PERMISSION = "pending_install_waiting_permission"

    private val _updateState = MutableStateFlow(AndroidUpdateState())
    val updateState: StateFlow<AndroidUpdateState> = _updateState.asStateFlow()

    @Volatile
    private var activePermissionRefreshCallback: (() -> Unit)? = null

    fun getLastCheckedAtMillis(context: Context): Long {
        return context.getSharedPreferences(PREFS_UPDATE_NOTIFY, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_CHECKED_AT, _updateState.value.checkedAtMillis)
    }

    fun clearNotifiedSignature(context: Context) {
        context.getSharedPreferences(PREFS_UPDATE_NOTIFY, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_LAST_NOTIFIED_SIG)
            .apply()
    }

    fun formatBerlinTimestamp(millis: Long): String {
        val safeMs = if (millis > 0L) millis else System.currentTimeMillis()
        val tz = TimeZone.getTimeZone("Europe/Berlin")
        val sdf = SimpleDateFormat("dd.MM.yyyy, HH:mm", Locale.GERMANY).apply {
            timeZone = tz
        }
        val tzShort = if (tz.inDaylightTime(Date(safeMs))) "MESZ" else "MEZ"
        return "${sdf.format(Date(safeMs))} Uhr ($tzShort)"
    }

    private fun formatIsoToBerlin(iso: String): String {
        val clean = iso.trim()
        if (clean.isBlank()) return ""
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'"
        )
        for (pattern in patterns) {
            try {
                val parser = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = parser.parse(clean) ?: continue
                return formatBerlinTimestamp(parsed.time)
            } catch (_: Exception) {
            }
        }
        return clean
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(Locale.GERMANY, "%.1f MB", mb)
        } else {
            val kb = bytes / 1024.0
            String.format(Locale.GERMANY, "%.0f KB", kb)
        }
    }

    fun hasInstallPermission(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()
    }

    fun openInstallPermissionSettings(activity: AppCompatActivity, verifiedApkPath: String? = null): Boolean {
        val prefs = activity.getSharedPreferences(PREFS_UPDATE_NOTIFY, Context.MODE_PRIVATE)
        prefs.edit().apply {
            putBoolean(KEY_PENDING_WAITING_PERMISSION, true)
            if (!verifiedApkPath.isNullOrBlank()) {
                putString(KEY_PENDING_APK_PATH, verifiedApkPath)
            }
            apply()
        }
        return try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${activity.packageName}")
                )
            } else {
                Intent(Settings.ACTION_SECURITY_SETTINGS)
            }
            activity.startActivity(intent)
            true
        } catch (_: Exception) {
            try {
                activity.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    fun getInstalledVersion(context: Context): Pair<String, Long> {
        return try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            val name = info.versionName ?: BuildConfig.VERSION_NAME
            name to code
        } catch (_: Exception) {
            BuildConfig.VERSION_NAME to BuildConfig.VERSION_CODE.toLong()
        }
    }

    private fun maybeNotifyAboutUpdate(context: Context, state: AndroidUpdateState) {
        val prefs = context.getSharedPreferences(PREFS_UPDATE_NOTIFY, Context.MODE_PRIVATE)
        prefs.edit().putLong(KEY_LAST_CHECKED_AT, state.checkedAtMillis).apply()

        if (!state.hasUpdate || state.remoteVersionCode <= state.currentVersionCode) {
            prefs.edit().remove(KEY_LAST_NOTIFIED_SIG).apply()
            com.example.fitnesskindv6.ai.NotificationHelper.cancelAppUpdateNotification(context)
            return
        }

        if (!com.example.fitnesskindv6.ai.NotificationHelper.isAppUpdateNotificationEnabled(context)) {
            com.example.fitnesskindv6.ai.NotificationHelper.cancelAppUpdateNotification(context)
            return
        }

        val versionSig = "${state.remoteVersionCode}|${state.updateCount}"
        val lastSig = prefs.getString(KEY_LAST_NOTIFIED_SIG, "") ?: ""
        if (versionSig == lastSig) return

        val labelVer = buildVersionLabel(state.remoteVersionName, state.remoteVersionCode)
        com.example.fitnesskindv6.ai.NotificationHelper.showAppUpdateNotification(
            context = context,
            versionLabel = labelVer,
            updateCount = state.updateCount,
            releaseNotes = state.releaseNotes
        )
        prefs.edit().putString(KEY_LAST_NOTIFIED_SIG, versionSig).apply()
    }

    private fun buildVersionLabel(name: String, code: Long): String {
        val clean = name.trim()
        return when {
            clean.isNotBlank() && code > 0L -> "v$clean (Build $code)"
            clean.isNotBlank() -> clean
            code > 0L -> "Build $code"
            else -> "Unbekannt"
        }
    }

    /**
     * Wird aus CloudContentSyncManager aufgerufen.
     * Vergleich AUSSCHLIESSLICH ueber versionCode (kein String-Vergleich auf versionName -> keine Endlosschleife).
     */
    fun applyCloudConfigSnapshot(context: Context, config: GlobalDashboardConfig) {
        val (curName, curCode) = getInstalledVersion(context)
        val existing = _updateState.value
        // Niemals einen bereits neueren GitHub-Release-Stand durch einen aelteren Firestore-Snapshot ueberschreiben
        if (existing.ok && existing.remoteVersionCode > config.androidLatestVersionCode && existing.remoteVersionCode > 0L) {
            return
        }
        val remCode = config.androidLatestVersionCode
        val hasUpdate = remCode > curCode && remCode > 0L
        val count = if (hasUpdate) maxOf(1, config.androidUpdateCommitCount) else 0
        val labelVer = buildVersionLabel(config.androidLatestVersionName, remCode)
        val ts = formatBerlinTimestamp(if (config.updatedAt > 0L) config.updatedAt else System.currentTimeMillis())
        val msg = if (hasUpdate) {
            if (count == 1) "1 neuer Commit verfügbar: $labelVer" else "$count neue Commits verfügbar: $labelVer"
        } else {
            "Du nutzt bereits den aktuellsten Stand ($curName · Build $curCode)."
        }
        val next = AndroidUpdateState(
            ok = true,
            currentVersionName = curName,
            currentVersionCode = curCode,
            currentCommitSha = BuildConfig.APP_GIT_COMMIT,
            remoteVersionName = config.androidLatestVersionName,
            remoteVersionCode = remCode,
            remoteTagName = config.androidReleaseTag,
            hasUpdate = hasUpdate,
            updateCount = count,
            sourceLabel = "Firestore Cloud-Konfiguration",
            publishedAtBerlin = ts,
            apkDownloadUrl = config.androidApkDownloadUrl,
            apkSizeBytes = config.androidApkSizeBytes,
            apkSha256 = config.androidApkSha256,
            releaseNotes = config.androidReleaseNotes,
            statusMessage = msg,
            errorMessage = "",
            checkedAtMillis = System.currentTimeMillis()
        )
        _updateState.value = next
        maybeNotifyAboutUpdate(context, next)
    }

    /**
     * Prueft GitHub Releases (+ release-meta.json + GitHub Compare API fuer echte Commits)
     * sowie optional Firestore admin_config/global_dashboard und vergleicht STRIKT nur ueber versionCode.
     */
    suspend fun checkForUpdatesNow(context: Context): AndroidUpdateState = withContext(Dispatchers.IO) {
        val (curName, curCode) = getInstalledVersion(context)
        val nowMs = System.currentTimeMillis()

        // 1. Primaerquelle: GitHub Releases (fester Release-Keystore, release-meta.json, exakte Groesse & SHA-256)
        val ghResult = fetchLatestGithubReleaseApk(curName, curCode, nowMs)

        // 2. Sekundaerquelle: Firestore admin_config/global_dashboard (nur uebernehmen, wenn versionCode strikt hoeher)
        var fsCandidate: AndroidUpdateState? = null
        try {
            val doc = Firebase.firestore
                .collection("admin_config")
                .document("global_dashboard")
                .get(Source.SERVER)
                .await()

            if (doc != null && doc.exists()) {
                val remCode = (doc.get("androidLatestVersionCode") as? Number)?.toLong()
                    ?: doc.getString("androidLatestVersionCode")?.toLongOrNull()
                    ?: 0L
                val remName = doc.getString("androidLatestVersionName")?.trim().orEmpty()
                val remTag = doc.getString("androidReleaseTag")?.trim().orEmpty()
                val rawCount = (doc.get("androidUpdateCommitCount") as? Number)?.toInt()
                    ?: doc.getString("androidUpdateCommitCount")?.toIntOrNull()
                    ?: 0
                val apkUrl = doc.getString("androidApkDownloadUrl")?.trim().orEmpty()
                val apkSize = (doc.get("androidApkSizeBytes") as? Number)?.toLong()
                    ?: doc.getString("androidApkSizeBytes")?.toLongOrNull()
                    ?: 0L
                val apkSha = doc.getString("androidApkSha256")?.trim().orEmpty()
                val notes = doc.getString("androidReleaseNotes")?.trim().orEmpty()
                val updatedAt = (doc.get("androidReleaseUpdatedAt") as? Number)?.toLong()
                    ?: (doc.get("updatedAt") as? Number)?.toLong()
                    ?: nowMs

                if (remCode > 0L && apkUrl.isNotBlank()) {
                    val hasUpdate = remCode > curCode
                    val count = if (hasUpdate) maxOf(1, rawCount) else 0
                    val labelVer = buildVersionLabel(remName, remCode)
                    val msg = if (hasUpdate) {
                        if (count == 1) "1 neuer Commit verfügbar: $labelVer" else "$count neue Commits verfügbar: $labelVer"
                    } else {
                        "Du nutzt bereits den aktuellsten Stand ($curName · Build $curCode)."
                    }
                    fsCandidate = AndroidUpdateState(
                        ok = true,
                        currentVersionName = curName,
                        currentVersionCode = curCode,
                        currentCommitSha = BuildConfig.APP_GIT_COMMIT,
                        remoteVersionName = remName,
                        remoteVersionCode = remCode,
                        remoteTagName = remTag,
                        hasUpdate = hasUpdate,
                        updateCount = count,
                        sourceLabel = "Firestore Cloud-Konfiguration",
                        publishedAtBerlin = formatBerlinTimestamp(updatedAt),
                        apkDownloadUrl = apkUrl,
                        apkSizeBytes = apkSize,
                        apkSha256 = apkSha,
                        releaseNotes = notes,
                        statusMessage = msg,
                        errorMessage = "",
                        checkedAtMillis = nowMs
                    )
                }
            }
        } catch (_: Exception) {
            // Firestore optional – GitHub Release bleibt Primaerquelle
        }

        val chosen = when {
            ghResult != null && ghResult.ok && fsCandidate != null -> {
                if (fsCandidate.remoteVersionCode > ghResult.remoteVersionCode) fsCandidate else ghResult
            }
            ghResult != null && ghResult.ok -> ghResult
            fsCandidate != null -> fsCandidate
            ghResult != null -> ghResult
            else -> AndroidUpdateState(
                ok = false,
                currentVersionName = curName,
                currentVersionCode = curCode,
                currentCommitSha = BuildConfig.APP_GIT_COMMIT,
                hasUpdate = false,
                updateCount = 0,
                sourceLabel = "GitHub Releases",
                statusMessage = "Update-Prüfung fehlgeschlagen (Build $curCode).",
                errorMessage = "Keine Verbindung zu GitHub oder Firebase. Bitte Internetverbindung prüfen und erneut versuchen.",
                checkedAtMillis = nowMs
            )
        }

        _updateState.value = chosen
        maybeNotifyAboutUpdate(context, chosen)
        chosen
    }

    /**
     * Automatischer Start-Check (z. B. beim Oeffnen von ProfileActivity/LoginActivity),
     * damit der rote Update-Zaehler sofort nach einem neuen Build erscheint, ohne das API-Limit zu sprengen.
     */
    suspend fun checkForUpdatesIfStale(context: Context, minIntervalMs: Long = 60_000L): AndroidUpdateState {
        val lastMs = getLastCheckedAtMillis(context)
        val cur = _updateState.value
        if (lastMs > 0L && (System.currentTimeMillis() - lastMs) < minIntervalMs && cur.checkedAtMillis > 0L) {
            return cur
        }
        return checkForUpdatesNow(context)
    }

    private fun openHttpGet(
        urlStr: String,
        acceptHeader: String = "application/vnd.github+json",
        readTimeoutMs: Int = 20000
    ): HttpURLConnection {
        var currentUrl = urlStr
        var redirects = 0
        while (redirects < 6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = readTimeoutMs
                instanceFollowRedirects = false
                setRequestProperty("Accept", acceptHeader)
                setRequestProperty("User-Agent", "FitnessKindV6-Updater/${BuildConfig.VERSION_CODE}")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("Weiterleitung ohne Ziel-URL (HTTP $code)")
                currentUrl = URL(URL(currentUrl), loc).toString()
                redirects++
                continue
            }
            return conn
        }
        throw IllegalStateException("Zu viele Weiterleitungen beim Abrufen von $urlStr")
    }

    /**
     * Zero-Rate-Limit Fallback ueber https://github.com/.../releases/latest/download/release-meta.json:
     * funktioniert auch dann zuverlaessig, wenn api.github.com ueber Mobilfunk-NAT HTTP 403 (Rate Limit) liefert.
     */
    private fun fetchLatestFromDirectReleaseMeta(curName: String, curCode: Long, nowMs: Long): AndroidUpdateState? {
        return try {
            val directMetaUrl = "https://github.com/$GITHUB_REPO/releases/latest/download/release-meta.json"
            val conn = openHttpGet(directMetaUrl, "application/json", 20000)
            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                return null
            }
            val raw = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val meta = JSONObject(raw)
            val remCode = meta.optLong("versionCode", 0L)
            val tagName = meta.optString("tagName", "").trim()
            val apkFileName = meta.optString("apkFileName", "").trim()
            if (remCode <= 0L || tagName.isBlank() || apkFileName.isBlank()) return null

            val remVersionName = meta.optString("versionName", tagName).trim().ifBlank { tagName }
            val remCommitSha = meta.optString("commitSha", "").trim()
            val expectedSize = meta.optLong("apkSizeBytes", 0L)
            val expectedSha = meta.optString("apkSha256", "").trim()
            val metaCommitCount = meta.optInt("commitCount", 1).coerceAtLeast(1)
            val publishedBerlin = meta.optString("publishedAtBerlin", "").trim()
                .ifBlank { formatIsoToBerlin(meta.optString("publishedAtIso", "")) }
                .ifBlank { formatBerlinTimestamp(nowMs) }
            val releaseNotes = meta.optString("releaseNotes", "").trim()
            val apkUrl = "https://github.com/$GITHUB_REPO/releases/download/$tagName/$apkFileName"
            val hasUpdate = remCode > curCode
            val labelVer = buildVersionLabel(remVersionName, remCode)
            val count = if (hasUpdate) metaCommitCount else 0
            val statusMsg = if (hasUpdate) {
                if (count == 1) "1 neuer Commit verfügbar: $labelVer" else "$count neue Commits verfügbar: $labelVer"
            } else {
                "Du nutzt bereits den aktuellsten Stand ($curName · Build $curCode)."
            }
            AndroidUpdateState(
                ok = true,
                currentVersionName = curName,
                currentVersionCode = curCode,
                currentCommitSha = BuildConfig.APP_GIT_COMMIT,
                remoteVersionName = remVersionName,
                remoteVersionCode = remCode,
                remoteTagName = tagName,
                remoteCommitSha = remCommitSha,
                hasUpdate = hasUpdate,
                updateCount = count,
                sourceLabel = "GitHub Releases Direkt (release-meta.json)",
                publishedAtBerlin = publishedBerlin,
                apkDownloadUrl = apkUrl,
                apkFileName = apkFileName,
                apkSizeBytes = expectedSize,
                apkSha256 = expectedSha,
                releasePageUrl = "https://github.com/$GITHUB_REPO/releases/tag/$tagName",
                releaseNotes = releaseNotes,
                statusMessage = statusMsg,
                errorMessage = "",
                checkedAtMillis = nowMs
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchLatestGithubReleaseApk(curName: String, curCode: Long, nowMs: Long): AndroidUpdateState {
        return try {
            val conn = openHttpGet(GITHUB_RELEASES_API)
            val httpCode = conn.responseCode
            if (httpCode !in 200..299) {
                conn.disconnect()
                // Bei GitHub-API-Limit (403) oder voruebergehendem API-Fehler direkt release-meta.json laden!
                val directFallback = fetchLatestFromDirectReleaseMeta(curName, curCode, nowMs)
                if (directFallback != null) return directFallback
                val errText = when (httpCode) {
                    403 -> "GitHub-API-Limit kurzzeitig erreicht (HTTP 403). Bitte in wenigen Minuten erneut prüfen."
                    404 -> "Noch kein veröffentlichtes Release auf GitHub gefunden (HTTP 404)."
                    else -> "GitHub-Server meldet Fehler HTTP $httpCode."
                }
                return AndroidUpdateState(
                    ok = false,
                    currentVersionName = curName,
                    currentVersionCode = curCode,
                    currentCommitSha = BuildConfig.APP_GIT_COMMIT,
                    sourceLabel = "GitHub Releases",
                    statusMessage = "Update-Prüfung fehlgeschlagen.",
                    errorMessage = errText,
                    checkedAtMillis = nowMs
                )
            }

            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val json = JSONObject(body)
            val tagName = json.optString("tag_name", "").trim()
            val releaseTitle = json.optString("name", tagName).trim()
            val releaseBody = json.optString("body", "").trim()
            val releaseHtmlUrl = json.optString("html_url", GITHUB_RELEASES_PAGE).trim().ifBlank { GITHUB_RELEASES_PAGE }
            val publishedAtIso = json.optString("published_at", "").trim()

            val assets = json.optJSONArray("assets")
            var apkUrl = ""
            var apkName = ""
            var apkAssetSize = 0L
            var apkAssetDigest = ""
            var metaJsonUrl = ""

            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "").trim()
                    val dl = asset.optString("browser_download_url", "").trim()
                    if (name.equals("release-meta.json", ignoreCase = true) && dl.isNotBlank()) {
                        metaJsonUrl = dl
                    } else if (dl.endsWith(".apk", ignoreCase = true) && apkUrl.isBlank()) {
                        apkUrl = dl
                        apkName = name
                        apkAssetSize = asset.optLong("size", 0L)
                        val rawDigest = asset.optString("digest", "").trim()
                        if (rawDigest.startsWith("sha256:", ignoreCase = true)) {
                            apkAssetDigest = rawDigest.substringAfter(":").trim()
                        }
                    }
                }
            }

            // 1. Lade release-meta.json (exakte versionCode, SHA-256, Groesse, echte Commit-Zahl, Zeitstempel)
            var metaObj: JSONObject? = null
            if (metaJsonUrl.isNotBlank()) {
                try {
                    val metaConn = openHttpGet(metaJsonUrl, "application/json")
                    if (metaConn.responseCode in 200..299) {
                        val metaRaw = metaConn.inputStream.bufferedReader().use { it.readText() }
                        metaObj = JSONObject(metaRaw)
                    }
                    metaConn.disconnect()
                } catch (_: Exception) {
                }
            }

            // 2. Fallback: strukturierte Metadaten aus Release-Body (<!-- FK_RELEASE_META ... -->)
            val bodyVersionCode = Regex("""versionCode\s*[:=]\s*(\d+)""", RegexOption.IGNORE_CASE)
                .find(releaseBody)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
            val tagVersionCode = Regex("""-b(\d+)$""").find(tagName)?.groupValues?.getOrNull(1)?.toLongOrNull()
                ?: Regex("""v(\d+)""").find(tagName)?.groupValues?.getOrNull(1)?.toLongOrNull()
                ?: 0L

            val remCode = metaObj?.optLong("versionCode", 0L)?.takeIf { it > 0L }
                ?: bodyVersionCode.takeIf { it > 0L }
                ?: tagVersionCode

            val remVersionName = metaObj?.optString("versionName", "")?.trim().orEmpty()
                .ifBlank {
                    Regex("""versionName\s*[:=]\s*([^\s]+)""", RegexOption.IGNORE_CASE)
                        .find(releaseBody)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                }
                .ifBlank { releaseTitle.ifBlank { tagName } }

            val remCommitSha = metaObj?.optString("commitSha", "")?.trim().orEmpty()
                .ifBlank {
                    Regex("""commitSha\s*[:=]\s*([0-9a-f]{7,40})""", RegexOption.IGNORE_CASE)
                        .find(releaseBody)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                }

            val expectedSize = metaObj?.optLong("apkSizeBytes", 0L)?.takeIf { it > 0L }
                ?: apkAssetSize.takeIf { it > 0L }
                ?: Regex("""apkSizeBytes\s*[:=]\s*(\d+)""", RegexOption.IGNORE_CASE)
                    .find(releaseBody)?.groupValues?.getOrNull(1)?.toLongOrNull()
                ?: 0L

            val expectedSha256 = metaObj?.optString("apkSha256", "")?.trim().orEmpty()
                .ifBlank { apkAssetDigest }
                .ifBlank {
                    Regex("""apkSha256\s*[:=]\s*([0-9a-fA-F]{64})""", RegexOption.IGNORE_CASE)
                        .find(releaseBody)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                }

            val metaCommitCount = metaObj?.optInt("commitCount", 0)?.takeIf { it > 0 }
                ?: Regex("""commitCount\s*[:=]\s*(\d+)""", RegexOption.IGNORE_CASE)
                    .find(releaseBody)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: 0

            val publishedBerlin = metaObj?.optString("publishedAtBerlin", "")?.trim().orEmpty()
                .ifBlank { formatIsoToBerlin(publishedAtIso) }
                .ifBlank { formatBerlinTimestamp(nowMs) }

            val cleanNotes = metaObj?.optString("releaseNotes", "")?.trim().orEmpty()
                .ifBlank { releaseBody.substringBefore("<!-- FK_RELEASE_META").trim() }

            if (apkUrl.isBlank()) {
                return AndroidUpdateState(
                    ok = false,
                    currentVersionName = curName,
                    currentVersionCode = curCode,
                    currentCommitSha = BuildConfig.APP_GIT_COMMIT,
                    remoteVersionName = remVersionName,
                    remoteVersionCode = remCode,
                    remoteTagName = tagName,
                    releasePageUrl = releaseHtmlUrl,
                    sourceLabel = "GitHub Releases",
                    publishedAtBerlin = publishedBerlin,
                    statusMessage = "Release $tagName gefunden, aber ohne APK-Datei.",
                    errorMessage = "Im aktuellen GitHub-Release ($tagName) ist noch keine .apk-Datei angehängt.",
                    checkedAtMillis = nowMs
                )
            }

            // STRIKTER versionCode-Vergleich gegen Endlosschleife!
            val hasUpdate = remCode > curCode && remCode > 0L

            // Echte Commit-Anzahl mit Quelle bestimmen (wie Windows-Updater: Compare API -> release-meta.json)
            var realCommitCount = 0
            var sourceLabel = if (metaObj != null) "GitHub Releases (release-meta.json)" else "GitHub Releases"
            if (hasUpdate) {
                val installedSha = BuildConfig.APP_GIT_COMMIT.trim()
                if (installedSha.length >= 7 && remCommitSha.length >= 7 && !installedSha.equals(remCommitSha, ignoreCase = true)) {
                    val compareCount = fetchRealCompareCommitCount(installedSha, remCommitSha)
                    if (compareCount > 0) {
                        realCommitCount = compareCount
                        sourceLabel = "GitHub Releases & Compare API"
                    }
                }
                if (realCommitCount <= 0) {
                    realCommitCount = maxOf(1, metaCommitCount)
                }
            }

            val labelVer = buildVersionLabel(remVersionName, remCode)
            val statusMsg = if (hasUpdate) {
                if (realCommitCount == 1) {
                    "1 neuer Commit verfügbar: $labelVer"
                } else {
                    "$realCommitCount neue Commits verfügbar: $labelVer"
                }
            } else {
                "Du nutzt bereits den aktuellsten Stand ($curName · Build $curCode)."
            }

            AndroidUpdateState(
                ok = true,
                currentVersionName = curName,
                currentVersionCode = curCode,
                currentCommitSha = BuildConfig.APP_GIT_COMMIT,
                remoteVersionName = remVersionName,
                remoteVersionCode = remCode,
                remoteTagName = tagName,
                remoteCommitSha = remCommitSha,
                hasUpdate = hasUpdate,
                updateCount = realCommitCount,
                sourceLabel = sourceLabel,
                publishedAtBerlin = publishedBerlin,
                apkDownloadUrl = apkUrl,
                apkFileName = apkName,
                apkSizeBytes = expectedSize,
                apkSha256 = expectedSha256,
                releasePageUrl = releaseHtmlUrl,
                releaseNotes = cleanNotes,
                statusMessage = statusMsg,
                errorMessage = "",
                checkedAtMillis = nowMs
            )
        } catch (e: UnknownHostException) {
            AndroidUpdateState(
                ok = false,
                currentVersionName = curName,
                currentVersionCode = curCode,
                currentCommitSha = BuildConfig.APP_GIT_COMMIT,
                sourceLabel = "GitHub Releases",
                statusMessage = "Keine Internetverbindung.",
                errorMessage = "GitHub ist nicht erreichbar (offline oder DNS-Fehler). Bitte Internetverbindung prüfen.",
                checkedAtMillis = nowMs
            )
        } catch (e: SocketTimeoutException) {
            AndroidUpdateState(
                ok = false,
                currentVersionName = curName,
                currentVersionCode = curCode,
                currentCommitSha = BuildConfig.APP_GIT_COMMIT,
                sourceLabel = "GitHub Releases",
                statusMessage = "Zeitüberschreitung bei der Update-Suche.",
                errorMessage = "Die Verbindung zu GitHub hat zu lange gedauert (Timeout). Bitte erneut versuchen.",
                checkedAtMillis = nowMs
            )
        } catch (e: Exception) {
            AndroidUpdateState(
                ok = false,
                currentVersionName = curName,
                currentVersionCode = curCode,
                currentCommitSha = BuildConfig.APP_GIT_COMMIT,
                sourceLabel = "GitHub Releases",
                statusMessage = "Update-Suche fehlgeschlagen.",
                errorMessage = "Fehler beim Abrufen der Release-Daten: ${e.localizedMessage ?: e.javaClass.simpleName}",
                checkedAtMillis = nowMs
            )
        }
    }

    private fun fetchRealCompareCommitCount(baseSha: String, headSha: String): Int {
        return try {
            val conn = openHttpGet("https://api.github.com/repos/$GITHUB_REPO/compare/$baseSha...$headSha")
            if (conn.responseCode !in 200..299) {
                conn.disconnect()
                return 0
            }
            val raw = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val obj = JSONObject(raw)
            val commits = obj.optJSONArray("commits")
            var codeCommits = 0
            if (commits != null) {
                for (i in 0 until commits.length()) {
                    val item = commits.optJSONObject(i) ?: continue
                    val msg = item.optJSONObject("commit")?.optString("message", "")
                        ?.lineSequence()?.firstOrNull()?.trim().orEmpty()
                    if (msg.isNotBlank() && !Regex("""^(docs:\s*update README|Merge\b|Coding Bro)""", RegexOption.IGNORE_CASE).containsMatchIn(msg)) {
                        codeCommits++
                    }
                }
            }
            if (codeCommits > 0) codeCommits else obj.optInt("ahead_by", 0).coerceAtLeast(0)
        } catch (_: Exception) {
            0
        }
    }

    private val sha256HexRegex = Regex("^[0-9a-fA-F]{64}$")

    /**
     * Pflichtpruefung fuer GitHub- UND Firestore/Cloud-Pfad:
     * Ohne gueltige https://-URL, gueltige Dateigroesse (>= 1 MB) und gueltige 64-stellige SHA-256-Pruefsumme
     * werden Download und Installation strikt abgelehnt.
     */
    fun validateMandatoryIntegrityMetadata(state: AndroidUpdateState): String? {
        val url = state.apkDownloadUrl.trim()
        if (!url.startsWith("https://", ignoreCase = true)) {
            return "Download abgelehnt: Ungültiger Download-Link (erwartet https://). Ursache: Release-Link fehlt oder nutzt kein HTTPS. Nächster Schritt: Gültigen https://-Link im GitHub-Release oder Studio Manager (Inhalt-Editor -> App-Update / Release-Metadaten) hinterlegen."
        }
        if (state.apkSizeBytes < 1_000_000L) {
            return "Download abgelehnt: Erwartete Dateigröße fehlt oder ist ungültig (${state.apkSizeBytes} Bytes). Ursache: Ohne geprüfte Byte-Größe (mind. 1 MB) lässt sich eine unvollständige APK nicht ausschließen. Nächster Schritt: Exakte Byte-Größe in release-meta.json oder im Studio Manager (App-Update / Release-Metadaten) hinterlegen und erneut prüfen."
        }
        val expectedSha = state.apkSha256.trim()
        if (!sha256HexRegex.matches(expectedSha)) {
            val foundDesc = if (expectedSha.isBlank()) "leer" else "${expectedSha.length} Zeichen"
            return "Download abgelehnt: SHA-256-Prüfsumme fehlt oder ist ungültig (erwartet: genau 64 Hex-Zeichen, gefunden: $foundDesc). Ursache: Ungeprüfte APKs werden aus Sicherheitsgründen nicht installiert. Nächster Schritt: Gültige 64-stellige SHA-256-Prüfsumme in release-meta.json oder im Studio Manager hinterlegen und erneut prüfen."
        }
        return null
    }

    private suspend fun downloadAndVerifyApk(
        context: Context,
        state: AndroidUpdateState,
        onProgress: (ApkDownloadProgress) -> Unit
    ): ApkDownloadResult = withContext(Dispatchers.IO) {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Alte Zwischenstaende aufraeumen
        updatesDir.listFiles()?.forEach { old ->
            if (old.name.endsWith(".part")) old.delete()
        }

        val targetCode = state.remoteVersionCode.coerceAtLeast(1L)
        val partFile = File(updatesDir, "fitnesskind-release-b$targetCode.apk.part")
        val finalFile = File(updatesDir, "fitnesskind-release-b$targetCode.apk")

        // Pflichtpruefung VOR Download (gilt fuer GitHub- UND Cloud-Pfad)
        val preCheckError = validateMandatoryIntegrityMetadata(state)
        if (preCheckError != null) {
            partFile.delete()
            finalFile.delete()
            return@withContext ApkDownloadResult.Error(preCheckError)
        }

        val expectedSizeBytes = state.apkSizeBytes
        val expectedSha = state.apkSha256.trim().lowercase(Locale.ROOT)

        var conn: HttpURLConnection? = null
        try {
            onProgress(ApkDownloadProgress("Verbinde mit Release-Server…", 0, 0L, expectedSizeBytes))
            conn = openHttpGet(state.apkDownloadUrl, "application/octet-stream", 45000)
            val httpCode = conn.responseCode
            if (httpCode !in 200..299) {
                partFile.delete()
                finalFile.delete()
                return@withContext ApkDownloadResult.Error(
                    "Download fehlgeschlagen: Server antwortete mit HTTP $httpCode. Nächster Schritt: Internetverbindung oder Release-Link prüfen und erneut versuchen."
                )
            }

            val contentLen = conn.contentLengthLong
            if (contentLen > 0L && contentLen != expectedSizeBytes) {
                partFile.delete()
                finalFile.delete()
                return@withContext ApkDownloadResult.Error(
                    "Download abgelehnt: Server meldet ${formatBytes(contentLen)} ($contentLen Bytes), erwartet wurden ${formatBytes(expectedSizeBytes)} ($expectedSizeBytes Bytes). Datei wurde verworfen. Nächster Schritt: Release-Metadaten (Dateigröße) prüfen."
                )
            }

            val sha256Digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            var lastPct = -1
            var lastEmitMs = 0L

            conn.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buf = ByteArray(32768)
                    while (true) {
                        if (!currentCoroutineContext().isActive) {
                            partFile.delete()
                            return@withContext ApkDownloadResult.Canceled
                        }
                        val read = input.read(buf)
                        if (read < 0) break
                        if (read == 0) continue
                        output.write(buf, 0, read)
                        sha256Digest.update(buf, 0, read)
                        downloaded += read

                        val now = System.currentTimeMillis()
                        val pct = ((downloaded * 100L) / expectedSizeBytes).toInt().coerceIn(0, 99)
                        if (pct != lastPct || (now - lastEmitMs) >= 250L) {
                            lastPct = pct
                            lastEmitMs = now
                            val phaseText = "Lade Release-APK (${formatBytes(downloaded)} / ${formatBytes(expectedSizeBytes)})"
                            onProgress(ApkDownloadProgress(phaseText, pct, downloaded, expectedSizeBytes))
                        }
                    }
                    output.flush()
                }
            }

            onProgress(ApkDownloadProgress("Prüfe Dateigröße & SHA-256-Prüfsumme…", 100, downloaded, expectedSizeBytes))

            // 1. Strikte Pflicht-Groessenpruefung (lehnt auch halbe/beschaedigte APKs strikt ab)
            val actualSize = partFile.length()
            if (actualSize < 1_000_000L || actualSize != expectedSizeBytes) {
                partFile.delete()
                finalFile.delete()
                return@withContext ApkDownloadResult.Error(
                    "Installation abgelehnt: Dateigröße stimmt nicht überein (erwartet: ${formatBytes(expectedSizeBytes)} / $expectedSizeBytes Bytes, geladen: ${formatBytes(actualSize)} / $actualSize Bytes). Datei wurde verworfen. Nächster Schritt: Stabile Verbindung sicherstellen und Download erneut starten."
                )
            }
            if (contentLen > 0L && actualSize != contentLen) {
                partFile.delete()
                finalFile.delete()
                return@withContext ApkDownloadResult.Error(
                    "Installation abgelehnt: Download wurde vorzeitig beendet (${formatBytes(actualSize)} von ${formatBytes(contentLen)} geladen). Datei wurde verworfen. Nächster Schritt: Download erneut starten."
                )
            }

            // 2. Strikte Pflicht-SHA-256-Pruefung (ohne 64-Hex-Treffer keine Installation!)
            val actualSha256 = sha256Digest.digest().joinToString("") { "%02x".format(it) }
            if (!sha256HexRegex.matches(expectedSha) || !actualSha256.equals(expectedSha, ignoreCase = true)) {
                partFile.delete()
                finalFile.delete()
                return@withContext ApkDownloadResult.Error(
                    "Installation abgelehnt: SHA-256-Prüfsumme stimmt nicht überein (erwartet: ${expectedSha.take(12)}…, erhalten: ${actualSha256.take(12)}…). Datei wurde aus Sicherheitsgründen verworfen. Nächster Schritt: Release-SHA-256 prüfen und Download erneut starten."
                )
            }

            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }

            ApkDownloadResult.Success(
                apkFile = finalFile,
                actualSizeBytes = actualSize,
                actualSha256 = actualSha256
            )
        } catch (_: CancellationException) {
            partFile.delete()
            ApkDownloadResult.Canceled
        } catch (_: UnknownHostException) {
            partFile.delete()
            ApkDownloadResult.Error("Download unterbrochen: Keine Internetverbindung. Nächster Schritt: Verbindung prüfen und erneut versuchen.")
        } catch (_: SocketTimeoutException) {
            partFile.delete()
            ApkDownloadResult.Error("Download abgebrochen: Zeitüberschreitung beim Laden der APK-Datei. Nächster Schritt: Erneut versuchen.")
        } catch (e: Exception) {
            partFile.delete()
            ApkDownloadResult.Error("Fehler beim Herunterladen oder Prüfen: ${e.localizedMessage ?: e.javaClass.simpleName}. Datei wurde verworfen.")
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    private fun launchVerifiedApkInstaller(
        activity: AppCompatActivity,
        apkFile: File,
        targetCode: Long,
        targetName: String
    ): String? {
        if (!apkFile.exists() || apkFile.length() < 1_000_000L) {
            return "Die geprüfte APK-Datei ist nicht mehr im Zwischenspeicher vorhanden. Bitte erneut laden."
        }
        val (_, curCode) = getInstalledVersion(activity)
        val prefs = activity.getSharedPreferences(PREFS_UPDATE_NOTIFY, Context.MODE_PRIVATE)
        prefs.edit()
            .putLong(KEY_PENDING_TARGET_CODE, targetCode)
            .putString(KEY_PENDING_TARGET_NAME, targetName)
            .putLong(KEY_PENDING_FROM_CODE, curCode)
            .putLong(KEY_PENDING_STARTED_AT, System.currentTimeMillis())
            .putString(KEY_PENDING_APK_PATH, apkFile.absolutePath)
            .putBoolean(KEY_PENDING_WAITING_PERMISSION, false)
            .apply()

        return try {
            val apkUri = FileProvider.getUriForFile(
                activity,
                "${activity.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.startActivity(installIntent)
            null
        } catch (_: ActivityNotFoundException) {
            prefs.edit().remove(KEY_PENDING_TARGET_CODE).apply()
            "Auf diesem Gerät wurde kein Android-Paketinstaller gefunden."
        } catch (e: Exception) {
            prefs.edit().remove(KEY_PENDING_TARGET_CODE).apply()
            "Android-Installer konnte nicht gestartet werden: ${e.localizedMessage ?: e.javaClass.simpleName}"
        }
    }

    /**
     * Wird zentral bei Activity-Rueckkehr (FitnessKindApp ActivityLifecycleCallbacks) aufgerufen:
     * 1) Rueckkehr aus Android-Einstellungen (Unbekannte Apps installieren) -> prueft Erlaubnis & startet ggf. geprueftes APK.
     * 2) Rueckkehr nach Installation -> prueft versionCode und zeigt klare deutsche Rueckmeldung.
     */
    fun handleActivityResumed(activity: AppCompatActivity) {
        if (activity is MainActivity) return

        // Laufenden Updater-Dialog live aktualisieren (z. B. nach Rueckkehr aus Android-Einstellung)
        activePermissionRefreshCallback?.invoke()

        val prefs = activity.getSharedPreferences(PREFS_UPDATE_NOTIFY, Context.MODE_PRIVATE)
        val waitingPerm = prefs.getBoolean(KEY_PENDING_WAITING_PERMISSION, false)
        val pendingApkPath = prefs.getString(KEY_PENDING_APK_PATH, "").orEmpty()
        val pendingTargetCode = prefs.getLong(KEY_PENDING_TARGET_CODE, 0L)
        val pendingTargetName = prefs.getString(KEY_PENDING_TARGET_NAME, "").orEmpty()
        val pendingStartedAt = prefs.getLong(KEY_PENDING_STARTED_AT, 0L)
        val (curName, curCode) = getInstalledVersion(activity)

        // Fall 1: Nutzer kommt aus den Android-Installations-Einstellungen zurueck
        if (waitingPerm) {
            if (hasInstallPermission(activity)) {
                prefs.edit().putBoolean(KEY_PENDING_WAITING_PERMISSION, false).apply()
                val verifiedFile = if (pendingApkPath.isNotBlank()) File(pendingApkPath) else null
                if (verifiedFile != null && verifiedFile.exists() && pendingTargetCode > curCode) {
                    Toast.makeText(
                        activity,
                        "Installations-Erlaubnis aktiv – Android-Installer wird gestartet…",
                        Toast.LENGTH_SHORT
                    ).show()
                    val err = launchVerifiedApkInstaller(activity, verifiedFile, pendingTargetCode, pendingTargetName)
                    if (err != null) {
                        Toast.makeText(activity, err, Toast.LENGTH_LONG).show()
                    }
                } else {
                    Toast.makeText(
                        activity,
                        "Installations-Erlaubnis erteilt. Du kannst das Update jetzt direkt starten.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            return
        }

        // Fall 2: Nutzer kehrt nach gestarteter APK-Installation in die App zurueck
        if (pendingTargetCode > 0L) {
            if (curCode >= pendingTargetCode) {
                // Erfolgreich aktualisiert!
                cleanupCachedUpdateApks(activity)
                prefs.edit()
                    .remove(KEY_PENDING_TARGET_CODE)
                    .remove(KEY_PENDING_TARGET_NAME)
                    .remove(KEY_PENDING_FROM_CODE)
                    .remove(KEY_PENDING_STARTED_AT)
                    .remove(KEY_PENDING_APK_PATH)
                    .remove(KEY_PENDING_WAITING_PERMISSION)
                    .remove(KEY_LAST_NOTIFIED_SIG)
                    .apply()
                com.example.fitnesskindv6.ai.NotificationHelper.cancelAppUpdateNotification(activity)

                val nowMs = System.currentTimeMillis()
                _updateState.value = AndroidUpdateState(
                    ok = true,
                    currentVersionName = curName,
                    currentVersionCode = curCode,
                    currentCommitSha = BuildConfig.APP_GIT_COMMIT,
                    remoteVersionName = curName,
                    remoteVersionCode = curCode,
                    hasUpdate = false,
                    updateCount = 0,
                    sourceLabel = "Lokal installiert",
                    publishedAtBerlin = formatBerlinTimestamp(nowMs),
                    statusMessage = "Update abgeschlossen: Du nutzt jetzt $curName (Build $curCode).",
                    checkedAtMillis = nowMs
                )

                AlertDialog.Builder(activity)
                    .setTitle("Update erfolgreich installiert")
                    .setMessage(
                        "FitnessKind wurde erfolgreich auf Version $curName (Build $curCode) aktualisiert.\n\n" +
                            "Zeitpunkt: ${formatBerlinTimestamp(nowMs)}\n" +
                            "Alle Nutzerdaten und deine Anmeldung bleiben erhalten."
                    )
                    .setPositiveButton("Verstanden", null)
                    .show()
            } else if (pendingStartedAt > 0L && (System.currentTimeMillis() - pendingStartedAt) >= 1500L) {
                // Rueckkehr ohne Abschluss (Abbruch oder Signaturkonflikt Debug vs. Release)
                prefs.edit()
                    .remove(KEY_PENDING_TARGET_CODE)
                    .remove(KEY_PENDING_TARGET_NAME)
                    .remove(KEY_PENDING_FROM_CODE)
                    .remove(KEY_PENDING_STARTED_AT)
                    .apply()

                val targetLabel = buildVersionLabel(pendingTargetName, pendingTargetCode)
                AlertDialog.Builder(activity)
                    .setTitle("Installation nicht abgeschlossen")
                    .setMessage(
                        "Die App läuft weiterhin auf Build $curCode (Ziel war $targetLabel).\n\n" +
                            "Falls du die Installation abgebrochen hast, kannst du sie direkt erneut starten. " +
                            "Falls Android einen Paket- oder Signaturkonflikt gemeldet hat (einmaliger Wechsel von alter Debug-App auf Release-Signatur), deinstalliere die alte Version einmalig und installiere danach das Release-APK – ab dann laufen alle Updates direkt in der App."
                    )
                    .setPositiveButton("App-Updater öffnen") { _, _ ->
                        showUpdaterDialog(activity)
                    }
                    .setNegativeButton("Schließen", null)
                    .show()
            }
        }
    }

    private fun cleanupCachedUpdateApks(context: Context) {
        try {
            File(context.cacheDir, "updates").listFiles()?.forEach { it.delete() }
            File(context.cacheDir, "fitnesskind-update.apk").delete()
        } catch (_: Exception) {
        }
    }

    fun showUpdaterDialog(activity: AppCompatActivity) {
        MenuFactory.createStandardMenu(activity, R.layout.dialog_app_updater) { view, dialog ->
            val btnClose = view.findViewById<ImageButton>(R.id.btnCloseAppUpdaterSheet)
            val tvVer = view.findViewById<TextView>(R.id.tvUpdaterVersionInfo)
            val tvMeta = view.findViewById<TextView>(R.id.tvUpdaterMetaInfo)
            val tvBadge = view.findViewById<TextView>(R.id.tvUpdaterBadgePill)
            val tvStatus = view.findViewById<TextView>(R.id.tvUpdaterStatus)
            val tvChecksum = view.findViewById<TextView>(R.id.tvUpdaterChecksumInfo)
            val tvError = view.findViewById<TextView>(R.id.tvUpdaterErrorBox)
            val layoutPermission = view.findViewById<View>(R.id.layoutUpdaterPermissionCard)
            val tvPermissionText = view.findViewById<TextView>(R.id.tvUpdaterPermissionText)
            val btnOpenPermSettings = view.findViewById<Button>(R.id.btnOpenInstallPermissionSettings)
            val tvNotes = view.findViewById<TextView>(R.id.tvUpdaterNotes)
            val layoutProgress = view.findViewById<View>(R.id.layoutUpdaterProgressSection)
            val tvProgressPhase = view.findViewById<TextView>(R.id.tvUpdaterProgressPhase)
            val tvProgressPercent = view.findViewById<TextView>(R.id.tvUpdaterProgressPercent)
            val energyBar = view.findViewById<EnergyWaveProgressBar>(R.id.energyUpdateProgressBar)
            val btnCheck = view.findViewById<Button>(R.id.btnCheckAndroidUpdates)
            val btnInstall = view.findViewById<Button>(R.id.btnInstallAndroidUpdate)
            val btnOpenBrowser = view.findViewById<Button>(R.id.btnOpenReleaseInBrowser)

            var activeDownloadJob: Job? = null
            var lastVerifiedApk: File? = null

            fun showError(msg: String?) {
                if (msg.isNullOrBlank()) {
                    tvError.visibility = View.GONE
                    tvError.text = ""
                } else {
                    tvError.text = msg
                    tvError.visibility = View.VISIBLE
                }
            }

            fun refreshPermissionCard() {
                val allowed = hasInstallPermission(activity)
                if (!allowed) {
                    layoutPermission.visibility = View.VISIBLE
                    tvPermissionText.text =
                        "Installations-Erlaubnis fehlt: Android benötigt einmalig die Freigabe „Unbekannte Apps installieren“ für FitnessKind."
                } else {
                    layoutPermission.visibility = View.GONE
                }
            }

            fun renderState(st: AndroidUpdateState) {
                val signLabel = if (BuildConfig.APP_RELEASE_SIGNED) "Release-Signatur" else "Debug-Build"
                tvVer.text = "Installiert: v${st.currentVersionName} (Build ${st.currentVersionCode} · $signLabel)"

                val metaParts = mutableListOf<String>()
                if (st.sourceLabel.isNotBlank()) metaParts.add("Quelle: ${st.sourceLabel}")
                val ts = st.publishedAtBerlin.ifBlank { formatBerlinTimestamp(st.checkedAtMillis) }
                if (ts.isNotBlank()) metaParts.add("Stand: $ts")
                if (metaParts.isNotEmpty()) {
                    tvMeta.text = metaParts.joinToString(" · ")
                    tvMeta.visibility = View.VISIBLE
                } else {
                    tvMeta.visibility = View.GONE
                }

                tvStatus.text = st.statusMessage
                val integrityErr = if (st.hasUpdate && st.remoteVersionCode > st.currentVersionCode) {
                    validateMandatoryIntegrityMetadata(st)
                } else {
                    null
                }
                showError(
                    st.errorMessage.takeIf { !st.ok || it.isNotBlank() }
                        ?: integrityErr
                )
                refreshPermissionCard()

                if (st.hasUpdate && st.remoteVersionCode > st.currentVersionCode) {
                    val count = maxOf(1, st.updateCount)
                    tvBadge.text = if (count > 99) "99+" else count.toString()
                    tvBadge.visibility = View.VISIBLE
                    btnInstall.visibility = if (st.apkDownloadUrl.isNotBlank()) View.VISIBLE else View.GONE
                    btnInstall.text = "Update installieren"
                    btnOpenBrowser.visibility = View.VISIBLE
                } else {
                    tvBadge.visibility = View.GONE
                    btnInstall.visibility = View.GONE
                    btnOpenBrowser.visibility = if (!st.ok) View.VISIBLE else View.GONE
                }

                val checkParts = mutableListOf<String>()
                if (st.apkSizeBytes > 0L) checkParts.add("Größe: ${formatBytes(st.apkSizeBytes)}")
                if (sha256HexRegex.matches(st.apkSha256.trim())) {
                    val s = st.apkSha256.trim()
                    checkParts.add("SHA-256: ${s.take(12)}…${s.takeLast(8)}")
                } else if (st.hasUpdate) {
                    checkParts.add("SHA-256: fehlt/ungültig")
                }
                if (checkParts.isNotEmpty() && st.hasUpdate) {
                    tvChecksum.text = checkParts.joinToString(" · ")
                    tvChecksum.visibility = View.VISIBLE
                } else {
                    tvChecksum.visibility = View.GONE
                }

                if (st.releaseNotes.isNotBlank() && st.hasUpdate) {
                    tvNotes.text = st.releaseNotes
                    tvNotes.visibility = View.VISIBLE
                } else {
                    tvNotes.visibility = View.GONE
                }
            }

            activePermissionRefreshCallback = {
                activity.runOnUiThread {
                    if (dialog.isShowing) {
                        refreshPermissionCard()
                    }
                }
            }
            dialog.setOnDismissListener {
                activeDownloadJob?.cancel()
                activePermissionRefreshCallback = null
            }

            renderState(_updateState.value)

            fun runUpdateSearch() {
                if (activeDownloadJob?.isActive == true) return
                btnCheck.isEnabled = false
                btnInstall.isEnabled = false
                showError(null)
                tvStatus.text = "Prüfe GitHub-Releases auf neue Builds…"
                layoutProgress.visibility = View.VISIBLE
                tvProgressPhase.text = "Prüfe Release-Metadaten & Commits…"
                tvProgressPercent.text = "…"
                energyBar.setProgressState(18, true)

                activity.lifecycleScope.launch {
                    val res = checkForUpdatesNow(activity)
                    renderState(res)
                    energyBar.setProgressState(if (res.ok) 100 else 0, false)
                    layoutProgress.postDelayed({
                        if (activeDownloadJob?.isActive != true) {
                            layoutProgress.visibility = View.GONE
                        }
                    }, 360L)
                    btnCheck.isEnabled = true
                    btnInstall.isEnabled = true
                }
            }

            btnOpenPermSettings.setOnClickListener {
                val st = _updateState.value
                val prefs = activity.getSharedPreferences(PREFS_UPDATE_NOTIFY, Context.MODE_PRIVATE)
                if (st.remoteVersionCode > st.currentVersionCode) {
                    prefs.edit()
                        .putLong(KEY_PENDING_TARGET_CODE, st.remoteVersionCode)
                        .putString(KEY_PENDING_TARGET_NAME, st.remoteVersionName)
                        .apply()
                }
                val opened = openInstallPermissionSettings(activity, lastVerifiedApk?.absolutePath)
                if (!opened) {
                    showError("Android-Einstellungen konnten nicht geöffnet werden. Öffne bitte manuell: Einstellungen -> Apps -> FitnessKind -> Unbekannte Apps installieren.")
                }
            }

            btnOpenBrowser.setOnClickListener {
                val targetUrl = _updateState.value.releasePageUrl.ifBlank { GITHUB_RELEASES_PAGE }
                try {
                    activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
                } catch (_: Exception) {
                    showError("Browser konnte nicht geöffnet werden ($targetUrl).")
                }
            }

            btnCheck.setOnClickListener { runUpdateSearch() }

            btnInstall.setOnClickListener {
                // Laufenden Download abbrechen
                if (activeDownloadJob?.isActive == true) {
                    activeDownloadJob?.cancel()
                    activeDownloadJob = null
                    layoutProgress.visibility = View.GONE
                    energyBar.setProgressState(0, false)
                    btnInstall.text = "Update installieren"
                    btnCheck.isEnabled = true
                    showError("Download wurde abgebrochen.")
                    return@setOnClickListener
                }

                val st = _updateState.value
                if (!st.hasUpdate || st.remoteVersionCode <= st.currentVersionCode) {
                    showError("Kein neueres Update (Build > ${st.currentVersionCode}) verfügbar.")
                    return@setOnClickListener
                }
                val mandatoryErr = validateMandatoryIntegrityMetadata(st)
                if (mandatoryErr != null) {
                    cleanupCachedUpdateApks(activity)
                    lastVerifiedApk = null
                    showError(mandatoryErr)
                    btnOpenBrowser.visibility = View.VISIBLE
                    return@setOnClickListener
                }

                showError(null)
                btnCheck.isEnabled = false
                btnInstall.text = "Abbrechen"
                layoutProgress.visibility = View.VISIBLE
                tvProgressPhase.text = "Starte Download…"
                tvProgressPercent.text = "0 %"
                energyBar.setProgressState(0, true)

                activeDownloadJob = activity.lifecycleScope.launch {
                    val result = downloadAndVerifyApk(activity, st) { prog ->
                        activity.runOnUiThread {
                            if (!dialog.isShowing) return@runOnUiThread
                            tvProgressPhase.text = prog.phase
                            tvProgressPercent.text = "${prog.percent} %"
                            energyBar.setProgressState(prog.percent, prog.percent < 100)
                        }
                    }

                    activeDownloadJob = null
                    btnCheck.isEnabled = true
                    btnInstall.text = "Update installieren"

                    when (result) {
                        is ApkDownloadResult.Success -> {
                            lastVerifiedApk = result.apkFile
                            energyBar.setProgressState(100, false)
                            tvProgressPhase.text =
                                "Größe (${formatBytes(result.actualSizeBytes)}) & SHA-256 geprüft"
                            tvProgressPercent.text = "100 %"
                            tvChecksum.text =
                                "Geprüft: ${formatBytes(result.actualSizeBytes)} · SHA-256: ${result.actualSha256.take(12)}…${result.actualSha256.takeLast(8)}"
                            tvChecksum.visibility = View.VISIBLE

                            if (!hasInstallPermission(activity)) {
                                refreshPermissionCard()
                                val prefs = activity.getSharedPreferences(PREFS_UPDATE_NOTIFY, Context.MODE_PRIVATE)
                                prefs.edit()
                                    .putLong(KEY_PENDING_TARGET_CODE, st.remoteVersionCode)
                                    .putString(KEY_PENDING_TARGET_NAME, st.remoteVersionName)
                                    .putString(KEY_PENDING_APK_PATH, result.apkFile.absolutePath)
                                    .apply()
                                tvStatus.text = "APK vollständig geladen und geprüft. Bitte erlaube einmalig die Installation in den Android-Einstellungen."
                                showError("Installations-Erlaubnis fehlt: Tippe oben auf „Android-Einstellung öffnen“, aktiviere „Diese Quelle zulassen“ und kehre zurück – die Installation startet danach automatisch.")
                                return@launch
                            }

                            tvStatus.text = "Prüfung erfolgreich – Android-Installer wird gestartet…"
                            val launchErr = launchVerifiedApkInstaller(
                                activity = activity,
                                apkFile = result.apkFile,
                                targetCode = st.remoteVersionCode,
                                targetName = st.remoteVersionName
                            )
                            if (launchErr != null) {
                                showError(launchErr)
                                btnOpenBrowser.visibility = View.VISIBLE
                            } else {
                                dialog.dismiss()
                            }
                        }

                        is ApkDownloadResult.Error -> {
                            energyBar.setProgressState(0, false)
                            layoutProgress.visibility = View.GONE
                            tvStatus.text = "Update konnte nicht geladen werden."
                            showError(result.germanMessage)
                            btnOpenBrowser.visibility = View.VISIBLE
                        }

                        ApkDownloadResult.Canceled -> {
                            energyBar.setProgressState(0, false)
                            layoutProgress.visibility = View.GONE
                        }
                    }
                }
            }

            btnClose?.setOnClickListener {
                activeDownloadJob?.cancel()
                dialog.dismiss()
            }
            runUpdateSearch()
        }.show()
    }
}
