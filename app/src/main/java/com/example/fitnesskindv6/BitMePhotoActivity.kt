package com.example.fitnesskindv6

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File

class BitMePhotoActivity : AppCompatActivity() {

    private lateinit var ivPreview: ImageView
    private lateinit var tvInstruction: android.widget.TextView
    private lateinit var btnConfirm: Button
    private lateinit var btnShare: Button
    private lateinit var tvTitle: android.widget.TextView
    
    private var selectedImageBitmap: Bitmap? = null
    private var summaryUri: Uri? = null

    private val requestCameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            openCamera()
        }
    }

    private val takePictureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val imageBitmap = result.data?.extras?.get("data") as? Bitmap
            imageBitmap?.let {
                ivPreview.setImageBitmap(it)
                ivPreview.setColorFilter(0) // Remove tint
                tvInstruction.visibility = View.GONE
                selectedImageBitmap = it
                btnConfirm.visibility = View.VISIBLE
                btnConfirm.isEnabled = true
                btnConfirm.backgroundTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#A0A0A0"))
            }
        }
    }

    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val imageUri: Uri? = result.data?.data
            imageUri?.let {
                try {
                    val bitmap = if (android.os.Build.VERSION.SDK_INT >= 28) {
                        val source = android.graphics.ImageDecoder.createSource(contentResolver, it)
                        android.graphics.ImageDecoder.decodeBitmap(source)
                    } else {
                        MediaStore.Images.Media.getBitmap(contentResolver, it)
                    }
                    ivPreview.setImageBitmap(bitmap)
                    ivPreview.setColorFilter(0)
                    tvInstruction.visibility = View.GONE
                    selectedImageBitmap = bitmap
                    btnConfirm.visibility = View.VISIBLE
                    btnConfirm.isEnabled = true
                    btnConfirm.backgroundTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#A0A0A0"))
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_bitme_photo)

        ivPreview = findViewById(R.id.ivPreview)
        tvInstruction = findViewById(R.id.tvInstruction)
        btnConfirm = findViewById(R.id.btnConfirm)
        btnShare = findViewById(R.id.btnShare)
        tvTitle = findViewById(R.id.tvTitle)
        
        btnConfirm.isEnabled = false // Initially disabled
        
        val summaryUriString = intent.getStringExtra("EXTRA_SUMMARY_URI")
        if (summaryUriString != null) {
            summaryUri = Uri.parse(summaryUriString)
            displaySummary(summaryUri!!)
        }

        val btnBack = findViewById<ImageButton>(R.id.btnBack)
        val btnCamera = findViewById<Button>(R.id.btnCamera)
        val btnGallery = findViewById<Button>(R.id.btnGallery)

        btnBack.setOnClickListener { finish() }

        btnCamera.setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                openCamera()
            } else {
                requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }

        btnGallery.setOnClickListener {
            openGallery()
        }

        btnConfirm.setOnClickListener {
            selectedImageBitmap?.let { bitmap ->
                val uri = saveBitmapToCache(bitmap)
                val intent = Intent(this, BitMeChatAssistantActivity::class.java)
                intent.putExtra("EXTRA_PHOTO_URI", uri.toString())
                startActivity(intent)
                finish()
            }
        }
        
        updatePermissionBorders()
    }

    private fun displaySummary(uri: Uri) {
        ivPreview.setImageURI(uri)
        ivPreview.setColorFilter(0)
        ivPreview.scaleType = ImageView.ScaleType.FIT_CENTER
        tvInstruction.visibility = View.VISIBLE
        tvInstruction.text = "Deine BitME Zusammenfassung wurde erstellt!"
        tvTitle.text = "Zusammenfassung bereit"
        
        btnConfirm.visibility = View.VISIBLE
        btnConfirm.isEnabled = true
        btnConfirm.text = "ABSCHLIESSEN"
        btnConfirm.backgroundTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.parseColor("#FF0000"))
        
        btnShare.visibility = View.VISIBLE
        btnShare.setOnClickListener {
            shareSummary(uri)
        }

        // Wenn wir eine Zusammenfassung haben, ändert der Bestätigen-Button sein Verhalten
        btnConfirm.setOnClickListener {
            Toast.makeText(this, "Konfiguration finalisiert!", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun shareSummary(uri: Uri) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, "BitME Steckbrief teilen"))
    }

    private fun updatePermissionBorders() {
        val btnCamera = findViewById<com.google.android.material.button.MaterialButton>(R.id.btnCamera)
        val btnGallery = findViewById<com.google.android.material.button.MaterialButton>(R.id.btnGallery)

        val hasCamera = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        btnCamera.strokeColor = android.content.res.ColorStateList.valueOf(
            if (hasCamera) android.graphics.Color.GREEN else android.graphics.Color.RED
        )

        val galleryPermission = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        val hasGallery = ContextCompat.checkSelfPermission(this, galleryPermission) == PackageManager.PERMISSION_GRANTED
        btnGallery.strokeColor = android.content.res.ColorStateList.valueOf(
            if (hasGallery) android.graphics.Color.GREEN else android.graphics.Color.RED
        )
    }

    override fun onResume() {
        super.onResume()
        updatePermissionBorders()
    }

    private fun saveBitmapToCache(bitmap: Bitmap): Uri {
        val file = File(cacheDir, "selected_bitme_photo.jpg")
        val fileOutputStream = java.io.FileOutputStream(file)
        bitmap.compress(Bitmap.CompressFormat.JPEG, 95, fileOutputStream)
        fileOutputStream.flush()
        fileOutputStream.close()
        return FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
    }

    private fun openCamera() {
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        takePictureLauncher.launch(intent)
    }

    private fun openGallery() {
        val intent = Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
        pickImageLauncher.launch(intent)
    }
}
