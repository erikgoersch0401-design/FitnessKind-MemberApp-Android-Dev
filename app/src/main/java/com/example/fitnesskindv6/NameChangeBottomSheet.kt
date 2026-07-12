package com.example.fitnesskindv6

import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.widget.SwitchCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class NameChangeBottomSheet : BottomSheetDialogFragment() {

    private val db by lazy { AppDatabase.getDatabase(requireContext()) }
    private var isAdmin = false

    private val allStatus = listOf("Trainer", "Studioleitung", "Admin")
    private var allRoles = listOf("Model", "Athlet", "Influencer", "Sponsor")
    
    private var selectedStatus = mutableListOf<String>()
    private var selectedRoles = mutableListOf<String>()
    private var userGender = "keine Angabe"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NORMAL, R.style.CustomBottomSheetDialogTheme)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.bottom_name_change, container, false)

        val etUsername = view.findViewById<EditText>(R.id.etUsername)
        val etDisplayName = view.findViewById<EditText>(R.id.etDisplayName)
        val btnSave = view.findViewById<Button>(R.id.btnSaveNames)
        val btnClose = view.findViewById<Button>(R.id.btn_close_name_change)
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

        lifecycleScope.launch {
            val currentUserLocal = db.userDao().getCurrentUser() ?: return@launch
            isAdmin = currentUserLocal.userLabel == "Admin"
            
            if (isAdmin) {
                layoutAdminOnly.visibility = View.VISIBLE
            } else {
                layoutAdminOnly.visibility = View.GONE
            }

            // Load full profile from Firestore to get statusList and rolesList
            try {
                val currentUserDoc = Firebase.firestore.collection("users").document(currentUserLocal.username).get().await()
                val currentUser = currentUserDoc.toObject(UserProfile::class.java) ?: UserProfile(
                    username = currentUserLocal.username,
                    profileName = currentUserLocal.displayName,
                    userLabel = currentUserLocal.userLabel,
                    isVerified = currentUserLocal.isVerified
                )
                
                userGender = currentUser.gender
                applyGenderSuffixes()

                selectedStatus = currentUser.statusList.toMutableList()
                selectedRoles = currentUser.rolesList.toMutableList()
                tvSelectedGender.text = userGender
                updateLabelsUI(tvSelectedStatus, tvSelectedRoles)

                val currentUsername = currentUser.username
                val currentDisplayName = currentUser.profileName
                
                val lastDisplayNameChange = currentUserLocal.lastDisplayNameChange
                val currentTime = System.currentTimeMillis()

                val dateFormat = SimpleDateFormat("dd.MM.yyyy", Locale.GERMAN)

                // Admin Override for visibility and enabled state
                if (!isAdmin) {
                    // 1. Nutzername permanent deaktiviert (Login-ID)
                    etUsername.isEnabled = false
                    etUsername.alpha = 0.5f
                    tvUsernameHint.text = "Dein Nutzername kann nicht mehr geändert werden."
                    tvUsernameHint.setTextColor(Color.GRAY)

                    // 2. 60 Tage Sperre für Profilname (pro Profil)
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
                        
                        androidx.appcompat.app.AlertDialog.Builder(requireContext(), R.style.CustomAlertDialog)
                            .setTitle("Geschlecht wählen")
                            .setSingleChoiceItems(genders, checkedItem) { d, which ->
                                userGender = genders[which]
                                tvSelectedGender.text = userGender
                                applyGenderSuffixes()
                                updateLabelsUI(tvSelectedStatus, tvSelectedRoles)
                                d.dismiss()
                            }
                            .show()
                    }
                }

                etUsername.setText(currentUsername)
                etDisplayName.setText(currentDisplayName)
                switchVerified.isChecked = currentUser.isVerified

                btnSelectStatus.setOnClickListener {
                    showMultiSelectDialog("Status wählen", allStatus, selectedStatus) {
                        updateLabelsUI(tvSelectedStatus, tvSelectedRoles)
                    }
                }

                btnSelectRoles.setOnClickListener {
                    showMultiSelectDialog("Rollen wählen", allRoles, selectedRoles) {
                        updateLabelsUI(tvSelectedStatus, tvSelectedRoles)
                    }
                }

                btnSave.setOnClickListener {
                    val newUsername = etUsername.text.toString().trim()
                    val newDisplayName = etDisplayName.text.toString().trim()

                    // Validierung
                    val maxLen = if (isAdmin) 50 else 12
                    val usernameRegex = if (isAdmin) Regex("^[a-zA-Z0-9]{3,50}$") else Regex("^[a-zA-Z0-9]{3,12}$")
                    
                    if (etUsername.isEnabled && !usernameRegex.matches(newUsername)) {
                        Toast.makeText(context, "Nutzername: 3-$maxLen Zeichen, nur A-Z und 0-9!", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }

                    if (etDisplayName.isEnabled && (newDisplayName.length < 3 || newDisplayName.length > maxLen)) {
                        Toast.makeText(context, "Profilname muss 3-$maxLen Zeichen lang sein!", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }

                    lifecycleScope.launch {
                        val allUsers = db.userDao().getAllUsers().first()
                        val isUnique = allUsers.none { it.username.equals(newUsername, ignoreCase = true) && it.id != currentUserLocal.id }

                        if (!isUnique) {
                            Toast.makeText(context, "Dieser Nutzername ist bereits vergeben!", Toast.LENGTH_SHORT).show()
                            return@launch
                        }

                        var updatedUserLocal = currentUserLocal
                        if (etUsername.isEnabled && newUsername != currentUsername) {
                            updatedUserLocal = updatedUserLocal.copy(username = newUsername, lastUsernameChange = if (isAdmin) 0L else currentTime)
                        }
                        if (etDisplayName.isEnabled && newDisplayName != currentDisplayName) {
                            updatedUserLocal = updatedUserLocal.copy(displayName = newDisplayName, lastDisplayNameChange = if (isAdmin) 0L else currentTime)
                        }
                        
                        if (isAdmin) {
                            // User Label is usually the "highest" status or primary status
                            val primaryLabel = if (selectedStatus.contains("Admin")) "Admin" 
                                               else if (selectedStatus.contains("Studioleitung")) "Studioleitung"
                                               else if (selectedStatus.contains("Trainer")) "Trainer"
                                               else "Mitglied"
                            
                            updatedUserLocal = updatedUserLocal.copy(
                                userLabel = primaryLabel,
                                isVerified = switchVerified.isChecked
                            )
                            
                            // Sync to Firestore
                            val firestoreUpdates = mapOf(
                                "username" to newUsername,
                                "profileName" to newDisplayName,
                                "userLabel" to primaryLabel,
                                "isVerified" to switchVerified.isChecked,
                                "statusList" to selectedStatus,
                                "rolesList" to selectedRoles,
                                "gender" to userGender
                            )
                            Firebase.firestore.collection("users").document(currentUsername).update(firestoreUpdates)
                        } else {
                            // Regular user sync
                            val firestoreUpdates = mapOf(
                                "username" to newUsername,
                                "profileName" to newDisplayName
                            )
                            Firebase.firestore.collection("users").document(currentUsername).update(firestoreUpdates)
                        }

                        db.userDao().updateUser(updatedUserLocal)
                        parentFragmentManager.setFragmentResult("profile_updated", Bundle())
                        Toast.makeText(context, "Änderungen gespeichert!", Toast.LENGTH_SHORT).show()
                        dismiss()
                    }
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Fehler beim Laden: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }

        btnClose.setOnClickListener {
            dismiss()
        }

        return view
    }

    private fun updateLabelsUI(tvStatus: TextView, tvRoles: TextView) {
        tvStatus.text = if (selectedStatus.isEmpty()) "Kein Status" else selectedStatus.joinToString(", ")
        tvRoles.text = if (selectedRoles.isEmpty()) "Keine Rollen" else selectedRoles.joinToString(", ")
    }

    private fun applyGenderSuffixes() {
        allRoles = when (userGender) {
            "weiblich" -> listOf("Model", "Athletin", "Influencerin", "Sponsorin")
            "divers" -> listOf("Model", "Athlet*in", "Influencer*in", "Sponsor*in")
            else -> listOf("Model", "Athlet", "Influencer", "Sponsor")
        }
    }

    private fun showMultiSelectDialog(title: String, options: List<String>, selectedList: MutableList<String>, onDismiss: () -> Unit) {
        val checkedItems = BooleanArray(options.size) { index ->
            selectedList.contains(options[index])
        }

        androidx.appcompat.app.AlertDialog.Builder(requireContext(), R.style.CustomAlertDialog)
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
}
