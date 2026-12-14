package com.example.fitnesskindv6

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import android.widget.ImageView
import androidx.core.content.ContextCompat
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.util.WeakHashMap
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
    private val mainHandler = Handler(Looper.getMainLooper())
    private val trackedBanners = WeakHashMap<ImageView, BannerLoadRequest>()

    @Volatile
    private var networkCallbackRegistered = false

    @Volatile
    private var lastKnownOnlineState: Boolean? = null

    private data class BannerLoadRequest(
        val rawUrl: String?,
        val fallbackDrawableRes: Int?,
        val fallbackColorHex: String?,
        val centerCrop: Boolean,
        val isStartupBanner: Boolean,
        val onFallbackApplied: (() -> Unit)?
    )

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
        if (isContextDestroyed(imageView.context)) return

        val request = BannerLoadRequest(
            rawUrl = rawUrl,
            fallbackDrawableRes = fallbackDrawableRes,
            fallbackColorHex = fallbackColorHex,
            centerCrop = centerCrop,
            isStartupBanner = isStartupBanner,
            onFallbackApplied = onFallbackApplied
        )

        synchronized(trackedBanners) {
            if (isStartupBanner) {
                trackedBanners.remove(imageView)
            } else {
                trackedBanners[imageView] = request
            }
        }

        if (!isStartupBanner) {
            ensureNetworkCallbackRegistered(imageView.context)
        }

        loadBannerInternal(imageView, request)
    }

    private fun loadBannerInternal(imageView: ImageView, req: BannerLoadRequest) {
        val url = req.rawUrl?.trim().orEmpty()
        imageView.tag = url

        if (isContextDestroyed(imageView.context)) return

        val hasNet = isNetworkConnected(imageView.context)
        lastKnownOnlineState = hasNet

        if (!hasNet || url.isEmpty()) {
            applyFallback(
                imageView = imageView,
                fallbackDrawableRes = req.fallbackDrawableRes,
                fallbackColorHex = req.fallbackColorHex,
                centerCrop = req.centerCrop,
                isStartupBanner = req.isStartupBanner,
                forceNoInternet = !hasNet,
                onFallbackApplied = req.onFallbackApplied
            )
            return
        }

        when {
            url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true) -> {
                loadWithGlide(
                    imageView = imageView,
                    expectedTag = url,
                    model = url,
                    fallbackDrawableRes = req.fallbackDrawableRes,
                    fallbackColorHex = req.fallbackColorHex,
                    centerCrop = req.centerCrop,
                    isStartupBanner = req.isStartupBanner
                )
            }

            url.startsWith("data:", ignoreCase = true) -> {
                val bytes = decodeDataUrl(url)
                if (bytes != null && bytes.isNotEmpty()) {
                    loadWithGlide(
                        imageView = imageView,
                        expectedTag = url,
                        model = bytes,
                        fallbackDrawableRes = req.fallbackDrawableRes,
                        fallbackColorHex = req.fallbackColorHex,
                        centerCrop = req.centerCrop,
                        isStartupBanner = req.isStartupBanner
                    )
                } else {
                    Log.w(TAG, "Failed to decode data URL")
                    applyFallback(
                        imageView = imageView,
                        fallbackDrawableRes = req.fallbackDrawableRes,
                        fallbackColorHex = req.fallbackColorHex,
                        centerCrop = req.centerCrop,
                        isStartupBanner = req.isStartupBanner,
                        onFallbackApplied = req.onFallbackApplied
                    )
                }
            }

            url.startsWith("fkblob://", ignoreCase = true) -> {
                val blobId = url.removePrefix("fkblob://").trim()
                if (blobId.isEmpty()) {
                    applyFallback(
                        imageView = imageView,
                        fallbackDrawableRes = req.fallbackDrawableRes,
                        fallbackColorHex = req.fallbackColorHex,
                        centerCrop = req.centerCrop,
                        isStartupBanner = req.isStartupBanner,
                        onFallbackApplied = req.onFallbackApplied
                    )
                    return
                }
                loadFkBlob(
                    imageView = imageView,
                    originalUrl = url,
                    blobId = blobId,
                    fallbackDrawableRes = req.fallbackDrawableRes,
                    fallbackColorHex = req.fallbackColorHex,
                    centerCrop = req.centerCrop,
                    isStartupBanner = req.isStartupBanner,
                    onFallbackApplied = req.onFallbackApplied
                )
            }

            else -> {
                // Lokaler Pfad, Content-URI oder sonstige Glide-Quelle
                loadWithGlide(
                    imageView = imageView,
                    expectedTag = url,
                    model = url,
                    fallbackDrawableRes = req.fallbackDrawableRes,
                    fallbackColorHex = req.fallbackColorHex,
                    centerCrop = req.centerCrop,
                    isStartupBanner = req.isStartupBanner
                )
            }
        }
    }

    private fun ensureNetworkCallbackRegistered(context: Context) {
        if (networkCallbackRegistered) return
        synchronized(this) {
            if (networkCallbackRegistered) return
            val appContext = context.applicationContext
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            try {
                cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        notifyNetworkStateChanged(isNetworkConnected(appContext))
                    }

                    override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                        val isOnline = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                            networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                        notifyNetworkStateChanged(isOnline)
                    }

                    override fun onLost(network: Network) {
                        notifyNetworkStateChanged(isNetworkConnected(appContext))
                    }

                    override fun onUnavailable() {
                        notifyNetworkStateChanged(false)
                    }
                })
                networkCallbackRegistered = true
            } catch (e: Exception) {
                Log.w(TAG, "Failed to register network callback: ${e.message}")
            }
        }
    }

    private fun notifyNetworkStateChanged(isOnline: Boolean) {
        if (lastKnownOnlineState == isOnline) return
        lastKnownOnlineState = isOnline
        mainHandler.post {
            val snapshot = synchronized(trackedBanners) {
                trackedBanners.entries.map { it.key to it.value }
            }
            for ((imageView, req) in snapshot) {
                if (!req.isStartupBanner && !isContextDestroyed(imageView.context)) {
                    loadBannerInternal(imageView, req)
                }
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
            loadWithGlide(
                imageView = imageView,
                expectedTag = originalUrl,
                model = cacheFile,
                fallbackDrawableRes = fallbackDrawableRes,
                fallbackColorHex = fallbackColorHex,
                centerCrop = centerCrop,
                isStartupBanner = isStartupBanner
            )
            return
        }

        if (!isNetworkConnected(appContext)) {
            applyFallback(
                imageView = imageView,
                fallbackDrawableRes = fallbackDrawableRes,
                fallbackColorHex = fallbackColorHex,
                centerCrop = centerCrop,
                isStartupBanner = isStartupBanner,
                forceNoInternet = true,
                onFallbackApplied = onFallbackApplied
            )
            return
        }

        // Platzhalter setzen während Chunks geladen werden
        applyFallback(
            imageView = imageView,
            fallbackDrawableRes = fallbackDrawableRes,
            fallbackColorHex = fallbackColorHex,
            centerCrop = centerCrop,
            isStartupBanner = isStartupBanner,
            onFallbackApplied = null
        )

        loaderScope.launch {
            try {
                val file = fetchAndCacheBlob(blobId, cacheFile)
                withContext(Dispatchers.Main) {
                    if (imageView.tag != originalUrl || isContextDestroyed(imageView.context)) return@withContext
                    if (file != null && file.exists() && file.length() > 0L) {
                        loadWithGlide(
                            imageView = imageView,
                            expectedTag = originalUrl,
                            model = file,
                            fallbackDrawableRes = fallbackDrawableRes,
                            fallbackColorHex = fallbackColorHex,
                            centerCrop = centerCrop,
                            isStartupBanner = isStartupBanner
                        )
                    } else {
                        val offline = !isNetworkConnected(imageView.context)
                        applyFallback(
                            imageView = imageView,
                            fallbackDrawableRes = fallbackDrawableRes,
                            fallbackColorHex = fallbackColorHex,
                            centerCrop = centerCrop,
                            isStartupBanner = isStartupBanner,
                            forceNoInternet = offline,
                            onFallbackApplied = onFallbackApplied
                        )
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error loading fkblob://$blobId: ${e.message}", e)
                withContext(Dispatchers.Main) {
                    if (imageView.tag == originalUrl && !isContextDestroyed(imageView.context)) {
                        applyFallback(
                            imageView = imageView,
                            fallbackDrawableRes = fallbackDrawableRes,
                            fallbackColorHex = fallbackColorHex,
                            centerCrop = centerCrop,
                            isStartupBanner = isStartupBanner,
                            forceNoInternet = true,
                            onFallbackApplied = onFallbackApplied
                        )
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

    fun isNetworkConnected(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val activeNetwork = cm.activeNetwork ?: return false
            val capabilities = cm.getNetworkCapabilities(activeNetwork) ?: return false
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (e: Exception) {
            Log.w(TAG, "Network connectivity check failed: ${e.message}")
            false
        }
    }

    private fun showNoInternetIcon(imageView: ImageView) {
        if (!isContextDestroyed(imageView.context)) {
            try {
                Glide.with(imageView).clear(imageView)
            } catch (_: Exception) {}
        }
        val icon = ContextCompat.getDrawable(imageView.context, R.drawable.ic_no_internet)?.mutate()
        if (icon != null) {
            imageView.scaleType = ImageView.ScaleType.FIT_XY
            imageView.setImageDrawable(CenteredIconDrawable(icon, imageView.resources.displayMetrics.density))
        } else {
            imageView.scaleType = ImageView.ScaleType.CENTER_INSIDE
            imageView.setImageResource(R.drawable.ic_no_internet)
        }
    }

    private fun loadWithGlide(
        imageView: ImageView,
        expectedTag: String,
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
                showNoInternetIcon(imageView)
                return
            }

            imageView.scaleType = if (centerCrop) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER

            var request = Glide.with(imageView)
                .load(model)
                .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)

            request = if (centerCrop) {
                request.centerCrop()
            } else {
                request.fitCenter()
            }

            if (!isStartupBanner) {
                request = request.listener(object : RequestListener<Drawable> {
                    override fun onLoadFailed(
                        e: GlideException?,
                        failedModel: Any?,
                        target: Target<Drawable>,
                        isFirstResource: Boolean
                    ): Boolean {
                        imageView.post {
                            if (imageView.tag == expectedTag && !isContextDestroyed(imageView.context)) {
                                showNoInternetIcon(imageView)
                            }
                        }
                        return true
                    }

                    override fun onResourceReady(
                        resource: Drawable,
                        loadedModel: Any,
                        target: Target<Drawable>?,
                        dataSource: DataSource,
                        isFirstResource: Boolean
                    ): Boolean = false
                })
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
            if (!isStartupBanner) {
                showNoInternetIcon(imageView)
            }
        }
    }

    private fun applyFallback(
        imageView: ImageView,
        fallbackDrawableRes: Int?,
        fallbackColorHex: String?,
        centerCrop: Boolean = true,
        isStartupBanner: Boolean = false,
        forceNoInternet: Boolean = false,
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
            val hasNet = !forceNoInternet && isNetworkConnected(imageView.context)
            if (!hasNet) {
                // Keine Internetverbindung oder Cloud-Ladefehler -> ic_no_internet zentriert anzeigen
                showNoInternetIcon(imageView)
            } else if (fallbackDrawableRes != null) {
                imageView.scaleType = if (centerCrop) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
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

    /**
     * Zeichnet ein Vector-Icon (z.B. ic_no_internet.xml) sauber und proportional zentriert
     * in Bannern jeder Höhe (44dp Hotbar bis 250dp Hero/News-Banner), ohne Verzerrung oder Abschneiden.
     */
    private class CenteredIconDrawable(
        private val inner: Drawable,
        private val density: Float
    ) : Drawable() {

        override fun draw(canvas: Canvas) {
            val b = bounds
            val availableW = b.width()
            val availableH = b.height()
            if (availableW <= 0 || availableH <= 0) return

            val minDim = minOf(availableW, availableH)
            val maxIconPx = (52f * density).toInt()
            val minIconPx = (24f * density).toInt()
            val targetSize = (minDim * 0.55f).toInt()
                .coerceAtMost(maxIconPx)
                .coerceAtLeast(minOf(minDim, minIconPx))

            val left = b.left + (availableW - targetSize) / 2
            val top = b.top + (availableH - targetSize) / 2
            inner.setBounds(left, top, left + targetSize, top + targetSize)
            inner.draw(canvas)
        }

        override fun setAlpha(alpha: Int) {
            inner.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            inner.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
