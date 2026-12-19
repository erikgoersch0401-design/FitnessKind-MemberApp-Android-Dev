package com.example.fitnesskindv6

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.google.firebase.Firebase
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Dynamischer Cloud-Katalog fuer BitMe-Sprites (Meshy-Ergebnisse aus Firebase Storage + Firestore).
 *
 * Architektur-Garantien:
 * - ZERO Hardcode: Keine fest einprogrammierten Modell-Listen, Dateinamen oder URLs.
 * - ZERO GLB/STL in der App: Laedt ausschliesslich fertige 2D-PNG-Sprites (512x512) aus der Cloud.
 * - Cache-sichere Versionierung: Jeder neue Upload erhaelt eine neue Storage-Token-URL + updatedAt-Stand (MEZ).
 * - Nur lesend fuer Member-App (Modelle austauschen duerfen ausschliesslich Admins im Studio Manager).
 */
data class BitMeCloudModel(
    val id: String,
    val index: Int,
    val name: String,
    val title: String,
    val category: String,
    val meshyDate: String,
    val spriteFullUrl: String,
    val spriteHeadUrl: String,
    val glbFileName: String,
    val glbStoragePath: String,
    val glbSizeBytes: Long,
    val catalogVersion: String,
    val syncedAtMs: Long,
    val syncedAtBerlin: String,
    val storageBackend: String,
    val hasStlReference: Boolean,
    val profileData: BitMeProfileData
)

data class BitMeCloudCatalogResult(
    val models: List<BitMeCloudModel>,
    val sourceLabel: String,
    val catalogVersion: String,
    val syncedAtMs: Long,
    val syncedAtBerlin: String,
    val fetchedAtBerlin: String,
    val errorGerman: String = "",
    val nextStepGerman: String = ""
)

object BitMeCloudCatalog {

    private const val MAX_SPRITE_BYTES = 10 * 1024 * 1024
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000

    private val memoryCache = object : LruCache<String, Bitmap>(24 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }

    fun getCachedSprite(url: String?): Bitmap? {
        val clean = url?.trim().orEmpty()
        if (clean.isEmpty()) return null
        return memoryCache.get(clean)
    }

    fun formatBerlinTime(ms: Long): String {
        if (ms <= 0L) return ""
        return try {
            val fmt = SimpleDateFormat("dd.MM.yyyy, HH:mm 'Uhr (MEZ)'", Locale.GERMANY)
            fmt.timeZone = TimeZone.getTimeZone("Europe/Berlin")
            fmt.format(Date(ms))
        } catch (_: Exception) {
            ""
        }
    }

    fun cacheFileForUrl(context: Context, url: String): File {
        val dir = File(context.cacheDir, "bitme_cloud_sprites").apply { mkdirs() }
        val hash = sha256Short(url)
        return File(dir, "$hash.png")
    }

