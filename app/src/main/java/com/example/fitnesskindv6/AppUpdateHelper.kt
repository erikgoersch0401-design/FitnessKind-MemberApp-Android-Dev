package com.example.fitnesskindv6

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.google.firebase.Firebase
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class AndroidUpdateState(
    val ok: Boolean = true,
    val currentVersionName: String = "Alpha / 1.0 /",
    val currentVersionCode: Long = 1L,
    val remoteVersionName: String = "",
    val remoteVersionCode: Long = 0L,
    val hasUpdate: Boolean = false,
    val updateCount: Int = 0,
    val apkDownloadUrl: String = "",
    val releaseNotes: String = "",
    val statusMessage: String = "Aktuellster Stand installiert.",
    val checkedAtMillis: Long = 0L
)

object AppUpdateHelper {

    private const val PREFS_UPDATE_NOTIFY = "app_update_notify_prefs"
    private const val KEY_LAST_NOTIFIED_SIG = "last_notified_version_sig"
    private const val KEY_LAST_CHECKED_AT = "last_checked_at_millis"

    private val _updateState = MutableStateFlow(AndroidUpdateState())
    val updateState: StateFlow<AndroidUpdateState> = _updateState.asStateFlow()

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

    private fun maybeNotifyAboutUpdate(context: Context, state: AndroidUpdateState) {
        val prefs = context.getSharedPreferences(PREFS_UPDATE_NOTIFY, Context.MODE_PRIVATE)
        prefs.edit().putLong(KEY_LAST_CHECKED_AT, state.checkedAtMillis).apply()

        if (!state.hasUpdate) {
            prefs.edit().remove(KEY_LAST_NOTIFIED_SIG).apply()
            com.example.fitnesskindv6.ai.NotificationHelper.cancelAppUpdateNotification(context)
            return
        }

        if (!com.example.fitnesskindv6.ai.NotificationHelper.isAppUpdateNotificationEnabled(context)) {
            com.example.fitnesskindv6.ai.NotificationHelper.cancelAppUpdateNotification(context)
            return
        }

        val versionSig = "${state.remoteVersionName.trim()}|${state.remoteVersionCode}|${state.updateCount}"
        val lastSig = prefs.getString(KEY_LAST_NOTIFIED_SIG, "") ?: ""
        if (versionSig == lastSig) return

        val labelVer = state.remoteVersionName.ifBlank {
            if (state.remoteVersionCode > 0L) "Build ${state.remoteVersionCode}" else ""
        }
        com.example.fitnesskindv6.ai.NotificationHelper.showAppUpdateNotification(
            context = context,
            versionLabel = labelVer,
            updateCount = state.updateCount,
            releaseNotes = state.releaseNotes
        )
        prefs.edit().putString(KEY_LAST_NOTIFIED_SIG, versionSig).apply()
    }

