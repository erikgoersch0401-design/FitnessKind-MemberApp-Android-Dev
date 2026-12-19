package com.example.fitnesskindv6

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

data class BitMePublicGenConfig(
    val enabled: Boolean = false,
    val killSwitch: Boolean = false,
    val activeMotor: String = "disabled",
    val workerBaseUrl: String = "",
    val stylizeEnabled: Boolean = true,
    val monthlyLimitDefault: Int = 3,
    val tariffLimits: Map<String, Int> = mapOf("standard" to 3, "basic" to 3, "premium" to 5, "vip" to 8),
    val privacyNoticeText: String = "Dein Selfie wird privat hochgeladen, optional über Google Vertex AI (EU) im FitnessKind-Stil vereinheitlicht und zur 3D-Erzeugung an den externen 3D-Dienst (Motor A: Meshy / Tripo3D, USA/Global; Aufbewahrung gemäß Anbieter-API) übertragen. Dein Roh-Selfie wird direkt nach Abschluss oder Fehler sowie automatisch spätestens nach 24 Stunden gelöscht. Dein normales Profilbild (profilePicUrl) wird niemals überschrieben.",
    val updatedAtBerlin: String = "",
    val sourceLabel: String = "Cloud (Firestore public_config/bitme_generator)"
)

data class BitMeUsageState(
    val monthKey: String = "",
    val usedCount: Int = 0,
    val activeJobId: String = "",
    val sourceLabel: String = "Cloud Live (Firestore bitme_usage)"
)

data class BitMeGenJobState(
    val jobId: String = "",
    val status: String = "",
    val progress: Int = 0,
    val errorCode: String = "",
    val errorMessageDe: String = "",
    val nextStepDe: String = "",
    val quotaRefunded: Boolean = false,
    val spriteFullUrl: String = "",
    val spriteHeadUrl: String = "",
    val spriteFullPath: String = "",
    val spriteHeadPath: String = "",
    val spriteVersion: Int = 0,
    val updatedAtBerlin: String = ""
) {
    fun isRunning(): Boolean = status in listOf("queued", "stylizing", "generating_3d", "rendering_sprites")
}

data class BitMeEligibility(
    val allowed: Boolean,
    val isAdmin: Boolean,
    val reason: String
)

class BitMeWorkerException(
    message: String,
    val code: String = "WORKER_ERROR",
    val nextStepDe: String = ""
) : Exception(message)

/**
 * Android Client fuer die FitnessKind BitMe Cloud-Generierung (API-Vertrag v1.0.0).
 * - Laedt workerBaseUrl ausschliesslich dynamisch aus Firestore public_config/bitme_generator (kein Hardcode).
 * - Komprimiert Selfies lokal (max. 1024 px, <= 5 MB JPEG) und laedt sie privat nach bitme_selfie_inputs/{uid}/.
 * - Speichert laufende jobId persistent in SharedPreferences und nimmt laufende Jobs nach App-Neustart automatisch wieder auf.
 * - Kein GLB/STL in der App, kein 16-KB-Problem, profilePicUrl bleibt unberuehrt.
 */
object BitMeGeneratorClient {

    private const val PREFS_NAME = "bitme_cloud_gen_prefs"
    private const val KEY_ACTIVE_JOB_ID = "active_job_id"
    private const val MAX_SELFIE_BYTES = 5 * 1024 * 1024

    fun formatBerlinNow(): String {
        val fmt = SimpleDateFormat("dd.MM.yyyy, HH:mm", Locale.GERMANY)
        fmt.timeZone = TimeZone.getTimeZone("Europe/Berlin")
        return fmt.format(Date()) + " Uhr (MEZ)"
    }

    fun currentBerlinMonthKey(): String {
        val fmt = SimpleDateFormat("yyyy-MM", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("Europe/Berlin")
        return fmt.format(Date())
    }

    fun savePersistedJobId(context: Context, jobId: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_ACTIVE_JOB_ID, jobId.trim()).apply()
    }