    private fun sha256Short(input: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }.take(32)
    }

    suspend fun loadCatalog(context: Context, forceServer: Boolean = false): BitMeCloudCatalogResult =
        withContext(Dispatchers.IO) {
            val fetchedAtBerlin = formatBerlinTime(System.currentTimeMillis())
            try {
                val colRef = Firebase.firestore.collection("bitme_templates").limit(60)
                val snap = try {
                    if (forceServer) {
                        colRef.get(Source.SERVER).awaitCompat()
                    } else {
                        colRef.get(Source.DEFAULT).awaitCompat()
                    }
                } catch (serverErr: Exception) {
                    if (forceServer) throw serverErr
                    colRef.get(Source.CACHE).awaitCompat()
                }

                val parsed = mutableListOf<BitMeCloudModel>()
                var latestUpdated = 0L
                var latestVersion = ""
                var latestBerlin = ""
                var backend = "Firebase Storage & Cloud Firestore (bitme_templates)"

                for (doc in snap.documents) {
                    @Suppress("UNCHECKED_CAST")
                    val cfgMap = doc.get("config") as? Map<String, Any> ?: continue
                    @Suppress("UNCHECKED_CAST")
                    val cm = cfgMap["cloudModel"] as? Map<String, Any>
                    val spriteFull = (cm?.get("spriteFullUrl") as? String)?.trim()
                        ?.takeIf { it.startsWith("https://") }
                        ?: doc.getString("imageUrl")?.trim()?.takeIf { it.startsWith("https://") }
                        ?: continue
                    val spriteHead = (cm?.get("spriteHeadUrl") as? String)?.trim()
                        ?.takeIf { it.startsWith("https://") }
                        ?: spriteFull
                    val idx = (cm?.get("index") as? Number)?.toInt() ?: 999
                    val title = (cm?.get("title") as? String)?.trim()?.takeIf { it.isNotEmpty() }
                        ?: doc.getString("name")?.trim()?.takeIf { it.isNotEmpty() }
                        ?: "Cloud-Vorlage"
                    val name = doc.getString("name")?.trim()?.takeIf { it.isNotEmpty() } ?: title
                    val updatedMs = (cm?.get("syncedAtMs") as? Number)?.toLong()
                        ?: doc.getLong("updatedAt")
                        ?: 0L
                    val ver = (cm?.get("catalogVersion") as? String)?.trim().orEmpty()
                    val berlin = (cm?.get("syncedAtBerlin") as? String)?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?: formatBerlinTime(updatedMs)
                    val sb = (cm?.get("storageBackend") as? String)?.trim().orEmpty()
                    if (updatedMs > latestUpdated) {
                        latestUpdated = updatedMs
                        if (ver.isNotEmpty()) latestVersion = ver
                        if (berlin.isNotEmpty()) latestBerlin = berlin
                        if (sb.isNotEmpty()) backend = sb
                    }
                    val profile = BitMeProfileData.fromMap(cfgMap).copy(
                        cloudModelId = (cm?.get("modelId") as? String)?.trim()?.ifEmpty { doc.id } ?: doc.id,
                        cloudModelTitle = title,
                        cloudSpriteFullUrl = spriteFull,
                        cloudSpriteHeadUrl = spriteHead,
                        cloudCatalogVersion = ver,
                        cloudSyncedAtBerlin = berlin
                    )
                    parsed.add(
                        BitMeCloudModel(
                            id = doc.id,
                            index = idx,
                            name = name,
                            title = title,
                            category = (cm?.get("category") as? String)?.trim().orEmpty(),
                            meshyDate = (cm?.get("meshyDate") as? String)?.trim().orEmpty(),
                            spriteFullUrl = spriteFull,
                            spriteHeadUrl = spriteHead,
                            glbFileName = (cm?.get("glbFileName") as? String)?.trim().orEmpty(),
                            glbStoragePath = (cm?.get("glbStoragePath") as? String)?.trim().orEmpty(),
                            glbSizeBytes = (cm?.get("glbSizeBytes") as? Number)?.toLong() ?: 0L,
                            catalogVersion = ver,
                            syncedAtMs = updatedMs,
                            syncedAtBerlin = berlin,
                            storageBackend = sb.ifEmpty { backend },
                            hasStlReference = (cm?.get("hasStlReference") as? Boolean) ?: false,
                            profileData = profile
                        )
                    )
                }

                parsed.sortWith(compareBy<BitMeCloudModel> { it.index }.thenByDescending { it.syncedAtMs })
                val fromCache = snap.metadata.isFromCache
                val srcLabel = if (fromCache) {
                    "Cloud Firestore Cache (bitme_templates · Firebase Storage)"
                } else {
                    "Cloud Live (Firestore bitme_templates + Firebase Storage)"
                }

                if (parsed.isEmpty()) {
                    BitMeCloudCatalogResult(
                        models = emptyList(),
                        sourceLabel = srcLabel,
                        catalogVersion = latestVersion,
                        syncedAtMs = latestUpdated,
                        syncedAtBerlin = latestBerlin,
                        fetchedAtBerlin = fetchedAtBerlin,
                        errorGerman = "In der Cloud (bitme_templates) sind aktuell noch keine BitMe-Sprites hinterlegt.",
                        nextStepGerman = "Bitte im Studio Manager (Admin) unter Inhalt-Editor -> BitMe Editor die Cloud-Modelle synchronisieren und danach hier erneut laden."
                    )
                } else {
                    BitMeCloudCatalogResult(
                        models = parsed,
                        sourceLabel = srcLabel,
                        catalogVersion = latestVersion.ifEmpty { "Cloud-Live" },
                        syncedAtMs = latestUpdated,
                        syncedAtBerlin = latestBerlin.ifEmpty { fetchedAtBerlin },
                        fetchedAtBerlin = fetchedAtBerlin
                    )
                }
            } catch (e: Exception) {
                val cause = describeGermanCloudError(e)
                BitMeCloudCatalogResult(
                    models = emptyList(),
                    sourceLabel = "Cloud-Abruf fehlgeschlagen",
                    catalogVersion = "",
                    syncedAtMs = 0L,
                    syncedAtBerlin = "",
                    fetchedAtBerlin = fetchedAtBerlin,
                    errorGerman = "BitMe Cloud-Sprites konnten nicht geladen werden ($cause).",
                    nextStepGerman = "Internetverbindung prüfen und auf „Cloud neu laden“ tippen. Dein eigener 2D-BitMe bleibt ohne Einschränkung nutzbar."
                )
            }
        }

    suspend fun loadSpriteBitmap(context: Context, url: String?, forceRefresh: Boolean = false): Bitmap? =
        withContext(Dispatchers.IO) {
            val clean = url?.trim().orEmpty()
            if (!clean.startsWith("https://")) return@withContext null

            if (!forceRefresh) {
                memoryCache.get(clean)?.let { return@withContext it }
                val diskFile = cacheFileForUrl(context, clean)
                if (diskFile.exists() && diskFile.length() > 128L) {
                    val decoded = BitmapFactory.decodeFile(diskFile.absolutePath)
                    if (decoded != null) {
                        memoryCache.put(clean, decoded)
                        return@withContext decoded
                    }
                }
            }

            var conn: HttpURLConnection? = null
            try {
                conn = (URL(clean).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    useCaches = false
                    setRequestProperty("Cache-Control", "no-cache, no-store, must-revalidate")
                    setRequestProperty("Pragma", "no-cache")
                    instanceFollowRedirects = true
                }
                val code = conn.responseCode
                if (code !in 200..299) return@withContext null
                val raw = conn.inputStream.use { it.readBytes() }
                if (raw.isEmpty() || raw.size > MAX_SPRITE_BYTES) return@withContext null
                val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return@withContext null
                memoryCache.put(clean, bmp)
                try {
                    val diskFile = cacheFileForUrl(context, clean)
                    FileOutputStream(diskFile).use { it.write(raw) }
                } catch (_: Exception) {
                }
                bmp
            } catch (_: Exception) {
                null
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
            }
        }

    suspend fun loadActiveSpriteForProfile(
        context: Context,
        cfg: BitMeProfileData,
        cameraView: String
    ): Bitmap? {
        val url = selectSpriteUrlForView(cfg, cameraView)
        if (url.isEmpty()) return null
        return loadSpriteBitmap(context, url, forceRefresh = false)
    }

    fun selectSpriteUrlForView(cfg: BitMeProfileData, cameraView: String): String {
        val full = cfg.cloudSpriteFullUrl.trim()
        val head = cfg.cloudSpriteHeadUrl.trim()
        if (full.isEmpty() && head.isEmpty()) return ""
        return when (cameraView) {
            "face", "head", "selfie" -> head.ifEmpty { full }
            else -> full.ifEmpty { head }
        }
    }

    private fun describeGermanCloudError(e: Exception): String {
        if (e is FirebaseFirestoreException) {
            return when (e.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED -> "Zugriff durch Cloud-Regeln verweigert"
                FirebaseFirestoreException.Code.UNAVAILABLE -> "Cloud-Server momentan nicht erreichbar oder Gerät offline"
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> "Zeitüberschreitung beim Cloud-Abruf"
                FirebaseFirestoreException.Code.UNAUTHENTICATED -> "Anmeldung abgelaufen"
                else -> "Cloud-Fehler (${e.code.name})"
            }
        }
        val msg = e.localizedMessage?.trim().orEmpty()
        return if (msg.isNotEmpty()) msg.take(120) else "Verbindungsfehler"
    }
}

private suspend fun <T> com.google.android.gms.tasks.Task<T>.awaitCompat(): T =
    kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result) {}
        }
        addOnFailureListener { err ->
            if (cont.isActive) cont.resumeWith(Result.failure(err))
        }
    }
