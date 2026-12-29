package com.example.fitnesskindv6

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.Button
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.NotFoundException
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.EnumMap
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicBoolean

class TrainerSupportQrScannerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_STUDIO_NAME = "studio_name"
        private const val SCAN_INTERVAL_MS = 350L
    }

    private lateinit var textureView: TextureView
    private lateinit var tvStatus: TextView
    private lateinit var tvHint: TextView
    private lateinit var tvStudio: TextView
    private lateinit var pbSending: ProgressBar
    private lateinit var btnTorch: Button
    private lateinit var btnPermissionAction: Button
    private lateinit var vScanLine: View
    private lateinit var cardViewfinder: View

    private val firestore = FirebaseFirestore.getInstance()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var bgThread: HandlerThread? = null
    private var bgHandler: Handler? = null

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var previewRequestBuilder: CaptureRequest.Builder? = null
    private var activeCameraId: String? = null
    private var hasFlash = false
    private var torchEnabled = false

    private var scanLineAnimator: ObjectAnimator? = null
    private val isProcessingScan = AtomicBoolean(false)
    private var isDecodingFrame = false
    private var isScannerActive = false
    private var studioName: String = "Studio"

    private val qrReader = QRCodeReader()
    private val decodeHints = EnumMap<DecodeHintType, Any>(DecodeHintType::class.java).apply {
        put(DecodeHintType.TRY_HARDER, true)
    }

    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                btnPermissionAction.visibility = View.GONE
                tvStatus.text = "Scanne den QR-Code am Gerät oder Bereich, damit unser Trainer sofort weiß, wo du bist."
                tryOpenCameraIfReady()
            } else {
                showPermissionMissingUi()
            }
        }

    private fun scheduleNextDecode() {
        if (isScannerActive && !isProcessingScan.get()) {
            mainHandler.postDelayed(decodeRunnable, SCAN_INTERVAL_MS)
        }
    }

    private val decodeRunnable: Runnable = Runnable {
        if (!isScannerActive || isProcessingScan.get() || isDecodingFrame) {
            scheduleNextDecode()
            return@Runnable
        }
        if (!textureView.isAvailable || textureView.width <= 0 || textureView.height <= 0) {
            scheduleNextDecode()
            return@Runnable
        }
        val scaleW = 480
        val scaleH = (textureView.height.toFloat() * scaleW / textureView.width.coerceAtLeast(1))
            .toInt().coerceIn(240, 960)
        val bmp: Bitmap? = try {
            textureView.getBitmap(scaleW, scaleH)
        } catch (_: Exception) {
            null
        }
        if (bmp != null) {
            isDecodingFrame = true
            bgHandler?.post {
                val decoded = decodeBitmapQr(bmp)
                bmp.recycle()
                mainHandler.post {
                    isDecodingFrame = false
                    if (decoded != null && isScannerActive && isProcessingScan.compareAndSet(false, true)) {
                        onQrScanned(decoded)
                    } else {
                        scheduleNextDecode()
                    }
                }
            }
        } else {
            scheduleNextDecode()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_trainer_support_qr_scanner)

        studioName = intent.getStringExtra(EXTRA_STUDIO_NAME)?.trim().takeUnless { it.isNullOrBlank() } ?: "Studio"

        textureView = findViewById(R.id.tvQrCameraPreview)
        tvStatus = findViewById(R.id.tvQrScannerStatus)
        tvHint = findViewById(R.id.tvQrScannerHint)
        tvStudio = findViewById(R.id.tvQrScannerStudio)
        pbSending = findViewById(R.id.pbQrSending)
        btnTorch = findViewById(R.id.btnQrScannerTorch)
        btnPermissionAction = findViewById(R.id.btnQrPermissionAction)
        vScanLine = findViewById(R.id.vQrScanLine)
        cardViewfinder = findViewById(R.id.cardQrViewfinder)

        tvStudio.text = "Eingecheckt · $studioName"

        findViewById<ImageButton>(R.id.btnQrScannerClose).setOnClickListener { finish() }
        btnTorch.setOnClickListener { toggleTorch() }
        btnPermissionAction.setOnClickListener {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
            startActivity(intent)
        }

        textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                tryOpenCameraIfReady()
            }
            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {}
            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                closeCamera()
                return true
            }
            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
        }

        startScanLineAnimation()
    }

    override fun onResume() {
        super.onResume()
        startBackgroundThread()
        isScannerActive = true
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            btnPermissionAction.visibility = View.GONE
            tryOpenCameraIfReady()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onPause() {
        isScannerActive = false
        mainHandler.removeCallbacks(decodeRunnable)
        closeCamera()
        stopBackgroundThread()
        super.onPause()
    }

    override fun onDestroy() {
        scanLineAnimator?.cancel()
        scanLineAnimator = null
        super.onDestroy()
    }

    private fun startScanLineAnimation() {
        cardViewfinder.post {
            val maxDist = (cardViewfinder.height - 52).coerceAtLeast(80).toFloat()
            scanLineAnimator?.cancel()
            scanLineAnimator = ObjectAnimator.ofFloat(vScanLine, "translationY", 0f, maxDist).apply {
                duration = 1700L
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                start()
            }
        }
    }

    private fun showPermissionMissingUi() {
        tvStatus.text = "Kamera-Zugriff wird benötigt, um den Standort-QR-Code zu scannen."
        tvHint.text = "Bitte erlaube den Kamera-Zugriff in den App-Einstellungen und kehre danach hierher zurück."
        btnPermissionAction.visibility = View.VISIBLE
        btnTorch.isEnabled = false
    }

    private fun startBackgroundThread() {
        if (bgThread != null) return
        bgThread = HandlerThread("TrainerQrScannerBg").also { it.start() }
        bgHandler = Handler(bgThread!!.looper)
    }

    private fun stopBackgroundThread() {
        bgThread?.quitSafely()
        try {
            bgThread?.join(500L)
        } catch (_: InterruptedException) {}
        bgThread = null
        bgHandler = null
    }

    @SuppressLint("MissingPermission")
    private fun tryOpenCameraIfReady() {
        if (!isScannerActive || !textureView.isAvailable || cameraDevice != null) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return

        val manager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        try {
            val selectedId = manager.cameraIdList.firstOrNull { id ->
                val chars = manager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: manager.cameraIdList.firstOrNull()

            if (selectedId == null) {
                tvStatus.text = "Keine Kamera auf diesem Gerät verfügbar."
                tvHint.text = "Bitte nutze ein Gerät mit Kamera, um den Geräte-QR-Code zu scannen."
                return
            }

            activeCameraId = selectedId
            val chars = manager.getCameraCharacteristics(selectedId)
            hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            btnTorch.visibility = if (hasFlash) View.VISIBLE else View.GONE

            manager.openCamera(selectedId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    if (!isScannerActive) {
                        camera.close()
                        return
                    }
                    cameraDevice = camera
                    startCameraPreview(camera)
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    cameraDevice = null
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    cameraDevice = null
                    runOnUiThread {
                        tvStatus.text = "Kamera konnte nicht gestartet werden (Code $error)."
                        tvHint.text = "Bitte schließe andere Kamera-Apps und versuche es erneut."
                    }
                }
            }, bgHandler)
        } catch (e: Exception) {
            tvStatus.text = "Kamera-Fehler: ${e.localizedMessage ?: "Unbekannt"}"
            tvHint.text = "Bitte prüfe die Kamera-Berechtigung in den Android-Einstellungen."
        }
    }

    @Suppress("DEPRECATION")
    private fun startCameraPreview(camera: CameraDevice) {
        val surfaceTexture = textureView.surfaceTexture ?: return
        val previewW = textureView.width.coerceAtLeast(640)
        val previewH = textureView.height.coerceAtLeast(480)
        surfaceTexture.setDefaultBufferSize(previewW, previewH)
        val surface = Surface(surfaceTexture)
        try {
            val builder = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(surface)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                if (torchEnabled && hasFlash) {
                    set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_TORCH)
                }
            }
            previewRequestBuilder = builder
            camera.createCaptureSession(
                listOf(surface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        if (cameraDevice == null || !isScannerActive) return
                        captureSession = session
                        try {
                            session.setRepeatingRequest(builder.build(), null, bgHandler)
                            mainHandler.removeCallbacks(decodeRunnable)
                            mainHandler.postDelayed(decodeRunnable, 500L)
                        } catch (_: Exception) {}
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        runOnUiThread {
                            tvStatus.text = "Kamera-Vorschau konnte nicht gestartet werden."
                        }
                    }
                },
                bgHandler
            )
        } catch (_: Exception) {}
    }

    private fun toggleTorch() {
        if (!hasFlash) return
        val session = captureSession ?: return
        val builder = previewRequestBuilder ?: return
        torchEnabled = !torchEnabled
        try {
            builder.set(
                CaptureRequest.FLASH_MODE,
                if (torchEnabled) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF
            )
            session.setRepeatingRequest(builder.build(), null, bgHandler)
            btnTorch.text = if (torchEnabled) "Licht aus" else "Licht"
        } catch (_: Exception) {}
    }

    private fun closeCamera() {
        try {
            captureSession?.close()
        } catch (_: Exception) {}
        captureSession = null
        try {
            cameraDevice?.close()
        } catch (_: Exception) {}
        cameraDevice = null
        previewRequestBuilder = null
    }

    private fun decodeBitmapQr(bitmap: Bitmap): String? {
        return try {
            val w = bitmap.width
            val h = bitmap.height
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            val source = RGBLuminanceSource(w, h, pixels)
            val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
            val result = qrReader.decode(binaryBitmap, decodeHints)
            qrReader.reset()
            result?.text?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: NotFoundException) {
            qrReader.reset()
            null
        } catch (_: Exception) {
            qrReader.reset()
            null
        }
    }

    private data class ParsedStationQr(
        val studio: String,
        val area: String,
        val station: String,
        val raw: String
    ) {
        fun formattedLocation(): String {
            return listOf(area, station)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString(" · ")
                .ifBlank { raw.take(80) }
        }
    }

    private fun parseStationQr(rawCode: String): ParsedStationQr {
        val clean = rawCode.trim()
        // 1. JSON format: {"studio":"...","area":"...","station":"...","device":"..."}
        if (clean.startsWith("{") && clean.endsWith("}")) {
            try {
                val obj = JSONObject(clean)
                val studio = obj.optString("studio").trim().ifBlank { studioName }
                val area = obj.optString("area", obj.optString("bereich", "")).trim()
                val station = obj.optString("station", obj.optString("device", obj.optString("geraet", obj.optString("label", "")))).trim()
                if (area.isNotEmpty() || station.isNotEmpty()) {
                    return ParsedStationQr(studio, area, station, clean)
                }
            } catch (_: Exception) {}
        }
        // 2. URI format: fitnesskind://support?studio=...&area=...&station=...
        if (clean.startsWith("fitnesskind://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)) {
            try {
                val uri = Uri.parse(clean)
                val studio = (uri.getQueryParameter("studio") ?: "").trim().ifBlank { studioName }
                val area = (uri.getQueryParameter("area") ?: uri.getQueryParameter("bereich") ?: "").trim()
                val station = (uri.getQueryParameter("station")
                    ?: uri.getQueryParameter("device")
                    ?: uri.getQueryParameter("geraet")
                    ?: uri.getQueryParameter("code")
                    ?: "").trim()
                if (area.isNotEmpty() || station.isNotEmpty()) {
                    return ParsedStationQr(studio, area, station, clean)
                }
            } catch (_: Exception) {}
        }
        // 3. Pipe format: FK-STATION|Studio|Bereich|Gerät
        if (clean.startsWith("FK-STATION|", ignoreCase = true) || clean.contains("|")) {
            val parts = clean.split("|").map { it.trim() }
            if (parts.size >= 4 && parts[0].equals("FK-STATION", ignoreCase = true)) {
                return ParsedStationQr(parts[1].ifBlank { studioName }, parts[2], parts[3], clean)
            } else if (parts.size >= 2) {
                return ParsedStationQr(studioName, parts[0], parts.drop(1).joinToString(" "), clean)
            }
        }
        // 4. Plain text fallback (e.g. "Beinpresse #4 - Kraftbereich")
        return ParsedStationQr(studioName, "", clean.take(100), clean)
    }

    private fun vibrateSuccess() {
        try {
            val vib = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
            vib.vibrate(VibrationEffect.createOneShot(90L, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) {}
    }

    private fun onQrScanned(rawCode: String) {
        vibrateSuccess()
        mainHandler.removeCallbacks(decodeRunnable)
        pbSending.visibility = View.VISIBLE
        tvStatus.text = "QR-Code erkannt – Trainer wird informiert..."
        tvHint.text = rawCode.take(120)

        val parsed = parseStationQr(rawCode)
        val locationLabel = parsed.formattedLocation()
        val authUid = FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
        val sp = getSharedPreferences("user_data", Context.MODE_PRIVATE)
        val uid = authUid.ifBlank { sp.getString("uid", "").orEmpty() }

        if (uid.isBlank()) {
            pbSending.visibility = View.GONE
            showRetryDialog(
                "Nicht angemeldet",
                "Bitte melde dich erneut an, damit dein Trainer-Ruf deinem Konto zugeordnet werden kann.",
                rawCode
            )
            return
        }

        val fullName = listOf(
            sp.getString("firstName", "").orEmpty().trim(),
            sp.getString("lastName", "").orEmpty().trim()
        ).filter { it.isNotEmpty() }.joinToString(" ")
            .ifBlank { sp.getString("view_username", "").orEmpty() }
            .ifBlank { sp.getString("username", "Mitglied").orEmpty() }
            .ifBlank { "Mitglied" }
        val username = sp.getString("view_username", sp.getString("username", "")).orEmpty().take(64)
        val avatar = sp.getString("profilePicUrl", "default").orEmpty().ifBlank { "default" }

        val now = System.currentTimeMillis()
        val ticketId = SupportTicket.generateTicketId(now)
        val ticketNumber = SupportTicket.generateTicketNumber(now)
        val messageText = "Trainer-Ruf per QR-Scan!\nStandort: $locationLabel\nStudio: ${parsed.studio}\nQR-Code: ${parsed.raw.take(180)}"

        // Strikte Einhaltung der Firestore-Regeln (isValidSupportTicket + isValidCustomerSupportTicketCreate)
        val ticketPayload = hashMapOf<String, Any>(
            "ticketId" to ticketId,
            "ticketNumber" to ticketNumber,
            "customerUid" to uid,
            "uid" to uid,
            "customerName" to fullName.take(120),
            "customerUsername" to username,
            "customerAvatar" to avatar,
            "chatId" to ticketId,
            "medium" to "app_chat",
            "channel" to "app_chat",
            "lastMedium" to "app_chat",
            "category" to "trainer_ruf",
            "source" to "trainer_qr_ruf",
            "studio" to parsed.studio.take(120),
            "subject" to "Trainer-Ruf: $locationLabel".take(160),
            "status" to SupportTicket.STATUS_OPEN,
            "lastMessage" to messageText.take(500),
            "lastMessageText" to messageText.take(500),
            "lastMessageSender" to fullName.take(120),
            "lastMessageSenderUid" to uid,
            "lastMessageTimestamp" to now,
            "messageCount" to 1,
            "unreadCount" to 1,
            "unreadByAdmin" to 1,
            "unreadByCustomer" to 0,
            "createdAt" to now,
            "updatedAt" to now,
            "lastActivityAt" to now,
            "autoClosed" to false,
            "botPaused" to false,
            "archived" to false
        )

        firestore.collection(SupportTicket.COLLECTION)
            .document(ticketId)
            .set(ticketPayload)
            .addOnSuccessListener {
                // Initiale Kunden-Nachricht im Ticket-Verlauf ablegen (best-effort)
                val msgPayload = hashMapOf<String, Any>(
                    "senderUid" to uid,
                    "senderName" to fullName.take(120),
                    "senderRole" to "customer",
                    "text" to messageText.take(2000),
                    "timestamp" to now,
                    "internalOnly" to false
                )
                firestore.collection(SupportTicket.COLLECTION)
                    .document(ticketId)
                    .collection("messages")
                    .add(msgPayload)

                pbSending.visibility = View.GONE
                showSuccessDialog(ticketNumber, parsed.studio, locationLabel, now)
            }
            .addOnFailureListener { err ->
                pbSending.visibility = View.GONE
                showRetryDialog(
                    "Trainer-Ruf fehlgeschlagen",
                    "Der Ruf konnte nicht an das Studio gesendet werden.\nUrsache: ${err.localizedMessage ?: "Keine Verbindung"}\nBitte prüfe deine Internetverbindung und scanne erneut.",
                    rawCode
                )
            }
    }

    private fun showSuccessDialog(ticketNumber: String, studio: String, location: String, ts: Long) {
        if (isFinishing || isDestroyed) return
        val sdf = SimpleDateFormat("HH:mm:ss", Locale.GERMANY).apply {
            timeZone = TimeZone.getTimeZone("Europe/Berlin")
        }
        val timeText = "${sdf.format(Date(ts))} Uhr (MEZ)"
        AlertDialog.Builder(this)
            .setTitle("Trainer wurde angekingelt")
            .setMessage(
                "Unser Team sieht deinen genauen Standort sofort:\n\n" +
                    "Standort: $location\n" +
                    "Studio: $studio\n" +
                    "Ticket: $ticketNumber\n" +
                    "Uhrzeit: $timeText\n\n" +
                    "Bitte bleib kurz an dieser Stelle."
            )
            .setCancelable(false)
            .setPositiveButton("Verstanden") { _, _ -> finish() }
            .show()
    }

    private fun showRetryDialog(title: String, message: String, rawCode: String) {
        if (isFinishing || isDestroyed) return
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("Erneut senden") { _, _ ->
                onQrScanned(rawCode)
            }
            .setNegativeButton("Neu scannen") { _, _ ->
                isProcessingScan.set(false)
                tvStatus.text = "Scanne den QR-Code am Gerät oder Bereich, damit unser Trainer sofort weiß, wo du bist."
                tvHint.text = "Beim Scannen wird dein genauer Standort direkt an das Studio-Team gesendet."
                mainHandler.postDelayed(decodeRunnable, SCAN_INTERVAL_MS)
            }
            .setNeutralButton("Schließen") { _, _ -> finish() }
            .show()
    }
}