    fun getPersistedJobId(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE_JOB_ID, "")?.trim().orEmpty()
    }

    fun clearPersistedJobId(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().remove(KEY_ACTIVE_JOB_ID).apply()
    }

    fun checkEligibility(accountStatus: String, role: String, isGuest: Boolean): BitMeEligibility {
        val r = role.lowercase(Locale.ROOT).trim()
        if (r in listOf("admin", "superadmin", "studio_admin", "owner")) {
            return BitMeEligibility(allowed = true, isAdmin = true, reason = "Admin")
        }
        if (isGuest) {
            return BitMeEligibility(allowed = false, isAdmin = false, reason = "Gast-Zugang")
        }
        val st = accountStatus.lowercase(Locale.ROOT).trim()
        val blocked = listOf(
            "interessent", "gast", "guest", "ehemalig", "ehemaliges_mitglied",
            "former", "gekündigt", "gekuendigt", "inaktiv", "inactive", "gesperrt", "blocked", "pending"
        )
        if (st.isNotEmpty() && blocked.any { st.contains(it) }) {
            return BitMeEligibility(allowed = false, isAdmin = false, reason = "Status „$accountStatus“")
        }
        val allowed = listOf("aktiv", "active", "mitglied", "member", "bestandsmitglied", "vip", "premium", "basic", "standard")
        val ok = st.isNotEmpty() && allowed.any { st.contains(it) }
        return BitMeEligibility(
            allowed = ok,
            isAdmin = false,
            reason = if (ok) "Aktives Mitglied" else "Status „${accountStatus.ifBlank { "unbekannt" }}“"
        )
    }

    fun resolveMonthlyLimit(cfg: BitMePublicGenConfig, tariffKey: String): Int {
        val key = tariffKey.lowercase(Locale.ROOT).trim()
        if (key.isNotEmpty() && cfg.tariffLimits.containsKey(key)) {
            return (cfg.tariffLimits[key] ?: cfg.monthlyLimitDefault).coerceAtLeast(0)
        }
        return cfg.monthlyLimitDefault.coerceAtLeast(0)
    }

    suspend fun loadPublicConfig(forceServer: Boolean = false): BitMePublicGenConfig = withContext(Dispatchers.IO) {
        val ref = Firebase.firestore.collection("public_config").document("bitme_generator")
        val snap = try {
            if (forceServer) ref.get(Source.SERVER).await() else ref.get().await()
        } catch (_: Exception) {
            ref.get().await()
        }
        if (!snap.exists()) {
            return@withContext BitMePublicGenConfig(
                updatedAtBerlin = formatBerlinNow(),
                sourceLabel = "Standardwert (public_config/bitme_generator noch nicht initialisiert)"
            )
        }
        val rawLimits = snap.get("tariffLimits") as? Map<*, *>
        val parsedLimits = mutableMapOf<String, Int>()
        rawLimits?.forEach { (k, v) ->
            val key = k?.toString()?.lowercase(Locale.ROOT)?.trim().orEmpty()
            val num = (v as? Number)?.toInt()
            if (key.isNotEmpty() && num != null) parsedLimits[key] = num.coerceIn(0, 50)
        }
        if (parsedLimits.isEmpty()) {
            parsedLimits["standard"] = 3
            parsedLimits["basic"] = 3
            parsedLimits["premium"] = 5
            parsedLimits["vip"] = 8
        }
        val fromCache = snap.metadata.isFromCache
        BitMePublicGenConfig(
            enabled = snap.getBoolean("enabled") ?: false,
            killSwitch = snap.getBoolean("killSwitch") ?: false,
            activeMotor = snap.getString("activeMotor")?.trim().orEmpty().ifBlank { "disabled" },
            workerBaseUrl = snap.getString("workerBaseUrl")?.trim().orEmpty().trimEnd('/'),
            stylizeEnabled = snap.getBoolean("stylizeEnabled") ?: true,
            monthlyLimitDefault = (snap.getLong("monthlyLimitDefault")?.toInt() ?: 3).coerceIn(0, 50),
            tariffLimits = parsedLimits,
            privacyNoticeText = snap.getString("privacyNoticeText")?.trim().orEmpty()
                .ifBlank { BitMePublicGenConfig().privacyNoticeText },
            updatedAtBerlin = snap.getString("updatedAtBerlin")?.trim().orEmpty().ifBlank { formatBerlinNow() },
            sourceLabel = if (fromCache) {
                "Cloud Cache (Firestore public_config/bitme_generator)"
            } else {
                "Cloud Live (Firestore public_config/bitme_generator)"
            }
        )
    }

    suspend fun loadUserUsage(uid: String): BitMeUsageState = withContext(Dispatchers.IO) {
        val monthKey = currentBerlinMonthKey()
        val docId = "${uid}_$monthKey"
        try {
            val snap = Firebase.firestore.collection("bitme_usage").document(docId).get().await()
            if (!snap.exists()) {
                return@withContext BitMeUsageState(monthKey = monthKey, usedCount = 0, activeJobId = "")
            }
            BitMeUsageState(
                monthKey = snap.getString("monthKey") ?: monthKey,
                usedCount = (snap.getLong("usedCount")?.toInt() ?: 0).coerceAtLeast(0),
                activeJobId = snap.getString("activeJobId")?.trim().orEmpty(),
                sourceLabel = if (snap.metadata.isFromCache) "Cloud Cache (Firestore bitme_usage)" else "Cloud Live (Firestore bitme_usage)"
            )
        } catch (_: Exception) {
            BitMeUsageState(monthKey = monthKey, usedCount = 0, activeJobId = "", sourceLabel = "Cloud-Abruf fehlgeschlagen")
        }
    }

    suspend fun loadJobById(jobId: String): BitMeGenJobState? = withContext(Dispatchers.IO) {
        if (jobId.isBlank()) return@withContext null
        try {
            val snap = Firebase.firestore.collection("bitme_generation_jobs").document(jobId).get().await()
            if (!snap.exists()) return@withContext null
            mapDocToJob(snap.id, snap.data ?: emptyMap())
        } catch (_: Exception) {
            null
        }
    }

    fun observeJob(jobId: String, onUpdate: (BitMeGenJobState) -> Unit): ListenerRegistration {
        return Firebase.firestore.collection("bitme_generation_jobs").document(jobId)
            .addSnapshotListener { snap, _ ->
                if (snap != null && snap.exists()) {
                    onUpdate(mapDocToJob(snap.id, snap.data ?: emptyMap()))
                }
            }
    }

    suspend fun compressUriToJpeg(context: Context, uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val maxDim = 1024
        var sample = 1
        while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val rawBmp = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: throw BitMeWorkerException("Das ausgewählte Foto konnte nicht gelesen werden.", "INVALID_SELFIE")

        val scale = minOf(1f, maxDim.toFloat() / maxOf(rawBmp.width, rawBmp.height).coerceAtLeast(1))
        val scaled = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                rawBmp,
                (rawBmp.width * scale).toInt().coerceAtLeast(128),
                (rawBmp.height * scale).toInt().coerceAtLeast(128),
                true
            )
        } else {
            rawBmp
        }
        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 86, baos)
        if (scaled !== rawBmp) scaled.recycle()
        rawBmp.recycle()
        val bytes = baos.toByteArray()
        if (bytes.size > MAX_SELFIE_BYTES) {
            throw BitMeWorkerException(
                "Das Foto überschreitet die maximale Größe von 5 MB.",
                "SELFIE_TOO_LARGE",
                "Bitte ein kleineres Frontfoto auswählen."
            )
        }
        bytes
    }

    suspend fun uploadSelfiePrivate(uid: String, jpegBytes: ByteArray): String = withContext(Dispatchers.IO) {
        if (jpegBytes.size > MAX_SELFIE_BYTES) {
            throw BitMeWorkerException("Das Foto ist größer als 5 MB.", "SELFIE_TOO_LARGE")
        }
        val path = "bitme_selfie_inputs/$uid/selfie_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg"
        val ref = FirebaseStorage.getInstance().reference.child(path)
        val meta = StorageMetadata.Builder()
            .setContentType("image/jpeg")
            .setCacheControl("no-store, private")
            .build()
        // Strikte Privatsphaere: kein downloadUrl-Abruf; der Cloud-Worker liest serverseitig und loescht sofort.
        ref.putBytes(jpegBytes, meta).await()
        path
    }

    suspend fun deleteSelfiePrivate(storagePath: String) = withContext(Dispatchers.IO) {
        if (storagePath.isBlank()) return@withContext
        try {
            FirebaseStorage.getInstance().reference.child(storagePath).delete().await()
        } catch (_: Exception) {
        }
    }

    suspend fun startJob(
        context: Context,
        workerBaseUrl: String,
        selfieStoragePath: String,
        stylePreset: String,
        consentAccepted: Boolean,
        idempotencyKey: String
    ): BitMeGenJobState = withContext(Dispatchers.IO) {
        val base = workerBaseUrl.trim().trimEnd('/')
        if (!base.startsWith("https://")) {
            throw BitMeWorkerException(
                "Kein gültiger Cloud-Worker konfiguriert.",
                "WORKER_NOT_CONFIGURED",
                "Bitte im Studio Manager eine gültige HTTPS Worker-URL hinterlegen."
            )
        }
        val idToken = FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
            ?: throw BitMeWorkerException("Bitte zuerst mit deinem FitnessKind-Konto anmelden.", "UNAUTHORIZED")

        val body = JSONObject().apply {
            put("inputStoragePath", selfieStoragePath)
            put("stylePreset", stylePreset)
            put("consentAccepted", consentAccepted)
            put("idempotencyKey", idempotencyKey)
        }
        val json = postOrGetJson("$base/api/bitme/generate", "POST", idToken, body, idempotencyKey)
        val jobJson = json.optJSONObject("job") ?: json
        val state = parseJobJson(jobJson)
        if (state.jobId.isNotEmpty()) {
            savePersistedJobId(context, state.jobId)
        }
        state
    }

    suspend fun fetchActiveJobFromWorker(context: Context, workerBaseUrl: String): Pair<BitMeGenJobState?, BitMeUsageState?> =
        withContext(Dispatchers.IO) {
            val base = workerBaseUrl.trim().trimEnd('/')
            if (!base.startsWith("https://")) return@withContext Pair(null, null)
            val idToken = try {
                FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
            } catch (_: Exception) {
                null
            } ?: return@withContext Pair(null, null)

            try {
                val json = postOrGetJson("$base/api/bitme/jobs/active", "GET", idToken, null, null)
                val jobObj = json.optJSONObject("activeJob")
                val job = if (jobObj != null) parseJobJson(jobObj) else null
                if (job != null && job.isRunning()) {
                    savePersistedJobId(context, job.jobId)
                } else if (job == null) {
                    clearPersistedJobId(context)
                }
                val uObj = json.optJSONObject("usage")
                val usage = if (uObj != null) {
                    BitMeUsageState(
                        monthKey = uObj.optString("monthKey", currentBerlinMonthKey()),
                        usedCount = uObj.optInt("usedCount", 0),
                        activeJobId = uObj.optString("activeJobId", ""),
                        sourceLabel = json.optString("source", "Cloud Run Worker (Live)")
                    )
                } else if (json.has("used")) {
                    BitMeUsageState(
                        monthKey = json.optString("monthKey", currentBerlinMonthKey()),
                        usedCount = json.optInt("used", 0),
                        activeJobId = job?.jobId.orEmpty(),
                        sourceLabel = json.optString("source", "Cloud Run Worker (Live)")
                    )
                } else null
                Pair(job, usage)
            } catch (_: Exception) {
                val savedId = getPersistedJobId(context)
                val fallbackJob = if (savedId.isNotEmpty()) loadJobById(savedId) else null
                Pair(fallbackJob, null)
            }
        }

    private fun postOrGetJson(
        urlStr: String,
        method: String,
        idToken: String,
        payload: JSONObject?,
        idempotencyKey: String?
    ): JSONObject {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 30_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer $idToken")
            if (!idempotencyKey.isNullOrBlank()) {
                setRequestProperty("X-Idempotency-Key", idempotencyKey)
            }
            if (payload != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        try {
            if (payload != null) {
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val parsed = try { JSONObject(text) } catch (_: Exception) { JSONObject() }
            if (code !in 200..299) {
                val msg = parsed.optString("errorGerman").ifBlank {
                    parsed.optString("messageDe").ifBlank {
                        parsed.optString("error").ifBlank { "Cloud-Worker-Fehler (HTTP $code)" }
                    }
                }
                throw BitMeWorkerException(
                    message = msg,
                    code = parsed.optString("errorCode").ifBlank { parsed.optString("code", "HTTP_$code") },
                    nextStepDe = parsed.optString("nextStepGerman").ifBlank { parsed.optString("nextStepDe", "") }
                )
            }
            return parsed
        } finally {
            conn.disconnect()
        }
    }

    private fun parseJobJson(obj: JSONObject): BitMeGenJobState = BitMeGenJobState(
        jobId = obj.optString("jobId", ""),
        status = obj.optString("status", ""),
        progress = obj.optInt("progress", 0),
        errorCode = obj.optString("errorCode", ""),
        errorMessageDe = obj.optString("errorGerman").ifBlank { obj.optString("errorMessageDe", "") },
        nextStepDe = obj.optString("nextStepGerman").ifBlank { obj.optString("nextStepDe", "") },
        quotaRefunded = obj.optBoolean("quotaRefunded", false),
        spriteFullUrl = obj.optString("spriteFullUrl", ""),
        spriteHeadUrl = obj.optString("spriteHeadUrl", ""),
        spriteFullPath = obj.optString("spriteFullPath", ""),
        spriteHeadPath = obj.optString("spriteHeadPath", ""),
        spriteVersion = obj.optInt("spriteVersion", 0),
        updatedAtBerlin = obj.optString("updatedAtBerlin", formatBerlinNow())
    )

    private fun mapDocToJob(jobId: String, map: Map<String, Any>): BitMeGenJobState = BitMeGenJobState(
        jobId = jobId,
        status = (map["status"] as? String).orEmpty(),
        progress = (map["progress"] as? Number)?.toInt() ?: 0,
        errorCode = (map["errorCode"] as? String).orEmpty(),
        errorMessageDe = (map["errorGerman"] as? String)?.ifBlank { null }
            ?: (map["errorMessageDe"] as? String).orEmpty(),
        nextStepDe = (map["nextStepGerman"] as? String)?.ifBlank { null }
            ?: (map["nextStepDe"] as? String).orEmpty(),
        quotaRefunded = (map["quotaRefunded"] as? Boolean) ?: false,
        spriteFullUrl = (map["spriteFullUrl"] as? String).orEmpty(),
        spriteHeadUrl = (map["spriteHeadUrl"] as? String).orEmpty(),
        spriteFullPath = (map["spriteFullPath"] as? String).orEmpty(),
        spriteHeadPath = (map["spriteHeadPath"] as? String).orEmpty(),
        spriteVersion = (map["spriteVersion"] as? Number)?.toInt() ?: 0,
        updatedAtBerlin = (map["updatedAtBerlin"] as? String).orEmpty().ifBlank { formatBerlinNow() }
    )
}
