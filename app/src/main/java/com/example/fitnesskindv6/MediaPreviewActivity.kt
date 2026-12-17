package com.example.fitnesskindv6

import android.app.Activity
import android.content.Intent
import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.view.View
import android.widget.*
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.google.android.material.slider.RangeSlider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

class MediaPreviewActivity : AppCompatActivity() {

    private lateinit var sourceUri: Uri
    private var mimeType: String = ""
    private var fileName: String = ""
    private var isVideo = false
    private var isPdf = false
    private var isGif = false
    private var isHd = false
    private var isMuted = false
    private var isDrawActive = false
    private var isFilterBarVisible = false
    private var selectedFilterName = "Original"
    private var selectedDrawColor = Color.RED
    private var experienceMode = false
    private var experienceMediaKind = ""

    private var videoDurationMs: Long = 0L
    private var trimStartMs: Long = 0L
    private var trimEndMs: Long = 0L
    private var mediaPlayer: MediaPlayer? = null
    private val loopHandler = Handler(Looper.getMainLooper())
    private var loopRunnable: Runnable? = null

    private var pdfPfd: ParcelFileDescriptor? = null
    private var pdfRenderer: PdfRenderer? = null
    private var pdfPageIndex = 0
    private var pdfPageCount = 0

    private var loadedImageBitmap: Bitmap? = null

