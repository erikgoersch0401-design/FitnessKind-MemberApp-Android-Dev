package com.example.fitnesskindv6

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.util.Base64
import android.util.Log
import android.widget.ImageView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Universeller Cloud-Medien-Loader für Banner und animierte GIFs aus WebTool FK.
 * Unterstützt:
 * 1. https:// / http:// (z.B. Firebase Storage)
 * 2. data:image/...;base64,... (Base64 Data-URLs inkl. animierter GIFs)
 * 3. fkblob://<blobId> (Firestore Chunk-Speicher media_blobs/{blobId}/chunks/{0..N} mit Disk-Cache)
 */
object CloudMediaLoader {

    private const val TAG = "CloudMediaLoader"
    private val loaderScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlightFetches = ConcurrentHashMap<String, CompletableDeferred<File?>>()

    /**
     * Lädt fkblob:// Medien im Hintergrund vorab in den Disk-Cache (z.B. für den App-Neustart-Effekt).
     */
    fun prefetch(context: Context, rawUrl: String?) {
        val url = rawUrl?.trim().orEmpty()
        if (!url.startsWith("fkblob://", ignoreCase = true)) return
        val blobId = url.removePrefix("fkblob://").trim()
        if (blobId.isEmpty()) return

        val appContext = context.applicationContext
        val cacheDir = File(appContext.cacheDir, "fkblobs").apply { if (!exists()) mkdirs() }
        val safeName = blobId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val cacheFile = File(cacheDir, "$safeName.bin")
        if (cacheFile.exists() && cacheFile.length() > 0L) return

        loaderScope.launch {
            runCatching { fetchAndCacheBlob(blobId, cacheFile) }
        }
    }

