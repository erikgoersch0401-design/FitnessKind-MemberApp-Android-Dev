package com.example.fitnesskindv6

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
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
import javax.net.ssl.SSLException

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
    val releaseCertSha256: String = "",
    val releasePageUrl: String = "https://github.com/erikgoersch0401-design/FitnessKind-MemberApp-Android-Dev/releases/latest",
    val releaseNotes: String = "",
    val statusMessage: String = "Tippe auf „Auf Updates prüfen“, um sofort ohne Cache nach dem neuesten Release zu suchen.",
    val errorMessage: String = "",
    val firestoreErrorNote: String = "",
    val checkedAtMillis: Long = 0L,
    val isChecking: Boolean = false,
    val checkingStartedAtMillis: Long = 0L,
    val checkingModeLabel: String = "",
    val lastSuccessfulCheckedAtMillis: Long = 0L,
    val lastSuccessfulSourceLabel: String = "",
    val lastInstalledAtMillis: Long = 0L,
    val lastInstalledVersionCode: Long = 0L,
    val lastInstalledVersionName: String = ""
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

    private const val GITHUB_REPO = "erikgoersch0401-design/FitnessKind-MemberApp-Android-Dev"
    private const val GITHUB_RELEASES_LIST_API = "https://api.github.com/repos/$GITHUB_REPO/releases?per_page=8"
    private const val GITHUB_RELEASES_API = "https://api.github.com/repos/$GITHUB_REPO/releases/latest"
    private const val GITHUB_RELEASES_PAGE = "https://github.com/$GITHUB_REPO/releases/latest"
    // Oeffentlicher Fingerabdruck des festen FitnessKind-Release-Zertifikats (keine Geheimdaten)
    private const val KNOWN_RELEASE_CERT_SHA256 = "bb54247a7c1f68478ae632dbd46b73572156cecac016707c2aad5a0ad370b49f"

    private const val PREFS_UPDATE_NOTIFY = "app_update_notify_prefs"
    private const val KEY_LAST_NOTIFIED_SIG = "last_notified_version_sig"
    private const val KEY_LAST_CHECKED_AT = "last_checked_at_millis"
    private const val KEY_LAST_CHECKED_SOURCE = "last_checked_source"
    private const val KEY_LAST_ATTEMPT_AT = "last_attempt_at_millis"
    private const val KEY_LAST_INSTALLED_AT = "last_installed_at_millis"
    private const val KEY_LAST_INSTALLED_CODE = "last_installed_version_code"
    private const val KEY_LAST_INSTALLED_NAME = "last_installed_version_name"
    private const val KEY_LAST_AUTO_WORKER_AT = "last_auto_worker_run_millis"
    private const val KEY_LAST_REMOTE_CODE = "last_remote_version_code"
    private const val KEY_LAST_REMOTE_NAME = "last_remote_version_name"
    private const val KEY_LAST_REMOTE_TAG = "last_remote_tag_name"
    private const val KEY_LAST_REMOTE_PUBLISHED = "last_remote_published_berlin"

    const val START_STALE_INTERVAL_MS = 15L * 60L * 1000L
    const val ANTI_SPAM_INTERVAL_MS = 60L * 1000L
    private const val AUTO_WORKER_INTERVAL_MS = 6L * 60L * 60L * 1000L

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

    private fun sha256Hex(bytes: ByteArray): String {
        return MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
    }

    /**
     * Echte Zertifikatspruefung der aktuell installierten App ueber PackageManager/SigningInfo.
     */
    fun getInstalledAppCertSha256(context: Context): String {
        return try {
            val pm = context.packageManager
            val rawCert: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val si = info.signingInfo
                val sigs = if (si == null) null else if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
                sigs?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
                @Suppress("DEPRECATION")
                info.signatures?.firstOrNull()?.toByteArray()
            }
            if (rawCert != null) sha256Hex(rawCert) else ""
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Echte Zertifikatspruefung der heruntergeladenen APK-Datei VOR dem Start des Android-Installers.
     */
    fun getApkFileCertSha256(context: Context, apkFile: File): String {
        return try {
            val pm = context.packageManager
            val rawCert: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
                val si = info?.signingInfo
                val sigs = if (si == null) null else if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
                sigs?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                val info = pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNATURES)
                @Suppress("DEPRECATION")
                info?.signatures?.firstOrNull()?.toByteArray()
            }
            if (rawCert != null) sha256Hex(rawCert) else ""
        } catch (_: Exception) {
            ""
        }
    }

    fun isInstalledReleaseSigned(context: Context, expectedCertSha256: String = KNOWN_RELEASE_CERT_SHA256): Boolean {
        val installed = getInstalledAppCertSha256(context)
        val expected = expectedCertSha256.trim().ifBlank { KNOWN_RELEASE_CERT_SHA256 }
        return installed.length == 64 && installed.equals(expected, ignoreCase = true)
    }

    private fun isSignatureSwitchNeededBeforeDownload(context: Context, state: AndroidUpdateState): Boolean {
        val installed = getInstalledAppCertSha256(context)
        val targetCert = state.releaseCertSha256.trim().ifBlank { KNOWN_RELEASE_CERT_SHA256 }
        if (installed.length != 64 || targetCert.length != 64) return false
        return !installed.equals(targetCert, ignoreCase = true)
    }

    private fun germanExceptionCause(e: Exception): String {
        return when (e) {
            is UnknownHostException -> "Keine Verbindung zum Server (offline oder DNS nicht erreichbar)."
            is SocketTimeoutException -> "Zeitüberschreitung bei der Server-Antwort."
            is SSLException -> "Sichere HTTPS-Verbindung konnte nicht aufgebaut werden (TLS/Datum prüfen)."
            else -> "Verbindungs- oder Verarbeitungsfehler beim Abruf."
        }
    }

    private fun germanFirestoreErrorCause(e: Exception): String {
        if (e is FirebaseFirestoreException) {
            return when (e.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "Cloud-Leseberechtigung (Firestore) derzeit nicht freigegeben."
                FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                    "Cloud-Anmeldung für Firestore derzeit nicht aktiv."
                FirebaseFirestoreException.Code.UNAVAILABLE ->
                    "Cloud-Server (Firestore) vorübergehend nicht erreichbar."
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                    "Zeitüberschreitung beim Abruf der Cloud-Zweitquelle."
                else ->
                    "Cloud-Zweitquelle (Firestore) lieferte Fehlerstatus (${e.code.name})."
            }
        }
        return germanExceptionCause(e)
    }

    fun getLastCheckedAtMillis(context: Context): Long {
        val saved = context.getSharedPreferences(PREFS_UPDATE_NOTIFY, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_CHECKED_AT, 0L)
        return maxOf(saved, _updateState.value.lastSuccessfulCheckedAtMillis)
    }

    fun getLastCheckedSource(context: Context): String {
        val cur = _updateState.value.lastSuccessfulSourceLabel.trim()
        if (cur.isNotBlank()) return cur
        return context.getSharedPreferences(PREFS_UPDATE_NOTIFY, Context.MODE_PRIVATE)
            .getString(KEY_LAST_CHECKED_SOURCE, "").orEmpty().trim()
    }

    fun getLastInstalledAtMillis(context: Context): Long {
        val saved = context.getSharedPreferences(PREFS_UPDATE_NOTIFY, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_INSTALLED_AT, 0L)
        return maxOf(saved, _updateState.value.lastInstalledAtMillis)
    }

    fun buildNextAutoCheckLabel(context: Context): String {
        val enabled = com.example.fitnesskindv6.ai.NotificationHelper.isAppUpdateNotificationEnabled(context)
        if (!enabled) {
            return "Hintergrund-Check deaktiviert (im Benachrichtigungen-Menü einschaltbar); beim App-Start bei Auslese älter als 15 Min."
        }
        val prefs = context.getSharedPreferences(PREFS_UPDATE_NOTIFY, Context.MODE_PRIVATE)
        val lastAuto = prefs.getLong(KEY_LAST_AUTO_WORKER_AT, 0L)
        val now = System.currentTimeMillis()
        if (lastAuto > 0L) {
            val dueAt = lastAuto + AUTO_WORKER_INTERVAL_MS
            if (dueAt > now) {
                val remainMin = ((dueAt - now) / 60_000L).coerceAtLeast(1L)
                val hrs = remainMin / 60L
                val mins = remainMin % 60L
                val rel = if (hrs > 0L) "spätestens in $hrs Std. $mins Min." else "spätestens in $mins Min."
                return "$rel (ca. ${formatBerlinTimestamp(dueAt)}, 6-Stunden-Takt – WorkManager garantiert keinen exakten Zeitpunkt; beim App-Start zusätzlich bei Auslese älter als 15 Min.)"
            }
        }
        return "spätestens in 6 Stunden (6-Stunden-Takt – WorkManager garantiert keinen exakten Zeitpunkt; beim App-Start zusätzlich bei Auslese älter als 15 Min.)"
    }

    /**
     * Hydratisiert gespeicherte echte Zeitstempel aus SharedPreferences (und erfasst ggf. einen
     * frisch abgeschlossenen Pending-Install beim Kaltstart nach APK-Installation).
     */
    fun ensureHydrated(context: Context) {
        val (curName, curCode) = getInstalledVersion(context)
        val prefs = context.getSharedPreferences(PREFS_UPDATE_NOTIFY, Context.MODE_PRIVATE)

        // Falls ein Update ueber den Updater angestossen wurde und die App nun mit dem neuen Build laeuft:
        // echten Installations-Zeitstempel dauerhaft speichern (falls noch nicht durch handleActivityResumed geschehen).
        val pendingTarget = prefs.getLong(KEY_PENDING_TARGET_CODE, 0L)
        if (pendingTarget > 0L && curCode >= pendingTarget) {
            val installedNow = System.currentTimeMillis()
            prefs.edit()
                .putLong(KEY_LAST_INSTALLED_AT, installedNow)
                .putLong(KEY_LAST_INSTALLED_CODE, curCode)
                .putString(KEY_LAST_INSTALLED_NAME, curName)
                .apply()
        }

        val cur = _updateState.value
        val savedCheckedAt = prefs.getLong(KEY_LAST_CHECKED_AT, 0L)
        val savedCheckedSource = prefs.getString(KEY_LAST_CHECKED_SOURCE, "").orEmpty()
        val savedInstalledAt = prefs.getLong(KEY_LAST_INSTALLED_AT, 0L)
        val savedInstalledCode = prefs.getLong(KEY_LAST_INSTALLED_CODE, 0L)
        val savedInstalledName = prefs.getString(KEY_LAST_INSTALLED_NAME, "").orEmpty()
        val savedRemCode = prefs.getLong(KEY_LAST_REMOTE_CODE, 0L)
        val savedRemName = prefs.getString(KEY_LAST_REMOTE_NAME, "").orEmpty()
        val savedRemTag = prefs.getString(KEY_LAST_REMOTE_TAG, "").orEmpty()
        val savedRemPub = prefs.getString(KEY_LAST_REMOTE_PUBLISHED, "").orEmpty()

        val effCheckedAt = maxOf(cur.lastSuccessfulCheckedAtMillis, savedCheckedAt)
        val effSource = cur.lastSuccessfulSourceLabel.ifBlank { savedCheckedSource }
        val effRemCode = if (cur.remoteVersionCode > 0L) cur.remoteVersionCode else savedRemCode
        val effRemName = cur.remoteVersionName.ifBlank { savedRemName }
        val effRemTag = cur.remoteTagName.ifBlank { savedRemTag }
        val effRemPub = cur.publishedAtBerlin.ifBlank { savedRemPub }
        val effHasUpdate = effRemCode > curCode && effRemCode > 0L

        _updateState.value = cur.copy(
            currentVersionName = curName,
            currentVersionCode = curCode,
            currentCommitSha = BuildConfig.APP_GIT_COMMIT,
            remoteVersionCode = effRemCode,
            remoteVersionName = effRemName,
            remoteTagName = effRemTag,
            publishedAtBerlin = effRemPub,
            hasUpdate = effHasUpdate,
            updateCount = if (effHasUpdate) maxOf(1, cur.updateCount) else 0,
            sourceLabel = cur.sourceLabel.ifBlank { effSource },
            lastSuccessfulCheckedAtMillis = effCheckedAt,
            lastSuccessfulSourceLabel = effSource,
            lastInstalledAtMillis = maxOf(cur.lastInstalledAtMillis, savedInstalledAt),
            lastInstalledVersionCode = if (cur.lastInstalledVersionCode > 0L) cur.lastInstalledVersionCode else savedInstalledCode,
            lastInstalledVersionName = cur.lastInstalledVersionName.ifBlank { savedInstalledName }
        )
    }

    fun clearNotifiedSignature(context: Context) {
        context.getSharedPreferences(PREFS_UPDATE_NOTIFY, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_LAST_NOTIFIED_SIG)
            .apply()
    }

    fun formatBerlinTimestamp(millis: Long): String {
        if (millis <= 0L) return ""
        val tz = TimeZone.getTimeZone("Europe/Berlin")
        val sdf = SimpleDateFormat("dd.MM.yyyy, HH:mm", Locale.GERMANY).apply {
            timeZone = tz
        }
        val tzShort = if (tz.inDaylightTime(Date(millis))) "MESZ" else "MEZ"
        return "${sdf.format(Date(millis))} Uhr ($tzShort)"
    }

    fun formatBerlinTimestampWithSeconds(millis: Long): String {
        if (millis <= 0L) return ""
        val tz = TimeZone.getTimeZone("Europe/Berlin")
        val sdf = SimpleDateFormat("dd.MM.yyyy, HH:mm:ss", Locale.GERMANY).apply {
            timeZone = tz
        }
        val tzShort = if (tz.inDaylightTime(Date(millis))) "MESZ" else "MEZ"
        return "${sdf.format(Date(millis))} Uhr ($tzShort)"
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

    private fun buildHonestStatusMessage(
        hasUpdate: Boolean,
        remName: String,
        remCode: Long,
        publishedBerlin: String,
        sourceLabel: String,
        checkedAtMillis: Long
    ): String {
        val labelVer = buildVersionLabel(remName, remCode)
        val pubPart = if (publishedBerlin.isNotBlank()) ", veröffentlicht am $publishedBerlin" else ""
        val srcPart = if (sourceLabel.isNotBlank()) "Quelle: $sourceLabel" else "Quelle: GitHub Releases"
        val chkPart = formatBerlinTimestamp(checkedAtMillis).takeIf { it.isNotBlank() }?.let { "geprüft am $it" }.orEmpty()
        return if (hasUpdate) {
            val tail = listOf(srcPart, chkPart).filter { it.isNotBlank() }.joinToString(", ")
            "Neues Update gefunden: $labelVer$pubPart ($tail)."
        } else {
            val chkSeg = if (chkPart.isNotBlank()) ", $chkPart" else ""
            "Kein neueres Update: neuestes Release ist $labelVer$pubPart$chkSeg ($srcPart)."
        }
    }

    private fun maybeNotifyAboutUpdate(context: Context, state: AndroidUpdateState) {
        val prefs = context.getSharedPreferences(PREFS_UPDATE_NOTIFY, Context.MODE_PRIVATE)
        // Echten Auslese-Zeitstempel NUR bei erfolgreicher Pruefung aktualisieren — bei Fehler bleibt der letzte erfolgreiche Stand stehen!
        if (state.ok && state.lastSuccessfulCheckedAtMillis > 0L) {
            val editor = prefs.edit()
                .putLong(KEY_LAST_CHECKED_AT, state.lastSuccessfulCheckedAtMillis)
            if (state.lastSuccessfulSourceLabel.isNotBlank()) {
                editor.putString(KEY_LAST_CHECKED_SOURCE, state.lastSuccessfulSourceLabel)
            }
            if (state.remoteVersionCode > 0L) {
                editor.putLong(KEY_LAST_REMOTE_CODE, state.remoteVersionCode)
                editor.putString(KEY_LAST_REMOTE_NAME, state.remoteVersionName)
                editor.putString(KEY_LAST_REMOTE_TAG, state.remoteTagName)
                editor.putString(KEY_LAST_REMOTE_PUBLISHED, state.publishedAtBerlin)
            }
            editor.apply()
        }

        if (!state.ok) {
            return
        }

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
        ensureHydrated(context)
        val (curName, curCode) = getInstalledVersion(context)
        val existing = _updateState.value
        // Niemals einen bereits neueren GitHub-Release-Stand durch einen aelteren Firestore-Snapshot ueberschreiben
        if (existing.ok && existing.remoteVersionCode > config.androidLatestVersionCode && existing.remoteVersionCode > 0L) {
            return
        }
        val remCode = config.androidLatestVersionCode
        if (remCode <= 0L) return
        val nowMs = System.currentTimeMillis()
        val hasUpdate = remCode > curCode
        val count = if (hasUpdate) maxOf(1, config.androidUpdateCommitCount) else 0
        val ts = formatBerlinTimestamp(if (config.updatedAt > 0L) config.updatedAt else nowMs)
        val src = "Firestore Cloud-Konfiguration"
        val msg = buildHonestStatusMessage(hasUpdate, config.androidLatestVersionName, remCode, ts, src, nowMs)
        val next = existing.copy(
            ok = true,
            currentVersionName = curName,
            currentVersionCode = curCode,
            currentCommitSha = BuildConfig.APP_GIT_COMMIT,
            remoteVersionName = config.androidLatestVersionName,
            remoteVersionCode = remCode,
            remoteTagName = config.androidReleaseTag,
            hasUpdate = hasUpdate,
            updateCount = count,
            sourceLabel = src,
            publishedAtBerlin = ts,
            apkDownloadUrl = config.androidApkDownloadUrl,
            apkSizeBytes = config.androidApkSizeBytes,
            apkSha256 = config.androidApkSha256,
            releaseNotes = config.androidReleaseNotes,
            statusMessage = msg,
            errorMessage = "",
            firestoreErrorNote = "",
            checkedAtMillis = nowMs,
            isChecking = false,
            lastSuccessfulCheckedAtMillis = nowMs,
            lastSuccessfulSourceLabel = src
        )
        _updateState.value = next
        maybeNotifyAboutUpdate(context, next)
    }

    /**
     * Prueft GitHub Releases (+ cache-gebustete Direkt-release-meta.json + GitHub Compare API fuer echte Commits)
     * sowie optional Firestore admin_config/global_dashboard und vergleicht STRIKT nur ueber versionCode.
     * - Immer ohne HTTP-Cache (useCaches = false, Cache-Control: no-cache, plus ?_cb= Cache-Buster fuer release-meta.json).
     * - Manuelle Pruefung laeuft immer sofort ohne Cooldown oder Drossel.
     * - Kaputte/unvollstaendige Releases oder ungueltige Firestore-Metadaten blockieren nie.
     * - Firestore-Fehler blockieren die GitHub-Pruefung nie und werden getrennt als klarer deutscher Hinweis gezeigt.
     * - Schlaegt die Pruefung komplett fehl, bleibt der letzte erfolgreiche Auslese-Zeitstempel stehen.
     */
    suspend fun checkForUpdatesNow(
        context: Context,
        isManual: Boolean = true,
        fromWorker: Boolean = false
    ): AndroidUpdateState = withContext(Dispatchers.IO) {
        ensureHydrated(context)
        val (curName, curCode) = getInstalledVersion(context)
        val nowMs = System.currentTimeMillis()
        if (BuildConfig.IS_PLAY_STORE_BUILD) {
            val playState = AndroidUpdateState(
                ok = true,
                currentVersionName = curName,
                currentVersionCode = curCode,
                currentCommitSha = BuildConfig.APP_GIT_COMMIT,
                remoteVersionName = curName,
                remoteVersionCode = curCode,
                hasUpdate = false,
                updateCount = 0,
                sourceLabel = "Google Play Store",
                publishedAtBerlin = BuildConfig.APP_BUILT_AT_BERLIN,
                statusMessage = "Updates für diese Version werden automatisch über den Google Play Store verwaltet.",
                checkedAtMillis = nowMs,
                lastSuccessfulCheckedAtMillis = nowMs,
                lastSuccessfulSourceLabel = "Google Play Store"
            )
            _updateState.value = playState
            return@withContext playState
        }
        val prefs = context.getSharedPreferences(PREFS_UPDATE_NOTIFY, Context.MODE_PRIVATE)
        val attemptEdit = prefs.edit().putLong(KEY_LAST_ATTEMPT_AT, nowMs)
        if (fromWorker) {
            attemptEdit.putLong(KEY_LAST_AUTO_WORKER_AT, nowMs)
        }
        attemptEdit.apply()

        val prev = _updateState.value
        val modeLabel = when {
            isManual -> "manuell, ohne Cache & ohne Cooldown"
            fromWorker -> "automatischer 6-Stunden-Check"
            else -> "automatischer Start-Check"
        }
        _updateState.value = prev.copy(
            currentVersionName = curName,
            currentVersionCode = curCode,
            isChecking = true,
            checkingStartedAtMillis = nowMs,
            checkingModeLabel = modeLabel
        )

        // 1. Primaerquelle: GitHub Releases (prueft IMMER sowohl Direkt release-meta.json?_cb=... als auch Releases-Liste und waehlt den hoechsten gueltigen Stand)
        val ghResult = fetchLatestValidGithubReleaseApk(curName, curCode, nowMs)

        // 2. Sekundaerquelle: Firestore admin_config/global_dashboard (Fehler klar deutsch melden, aber GitHub NIE blockieren!)
        var fsCandidate: AndroidUpdateState? = null
        var fsErrorNote = ""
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

                if (remCode > 0L) {
                    val hasUpdate = remCode > curCode
                    val count = if (hasUpdate) maxOf(1, rawCount) else 0
                    val pubBerlin = formatBerlinTimestamp(updatedAt)
                    val src = "Firestore Cloud-Konfiguration"
                    val msg = buildHonestStatusMessage(hasUpdate, remName, remCode, pubBerlin, src, nowMs)
                    val rawFs = AndroidUpdateState(
                        ok = true,
                        currentVersionName = curName,
                        currentVersionCode = curCode,
                        currentCommitSha = BuildConfig.APP_GIT_COMMIT,
                        remoteVersionName = remName,
                        remoteVersionCode = remCode,
                        remoteTagName = remTag,
                        hasUpdate = hasUpdate,
                        updateCount = count,
                        sourceLabel = src,
                        publishedAtBerlin = pubBerlin,
                        apkDownloadUrl = apkUrl,
                        apkSizeBytes = apkSize,
                        apkSha256 = apkSha,
                        releaseCertSha256 = KNOWN_RELEASE_CERT_SHA256,
                        releaseNotes = notes,
                        statusMessage = msg,
                        errorMessage = "",
                        checkedAtMillis = nowMs
                    )
                    val fsInvalidReason = validateMandatoryIntegrityMetadata(rawFs)
                    if (fsInvalidReason == null) {
                        fsCandidate = rawFs
                    } else if (remCode > curCode) {
                        fsErrorNote = "Hinweis Cloud-Zweitquelle (Firestore): Eintrag Build $remCode wurde übersprungen (APK-Link, Größe oder SHA-256 unvollständig). Primärquelle GitHub Releases bleibt davon unberührt."
                    }
                }
            }
        } catch (e: Exception) {
            val cause = germanFirestoreErrorCause(e)
            fsErrorNote = "Hinweis Cloud-Zweitquelle (Firestore): $cause Primärquelle GitHub Releases wurde unabhängig frisch geprüft. Nächster Schritt: Für App-Updates über GitHub ist nichts weiter nötig; Admins können bei Bedarf die Firestore-Regeln prüfen."
        }

        val ghValid = ghResult.ok && (!ghResult.hasUpdate || validateMandatoryIntegrityMetadata(ghResult) == null)
        val chosenBase = when {
            ghValid && fsCandidate != null -> {
                if (fsCandidate.remoteVersionCode > ghResult.remoteVersionCode) fsCandidate else ghResult
            }
            ghValid -> ghResult
            fsCandidate != null -> fsCandidate
            else -> ghResult
        }

        val doneMs = System.currentTimeMillis()
        val chosen = if (chosenBase.ok) {
            val honestMsg = buildHonestStatusMessage(
                hasUpdate = chosenBase.hasUpdate,
                remName = chosenBase.remoteVersionName,
                remCode = chosenBase.remoteVersionCode,
                publishedBerlin = chosenBase.publishedAtBerlin,
                sourceLabel = chosenBase.sourceLabel,
                checkedAtMillis = doneMs
            )
            chosenBase.copy(
                statusMessage = honestMsg,
                firestoreErrorNote = fsErrorNote,
                checkedAtMillis = doneMs,
                isChecking = false,
                checkingStartedAtMillis = 0L,
                checkingModeLabel = "",
                lastSuccessfulCheckedAtMillis = doneMs,
                lastSuccessfulSourceLabel = chosenBase.sourceLabel,
                lastInstalledAtMillis = prev.lastInstalledAtMillis,
                lastInstalledVersionCode = prev.lastInstalledVersionCode,
                lastInstalledVersionName = prev.lastInstalledVersionName
            )
        } else {
            // Bei Fehler: letzte erfolgreiche Auslese-Zeit, Quelle & zuletzt gefundenes Release NICHT ueberschreiben!
            val combinedErr = if (fsErrorNote.isNotBlank()) {
                if (chosenBase.errorMessage.isNotBlank()) {
                    "${chosenBase.errorMessage}\n\n$fsErrorNote"
                } else {
                    "Update-Prüfung fehlgeschlagen: $fsErrorNote Nächster Schritt: Internetverbindung prüfen und erneut auf „Auf Updates prüfen“ tippen."
                }
            } else {
                chosenBase.errorMessage
            }
            prev.copy(
                ok = false,
                currentVersionName = curName,
                currentVersionCode = curCode,
                currentCommitSha = BuildConfig.APP_GIT_COMMIT,
                statusMessage = "Aktuelle Update-Prüfung fehlgeschlagen – letzter erfolgreicher Stand bleibt sichtbar.",
                errorMessage = combinedErr,
                firestoreErrorNote = "",
                checkedAtMillis = doneMs,
                isChecking = false,
                checkingStartedAtMillis = 0L,
                checkingModeLabel = ""
            )
        }

        _updateState.value = chosen
        maybeNotifyAboutUpdate(context, chosen)
        chosen
    }

    /**
     * Automatischer Start-Check (App-Start & normales Oeffnen des Updater-Dialogs):
     * - Prueft automatisch neu, wenn noch keine erfolgreiche Auslese vorliegt ODER die letzte erfolgreiche Auslese aelter als 15 Minuten ist.
     * - Die 60-Sekunden-Drossel schuetzt ausschliesslich vor API-Spam bei schnellen Activity-Wechseln.
     * - Jede manuelle Pruefung (force = true oder checkForUpdatesNow) umgeht sowohl 15-Minuten-Regel als auch 60-Sekunden-Drossel immer sofort!
     */
    suspend fun checkForUpdatesIfStale(
        context: Context,
        maxAgeMs: Long = START_STALE_INTERVAL_MS,
        antiSpamMs: Long = ANTI_SPAM_INTERVAL_MS,
        force: Boolean = false
    ): AndroidUpdateState {
        ensureHydrated(context)
        if (force) {
            return checkForUpdatesNow(context, isManual = true)
        }
        val now = System.currentTimeMillis()
        val prefs = context.getSharedPreferences(PREFS_UPDATE_NOTIFY, Context.MODE_PRIVATE)
        val lastAttemptMs = prefs.getLong(KEY_LAST_ATTEMPT_AT, 0L)
        if (lastAttemptMs > 0L && (now - lastAttemptMs) < antiSpamMs) {
            return _updateState.value
        }
        val lastSuccessMs = getLastCheckedAtMillis(context)
        val cur = _updateState.value
        if (lastSuccessMs > 0L && (now - lastSuccessMs) < maxAgeMs && cur.remoteVersionCode > 0L) {
            return cur
        }
        return checkForUpdatesNow(context, isManual = false, fromWorker = false)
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
                useCaches = false
                defaultUseCaches = false
                instanceFollowRedirects = false
                setRequestProperty("Accept", acceptHeader)
                setRequestProperty("Cache-Control", "no-cache, no-store, max-age=0")
                setRequestProperty("Pragma", "no-cache")
                setRequestProperty("User-Agent", "FitnessKind-MemberApp-Android-Dev-Updater/${BuildConfig.VERSION_CODE}")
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
        throw IllegalStateException("Zu viele Weiterleitungen beim Abrufen der Release-Daten")
    }

    /**
     * Zero-Rate-Limit Direkt-Abruf ueber https://github.com/.../releases/latest/download/release-meta.json?_cb=<ts>
     * (ohne HTTP-Cache und mit Cache-Buster gegen GitHub-CDN-Verzoegerung; SHA-256- und Groessenpruefung bleiben unveraendert streng).
     */
    private fun fetchLatestFromDirectReleaseMeta(curName: String, curCode: Long, nowMs: Long): AndroidUpdateState? {
        return try {
            val directMetaUrl = "https://github.com/$GITHUB_REPO/releases/latest/download/release-meta.json?_cb=$nowMs"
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
            val certSha = meta.optString("certSha256", "").trim().ifBlank { KNOWN_RELEASE_CERT_SHA256 }
            val metaCommitCount = meta.optInt("commitCount", 1).coerceAtLeast(1)
            val publishedBerlin = formatIsoToBerlin(meta.optString("publishedAtIso", ""))
                .ifBlank { meta.optString("publishedAtBerlin", "").trim() }
                .ifBlank { formatBerlinTimestamp(nowMs) }
            val releaseNotes = meta.optString("releaseNotes", "").trim()
            val apkUrl = "https://github.com/$GITHUB_REPO/releases/download/$tagName/$apkFileName"
            val hasUpdate = remCode > curCode
            val count = if (hasUpdate) metaCommitCount else 0
            val src = "Direkt-Fallback release-meta.json"
            val statusMsg = buildHonestStatusMessage(hasUpdate, remVersionName, remCode, publishedBerlin, src, nowMs)
            val candidate = AndroidUpdateState(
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
                sourceLabel = src,
                publishedAtBerlin = publishedBerlin,
                apkDownloadUrl = apkUrl,
                apkFileName = apkFileName,
                apkSizeBytes = expectedSize,
                apkSha256 = expectedSha,
                releaseCertSha256 = certSha,
                releasePageUrl = "https://github.com/$GITHUB_REPO/releases/tag/$tagName",
                releaseNotes = releaseNotes,
                statusMessage = statusMsg,
                errorMessage = "",
                checkedAtMillis = nowMs
            )
            if (hasUpdate && validateMandatoryIntegrityMetadata(candidate) != null) null else candidate
        } catch (_: Exception) {
            null
        }
    }

    private fun parseGithubReleaseJsonToCandidate(
        json: JSONObject,
        curName: String,
        curCode: Long,
        nowMs: Long
    ): AndroidUpdateState {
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

        var metaObj: JSONObject? = null
        if (metaJsonUrl.isNotBlank()) {
            try {
                val sep = if (metaJsonUrl.contains("?")) "&" else "?"
                val metaConn = openHttpGet("$metaJsonUrl${sep}_cb=$nowMs", "application/json")
                if (metaConn.responseCode in 200..299) {
                    val metaRaw = metaConn.inputStream.bufferedReader().use { it.readText() }
                    metaObj = JSONObject(metaRaw)
                }
                metaConn.disconnect()
            } catch (_: Exception) {
            }
        }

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

        val releaseCertSha = metaObj?.optString("certSha256", "")?.trim().orEmpty()
            .ifBlank { KNOWN_RELEASE_CERT_SHA256 }

        val metaCommitCount = metaObj?.optInt("commitCount", 0)?.takeIf { it > 0 }
            ?: Regex("""commitCount\s*[:=]\s*(\d+)""", RegexOption.IGNORE_CASE)
                .find(releaseBody)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: 0

        val publishedBerlin = formatIsoToBerlin(metaObj?.optString("publishedAtIso", "").orEmpty())
            .ifBlank { formatIsoToBerlin(publishedAtIso) }
            .ifBlank { metaObj?.optString("publishedAtBerlin", "")?.trim().orEmpty() }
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
                statusMessage = "Release $tagName ist noch nicht bereit.",
                errorMessage = "Update nicht bereit: Im GitHub-Release ($tagName) fehlt die APK-Datei. Ursache: Der Release-Build wurde noch nicht abgeschlossen oder fehlerhaft veröffentlicht. Nächster Schritt: In wenigen Minuten erneut auf „Auf Updates prüfen“ tippen oder im Browser prüfen.",
                checkedAtMillis = nowMs
            )
        }

        val hasUpdate = remCode > curCode && remCode > 0L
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

        val statusMsg = buildHonestStatusMessage(hasUpdate, remVersionName, remCode, publishedBerlin, sourceLabel, nowMs)

        return AndroidUpdateState(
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
            releaseCertSha256 = releaseCertSha,
            releasePageUrl = releaseHtmlUrl,
            releaseNotes = cleanNotes,
            statusMessage = statusMsg,
            errorMessage = "",
            checkedAtMillis = nowMs
        )
    }

    /**
     * Findet die NEUESTE GUELTIGE Release-Version ohne Cache:
     * - Prueft IMMER sowohl die cache-gebustete Direkt-release-meta.json (Zero-Rate-Limit)
     *   als auch die letzten 8 GitHub-Releases ueber die API und waehlt den hoechsten GUELTIGEN versionCode!
     * - So kann weder ein kurzzeitig veralteter API-Edge-Cache noch ein Mobilfunk-NAT HTTP 403
     *   ein frisch veroeffentlichtes Release (z. B. Build 11/12) verstecken.
     */
    private fun fetchLatestValidGithubReleaseApk(curName: String, curCode: Long, nowMs: Long): AndroidUpdateState {
        val directCandidate = fetchLatestFromDirectReleaseMeta(curName, curCode, nowMs)
        var apiBest: AndroidUpdateState? = null
        var firstFailure: AndroidUpdateState? = null
        var apiHttpError: AndroidUpdateState? = null

        try {
            val listConn = openHttpGet(GITHUB_RELEASES_LIST_API)
            val httpCode = listConn.responseCode
            if (httpCode in 200..299) {
                val rawList = listConn.inputStream.bufferedReader().use { it.readText() }
                listConn.disconnect()
                val arr = JSONArray(rawList)
                for (i in 0 until arr.length()) {
                    val relObj = arr.optJSONObject(i) ?: continue
                    if (relObj.optBoolean("draft", false)) continue
                    val cand = parseGithubReleaseJsonToCandidate(relObj, curName, curCode, nowMs)
                    val isComplete = cand.ok && (!cand.hasUpdate || validateMandatoryIntegrityMetadata(cand) == null)
                    if (isComplete) {
                        if (apiBest == null || cand.remoteVersionCode > apiBest.remoteVersionCode) {
                            apiBest = cand
                        }
                    } else if (firstFailure == null) {
                        firstFailure = cand
                    }
                }
            } else {
                listConn.disconnect()
                val errText = when (httpCode) {
                    403 -> "Update-Prüfung vorübergehend begrenzt (HTTP 403). Ursache: GitHub-API-Limit kurzzeitig erreicht und Direkt-Abruf nicht erreichbar. Nächster Schritt: In wenigen Minuten erneut auf „Auf Updates prüfen“ tippen oder Release-Seite im Browser öffnen."
                    404 -> "Kein Release gefunden (HTTP 404). Ursache: Auf GitHub ist noch kein veröffentlichtes Release hinterlegt. Nächster Schritt: Release im Repository prüfen und danach erneut auf „Auf Updates prüfen“ tippen."
                    else -> "Update-Prüfung fehlgeschlagen (HTTP $httpCode). Ursache: GitHub-Server hat die Anfrage abgelehnt. Nächster Schritt: Internetverbindung prüfen und erneut auf „Auf Updates prüfen“ tippen."
                }
                apiHttpError = AndroidUpdateState(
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
        } catch (e: Exception) {
            apiHttpError = AndroidUpdateState(
                ok = false,
                currentVersionName = curName,
                currentVersionCode = curCode,
                currentCommitSha = BuildConfig.APP_GIT_COMMIT,
                sourceLabel = "GitHub Releases",
                statusMessage = "Update-Suche fehlgeschlagen.",
                errorMessage = "Update-Suche fehlgeschlagen: ${germanExceptionCause(e)} Nächster Schritt: Internetverbindung (WLAN/Mobilfunk) prüfen und erneut auf „Auf Updates prüfen“ tippen.",
                checkedAtMillis = nowMs
            )
        }

        // Hoechsten gueltigen Stand aus Direkt-release-meta.json und GitHub-API-Liste waehlen!
        if (directCandidate != null && apiBest != null) {
            return if (directCandidate.remoteVersionCode > apiBest.remoteVersionCode) {
                directCandidate
            } else {
                apiBest
            }
        }
        if (directCandidate != null) return directCandidate
        if (apiBest != null) return apiBest
        if (apiHttpError != null) return apiHttpError
        return firstFailure ?: AndroidUpdateState(
            ok = false,
            currentVersionName = curName,
            currentVersionCode = curCode,
            currentCommitSha = BuildConfig.APP_GIT_COMMIT,
            sourceLabel = "GitHub Releases",
            statusMessage = "Kein gültiges Release verfügbar.",
            errorMessage = "Kein gültiges Update gefunden: Auf GitHub liegt aktuell kein Release mit vollständiger APK und SHA-256-Prüfsumme vor. Nächster Schritt: In wenigen Minuten erneut auf „Auf Updates prüfen“ tippen oder Release-Seite im Browser öffnen.",
            checkedAtMillis = nowMs
        )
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
            ApkDownloadResult.Error("Download unterbrochen: Keine Internetverbindung. Ursache: Server konnte nicht erreicht werden. Nächster Schritt: WLAN oder Mobilfunk prüfen und Download erneut starten.")
        } catch (_: SocketTimeoutException) {
            partFile.delete()
            ApkDownloadResult.Error("Download abgebrochen: Zeitüberschreitung beim Laden der APK-Datei. Ursache: Verbindung zum Release-Server war zu langsam oder unterbrochen. Nächster Schritt: Stabile Verbindung prüfen und Download erneut starten.")
        } catch (e: Exception) {
            partFile.delete()
            ApkDownloadResult.Error("Download oder Prüfung fehlgeschlagen: ${germanExceptionCause(e)} Datei wurde verworfen. Nächster Schritt: Internetverbindung und freien Speicherplatz prüfen und erneut versuchen.")
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    private fun copyReleaseUrlToClipboard(context: Context, url: String) {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("FitnessKind Release-Link", url))
            Toast.makeText(context, "Release-Link in Zwischenablage kopiert.", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(context, "Release-Link konnte nicht kopiert werden. Bitte im Browser öffnen.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchVerifiedApkInstaller(
        activity: AppCompatActivity,
        apkFile: File,
        targetCode: Long,
        targetName: String
    ): String? {
        if (!apkFile.exists() || apkFile.length() < 1_000_000L) {
            return "Installation abgelehnt: Die geprüfte APK-Datei ist nicht mehr im Zwischenspeicher vorhanden. Ursache: Zwischenspeicher wurde geleert. Nächster Schritt: Tippe erneut auf „Update installieren“."
        }

        // Echte Zertifikatspruefung VOR Start des Android-Installers (Installierte App vs. geladene APK)
        val installedCert = getInstalledAppCertSha256(activity)
        val apkCert = getApkFileCertSha256(activity, apkFile)
        if (apkCert.length != 64) {
            apkFile.delete()
            return "Installation abgelehnt: Das Signatur-Zertifikat der geladenen APK konnte nicht gelesen werden. Ursache: Beschädigte oder unsignierte Paketdatei. Datei wurde verworfen. Nächster Schritt: Release im Browser prüfen und erneut laden."
        }
        if (installedCert.length == 64 && !installedCert.equals(apkCert, ignoreCase = true)) {
            apkFile.delete()
            return "Installation gestoppt: Einmaliger Signaturwechsel erforderlich. Ursache: Deine installierte App nutzt ein anderes Zertifikat (${installedCert.take(10)}…) als die offizielle Release-APK (${apkCert.take(10)}…). Android erlaubt kein direktes Überschreiben zwischen unterschiedlichen Signaturen. Nächster Schritt: 1) Release-Link im Browser öffnen (damit die APK im Android-Download-Ordner bleibt), 2) alte App einmalig deinstallieren, 3) Release-APK installieren und neu anmelden."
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
            "Installation nicht möglich: Auf diesem Gerät wurde kein Android-Paketinstaller gefunden. Ursache: Systemkomponente fehlt oder ist deaktiviert. Nächster Schritt: Release-APK über den Browser im Download-Ordner öffnen."
        } catch (e: Exception) {
            prefs.edit().remove(KEY_PENDING_TARGET_CODE).apply()
            "Android-Installer konnte nicht gestartet werden: ${germanExceptionCause(e)} Nächster Schritt: App-Updater erneut öffnen oder Release im Browser laden."
        }
    }

    /**
     * Wird zentral bei Activity-Rueckkehr (FitnessKindApp ActivityLifecycleCallbacks) aufgerufen:
     * 1) Rueckkehr aus Android-Einstellungen (Unbekannte Apps installieren) -> prueft Erlaubnis & startet ggf. geprueftes APK.
     * 2) Rueckkehr nach Installation -> prueft versionCode und zeigt klare deutsche Rueckmeldung.
     */
    fun handleActivityResumed(activity: AppCompatActivity) {
        if (BuildConfig.IS_PLAY_STORE_BUILD) return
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
                // Erfolgreich aktualisiert! Echten Installations-Zeitstempel dauerhaft sichern.
                val nowMs = System.currentTimeMillis()
                cleanupCachedUpdateApks(activity)
                prefs.edit()
                    .putLong(KEY_LAST_INSTALLED_AT, nowMs)
                    .putLong(KEY_LAST_INSTALLED_CODE, curCode)
                    .putString(KEY_LAST_INSTALLED_NAME, curName)
                    .remove(KEY_PENDING_TARGET_CODE)
                    .remove(KEY_PENDING_TARGET_NAME)
                    .remove(KEY_PENDING_FROM_CODE)
                    .remove(KEY_PENDING_STARTED_AT)
                    .remove(KEY_PENDING_APK_PATH)
                    .remove(KEY_PENDING_WAITING_PERMISSION)
                    .remove(KEY_LAST_NOTIFIED_SIG)
                    .apply()
                com.example.fitnesskindv6.ai.NotificationHelper.cancelAppUpdateNotification(activity)

                val prevCheckedAt = prefs.getLong(KEY_LAST_CHECKED_AT, _updateState.value.lastSuccessfulCheckedAtMillis)
                val prevCheckedSrc = prefs.getString(KEY_LAST_CHECKED_SOURCE, _updateState.value.lastSuccessfulSourceLabel).orEmpty()
                val prevPub = prefs.getString(KEY_LAST_REMOTE_PUBLISHED, _updateState.value.publishedAtBerlin).orEmpty()
                _updateState.value = AndroidUpdateState(
                    ok = true,
                    currentVersionName = curName,
                    currentVersionCode = curCode,
                    currentCommitSha = BuildConfig.APP_GIT_COMMIT,
                    remoteVersionName = curName,
                    remoteVersionCode = curCode,
                    hasUpdate = false,
                    updateCount = 0,
                    sourceLabel = prevCheckedSrc.ifBlank { "App-Updater Installation" },
                    publishedAtBerlin = prevPub.ifBlank { formatBerlinTimestamp(nowMs) },
                    statusMessage = "Update abgeschlossen: Du nutzt jetzt v$curName (Build $curCode), installiert am ${formatBerlinTimestamp(nowMs)}.",
                    checkedAtMillis = prevCheckedAt,
                    lastSuccessfulCheckedAtMillis = prevCheckedAt,
                    lastSuccessfulSourceLabel = prevCheckedSrc,
                    lastInstalledAtMillis = nowMs,
                    lastInstalledVersionCode = curCode,
                    lastInstalledVersionName = curName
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
                // Rueckkehr ohne Abschluss: Zertifikat wurde bereits vor Installer-Start geprueft,
                // daher kein falscher Signaturkonflikt-Hinweis bei blossem Nutzer-Abbruch!
                prefs.edit()
                    .remove(KEY_PENDING_TARGET_CODE)
                    .remove(KEY_PENDING_TARGET_NAME)
                    .remove(KEY_PENDING_FROM_CODE)
                    .remove(KEY_PENDING_STARTED_AT)
                    .apply()

                val targetLabel = buildVersionLabel(pendingTargetName, pendingTargetCode)
                AlertDialog.Builder(activity)
                    .setTitle("Installation abgebrochen")
                    .setMessage(
                        "Was: Das Update auf $targetLabel wurde nicht abgeschlossen (weiterhin Build $curCode aktiv).\n\n" +
                            "Warum: Der Android-Installer wurde vorzeitig beendet oder auf dem Gerät war nicht genügend freier Speicherplatz vorhanden (die Signatur war bereits erfolgreich geprüft).\n\n" +
                            "Nächster Schritt: Tippe auf „App-Updater öffnen“, um die Installation direkt erneut zu starten."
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

    fun showUpdaterDialog(activity: AppCompatActivity, forceManualCheck: Boolean = false) {
        if (BuildConfig.IS_PLAY_STORE_BUILD) {
            val (curName, curCode) = getInstalledVersion(activity)
            val builtAt = BuildConfig.APP_BUILT_AT_BERLIN.ifBlank { "Google Play Release" }
            AlertDialog.Builder(activity)
                .setTitle("App-Updates (Google Play)")
                .setMessage(
                    "Installierte Version: v$curName (Build $curCode)\n" +
                        "Stand: $builtAt\n" +
                        "Quelle: Google Play Store (${BuildConfig.APPLICATION_ID})\n\n" +
                        "Updates für die Play-Store-Version von FitnessKind werden sicher und automatisch über den Google Play Store bereitgestellt."
                )
                .setPositiveButton("Im Google Play Store öffnen") { _, _ ->
                    val pkg = BuildConfig.APPLICATION_ID
                    try {
                        activity.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))
                        )
                    } catch (_: Exception) {
                        try {
                            activity.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg"))
                            )
                        } catch (_: Exception) {
                            Toast.makeText(activity, "Google Play Store konnte nicht geöffnet werden.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                .setNegativeButton("Schließen", null)
                .show()
            return
        }
        ensureHydrated(activity)
        MenuFactory.createStandardMenu(activity, R.layout.dialog_app_updater) { view, dialog ->
            val btnClose = view.findViewById<ImageButton>(R.id.btnCloseAppUpdaterSheet)
            val tvVer = view.findViewById<TextView>(R.id.tvUpdaterVersionInfo)
            val tvLiveChecking = view.findViewById<TextView>(R.id.tvUpdaterLiveChecking)
            val tvLastChecked = view.findViewById<TextView>(R.id.tvUpdaterLastChecked)
            val tvLastUpdated = view.findViewById<TextView>(R.id.tvUpdaterLastUpdated)
            val tvNextAutoCheck = view.findViewById<TextView>(R.id.tvUpdaterNextAutoCheck)
            val tvLatestRelease = view.findViewById<TextView>(R.id.tvUpdaterLatestRelease)
            val tvMeta = view.findViewById<TextView>(R.id.tvUpdaterMetaInfo)
            val tvBadge = view.findViewById<TextView>(R.id.tvUpdaterBadgePill)
            val tvStatus = view.findViewById<TextView>(R.id.tvUpdaterStatus)
            val tvChecksum = view.findViewById<TextView>(R.id.tvUpdaterChecksumInfo)
            val tvError = view.findViewById<TextView>(R.id.tvUpdaterErrorBox)
            val tvSecondaryNote = view.findViewById<TextView>(R.id.tvUpdaterSecondaryNote)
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
            var stateCollectJob: Job? = null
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

            fun showSecondaryNote(msg: String?) {
                if (msg.isNullOrBlank()) {
                    tvSecondaryNote.visibility = View.GONE
                    tvSecondaryNote.text = ""
                } else {
                    tvSecondaryNote.text = msg
                    tvSecondaryNote.visibility = View.VISIBLE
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
                val certMatchesRelease = isInstalledReleaseSigned(activity, st.releaseCertSha256)
                val signLabel = if (certMatchesRelease) {
                    "Release-Signatur (geprüft)"
                } else {
                    "Abweichende Signatur / Debug-Build"
                }
                tvVer.text = "Installiert: v${st.currentVersionName} (Build ${st.currentVersionCode} · $signLabel)"

                // Live-Hinweis waehrend aktiver Pruefung
                if (st.isChecking) {
                    val startStr = formatBerlinTimestampWithSeconds(
                        if (st.checkingStartedAtMillis > 0L) st.checkingStartedAtMillis else System.currentTimeMillis()
                    )
                    val modePart = if (st.checkingModeLabel.isNotBlank()) " · ${st.checkingModeLabel}" else ""
                    tvLiveChecking.text = "Prüfe gerade … (Start: $startStr$modePart)"
                    tvLiveChecking.visibility = View.VISIBLE
                    btnCheck.isEnabled = false
                } else {
                    tvLiveChecking.visibility = View.GONE
                    if (activeDownloadJob?.isActive != true) {
                        btnCheck.isEnabled = true
                    }
                }

                // 1. Zuletzt ausgelesen (echter gespeicherter Zeitstempel der letzten erfolgreichen Pruefung + Quelle)
                val lastCheckedMs = maxOf(st.lastSuccessfulCheckedAtMillis, getLastCheckedAtMillis(activity))
                val lastCheckedSrc = st.lastSuccessfulSourceLabel.ifBlank { getLastCheckedSource(activity) }
                tvLastChecked.text = if (lastCheckedMs > 0L) {
                    val srcPart = if (lastCheckedSrc.isNotBlank()) " · Quelle: $lastCheckedSrc" else ""
                    "Zuletzt ausgelesen: ${formatBerlinTimestamp(lastCheckedMs)}$srcPart"
                } else {
                    "Zuletzt ausgelesen: noch keine erfolgreiche Prüfung durchgeführt"
                }

                // 2. Zuletzt geupdatet (echter Installations-Zeitstempel — nie erfunden)
                val lastInstMs = maxOf(st.lastInstalledAtMillis, getLastInstalledAtMillis(activity))
                tvLastUpdated.text = if (lastInstMs > 0L) {
                    val instBuild = if (st.lastInstalledVersionCode > 0L) {
                        " (${buildVersionLabel(st.lastInstalledVersionName, st.lastInstalledVersionCode)})"
                    } else {
                        ""
                    }
                    "Zuletzt geupdatet: ${formatBerlinTimestamp(lastInstMs)}$instBuild · Quelle: App-Updater Installation"
                } else {
                    "Zuletzt geupdatet: noch kein Update über den Updater installiert"
                }

                // 3. Naechster automatischer Check (ehrlich ohne falsche Genauigkeit)
                tvNextAutoCheck.text = "Nächster automatischer Check: ${buildNextAutoCheckLabel(activity)}"

                // 4. Neuestes gefundenes Release (Version, Build, Veroeffentlichungszeitpunkt, Quelle)
                tvLatestRelease.text = if (st.remoteVersionCode > 0L) {
                    val relVer = buildVersionLabel(st.remoteVersionName, st.remoteVersionCode)
                    val pubPart = if (st.publishedAtBerlin.isNotBlank()) " · veröffentlicht: ${st.publishedAtBerlin}" else ""
                    val srcPart = if (lastCheckedSrc.isNotBlank()) " · Quelle: $lastCheckedSrc" else ""
                    "Neuestes gefundenes Release: $relVer$pubPart$srcPart"
                } else {
                    "Neuestes gefundenes Release: noch kein Release erfolgreich ausgelesen"
                }

                tvMeta.visibility = View.GONE

                tvStatus.text = st.statusMessage
                val integrityErr = if (st.ok && st.hasUpdate && st.remoteVersionCode > st.currentVersionCode) {
                    validateMandatoryIntegrityMetadata(st)
                } else {
                    null
                }
                val primaryErr = st.errorMessage.takeIf { !st.ok || it.isNotBlank() } ?: integrityErr
                showError(primaryErr?.takeIf { it.isNotBlank() })
                // Firestore-Zweitquellen-Hinweis getrennt vom roten Primaerfehler zeigen, damit GitHub nie blockiert wirkt
                showSecondaryNote(if (st.ok) st.firestoreErrorNote.takeIf { it.isNotBlank() } else null)
                refreshPermissionCard()

                if (st.ok && st.hasUpdate && st.remoteVersionCode > st.currentVersionCode) {
                    val count = maxOf(1, st.updateCount)
                    tvBadge.text = if (count > 99) "99+" else count.toString()
                    tvBadge.visibility = View.VISIBLE
                    btnInstall.visibility = if (st.apkDownloadUrl.isNotBlank()) View.VISIBLE else View.GONE
                    if (activeDownloadJob?.isActive != true) {
                        btnInstall.text = if (isSignatureSwitchNeededBeforeDownload(activity, st)) {
                            "Signaturwechsel-Hinweis öffnen"
                        } else {
                            "Update installieren"
                        }
                    }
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
                } else if (st.ok && st.hasUpdate) {
                    checkParts.add("SHA-256: fehlt/ungültig")
                }
                if (checkParts.isNotEmpty() && st.ok && st.hasUpdate) {
                    tvChecksum.text = checkParts.joinToString(" · ")
                    tvChecksum.visibility = View.VISIBLE
                } else {
                    tvChecksum.visibility = View.GONE
                }

                if (st.releaseNotes.isNotBlank() && st.ok && st.hasUpdate) {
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

            // Live-Updates im offenen Dialog: jede manuelle ODER automatische Pruefung aktualisiert sofort!
            stateCollectJob = activity.lifecycleScope.launch {
                updateState.collectLatest { st ->
                    if (dialog.isShowing) {
                        renderState(st)
                    }
                }
            }

            dialog.setOnDismissListener {
                activeDownloadJob?.cancel()
                stateCollectJob?.cancel()
                activePermissionRefreshCallback = null
            }

            renderState(_updateState.value)

            fun runUpdateSearch(isManual: Boolean) {
                if (activeDownloadJob?.isActive == true) return
                btnCheck.isEnabled = false
                btnInstall.isEnabled = false
                layoutProgress.visibility = View.VISIBLE
                tvProgressPhase.text = if (isManual) {
                    "Prüfe GitHub Releases & release-meta.json (sofort, ohne Cache)…"
                } else {
                    "Prüfe GitHub Releases (ohne Cache)…"
                }
                tvProgressPercent.text = "…"
                energyBar.setProgressState(18, true)

                activity.lifecycleScope.launch {
                    val res = checkForUpdatesNow(activity, isManual = isManual, fromWorker = false)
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

            fun openReleaseInBrowserSafe(url: String) {
                try {
                    activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (_: Exception) {
                    showError("Browser konnte nicht geöffnet werden. Ursache: Keine Browser-App für HTTPS-Links gefunden. Nächster Schritt: Link kopieren und manuell im Browser öffnen ($url).")
                }
            }

            fun startDownloadAndInstall(st: AndroidUpdateState) {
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
                                showError("Installations-Erlaubnis fehlt: Ursache: Android blockiert APK-Installationen aus FitnessKind bis zur einmaligen Freigabe. Nächster Schritt: Oben auf „Android-Einstellung öffnen“ tippen, „Diese Quelle zulassen“ aktivieren und zurückkehren – die Installation startet dann automatisch.")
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
                    showError("Android-Einstellungen konnten nicht geöffnet werden. Ursache: System-Einstellungsseite nicht direkt erreichbar. Nächster Schritt: Manuell öffnen unter Einstellungen -> Apps -> FitnessKind -> Unbekannte Apps installieren.")
                }
            }

            btnOpenBrowser.setOnClickListener {
                val targetUrl = _updateState.value.releasePageUrl.ifBlank { GITHUB_RELEASES_PAGE }
                openReleaseInBrowserSafe(targetUrl)
            }

            // Manuelle Pruefung startet IMMER sofort ohne Cache und ohne Cooldown — auch direkt zweimal hintereinander!
            btnCheck.setOnClickListener { runUpdateSearch(isManual = true) }

            btnInstall.setOnClickListener {
                // Laufenden Download abbrechen
                if (activeDownloadJob?.isActive == true) {
                    activeDownloadJob?.cancel()
                    activeDownloadJob = null
                    layoutProgress.visibility = View.GONE
                    energyBar.setProgressState(0, false)
                    btnInstall.text = "Update installieren"
                    btnCheck.isEnabled = true
                    showError("Download abgebrochen. Ursache: Vorgang wurde manuell gestoppt. Nächster Schritt: Bei Bedarf erneut auf „Update installieren“ tippen.")
                    return@setOnClickListener
                }

                val st = _updateState.value
                if (!st.ok || !st.hasUpdate || st.remoteVersionCode <= st.currentVersionCode) {
                    showError("Kein neueres Update verfügbar (installiert: Build ${st.currentVersionCode}). Nächster Schritt: Bei Bedarf erneut auf „Auf Updates prüfen“ tippen.")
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

                // Pflicht-Warnung VOR Download bei abweichender Signatur (Debug -> Release Wechsel)
                if (isSignatureSwitchNeededBeforeDownload(activity, st)) {
                    val releaseUrl = st.releasePageUrl.ifBlank { GITHUB_RELEASES_PAGE }
                    val installedCert = getInstalledAppCertSha256(activity).take(10)
                    val targetCert = st.releaseCertSha256.trim().ifBlank { KNOWN_RELEASE_CERT_SHA256 }.take(10)
                    AlertDialog.Builder(activity)
                        .setTitle("Einmaliger Signaturwechsel erforderlich")
                        .setMessage(
                            "Was: Deine installierte App nutzt ein anderes Zertifikat ($installedCert…) als das offizielle Release ($targetCert…).\n\n" +
                                "Warum: Android lehnt ein direktes Drüberinstallieren zwischen unterschiedlichen Signaturen ab. Eine im App-Zwischenspeicher geladene APK würde beim Deinstallieren ebenfalls gelöscht.\n\n" +
                                "Exakte Reihenfolge:\n" +
                                "1. Release-Link jetzt sichern (im Browser öffnen oder kopieren), damit die APK im Android-Download-Ordner landet.\n" +
                                "2. Alte FitnessKind-App einmalig deinstallieren.\n" +
                                "3. Neue Release-APK aus dem Browser/Download-Ordner installieren.\n" +
                                "4. App öffnen und einmalig neu anmelden (alle Cloud-Daten bleiben gespeichert).\n\n" +
                                "Ab dieser Release-Version funktionieren alle künftigen Updates direkt hier in der App ohne Neuinstallation."
                        )
                        .setPositiveButton("Release im Browser öffnen") { _, _ ->
                            openReleaseInBrowserSafe(releaseUrl)
                        }
                        .setNeutralButton("Release-Link kopieren") { _, _ ->
                            copyReleaseUrlToClipboard(activity, releaseUrl)
                        }
                        .setNegativeButton("Abbrechen", null)
                        .show()
                    return@setOnClickListener
                }

                startDownloadAndInstall(st)
            }

            btnClose?.setOnClickListener {
                activeDownloadJob?.cancel()
                stateCollectJob?.cancel()
                dialog.dismiss()
            }

            // Beim Oeffnen: bei direkter Suche (z. B. Benachrichtigungen-Menue) immer sofort manuell pruefen;
            // beim normalen Oeffnen automatisch pruefen, falls noch keine Auslese vorliegt oder die letzte erfolgreiche Auslese aelter als 15 Min. ist.
            if (forceManualCheck) {
                runUpdateSearch(isManual = true)
            } else {
                val lastSuccessMs = getLastCheckedAtMillis(activity)
                val isStale = lastSuccessMs <= 0L || (System.currentTimeMillis() - lastSuccessMs) >= START_STALE_INTERVAL_MS
                if (isStale) {
                    runUpdateSearch(isManual = false)
                }
            }
        }.show()
    }
}
