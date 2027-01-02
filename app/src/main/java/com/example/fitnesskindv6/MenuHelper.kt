package com.example.fitnesskindv6

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.gms.location.LocationServices
import com.google.firebase.Firebase
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.firestore
import com.google.firebase.storage.storage
import com.google.gson.Gson
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object MenuHelper {

    const val MAX_BIO_LENGTH = 160

    fun saveUserBio(
        activity: AppCompatActivity,
        rawBio: String,
        onResult: (Boolean, String) -> Unit = { _, _ -> }
    ) {
        val text = rawBio.trim().take(MAX_BIO_LENGTH)
        persistSteckbriefFields(
            activity = activity,
            bioText = text,
            toastMsg = "Biografie gespeichert",
            onResult = { ok -> onResult(ok, text) }
        )
    }

    private fun persistSteckbriefFields(
        activity: AppCompatActivity,
        bioText: String,
        insta: String? = null,
        tiktok: String? = null,
        xPlat: String? = null,
        toastMsg: String,
        onResult: (Boolean) -> Unit
    ) {
        val cleanBio = bioText.trim().take(MAX_BIO_LENGTH)
        val sharedPref = activity.getSharedPreferences("user_data", Context.MODE_PRIVATE)
        sharedPref.edit().putString("steckbrief", cleanBio).apply()
        val db = AppDatabase.getDatabase(activity)

        activity.lifecycleScope.launch {
            val user = findCurrentUser(activity, db)
            if (user != null) {
                val updatedUser = user.copy(
                    bio = cleanBio,
                    instagram = insta ?: user.instagram,
                    tiktok = tiktok ?: user.tiktok,
                    xPlatform = xPlat ?: user.xPlatform
                )
                db.userDao().updateUser(updatedUser)

                if (user.uid.isNotBlank()) {
                    val updates = hashMapOf<String, Any>("bio" to cleanBio)
                    if (insta != null) updates["instagram"] = insta
                    if (tiktok != null) updates["tiktok"] = tiktok
                    if (xPlat != null) updates["xPlatform"] = xPlat
                    Firebase.firestore.collection("users").document(user.uid)
                        .update(updates)
                        .addOnFailureListener { e ->
                            Log.e("MenuHelper", "Steckbrief Firestore sync failed", e)
                        }
                }

                Toast.makeText(activity, toastMsg, Toast.LENGTH_SHORT).show()
                activity.supportFragmentManager.setFragmentResult("profile_updated", Bundle())
                onResult(true)
            } else {
                Toast.makeText(activity, "Fehler beim Speichern", Toast.LENGTH_SHORT).show()
                onResult(false)
            }
        }
    }

    fun showSteckbriefMenu(activity: AppCompatActivity) {
        val db = AppDatabase.getDatabase(activity)
        MenuFactory.createStandardMenu(activity, R.layout.bottom_sheet_steckbrief) { view, dialog ->
            val etSteckbrief = view.findViewById<EditText>(R.id.etSteckbrief)
            val tvSteckbriefCharCount = view.findViewById<TextView>(R.id.tvSteckbriefCharCount)
            val etInstagram = view.findViewById<EditText>(R.id.etInstagram)
            val etTikTok = view.findViewById<EditText>(R.id.etTikTok)
            val etX = view.findViewById<EditText>(R.id.etXPlatform)
            val btnSave = view.findViewById<Button>(R.id.btnSaveSteckbrief)
            val btnClose = view.findViewById<ImageButton>(R.id.btnCloseSteckbriefSheet)

            fun resolveSheetColor(attrRes: Int, fallback: Int): Int {
                val tv = TypedValue()
                return if (activity.theme.resolveAttribute(attrRes, tv, true)) tv.data else fallback
            }

            fun updateBioCounter(length: Int) {
                tvSteckbriefCharCount.text = "$length / $MAX_BIO_LENGTH Zeichen"
                val color = if (length >= MAX_BIO_LENGTH) {
                    resolveSheetColor(R.attr.selected_red, Color.parseColor("#CC0000"))
                } else {
                    resolveSheetColor(R.attr.text_secondary, Color.GRAY)
                }
                tvSteckbriefCharCount.setTextColor(color)
            }

            val sharedPref = activity.getSharedPreferences("user_data", Context.MODE_PRIVATE)
            val initialBio = sharedPref.getString("steckbrief", "").orEmpty().take(MAX_BIO_LENGTH)
            etSteckbrief.setText(initialBio)
            updateBioCounter(initialBio.length)

            etSteckbrief.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    updateBioCounter(s?.length ?: 0)
                }
            })

            activity.lifecycleScope.launch {
                val user = findCurrentUser(activity, db)
                if (user != null) {
                    if (initialBio.isBlank() && !user.bio.isNullOrBlank()) {
                        etSteckbrief.setText(user.bio.take(MAX_BIO_LENGTH))
                    }
                    etInstagram.setText(user.instagram)
                    etTikTok.setText(user.tiktok)
                    etX.setText(user.xPlatform)
                }
            }

            btnSave.setOnClickListener {
                val text = etSteckbrief.text.toString().trim().take(MAX_BIO_LENGTH)
                val insta = etInstagram.text.toString().trim().removePrefix("@")
                val tiktok = etTikTok.text.toString().trim().removePrefix("@")
                val xPlat = etX.text.toString().trim().removePrefix("@")

                persistSteckbriefFields(
                    activity = activity,
                    bioText = text,
                    insta = insta,
                    tiktok = tiktok,
                    xPlat = xPlat,
                    toastMsg = "Steckbrief und Social Media gespeichert"
                ) { ok ->
                    if (ok) dialog.dismiss()
                }
            }
            btnClose.setOnClickListener { dialog.dismiss() }
        }.show()
    }

    private suspend fun findCurrentUser(context: Context, db: AppDatabase): User? {
        var user = db.userDao().getCurrentUser()
        if (user == null) {
            val sharedPref = context.getSharedPreferences("user_data", Context.MODE_PRIVATE)
            val savedUsername = sharedPref.getString("save_username", null)
            if (savedUsername != null) {
                user = db.userDao().getUserByUsername(savedUsername)
            }
        }
        return user
    }

    fun showNameChangeMenu(activity: AppCompatActivity) {
        val db = AppDatabase.getDatabase(activity)
        MenuFactory.createStandardMenu(activity, R.layout.bottom_name_change) { view, dialog ->
            val etUsername = view.findViewById<EditText>(R.id.etUsername)
            val etDisplayName = view.findViewById<EditText>(R.id.etDisplayName)
            val btnSave = view.findViewById<Button>(R.id.btnSaveNames)
            val btnClose = view.findViewById<ImageButton>(R.id.btnCloseAdminEditSheet)
            btnClose?.setOnClickListener { dialog.dismiss() }
            val tvUsernameHint = view.findViewById<TextView>(R.id.tvUsernameHint)
            val tvDisplayNameHint = view.findViewById<TextView>(R.id.tvDisplayNameHint)
            val btnSelectStatus = view.findViewById<Button>(R.id.btnSelectStatus)
            val btnSelectRoles = view.findViewById<Button>(R.id.btnSelectRoles)
            val tvSelectedStatus = view.findViewById<TextView>(R.id.tvSelectedStatus)
            val tvSelectedRoles = view.findViewById<TextView>(R.id.tvSelectedRoles)
            val tvSelectedGender = view.findViewById<TextView>(R.id.tvSelectedGender)
            val btnSelectGender = view.findViewById<Button>(R.id.btnSelectGender)
            val switchVerified = view.findViewById<SwitchCompat>(R.id.switchVerified)
            val layoutAdminOnly = view.findViewById<View>(R.id.layoutAdminOnlyFields)

            var userGender = "keine Angabe"
            var selectedStatus = mutableListOf<String>()
            var selectedRoles = mutableListOf<String>()
            val allStatus = listOf("Trainer", "Studioleitung", "Admin")

            activity.lifecycleScope.launch {
                val currentUserLocal = db.userDao().getCurrentUser() ?: return@launch
                val isAdmin = currentUserLocal.isAdmin

                layoutAdminOnly.visibility = if (isAdmin) View.VISIBLE else View.GONE

                try {
                    val docId = currentUserLocal.uid
                    val currentUserDoc = Firebase.firestore.collection("users").document(docId).get().await()
                    val currentUser = currentUserDoc.toObject(UserProfile::class.java) ?: UserProfile(
                        uid = currentUserLocal.uid,
                        save_username = currentUserLocal.save_username,
                        view_username = currentUserLocal.view_username,
                        userLabel = currentUserLocal.userLabel,
                        isVerified = currentUserLocal.isVerified,
                        isMember = currentUserLocal.isMember,
                        isGuest = currentUserLocal.isGuest,
                        isAdmin = currentUserLocal.isAdmin
                    )

                    userGender = currentUser.gender
                    selectedStatus = currentUser.statusList.toMutableList()
                    selectedRoles = currentUser.rolesList.toMutableList()
                    tvSelectedGender.text = userGender
                    updateLabelsUI(tvSelectedStatus, tvSelectedRoles, selectedStatus, selectedRoles)

                    val currentSaveUsername = currentUser.save_username
                    val currentViewUsername = currentUser.view_username
                    val lastDisplayNameChange = currentUserLocal.lastDisplayNameChange
                    val currentTime = System.currentTimeMillis()
                    val dateFormat = SimpleDateFormat("dd.MM.yyyy", Locale.GERMAN)

                    if (!isAdmin) {
                        etUsername.isEnabled = false
                        etUsername.alpha = 0.5f
                        tvUsernameHint.text = "Dein Nutzername kann nicht mehr geändert werden."
                        tvUsernameHint.setTextColor(Color.GRAY)

                        val displayNameCooldown = 60L * 24 * 60 * 60 * 1000
                        if (currentTime - lastDisplayNameChange < displayNameCooldown && lastDisplayNameChange != 0L) {
                            etDisplayName.isEnabled = false
                            etDisplayName.alpha = 0.5f
                            val nextChangeDate = Date(lastDisplayNameChange + displayNameCooldown)
                            tvDisplayNameHint.text = "Du kannst deinen Profilnamen erst am ${dateFormat.format(nextChangeDate)} wieder ändern."
                            tvDisplayNameHint.setTextColor(Color.RED)
                        } else {
                            tvDisplayNameHint.text = "Regel: Mind. 3 Zeichen. Änderung alle 60 Tage möglich."
                        }

                        btnSelectStatus.isEnabled = false
                        btnSelectRoles.isEnabled = false
                        btnSelectGender.isEnabled = false
                        switchVerified.isEnabled = false
                    } else {
                        tvUsernameHint.text = "Admin-Modus: Keine Längenbegrenzung (12+ erlaubt)."
                        tvDisplayNameHint.text = "Admin-Modus: Keine Längenbegrenzung (12+ erlaubt)."
                        etUsername.maxLength(50)
                        etDisplayName.maxLength(50)

                        btnSelectGender.setOnClickListener {
                            val genders = arrayOf("männlich", "weiblich", "divers", "keine Angabe")
                            val checkedItem = genders.indexOf(userGender)
                            AlertDialog.Builder(activity, R.style.CustomAlertDialog)
                                .setTitle("Geschlecht wählen")
                                .setSingleChoiceItems(genders, checkedItem) { d, which ->
                                    userGender = genders[which]
                                    tvSelectedGender.text = userGender
                                    d.dismiss()
                                }
                                .show()
                        }
                    }

                    etUsername.setText(currentSaveUsername)
                    etDisplayName.setText(currentViewUsername)
                    switchVerified.isChecked = currentUser.isVerified

                    btnSelectStatus.setOnClickListener {
                        showMultiSelectDialog(activity, "Status wählen", allStatus, selectedStatus) {
                            updateLabelsUI(tvSelectedStatus, tvSelectedRoles, selectedStatus, selectedRoles)
                        }
                    }

                    btnSelectRoles.setOnClickListener {
                        val roles = getRolesForGender(userGender)
                        showMultiSelectDialog(activity, "Rollen wählen", roles, selectedRoles) {
                            updateLabelsUI(tvSelectedStatus, tvSelectedRoles, selectedStatus, selectedRoles)
                        }
                    }

                    btnSave.setOnClickListener {
                        val newUsername = etUsername.text.toString().trim()
                        val newDisplayName = etDisplayName.text.toString().trim()
                        val maxLen = if (isAdmin) 50 else 12
                        val usernameRegex = if (isAdmin) Regex("^[a-zA-Z0-9]{3,50}$") else Regex("^[a-zA-Z0-9]{3,12}$")

                        if (etUsername.isEnabled && !usernameRegex.matches(newUsername)) {
                            Toast.makeText(activity, "Nutzername: 3-$maxLen Zeichen, nur A-Z und 0-9!", Toast.LENGTH_SHORT).show()
                            return@setOnClickListener
                        }

                        if (etDisplayName.isEnabled && (newDisplayName.length < 3 || newDisplayName.length > maxLen)) {
                            Toast.makeText(activity, "Profilname muss 3-$maxLen Zeichen lang sein!", Toast.LENGTH_SHORT).show()
                            return@setOnClickListener
                        }

                        activity.lifecycleScope.launch {
                            val allUsers = db.userDao().getAllUsers().first()
                            val isUnique = allUsers.none { it.save_username.equals(newUsername, ignoreCase = true) && it.id != currentUserLocal.id }

                            if (!isUnique) {
                                Toast.makeText(activity, "Dieser Nutzername ist bereits vergeben!", Toast.LENGTH_SHORT).show()
                                return@launch
                            }

                            var updatedUserLocal = currentUserLocal
                            if (etUsername.isEnabled && newUsername != currentSaveUsername) {
                                updatedUserLocal = updatedUserLocal.copy(save_username = newUsername.lowercase(), lastUsernameChange = if (isAdmin) 0L else currentTime)
                            }
                            if (etDisplayName.isEnabled && newDisplayName != currentViewUsername) {
                                updatedUserLocal = updatedUserLocal.copy(view_username = newDisplayName, lastDisplayNameChange = if (isAdmin) 0L else currentTime)
                            }

                            // Explicitly preserve membership flags
                            updatedUserLocal = updatedUserLocal.copy(
                                isMember = currentUserLocal.isMember,
                                isGuest = currentUserLocal.isGuest,
                                isAdmin = currentUserLocal.isAdmin
                            )

                            if (isAdmin) {
                                val primaryLabel = if (selectedStatus.contains("Admin")) "Admin"
                                else if (selectedStatus.contains("Studioleitung")) "Studioleitung"
                                else if (selectedStatus.contains("Trainer")) "Trainer"
                                else "Mitglied"

                                updatedUserLocal = updatedUserLocal.copy(
                                    userLabel = primaryLabel,
                                    isVerified = switchVerified.isChecked
                                )

                                val firestoreUpdates = mapOf(
                                    "save_username" to newUsername.lowercase(),
                                    "view_username" to newDisplayName,
                                    "userLabel" to primaryLabel,
                                    "isVerified" to switchVerified.isChecked,
                                    "statusList" to selectedStatus,
                                    "rolesList" to selectedRoles,
                                    "gender" to userGender,
                                    "isMember" to currentUserLocal.isMember,
                                    "isGuest" to currentUserLocal.isGuest,
                                    "isAdmin" to currentUserLocal.isAdmin
                                )
                                val docId = currentUserLocal.uid
                                Firebase.firestore.collection("users").document(docId).update(firestoreUpdates)
                            } else {
                                val firestoreUpdates = mapOf(
                                    "save_username" to newUsername.lowercase(),
                                    "view_username" to newDisplayName,
                                    "isMember" to currentUserLocal.isMember,
                                    "isGuest" to currentUserLocal.isGuest,
                                    "isAdmin" to currentUserLocal.isAdmin
                                )
                                val docId = currentUserLocal.uid
                                Firebase.firestore.collection("users").document(docId).update(firestoreUpdates)
                            }

                            db.userDao().updateUser(updatedUserLocal)
                            activity.supportFragmentManager.setFragmentResult("profile_updated", Bundle())
                            Toast.makeText(activity, "Änderungen gespeichert!", Toast.LENGTH_SHORT).show()
                            dialog.dismiss()
                        }
                    }
                } catch (e: Exception) {
                    Toast.makeText(activity, "Fehler beim Laden: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
            btnClose.setOnClickListener { dialog.dismiss() }
        }.show()
    }

    private fun updateLabelsUI(tvStatus: TextView, tvRoles: TextView, selectedStatus: List<String>, selectedRoles: List<String>) {
        tvStatus.text = if (selectedStatus.isEmpty()) "Kein Status" else selectedStatus.joinToString(", ")
        tvRoles.text = if (selectedRoles.isEmpty()) "Keine Rollen" else selectedRoles.joinToString(", ")
    }

    private fun getRolesForGender(gender: String): List<String> {
        return when (gender) {
            "weiblich" -> listOf("Model", "Athletin", "Influencerin", "Sponsorin")
            "divers" -> listOf("Model", "Athlet*in", "Influencer*in", "Sponsor*in")
            else -> listOf("Model", "Athlet", "Influencer", "Sponsor")
        }
    }

    private fun showMultiSelectDialog(context: Context, title: String, options: List<String>, selectedList: MutableList<String>, onDismiss: () -> Unit) {
        val checkedItems = BooleanArray(options.size) { index ->
            selectedList.contains(options[index])
        }

        AlertDialog.Builder(context, R.style.CustomAlertDialog)
            .setTitle(title)
            .setMultiChoiceItems(options.toTypedArray(), checkedItems) { _, which, isChecked ->
                if (isChecked) {
                    if (!selectedList.contains(options[which])) {
                        selectedList.add(options[which])
                    }
                } else {
                    selectedList.remove(options[which])
                }
            }
            .setPositiveButton("Fertig") { _, _ -> onDismiss() }
            .show()
    }

    private fun EditText.maxLength(length: Int) {
        val filters = arrayOf(android.text.InputFilter.LengthFilter(length))
        this.filters = filters
    }

    fun showImageMenu(activity: AppCompatActivity, pickMediaLauncher: ActivityResultLauncher<PickVisualMediaRequest>) {
        val db = AppDatabase.getDatabase(activity)
        MenuFactory.createStandardMenu(activity, R.layout.bottom_profile_image) { view, dialog ->
            val ivFullProfilePic = view.findViewById<ImageView>(R.id.ivFullProfilePic)
            val btnEdit = view.findViewById<Button>(R.id.btnEditProfilePic)
            val btnClose = view.findViewById<ImageButton>(R.id.btnCloseImageSheet)

            activity.lifecycleScope.launch {
                val user = db.userDao().getCurrentUser()
                val imageSource = user?.profileImageUri ?: "default"
                val isDefault = imageSource == "default" || imageSource.isNullOrEmpty()

                if (isDefault) {
                    ivFullProfilePic.setImageResource(R.drawable.ic_person)
                    val padding = (48 * activity.resources.displayMetrics.density).toInt()
                    ivFullProfilePic.setPadding(padding, padding, padding, padding)
                    ivFullProfilePic.imageTintList = android.content.res.ColorStateList.valueOf(
                        ThemeHelper.getColorFromAttr(activity, R.attr.text_secondary)
                    )
                } else {
                    ivFullProfilePic.imageTintList = null
                    ivFullProfilePic.colorFilter = null
                    ivFullProfilePic.setPadding(0, 0, 0, 0)
                    Glide.with(activity)
                        .load(imageSource)
                        .placeholder(R.drawable.ic_person)
                        .into(ivFullProfilePic)
                }
            }

            btnEdit.setOnClickListener {
                pickMediaLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                dialog.dismiss()
            }
            btnClose.setOnClickListener { dialog.dismiss() }
        }.show()
    }

    fun handleProfilePicUpload(activity: AppCompatActivity, uri: Uri) {
        val db = AppDatabase.getDatabase(activity)
        activity.lifecycleScope.launch {
            val user = db.userDao().getCurrentUser()
            if (user == null) {
                Toast.makeText(activity, "Kein aktives Profil gefunden", Toast.LENGTH_SHORT).show()
                return@launch
            }

            val authUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
                ?.takeIf { it.isNotBlank() } ?: user.uid
            val mimeType = activity.contentResolver.getType(uri)
                ?.takeIf { it.startsWith("image/") } ?: "image/jpeg"
            val ext = when {
                mimeType.contains("png") -> "png"
                mimeType.contains("webp") -> "webp"
                else -> "jpg"
            }
            val metadata = com.google.firebase.storage.StorageMetadata.Builder()
                .setContentType(mimeType)
                .build()
            val storageRef = Firebase.storage.reference.child("profile_pics/$authUid/avatar_${System.currentTimeMillis()}.$ext")

            Toast.makeText(activity, "Bild wird hochgeladen...", Toast.LENGTH_SHORT).show()

            storageRef.putFile(uri, metadata)
                .addOnSuccessListener {
                    storageRef.downloadUrl.addOnSuccessListener { downloadUri ->
                        updateUserProfiles(activity, db, user, authUid, downloadUri.toString())
                    }.addOnFailureListener { e ->
                        Log.e("MenuHelper", "Download URL failed", e)
                        Toast.makeText(activity, "Bild-Link konnte nicht geladen werden: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
                .addOnFailureListener { e ->
                    Log.e("MenuHelper", "Upload failed", e)
                    Toast.makeText(activity, "Upload fehlgeschlagen: ${e.message}", Toast.LENGTH_SHORT).show()
                }
        }
    }

    private fun updateUserProfiles(activity: AppCompatActivity, db: AppDatabase, user: User, authUid: String, imageUrl: String) {
        activity.lifecycleScope.launch {
            val updatedUser = user.copy(profileImageUri = imageUrl)
            db.userDao().updateUser(updatedUser)

            val docId = authUid.ifBlank { user.uid }
            val now = System.currentTimeMillis()
            Firebase.firestore.collection("users").document(docId)
                .update(mapOf("profilePicUrl" to imageUrl, "photoUpdatedAt" to now, "updatedAt" to now))
                .addOnSuccessListener {
                    Firebase.firestore.collection("public_profiles").document(docId)
                        .set(mapOf("profilePicUrl" to imageUrl, "updatedAt" to now), com.google.firebase.firestore.SetOptions.merge())
                    val sharedPref = activity.getSharedPreferences("user_data", 0)
                    sharedPref.edit().putString("profile_image_uri", imageUrl).apply()
                    activity.supportFragmentManager.setFragmentResult("profile_updated", Bundle())
                    Toast.makeText(activity, "Profilbild erfolgreich geändert!", Toast.LENGTH_SHORT).show()
                }
                .addOnFailureListener { e ->
                    Log.e("MenuHelper", "Firestore update failed", e)
                    Toast.makeText(activity, "Fehler beim Synchronisieren: ${e.message}", Toast.LENGTH_SHORT).show()
                }
        }
    }

    fun showAuthSettings(activity: AppCompatActivity) {
        MenuFactory.createStandardMenu(activity, R.layout.bottom_auth_settings) { view, dialog ->
            val etOldPassword = view.findViewById<EditText>(R.id.etOldPassword)
            val etNewPassword = view.findViewById<EditText>(R.id.etNewPassword)
            val btnUpdatePassword = view.findViewById<Button>(R.id.btnUpdatePassword)
            val switchBiometric = view.findViewById<SwitchCompat>(R.id.switchBiometric)
            val btnClose = view.findViewById<ImageButton>(R.id.btnCloseAuthSettings)
            val btnOpenAgilea = view.findViewById<LinearLayout>(R.id.btnOpenAgilea)
            val btnAgileaInfo = view.findViewById<ImageButton>(R.id.btnAgileaInfo)

            btnOpenAgilea.setOnClickListener {
                showAgileaRedirectDialog(activity)
            }

            btnAgileaInfo.setOnClickListener {
                val intent = Intent(activity, AgileaInfoActivity::class.java)
                activity.startActivity(intent)
            }

            val encPrefs = PrefsHelper.getEncryptedPrefs(activity)
            val sharedPref = activity.getSharedPreferences("user_data", Context.MODE_PRIVATE)
            val uid = sharedPref.getString("uid", "") ?: ""
            val username = sharedPref.getString("save_username", "") ?: ""

            btnUpdatePassword.setOnClickListener {
                val oldPw = etOldPassword.text.toString()
                val newPw = etNewPassword.text.toString()
                // Versuche Passwort-Abgleich primär über UID, sekundär über Username für Migration
                var savedPw = encPrefs.getString("password_$uid", null)
                if (savedPw == null) {
                    savedPw = encPrefs.getString("password_$username", "")
                }

                if (oldPw == savedPw) {
                    if (newPw.length >= 4) {
                        encPrefs.edit().putString("password_$uid", newPw).apply()
                        Toast.makeText(activity, "Passwort erfolgreich aktualisiert", Toast.LENGTH_SHORT).show()
                        etOldPassword.text.clear()
                        etNewPassword.text.clear()
                    } else {
                        Toast.makeText(activity, "Neues Passwort zu kurz (min. 4 Zeichen)", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Toast.makeText(activity, "Altes Passwort ist nicht korrekt", Toast.LENGTH_SHORT).show()
                }
            }

            val biometricManager = BiometricManager.from(activity)
            val canAuthenticate = biometricManager.canAuthenticate(BIOMETRIC_STRONG)
            val isSupported = canAuthenticate == BiometricManager.BIOMETRIC_SUCCESS

            switchBiometric.isEnabled = isSupported

            if (!isSupported) {
                val msg = when (canAuthenticate) {
                    BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "Keine Hardware vorhanden"
                    BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "Hardware nicht verfügbar"
                    BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "Keine Biometrie hinterlegt"
                    else -> "Nicht unterstützt"
                }
                switchBiometric.hint = msg
            }

            switchBiometric.isChecked = encPrefs.getBoolean("use_biometric_$uid", false)

            switchBiometric.setOnClickListener {
                val isChecked = switchBiometric.isChecked
                if (isChecked) {
                    showBiometricPrompt(activity) { success ->
                        if (success) {
                            encPrefs.edit().putBoolean("use_biometric_$uid", true).apply()
                        } else {
                            switchBiometric.isChecked = false
                        }
                    }
                } else {
                    encPrefs.edit().putBoolean("use_biometric_$uid", false).apply()
                }
            }

            btnClose.setOnClickListener { dialog.dismiss() }
        }.show()
    }

    private fun showAgileaRedirectDialog(activity: AppCompatActivity) {
        AlertDialog.Builder(activity)
            .setTitle("FitnessKind verlassen")
            .setMessage("Du bist dabei FitnessKind zu verlassen. Du wirst weitergeleitet zu unseren Partner Agilea (https://fitnessking.membr.de/verwaltung/mein-studio). Möchtest du fortfahren?")
            .setPositiveButton("Fortfahren") { _, _ ->
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://fitnessking.membr.de/verwaltung/mein-studio"))
                activity.startActivity(intent)
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun showBiometricPrompt(activity: AppCompatActivity, callback: (Boolean) -> Unit) {
        val executor = ContextCompat.getMainExecutor(activity)
        val biometricPrompt = BiometricPrompt(activity, executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    Toast.makeText(activity, "Fehler: $errString", Toast.LENGTH_SHORT).show()
                    callback(false)
                }

                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    callback(true)
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                    callback(false)
                }
            })

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Biometrische Authentifizierung")
            .setSubtitle("Bestätige deine Identität, um die Funktion zu aktivieren")
            .setNegativeButtonText("Abbrechen")
            .build()

        biometricPrompt.authenticate(promptInfo)
    }

    fun showFriendsMenu(context: Context, lifecycleOwner: LifecycleOwner) {
        val db = Firebase.firestore
        val localDb = AppDatabase.getDatabase(context)

        MenuFactory.createStandardMenu(context, R.layout.bottom_friends_menu) { view, dialog ->
            val tvRequestsTitle = view.findViewById<TextView>(R.id.tvRequestsTitle)
            val tvFriendsTitle = view.findViewById<TextView>(R.id.tvFriendsTitle)
            val rvFriendRequests = view.findViewById<RecyclerView>(R.id.rvFriendRequests)
            val rvFriendsList = view.findViewById<RecyclerView>(R.id.rvFriendsList)
            val tvKundenserviceTitle = view.findViewById<TextView>(R.id.tvKundenserviceTitle)
            val rvKundenservice = view.findViewById<RecyclerView>(R.id.rvKundenservice)
            rvKundenservice.layoutManager = LinearLayoutManager(context)

            rvFriendRequests.layoutManager = LinearLayoutManager(context)
            rvFriendsList.layoutManager = LinearLayoutManager(context)

            view.findViewById<ImageButton>(R.id.btnCloseFriends).setOnClickListener { dialog.dismiss() }

            lifecycleOwner.lifecycleScope.launch {
                val currentUser = localDb.userDao().getCurrentUser() ?: return@launch
                val myUid = currentUser.uid
                val isMember = currentUser.isMember
                ensureKundenservice(db, myUid)

                // 1. Lade Anfragen (an mich)
                if (isMember) {
                    db.collection("friendships")
                        .whereEqualTo("toUid", myUid)
                        .whereEqualTo("status", "pending")
                        .addSnapshotListener { snapshot, _ ->
                            val requests = snapshot?.documents?.mapNotNull { doc ->
                                val req = doc.toObject(FriendRequest::class.java)
                                req?.copy(docId = doc.id)
                            } ?: emptyList()

                            tvRequestsTitle.visibility = if (requests.isNotEmpty()) View.VISIBLE else View.GONE
                            tvRequestsTitle.text = "Freundschaftsanfragen (${requests.size})"
                            rvFriendRequests.adapter = FriendRequestAdapter(context, requests) { request, accept ->
                                handleRequest(context, db, request, accept)
                            }
                        }
                } else {
                    tvRequestsTitle.visibility = View.GONE
                    rvFriendRequests.visibility = View.GONE
                }

                // 2. Lade Freunde (beidseitig)
                if (isMember) {
                    var profileJob: Job? = null

                    db.collection("friendships")
                        .whereArrayContains("uids", myUid)
                        .whereEqualTo("status", "accepted")
                        .addSnapshotListener { snapshot, e ->
                            if (e != null) return@addSnapshotListener
                            val combinedUids = snapshot?.documents?.mapNotNull { doc ->
                                val uids = doc.get("uids") as? List<String>
                                uids?.firstOrNull { it != myUid }
                            }?.toSet()?.toList() ?: emptyList()

                            if (combinedUids.isNotEmpty()) {
                                tvFriendsTitle.visibility = View.VISIBLE
                                tvFriendsTitle.text = "Deine Freunde (${combinedUids.size})"
                                rvFriendsList.visibility = View.VISIBLE
                                
                                profileJob?.cancel()
                                profileJob = lifecycleOwner.lifecycleScope.launch {
                                    fetchFriendProfiles(context, db, combinedUids, rvFriendsList, tvKundenserviceTitle, rvKundenservice)
                                }
                            } else {
                                tvFriendsTitle.text = "Deine Freunde (0)"
                                rvFriendsList.visibility = View.GONE
                            }
                        }
                } else {
                    tvRequestsTitle.visibility = View.GONE
                    rvFriendRequests.visibility = View.GONE
                    tvFriendsTitle.visibility = View.VISIBLE
                    tvFriendsTitle.text = "Deine Kontakte"
                    // Gäste haben initial keine Freunde/Kontakte
                    rvFriendsList.visibility = View.VISIBLE
                    rvFriendsList.adapter = FriendsAdapter(context, emptyList())
                }
            }
        }.show()
    }

    // Kundenservice: ein Service-Profil, jeder Kunde automatisch befreundet + fester Chat.
    // Mitarbeiter (WT-Konten) bekommen keinen Kundenservice.
    private suspend fun ensureKundenservice(db: com.google.firebase.firestore.FirebaseFirestore, myUid: String) {
        if (myUid.isEmpty() || myUid == "kundenservice" || myUid.startsWith("WT-")) return
        try {
            val ksRef = db.collection("users").document("kundenservice")
            val ksSnap = ksRef.get().await()
            if (!ksSnap.exists()) ksRef.set(
                mapOf(
                    "uid" to "kundenservice",
                    "view_username" to "Kundenservice",
                    "profileName" to "Kundenservice",
                    "save_username" to "kundenservice",
                    "firstName" to "Kundenservice",
                    "lastName" to "",
                    "accountStatus" to "member",
                    "isMember" to true,
                    "isGuest" to false,
                    "isServiceAccount" to true,
                    "profilePicUrl" to "default",
                    "bio" to "Dein Kundenservice. Schreib uns, wir helfen dir.",
                    "email" to "", "isOnline" to true, "showStatus" to true,
                    "isDiscoverable" to false, "isAdmin" to false,
                    "accountStatusConflict" to false, "accountStatusConflictReason" to "",
                    "favoriteStudio" to "", "currentStudio" to "",
                    "studios" to emptyList<String>(), "membershipTier" to "",
                    "ownTrainingPlans" to emptyList<String>(), "savedTrainingPlans" to emptyList<String>(),
                    "subscribedTrainingPlans" to emptyList<String>(),
                    "friendCount" to 0, "friendRequestsReceivedCount" to 0,
                    "friendRequestsPendingCount" to 0, "friendRequestsRejectedCount" to 0,
                    "checkInsTotal" to 0, "checkOutsTotal" to 0,
                    "createdAt" to System.currentTimeMillis(),
                    "account_since_date" to System.currentTimeMillis(),
                    "contractAcceptedAt" to 0,
                    "favStudio" to "FitnessKing"
                ),
                com.google.firebase.firestore.SetOptions.merge()
            ).await()
            val docId = listOf(myUid, "kundenservice").sorted().joinToString("_")
            db.collection("friendships").document(docId).set(
                mapOf(
                    "uids" to listOf(myUid, "kundenservice"),
                    "status" to "accepted",
                    "fromUid" to "kundenservice",
                    "toUid" to myUid,
                    "timestamp" to System.currentTimeMillis(),
                    "isKundenservice" to true
                ),
                com.google.firebase.firestore.SetOptions.merge()
            ).await()
            val sortedKs = listOf(myUid, "kundenservice").sorted()
            val chatRef = db.collection("direct_chats").document("${sortedKs[0]}_${sortedKs[1]}")
            if (!chatRef.get().await().exists()) {
                val ksPic = ksSnap.getString("profilePicUrl")?.takeIf { it.isNotBlank() } ?: "default"
                chatRef.set(
                    mapOf(
                        "uids" to listOf(myUid, "kundenservice"),
                        "users" to listOf(myUid, "kundenservice"),
                        "userNames" to mapOf("kundenservice" to "Kundenservice"),
                        "userAvatars" to mapOf("kundenservice" to ksPic),
                        "lastMessageText" to "Schreib uns, wir helfen dir.",
                        "lastMessageTimestamp" to System.currentTimeMillis(),
                        "isKundenservice" to true,
                        "createdAt" to System.currentTimeMillis()
                    )
                ).await()
            }
        } catch (e: Exception) {
            Log.e("MenuHelper", "ensureKundenservice: ${e.message}")
        }
    }

    private suspend fun fetchFriendProfiles(context: Context, db: com.google.firebase.firestore.FirebaseFirestore, uids: List<String>, recyclerView: RecyclerView, ksTitle: TextView? = null, ksList: RecyclerView? = null) {
        val finalProfiles = mutableListOf<UserProfile>()

        if (uids.isEmpty()) {
            withContext(Dispatchers.Main) {
                recyclerView.adapter = FriendsAdapter(context, finalProfiles)
            }
            return
        }

        try {
            val fetched = UserUIHelper.fetchUsersByUids(db, uids).values.distinctBy { it.uid }
            // Filter out ghost profiles (missing save_username or view_username)
            finalProfiles.addAll(fetched.filter { it.save_username.isNotEmpty() && it.view_username.isNotEmpty() })
            
            // Kundenservice immer oben, danach FitnessKing, dann alphabetisch
            val sorted = finalProfiles.sortedBy { when {
                it.uid == "kundenservice" -> "0"
                it.save_username.equals("fitnessking", ignoreCase = true) -> "1"
                else -> "2" + it.save_username.lowercase()
            } }
            
            withContext(Dispatchers.Main) {
                // Kundenservice eigene Kategorie oben, darunter Freunde
                val ks = sorted.filter { it.uid == "kundenservice" }
                val rest = sorted.filter { it.uid != "kundenservice" }
                if (ksTitle != null && ksList != null && ks.isNotEmpty()) {
                    ksTitle.visibility = View.VISIBLE
                    ksList.visibility = View.VISIBLE
                    ksList.adapter = FriendsAdapter(context, ks)
                    recyclerView.adapter = FriendsAdapter(context, rest)
                } else {
                    ksTitle?.visibility = View.GONE
                    ksList?.visibility = View.GONE
                    recyclerView.adapter = FriendsAdapter(context, sorted)
                }
            }
        } catch (e: Exception) {
            Log.e("MenuHelper", "Error fetching profiles: ${e.message}")
            withContext(Dispatchers.Main) {
                recyclerView.adapter = FriendsAdapter(context, finalProfiles)
            }
        }
    }

    private fun handleRequest(context: Context, db: com.google.firebase.firestore.FirebaseFirestore, request: FriendRequest, accept: Boolean) {
        val sortedList = if (request.fromUid.isNotEmpty() && request.toUid.isNotEmpty()) {
            listOf(request.fromUid, request.toUid).sorted()
        } else {
            listOf(request.fromUser.lowercase().trim(), request.toUser.lowercase().trim()).sorted()
        }
        val docId = request.docId ?: "${sortedList[0]}_${sortedList[1]}"
        if (accept) {
            db.collection("friendships").document(docId).update("status", "accepted")
                .addOnSuccessListener { 
                    // Atomic Counters Update
                    val myUid = request.toUid
                    val otherUid = request.fromUid

                    if (myUid.isNotEmpty() && otherUid.isNotEmpty()) {
                        val myRef = db.collection("users").document(myUid)
                        val otherRef = db.collection("users").document(otherUid)

                        db.runTransaction { transaction ->
                            transaction.update(myRef, "friendCount", FieldValue.increment(1))
                            transaction.update(myRef, "friendRequestsReceivedCount", FieldValue.increment(-1))
                            transaction.update(otherRef, "friendCount", FieldValue.increment(1))
                            transaction.update(otherRef, "friendRequestsPendingCount", FieldValue.increment(-1))
                            null
                        }
                    }

                    Toast.makeText(context, "Anfrage angenommen!", Toast.LENGTH_SHORT).show()

                    // Benachrichtigung ausschließlich an den anfragenden Nutzer senden
                    if (request.fromUid.isNotEmpty()) {
                        FcmNotificationSender.sendNotification(
                            toUid = request.fromUid,
                            type = "friend_accepted",
                            senderName = request.toUser,
                            extraData = mapOf("senderSaveUsername" to request.toUser),
                            senderUid = request.toUid
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        FcmNotificationSender.sendNotificationByUsername(
                            toUsername = request.fromUser,
                            type = "friend_accepted",
                            senderName = request.toUser,
                            extraData = mapOf("senderSaveUsername" to request.toUser)
                        )
                    }
                }
        } else {
            db.collection("friendships").document(docId).delete()
                .addOnSuccessListener { 
                    // Atomic Counters Update for Decline
                    val myUid = request.toUid
                    val otherUid = request.fromUid

                    if (myUid.isNotEmpty() && otherUid.isNotEmpty()) {
                        val myRef = db.collection("users").document(myUid)
                        val otherRef = db.collection("users").document(otherUid)

                        db.runTransaction { transaction ->
                            transaction.update(myRef, "friendRequestsReceivedCount", FieldValue.increment(-1))
                            transaction.update(myRef, "friendRequestsRejectedCount", FieldValue.increment(1))
                            transaction.update(otherRef, "friendRequestsPendingCount", FieldValue.increment(-1))
                            null
                        }
                    }
                    Toast.makeText(context, "Anfrage abgelehnt", Toast.LENGTH_SHORT).show() 
                }
        }
    }

    data class FriendRequest(
        val fromUser: String = "",
        val toUser: String = "",
        val fromUid: String = "",
        val toUid: String = "",
        val status: String = "",
        val docId: String? = null
    )

    data class SearchUser(
        val uid: String = "",
        val save_username: String,
        val view_username: String,
        val profilePicUrl: String = "default",
        val photoUpdatedAt: Long = 0L,
        val isServiceAccount: Boolean = false,
        val categories: List<String> = emptyList(),
        var isChecked: Boolean = false,
        val isVerified: Boolean = false,
        val userLabel: String = "",
        val gender: String = "keine Angabe",
        val statusList: List<String> = emptyList(),
        val rolesList: List<String> = emptyList()
    )

    class SearchUserAdapter(
        private val list: List<SearchUser>,
        private val onCheckChanged: (SearchUser, Boolean) -> Unit
    ) : RecyclerView.Adapter<SearchUserAdapter.VH>() {
        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val ivAvatar: ImageView = v.findViewById(R.id.ivSearchAvatar)
            val tvProfileName: TextView = v.findViewById(R.id.tvSearchProfileName)
            val tvUsername: TextView = v.findViewById(R.id.tvSearchUsername)
            val ivVerified: ImageView = v.findViewById(R.id.ivSearchVerified)
            val tvLabel: TextView = v.findViewById(R.id.tvSearchLabel)
            val cbSelect: CheckBox = v.findViewById(R.id.cbSelectUser)
        }
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_user_search_result, parent, false)
            return VH(v)
        }
        override fun onBindViewHolder(holder: VH, position: Int) {
            val user = list[position]
            
            // Map SearchUser back to a temporary UserProfile for branding consistency
            val tempProfile = UserProfile(
                uid = user.uid,
                save_username = user.save_username,
                view_username = user.view_username,
                profilePicUrl = user.profilePicUrl,
                photoUpdatedAt = user.photoUpdatedAt,
                isServiceAccount = user.isServiceAccount,
                categories = user.categories,
                isVerified = user.isVerified,
                userLabel = user.userLabel,
                gender = user.gender,
                statusList = user.statusList,
                rolesList = user.rolesList
            )
            
            UserUIHelper.applyFitnessKindIdentity(tempProfile, holder.tvProfileName, holder.ivVerified, holder.tvLabel)
            
            holder.tvUsername.text = "@${user.save_username}"
            UserUIHelper.loadProfileAvatar(holder.ivAvatar, tempProfile, 8)

            holder.cbSelect.setOnCheckedChangeListener(null)
            holder.cbSelect.isChecked = user.isChecked
            holder.cbSelect.setOnCheckedChangeListener { _, isChecked ->
                onCheckChanged(user, isChecked)
            }

            holder.itemView.setOnClickListener {
                val intent = Intent(holder.itemView.context, OtherUserProfileActivity::class.java).apply {
                    putExtra("user_profile", tempProfile)
                }
                holder.itemView.context.startActivity(intent)
            }
        }
        override fun getItemCount() = list.size
    }

    class FriendRequestAdapter(
        private val context: Context,
        private val list: List<FriendRequest>,
        private val onAction: (FriendRequest, Boolean) -> Unit
    ) : RecyclerView.Adapter<FriendRequestAdapter.VH>() {

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val ivAvatar: ImageView = v.findViewById(R.id.ivRequestAvatar)
            val tvUsername: TextView = v.findViewById(R.id.tvRequestUsername)
            val tvProfileName: TextView = v.findViewById(R.id.tvRequestProfileName)
            val ivVerified: ImageView = v.findViewById(R.id.ivRequestVerified)
            val btnAccept: ImageButton = v.findViewById(R.id.btnAcceptRequest)
            val btnDecline: ImageButton = v.findViewById(R.id.btnDeclineRequest)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_friend_request, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val req = list[position]
            holder.tvUsername.text = "@${req.fromUser}"
            
            // Profilbild des Anfragers laden
            val docId = req.fromUid
            Firebase.firestore.collection("users").document(docId).get()
                .addOnSuccessListener { doc ->
                    val profile = UserUIHelper.parseUserProfileDoc(doc)
                    if (profile != null) {
                        UserUIHelper.applyFitnessKindIdentity(profile, holder.tvProfileName, holder.ivVerified, null, null)
                        UserUIHelper.loadProfileAvatar(holder.ivAvatar, profile, 8)

                        val openProfileListener = View.OnClickListener {
                            val intent = Intent(context, OtherUserProfileActivity::class.java).apply {
                                putExtra("user_profile", profile)
                            }
                            context.startActivity(intent)
                        }
                        holder.ivAvatar.setOnClickListener(openProfileListener)
                        holder.tvUsername.setOnClickListener(openProfileListener)
                        holder.tvProfileName.setOnClickListener(openProfileListener)
                    }
                }

            holder.btnAccept.setOnClickListener { onAction(req, true) }
            holder.btnDecline.setOnClickListener { onAction(req, false) }
        }

        override fun getItemCount() = list.size
    }

    class FriendsAdapter(private val context: Context, private val profiles: List<UserProfile>) : RecyclerView.Adapter<FriendsAdapter.VH>() {

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val ivAvatar: ImageView = v.findViewById(R.id.ivSearchAvatar)
            val tvUsername: TextView = v.findViewById(R.id.tvSearchUsername)
            val tvProfileName: TextView = v.findViewById(R.id.tvSearchProfileName)
            val ivVerified: ImageView = v.findViewById(R.id.ivSearchVerified)
            val tvLabel: TextView = v.findViewById(R.id.tvSearchLabel)
            val btnChat: ImageButton = v.findViewById(R.id.btnChat)
            var userListener: com.google.firebase.firestore.ListenerRegistration? = null
            var boundProfile: UserProfile? = null
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_friendlist_search, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            holder.userListener?.remove()
            holder.userListener = null

            val p = profiles[position]
            holder.boundProfile = p
            holder.tvUsername.text = "@${p.save_username}"
            UserUIHelper.applyFitnessKindIdentity(p, holder.tvProfileName, holder.ivVerified, holder.tvLabel)
            UserUIHelper.loadProfileAvatar(holder.ivAvatar, p, 8)

            // Live-Status & Live-Profilbild (inkl. Kategorie-Foto) für das Item hinzufügen
            if (p.uid.isNotBlank()) {
                holder.userListener = Firebase.firestore.collection("users").document(p.uid).addSnapshotListener { doc, _ ->
                    val latestProfile = doc?.let { UserUIHelper.parseUserProfileDoc(it) } ?: return@addSnapshotListener
                    holder.boundProfile = latestProfile
                    UserUIHelper.applyFitnessKindIdentity(latestProfile, holder.tvProfileName, holder.ivVerified, holder.tvLabel)
                    UserUIHelper.loadProfileAvatar(holder.ivAvatar, latestProfile, 8)
                }
            }

            holder.btnChat.setOnClickListener {
                val target = holder.boundProfile ?: p
                showDirectChatMenu(context as androidx.appcompat.app.AppCompatActivity, target)
            }

            holder.itemView.setOnClickListener {
                val target = holder.boundProfile ?: p
                val intent = Intent(context, OtherUserProfileActivity::class.java).apply {
                    putExtra("user_profile", target)
                }
                context.startActivity(intent)
            }
        }

        override fun onViewRecycled(holder: VH) {
            super.onViewRecycled(holder)
            holder.userListener?.remove()
            holder.userListener = null
        }

        override fun getItemCount() = profiles.size
    }

    fun showDirectChatMenu(activity: AppCompatActivity, targetUser: UserProfile) {
        val intent = Intent(activity, DirectChatActivity::class.java).apply {
            putExtra("TARGET_USER", targetUser)
        }
        activity.startActivity(intent)
    }

    fun showNewChatMenu(activity: AppCompatActivity) {
        val db = Firebase.firestore
        val localDb = AppDatabase.getDatabase(activity)
        val userList = mutableListOf<SearchUser>()
        val selectedUsers = mutableListOf<SearchUser>()
        var myUsername = ""

        MenuFactory.createStandardMenu(activity, R.layout.bottom_sheet_new_chat) { view, dialog ->
            val etSearch = view.findViewById<EditText>(R.id.etUserSearch)
            val btnConfirm = view.findViewById<Button>(R.id.btnStartChat)
            val rvResults = view.findViewById<RecyclerView>(R.id.rvUserResults)
            val tvNoUsers = view.findViewById<TextView>(R.id.tvNoUsersFound)
            val btnClose = view.findViewById<ImageButton>(R.id.btnCloseNewChatSheet)
            val tvSelectedCount = view.findViewById<TextView>(R.id.tvSelectedCount)

            btnClose?.setOnClickListener { dialog.dismiss() }

            activity.lifecycleScope.launch {
                localDb.userDao().getCurrentUser()?.let { myUsername = it.save_username }
            }

            val adapter = SearchUserAdapter(userList) { user, isChecked ->
                user.isChecked = isChecked
                if (isChecked) {
                    if (!selectedUsers.contains(user)) selectedUsers.add(user)
                } else {
                    selectedUsers.remove(user)
                }
                tvSelectedCount?.text = "Ausgewählte Nutzer (${selectedUsers.size})"
                btnConfirm.visibility = if (selectedUsers.isNotEmpty()) View.VISIBLE else View.GONE
                btnConfirm.text = if (selectedUsers.size >= 2) "Gruppe erstellen (${selectedUsers.size})" else "Chat starten"
            }

            rvResults.layoutManager = LinearLayoutManager(activity)
            rvResults.adapter = adapter

            fun searchUsersFromFirebase(query: String) {
                activity.lifecycleScope.launch {
                    val currentUser = localDb.userDao().getCurrentUser() ?: return@launch

                    val results = UserSearchManager.searchFriends(query, currentUser.uid)

                    userList.clear()
                    results.forEach { profile ->
                        val alreadySelected = selectedUsers.any { it.save_username == profile.save_username }
                        userList.add(
                            SearchUser(
                                uid = profile.uid,
                                save_username = profile.save_username,
                                view_username = profile.view_username.ifEmpty { profile.save_username },
                                profilePicUrl = profile.profilePicUrl,
                                photoUpdatedAt = profile.photoUpdatedAt,
                                isServiceAccount = profile.isServiceAccount,
                                categories = profile.categories,
                                isChecked = alreadySelected,
                                isVerified = profile.isVerified,
                                userLabel = profile.userLabel,
                                gender = profile.gender,
                                statusList = profile.statusList,
                                rolesList = profile.rolesList
                            )
                        )
                    }
                    
                    if (userList.isEmpty()) {
                        tvNoUsers?.text = "Du musst erst jemanden adden,\num einen Chat zu starten"
                        tvNoUsers?.visibility = View.VISIBLE
                    } else {
                        tvNoUsers?.visibility = View.GONE
                    }
                    adapter.notifyDataSetChanged()
                }
            }

            // Initial search to show empty state if no friends
            searchUsersFromFirebase("")

            // Play-Button triggers search within friends
            val btnPlaySearch = view.findViewById<ImageButton>(R.id.btnGlobalSearchInMenu)
            btnPlaySearch?.setOnClickListener {
                searchUsersFromFirebase(etSearch.text.toString().trim())
            }

            etSearch.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    searchUsersFromFirebase(s.toString().trim())
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })

            btnConfirm.setOnClickListener {
                if (selectedUsers.isEmpty()) {
                    Toast.makeText(activity, "Bitte wähle mindestens einen Nutzer aus.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }

                if (selectedUsers.size == 1) {
                    val searchUser = selectedUsers.first()
                    val targetUid = searchUser.uid
                    db.collection("users").document(targetUid).get()
                        .addOnSuccessListener { doc ->
                            val profile = doc?.toObject(UserProfile::class.java)
                            if (profile != null) {
                                val intent = Intent(activity, DirectChatActivity::class.java).apply {
                                    putExtra("TARGET_USER", profile)
                                }
                                activity.startActivity(intent)
                                dialog.dismiss()
                            }
                        }
                } else {
                    activity.lifecycleScope.launch {
                        val currentUser = localDb.userDao().getCurrentUser()
                        val mySaveUsername = currentUser?.save_username?.lowercase()?.trim() ?: ""
                        val myUid = currentUser?.uid ?: ""

                        val memberUids = selectedUsers.map { it.uid }.toMutableList()
                        if (myUid.isNotEmpty()) {
                            memberUids.add(myUid)
                        }

                        val memberUsernames = selectedUsers.map { it.save_username.lowercase().trim() }.toMutableList()
                        if (mySaveUsername.isNotEmpty()) {
                            memberUsernames.add(mySaveUsername)
                        }

                        val dynamicGroupName = "${selectedUsers.first().view_username} +${selectedUsers.size - 1} weitere"

                        val groupData = hashMapOf(
                            "name" to dynamicGroupName,
                            "description" to "",
                            "isGroup" to true,
                            "members" to memberUsernames,
                            "memberUids" to memberUids,
                            "adminUids" to listOf(myUid),
                            "onlyAdminsEditInfo" to false,
                            "onlyAdminsSendMessages" to false,
                            "onlyAdminsAddMembers" to true,
                            "groupPicUrl" to "default_group",
                            "createdAt" to System.currentTimeMillis(),
                            "createdBy" to mySaveUsername,
                            "createdByUid" to myUid
                        )

                        db.collection("groups").add(groupData).addOnSuccessListener { docRef ->
                            val intent = Intent(activity, GroupChatActivity::class.java).apply {
                                putExtra("GROUP_ID", docRef.id)
                                putExtra("GROUP_NAME", dynamicGroupName)
                            }
                            activity.startActivity(intent)
                            dialog.dismiss()
                        }
                    }
                }
            }
            searchUsersFromFirebase("")
        }.show()
    }

    fun showSettingsMenu(
        activity: AppCompatActivity,
        locationPermissionLauncher: ActivityResultLauncher<Array<String>>,
        mapPermissionLauncher: ActivityResultLauncher<Array<String>>
    ) {
        MenuFactory.createStandardMenu(activity, R.layout.bottom_sheet_settings) { view, dialog ->
            val btnClose = view.findViewById<ImageButton>(R.id.btnCloseAppSettingsSheet)
            val btnUpdater = view.findViewById<ImageButton>(R.id.btnAppSettingsUpdater)
            val tvUpdaterBadge = view.findViewById<TextView>(R.id.tvAppSettingsUpdateBadge)
            val menuAppearance = view.findViewById<TextView>(R.id.menu_appearance)
            val menuCommunication = view.findViewById<TextView>(R.id.menu_communication)
            val menuSystemData = view.findViewById<TextView>(R.id.menu_system_data)
            val menuInfoSupport = view.findViewById<TextView>(R.id.menu_info_support)
            val menuReferral = view.findViewById<TextView>(R.id.menu_referral_entry)
            val menuContest = view.findViewById<TextView>(R.id.menu_settings_contest)
            val menuVoucher = view.findViewById<TextView>(R.id.menu_settings_voucher)

            val updaterBadgeJob = activity.lifecycleScope.launch {
                AppUpdateHelper.updateState.collectLatest { st ->
                    if (tvUpdaterBadge != null) {
                        if (st.hasUpdate && st.updateCount > 0) {
                            tvUpdaterBadge.text = if (st.updateCount > 99) "99+" else st.updateCount.toString()
                            tvUpdaterBadge.visibility = View.VISIBLE
                        } else {
                            tvUpdaterBadge.visibility = View.GONE
                        }
                    }
                }
            }
            dialog.setOnDismissListener { updaterBadgeJob.cancel() }

            btnUpdater?.setOnClickListener {
                dialog.dismiss()
                AppUpdateHelper.showUpdaterDialog(activity)
            }

            activity.lifecycleScope.launch {
                val db = AppDatabase.getDatabase(activity)
                val identifier = GuestManager.getOrCreateIdentifier(activity)
                val hasParticipated = db.contestDao().getEntryByIdentifierAndCategory(identifier, "Your Luckynumber-Voucher") != null

                if (hasParticipated) {
                    menuContest?.alpha = 0.5f
                    menuContest?.setOnClickListener {
                        Toast.makeText(activity, "Bereits Teilgenommen, warte auf das nächste Gewinnspiel", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    menuContest?.setOnClickListener {
                        activity.startActivity(Intent(activity, ContestActivity::class.java))
                        dialog.dismiss()
                    }
                }
            }

            menuAppearance?.setOnClickListener { showAppearanceDialog(activity) }
            menuCommunication?.setOnClickListener { showCommunicationDialog(activity) }
            menuSystemData?.setOnClickListener {
                showSystemDataDialog(activity, locationPermissionLauncher)
            }
            menuInfoSupport?.setOnClickListener { showInfoSupportDialog(activity) }
            menuReferral?.setOnClickListener {
                showReferralCodeDialog(activity)
            }
            menuVoucher?.setOnClickListener {
                activity.startActivity(Intent(activity, VoucherActivity::class.java))
                dialog.dismiss()
            }

            btnClose?.setOnClickListener { dialog.dismiss() }
        }.show()
    }

    private fun showReferralCodeDialog(activity: AppCompatActivity) {
        val builder = AlertDialog.Builder(activity, R.style.CustomAlertDialog)
        val view = activity.layoutInflater.inflate(R.layout.dialog_referral_code, null)
        val etCode = view.findViewById<EditText>(R.id.etReferralCode)
        val btnSubmit = view.findViewById<Button>(R.id.btnSubmitReferral)

        builder.setView(view)
        val dialog = builder.create()

        btnSubmit.setOnClickListener {
            val code = etCode.text.toString().trim()
            if (code.length >= 4) {
                activity.lifecycleScope.launch {
                    try {
                        val db = Firebase.firestore
                        val localDb = AppDatabase.getDatabase(activity)
                        val currentUser = localDb.userDao().getCurrentUser() ?: return@launch

                        // First check if user already has a referrer
                        if (!currentUser.referredBy.isNullOrEmpty()) {
                            Toast.makeText(activity, "Du hast bereits einen Referral-Code eingelöst.", Toast.LENGTH_SHORT).show()
                            dialog.dismiss()
                            return@launch
                        }

                        // Validate against Firestore - find user who owns this referralCode
                        val query = db.collection("users")
                            .whereEqualTo("referralCode", code)
                            .limit(1)
                            .get()
                            .await()

                        if (!query.isEmpty) {
                            val referrerProfile = query.documents[0].toObject(UserProfile::class.java)
                            if (referrerProfile != null && referrerProfile.uid != currentUser.uid) {
                                // Valid referral! Update both locally and in Firestore
                                val updates = mapOf("referredBy" to referrerProfile.uid)
                                db.collection("users").document(currentUser.uid).update(updates).await()

                                val updatedUser = currentUser.copy(referredBy = referrerProfile.uid)
                                localDb.userDao().updateUser(updatedUser)

                                Toast.makeText(activity, "Referral-Code erfolgreich eingelöst! Danke an @${referrerProfile.save_username}", Toast.LENGTH_LONG).show()
                                dialog.dismiss()
                            } else {
                                Toast.makeText(activity, "Ungültiger Code oder eigener Code verwendet.", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            Toast.makeText(activity, "Referral-Code nicht gefunden.", Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: Exception) {
                        Toast.makeText(activity, "Fehler: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            } else {
                Toast.makeText(activity, "Bitte einen gültigen Code eingeben", Toast.LENGTH_SHORT).show()
            }
        }
        dialog.show()
    }

    fun showMainMenu(
        activity: AppCompatActivity,
        locationPermissionLauncher: ActivityResultLauncher<Array<String>>,
        mapPermissionLauncher: ActivityResultLauncher<Array<String>>
    ) {
        MenuFactory.createStandardMenu(activity, R.layout.bottom_sheet_main_menu) { view, dialog ->
            val btnClose = view.findViewById<ImageButton>(R.id.btnCloseMainMenuSheet)
            val btnUpdater = view.findViewById<ImageButton>(R.id.btnMainMenuUpdater)
            val tvUpdaterBadge = view.findViewById<TextView>(R.id.tvMainMenuUpdateBadge)
            val menuAppearance = view.findViewById<TextView>(R.id.menu_appearance)
            val menuCommunication = view.findViewById<TextView>(R.id.menu_communication)
            val menuSystemData = view.findViewById<TextView>(R.id.menu_system_data)
            val menuMap = view.findViewById<TextView>(R.id.menu_map_settings)
            val menuInfoSupport = view.findViewById<TextView>(R.id.menu_info_support)
            val menuContest = view.findViewById<TextView>(R.id.menu_contest)
            val menuVoucher = view.findViewById<TextView>(R.id.menu_voucher)
            val layoutReferral = view.findViewById<View>(R.id.menu_referral)

            val updaterBadgeJob = activity.lifecycleScope.launch {
                AppUpdateHelper.updateState.collectLatest { st ->
                    if (tvUpdaterBadge != null) {
                        if (st.hasUpdate && st.updateCount > 0) {
                            tvUpdaterBadge.text = if (st.updateCount > 99) "99+" else st.updateCount.toString()
                            tvUpdaterBadge.visibility = View.VISIBLE
                        } else {
                            tvUpdaterBadge.visibility = View.GONE
                        }
                    }
                }
            }
            dialog.setOnDismissListener { updaterBadgeJob.cancel() }

            btnUpdater?.setOnClickListener {
                dialog.dismiss()
                AppUpdateHelper.showUpdaterDialog(activity)
            }

            val sharedPrefs = activity.getSharedPreferences("user_data", Context.MODE_PRIVATE)
            val db = AppDatabase.getDatabase(activity)

            activity.lifecycleScope.launch {
                val user = db.userDao().getCurrentUser()
                val isGuest = user?.isGuest ?: (sharedPrefs.getString("save_username", "")?.startsWith("Gast_") == true)
                val identifier = GuestManager.getOrCreateIdentifier(activity)
                val hasParticipated = db.contestDao().getEntryByIdentifierAndCategory(identifier, "Your Luckynumber-Voucher") != null

                if (isGuest) {
                    layoutReferral?.visibility = View.GONE
                    menuCommunication?.isEnabled = false
                    menuCommunication?.alpha = 0.5f
                    menuCommunication?.setOnClickListener {
                        Toast.makeText(activity, "Diese Funktion ist für Gäste nicht verfügbar.", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    menuCommunication?.setOnClickListener { showCommunicationDialog(activity) }
                }

                // Contest Logic for both Guest and Member
                if (hasParticipated) {
                    menuContest?.alpha = 0.5f
                    menuContest?.setOnClickListener {
                        Toast.makeText(activity, "Bereits Teilgenommen, warte auf das nächste Gewinnspiel", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    menuContest?.setOnClickListener {
                        activity.startActivity(Intent(activity, ContestActivity::class.java))
                        dialog.dismiss()
                    }
                }

                // Voucher Logic (always accessible now)
                menuVoucher?.setOnClickListener {
                    activity.startActivity(Intent(activity, VoucherActivity::class.java))
                    dialog.dismiss()
                }

                menuAppearance?.setOnClickListener { showAppearanceDialog(activity) }
                menuSystemData?.setOnClickListener {
                    showSystemDataDialog(activity, locationPermissionLauncher)
                }
                menuMap?.setOnClickListener { showMapSettingsDialog(activity, mapPermissionLauncher) }
                menuInfoSupport?.setOnClickListener { showInfoSupportDialog(activity) }

                btnClose?.setOnClickListener { dialog.dismiss() }
            }
        }.show()
    }

    private fun showAppearanceDialog(activity: AppCompatActivity) {
        MenuFactory.createStandardMenu(activity, R.layout.bottom_sheet_appearance) { view, dialog ->
            val rgTheme = view.findViewById<RadioGroup>(R.id.rg_theme)
            val btnSave = view.findViewById<Button>(R.id.btn_save_theme)
            val btnClose = view.findViewById<ImageButton>(R.id.btn_close_appearance)

            val currentTheme = ThemeHelper.getSelectedTheme(activity)

            when (currentTheme) {
                ThemeHelper.MODE_LIGHT -> rgTheme.check(R.id.rb_light)
                ThemeHelper.MODE_DARK -> rgTheme.check(R.id.rb_dark)
                ThemeHelper.MODE_SYSTEM -> rgTheme.check(R.id.rb_system)
            }

            btnSave.setOnClickListener {
                val selectedTheme = when (rgTheme.checkedRadioButtonId) {
                    R.id.rb_light -> ThemeHelper.MODE_LIGHT
                    R.id.rb_dark -> ThemeHelper.MODE_DARK
                    else -> ThemeHelper.MODE_SYSTEM
                }
                ThemeHelper.applyTheme(activity, selectedTheme)
                Toast.makeText(activity, "Design wird angewendet...", Toast.LENGTH_SHORT).show()
                dialog.dismiss()
                activity.recreate()
            }
            btnClose.setOnClickListener { dialog.dismiss() }
        }.show()
    }

    fun showCommunicationDialog(activity: AppCompatActivity) {
        MenuFactory.createStandardMenu(activity, R.layout.bottom_sheet_communication) { view, dialog ->
            val sharedPrefs = activity.getSharedPreferences("notification_prefs", Context.MODE_PRIVATE)
            val sShowStatus = view.findViewById<SwitchCompat>(R.id.switch_show_status)
            val sFriendRequests = view.findViewById<SwitchCompat>(R.id.switch_friend_requests)
            val sMessages = view.findViewById<SwitchCompat>(R.id.switch_messages)
            val sTrainingReminder = view.findViewById<SwitchCompat>(R.id.switch_training_reminder)
            val sTrainingInvites = view.findViewById<SwitchCompat>(R.id.switch_training_invites)
            val sLimitReached = view.findViewById<SwitchCompat>(R.id.switch_limit_reached)
            val sAppUpdates = view.findViewById<SwitchCompat>(R.id.switch_app_updates)
            val tvAppUpdateStatus = view.findViewById<TextView>(R.id.tvAppUpdateNotifStatus)
            val btnCheckUpdate = view.findViewById<Button>(R.id.btnCheckUpdateFromNotifMenu)
            val btnClose = view.findViewById<ImageButton>(R.id.btnCloseNotificationsSheet)

            fun updateAppUpdateStatusLabel(enabled: Boolean) {
                val lastCheckMs = AppUpdateHelper.getLastCheckedAtMillis(activity)
                val lastSrc = AppUpdateHelper.getLastCheckedSource(activity)
                tvAppUpdateStatus?.text = if (enabled) {
                    if (lastCheckMs > 0L) {
                        val ts = AppUpdateHelper.formatBerlinTimestamp(lastCheckMs)
                        val srcPart = if (lastSrc.isNotBlank()) " · Quelle: $lastSrc" else ""
                        "Automatische Hinweise aktiv (6-Std.-Takt & Start-Check > 15 Min.) · Zuletzt ausgelesen: $ts$srcPart"
                    } else {
                        "Automatische Hinweise aktiv (6-Std.-Takt & Start-Check > 15 Min.) · noch keine erfolgreiche Prüfung durchgeführt"
                    }
                } else {
                    "Automatische Update-Hinweise deaktiviert (manuelle Prüfung im App-Updater bleibt sofort nutzbar)"
                }
            }

            sShowStatus?.isChecked = sharedPrefs.getBoolean("show_status", true)
            sFriendRequests?.isChecked = sharedPrefs.getBoolean("notify_friend_requests", true)
            sMessages?.isChecked = sharedPrefs.getBoolean("notify_messages", true)
            sTrainingReminder?.isChecked = sharedPrefs.getBoolean("notify_training_reminder", true)
            sTrainingInvites?.isChecked = sharedPrefs.getBoolean("notify_training_invites", true)
            sLimitReached?.isChecked = sharedPrefs.getBoolean("notify_limit_reached", true)
            val appUpdatesEnabled = sharedPrefs.getBoolean(com.example.fitnesskindv6.ai.NotificationHelper.PREF_NOTIFY_APP_UPDATES, true)
            sAppUpdates?.isChecked = appUpdatesEnabled
            updateAppUpdateStatusLabel(appUpdatesEnabled)

            val listener = CompoundButton.OnCheckedChangeListener { buttonView, isChecked ->
                val key = when (buttonView.id) {
                    R.id.switch_show_status -> "show_status"
                    R.id.switch_friend_requests -> "notify_friend_requests"
                    R.id.switch_messages -> "notify_messages"
                    R.id.switch_training_reminder -> "notify_training_reminder"
                    R.id.switch_training_invites -> "notify_training_invites"
                    R.id.switch_limit_reached -> "notify_limit_reached"
                    R.id.switch_app_updates -> com.example.fitnesskindv6.ai.NotificationHelper.PREF_NOTIFY_APP_UPDATES
                    else -> ""
                }
                if (key.isNotEmpty()) {
                    sharedPrefs.edit().putBoolean(key, isChecked).apply()
                    if (key == "show_status") {
                        val userData = activity.getSharedPreferences("user_data", Context.MODE_PRIVATE)
                        val uid = userData.getString("uid", null)
                        if (uid != null) {
                            Firebase.firestore.collection("users").document(uid).update("showStatus", isChecked)
                        }
                    } else if (key == com.example.fitnesskindv6.ai.NotificationHelper.PREF_NOTIFY_APP_UPDATES) {
                        AppUpdateCheckWorker.syncSchedule(activity)
                        if (isChecked) {
                            AppUpdateHelper.clearNotifiedSignature(activity)
                            activity.lifecycleScope.launch {
                                AppUpdateHelper.checkForUpdatesNow(activity, isManual = true)
                                updateAppUpdateStatusLabel(true)
                            }
                        } else {
                            com.example.fitnesskindv6.ai.NotificationHelper.cancelAppUpdateNotification(activity)
                        }
                        updateAppUpdateStatusLabel(isChecked)
                    }
                }
            }

            sShowStatus?.setOnCheckedChangeListener(listener)
            sFriendRequests?.setOnCheckedChangeListener(listener)
            sMessages?.setOnCheckedChangeListener(listener)
            sTrainingReminder?.setOnCheckedChangeListener(listener)
            sTrainingInvites?.setOnCheckedChangeListener(listener)
            sLimitReached?.setOnCheckedChangeListener(listener)
            sAppUpdates?.setOnCheckedChangeListener(listener)
            btnCheckUpdate?.setOnClickListener {
                dialog.dismiss()
                AppUpdateHelper.showUpdaterDialog(activity, forceManualCheck = true)
            }
            btnClose?.setOnClickListener { dialog.dismiss() }
        }.show()
    }

    fun showSystemDataDialog(activity: AppCompatActivity, locationLauncher: ActivityResultLauncher<Array<String>>) {
        MenuFactory.createStandardMenu(activity, R.layout.bottom_sheet_system_data) { view, dialog ->
            val sharedPrefs = activity.getSharedPreferences("gps_prefs", Context.MODE_PRIVATE)
            val fusedLocationClient = LocationServices.getFusedLocationProviderClient(activity)

            val sGps = view.findViewById<SwitchCompat>(R.id.swLocationToggle)
            val btnClose = view.findViewById<ImageButton>(R.id.btn_close_system)
            val tvConnection = view.findViewById<TextView>(R.id.tvConnectionStatus)
            val ivConnection = view.findViewById<ImageView>(R.id.ivConnectionIcon)
            val tvLocation = view.findViewById<TextView>(R.id.tvCurrentAddress)
            val btnRefreshLoc = view.findViewById<ImageButton>(R.id.btnRefreshLocation)
            val layoutLocation = view.findViewById<View>(R.id.layoutCurrentAddress)
            val btnQuickCheckIn = view.findViewById<Button>(R.id.btnQuickCheckIn)

            updateInternetStatus(activity, tvConnection, ivConnection)
            val cm = activity.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            val networkCallback = object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(n: android.net.Network) { activity.runOnUiThread { updateInternetStatus(activity, tvConnection, ivConnection) } }
                override fun onLost(n: android.net.Network) { activity.runOnUiThread { updateInternetStatus(activity, tvConnection, ivConnection) } }
            }
            cm.registerDefaultNetworkCallback(networkCallback)

            val hasFineLoc = ContextCompat.checkSelfPermission(activity, android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
            sGps?.isChecked = hasFineLoc && sharedPrefs.getBoolean("gps_checkin_enabled", false)

            val locationCallback = object : com.google.android.gms.location.LocationCallback() {
                override fun onLocationResult(result: com.google.android.gms.location.LocationResult) {
                    result.lastLocation?.let { location ->
                        updateAddressFromLocation(activity, location, tvLocation)
                        activity.lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                            val db = AppDatabase.getDatabase(activity)
                            val studios = db.studioDao().getAllStudios()
                            val activeCheckIn = db.checkInDao().getActiveCheckIn()
                            val nearbyStudio = studios.find { s ->
                                val sLoc = android.location.Location("").apply { latitude = s.latitude; longitude = s.longitude }
                                location.distanceTo(sLoc) < 200
                            }
                            activity.runOnUiThread {
                                if (activeCheckIn != null) {
                                    tvLocation?.text = activity.getString(R.string.system_studio_detected, activeCheckIn.studioName)
                                    tvLocation?.setTextColor(Color.parseColor("#4CAF50"))
                                    btnQuickCheckIn?.visibility = View.GONE
                                } else if (nearbyStudio != null) {
                                    tvLocation?.text = activity.getString(R.string.system_studio_detected, nearbyStudio.name)
                                    tvLocation?.setTextColor(Color.parseColor("#4CAF50"))
                                    btnQuickCheckIn?.visibility = View.VISIBLE
                                    btnQuickCheckIn?.setOnClickListener {
                                        val intent = Intent(activity, CheckInReceiver::class.java).apply {
                                            action = "com.example.fitnesskindv6.ACTION_CHECK_IN"
                                            putExtra("STUDIO_NAME", nearbyStudio.name)
                                        }
                                        activity.sendBroadcast(intent)
                                        btnQuickCheckIn.visibility = View.GONE
                                    }
                                } else {
                                    tvLocation?.setTextColor(Color.GRAY)
                                    btnQuickCheckIn?.visibility = View.GONE
                                }
                            }
                        }
                    }
                }
            }

            if (sGps?.isChecked == true) {
                layoutLocation?.visibility = View.VISIBLE
                val req = com.google.android.gms.location.LocationRequest.Builder(com.google.android.gms.location.Priority.PRIORITY_HIGH_ACCURACY, 5000).build()
                try { fusedLocationClient.requestLocationUpdates(req, locationCallback, android.os.Looper.getMainLooper()) } catch (e: SecurityException) {}
            } else {
                layoutLocation?.visibility = View.GONE
            }

            btnRefreshLoc?.setOnClickListener {
                val rotate = android.view.animation.RotateAnimation(0f, 360f, android.view.animation.Animation.RELATIVE_TO_SELF, 0.5f, android.view.animation.Animation.RELATIVE_TO_SELF, 0.5f)
                rotate.duration = 800
                btnRefreshLoc.startAnimation(rotate)
                if (ContextCompat.checkSelfPermission(activity, android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    fusedLocationClient.lastLocation.addOnSuccessListener { it?.let { updateAddressFromLocation(activity, it, tvLocation) } }
                }
            }

            sGps?.setOnClickListener {
                if (sGps.isChecked) {
                    sGps.isChecked = false
                    val perms = mutableListOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)
                    if (!BuildConfig.IS_PLAY_STORE_BUILD && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                        perms.add(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    }
                    locationLauncher.launch(perms.toTypedArray())
                } else {
                    sharedPrefs.edit().putBoolean("gps_checkin_enabled", false).apply()
                    if (!BuildConfig.IS_PLAY_STORE_BUILD) {
                        try {
                            activity.stopService(Intent(activity, GpsWelcomeService::class.java))
                        } catch (_: Exception) {}
                    }
                    fusedLocationClient.removeLocationUpdates(locationCallback)
                    layoutLocation?.visibility = View.GONE
                }
            }

            val layoutLanguage = view.findViewById<View>(R.id.layoutLanguageSection)
            val tvSelectedLang = view.findViewById<TextView>(R.id.tvSelectedLanguageValue)
            val activeLangCode = AppLanguageManager.getActiveLanguage()
            val langDisplay = ScriptBidiHelper.formatForDisplay(
                AppLanguageManager.getLanguageDisplayName(activeLangCode),
                activeLangCode
            )
            tvSelectedLang?.text = langDisplay
            layoutLanguage?.setOnClickListener {
                dialog.dismiss()
                showLanguagePickerDialog(activity)
            }

            val btnDeleteOwnAccount = view.findViewById<Button>(R.id.btnDeleteOwnAccount)
            btnDeleteOwnAccount?.setOnClickListener {
                showDeleteOwnAccountFlow(activity, dialog)
            }

            dialog.setOnDismissListener {
                cm.unregisterNetworkCallback(networkCallback)
                fusedLocationClient.removeLocationUpdates(locationCallback)
            }
            btnClose?.setOnClickListener { dialog.dismiss() }
        }.show()
    }

    fun showLanguagePickerDialog(activity: AppCompatActivity) {
        MenuFactory.createStandardMenu(activity, R.layout.bottom_sheet_language_picker) { view, dialog ->
            val btnClose = view.findViewById<ImageButton>(R.id.btnCloseLanguagePicker)
            val tvSyncStatus = view.findViewById<TextView>(R.id.tvLanguageSyncStatus)
            val listContainer = view.findViewById<LinearLayout>(R.id.layoutLanguageListContainer)

            val manifest = AppLanguageManager.manifestState.value
            val currentCode = AppLanguageManager.getActiveLanguage()
            tvSyncStatus?.text = if (manifest.isSyncedFromCloud && manifest.version > 0L) {
                activity.getString(R.string.system_languages_cloud_synced, manifest.version.toInt())
            } else {
                activity.getString(R.string.system_languages_local_fallback)
            }

            val density = activity.resources.displayMetrics.density
            fun dp(v: Int): Int = (v * density).toInt()

            val primaryColor = ThemeHelper.getColorFromAttr(activity, R.attr.text_primary)
            val secondaryColor = ThemeHelper.getColorFromAttr(activity, R.attr.text_secondary)
            val accentRed = ThemeHelper.getColorFromAttr(activity, R.attr.selected_red)
            val dividerCol = ThemeHelper.getColorFromAttr(activity, R.attr.divider_color)

            listContainer?.removeAllViews()
            manifest.enabledLanguages.forEachIndexed { idx, opt ->
                val isSelected = opt.code.equals(currentCode, ignoreCase = true)
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    setPadding(dp(12), dp(12), dp(12), dp(12))
                    val outVal = android.util.TypedValue()
                    activity.theme.resolveAttribute(android.R.attr.selectableItemBackground, outVal, true)
                    setBackgroundResource(outVal.resourceId)
                    isClickable = true
                    isFocusable = true
                    layoutDirection = if (AppLanguageManager.isRtlActive()) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
                }

                val textCol = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }

                val tvNative = TextView(activity).apply {
                    text = ScriptBidiHelper.formatForDisplay(opt.nativeName, opt.code)
                    textSize = 16.5f
                    setTextColor(if (isSelected) accentRed else primaryColor)
                    setTypeface(null, if (isSelected) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
                    ScriptBidiHelper.applyToTextView(this, opt.code)
                }

                val metaParts = mutableListOf(opt.name.substringBefore("–").trim(), opt.code.uppercase(java.util.Locale.ROOT), opt.script)
                if (opt.rtl) metaParts.add("RTL")
                val tvMeta = TextView(activity).apply {
                    text = metaParts.joinToString(" · ")
                    textSize = 12f
                    setTextColor(secondaryColor)
                    setPadding(0, dp(2), 0, 0)
                }

                textCol.addView(tvNative)
                textCol.addView(tvMeta)
                row.addView(textCol)

                val tvCheck = TextView(activity).apply {
                    text = if (isSelected) "✓" else ""
                    textSize = 20f
                    setTextColor(accentRed)
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    setPadding(dp(10), 0, dp(4), 0)
                }
                row.addView(tvCheck)

                row.setOnClickListener {
                    dialog.dismiss()
                    if (!isSelected) {
                        AppLanguageManager.setSelectedLanguage(activity, opt.code) {
                            activity.runOnUiThread {
                                val changedMsg = ScriptBidiHelper.formatForDisplay(
                                    activity.getString(R.string.system_languages_changed_toast, opt.nativeName),
                                    opt.code
                                )
                                Toast.makeText(activity, changedMsg, Toast.LENGTH_SHORT).show()
                                activity.recreate()
                            }
                        }
                    }
                }

                listContainer?.addView(row)
                if (idx < manifest.enabledLanguages.lastIndex) {
                    val div = View(activity).apply {
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
                        setBackgroundColor(dividerCol)
                    }
                    listContainer?.addView(div)
                }
            }

            btnClose?.setOnClickListener { dialog.dismiss() }
        }.show()
    }

    private fun showDeleteOwnAccountFlow(activity: AppCompatActivity, parentDialog: android.app.Dialog) {
        val currentFbUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
        if (currentFbUser == null) {
            Toast.makeText(activity, "Bitte melde dich zuerst an, um dein Konto zu löschen.", Toast.LENGTH_LONG).show()
            return
        }
        val input = EditText(activity).apply {
            hint = "LÖSCHEN eingeben"
            setSingleLine(true)
        }
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (18 * activity.resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        AlertDialog.Builder(activity)
            .setTitle("Konto dauerhaft löschen?")
            .setMessage(
                "Folgende Daten werden sofort und unwiderruflich gelöscht:\n" +
                    "• Dein FitnessKind-Login und dein Nutzerprofil\n" +
                    "• Deine Trainingspläne, Verläufe und Benachrichtigungen\n" +
                    "• Dein Profilbild sowie BitMe-Selfies und Renders\n\n" +
                    "Hinweis: Bestehende Studioverträge und gesetzliche Rechnungsbelege beim Studio bleiben unberührt.\n\n" +
                    "Tippe zur Bestätigung das Wort LÖSCHEN ein:"
            )
            .setView(container)
            .setNegativeButton("Abbrechen", null)
            .setPositiveButton("Unwiderruflich löschen") { _, _ ->
                val typed = input.text?.toString()?.trim().orEmpty()
                if (!typed.equals("LÖSCHEN", ignoreCase = true) && !typed.equals("LOESCHEN", ignoreCase = true)) {
                    Toast.makeText(activity, "Abbruch: Bitte exakt LÖSCHEN eingeben.", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                Toast.makeText(activity, "Konto wird gelöscht…", Toast.LENGTH_SHORT).show()
                activity.lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    val result = FitnessKindAuthBridge.deleteOwnAccount(typed)
                    if (result.ok) {
                        try {
                            val db = AppDatabase.getDatabase(activity)
                            db.userDao().getCurrentUser()?.let { db.userDao().deleteUser(it) }
                        } catch (_: Exception) {}
                        try {
                            activity.getSharedPreferences("login_prefs", Context.MODE_PRIVATE).edit().clear().apply()
                            activity.getSharedPreferences("gps_prefs", Context.MODE_PRIVATE).edit().clear().apply()
                        } catch (_: Exception) {}
                        try {
                            com.google.firebase.auth.FirebaseAuth.getInstance().signOut()
                        } catch (_: Exception) {}
                        activity.runOnUiThread {
                            try { parentDialog.dismiss() } catch (_: Exception) {}
                            Toast.makeText(activity, result.errorGerman.ifBlank { "Dein Konto wurde dauerhaft gelöscht." }, Toast.LENGTH_LONG).show()
                            val intent = Intent(activity, LoginActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                            }
                            activity.startActivity(intent)
                            activity.finish()
                        }
                    } else {
                        activity.runOnUiThread {
                            Toast.makeText(activity, result.errorGerman.ifBlank { "Kontolöschung fehlgeschlagen." }, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
            .show()
    }

    private fun updateAddressFromLocation(activity: AppCompatActivity, location: android.location.Location, tv: TextView?) {
        val geocoder = android.location.Geocoder(activity, Locale.getDefault())
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            geocoder.getFromLocation(location.latitude, location.longitude, 1) { addresses ->
                activity.runOnUiThread {
                    if (addresses.isNotEmpty()) {
                        val addr = addresses[0]
                        val city = addr.locality ?: addr.subAdminArea ?: "Unbekannt"
                        val street = addr.thoroughfare ?: ""
                        tv?.text = if (street.isNotEmpty()) "$street, $city" else city
                    }
                }
            }
        } else {
            try {
                val addresses = geocoder.getFromLocation(location.latitude, location.longitude, 1)
                if (!addresses.isNullOrEmpty()) {
                    val addr = addresses[0]
                    val city = addr.locality ?: addr.subAdminArea ?: "Unbekannt"
                    val street = addr.thoroughfare ?: ""
                    tv?.text = if (street.isNotEmpty()) "$street, $city" else city
                }
            } catch (e: Exception) { tv?.text = "Fehler bei Ortssuche" }
        }
    }

    private fun updateInternetStatus(context: Context, tv: TextView?, iv: ImageView?) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val nw = cm.activeNetwork
        val actNw = cm.getNetworkCapabilities(nw)
        val isConnected = actNw != null && (actNw.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) || actNw.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR))
        if (isConnected) {
            tv?.text = "Verbunden"; tv?.setTextColor(context.getColor(android.R.color.holo_green_dark))
            iv?.setImageResource(android.R.drawable.presence_online); iv?.setColorFilter(context.getColor(android.R.color.holo_green_dark))
        } else {
            tv?.text = "Getrennt"; tv?.setTextColor(context.getColor(android.R.color.holo_red_dark))
            iv?.setImageResource(android.R.drawable.presence_offline); iv?.setColorFilter(context.getColor(android.R.color.holo_red_dark))
        }
    }

    fun showMapSettingsDialog(activity: AppCompatActivity, mapLauncher: ActivityResultLauncher<Array<String>>) {
        MenuFactory.createStandardMenu(activity, R.layout.bottom_sheet_map_settings) { view, dialog ->
            val sharedPrefs = activity.getSharedPreferences("security_prefs", Context.MODE_PRIVATE)
            val sShowOnMap = view.findViewById<SwitchCompat>(R.id.switch_show_on_map)
            val btnClose = view.findViewById<ImageButton>(R.id.btnCloseMapSettingsSheet)
            val layoutEditBitMe = view.findViewById<View>(R.id.layout_edit_bitme)

            sShowOnMap?.isChecked = sharedPrefs.getBoolean("security_show_on_map", false)
            sShowOnMap?.setOnCheckedChangeListener { switch, isChecked ->
                if (isChecked) {
                    if (ContextCompat.checkSelfPermission(activity, android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        sharedPrefs.edit().putBoolean("security_show_on_map", true).apply()
                        if (activity is ProfileActivity) activity.callUpdateMapVisibility(true)
                    } else {
                        switch.isChecked = false
                        mapLauncher.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
                    }
                } else {
                    sharedPrefs.edit().putBoolean("security_show_on_map", false).apply()
                    if (activity is ProfileActivity) activity.callUpdateMapVisibility(false)
                }
            }
            layoutEditBitMe?.setOnClickListener {
                activity.startActivity(Intent(activity, BitMeEditorActivity::class.java))
                dialog.dismiss()
            }
            btnClose?.setOnClickListener { dialog.dismiss() }
        }.show()
    }

    fun showInfoSupportDialog(activity: AppCompatActivity) {
        MenuFactory.createStandardMenu(activity, R.layout.bottom_sheet_info_support) { view, dialog ->
            LegalTextsHelper.bindInfoSupportSheet(activity, view)
            val btnClose = view.findViewById<ImageButton>(R.id.btn_close_info)
            val containerStudioCards = view.findViewById<LinearLayout>(R.id.containerStudioCards)
            val items = listOf(
                Triple(view.findViewById<LinearLayout>(R.id.headerAgb), view.findViewById<View>(R.id.contentAgb), view.findViewById<ImageView>(R.id.ivArrowAgb)),
                Triple(view.findViewById<LinearLayout>(R.id.headerPrivacy), view.findViewById<View>(R.id.contentPrivacy), view.findViewById<ImageView>(R.id.ivArrowPrivacy)),
                Triple(view.findViewById<LinearLayout>(R.id.headerHouseRules), view.findViewById<View>(R.id.contentHouseRules), view.findViewById<ImageView>(R.id.ivArrowHouseRules)),
                Triple(view.findViewById<LinearLayout>(R.id.headerImprint), view.findViewById<View>(R.id.contentImprint), view.findViewById<ImageView>(R.id.ivArrowImprint)),
                Triple(view.findViewById<LinearLayout>(R.id.headerContact), view.findViewById<View>(R.id.contentContact), view.findViewById<ImageView>(R.id.ivArrowContact))
            )
            items.forEach { (header, content, arrow) ->
                header?.setOnClickListener {
                    if (content?.visibility == View.VISIBLE) {
                        content.visibility = View.GONE
                        arrow?.setImageResource(R.drawable.ic_plus)
                    } else {
                        items.forEach { it.second?.visibility = View.GONE; it.third?.setImageResource(R.drawable.ic_plus) }
                        content?.visibility = View.VISIBLE
                        arrow?.setImageResource(R.drawable.ic_minus)
                        if (header.id == R.id.headerContact) {
                            setupContactCategory(activity, view)
                            loadStudioContactCards(activity, containerStudioCards)
                        }
                    }
                }
            }
            btnClose?.setOnClickListener { dialog.dismiss() }
        }.show()
    }

    private fun setupContactCategory(activity: AppCompatActivity, view: View) {
        val brand = CloudContentSyncManager.brandProfile.value
        val brandName = brand.shortName.ifBlank { "Studio" }
        view.findViewById<TextView>(R.id.tvContactEmail)?.setOnClickListener {
            if (brand.email.isBlank()) {
                Toast.makeText(activity, "Kontakt-E-Mail liegt noch nicht vor – bitte an das Studio wenden.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            showExitConfirmation(activity, activity.getString(R.string.topic_email)) {
                activity.startActivity(Intent(Intent.ACTION_SENDTO).apply {
                    data = Uri.parse("mailto:${brand.email}")
                    putExtra(Intent.EXTRA_SUBJECT, "Support Anfrage - $brandName App")
                })
            }
        }
        view.findViewById<TextView>(R.id.tvContactWeb)?.setOnClickListener {
            if (brand.website.isBlank()) {
                Toast.makeText(activity, "Studio-Webseite liegt noch nicht vor – bitte an das Studio wenden.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val safeUrl = if (brand.website.startsWith("http", ignoreCase = true)) brand.website else "https://${brand.website}"
            showExitConfirmation(activity, activity.getString(R.string.topic_web)) {
                activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)))
            }
        }
    }

    private fun showExitConfirmation(activity: AppCompatActivity, topic: String, onConfirm: () -> Unit) {
        AlertDialog.Builder(activity)
            .setTitle(R.string.exit_confirmation_title)
            .setMessage(activity.getString(R.string.exit_confirmation_message, topic))
            .setPositiveButton(R.string.exit_confirmation_yes) { _, _ -> onConfirm() }
            .setNegativeButton(R.string.exit_confirmation_no, null).show()
    }

    private fun loadStudioContactCards(activity: AppCompatActivity, container: LinearLayout?) {
        container?.removeAllViews()
        activity.lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val db = AppDatabase.getDatabase(activity)
            val studios = db.studioDao().getAllStudios()
            val currentUser = db.userDao().getCurrentUser()
            val sorted = if (currentUser == null) studios.sortedBy { it.name } else studios.sortedByDescending { it.isFavorite }
            activity.runOnUiThread {
                sorted.forEach { studio ->
                    val card = activity.layoutInflater.inflate(R.layout.item_studio_contact_card, container, false)
                    card.findViewById<TextView>(R.id.tvStudioName).text = studio.name
                    card.findViewById<TextView>(R.id.tvStudioAddress).text = studio.address
                    val phoneTv = card.findViewById<TextView>(R.id.tvPhoneNumber)
                    if (studio.phone.isNotEmpty()) {
                        phoneTv.text = activity.getString(R.string.info_contact_phone, studio.phone)
                        phoneTv.setOnClickListener {
                            showExitConfirmation(activity, activity.getString(R.string.topic_call)) {
                                activity.startActivity(Intent(Intent.ACTION_DIAL).apply { data = Uri.parse("tel:${studio.phone}") })
                            }
                        }
                    } else phoneTv.visibility = View.GONE
                    card.findViewById<TextView>(R.id.btnViewOnMap).setOnClickListener {
                        showExitConfirmation(activity, activity.getString(R.string.topic_map)) {
                            val uri = Uri.parse("geo:0,0?q=${Uri.encode(studio.address)}")
                            activity.startActivity(Intent(Intent.ACTION_VIEW, uri).apply { setPackage("com.google.android.apps.maps") })
                        }
                    }
                    val reviewsBtn = card.findViewById<TextView>(R.id.btnReviews)
                    if (studio.reviewUrl.isNotEmpty()) {
                        reviewsBtn.setOnClickListener {
                            showExitConfirmation(activity, activity.getString(R.string.topic_reviews)) {
                                activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(studio.reviewUrl)))
                            }
                        }
                    } else reviewsBtn.visibility = View.GONE
                    container?.addView(card)
                }
            }
        }
    }

    fun showOtherUserProfile(activity: AppCompatActivity, userProfile: UserProfile, lifecycleOwner: LifecycleOwner) {
        val intent = Intent(activity, OtherUserProfileActivity::class.java).apply {
            putExtra("user_profile", userProfile)
        }
        activity.startActivity(intent)
    }

    private fun showOtherSteckbriefDialog(activity: AppCompatActivity, targetProfile: UserProfile) {
        MenuFactory.createStandardMenu(activity, R.layout.bottom_steckbrief_menu) { view, dialog ->
            val tvTitle = view.findViewById<TextView>(R.id.tvSteckbriefTitle)
            if (tvTitle != null) tvTitle.text = "Steckbrief von @${targetProfile.save_username}"
            view.findViewById<ImageView>(R.id.ivSteckbriefAvatar)?.let { ivAvatar ->
                ivAvatar.visibility = View.VISIBLE
                UserUIHelper.loadProfileAvatar(ivAvatar, targetProfile, 10)
            }
            val tvSteckbriefContent = view.findViewById<TextView>(R.id.tvSteckbriefContent)
            tvSteckbriefContent.text = targetProfile.bio.ifEmpty { "Noch keine Biografie verfasst..." }

            val containerTikTok = view.findViewById<View>(R.id.containerTikTokSteckbrief)
            val tvTikTokHandle = view.findViewById<TextView>(R.id.tvTikTokHandle)
            val containerX = view.findViewById<View>(R.id.containerXSteckbrief)
            val tvXHandle = view.findViewById<TextView>(R.id.tvXHandle)
            val containerInstagram = view.findViewById<View>(R.id.containerInstagramSteckbrief)
            val tvInstagramHandle = view.findViewById<TextView>(R.id.tvInstagramHandle)
            val tvNoSocial = view.findViewById<TextView>(R.id.tvNoSocialMedia)
            val llStudiosList = view.findViewById<LinearLayout>(R.id.llStudiosList)

            tvTikTokHandle.text = "@${targetProfile.tiktok}"
            tvXHandle.text = "@${targetProfile.xPlatform}"
            tvInstagramHandle.text = "@${targetProfile.instagram}"

            containerTikTok.visibility = if (targetProfile.tiktok.isNotEmpty()) View.VISIBLE else View.GONE
            containerX.visibility = if (targetProfile.xPlatform.isNotEmpty()) View.VISIBLE else View.GONE
            containerInstagram.visibility = if (targetProfile.instagram.isNotEmpty()) View.VISIBLE else View.GONE
            tvNoSocial.visibility = if (targetProfile.tiktok.isEmpty() && targetProfile.xPlatform.isEmpty() && targetProfile.instagram.isEmpty()) View.VISIBLE else View.GONE

            fun showRedirectDialog(platform: String, url: String) {
                AlertDialog.Builder(activity)
                    .setMessage("Du bist dabei FitnessKind zu verlassen. Weiter zu $platform?")
                    .setPositiveButton("Fortfahren") { _, _ -> activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    .setNegativeButton("Abbrechen", null).show()
            }

            containerTikTok.setOnClickListener { showRedirectDialog("TikTok", "https://www.tiktok.com/@${targetProfile.tiktok}") }
            containerX.setOnClickListener { showRedirectDialog("X", "https://twitter.com/${targetProfile.xPlatform}") }
            containerInstagram.setOnClickListener { showRedirectDialog("Instagram", "https://www.instagram.com/${targetProfile.instagram}") }

            llStudiosList.removeAllViews()
            targetProfile.studios.forEach { studioName ->
                val tv = TextView(activity).apply {
                    text = studioName; setTextColor(Color.WHITE); setBackgroundResource(R.drawable.bg_status_input)
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, 8) }
                    setPadding(32, 32, 32, 32)
                }
                llStudiosList.addView(tv)
            }
            view.findViewById<ImageButton>(R.id.btnCloseSteckbriefSheet).setOnClickListener { dialog.dismiss() }
        }.show()
    }

    fun showOtherUserOptionsMenu(activity: AppCompatActivity, targetProfile: UserProfile, lifecycleOwner: LifecycleOwner) {
        val db = Firebase.firestore
        val localDb = AppDatabase.getDatabase(activity)
        MenuFactory.createStandardMenu(activity, R.layout.bottom_other_user_options) { view, dialog ->
            view.findViewById<TextView>(R.id.tvOptionMenuTitle).text = "@${targetProfile.save_username}"
            val optionBlock = view.findViewById<TextView>(R.id.optionBlock)
            val optionMute = view.findViewById<TextView>(R.id.optionMute)
            val optionReport = view.findViewById<TextView>(R.id.optionReport)
            val optionEdit = view.findViewById<TextView>(R.id.optionEdit)
            val optionRemoveFriend = view.findViewById<TextView>(R.id.optionRemoveFriend)

            lifecycleOwner.lifecycleScope.launch {
                val currentUser = localDb.userDao().getCurrentUser()
                optionEdit.visibility = if (currentUser?.isAdmin == true) View.VISIBLE else View.GONE
            }

            optionBlock.setOnClickListener { Toast.makeText(activity, "Blockiert", Toast.LENGTH_SHORT).show(); dialog.dismiss() }
            optionMute.setOnClickListener { Toast.makeText(activity, "Stummgeschaltet", Toast.LENGTH_SHORT).show(); dialog.dismiss() }
            optionReport.setOnClickListener { Toast.makeText(activity, "Gemeldet", Toast.LENGTH_SHORT).show(); dialog.dismiss() }
            optionRemoveFriend?.setOnClickListener {
                AlertDialog.Builder(activity, R.style.CustomAlertDialog)
                    .setTitle("Freund entfernen")
                    .setMessage("Möchtest du @${targetProfile.save_username} wirklich aus deiner Freundesliste entfernen?")
                    .setPositiveButton("Entfernen") { _, _ ->
                        lifecycleOwner.lifecycleScope.launch {
                            val currentUser = localDb.userDao().getCurrentUser() ?: return@launch
                            val myUid = currentUser.uid
                            val otherUid = targetProfile.uid
                            
                            val sortedList = listOf(myUid, otherUid).sorted()
                            val docId = "${sortedList[0]}_${sortedList[1]}"
                            
                            db.collection("friendships").document(docId).delete()
                                .addOnSuccessListener {
                                    // Atomic Counters Update
                                    val myRef = db.collection("users").document(myUid)
                                    val otherRef = db.collection("users").document(otherUid)
                                    
                                    db.runBatch { batch ->
                                        batch.update(myRef, "friendCount", FieldValue.increment(-1))
                                        batch.update(otherRef, "friendCount", FieldValue.increment(-1))
                                    }

                                    Toast.makeText(activity, "Freund entfernt", Toast.LENGTH_SHORT).show()
                                    dialog.dismiss()
                                }
                                .addOnFailureListener {
                                    Toast.makeText(activity, "Fehler beim Entfernen", Toast.LENGTH_SHORT).show()
                                }
                        }
                    }
                    .setNegativeButton("Abbrechen", null)
                    .show()
            }
            view.findViewById<ImageButton>(R.id.btnCloseOptionMenuSheet).setOnClickListener { dialog.dismiss() }
        }.show()
    }
}