    fun loadBanner(
        imageView: ImageView,
        rawUrl: String?,
        fallbackDrawableRes: Int? = null,
        fallbackColorHex: String? = null,
        centerCrop: Boolean = true,
        isStartupBanner: Boolean = false,
        onFallbackApplied: (() -> Unit)? = null
    ) {
        val url = rawUrl?.trim().orEmpty()
        imageView.tag = url

        if (url.isEmpty()) {
            applyFallback(imageView, fallbackDrawableRes, fallbackColorHex, isStartupBanner, onFallbackApplied)
            return
        }

        if (isContextDestroyed(imageView.context)) return

        when {
            url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true) -> {
                if (!isNetworkConnected(imageView.context)) {
                    applyFallback(imageView, fallbackDrawableRes, fallbackColorHex, isStartupBanner, onFallbackApplied)
                } else {
                    loadWithGlide(imageView, url, fallbackDrawableRes, fallbackColorHex, centerCrop, isStartupBanner)
                }
            }

            url.startsWith("data:", ignoreCase = true) -> {
                val bytes = decodeDataUrl(url)
                if (bytes != null && bytes.isNotEmpty()) {
                    loadWithGlide(imageView, bytes, fallbackDrawableRes, fallbackColorHex, centerCrop, isStartupBanner)
                } else {
                    Log.w(TAG, "Failed to decode data URL")
                    applyFallback(imageView, fallbackDrawableRes, fallbackColorHex, isStartupBanner, onFallbackApplied)
                }
            }

            url.startsWith("fkblob://", ignoreCase = true) -> {
                val blobId = url.removePrefix("fkblob://").trim()
                if (blobId.isEmpty()) {
                    applyFallback(imageView, fallbackDrawableRes, fallbackColorHex, isStartupBanner, onFallbackApplied)
                    return
                }
                loadFkBlob(imageView, url, blobId, fallbackDrawableRes, fallbackColorHex, centerCrop, isStartupBanner, onFallbackApplied)
            }

            else -> {
                // Lokaler Pfad, Content-URI oder sonstige Glide-Quelle
                loadWithGlide(imageView, url, fallbackDrawableRes, fallbackColorHex, centerCrop, isStartupBanner)
            }
        }
    }

    private fun loadFkBlob(
        imageView: ImageView,
        originalUrl: String,
        blobId: String,
        fallbackDrawableRes: Int?,
        fallbackColorHex: String?,
        centerCrop: Boolean,
        isStartupBanner: Boolean,
        onFallbackApplied: (() -> Unit)?
    ) {
        val appContext = imageView.context.applicationContext
        val cacheDir = File(appContext.cacheDir, "fkblobs").apply { if (!exists()) mkdirs() }
        val safeName = blobId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val cacheFile = File(cacheDir, "$safeName.bin")

        if (cacheFile.exists() && cacheFile.length() > 0L) {
            loadWithGlide(imageView, cacheFile, fallbackDrawableRes, fallbackColorHex, centerCrop, isStartupBanner)
            return
        }

        if (!isNetworkConnected(appContext)) {
            applyFallback(imageView, fallbackDrawableRes, fallbackColorHex, isStartupBanner, onFallbackApplied)
            return
        }

        // Platzhalter setzen während Chunks geladen werden
        applyFallback(imageView, fallbackDrawableRes, fallbackColorHex, isStartupBanner, null)

        loaderScope.launch {
            try {
                val file = fetchAndCacheBlob(blobId, cacheFile)
                withContext(Dispatchers.Main) {
                    if (imageView.tag != originalUrl || isContextDestroyed(imageView.context)) return@withContext
                    if (file != null && file.exists() && file.length() > 0L) {
                        loadWithGlide(imageView, file, fallbackDrawableRes, fallbackColorHex, centerCrop, isStartupBanner)
                    } else {
                        applyFallback(imageView, fallbackDrawableRes, fallbackColorHex, isStartupBanner, onFallbackApplied)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error loading fkblob://$blobId: ${e.message}", e)
                withContext(Dispatchers.Main) {
                    if (imageView.tag == originalUrl && !isContextDestroyed(imageView.context)) {
                        applyFallback(imageView, fallbackDrawableRes, fallbackColorHex, isStartupBanner, onFallbackApplied)
                    }
                }
            }
        }
    }

    private suspend fun fetchAndCacheBlob(blobId: String, cacheFile: File): File? {
        if (cacheFile.exists() && cacheFile.length() > 0L) return cacheFile

        val existing = inFlightFetches[blobId]
        if (existing != null) {
            return existing.await()
        }

        val deferred = CompletableDeferred<File?>()
        val raced = inFlightFetches.putIfAbsent(blobId, deferred)
        if (raced != null) {
            return raced.await()
        }

        return try {
            val db = FirebaseFirestore.getInstance()
            val snapshot = db.collection("media_blobs")
                .document(blobId)
                .collection("chunks")
                .get()
                .await()

            if (snapshot.isEmpty) {
                Log.w(TAG, "No chunks found for media_blobs/$blobId")
                deferred.complete(null)
                return null
            }

            val sortedChunks = snapshot.documents.sortedBy { doc ->
                doc.getLong("index") ?: doc.id.toLongOrNull() ?: 0L
            }

            val combined = StringBuilder()
            for (doc in sortedChunks) {
                val chunkData = doc.getString("data")
                if (!chunkData.isNullOrEmpty()) {
                    combined.append(chunkData)
                }
            }

            val fullString = combined.toString()
            val bytes = decodeDataUrl(fullString)
            if (bytes == null || bytes.isEmpty()) {
                deferred.complete(null)
                return null
            }

            val tempFile = File(cacheFile.parentFile, "${cacheFile.name}.tmp_${System.nanoTime()}")
            tempFile.writeBytes(bytes)
            if (!tempFile.renameTo(cacheFile)) {
                cacheFile.writeBytes(bytes)
                tempFile.delete()
            }
            deferred.complete(cacheFile)
            cacheFile
        } catch (e: Exception) {
            deferred.complete(null)
            throw e
        } finally {
            inFlightFetches.remove(blobId, deferred)
        }
    }

    private fun decodeDataUrl(dataUrl: String): ByteArray? {
        return try {
            val commaIndex = dataUrl.indexOf(',')
            val base64Part = if (commaIndex >= 0) dataUrl.substring(commaIndex + 1) else dataUrl
            val cleanBase64 = base64Part.replace("\\s".toRegex(), "")
            Base64.decode(cleanBase64, Base64.DEFAULT)
        } catch (e: Exception) {
            Log.e(TAG, "Base64 decode failed: ${e.message}")
            null
        }
    }

    private fun isNetworkConnected(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            if (cm == null) return true
            val activeNetwork = cm.activeNetwork ?: return false
            val capabilities = cm.getNetworkCapabilities(activeNetwork) ?: return false
            capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            try {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
                @Suppress("DEPRECATION")
                val ni = cm?.activeNetworkInfo
                ni != null && ni.isConnected
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun loadWithGlide(
        imageView: ImageView,
        model: Any,
        fallbackDrawableRes: Int?,
        fallbackColorHex: String?,
        centerCrop: Boolean,
        isStartupBanner: Boolean
    ) {
        if (isContextDestroyed(imageView.context)) return
        try {
            val hasNet = isNetworkConnected(imageView.context)
            if (!isStartupBanner && !hasNet) {
                imageView.scaleType = ImageView.ScaleType.CENTER_INSIDE
                imageView.setImageResource(R.drawable.ic_no_internet)
                return
            }

            imageView.scaleType = if (centerCrop) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER

            var request = Glide.with(imageView)
                .load(model)
                .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)

            if (centerCrop) {
                request = request.centerCrop()
            } else {
                request = request.fitCenter()
            }

            if (!isStartupBanner) {
                request = request.error(R.drawable.ic_no_internet)
            } else if (fallbackDrawableRes != null) {
                request = request.placeholder(fallbackDrawableRes).error(fallbackDrawableRes)
            } else if (!fallbackColorHex.isNullOrBlank()) {
                val color = parseColorSafe(fallbackColorHex)
                if (color != null) {
                    val colorDrawable = ColorDrawable(color)
                    request = request.placeholder(colorDrawable).error(colorDrawable)
                }
            }

            request.into(imageView)
        } catch (e: Exception) {
            Log.e(TAG, "Glide load failed: ${e.message}")
        }
    }

    private fun applyFallback(
        imageView: ImageView,
        fallbackDrawableRes: Int?,
        fallbackColorHex: String?,
        isStartupBanner: Boolean = false,
        onFallbackApplied: (() -> Unit)? = null
    ) {
        if (!isContextDestroyed(imageView.context)) {
            try {
                Glide.with(imageView).clear(imageView)
            } catch (_: Exception) {}
        }

        if (isStartupBanner) {
            // Neustart-Banner bleibt bei fehlender Internetverbindung oder Fehler leer
            imageView.setImageDrawable(null)
        } else {
            val hasNet = isNetworkConnected(imageView.context)
            if (!hasNet) {
                // NUR anzeigen, wenn tatsächlich keine Internetverbindung besteht
                imageView.scaleType = ImageView.ScaleType.CENTER_INSIDE
                imageView.setImageResource(R.drawable.ic_no_internet)
            } else if (fallbackDrawableRes != null) {
                imageView.setImageResource(fallbackDrawableRes)
            } else if (!fallbackColorHex.isNullOrBlank()) {
                val color = parseColorSafe(fallbackColorHex) ?: Color.parseColor("#1A1A1A")
                imageView.setImageDrawable(ColorDrawable(color))
            } else {
                imageView.setImageDrawable(null)
            }
        }
        onFallbackApplied?.invoke()
    }

    private fun parseColorSafe(hex: String): Int? {
        return try {
            val normalized = if (hex.startsWith("#")) hex else "#$hex"
            Color.parseColor(normalized)
        } catch (_: Exception) {
            null
        }
    }

    private fun isContextDestroyed(context: Context?): Boolean {
        var ctx = context
        while (ctx is ContextWrapper) {
            if (ctx is Activity) {
                return ctx.isFinishing || ctx.isDestroyed
            }
            ctx = ctx.baseContext
        }
        return false
    }
}