    private lateinit var ivPreviewImage: ImageView
    private lateinit var vvPreviewVideo: VideoView
    private lateinit var ivVideoPlayState: ImageView
    private lateinit var overlayView: MediaOverlayView
    private lateinit var btnHd: TextView
    private lateinit var btnMute: TextView
    private lateinit var btnEmoji: TextView
    private lateinit var btnTextAa: TextView
    private lateinit var btnFilter: TextView
    private lateinit var btnDraw: TextView
    private lateinit var hsvFilterControls: HorizontalScrollView
    private lateinit var hsvDrawControls: HorizontalScrollView
    private lateinit var hsvEmojiPicker: HorizontalScrollView
    private lateinit var llPdfControls: LinearLayout
    private lateinit var tvPdfPage: TextView
    private lateinit var llVideoTrimControls: LinearLayout
    private lateinit var tvTrimRangeInfo: TextView
    private lateinit var rangeVideoTrim: RangeSlider
    private lateinit var etCaption: EditText
    private lateinit var btnNext: Button
    private lateinit var flSendWrap: View
    private lateinit var btnSend: ImageButton
    private lateinit var pbExport: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_media_preview)

        val uriStr = intent.getStringExtra("MEDIA_URI") ?: run { finish(); return }
        sourceUri = Uri.parse(uriStr)
        experienceMode = intent.getBooleanExtra("EXPERIENCE_MODE", false)
        experienceMediaKind = intent.getStringExtra("EXPERIENCE_MEDIA_KIND").orEmpty()

        bindViews()
        applyWindowInsets()
        detectMediaType()
        setupToolbar()
        setupFilterPicker()
        setupEmojiPicker()
        setupDrawColors()
        loadMediaPreview()
    }

    private fun bindViews() {
        ivPreviewImage = findViewById(R.id.ivPreviewImage)
        vvPreviewVideo = findViewById(R.id.vvPreviewVideo)
        ivVideoPlayState = findViewById(R.id.ivVideoPlayState)
        overlayView = findViewById(R.id.mediaOverlayView)
        btnHd = findViewById(R.id.btnPreviewHd)
        btnMute = findViewById(R.id.btnPreviewMute)
        btnEmoji = findViewById(R.id.btnPreviewEmoji)
        btnTextAa = findViewById(R.id.btnPreviewTextAa)
        btnFilter = findViewById(R.id.btnPreviewFilter)
        btnDraw = findViewById(R.id.btnPreviewDraw)
        hsvFilterControls = findViewById(R.id.hsvFilterControls)
        hsvDrawControls = findViewById(R.id.hsvDrawControls)
        hsvEmojiPicker = findViewById(R.id.hsvEmojiPicker)
        llPdfControls = findViewById(R.id.llPdfControls)
        tvPdfPage = findViewById(R.id.tvPdfPage)
        llVideoTrimControls = findViewById(R.id.llVideoTrimControls)
        tvTrimRangeInfo = findViewById(R.id.tvTrimRangeInfo)
        rangeVideoTrim = findViewById(R.id.rangeVideoTrim)
        etCaption = findViewById(R.id.etPreviewCaption)
        btnNext = findViewById(R.id.btnPreviewNext)
        flSendWrap = findViewById(R.id.flPreviewSendWrap)
        btnSend = findViewById(R.id.btnPreviewSend)
        pbExport = findViewById(R.id.pbPreviewExport)

        val recipientName = intent.getStringExtra("RECIPIENT_NAME")?.takeIf { it.isNotBlank() } ?: "Chat"
        val tvRecipient = findViewById<TextView>(R.id.tvPreviewRecipient)
        tvRecipient.text = "An: $recipientName"
        if (experienceMode) {
            tvRecipient.visibility = View.GONE
            etCaption.visibility = View.GONE
            flSendWrap.visibility = View.GONE
            btnNext.visibility = View.VISIBLE
        }
        findViewById<ImageButton>(R.id.btnPreviewClose).setOnClickListener { finish() }

        overlayView.onItemTapped = { item ->
            if (item.kind == "text") {
                showTextDialog(item)
            } else {
                AlertDialog.Builder(this)
                    .setTitle("Sticker entfernen?")
                    .setPositiveButton("Entfernen") { _, _ -> overlayView.removeItem(item.id) }
                    .setNegativeButton("Abbrechen", null)
                    .show()
            }
        }
    }

    private fun applyWindowInsets() {
        val topBar = findViewById<View>(R.id.topPreviewBar)
        val bottomBar = findViewById<View>(R.id.llBottomPreviewBar)
        val root = findViewById<View>(R.id.rootPreviewLayout)
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val sys = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            topBar.setPadding(topBar.paddingLeft, sys.top + dp(8), topBar.paddingRight, dp(8))
            bottomBar.setPadding(bottomBar.paddingLeft, dp(8), bottomBar.paddingRight, sys.bottom + dp(10))
            insets
        }
    }

    private fun detectMediaType() {
        fileName = resolveFileName(sourceUri)
        mimeType = contentResolver.getType(sourceUri) ?: ""
        val lower = (fileName + " " + sourceUri.toString()).lowercase()
        isPdf = mimeType == "application/pdf" || lower.contains(".pdf")
        isVideo = !isPdf && (mimeType.startsWith("video/") ||
                lower.contains(".mp4") || lower.contains(".mov") ||
                lower.contains(".webm") || lower.contains(".mkv") ||
                experienceMediaKind.equals("video", ignoreCase = true))
        isGif = !isPdf && !isVideo && (mimeType == "image/gif" ||
                lower.contains(".gif") ||
                experienceMediaKind.equals("gif", ignoreCase = true))

        val badge = findViewById<TextView>(R.id.tvPreviewTypeBadge)
        badge.text = when {
            isPdf -> "PDF • ${fileName.ifEmpty { "Dokument" }}"
            isVideo -> "Video • ${fileName.ifEmpty { "Vorschau" }}"
            isGif -> "GIF • ${fileName.ifEmpty { "Vorschau" }}"
            else -> fileName.ifEmpty { "Bild-Vorschau" }
        }
        btnFilter.visibility = if (isPdf || isVideo) View.GONE else View.VISIBLE
    }

    private fun setupToolbar() {
        updateHdStyle()
        btnHd.setOnClickListener {
            isHd = !isHd
            updateHdStyle()
            Toast.makeText(this, if (isHd) "HD-Qualität aktiviert" else "Standard-Qualität", Toast.LENGTH_SHORT).show()
        }

        btnMute.visibility = if (isVideo) View.VISIBLE else View.GONE
        btnMute.setOnClickListener {
            isMuted = !isMuted
            updateMuteUi()
        }

        btnEmoji.setOnClickListener {
            if (isDrawActive) toggleDrawMode(false)
            hsvEmojiPicker.visibility = View.GONE
            EmojiPickerDialog.show(this, "Emoji aufs Medium platzieren") { emoji ->
                overlayView.addSticker(emoji)
            }
        }

        btnTextAa.setOnClickListener {
            toggleDrawMode(false)
            isFilterBarVisible = false
            hsvFilterControls.visibility = View.GONE
            hsvEmojiPicker.visibility = View.GONE
            showTextDialog(null)
        }

        btnFilter.setOnClickListener {
            if (isDrawActive) toggleDrawMode(false)
            hsvEmojiPicker.visibility = View.GONE
            isFilterBarVisible = !isFilterBarVisible
            hsvFilterControls.visibility = if (isFilterBarVisible) View.VISIBLE else View.GONE
        }

        btnDraw.setOnClickListener {
            isFilterBarVisible = false
            hsvFilterControls.visibility = View.GONE
            toggleDrawMode(!isDrawActive)
            if (isDrawActive) hsvEmojiPicker.visibility = View.GONE
        }

        findViewById<View>(R.id.btnDrawUndo).setOnClickListener { overlayView.undoLast() }
        findViewById<View>(R.id.btnDrawClear).setOnClickListener { overlayView.clearAll() }

        btnSend.setOnClickListener { exportAndReturn() }
        btnNext.setOnClickListener { exportAndReturn() }
    }

    private fun updateHdStyle() {
        btnHd.text = if (isHd) "HD ✓" else "HD"
        btnHd.setTextColor(if (isHd) Color.parseColor("#FF4D4D") else Color.WHITE)
        btnHd.alpha = if (isHd) 1f else 0.78f
    }

    private fun updateMuteUi() {
        btnMute.text = if (isMuted) "🔇 Stumm" else "🔊 Ton"
        btnMute.setTextColor(if (isMuted) Color.parseColor("#FF4D4D") else Color.WHITE)
        val vol = if (isMuted) 0f else 1f
        try { mediaPlayer?.setVolume(vol, vol) } catch (_: Exception) {}
    }

    private fun toggleDrawMode(active: Boolean) {
        isDrawActive = active
        overlayView.setMode(if (active) MediaOverlayView.Mode.DRAW else MediaOverlayView.Mode.MOVE)
        hsvDrawControls.visibility = if (active) View.VISIBLE else View.GONE
        btnDraw.setTextColor(if (active) Color.parseColor("#FF4D4D") else Color.WHITE)
    }

    private fun setupFilterPicker() {
        val filters = listOf("Original", "Warm", "Kühl", "S/W", "Kontrast", "Vivid")
        val row = findViewById<LinearLayout>(R.id.llFilterChoices)
        row.removeAllViews()
        val chips = mutableListOf<Pair<String, TextView>>()

        fun refreshFilterUi() {
            for ((name, tv) in chips) {
                val selected = name == selectedFilterName
                tv.setTextColor(if (selected) Color.parseColor("#FF4D4D") else Color.WHITE)
                tv.alpha = if (selected) 1f else 0.78f
            }
            btnFilter.setTextColor(if (selectedFilterName != "Original") Color.parseColor("#FF4D4D") else Color.WHITE)
        }

        for (name in filters) {
            val tv = TextView(this).apply {
                text = name
                textSize = 12.5f
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setBackgroundResource(R.drawable.bg_preview_tool_pill)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    dp(32)
                ).apply { marginEnd = dp(8) }
                gravity = android.view.Gravity.CENTER
                setOnClickListener {
                    selectedFilterName = name
                    val matrix = buildFilterMatrix(name)
                    ivPreviewImage.colorFilter = matrix?.let { ColorMatrixColorFilter(it) }
                    refreshFilterUi()
                }
            }
            chips.add(name to tv)
            row.addView(tv)
        }
        refreshFilterUi()
    }

    private fun buildFilterMatrix(name: String): ColorMatrix? = when (name) {
        "Warm" -> ColorMatrix(
            floatArrayOf(
                1.12f, 0f, 0f, 0f, 8f,
                0f, 1.02f, 0f, 0f, 2f,
                0f, 0f, 0.86f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        "Kühl" -> ColorMatrix(
            floatArrayOf(
                0.88f, 0f, 0f, 0f, 0f,
                0f, 1.01f, 0f, 0f, 2f,
                0f, 0f, 1.15f, 0f, 8f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        "S/W" -> ColorMatrix().apply { setSaturation(0f) }
        "Kontrast" -> ColorMatrix(
            floatArrayOf(
                1.28f, 0f, 0f, 0f, -28f,
                0f, 1.28f, 0f, 0f, -28f,
                0f, 0f, 1.28f, 0f, -28f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        "Vivid" -> ColorMatrix().apply { setSaturation(1.45f) }
        else -> null
    }

    private fun setupEmojiPicker() {
        val emojis = listOf("👍", "❤️", "😂", "😮", "😢", "🙏", "🔥", "💪", "🎉", "👏", "💯", "😎")
        val row = findViewById<LinearLayout>(R.id.llEmojiChoices)
        row.removeAllViews()
        for (em in emojis) {
            val tv = TextView(this).apply {
                text = em
                textSize = 24f
                setPadding(dp(10), dp(4), dp(10), dp(4))
                setOnClickListener {
                    overlayView.addSticker(em)
                    hsvEmojiPicker.visibility = View.GONE
                }
            }
            row.addView(tv)
        }
        val moreTv = TextView(this).apply {
            text = "＋ Alle"
            textSize = 13f
            setTextColor(Color.WHITE)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setOnClickListener {
                hsvEmojiPicker.visibility = View.GONE
                EmojiPickerDialog.show(this@MediaPreviewActivity, "Emoji aufs Medium platzieren") { emoji ->
                    overlayView.addSticker(emoji)
                }
            }
        }
        row.addView(moreTv)
    }

    private fun setupDrawColors() {
        val colors = listOf(
            Color.parseColor("#FF0000"),
            Color.WHITE,
            Color.parseColor("#FACC15"),
            Color.parseColor("#22C55E"),
            Color.parseColor("#3B82F6"),
            Color.BLACK
        )
        val container = findViewById<LinearLayout>(R.id.llDrawColors)
        overlayView.setDrawColor(selectedDrawColor)
        for (c in colors) {
            val dot = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply {
                    marginEnd = dp(8)
                }
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(c)
                    setStroke(dp(2), Color.WHITE)
                }
                setOnClickListener {
                    selectedDrawColor = c
                    overlayView.setDrawColor(c)
                    Toast.makeText(this@MediaPreviewActivity, "Stiftfarbe gewählt", Toast.LENGTH_SHORT).show()
                }
            }
            container.addView(dot)
        }
    }

    private fun showTextDialog(existing: MediaOverlayView.OverlayItem?) {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(8))
        }
        val input = EditText(this).apply {
            hint = "Text für Medium eingeben..."
            setText(existing?.content ?: "")
        }
        wrap.addView(input)

        var chosenColor = existing?.color ?: Color.WHITE
        val colorRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, 0)
        }
        val palette = listOf(Color.WHITE, Color.parseColor("#FF0000"), Color.parseColor("#FACC15"), Color.parseColor("#22C55E"), Color.parseColor("#3B82F6"))
        for (col in palette) {
            val swatch = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28)).apply { marginEnd = dp(10) }
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(col)
                    setStroke(dp(2), Color.DKGRAY)
                }
                setOnClickListener { chosenColor = col }
            }
            colorRow.addView(swatch)
        }
        wrap.addView(colorRow)

        val builder = AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Text hinzufügen (Aa)" else "Text bearbeiten")
            .setView(wrap)
            .setPositiveButton("Übernehmen") { _, _ ->
                val txt = input.text.toString().trim()
                if (existing != null) {
                    if (txt.isEmpty()) overlayView.removeItem(existing.id)
                    else {
                        existing.content = txt
                        existing.color = chosenColor
                        overlayView.invalidate()
                    }
                } else {
                    overlayView.addText(txt, chosenColor)
                }
            }
            .setNegativeButton("Abbrechen", null)
        if (existing != null) {
            builder.setNeutralButton("Löschen") { _, _ -> overlayView.removeItem(existing.id) }
        }
        builder.show()
    }

    private fun loadMediaPreview() {
        when {
            isVideo -> setupVideoPreview()
            isPdf -> setupPdfPreview()
            isGif -> setupGifPreview()
            else -> setupImagePreview()
        }
    }

    private fun setupGifPreview() {
        ivPreviewImage.visibility = View.VISIBLE
        Glide.with(this).load(sourceUri).fitCenter().into(ivPreviewImage)
        overlayView.post {
            if (overlayView.width > 0 && overlayView.height > 0) {
                overlayView.setMediaBounds(0f, 0f, overlayView.width.toFloat(), overlayView.height.toFloat())
            }
        }
    }

    private fun setupImagePreview() {
        ivPreviewImage.visibility = View.VISIBLE
        lifecycleScope.launch(Dispatchers.IO) {
            val bmp = decodeScaledBitmap(sourceUri, 2048)
            withContext(Dispatchers.Main) {
                if (bmp != null) {
                    loadedImageBitmap = bmp
                    ivPreviewImage.setImageBitmap(bmp)
                    ivPreviewImage.post { updateOverlayBoundsForImage(bmp.width, bmp.height) }
                } else {
                    Toast.makeText(this@MediaPreviewActivity, "Bild konnte nicht geladen werden", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun setupPdfPreview() {
        ivPreviewImage.visibility = View.VISIBLE
        llPdfControls.visibility = View.VISIBLE
        try {
            pdfPfd = contentResolver.openFileDescriptor(sourceUri, "r")
            pdfPfd?.let { pfd ->
                pdfRenderer = PdfRenderer(pfd)
                pdfPageCount = pdfRenderer?.pageCount ?: 0
                renderPdfPage(0)
            }
        } catch (e: Exception) {
            Toast.makeText(this, "PDF-Vorschau nicht verfügbar: ${e.message}", Toast.LENGTH_SHORT).show()
        }

        findViewById<View>(R.id.btnPdfPrev).setOnClickListener {
            if (pdfPageIndex > 0) renderPdfPage(pdfPageIndex - 1)
        }
        findViewById<View>(R.id.btnPdfNext).setOnClickListener {
            if (pdfPageIndex < pdfPageCount - 1) renderPdfPage(pdfPageIndex + 1)
        }
    }

    private fun renderPdfPage(index: Int) {
        val renderer = pdfRenderer ?: return
        if (index < 0 || index >= renderer.pageCount) return
        pdfPageIndex = index
        tvPdfPage.text = "Seite ${index + 1} / $pdfPageCount"
        val page = renderer.openPage(index)
        val targetW = 1400
        val targetH = (page.height.toFloat() / page.width.coerceAtLeast(1) * targetW).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        page.close()
        ivPreviewImage.setImageBitmap(bmp)
        ivPreviewImage.post { updateOverlayBoundsForImage(bmp.width, bmp.height) }
    }

    private fun setupVideoPreview() {
        vvPreviewVideo.visibility = View.VISIBLE
        llVideoTrimControls.visibility = View.VISIBLE
        updateMuteUi()

        vvPreviewVideo.setVideoURI(sourceUri)
        vvPreviewVideo.setOnPreparedListener { mp ->
            mediaPlayer = mp
            mp.isLooping = false
            updateMuteUi()

            videoDurationMs = mp.duration.toLong().coerceAtLeast(1000L)
            trimStartMs = 0L
            trimEndMs = videoDurationMs
            configureTrimSlider(videoDurationMs)

            overlayView.post {
                updateOverlayBoundsForImage(mp.videoWidth.coerceAtLeast(1), mp.videoHeight.coerceAtLeast(1))
            }

            mp.start()
            startTrimLoopWatcher()
        }

        vvPreviewVideo.setOnClickListener {
            if (isDrawActive) return@setOnClickListener
            if (vvPreviewVideo.isPlaying) {
                vvPreviewVideo.pause()
                ivVideoPlayState.visibility = View.VISIBLE
            } else {
                vvPreviewVideo.start()
                ivVideoPlayState.visibility = View.GONE
            }
        }
    }

    private fun configureTrimSlider(durationMs: Long) {
        val maxSec = (durationMs / 1000f).coerceAtLeast(0.4f)
        rangeVideoTrim.valueFrom = 0f
        rangeVideoTrim.valueTo = maxSec
        rangeVideoTrim.stepSize = 0f
        rangeVideoTrim.values = listOf(0f, maxSec)
        rangeVideoTrim.setLabelFormatter { value ->
            formatMsTenths((value * 1000f).toLong())
        }
        updateTrimLabel()

        rangeVideoTrim.addOnChangeListener { slider, _, fromUser ->
            val vals = slider.values
            if (vals.size >= 2) {
                var s = (vals[0] * 1000f).toLong().coerceIn(0L, durationMs)
                var e = (vals[1] * 1000f).toLong().coerceIn(0L, durationMs)
                val minSpan = min(300L, durationMs)
                if (e - s < minSpan) {
                    if (s + minSpan <= durationMs) e = s + minSpan
                    else s = max(0L, durationMs - minSpan)
                }
                trimStartMs = s
                trimEndMs = e
                updateTrimLabel()
                if (fromUser) {
                    vvPreviewVideo.seekTo(trimStartMs.toInt())
                }
            }
        }
    }

    private fun updateTrimLabel() {
        val selSec = ((trimEndMs - trimStartMs).coerceAtLeast(100L)) / 1000.0
        val totSec = (videoDurationMs.coerceAtLeast(100L)) / 1000.0
        tvTrimRangeInfo.text = String.format(
            java.util.Locale.GERMANY,
            "%s – %s (%.1fs von %.1fs)",
            formatMsTenths(trimStartMs),
            formatMsTenths(trimEndMs),
            selSec,
            totSec
        )
    }

    private fun startTrimLoopWatcher() {
        loopRunnable?.let { loopHandler.removeCallbacks(it) }
        loopRunnable = object : Runnable {
            override fun run() {
                try {
                    if (vvPreviewVideo.isPlaying && trimEndMs > trimStartMs) {
                        val pos = vvPreviewVideo.currentPosition.toLong()
                        if (pos >= trimEndMs || pos < trimStartMs) {
                            vvPreviewVideo.seekTo(trimStartMs.toInt())
                        }
                    }
                } catch (_: Exception) {
                }
                loopHandler.postDelayed(this, 200L)
            }
        }
        loopHandler.postDelayed(loopRunnable!!, 200L)
    }

    private fun updateOverlayBoundsForImage(contentW: Int, contentH: Int) {
        val vw = overlayView.width.toFloat()
        val vh = overlayView.height.toFloat()
        if (vw <= 0f || vh <= 0f || contentW <= 0 || contentH <= 0) return
        val scale = min(vw / contentW.toFloat(), vh / contentH.toFloat())
        val dw = contentW * scale
        val dh = contentH * scale
        val left = (vw - dw) / 2f
        val top = (vh - dh) / 2f
        overlayView.setMediaBounds(left, top, left + dw, top + dh)
    }

    private fun exportAndReturn() {
        if (experienceMode) {
            btnNext.isEnabled = false
            flSendWrap.visibility = View.VISIBLE
            btnSend.visibility = View.GONE
            pbExport.visibility = View.VISIBLE
        } else {
            btnSend.isEnabled = false
            btnSend.visibility = View.INVISIBLE
            pbExport.visibility = View.VISIBLE
        }

        val caption = etCaption.text.toString().trim()
        val overlayJson = overlayView.toJson()

        lifecycleScope.launch {
            try {
                val finalUri: Uri = withContext(Dispatchers.IO) {
                    when {
                        isPdf -> sourceUri
                        isVideo -> {
                            val needsTrim = trimStartMs > 50L || (videoDurationMs > 0L && trimEndMs < videoDurationMs - 50L)
                            if (isMuted || needsTrim) {
                                val exported = VideoTrimMuteExporter.export(
                                    this@MediaPreviewActivity,
                                    sourceUri,
                                    trimStartMs,
                                    trimEndMs,
                                    isMuted
                                )
                                Uri.fromFile(exported)
                            } else {
                                sourceUri
                            }
                        }
                        isGif && !overlayView.hasEdits() && selectedFilterName == "Original" -> sourceUri
                        else -> {
                            // Bild (oder GIF mit gezeichneten Overlays/Filter): als JPEG exportieren
                            val maxDim = if (isHd) 2560 else 1440
                            val quality = if (isHd) 94 else 82
                            val filterMatrix = buildFilterMatrix(selectedFilterName)
                            if (overlayView.hasEdits() || filterMatrix != null || !isHd) {
                                val baseBmp = decodeScaledBitmap(sourceUri, maxDim)
                                if (baseBmp != null) {
                                    val mutable = Bitmap.createBitmap(baseBmp.width, baseBmp.height, Bitmap.Config.ARGB_8888)
                                    val canvas = Canvas(mutable)
                                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                        if (filterMatrix != null) {
                                            colorFilter = ColorMatrixColorFilter(filterMatrix)
                                        }
                                    }
                                    canvas.drawBitmap(baseBmp, 0f, 0f, paint)
                                    if (overlayView.hasEdits()) {
                                        overlayView.renderOntoBitmap(mutable)
                                    }
                                    val outFile = File(cacheDir, "fk_img_${System.currentTimeMillis()}.jpg")
                                    FileOutputStream(outFile).use { fos ->
                                        mutable.compress(Bitmap.CompressFormat.JPEG, quality, fos)
                                    }
                                    Uri.fromFile(outFile)
                                } else sourceUri
                            } else {
                                sourceUri
                            }
                        }
                    }
                }

                val exportedMime = when {
                    isPdf -> "application/pdf"
                    isVideo -> "video/mp4"
                    isGif && finalUri == sourceUri -> "image/gif"
                    else -> if (finalUri != sourceUri) "image/jpeg" else mimeType.ifEmpty { "image/jpeg" }
                }
                val resultKind = when {
                    isVideo -> "video"
                    exportedMime == "image/gif" -> "gif"
                    else -> experienceMediaKind.takeIf { it == "image" } ?: "image"
                }

                val result = Intent().apply {
                    putExtra("MEDIA_URI", finalUri.toString())
                    putExtra("CAPTION", caption)
                    putExtra("IS_HD", isHd)
                    putExtra("IS_MUTED", isMuted)
                    putExtra("MEDIA_MIME", exportedMime)
                    putExtra("EXPERIENCE_MEDIA_KIND", resultKind)
                    if (overlayJson.isNotEmpty()) {
                        putExtra("MEDIA_OVERLAY_JSON", overlayJson)
                    }
                }
                setResult(Activity.RESULT_OK, result)
                finish()
            } catch (e: Exception) {
                if (experienceMode) {
                    btnNext.isEnabled = true
                    flSendWrap.visibility = View.GONE
                    pbExport.visibility = View.GONE
                } else {
                    btnSend.isEnabled = true
                    btnSend.visibility = View.VISIBLE
                    pbExport.visibility = View.GONE
                }
                Toast.makeText(this@MediaPreviewActivity, "Export fehlgeschlagen: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun decodeScaledBitmap(uri: Uri, maxDim: Int): Bitmap? {
        return try {
            val optsBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, optsBounds) }
            val w = optsBounds.outWidth
            val h = optsBounds.outHeight
            if (w <= 0 || h <= 0) return null
            var inSample = 1
            while (max(w / inSample, h / inSample) > maxDim * 2) {
                inSample *= 2
            }
            val optsDecode = BitmapFactory.Options().apply { inSampleSize = inSample }
            val decoded = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, optsDecode) }
                ?: return null
            val scale = min(1f, maxDim.toFloat() / max(decoded.width, decoded.height).toFloat())
            val finalBmp = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).toInt().coerceAtLeast(1),
                    (decoded.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else decoded
            finalBmp
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveFileName(uri: Uri): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return c.getString(idx) ?: ""
                }
            }
        } catch (_: Exception) {}
        return uri.lastPathSegment?.substringAfterLast('/') ?: ""
    }

    private fun formatMsTenths(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val totalSec = clamped / 1000L
        val tenths = (clamped % 1000L) / 100L
        return String.format(java.util.Locale.GERMANY, "%02d:%02d.%d", totalSec / 60L, totalSec % 60L, tenths)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        super.onDestroy()
        loopRunnable?.let { loopHandler.removeCallbacks(it) }
        try { vvPreviewVideo.stopPlayback() } catch (_: Exception) {}
        try { pdfRenderer?.close() } catch (_: Exception) {}
        try { pdfPfd?.close() } catch (_: Exception) {}
        loadedImageBitmap?.recycle()
    }
}