    fun getInstalledVersion(context: Context): Pair<String, Long> {
        return try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
            val name = info.versionName ?: "1.0"
            name to code
        } catch (_: Exception) {
            "1.0" to 1L
        }
    }

    fun applyCloudConfigSnapshot(context: Context, config: GlobalDashboardConfig) {
        val (curName, curCode) = getInstalledVersion(context)
        val hasNewByCode = config.androidLatestVersionCode > curCode && config.androidLatestVersionCode > 0L
        val hasNewByName = config.androidLatestVersionName.isNotBlank() &&
            config.androidLatestVersionName.trim() != curName.trim()
        val hasUpdate = hasNewByCode || hasNewByName
        val count = if (hasUpdate) maxOf(1, config.androidUpdateCommitCount) else 0
        val labelVer = config.androidLatestVersionName.ifBlank {
            if (config.androidLatestVersionCode > 0L) "Build ${config.androidLatestVersionCode}" else curName
        }
        val msg = if (hasUpdate) {
            if (count == 1) "1 neues Update verfügbar ($labelVer)" else "$count neue Updates verfügbar ($labelVer)"
        } else {
            "Du nutzt bereits den aktuellsten Stand ($curName · Build $curCode)."
        }
        val next = AndroidUpdateState(
            ok = true,
            currentVersionName = curName,
            currentVersionCode = curCode,
            remoteVersionName = config.androidLatestVersionName,
            remoteVersionCode = config.androidLatestVersionCode,
            hasUpdate = hasUpdate,
            updateCount = count,
            apkDownloadUrl = config.androidApkDownloadUrl,
            releaseNotes = config.androidReleaseNotes,
            statusMessage = msg,
            checkedAtMillis = System.currentTimeMillis()
        )
        _updateState.value = next
        maybeNotifyAboutUpdate(context, next)
    }

    suspend fun checkForUpdatesNow(context: Context): AndroidUpdateState = withContext(Dispatchers.IO) {
        val (curName, curCode) = getInstalledVersion(context)
        try {
            val doc = Firebase.firestore
                .collection("admin_config")
                .document("global_dashboard")
                .get(Source.SERVER)
                .await()

            val hasFirestoreUpdate = doc != null && doc.exists() && run {
                val remCode = (doc.get("androidLatestVersionCode") as? Number)?.toLong()
                    ?: doc.getString("androidLatestVersionCode")?.toLongOrNull()
                    ?: 0L
                val remName = doc.getString("androidLatestVersionName")?.trim().orEmpty()
                val apkUrl = doc.getString("androidApkDownloadUrl")?.trim().orEmpty()
                ((remCode > curCode && remCode > 0L) || (remName.isNotBlank() && remName != curName.trim())) && apkUrl.isNotBlank()
            }

            if (hasFirestoreUpdate && doc != null) {
                val remCode = (doc.get("androidLatestVersionCode") as? Number)?.toLong()
                    ?: doc.getString("androidLatestVersionCode")?.toLongOrNull()
                    ?: 0L
                val remName = doc.getString("androidLatestVersionName")?.trim().orEmpty()
                val rawCount = (doc.get("androidUpdateCommitCount") as? Number)?.toInt()
                    ?: doc.getString("androidUpdateCommitCount")?.toIntOrNull()
                    ?: 0
                val apkUrl = doc.getString("androidApkDownloadUrl")?.trim().orEmpty()
                val notes = doc.getString("androidReleaseNotes")?.trim().orEmpty()

                val count = maxOf(1, rawCount)
                val labelVer = remName.ifBlank { if (remCode > 0L) "Build $remCode" else curName }
                val msg = if (count == 1) "1 neues Update verfügbar ($labelVer)" else "$count neue Updates verfügbar ($labelVer)"
                val next = AndroidUpdateState(
                    ok = true,
                    currentVersionName = curName,
                    currentVersionCode = curCode,
                    remoteVersionName = remName,
                    remoteVersionCode = remCode,
                    hasUpdate = true,
                    updateCount = count,
                    apkDownloadUrl = apkUrl,
                    releaseNotes = notes,
                    statusMessage = msg,
                    checkedAtMillis = System.currentTimeMillis()
                )
                _updateState.value = next
                maybeNotifyAboutUpdate(context, next)
                return@withContext next
            }
        } catch (_: Exception) {
            // Fall through to GitHub Release check or latest Realtime Cloud snapshot
        }

        // Automatischer Fallback: GitHub Releases API (direkter APK-Download ohne USB-Debugging)
        val ghRelease = fetchLatestGithubReleaseApk(curName, curCode)
        if (ghRelease != null) {
            _updateState.value = ghRelease
            maybeNotifyAboutUpdate(context, ghRelease)
            return@withContext ghRelease
        }

        val currentCfg = CloudContentSyncManager.dashboardConfig.value
        if (currentCfg.isLoadedFromCloud) {
            applyCloudConfigSnapshot(context, currentCfg)
            return@withContext _updateState.value
        }

        val offlineState = AndroidUpdateState(
            ok = false,
            currentVersionName = curName,
            currentVersionCode = curCode,
            hasUpdate = false,
            updateCount = 0,
            statusMessage = "Aktuelle Version: $curName (Build $curCode). Keine Cloud-Verbindung für die Update-Suche.",
            checkedAtMillis = System.currentTimeMillis()
        )
        _updateState.value = offlineState
        return@withContext offlineState
    }

    private fun fetchLatestGithubReleaseApk(curName: String, curCode: Long): AndroidUpdateState? {
        return try {
            val url = URL("https://api.github.com/repos/erikgoersch0401-design/FitnessKindV6/releases/latest")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 10000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "FitnessKindV6-Updater")
            }
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = org.json.JSONObject(body)
            val tagName = json.optString("tag_name", "").trim()
            val releaseTitle = json.optString("name", tagName).trim()
            val releaseBody = json.optString("body", "").trim()
            val assets = json.optJSONArray("assets")
            var apkUrl = ""
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val dl = asset.optString("browser_download_url", "").trim()
                    if (dl.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = dl
                        break
                    }
                }
            }
            if (apkUrl.isBlank()) return null
            val codeMatch = Regex("""v(\d+)""").find(tagName)
            val remCode = codeMatch?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
            val hasUpdate = (remCode > curCode) || (tagName.isNotBlank() && !curName.contains(tagName.removePrefix("v"), ignoreCase = true))
            val msg = if (hasUpdate) {
                "Neues GitHub-Release verfügbar ($releaseTitle) – direkt als APK herunterladbar."
            } else {
                "Du nutzt bereits den aktuellsten Stand ($curName · Build $curCode)."
            }
            AndroidUpdateState(
                ok = true,
                currentVersionName = curName,
                currentVersionCode = curCode,
                remoteVersionName = releaseTitle,
                remoteVersionCode = remCode,
                hasUpdate = hasUpdate,
                updateCount = if (hasUpdate) 1 else 0,
                apkDownloadUrl = apkUrl,
                releaseNotes = releaseBody,
                statusMessage = msg,
                checkedAtMillis = System.currentTimeMillis()
            )
        } catch (_: Exception) {
            null
        }
    }

    fun showUpdaterDialog(activity: AppCompatActivity) {
        MenuFactory.createStandardMenu(activity, R.layout.dialog_app_updater) { view, dialog ->
            val btnClose = view.findViewById<ImageButton>(R.id.btnCloseAppUpdaterSheet)
            val tvVer = view.findViewById<TextView>(R.id.tvUpdaterVersionInfo)
            val tvBadge = view.findViewById<TextView>(R.id.tvUpdaterBadgePill)
            val tvStatus = view.findViewById<TextView>(R.id.tvUpdaterStatus)
            val tvNotes = view.findViewById<TextView>(R.id.tvUpdaterNotes)
            val energyBar = view.findViewById<EnergyWaveProgressBar>(R.id.energyUpdateProgressBar)
            val btnCheck = view.findViewById<Button>(R.id.btnCheckAndroidUpdates)
            val btnInstall = view.findViewById<Button>(R.id.btnInstallAndroidUpdate)

            fun renderState(st: AndroidUpdateState) {
                tvVer.text = "Installiert: ${st.currentVersionName} (Build ${st.currentVersionCode})"
                tvStatus.text = st.statusMessage
                if (st.hasUpdate && st.updateCount > 0) {
                    tvBadge.text = if (st.updateCount > 99) "99+" else st.updateCount.toString()
                    tvBadge.visibility = View.VISIBLE
                    btnInstall.visibility = if (st.apkDownloadUrl.isNotBlank()) View.VISIBLE else View.GONE
                } else {
                    tvBadge.visibility = View.GONE
                    btnInstall.visibility = View.GONE
                }
                if (st.releaseNotes.isNotBlank()) {
                    tvNotes.text = st.releaseNotes
                    tvNotes.visibility = View.VISIBLE
                } else {
                    tvNotes.visibility = View.GONE
                }
            }

            renderState(_updateState.value)

            fun runUpdateSearch() {
                btnCheck.isEnabled = false
                tvStatus.text = "Suche nach neuen Updates…"
                energyBar.visibility = View.VISIBLE
                energyBar.setProgressState(35, true)
                activity.lifecycleScope.launch {
                    val res = checkForUpdatesNow(activity)
                    renderState(res)
                    energyBar.setProgressState(100, false)
                    energyBar.postDelayed({ energyBar.visibility = View.GONE }, 380L)
                    btnCheck.isEnabled = true
                }
            }

            btnCheck.setOnClickListener { runUpdateSearch() }

            btnInstall.setOnClickListener {
                val st = _updateState.value
                val url = st.apkDownloadUrl.trim()
                if (url.isBlank()) {
                    Toast.makeText(activity, "Kein Update-Link hinterlegt.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (url.endsWith(".apk", ignoreCase = true) && url.startsWith("http", ignoreCase = true)) {
                    btnInstall.isEnabled = false
                    btnCheck.isEnabled = false
                    energyBar.visibility = View.VISIBLE
                    energyBar.setProgressState(8, true)
                    tvStatus.text = "Update wird heruntergeladen…"
                    activity.lifecycleScope.launch {
                        val file = downloadApkWithProgress(activity, url) { pct ->
                            activity.runOnUiThread {
                                energyBar.setProgressState(pct, true)
                            }
                        }
                        if (file != null && file.exists()) {
                            energyBar.setProgressState(100, false)
                            tvStatus.text = "Update geladen – Installer wird geöffnet."
                            try {
                                val apkUri = FileProvider.getUriForFile(
                                    activity,
                                    "${activity.packageName}.fileprovider",
                                    file
                                )
                                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(apkUri, "application/vnd.android.package-archive")
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                activity.startActivity(installIntent)
                                dialog.dismiss()
                            } catch (e: Exception) {
                                activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }
                        } else {
                            energyBar.setProgressState(0, false)
                            tvStatus.text = "Download im Hintergrund fehlgeschlagen – Browser wird geöffnet."
                            try {
                                activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            } catch (_: Exception) {}
                        }
                        btnInstall.isEnabled = true
                        btnCheck.isEnabled = true
                    }
                } else {
                    try {
                        activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    } catch (_: Exception) {
                        Toast.makeText(activity, "Link konnte nicht geöffnet werden.", Toast.LENGTH_SHORT).show()
                    }
                }
            }

            btnClose?.setOnClickListener { dialog.dismiss() }
            runUpdateSearch()
        }.show()
    }

    private suspend fun downloadApkWithProgress(
        context: Context,
        urlStr: String,
        onProgress: (Int) -> Unit
    ): File? = withContext(Dispatchers.IO) {
        try {
            val url = URL(urlStr)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 30000
                instanceFollowRedirects = true
                connect()
            }
            if (conn.responseCode !in 200..299) return@withContext null
            val total = conn.contentLengthLong.coerceAtLeast(1L)
            val outFile = File(context.cacheDir, "fitnesskind-update.apk")
            conn.inputStream.use { input ->
                FileOutputStream(outFile).use { output ->
                    val buf = ByteArray(16384)
                    var downloaded = 0L
                    var lastPct = -1
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        val pct = ((downloaded * 100L) / total).toInt().coerceIn(5, 99)
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress(pct)
                        }
                    }
                }
            }
            outFile
        } catch (_: Exception) {
            null
        }
    }
}
