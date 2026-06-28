package com.example.fitnesskindv6

import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import com.google.firebase.storage.storage
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

class ImageBottomSheet : BottomSheetDialogFragment() {

    private lateinit var ivFullProfilePic: ImageView
    private val db by lazy { AppDatabase.getDatabase(requireContext()) }
    private val firestore = Firebase.firestore
    private val storage = Firebase.storage

    private val pickMedia = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            uploadNewProfilePic(uri)
        }
    }

    private fun uploadNewProfilePic(uri: Uri) {
        lifecycleScope.launch {
            val user = db.userDao().getCurrentUser()
            if (user == null) {
                Toast.makeText(context, "Kein aktives Profil gefunden", Toast.LENGTH_SHORT).show()
                return@launch
            }

            val username = user.username
            val storageRef = storage.reference.child("profile_pics/$username.jpg")

            Toast.makeText(context, "Bild wird hochgeladen...", Toast.LENGTH_SHORT).show()

            storageRef.putFile(uri)
                .addOnSuccessListener {
                    storageRef.downloadUrl.addOnSuccessListener { downloadUri ->
                        updateUserProfiles(user, downloadUri.toString())
                    }
                }
                .addOnFailureListener { e ->
                    Log.e("ImageSheet", "Upload failed", e)
                    Toast.makeText(context, "Upload fehlgeschlagen: ${e.message}", Toast.LENGTH_SHORT).show()
                }
        }
    }

    private fun updateUserProfiles(user: User, imageUrl: String) {
        lifecycleScope.launch {
            // 1. Lokal in Room Datenbank aktualisieren
            val updatedUser = user.copy(profileImageUri = imageUrl)
            db.userDao().updateUser(updatedUser)

            // 2. Online in Firestore aktualisieren
            firestore.collection("users").document(user.username)
                .update("profilePicUrl", imageUrl)
                .addOnSuccessListener {
                    // 3. In SharedPreferences speichern
                    val sharedPref = requireActivity().getSharedPreferences("user_data", 0)
                    sharedPref.edit().putString("profile_image_uri", imageUrl).apply()

                    // UI aktualisieren
                    Glide.with(this@ImageBottomSheet)
                        .load(imageUrl)
                        .placeholder(R.drawable.ic_person)
                        .into(ivFullProfilePic)

                    parentFragmentManager.setFragmentResult("profile_updated", Bundle())
                    Toast.makeText(context, "Profilbild erfolgreich geändert!", Toast.LENGTH_SHORT).show()
                }
                .addOnFailureListener { e ->
                    Log.e("ImageSheet", "Firestore update failed", e)
                    Toast.makeText(context, "Fehler beim Synchronisieren: ${e.message}", Toast.LENGTH_SHORT).show()
                }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.bottom_profile_image, container, false)

        ivFullProfilePic = view.findViewById(R.id.ivFullProfilePic)
        val btnEdit = view.findViewById<Button>(R.id.btnEditProfilePic)
        val btnClose = view.findViewById<Button>(R.id.btnCloseImageSheet)

        // Aktuelles Bild laden
        lifecycleScope.launch {
            val user = db.userDao().getCurrentUser()
            val imageSource = user?.profileImageUri ?: "default"
            
            Glide.with(this@ImageBottomSheet)
                .load(if (imageSource == "default") R.drawable.ic_person else imageSource)
                .placeholder(R.drawable.ic_person)
                .into(ivFullProfilePic)
        }

        btnEdit.setOnClickListener {
            pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }

        btnClose.setOnClickListener {
            dismiss()
        }

        return view
    }
}
