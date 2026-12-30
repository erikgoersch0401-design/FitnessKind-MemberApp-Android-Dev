package com.example.fitnesskindv6

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.LruCache
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import java.util.Collections
import java.util.TimeZone
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan
import kotlin.random.Random

/**
 * Hardware-beschleunigte native FitnessKind Community Map & 3D-Globus View (100 % Kotlin, 0 fremde .so-Libs -> 16-KB-sicher).
 * Rendert echte Kartenkacheln (CartoDB Dark Matter + OpenStreetMap Fallback + Offline-Raster, nie ein beiges Loch!),
 * anonymisierte Heatmap (>= 3 Personen), Studio-Marker ueber der Heatmap, einheitlich grosse BitMe-Figuren mit
 * intelligentem Clustering, sanfte Open-Meteo Wetter-Animationen sowie einen drehbaren 3D-Erde-Globus mit Tag/Nacht-Seite.
 */
class CommunityMapCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    companion object {
        const val GLOBE_THRESHOLD = 3.25
        const val MIN_HEATMAP_GROUP = 3
        const val DEFAULT_LAT = 50.9375
        const val DEFAULT_LNG = 6.9603
        const val DEFAULT_ZOOM = 10.5
    }

    data class MapStudioPin(
        val key: String,
        val displayName: String,
        val shortName: String,
        val address: String,
        val lat: Double,
        val lng: Double,
        val occupancy: String,
        val openingHours: String,
        val phone: String,
        val googleMapsUrl: String,
        val reviewUrl: String,
        val bannerImageUrl: String,
        val isFavorite: Boolean,
        val isSelected: Boolean,
        val updatedAt: Long,
        val distKm: Double? = null
    )

    data class MapBitMePin(
        val uid: String,
        val isSelf: Boolean,
        val isFriend: Boolean,
        val displayName: String,
        val fullName: String,
        val studio: String,
        val lat: Double,
        val lng: Double,
        val updatedAt: Long,
        val precision: String,
        val ghostMode: Boolean,
        val shareMode: String,
        val bitMeProfile: BitMeProfileData,
        val friendSince: Long? = null,
        val distKm: Double? = null,
        val userProfile: UserProfile? = null
    )

    data class MapCluster(
        val id: String,
        val lat: Double,
        val lng: Double,
        val px: Float,
        val py: Float,
        val members: List<MapBitMePin>
    )

    data class HeatmapCell(
        val cellId: String,
        val cellLat: Double,
        val cellLng: Double,
        val activeCount: Int,
        val studioHint: String,
        val updatedAt: Long
    )

    private data class HitTarget(
        val kind: String, // "bitme", "cluster", "studio"
        val bounds: RectF,
        val bitMe: MapBitMePin? = null,
        val cluster: MapCluster? = null,
        val studio: MapStudioPin? = null
    )

    private data class WeatherParticle(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var size: Float,
        var alpha: Int
    )

    // Eigene, kompakte Welt-Kontinent-Polygone fuer den 3D-Globus
    private val worldContinents: List<List<Pair<Double, Double>>> = listOf(
        // Europa
        listOf(36.0 to -9.0, 43.0 to -9.0, 44.0 to -2.0, 48.0 to -4.0, 51.0 to 2.0, 54.0 to 8.0, 58.0 to 5.0, 63.0 to 5.0, 70.0 to 20.0, 70.0 to 31.0, 66.0 to 40.0, 60.0 to 30.0, 55.0 to 21.0, 54.0 to 14.0, 50.0 to 15.0, 46.0 to 14.0, 44.0 to 12.0, 40.0 to 18.0, 38.0 to 24.0, 41.0 to 29.0, 45.0 to 30.0, 47.0 to 39.0, 55.0 to 48.0, 60.0 to 55.0, 67.0 to 58.0, 58.0 to 60.0, 50.0 to 52.0, 45.0 to 40.0, 42.0 to 27.0, 37.0 to 22.0, 39.0 to 15.0, 43.0 to 8.0, 41.0 to 2.0, 36.0 to -5.0),
        // Britische Inseln
        listOf(50.0 to -5.0, 53.0 to -4.0, 58.0 to -5.0, 58.0 to -2.0, 53.0 to 1.0, 51.0 to 1.0),
        // Afrika
        listOf(36.0 to -6.0, 37.0 to 10.0, 32.0 to 15.0, 31.0 to 32.0, 22.0 to 37.0, 12.0 to 44.0, 11.0 to 51.0, 2.0 to 45.0, -10.0 to 40.0, -26.0 to 33.0, -34.0 to 25.0, -34.0 to 18.0, -22.0 to 14.0, -12.0 to 13.0, -4.0 to 11.0, 4.0 to 9.0, 6.0 to 2.0, 5.0 to -8.0, 14.0 to -17.0, 21.0 to -17.0, 28.0 to -13.0, 34.0 to -7.0),
        // Madagaskar
        listOf(-12.0 to 49.0, -16.0 to 50.0, -25.0 to 47.0, -25.0 to 44.0, -16.0 to 44.0),
        // Asien
        listOf(41.0 to 29.0, 42.0 to 41.0, 47.0 to 48.0, 55.0 to 60.0, 68.0 to 68.0, 72.0 to 105.0, 70.0 to 140.0, 66.0 to 175.0, 60.0 to 164.0, 52.0 to 141.0, 43.0 to 132.0, 38.0 to 127.0, 35.0 to 129.0, 31.0 to 122.0, 22.0 to 114.0, 18.0 to 109.0, 10.0 to 106.0, 1.0 to 104.0, 8.0 to 98.0, 16.0 to 96.0, 22.0 to 90.0, 16.0 to 80.0, 8.0 to 77.0, 22.0 to 69.0, 25.0 to 62.0, 27.0 to 56.0, 30.0 to 48.0, 21.0 to 59.0, 13.0 to 45.0, 29.0 to 35.0, 36.0 to 36.0),
        // Japan
        listOf(31.0 to 130.0, 35.0 to 136.0, 40.0 to 140.0, 44.0 to 145.0, 42.0 to 141.0, 36.0 to 140.0, 33.0 to 134.0),
        // Australien
        listOf(-12.0 to 131.0, -12.0 to 142.0, -19.0 to 147.0, -28.0 to 153.0, -38.0 to 148.0, -38.0 to 140.0, -34.0 to 135.0, -32.0 to 126.0, -34.0 to 115.0, -22.0 to 114.0, -16.0 to 123.0),
        // Nordamerika
        listOf(70.0 to -162.0, 71.0 to -135.0, 68.0 to -95.0, 60.0 to -64.0, 47.0 to -53.0, 42.0 to -70.0, 35.0 to -76.0, 25.0 to -80.0, 30.0 to -85.0, 29.0 to -95.0, 21.0 to -97.0, 15.0 to -88.0, 9.0 to -80.0, 8.0 to -77.0, 15.0 to -93.0, 23.0 to -106.0, 32.0 to -117.0, 40.0 to -124.0, 49.0 to -125.0, 58.0 to -137.0, 61.0 to -150.0, 60.0 to -165.0),
        // Groenland
        listOf(60.0 to -44.0, 68.0 to -53.0, 76.0 to -68.0, 82.0 to -35.0, 76.0 to -19.0, 68.0 to -26.0),
        // Suedamerika
        listOf(11.0 to -75.0, 10.0 to -62.0, 5.0 to -52.0, 0.0 to -50.0, -6.0 to -35.0, -16.0 to -39.0, -23.0 to -43.0, -34.0 to -53.0, -42.0 to -65.0, -54.0 to -68.0, -54.0 to -73.0, -42.0 to -74.0, -18.0 to -71.0, -5.0 to -81.0, 4.0 to -77.0)
    )

    // Kamera-Zustand
    var centerLat: Double = DEFAULT_LAT
        private set
    var centerLng: Double = DEFAULT_LNG
        private set
    var zoom: Double = DEFAULT_ZOOM
        private set
    private var preGlobeZoom: Double = 10.5

    // Layer-Schalter
    var showStudios: Boolean = true
        set(value) { field = value; invalidate() }
    var showFriends: Boolean = true
        set(value) { field = value; invalidate() }
    var showHeatmap: Boolean = false
        set(value) { field = value; invalidate() }
    var showWeather: Boolean = true
        set(value) {
            field = value
            if (!value) stopWeatherLoop() else startWeatherLoopIfNeeded()
            invalidate()
        }
    var weatherAnimKind: String = "none" // "rain" | "snow" | "clouds" | "sun" | "storm" | "none"
        set(value) {
            if (field != value) {
                field = value
                weatherParticles.clear()
            }
            if (value == "none" || !showWeather) stopWeatherLoop() else startWeatherLoopIfNeeded()
            invalidate()
        }
    var focusedStudioKey: String = ""
        set(value) { field = value; invalidate() }
    var presenceTimeLabel: String = "--:--"

    // Daten
    private var studios: List<MapStudioPin> = emptyList()
    private var bitMes: List<MapBitMePin> = emptyList()
    private var heatmapCells: List<HeatmapCell> = emptyList()
    private val hitTargets = mutableListOf<HitTarget>()

    // Callbacks
    var onStudioTapped: ((MapStudioPin) -> Unit)? = null
    var onBitMeTapped: ((MapBitMePin) -> Unit)? = null
    var onClusterTapped: ((MapCluster) -> Unit)? = null
    var onCameraMoved: ((lat: Double, lng: Double, zoom: Double, isGlobe: Boolean) -> Unit)? = null
    var onTileErrorChanged: ((errorMsg: String) -> Unit)? = null
    var onApiKeyErrorChanged: ((errorMsg: String) -> Unit)? = null

    // Tile-Cache & HTTP
    private val tileMemCache = object : LruCache<String, Bitmap>(360) {}
    private val bitMeBmpCache = object : LruCache<String, Bitmap>(48) {}
    private val inFlightTiles: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())
    private val tileDiskDir: File by lazy {
        // Alte v4-Kacheln (CARTO "API KEY REQUIRED"-Wasserzeichen) einmalig entfernen
        try {
            val legacyDir = File(context.cacheDir, "fk_map_tiles_v4")
            if (legacyDir.exists()) legacyDir.deleteRecursively()
        } catch (_: Exception) {}
        File(context.cacheDir, "fk_map_tiles_v5").apply { if (!exists()) mkdirs() }
    }
    private val tileExecutor = Executors.newFixedThreadPool(4)
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .build()
    }
    private val mainHandler = Handler(Looper.getMainLooper())
    private var failedTileCount = 0
    private var loadedTileCount = 0

    @Volatile
    private var mapApiKey: String = ""
    @Volatile
    private var apiKeyRejected: Boolean = false

    fun setMapApiKey(rawKey: String, forceReload: Boolean = false) {
        val clean = rawKey.trim()
        val changed = clean != mapApiKey
        mapApiKey = clean
        if (changed || forceReload) {
            apiKeyRejected = clean.isBlank()
            tileMemCache.evictAll()
            inFlightTiles.clear()
            loadedTileCount = 0
            failedTileCount = 0
            tileExecutor.execute {
                try {
                    tileDiskDir.listFiles()?.forEach { it.delete() }
                } catch (_: Exception) {}
                mainHandler.post {
                    onApiKeyErrorChanged?.invoke(if (clean.isBlank()) "Karten-API-Key fehlt (CARTO Basemaps)." else "")
                    invalidate()
                }
            }
        }
    }

    // Wetter-Animation
    private val weatherParticles = mutableListOf<WeatherParticle>()
    private var weatherLoopRunning = false
    private val weatherTick = object : Runnable {
        override fun run() {
            if (!weatherLoopRunning || !isAttachedToWindow || !showWeather || weatherAnimKind == "none" || isGlobeMode()) {
                weatherLoopRunning = false
                return
            }
            stepWeatherParticles()
            invalidate()
            mainHandler.postDelayed(this, 33L)
        }
    }

    // Paints
    private val paintBg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintGrid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(18, 148, 163, 184)
        strokeWidth = 1f
    }
    private val paintBmp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val paintFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val paintStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val paintText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    // Gesten
    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val factor = detector.scaleFactor.toDouble()
            if (factor > 0.2 && factor < 5.0) {
                val deltaZoom = ln(factor) / ln(2.0)
                setCamera(centerLat, centerLng, zoom + deltaZoom, notify = true)
            }
            return true
        }
    })

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            if (scaleDetector.isInProgress) return false
            if (isGlobeMode()) {
                val nextLat = (centerLat - distanceY * 0.35).coerceIn(-80.0, 80.0)
                val nextLng = wrapLng(centerLng + distanceX * 0.42)
                setCamera(nextLat, nextLng, zoom, notify = true)
            } else {
                val wx = lngToWorldX(centerLng, zoom) + distanceX.toDouble()
                val wy = latToWorldY(centerLat, zoom) + distanceY.toDouble()
                val (nLat, nLng) = worldToLatLng(wx, wy, zoom)
                setCamera(nLat, nLng, zoom, notify = true)
            }
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (isGlobeMode()) {
                val geo = unprojectGlobe(e.x, e.y)
                if (geo != null) {
                    setCamera(geo.first, geo.second, 6.2, notify = true)
                } else {
                    setCamera(centerLat, centerLng, 6.0, notify = true)
                }
            } else {
                setCamera(centerLat, centerLng, (zoom + 1.5).coerceAtMost(17.0), notify = true)
            }
            return true
        }

        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            if (isGlobeMode()) {
                val geo = unprojectGlobe(e.x, e.y)
                if (geo != null) {
                    setCamera(geo.first, geo.second, 6.2, notify = true)
                }
                return true
            }
            // Hit-Test von oben nach unten (BitMe -> Cluster -> Studio)
            for (i in hitTargets.indices.reversed()) {
                val target = hitTargets[i]
                if (target.bounds.contains(e.x, e.y)) {
                    when (target.kind) {
                        "bitme" -> target.bitMe?.let { onBitMeTapped?.invoke(it) }
                        "cluster" -> target.cluster?.let {
                            setCamera(it.lat, it.lng, (zoom + 2.2).coerceAtMost(16.0), notify = true)
                            onClusterTapped?.invoke(it)
                        }
                        "studio" -> target.studio?.let { onStudioTapped?.invoke(it) }
                    }
                    return true
                }
            }
            return false
        }
    })

    fun isGlobeMode(): Boolean = zoom <= GLOBE_THRESHOLD

    fun setData(
        newStudios: List<MapStudioPin>,
        newBitMes: List<MapBitMePin>,
        newHeatmap: List<HeatmapCell>,
        timeLabel: String
    ) {
        studios = newStudios
        bitMes = newBitMes
        heatmapCells = newHeatmap
        presenceTimeLabel = timeLabel
        invalidate()
    }

    fun clearBitMeCache() {
        bitMeBmpCache.evictAll()
        invalidate()
    }

    fun retryTiles() {
        failedTileCount = 0
        inFlightTiles.clear()
        onTileErrorChanged?.invoke("")
        invalidate()
    }

    fun setCamera(lat: Double, lng: Double, newZoom: Double, notify: Boolean = true) {
        val wasGlobe = isGlobeMode()
        centerLat = lat.coerceIn(-84.0, 84.0)
        centerLng = wrapLng(lng)
        zoom = newZoom.coerceIn(1.2, 19.5)
        if (!wasGlobe && isGlobeMode()) {
            preGlobeZoom = max(8.0, newZoom)
        }
        if (isGlobeMode()) stopWeatherLoop() else startWeatherLoopIfNeeded()
        invalidate()
        if (notify) {
            onCameraMoved?.invoke(centerLat, centerLng, zoom, isGlobeMode())
        }
    }

    fun toggleGlobe() {
        if (isGlobeMode()) {
            setCamera(centerLat, centerLng, preGlobeZoom.coerceIn(8.5, 13.0), notify = true)
        } else {
            preGlobeZoom = max(8.5, zoom)
            setCamera(centerLat, centerLng, 2.0, notify = true)
        }
    }

    fun zoomBy(delta: Double) {
        if (isGlobeMode() && delta > 0) {
            setCamera(centerLat, centerLng, 5.2, notify = true)
        } else {
            setCamera(centerLat, centerLng, zoom + delta, notify = true)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val sHandled = scaleDetector.onTouchEvent(event)
        val gHandled = gestureDetector.onTouchEvent(event)
        return sHandled || gHandled || super.onTouchEvent(event)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startWeatherLoopIfNeeded()
    }

    override fun onDetachedFromWindow() {
        stopWeatherLoop()
        super.onDetachedFromWindow()
    }

    fun destroyView() {
        stopWeatherLoop()
        tileMemCache.evictAll()
        bitMeBmpCache.evictAll()
        try { tileExecutor.shutdownNow() } catch (_: Exception) {}
    }

    // =========================================================================
    // PROJEKTION (Web Mercator + Orthographischer 3D-Globus)
    // =========================================================================
    private fun wrapLng(lng: Double): Double = ((lng + 540.0) % 360.0) - 180.0

    private fun lngToWorldX(lng: Double, z: Double): Double =
        ((lng + 180.0) / 360.0) * 256.0 * 2.0.pow(z)

    private fun latToWorldY(lat: Double, z: Double): Double {
        val clamped = lat.coerceIn(-85.0, 85.0)
        val rad = clamped * PI / 180.0
        val n = ln(tan(PI / 4.0 + rad / 2.0))
        return ((1.0 - n / PI) / 2.0) * 256.0 * 2.0.pow(z)
    }

    private fun worldToLatLng(wx: Double, wy: Double, z: Double): Pair<Double, Double> {
        val scale = 256.0 * 2.0.pow(z)
        val lng = wrapLng((wx / scale) * 360.0 - 180.0)
        val n = PI - (2.0 * PI * wy) / scale
        val lat = (180.0 / PI) * atan(0.5 * (exp(n) - exp(-n)))
        return lat.coerceIn(-84.0, 84.0) to lng
    }

    private fun globeMetrics(): Triple<Float, Float, Float> {
        val w = width.toFloat().coerceAtLeast(300f)
        val h = height.toFloat().coerceAtLeast(300f)
        val frac = ((zoom - 1.0) / (GLOBE_THRESHOLD - 1.0)).coerceIn(0.0, 1.0)
        val r = (min(w, h) * (0.29f + frac.toFloat() * 0.13f)).coerceAtLeast(110f)
        return Triple(w / 2f, h / 2f - 10f * resources.displayMetrics.density, r)
    }

    private fun projectGlobe(lat: Double, lng: Double, cx: Float, cy: Float, r: Float): Triple<Float, Float, Boolean> {
        val phi = lat * PI / 180.0
        val lam = lng * PI / 180.0
        val phi0 = centerLat * PI / 180.0
        val lam0 = centerLng * PI / 180.0
        val dLam = lam - lam0
        val cosC = sin(phi0) * sin(phi) + cos(phi0) * cos(phi) * cos(dLam)
        val x = cx + (r * cos(phi) * sin(dLam)).toFloat()
        val y = cy - (r * (cos(phi0) * sin(phi) - sin(phi0) * cos(phi) * cos(dLam))).toFloat()
        return Triple(x, y, cosC >= -0.02)
    }

    private fun unprojectGlobe(x: Float, y: Float): Pair<Double, Double>? {
        val (cx, cy, r) = globeMetrics()
        val nx = ((x - cx) / r).toDouble()
        val ny = ((cy - y) / r).toDouble()
        val rho = hypot(nx, ny)
        if (rho > 0.995) return null
        val c = asin(rho)
        val phi0 = centerLat * PI / 180.0
        val lam0 = centerLng * PI / 180.0
        val sinC = sin(c)
        val cosC = cos(c)
        val lat = if (rho == 0.0) centerLat else asin(cosC * sin(phi0) + (ny * sinC * cos(phi0)) / rho) * 180.0 / PI
        val lng = (lam0 + atan2(nx * sinC, rho * cos(phi0) * cosC - ny * sin(phi0) * sinC)) * 180.0 / PI
        return lat.coerceIn(-84.0, 84.0) to wrapLng(lng)
    }

    private fun solarSubpointUtc(): Pair<Double, Double> {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
        val decl = -23.44 * cos((2.0 * PI / 365.0) * (dayOfYear + 10))
        val utcHours = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60.0
        val subLng = wrapLng((12.0 - utcHours) * 15.0)
        return decl to subLng
    }

    // =========================================================================
    // KACHEL-LADER (CARTO Basemaps + automatischer OpenStreetMap Dark-Fallback)
    // =========================================================================
    private val osmDarkPaint: Paint by lazy {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            // Sanftes Invert + dunkler Kontrast für FitnessKind Dark-Map Look auf OSM-Fallback-Kacheln
            val matrix = android.graphics.ColorMatrix(
                floatArrayOf(
                    -0.84f, 0f, 0f, 0f, 224f,
                    0f, -0.84f, 0f, 0f, 224f,
                    0f, 0f, -0.78f, 0f, 228f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            colorFilter = android.graphics.ColorMatrixColorFilter(matrix)
        }
    }

    private fun drawTileOrParentFallback(canvas: Canvas, zInt: Int, tx: Int, ty: Int, maxIdx: Int, tilePx: Float, leftWorld: Double, topWorld: Double, dstRect: Rect) {
        val wrapTx = ((tx % maxIdx) + maxIdx) % maxIdx
        val left = (tx * tilePx - leftWorld).roundToInt()
        val top = (ty * tilePx - topWorld).roundToInt()
        val sz = ceil(tilePx.toDouble()).toInt() + 1
        dstRect.set(left, top, left + sz, top + sz)

        val exactKey = "${zInt}_${wrapTx}_${ty}"
        val exactBmp = tileMemCache.get(exactKey)
        if (exactBmp != null) {
            val isOsm = tileMemCacheIsOsm.contains(exactKey)
            canvas.drawBitmap(exactBmp, null, dstRect, if (isOsm) osmDarkPaint else paintBmp)
            return
        }

        // Nahtloser Overzoom-Fallback: nächstgelegene bereits geladene Eltern-Kachel skalieren,
        // damit die Karte beim starken Reinzoomen NIEMALS verschwindet!
        for (parentZ in (zInt - 1) downTo 4) {
            val shift = zInt - parentZ
            val pMax = 1 shl parentZ
            val ptx = ((wrapTx shr shift) % pMax + pMax) % pMax
            val pty = ty shr shift
            val pKey = "${parentZ}_${ptx}_${pty}"
            val pBmp = tileMemCache.get(pKey)
            if (pBmp != null) {
                val span = 1 shl shift
                val subX = wrapTx and (span - 1)
                val subY = ty and (span - 1)
                val pw = pBmp.width.toFloat() / span
                val ph = pBmp.height.toFloat() / span
                val src = Rect(
                    (subX * pw).toInt(),
                    (subY * ph).toInt(),
                    ((subX + 1) * pw).toInt(),
                    ((subY + 1) * ph).toInt()
                )
                val isOsm = tileMemCacheIsOsm.contains(pKey)
                canvas.drawBitmap(pBmp, src, dstRect, if (isOsm) osmDarkPaint else paintBmp)
                break
            }
        }

        // Echte Ziel-Kachel asynchron nachladen
        requestTile(zInt, wrapTx, ty)
    }

    private val tileMemCacheIsOsm: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

    private fun requestTile(z: Int, x: Int, y: Int): Bitmap? {
        val currentKey = mapApiKey
        val useCarto = currentKey.isNotBlank() && !apiKeyRejected
        val key = "${z}_${x}_${y}"
        tileMemCache.get(key)?.let { return it }
        if (!inFlightTiles.add(key)) return null

        tileExecutor.execute {
            try {
                val cachePrefix = if (useCarto) "carto" else "osm"
                val cacheFile = File(tileDiskDir, "${cachePrefix}_$key.png")
                if (cacheFile.exists() && cacheFile.length() > 100L) {
                    val bmp = BitmapFactory.decodeFile(cacheFile.absolutePath)
                    if (bmp != null) {
                        if (!useCarto) tileMemCacheIsOsm.add(key) else tileMemCacheIsOsm.remove(key)
                        tileMemCache.put(key, bmp)
                        loadedTileCount++
                        failedTileCount = 0
                        inFlightTiles.remove(key)
                        mainHandler.post {
                            onTileErrorChanged?.invoke("")
                            invalidate()
                        }
                        return@execute
                    }
                }

                var decoded: Bitmap? = null
                var loadedFromOsm = false
                var rejectedMsg = ""

                // 1. Primär: CARTO Basemaps (falls Cloud-Key vorhanden und nicht abgelehnt)
                if (useCarto) {
                    val sub = listOf("a", "b", "c", "d")[((x + y) and 3)]
                    val encodedKey = android.net.Uri.encode(currentKey)
                    val cartoUrl = "https://$sub.basemaps.cartocdn.com/dark_all/$z/$x/$y.png?key=$encodedKey"
                    try {
                        val req = Request.Builder()
                            .url(cartoUrl)
                            .header("User-Agent", "FitnessKindV6-Android/4.1 (CommunityMap)")
                            .header("X-Android-Package", context.packageName)
                            .build()
                        httpClient.newCall(req).execute().use { resp ->
                            val code = resp.code
                            val etag = resp.header("ETag").orEmpty().lowercase(java.util.Locale.ROOT)
                            when {
                                code == 401 || code == 403 -> {
                                    rejectedMsg = "CARTO HTTP $code (OSM-Fallback aktiv)"
                                }
                                code == 429 -> {
                                    rejectedMsg = "CARTO HTTP 429 (OSM-Fallback aktiv)"
                                }
                                etag.contains("wm-") -> {
                                    rejectedMsg = "CARTO Wasserzeichen erkannt (OSM-Fallback aktiv)"
                                }
                                resp.isSuccessful -> {
                                    val bytes = resp.body?.bytes()
                                    if (bytes != null && bytes.size > 100) {
                                        decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                        if (decoded != null) {
                                            try {
                                                FileOutputStream(cacheFile).use { fos -> fos.write(bytes) }
                                            } catch (_: Exception) {}
                                        }
                                    }
                                }
                            }
                        }
                    } catch (_: Exception) {}

                    if (rejectedMsg.isNotBlank()) {
                        apiKeyRejected = true
                        mainHandler.post { onApiKeyErrorChanged?.invoke(rejectedMsg) }
                    }
                }

                // 2. Fallback: OpenStreetMap (kostenlos, 0 Key nötig, funktioniert bis Zoom 18+)
                if (decoded == null) {
                    val osmUrl = "https://tile.openstreetmap.org/$z/$x/$y.png"
                    val osmFile = File(tileDiskDir, "osm_$key.png")
                    try {
                        if (osmFile.exists() && osmFile.length() > 100L) {
                            decoded = BitmapFactory.decodeFile(osmFile.absolutePath)
                            loadedFromOsm = decoded != null
                        }
                        if (decoded == null) {
                            val req = Request.Builder()
                                .url(osmUrl)
                                .header("User-Agent", "FitnessKindV6-Android/4.1 (CommunityMap)")
                                .build()
                            httpClient.newCall(req).execute().use { resp ->
                                if (resp.isSuccessful) {
                                    val bytes = resp.body?.bytes()
                                    if (bytes != null && bytes.size > 100) {
                                        decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                        if (decoded != null) {
                                            loadedFromOsm = true
                                            try {
                                                FileOutputStream(osmFile).use { fos -> fos.write(bytes) }
                                            } catch (_: Exception) {}
                                        }
                                    }
                                }
                            }
                        }
                    } catch (_: Exception) {}
                }

                inFlightTiles.remove(key)
                if (decoded != null) {
                    if (loadedFromOsm) tileMemCacheIsOsm.add(key) else tileMemCacheIsOsm.remove(key)
                    tileMemCache.put(key, decoded!!)
                    loadedTileCount++
                    failedTileCount = 0
                    mainHandler.post {
                        onTileErrorChanged?.invoke("")
                        if (!loadedFromOsm) onApiKeyErrorChanged?.invoke("")
                        invalidate()
                    }
                } else {
                    failedTileCount++
                    if (failedTileCount >= 4 && loadedTileCount == 0) {
                        mainHandler.post {
                            onTileErrorChanged?.invoke("Kartenkacheln konnten nicht geladen werden (Netzwerk prüfen).")
                        }
                    }
                }
            } catch (_: Exception) {
                inFlightTiles.remove(key)
            }
        }
        return null
    }

    private fun getCachedBitMeBitmap(profile: BitMeProfileData, sizePx: Int): Bitmap {
        val key = "${sizePx}_${profile.hashCode()}"
        bitMeBmpCache.get(key)?.let { return it }
        val bmp = BitMeRenderer.render(
            cfg = profile.copy(bgStyle = "transparent"),
            size = sizePx,
            cameraView = "full",
            overrideBg = "transparent",
            forceUniformMap = true
        )
        bitMeBmpCache.put(key, bmp)
        return bmp
    }

    // =========================================================================
    // ZEICHNEN (onDraw)
    // =========================================================================
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        hitTargets.clear()
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        if (isGlobeMode()) {
            drawGlobe(canvas, w, h)
            return
        }

        // 1. Dunkler FitnessKind-Kartenhintergrund + feines Raster (nie beige!)
        paintBg.color = Color.parseColor("#0A0F1A")
        canvas.drawRect(0f, 0f, w, h, paintBg)
        val gridStep = 48f * resources.displayMetrics.density
        var gx = 0f
        while (gx < w) { canvas.drawLine(gx, 0f, gx, h, paintGrid); gx += gridStep }
        var gy = 0f
        while (gy < h) { canvas.drawLine(0f, gy, w, gy, paintGrid); gy += gridStep }

        // 2. Echte Kartenkacheln (Web Mercator bis Zoom 17 + nahtloser Overzoom bis 19.5 ohne Verschwinden)
        val zInt = zoom.roundToInt().coerceIn(4, 17)
        val scaleFactor = 2.0.pow(zoom - zInt)
        val tilePx = (256.0 * scaleFactor).toFloat()
        val cx = lngToWorldX(centerLng, zoom)
        val cy = latToWorldY(centerLat, zoom)
        val leftWorld = cx - w / 2.0
        val topWorld = cy - h / 2.0

        val minTx = floor(leftWorld / tilePx).toInt()
        val maxTx = floor((leftWorld + w) / tilePx).toInt()
        val minTy = floor(topWorld / tilePx).toInt()
        val maxTy = floor((topWorld + h) / tilePx).toInt()
        val maxIdx = (1 shl zInt)

        val dstRect = Rect()
        for (tx in minTx..maxTx) {
            for (ty in minTy..maxTy) {
                if (ty < 0 || ty >= maxIdx) continue
                drawTileOrParentFallback(canvas, zInt, tx, ty, maxIdx, tilePx, leftWorld, topWorld, dstRect)
            }
        }

        // 3. Anonymisierte Heatmap (nur Zellen >= MIN_HEATMAP_GROUP, UNTER Studios & BitMes)
        if (showHeatmap) {
            drawFlatHeatmap(canvas, w, h, leftWorld, topWorld)
        }

        // 4. Studios (immer ueber der Heatmap sichtbar & anklickbar)
        if (showStudios) {
            drawStudioMarkers(canvas, w, h, leftWorld, topWorld)
        }

        // 5. BitMes & Freunde-Cluster
        drawBitMesAndClusters(canvas, w, h, leftWorld, topWorld)

        // 6. Sanfte Live-Wetter-Animation ueber der Karte
        if (showWeather && weatherAnimKind != "none") {
            drawWeatherOverlay(canvas, w, h)
        }
    }

    private fun drawFlatHeatmap(canvas: Canvas, w: Float, h: Float, leftWorld: Double, topWorld: Double) {
        val density = resources.displayMetrics.density
        for (cell in heatmapCells) {
            if (cell.activeCount < MIN_HEATMAP_GROUP) continue
            val mx = (lngToWorldX(cell.cellLng, zoom) - leftWorld).toFloat()
            val my = (latToWorldY(cell.cellLat, zoom) - topWorld).toFloat()
            if (mx < -180f || mx > w + 180f || my < -180f || my > h + 180f) continue

            val norm = (cell.activeCount / 20f).coerceIn(0.28f, 1.0f)
            val radius = ((34f + norm * 56f + ((zoom - 9.0) * 4.5).toFloat()).coerceIn(32f, 128f)) * density
            val colors = if (norm > 0.72f) {
                intArrayOf(
                    Color.argb(158, 239, 68, 68),
                    Color.argb(115, 249, 115, 22),
                    Color.argb(72, 16, 185, 129),
                    Color.argb(0, 6, 182, 212)
                )
            } else {
                intArrayOf(
                    Color.argb(135, 245, 158, 11),
                    Color.argb(88, 16, 185, 129),
                    Color.argb(52, 56, 189, 248),
                    Color.argb(0, 6, 182, 212)
                )
            }
            paintFill.shader = RadialGradient(mx, my, radius, colors, floatArrayOf(0f, 0.4f, 0.72f, 1f), Shader.TileMode.CLAMP)
            canvas.drawCircle(mx, my, radius, paintFill)
        }
        paintFill.shader = null
    }

    private fun drawStudioMarkers(canvas: Canvas, w: Float, h: Float, leftWorld: Double, topWorld: Double) {
        val d = resources.displayMetrics.density
        val badgeR = 16f * d
        paintText.textSize = 10.5f * d

        for (st in studios) {
            if (st.lat == 0.0 && st.lng == 0.0) continue
            val mx = (lngToWorldX(st.lng, zoom) - leftWorld).toFloat()
            val my = (latToWorldY(st.lat, zoom) - topWorld).toFloat()
            if (mx < -80f * d || mx > w + 80f * d || my < -80f * d || my > h + 80f * d) continue

            val isFocused = st.key == focusedStudioKey
            val r = if (isFocused) badgeR * 1.18f else badgeR
            val occColor = occColorFor(st.occupancy)

            // Schatten + Kreis-Badge
            paintFill.color = Color.argb(130, 0, 0, 0)
            canvas.drawCircle(mx, my - r + 2f * d, r + 2f * d, paintFill)

            if (st.isFavorite) {
                paintFill.color = Color.argb(95, 250, 204, 21)
                canvas.drawCircle(mx, my - r, r + 5f * d, paintFill)
            }

            paintFill.color = Color.parseColor("#111827")
            canvas.drawCircle(mx, my - r, r, paintFill)
            paintStroke.color = occColor
            paintStroke.strokeWidth = 3f * d
            canvas.drawCircle(mx, my - r, r, paintStroke)

            // "FK" Logo-Monogramm
            paintText.color = Color.WHITE
            paintText.textSize = 10f * d
            canvas.drawText("FK", mx, my - r + 3.5f * d, paintText)

            // Studio-Label + Entfernung falls Standort aktiv
            val distSuffix = st.distKm?.let { " · ${formatDistKm(it)}" }.orEmpty()
            val label = "${st.shortName}$distSuffix"
            paintText.textSize = 10f * d
            val tw = paintText.measureText(label)
            val pillW = tw + 14f * d
            val pillH = 18f * d
            val pillRect = RectF(mx - pillW / 2f, my + 2f * d, mx + pillW / 2f, my + 2f * d + pillH)
            paintFill.color = if (isFocused) Color.parseColor("#2A0E12") else Color.argb(230, 9, 12, 20)
            canvas.drawRoundRect(pillRect, 9f * d, 9f * d, paintFill)
            paintStroke.color = if (isFocused) Color.parseColor("#DC2626") else Color.argb(70, 255, 255, 255)
            paintStroke.strokeWidth = 1f * d
            canvas.drawRoundRect(pillRect, 9f * d, 9f * d, paintStroke)
            paintText.color = Color.WHITE
            canvas.drawText(label, mx, pillRect.centerY() + 3.5f * d, paintText)

            hitTargets.add(
                HitTarget(
                    kind = "studio",
                    bounds = RectF(min(mx - r - 8f * d, pillRect.left), my - r * 2f - 6f * d, max(mx + r + 8f * d, pillRect.right), pillRect.bottom + 4f * d),
                    studio = st
                )
            )
        }
    }

    private fun drawBitMesAndClusters(canvas: Canvas, w: Float, h: Float, leftWorld: Double, topWorld: Double) {
        val d = resources.displayMetrics.density
        val visiblePins = bitMes.filter { it.isSelf || showFriends }
        if (visiblePins.isEmpty()) return

        val clusterRadiusPx = 56f * d
        val singles = mutableListOf<Pair<MapBitMePin, Pair<Float, Float>>>()
        val pool = mutableListOf<Pair<MapBitMePin, Pair<Float, Float>>>()

        for (pin in visiblePins) {
            val px = (lngToWorldX(pin.lng, zoom) - leftWorld).toFloat()
            val py = (latToWorldY(pin.lat, zoom) - topWorld).toFloat()
            // Eigener BitMe wird nie im Cluster versteckt wenn Platz ist (ab Zoom >= 10)
            if (pin.isSelf && zoom >= 10.0) {
                singles.add(pin to (px to py))
            } else {
                pool.add(pin to (px to py))
            }
        }

        val visited = BooleanArray(pool.size)
        val clusters = mutableListOf<MapCluster>()
        for (i in pool.indices) {
            if (visited[i]) continue
            visited[i] = true
            val seed = pool[i]
            val grp = mutableListOf(seed)
            for (j in i + 1 until pool.size) {
                if (visited[j]) continue
                val other = pool[j]
                if (hypot((seed.second.first - other.second.first).toDouble(), (seed.second.second - other.second.second).toDouble()) <= clusterRadiusPx) {
                    visited[j] = true
                    grp.add(other)
                }
            }
            if (grp.size == 1) {
                singles.add(seed)
            } else {
                val avgLat = grp.map { it.first.lat }.average()
                val avgLng = grp.map { it.first.lng }.average()
                val avgPx = grp.map { it.second.first }.average().toFloat()
                val avgPy = grp.map { it.second.second }.average().toFloat()
                clusters.add(
                    MapCluster(
                        id = "cl_${grp.joinToString("_") { it.first.uid }}",
                        lat = avgLat,
                        lng = avgLng,
                        px = avgPx,
                        py = avgPy,
                        members = grp.map { it.first }
                    )
                )
            }
        }

        val figSize = (64f * d).roundToInt()
        val renderSize = (figSize * 1.4f).roundToInt().coerceIn(96, 220)

        // 1. Cluster zeichnen
        for (cl in clusters) {
            if (cl.px < -90f * d || cl.px > w + 90f * d || cl.py < -90f * d || cl.py > h + 90f * d) continue
            val preview = cl.members.take(3)
            val avSz = (34f * d).roundToInt()
            val startX = cl.px - ((preview.size - 1) * 12f * d) / 2f
            for ((idx, member) in preview.withIndex()) {
                val ax = startX + idx * 14f * d
                val ay = cl.py - 22f * d
                paintFill.color = Color.parseColor("#1E293B")
                canvas.drawCircle(ax, ay, avSz / 2f + 2f * d, paintFill)
                val bmp = getCachedBitMeBitmap(member.bitMeProfile, 128)
                val dst = RectF(ax - avSz / 2f, ay - avSz / 2f, ax + avSz / 2f, ay + avSz / 2f)
                canvas.drawBitmap(bmp, null, dst, paintBmp)
                paintStroke.color = Color.WHITE
                paintStroke.strokeWidth = 1.8f * d
                canvas.drawCircle(ax, ay, avSz / 2f + 1f * d, paintStroke)
            }

            val label = "${cl.members.size} Freunde · Stand $presenceTimeLabel"
            paintText.textSize = 10f * d
            val pillW = paintText.measureText(label) + 16f * d
            val pillH = 20f * d
            val rect = RectF(cl.px - pillW / 2f, cl.py - 2f * d, cl.px + pillW / 2f, cl.py - 2f * d + pillH)
            paintFill.color = Color.argb(240, 15, 23, 42)
            canvas.drawRoundRect(rect, 10f * d, 10f * d, paintFill)
            paintStroke.color = Color.parseColor("#F59E0B")
            paintStroke.strokeWidth = 1.5f * d
            canvas.drawRoundRect(rect, 10f * d, 10f * d, paintStroke)
            paintText.color = Color.WHITE
            canvas.drawText(label, cl.px, rect.centerY() + 3.5f * d, paintText)

            hitTargets.add(
                HitTarget(
                    kind = "cluster",
                    bounds = RectF(min(cl.px - 44f * d, rect.left), cl.py - 46f * d, max(cl.px + 44f * d, rect.right), rect.bottom + 6f * d),
                    cluster = cl
                )
            )
        }

        // 2. Einzelne BitMe-Figuren (einheitlich gross, eigener zuletzt = immer oben)
        val sortedSingles = singles.sortedBy { if (it.first.isSelf) 1 else 0 }
        for ((pin, pos) in sortedSingles) {
            val (px, py) = pos
            if (px < -80f * d || px > w + 80f * d || py < -110f * d || py > h + 80f * d) continue

            // Bodenschatten
            paintFill.color = Color.argb(120, 0, 0, 0)
            canvas.drawOval(RectF(px - 18f * d, py - 8f * d, px + 18f * d, py + 2f * d), paintFill)

            // Vollkoerper-BitMe
            val bmp = getCachedBitMeBitmap(pin.bitMeProfile, renderSize)
            val dst = RectF(px - figSize / 2f, py - figSize.toFloat(), px + figSize / 2f, py)
            canvas.drawBitmap(bmp, null, dst, paintBmp)

            // Namens- & Status-Pill direkt darunter
            val ageText = if (pin.isSelf) {
                if (pin.ghostMode || pin.shareMode == "none") "Geist-Modus" else "jetzt"
            } else {
                formatRelativeAge(pin.updatedAt)
            }
            val label = "${pin.displayName} · $ageText"
            paintText.textSize = 10f * d
            val pillW = paintText.measureText(label) + 14f * d
            val pillH = 19f * d
            val rect = RectF(px - pillW / 2f, py + 1f * d, px + pillW / 2f, py + 1f * d + pillH)
            paintFill.color = if (pin.isSelf) Color.parseColor("#0C2238") else Color.argb(235, 9, 12, 20)
            canvas.drawRoundRect(rect, 9.5f * d, 9.5f * d, paintFill)
            paintStroke.color = if (pin.isSelf) Color.parseColor("#38BDF8") else Color.argb(95, 255, 255, 255)
            paintStroke.strokeWidth = 1.3f * d
            canvas.drawRoundRect(rect, 9.5f * d, 9.5f * d, paintStroke)
            paintText.color = Color.WHITE
            canvas.drawText(label, px, rect.centerY() + 3.5f * d, paintText)

            hitTargets.add(
                HitTarget(
                    kind = "bitme",
                    bounds = RectF(min(dst.left, rect.left), dst.top, max(dst.right, rect.right), rect.bottom + 4f * d),
                    bitMe = pin
                )
            )
        }
    }

    // =========================================================================
    // 3D INTERAKTIVER ERDE-GLOBUS (Tag/Nacht, Kontinente, Heatmap, Studios, BitMes)
    // =========================================================================
    private fun drawGlobe(canvas: Canvas, w: Float, h: Float) {
        val d = resources.displayMetrics.density
        // Weltraum + Sterne
        paintBg.shader = RadialGradient(
            w / 2f, h / 2f, max(w, h) * 0.72f,
            intArrayOf(Color.parseColor("#0B1325"), Color.parseColor("#03050A")),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paintBg)
        paintBg.shader = null

        for (i in 0 until 64) {
            val sx = ((i * 197 + 31) % 997) / 997f * w
            val sy = ((i * 353 + 67) % 991) / 991f * h
            val sr = if (i % 3 == 0) 1.5f * d else 0.9f * d
            paintFill.color = Color.argb(70 + (i % 5) * 32, 226, 232, 240)
            canvas.drawCircle(sx, sy, sr, paintFill)
        }

        val (cx, cy, r) = globeMetrics()

        // Atmosphaeren-Leuchten
        paintFill.shader = RadialGradient(
            cx, cy, r * 1.18f,
            intArrayOf(Color.argb(0, 0, 0, 0), Color.argb(72, 56, 189, 248), Color.argb(28, 220, 38, 38), Color.argb(0, 0, 0, 0)),
            floatArrayOf(0.74f, 0.86f, 0.94f, 1.0f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r * 1.18f, paintFill)
        paintFill.shader = null

        val clipPath = Path().apply { addCircle(cx, cy, r, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clipPath)

        // Ozean
        paintFill.shader = RadialGradient(
            cx - r * 0.25f, cy - r * 0.25f, r,
            intArrayOf(Color.parseColor("#123659"), Color.parseColor("#0B203A"), Color.parseColor("#050D1A")),
            floatArrayOf(0f, 0.65f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, paintFill)
        paintFill.shader = null

        // Kontinente
        val contPath = Path()
        for (poly in worldContinents) {
            val pts = poly.map { (la, lo) -> projectGlobe(la, lo, cx, cy, r) }
            if (pts.none { it.third }) continue
            contPath.reset()
            pts.forEachIndexed { idx, pt ->
                if (idx == 0) contPath.moveTo(pt.first, pt.second) else contPath.lineTo(pt.first, pt.second)
            }
            contPath.close()
            paintFill.color = Color.parseColor("#1B3B36")
            canvas.drawPath(contPath, paintFill)
            paintStroke.color = Color.argb(95, 94, 234, 212)
            paintStroke.strokeWidth = 1.1f * d
            canvas.drawPath(contPath, paintStroke)
        }

        // Tag/Nacht-Seite (astronomische UTC-Sonne)
        val (sunLat, sunLng) = solarSubpointUtc()
        val antiLng = wrapLng(sunLng + 180.0)
        val (ax, ay, _) = projectGlobe(-sunLat, antiLng, cx, cy, r)
        paintFill.shader = RadialGradient(
            ax, ay, r * 1.42f,
            intArrayOf(Color.argb(176, 2, 6, 23), Color.argb(104, 2, 6, 23), Color.argb(20, 2, 6, 23), Color.argb(0, 2, 6, 23)),
            floatArrayOf(0.12f, 0.55f, 0.78f, 1.0f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r, paintFill)
        paintFill.shader = null

        // Heatmap auf Globus
        if (showHeatmap) {
            for (cell in heatmapCells) {
                if (cell.activeCount < MIN_HEATMAP_GROUP) continue
                val (gx, gy, vis) = projectGlobe(cell.cellLat, cell.cellLng, cx, cy, r)
                if (!vis) continue
                val rad = (16f + (cell.activeCount / 25f).coerceIn(0f, 1f) * 24f) * d
                paintFill.shader = RadialGradient(
                    gx, gy, rad,
                    intArrayOf(Color.argb(190, 239, 68, 68), Color.argb(115, 245, 158, 11), Color.argb(70, 34, 197, 94), Color.argb(0, 6, 182, 212)),
                    floatArrayOf(0f, 0.45f, 0.75f, 1f), Shader.TileMode.CLAMP
                )
                canvas.drawCircle(gx, gy, rad, paintFill)
            }
            paintFill.shader = null
        }

        // Studios auf Globus
        if (showStudios) {
            for (st in studios) {
                if (st.lat == 0.0 && st.lng == 0.0) continue
                val (sx, sy, vis) = projectGlobe(st.lat, st.lng, cx, cy, r)
                if (!vis) continue
                paintFill.color = if (st.isFavorite) Color.parseColor("#FACC15") else Color.parseColor("#EF4444")
                canvas.drawCircle(sx, sy, 5f * d, paintFill)
                paintStroke.color = Color.WHITE
                paintStroke.strokeWidth = 1.6f * d
                canvas.drawCircle(sx, sy, 5f * d, paintStroke)
            }
        }

        // BitMes auf Globus
        for (bm in bitMes.filter { it.isSelf || showFriends }) {
            val (bx, by, vis) = projectGlobe(bm.lat, bm.lng, cx, cy, r)
            if (!vis) continue
            paintFill.color = if (bm.isSelf) Color.parseColor("#38BDF8") else Color.parseColor("#22C55E")
            canvas.drawCircle(bx, by, (if (bm.isSelf) 6.5f else 5f) * d, paintFill)
            paintStroke.color = Color.WHITE
            paintStroke.strokeWidth = 1.8f * d
            canvas.drawCircle(bx, by, (if (bm.isSelf) 6.5f else 5f) * d, paintStroke)
        }

        canvas.restore()

        paintStroke.color = Color.argb(95, 148, 163, 184)
        paintStroke.strokeWidth = 1.5f * d
        canvas.drawCircle(cx, cy, r, paintStroke)

        paintText.color = Color.argb(200, 226, 232, 240)
        paintText.textSize = 11f * d
        canvas.drawText("Globus drehen · Tippen oder Reinzoomen landet sanft auf der Karte", cx, cy + r + 22f * d, paintText)
    }

    // =========================================================================
    // WETTER-ANIMATION (Regen, Schnee, Wolken, Sonne, Gewitter)
    // =========================================================================
    private fun startWeatherLoopIfNeeded() {
        if (weatherLoopRunning || !isAttachedToWindow || !showWeather || weatherAnimKind == "none" || isGlobeMode()) return
        weatherLoopRunning = true
        mainHandler.post(weatherTick)
    }

    private fun stopWeatherLoop() {
        weatherLoopRunning = false
        mainHandler.removeCallbacks(weatherTick)
    }

    private fun ensureParticles(w: Float, h: Float) {
        val count = when (weatherAnimKind) {
            "rain", "storm" -> 64
            "snow" -> 44
            "clouds" -> 7
            else -> 0
        }
        if (weatherParticles.size == count) return
        weatherParticles.clear()
        val d = resources.displayMetrics.density
        for (i in 0 until count) {
            weatherParticles.add(
                when (weatherAnimKind) {
                    "rain", "storm" -> WeatherParticle(
                        x = Random.nextFloat() * w,
                        y = Random.nextFloat() * h,
                        vx = (-2.0f - Random.nextFloat() * 1.2f) * d,
                        vy = (9.5f + Random.nextFloat() * 5.5f) * d,
                        size = (12f + Random.nextFloat() * 12f) * d,
                        alpha = 115 + Random.nextInt(70)
                    )
                    "snow" -> WeatherParticle(
                        x = Random.nextFloat() * w,
                        y = Random.nextFloat() * h,
                        vx = (Random.nextFloat() - 0.5f) * 1.1f * d,
                        vy = (1.2f + Random.nextFloat() * 1.4f) * d,
                        size = (2.0f + Random.nextFloat() * 2.2f) * d,
                        alpha = 135 + Random.nextInt(90)
                    )
                    else -> WeatherParticle(
                        x = Random.nextFloat() * w,
                        y = Random.nextFloat() * h * 0.7f,
                        vx = (0.35f + Random.nextFloat() * 0.35f) * d,
                        vy = 0f,
                        size = (70f + Random.nextFloat() * 90f) * d,
                        alpha = 26 + Random.nextInt(22)
                    )
                }
            )
        }
    }

    private fun stepWeatherParticles() {
        val w = width.toFloat().coerceAtLeast(320f)
        val h = height.toFloat().coerceAtLeast(420f)
        ensureParticles(w, h)
        for (p in weatherParticles) {
            p.x += p.vx
            p.y += p.vy
            if (weatherAnimKind == "clouds") {
                if (p.x - p.size > w) p.x = -p.size
            } else {
                if (p.y > h + 20f) { p.y = -20f; p.x = Random.nextFloat() * (w + 60f) }
                if (p.x < -30f) p.x = w + 20f
            }
        }
    }

    private fun drawWeatherOverlay(canvas: Canvas, w: Float, h: Float) {
        val d = resources.displayMetrics.density
        ensureParticles(w, h)
        when (weatherAnimKind) {
            "rain", "storm" -> {
                paintStroke.strokeWidth = 1.25f * d
                for (p in weatherParticles) {
                    paintStroke.color = Color.argb(p.alpha, 186, 230, 253)
                    canvas.drawLine(p.x, p.y, p.x + p.vx * 1.6f, p.y + p.size, paintStroke)
                }
                if (weatherAnimKind == "storm" && Random.nextInt(140) == 0) {
                    paintFill.color = Color.argb(38, 224, 242, 254)
                    canvas.drawRect(0f, 0f, w, h, paintFill)
                }
            }
            "snow" -> {
                for (p in weatherParticles) {
                    paintFill.color = Color.argb(p.alpha, 241, 245, 249)
                    canvas.drawCircle(p.x, p.y, p.size, paintFill)
                }
            }
            "clouds" -> {
                for (p in weatherParticles) {
                    paintFill.shader = RadialGradient(
                        p.x, p.y, p.size,
                        intArrayOf(Color.argb(p.alpha, 203, 213, 225), Color.argb(0, 203, 213, 225)),
                        null, Shader.TileMode.CLAMP
                    )
                    canvas.drawCircle(p.x, p.y, p.size, paintFill)
                }
                paintFill.shader = null
            }
            "sun" -> {
                paintFill.shader = RadialGradient(
                    w * 0.85f, 40f * d, 190f * d,
                    intArrayOf(Color.argb(46, 253, 224, 71), Color.argb(16, 251, 146, 60), Color.argb(0, 251, 146, 60)),
                    floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, h, paintFill)
                paintFill.shader = null
            }
        }
    }

    private fun occColorFor(occ: String): Int {
        val l = occ.lowercase()
        return when {
            l.contains("wenig") || l.contains("gering") || l.contains("leer") -> Color.parseColor("#22C55E")
            l.contains("stark") || l.contains("hoch") -> Color.parseColor("#F97316")
            l.contains("voll") || l.contains("ausgelastet") -> Color.parseColor("#EF4444")
            else -> Color.parseColor("#EAB308")
        }
    }

    private fun formatDistKm(km: Double): String {
        if (km < 1.0) return "${max(50, ((km * 20.0).roundToInt() * 50))} m"
        if (km < 10.0) return String.format("%.1f km", km).replace('.', ',')
        return "${km.roundToInt()} km"
    }

    private fun formatRelativeAge(ts: Long): String {
        if (ts <= 0L) return "unbekannt"
        val diffMin = max(0L, (System.currentTimeMillis() - ts) / 60000L)
        return when {
            diffMin <= 1L -> "jetzt"
            diffMin < 60L -> "vor ${diffMin} Min."
            diffMin < 1440L -> "vor ${diffMin / 60L} Std."
            else -> "aktiv"
        }
    }
}
