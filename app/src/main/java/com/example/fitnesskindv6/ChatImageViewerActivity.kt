package com.example.fitnesskindv6

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min

class ChatImageViewerActivity : AppCompatActivity() {

    private var pdfPfd: ParcelFileDescriptor? = null
    private var pdfRenderer: PdfRenderer? = null
    private var pdfPageIndex = 0
    private var pdfPageCount = 0
    private var currentPdfBitmap: Bitmap? = null

    private lateinit var ivPdfPage: ImageView
    private lateinit var pbPdf: ProgressBar
    private lateinit var llPdfControls: LinearLayout
    private lateinit var tvPdfPage: TextView
    private lateinit var viewerOverlay: MediaOverlayView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_chat_image_viewer)

        val imageUris = intent.getParcelableArrayListExtra<Uri>("imageUris") ?: emptyList<Uri>()
        val mediaUrls = intent.getStringArrayListExtra("mediaUrls") ?: emptyList<String>()
        val overlayJson = intent.getStringExtra("mediaOverlayJson") ?: ""
        val mediaMime = intent.getStringExtra("mediaMime") ?: ""

        viewerOverlay = findViewById(R.id.viewerOverlayView)
        ivPdfPage = findViewById(R.id.ivViewerPdfPage)
        pbPdf = findViewById(R.id.pbViewerPdf)
        llPdfControls = findViewById(R.id.llViewerPdfControls)
        tvPdfPage = findViewById(R.id.tvViewerPdfPage)

        if (overlayJson.isNotEmpty()) {
            viewerOverlay.visibility = View.VISIBLE
            viewerOverlay.isEnabled = false
            viewerOverlay.loadFromJson(overlayJson)
        }

        findViewById<ImageButton>(R.id.btnBackViewer).setOnClickListener { finish() }

        val firstUrl = mediaUrls.firstOrNull() ?: ""
        val isPdf = mediaMime == "application/pdf" || firstUrl.contains(".pdf", true)
        val isVideo = !isPdf && (mediaMime.startsWith("video/") ||
                firstUrl.contains(".mp4", true) || firstUrl.contains(".mov", true) || firstUrl.contains(".webm", true))

        findViewById<TextView>(R.id.tvViewerTime).text =
            "Erhalten am " + SimpleDateFormat("dd.MM.yyyy, HH:mm", Locale.GERMANY).format(Date())
        findViewById<Button>(R.id.btnViewerDownload).setOnClickListener {
            if (firstUrl.isNotEmpty()) {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(firstUrl)))
                } catch (_: Exception) {}
            }
        }
        findViewById<Button>(R.id.btnViewerInfo).setOnClickListener {
            val label = when {
                isPdf -> if (pdfPageCount > 0) "PDF-Dokument ($pdfPageCount Seiten)" else "PDF-Dokument"
                isVideo -> "Video"
                else -> "Bild"
            }
            Toast.makeText(this, label, Toast.LENGTH_SHORT).show()
        }
        findViewById<ImageButton>(R.id.btnViewerSend).setOnClickListener { finish() }

        val rv = findViewById<RecyclerView>(R.id.rvImageViewer)

        if (isPdf && firstUrl.isNotEmpty()) {
            rv.visibility = View.GONE
            openPdfInApp(firstUrl)
            return
        }

        rv.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        val combined = mutableListOf<Any>()
        combined.addAll(imageUris)
        combined.addAll(mediaUrls)
        rv.adapter = ViewerAdapter(combined)
        PagerSnapHelper().attachToRecyclerView(rv)
    }

    private fun openPdfInApp(urlOrUri: String) {
        ivPdfPage.visibility = View.VISIBLE
        pbPdf.visibility = View.VISIBLE

        findViewById<View>(R.id.btnViewerPdfPrev).setOnClickListener {
            if (pdfPageIndex > 0) renderPdfPage(pdfPageIndex - 1)
        }
        findViewById<View>(R.id.btnViewerPdfNext).setOnClickListener {
            if (pdfPageIndex < pdfPageCount - 1) renderPdfPage(pdfPageIndex + 1)
        }

        lifecycleScope.launch {
            try {
                val pfd: ParcelFileDescriptor? = withContext(Dispatchers.IO) {
                    if (urlOrUri.startsWith("content://") || urlOrUri.startsWith("file://")) {
                        contentResolver.openFileDescriptor(Uri.parse(urlOrUri), "r")
                    } else {
                        val cacheFile = File(cacheDir, "viewer_pdf_${urlOrUri.hashCode()}.pdf")
                        if (!cacheFile.exists() || cacheFile.length() == 0L) {
                            URL(urlOrUri).openStream().use { input ->
                                FileOutputStream(cacheFile).use { output ->
                                    input.copyTo(output)
                                }
                            }
                        }
                        ParcelFileDescriptor.open(cacheFile, ParcelFileDescriptor.MODE_READ_ONLY)
                    }
                }

                if (pfd == null) {
                    pbPdf.visibility = View.GONE
                    Toast.makeText(this@ChatImageViewerActivity, "PDF konnte nicht geladen werden", Toast.LENGTH_SHORT).show()
                    return@launch
                }

                pdfPfd = pfd
                pdfRenderer = PdfRenderer(pfd)
                pdfPageCount = pdfRenderer?.pageCount ?: 0
                pbPdf.visibility = View.GONE
                if (pdfPageCount > 0) {
                    llPdfControls.visibility = View.VISIBLE
                    renderPdfPage(0)
                } else {
                    Toast.makeText(this@ChatImageViewerActivity, "PDF enthält keine Seiten", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                pbPdf.visibility = View.GONE
                Toast.makeText(this@ChatImageViewerActivity, "PDF-Fehler: ${e.message}", Toast.LENGTH_SHORT).show()
            }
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

        currentPdfBitmap?.recycle()
        currentPdfBitmap = bmp
        ivPdfPage.setImageBitmap(bmp)
        ivPdfPage.post {
            val vw = viewerOverlay.width.toFloat()
            val vh = viewerOverlay.height.toFloat()
            if (vw > 0f && vh > 0f) {
                val scale = min(vw / bmp.width.toFloat(), vh / bmp.height.toFloat())
                val dw = bmp.width * scale
                val dh = bmp.height * scale
                val left = (vw - dw) / 2f
                val top = (vh - dh) / 2f
                viewerOverlay.setMediaBounds(left, top, left + dw, top + dh)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try { pdfRenderer?.close() } catch (_: Exception) {}
        try { pdfPfd?.close() } catch (_: Exception) {}
        currentPdfBitmap?.recycle()
    }

    inner class ViewerAdapter(private val items: List<Any>) : RecyclerView.Adapter<ViewerAdapter.ViewHolder>() {
        inner class ViewHolder(val iv: ImageView) : RecyclerView.ViewHolder(iv)
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_viewer_image, parent, false) as ImageView
            return ViewHolder(view)
        }
        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = items[position]
            val url = item.toString()
            if (url.contains(".mp4", true) || url.contains(".mov", true) || url.contains(".webm", true)) {
                Glide.with(holder.iv.context).load(item)
                    .placeholder(R.drawable.ic_play_arrow)
                    .error(R.drawable.ic_play_arrow)
                    .into(holder.iv)
                holder.iv.setOnClickListener {
                    val ctx = holder.iv.context
                    val videoView = android.widget.VideoView(ctx)
                    val controller = android.widget.MediaController(ctx)
                    controller.setAnchorView(videoView)
                    videoView.setMediaController(controller)
                    videoView.setVideoURI(Uri.parse(url))
                    val dialog = android.app.AlertDialog.Builder(ctx)
                        .setView(videoView)
                        .setPositiveButton("Schliessen") { d, _ -> videoView.stopPlayback(); d.dismiss() }
                        .create()
                    dialog.show()
                    videoView.setOnPreparedListener { it.start() }
                }
                Toast.makeText(holder.iv.context, "Tippen zum Abspielen", Toast.LENGTH_SHORT).show()
            } else {
                Glide.with(holder.iv.context).load(item).into(holder.iv)
            }
        }
        override fun getItemCount() = items.size
    }
}
