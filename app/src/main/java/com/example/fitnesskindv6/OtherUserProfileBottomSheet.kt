package com.example.fitnesskindv6

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.example.fitnesskindv6.ai.NotificationHelper
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import android.app.Dialog
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class OtherUserProfileBottomSheet(private val userProfile: UserProfile) : BottomSheetDialogFragment() {

    private lateinit var btnFriendStatus: ImageButton
    private lateinit var btnChat: ImageButton
    private val db = Firebase.firestore
    private val localDb by lazy { AppDatabase.getDatabase(requireContext()) }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        dialog.setOnShowListener {
            val bottomSheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            if (bottomSheet != null) {
                val behavior = BottomSheetBehavior.from(bottomSheet)
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.skipCollapsed = true
                
                // Full screen height to ensure no overlaps and proper scrolling
                val layoutParams = bottomSheet.layoutParams
                layoutParams.height = ViewGroup.LayoutParams.MATCH_PARENT
                bottomSheet.layoutParams = layoutParams
            }
        }
        return dialog
    }

    private var currentDashboardIndex = 0
    private lateinit var dashboardItems: List<DashboardItem>

    data class DashboardItem(val title: String, val content: String, val bgColor: String)

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        // Admin Regel Check
        val isAdmin = userProfile.username.equals("FitnessKind", ignoreCase = true)
        val finalProfile = if (isAdmin) {
            userProfile.copy(
                isVerified = true,
                favoriteStudio = "Koblenz",
                instagram = "Fitnessking.official",
                studios = listOf("Bergheim", "Euskirchen", "Lohmar", "Bendorf", "Koblenz", "Mülheim-Kärlich", "Groß-Gerau / Büttelborn")
            )
        } else userProfile

        val view = inflater.inflate(R.layout.bottom_other_user_profile, container, false)

        val ivProfile = view.findViewById<ImageView>(R.id.ivOtherProfilePic)
        val tvUsername = view.findViewById<TextView>(R.id.tvOtherUsername)
        val ivVerified = view.findViewById<ImageView>(R.id.ivOtherVerified)
        val tvMemberSince = view.findViewById<TextView>(R.id.tvOtherMemberSince)
        
        val btnSteckbrief = view.findViewById<Button>(R.id.btnOtherSteckbrief)
        val btnStudios = view.findViewById<Button>(R.id.btnOtherStudios)
        val btnClose = view.findViewById<Button>(R.id.btnOtherProfileClose)
        val btnMenu = view.findViewById<ImageButton>(R.id.btnOtherUserMenu)
        btnFriendStatus = view.findViewById(R.id.btnOtherUserAdd)
        btnChat = view.findViewById(R.id.btnOtherUserChat)

        setupDashboardItems(finalProfile)
        view.post {
            if (isAdded) startDashboardRotator(view)
        }

        // Set Basic Data
        val tvLabel = view.findViewById<TextView>(R.id.tvOtherUserLabel)
        val cgLabels = view.findViewById<com.google.android.material.chip.ChipGroup>(R.id.cgOtherLabels)
        UserUIHelper.applyFitnessKindIdentity(finalProfile, tvUsername, ivVerified, tvLabel, cgLabels)
        
        val dateFormat = SimpleDateFormat("dd. MMMM yy", Locale.GERMAN)
        tvMemberSince.text = "Mitglied seit\n${dateFormat.format(Date(finalProfile.createdAt))}"

        // Load Image
        Glide.with(this)
            .load(if (finalProfile.profilePicUrl == "default") R.drawable.ic_person else finalProfile.profilePicUrl)
            .placeholder(R.drawable.ic_person)
            .circleCrop()
            .into(ivProfile)

        // Status aus Cloud laden
        checkFriendshipStatus(finalProfile)

        // Buttons
        btnSteckbrief.setOnClickListener { showOtherSteckbriefDialog(finalProfile) }
        btnStudios.setOnClickListener {
            val intent = Intent(requireContext(), OtherUserStudiosActivity::class.java).apply {
                putExtra("username", finalProfile.username)
                putStringArrayListExtra("studios", ArrayList(finalProfile.studios))
                putExtra("favoriteStudio", finalProfile.favoriteStudio)
            }
            startActivity(intent)
        }
        btnMenu.setOnClickListener { showOtherUserOptionsMenu(finalProfile) }
        btnClose.setOnClickListener { dismiss() }

        btnFriendStatus.setOnClickListener {
            sendFriendRequest()
        }

        btnChat.setOnClickListener {
            // Starte die neue Chat Activity statt eines Slide-In Menüs
            val intent = Intent(requireContext(), DirectChatActivity::class.java).apply {
                putExtra("targetUsername", userProfile.username)
                putExtra("targetProfileName", userProfile.profileName)
            }
            startActivity(intent)
        }

        return view
    }

    private fun checkFriendshipStatus(targetProfile: UserProfile = userProfile) {
        if (targetProfile.username.equals("FitnessKind", ignoreCase = true)) {
            updateFriendIcon("added")
            return
        }
        lifecycleScope.launch {
            val currentUser = localDb.userDao().getCurrentUser() ?: return@launch
            val myUsername = currentUser.username
            val otherUsername = targetProfile.username

            db.collection("friendships")
                .whereIn("fromUser", listOf(myUsername, otherUsername))
                .addSnapshotListener { snapshot, _ ->
                    val docs = snapshot?.documents ?: return@addSnapshotListener
                    var status = "none"
                    
                    for (doc in docs) {
                        val from = doc.getString("fromUser")
                        val to = doc.getString("toUser")
                        val s = doc.getString("status")
                        
                        if ((from == myUsername && to == otherUsername) || (from == otherUsername && to == myUsername)) {
                            if (s == "accepted") {
                                status = "added"
                                break
                            } else if (s == "pending") {
                                status = if (from == myUsername) "pending" else "incoming"
                            }
                        }
                    }
                    updateFriendIcon(status)
                }
        }
    }

    private fun sendFriendRequest() {
        if (userProfile.username.equals("FitnessKind", ignoreCase = true)) {
            Toast.makeText(context, "Du bist bereits mit @FitnessKind befreundet!", Toast.LENGTH_SHORT).show()
            return
        }
        lifecycleScope.launch {
            val currentUser = localDb.userDao().getCurrentUser() ?: return@launch
            val myUsername = currentUser.username
            val targetUser = userProfile.username

            val docId = "${myUsername}_${targetUser}"
            val data = hashMapOf(
                "fromUser" to myUsername,
                "toUser" to targetUser,
                "status" to "pending",
                "timestamp" to System.currentTimeMillis()
            )

            db.collection("friendships").document(docId).set(data)
                .addOnSuccessListener {
                    Toast.makeText(context, "Anfrage an @$targetUser gesendet!", Toast.LENGTH_SHORT).show()
                    updateFriendIcon("pending")
                }
        }
    }

    private fun updateFriendIcon(status: String) {
        when (status) {
            "none" -> btnFriendStatus.setImageResource(R.drawable.ic_friend_none)
            "added" -> btnFriendStatus.setImageResource(R.drawable.ic_friend_added)
            "pending", "incoming" -> btnFriendStatus.setImageResource(R.drawable.ic_friend_pending)
        }
    }

    private fun showOtherUserOptionsMenu(targetProfile: UserProfile = userProfile) {
        val dialog = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_other_user_options, null)
        view.findViewById<TextView>(R.id.tvOptionMenuTitle).text = "@${targetProfile.username}"

        val optionBlock = view.findViewById<TextView>(R.id.optionBlock)
        val optionMute = view.findViewById<TextView>(R.id.optionMute)
        val optionReport = view.findViewById<TextView>(R.id.optionReport)
        val optionEdit = view.findViewById<TextView>(R.id.optionEdit)
        val btnRemoveFriend = view.findViewById<TextView>(R.id.optionRemoveFriend) ?: null

        lifecycleScope.launch {
            val currentUser = localDb.userDao().getCurrentUser()
            if (currentUser?.username?.equals("FitnessKind", ignoreCase = true) == true) {
                optionEdit.isVisible = true
            }
        }

        if (targetProfile.username.equals("FitnessKind", ignoreCase = true)) {
            optionBlock.isEnabled = false
            optionBlock.alpha = 0.5f
            optionMute.isEnabled = false
            optionMute.alpha = 0.5f
            optionReport.isEnabled = false
            optionReport.alpha = 0.5f
            btnRemoveFriend?.let {
                it.isEnabled = false
                it.alpha = 0.5f
            }
        }

        optionBlock.setOnClickListener {
            Toast.makeText(context, "${targetProfile.username} wurde blockiert", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }
        optionMute.setOnClickListener {
            Toast.makeText(context, "${targetProfile.username} wurde stummgeschaltet", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }
        optionReport.setOnClickListener {
            Toast.makeText(context, "Meldung für ${targetProfile.username} wurde gesendet", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }
        optionEdit.setOnClickListener {
            showAdminEditDialog(targetProfile)
            dialog.dismiss()
        }
        btnRemoveFriend?.setOnClickListener {
            removeFriend(targetProfile)
            dialog.dismiss()
        }
        view.findViewById<Button>(R.id.btnCloseOtherOptions).setOnClickListener { dialog.dismiss() }

        dialog.setContentView(view)
        dialog.show()
    }

    private fun removeFriend(targetProfile: UserProfile = userProfile) {
        if (targetProfile.username.equals("FitnessKind", ignoreCase = true)) {
            Toast.makeText(context, "FitnessKind kann nicht entfernt werden.", Toast.LENGTH_SHORT).show()
            return
        }
        
        lifecycleScope.launch {
            val currentUser = localDb.userDao().getCurrentUser() ?: return@launch
            val myUsername = currentUser.username
            val otherUsername = targetProfile.username

            // Find and delete friendship doc
            db.collection("friendships")
                .whereIn("fromUser", listOf(myUsername, otherUsername))
                .get()
                .addOnSuccessListener { snapshot ->
                    for (doc in snapshot.documents) {
                        val from = doc.getString("fromUser")
                        val to = doc.getString("toUser")
                        if ((from == myUsername && to == otherUsername) || (from == otherUsername && to == myUsername)) {
                            doc.reference.delete().addOnSuccessListener {
                                Toast.makeText(context, "Freund entfernt", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
        }
    }

    private fun showOtherSteckbriefDialog(targetProfile: UserProfile = userProfile) {
        val dialog = BottomSheetDialog(requireContext())
        val view = layoutInflater.inflate(R.layout.bottom_steckbrief_menu, null)
        
        val tvTitle = view.findViewById<TextView>(R.id.tvSteckbriefTitle) ?: view.findViewById(android.R.id.text1)
        if (tvTitle != null) tvTitle.text = "Steckbrief von @${targetProfile.username}"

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

        // Social Media handles
        tvTikTokHandle.text = "@${targetProfile.tiktok}"
        tvXHandle.text = "@${targetProfile.xPlatform}"
        tvInstagramHandle.text = "@${targetProfile.instagram}"

        val hasTikTok = targetProfile.tiktok.isNotEmpty()
        val hasX = targetProfile.xPlatform.isNotEmpty()
        val hasInstagram = targetProfile.instagram.isNotEmpty()

        containerTikTok.isVisible = hasTikTok
        containerX.isVisible = hasX
        containerInstagram.isVisible = hasInstagram
        tvNoSocial.isVisible = !(hasTikTok || hasX || hasInstagram)

        containerTikTok.setOnClickListener { showRedirectDialog("TikTok", "https://www.tiktok.com/@${targetProfile.tiktok}") }
        containerX.setOnClickListener { showRedirectDialog("X", "https://twitter.com/${targetProfile.xPlatform}") }
        containerInstagram.setOnClickListener { showRedirectDialog("Instagram", "https://www.instagram.com/${targetProfile.instagram}") }
        
        // Studios populating
        if (targetProfile.studios.isEmpty()) {
            val tvEmpty = TextView(context)
            tvEmpty.text = "Keine Studios hinterlegt"
            tvEmpty.setTextColor(Color.GRAY)
            tvEmpty.setPadding(0, 8, 0, 16)
            llStudiosList.addView(tvEmpty)
        } else {
            for (studioName in targetProfile.studios) {
                val tv = TextView(context)
                tv.text = studioName
                tv.setTextColor(Color.WHITE)
                tv.setBackgroundResource(R.drawable.bg_status_input)
                val params = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                params.setMargins(0, 0, 0, 8)
                tv.layoutParams = params
                tv.setPadding(32, 32, 32, 32)
                llStudiosList.addView(tv)
            }
        }

        view.findViewById<Button>(R.id.btnCloseSteckbrief).setOnClickListener { dialog.dismiss() }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun showRedirectDialog(platform: String, url: String) {
        AlertDialog.Builder(requireContext())
            .setMessage("Du bist dabei FitnessKind zu verlassen. Du wirst weitergeleitet zu $platform. Möchtest du fortfahren?")
            .setPositiveButton("Fortfahren") { _, _ ->
                try {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    startActivity(intent)
                } catch (e: Exception) {
                    Toast.makeText(context, "Link konnte nicht geöffnet werden", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun showAdminEditDialog(targetProfile: UserProfile) {
        val dialog = BottomSheetDialog(requireContext())
        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.bottom_name_change, null)
        
        val etUsername = dialogView.findViewById<EditText>(R.id.etUsername)
        val etDisplayName = dialogView.findViewById<EditText>(R.id.etDisplayName)
        val btnSelectStatus = dialogView.findViewById<Button>(R.id.btnSelectStatus)
        val btnSelectRoles = dialogView.findViewById<Button>(R.id.btnSelectRoles)
        val tvSelectedStatus = dialogView.findViewById<TextView>(R.id.tvSelectedStatus)
        val tvSelectedRoles = dialogView.findViewById<TextView>(R.id.tvSelectedRoles)
        val switchVerified = dialogView.findViewById<androidx.appcompat.widget.SwitchCompat>(R.id.switchVerified)
        val switchAdminView = dialogView.findViewById<androidx.appcompat.widget.SwitchCompat>(R.id.switchAdminView)
        val btnSave = dialogView.findViewById<Button>(R.id.btnSaveNames)
        
        etUsername.setText(targetProfile.username)
        etDisplayName.setText(targetProfile.profileName)
        switchVerified.isChecked = targetProfile.isVerified
        
        val isStaff = targetProfile.userLabel in listOf("Trainer", "Studioleitung")
        switchAdminView.isVisible = isStaff

        val selectedStatus = targetProfile.statusList.toMutableList()
        val selectedRoles = targetProfile.rolesList.toMutableList()

        fun updateLabelsUI() {
            tvSelectedStatus.text = if (selectedStatus.isEmpty()) "Kein Status" else selectedStatus.joinToString(", ")
            tvSelectedRoles.text = if (selectedRoles.isEmpty()) "Keine Rollen" else selectedRoles.joinToString(", ")
            
            val isCurrentlyStaff = selectedStatus.any { it in listOf("Trainer", "Studioleitung") }
            switchAdminView.isVisible = isCurrentlyStaff
            
            if (selectedStatus.any { it in listOf("Trainer", "Studioleitung", "Admin") }) {
                switchVerified.isChecked = true
            }
        }
        updateLabelsUI()

        val btnSelectGender = dialogView.findViewById<Button>(R.id.btnSelectGender)
        val tvSelectedGender = dialogView.findViewById<TextView>(R.id.tvSelectedGender)
        var currentGender = targetProfile.gender

        tvSelectedGender.text = currentGender

        btnSelectStatus.setOnClickListener {
            val options = listOf("Trainer", "Studioleitung", "Admin")
            showMultiSelectDialog("Status wählen", options, selectedStatus) { updateLabelsUI() }
        }

        btnSelectRoles.setOnClickListener {
            val options = when (currentGender) {
                "weiblich" -> listOf("Model", "Athletin", "Influencerin", "Sponsorin")
                "divers" -> listOf("Model", "Athlet*in", "Influencer*in", "Sponsor*in")
                else -> listOf("Model", "Athlet", "Influencer", "Sponsor")
            }
            showMultiSelectDialog("Rollen wählen", options, selectedRoles) { updateLabelsUI() }
        }

        btnSelectGender.setOnClickListener {
            val genders = arrayOf("männlich", "weiblich", "divers", "keine Angabe")
            val checkedItem = genders.indexOf(currentGender)
            
            AlertDialog.Builder(requireContext(), R.style.CustomAlertDialog)
                .setTitle("Geschlecht wählen")
                .setSingleChoiceItems(genders, checkedItem) { d, which ->
                    currentGender = genders[which]
                    tvSelectedGender.text = currentGender
                    updateLabelsUI()
                    d.dismiss()
                }
                .show()
        }

        btnSave.setOnClickListener {
            if (switchAdminView.isChecked) {
                simulateUserView(targetProfile)
                dialog.dismiss()
                return@setOnClickListener
            }

            val newUsername = etUsername.text.toString().trim()
            val newProfileName = etDisplayName.text.toString().trim()
            val isVerified = switchVerified.isChecked

            if (newUsername.isEmpty() || newProfileName.isEmpty()) return@setOnClickListener

            val primaryLabel = if (selectedStatus.contains("Admin")) "Admin" 
                               else if (selectedStatus.contains("Studioleitung")) "Studioleitung"
                               else if (selectedStatus.contains("Trainer")) "Trainer"
                               else "Mitglied"

            val updatedData = mutableMapOf<String, Any>(
                "username" to newUsername,
                "profileName" to newProfileName,
                "userLabel" to primaryLabel,
                "isVerified" to isVerified,
                "statusList" to selectedStatus,
                "rolesList" to selectedRoles,
                "gender" to currentGender
            )

            db.collection("users").document(targetProfile.username).update(updatedData)
                .addOnSuccessListener {
                    lifecycleScope.launch {
                        val currentUser = localDb.userDao().getCurrentUser()
                        if (currentUser?.username == targetProfile.username) {
                            val updatedLocal = currentUser.copy(
                                username = newUsername,
                                displayName = newProfileName,
                                userLabel = primaryLabel,
                                isVerified = isVerified,
                                gender = currentGender,
                                statusList = com.google.gson.Gson().toJson(selectedStatus),
                                rolesList = com.google.gson.Gson().toJson(selectedRoles)
                            )
                            localDb.userDao().updateUser(updatedLocal)
                        }
                    }
                    Toast.makeText(context, "Nutzer aktualisiert", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                    this@OtherUserProfileBottomSheet.dismiss()
                }
                .addOnFailureListener { e ->
                    Toast.makeText(context, "Fehler: ${e.message}", Toast.LENGTH_SHORT).show()
                }
        }
        dialog.setContentView(dialogView)
        dialog.show()
    }

    private fun showMultiSelectDialog(title: String, options: List<String>, selectedList: MutableList<String>, onDismiss: () -> Unit) {
        val checkedItems = BooleanArray(options.size) { index ->
            selectedList.contains(options[index])
        }

        AlertDialog.Builder(requireContext(), R.style.CustomAlertDialog)
            .setTitle(title)
            .setMultiChoiceItems(options.toTypedArray(), checkedItems) { _, which, isChecked ->
                if (isChecked) {
                    if (!selectedList.contains(options[which])) selectedList.add(options[which])
                } else {
                    selectedList.remove(options[which])
                }
            }
            .setPositiveButton("Fertig") { _, _ -> onDismiss() }
            .show()
    }

    private fun simulateUserView(targetProfile: UserProfile) {
        // SharedPreferences temporär überschreiben, um die Identität zu wechseln
        val sharedPref = requireContext().getSharedPreferences("user_data", Context.MODE_PRIVATE)
        sharedPref.edit().apply {
            putString("simulated_user", targetProfile.username)
            apply()
        }
        
        Toast.makeText(context, "Ansicht gewechselt zu @${targetProfile.username}", Toast.LENGTH_LONG).show()
        
        // App neu starten oder zum Profil navigieren
        val intent = Intent(requireContext(), ProfileActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        startActivity(intent)
    }

    private fun setupDashboardItems(profile: UserProfile) {
        val lastVisitStr = if (profile.lastGymVisit == 0L) "Noch nie" 
            else SimpleDateFormat("dd.MM.yy", Locale.GERMAN).format(Date(profile.lastGymVisit))
        
        dashboardItems = listOf(
            DashboardItem("🏋️ Letzter Gym Besuch", lastVisitStr, "#1A1A1A"),
            DashboardItem("📅 Heute (Plan)", profile.trainingPlanToday.ifEmpty { "Kein Plan" }, "#1A1A1A"),
            DashboardItem("📈 Diese Woche", "${profile.gymVisitsThisWeek} mal im Gym", "#1A1A1A"),
            DashboardItem("🔥 Tipp des Tages", "0.5L Wasser vor jeder Mahlzeit!", "#2D1E05")
        )
    }

    private fun startDashboardRotator(view: View) {
        val card = view.findViewById<View>(R.id.cardOtherTip) ?: return
        val tvTitle = view.findViewById<TextView>(R.id.tvOtherDashboardTitle) ?: return
        val tvText = view.findViewById<TextView>(R.id.tvOtherTipText) ?: return
        val progressValue = view.findViewById<View>(R.id.progressOtherValue) ?: return

        val gestureDetector = android.view.GestureDetector(requireContext(), object : android.view.GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: android.view.MotionEvent): Boolean = true
            override fun onFling(e1: android.view.MotionEvent?, e2: android.view.MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                if (e1 == null) return false
                val deltaX = e2.x - e1.x
                if (Math.abs(deltaX) > 100 && Math.abs(velocityX) > 100) {
                    if (deltaX > 0) {
                        currentDashboardIndex = if (currentDashboardIndex > 0) currentDashboardIndex - 1 else dashboardItems.size - 1
                    } else {
                        currentDashboardIndex = (currentDashboardIndex + 1) % dashboardItems.size
                    }
                    updateDashboardUI(view)
                    restartRotator(view)
                    return true
                }
                return false
            }
            override fun onSingleTapUp(e: android.view.MotionEvent): Boolean {
                val width = card.width
                val x = e.x
                if (x < width * 0.25f) {
                    currentDashboardIndex = if (currentDashboardIndex > 0) currentDashboardIndex - 1 else dashboardItems.size - 1
                    restartRotator(view)
                } else if (x > width * 0.75f) {
                    currentDashboardIndex = (currentDashboardIndex + 1) % dashboardItems.size
                    restartRotator(view)
                } else {
                    card.performClick()
                }
                return true
            }
        })

        card.setOnTouchListener { v, event ->
            if (gestureDetector.onTouchEvent(event)) true
            else {
                if (event.action == android.view.MotionEvent.ACTION_UP) v.performClick()
                true
            }
        }

        card.setOnClickListener {
            try {
                val item = dashboardItems[currentDashboardIndex]
                val intent = Intent(requireContext(), NewsDetailActivity::class.java).apply {
                    putExtra("title", item.title)
                    putExtra("content", item.content)
                }
                startActivity(intent)
            } catch (e: Exception) {
                Toast.makeText(context, "Details konnten nicht geöffnet werden", Toast.LENGTH_SHORT).show()
            }
        }

        restartRotator(view)
    }

    private var rotatorJob: kotlinx.coroutines.Job? = null

    private fun restartRotator(view: View) {
        rotatorJob?.cancel()
        rotatorJob = lifecycleScope.launch {
            val card = view.findViewById<View>(R.id.cardOtherTip) ?: return@launch
            val progressValue = view.findViewById<View>(R.id.progressOtherValue) ?: return@launch

            while (true) {
                if (!isAdded) return@launch
                updateDashboardUI(view)
                
                val totalSteps = 100
                val duration = 5000L 
                val stepDelay = duration / totalSteps
                
                val maxWidth = card.width - (48 * resources.displayMetrics.density).toInt()
                
                for (i in 0..totalSteps) {
                    if (!isAdded || view.findViewById<View>(R.id.progressOtherValue) == null) return@launch
                    val params = progressValue.layoutParams
                    params.width = if (maxWidth > 0) (maxWidth * i) / totalSteps else 0
                    progressValue.layoutParams = params
                    delay(stepDelay)
                }

                currentDashboardIndex = (currentDashboardIndex + 1) % dashboardItems.size
            }
        }
    }

    private fun updateDashboardUI(view: View) {
        val tvTitle = view.findViewById<TextView>(R.id.tvOtherDashboardTitle) ?: return
        val tvText = view.findViewById<TextView>(R.id.tvOtherTipText) ?: return
        val card = view.findViewById<View>(R.id.cardOtherTip) ?: return
        val item = dashboardItems[currentDashboardIndex]
        
        tvTitle.text = item.title
        tvText.text = item.content
        val theme = DashboardThemes.getThemeForTitle(item.title)
        
        try {
            if (card is androidx.cardview.widget.CardView) {
                card.setCardBackgroundColor(Color.parseColor(theme.bgColor))
            }
            tvTitle.setTextColor(Color.parseColor(theme.textColor))
            tvText.setTextColor(Color.parseColor(theme.textColor))
        } catch (e: Exception) {
            if (card is androidx.cardview.widget.CardView) card.setCardBackgroundColor(Color.parseColor("#1A1A1A"))
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        rotatorJob?.cancel()
    }
}
