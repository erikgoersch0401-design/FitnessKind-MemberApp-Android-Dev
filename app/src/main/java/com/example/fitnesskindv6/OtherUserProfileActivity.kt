package com.example.fitnesskindv6

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.google.gson.Gson

class OtherUserProfileActivity : AppCompatActivity() {

    private lateinit var btnFriendStatus: ImageButton
    private lateinit var btnChat: ImageButton
    private val db = Firebase.firestore
    private val localDb by lazy { AppDatabase.getDatabase(this) }
    private lateinit var userProfile: UserProfile

    private var currentDashboardIndex = 0
    private lateinit var dashboardItems: List<DashboardItem>

    data class DashboardItem(val title: String, val content: String, val bgColor: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.bottom_other_user_profile)

        val profileJson = intent.getStringExtra("user_profile_json")
        val profileObj = if (android.os.Build.VERSION.SDK_INT >= 33) {
            intent.getSerializableExtra("user_profile", UserProfile::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getSerializableExtra("user_profile") as? UserProfile
        }

        userProfile = when {
            profileObj != null -> profileObj
            profileJson != null -> Gson().fromJson(profileJson, UserProfile::class.java)
            else -> {
                Toast.makeText(this, "Profil konnte nicht geladen werden", Toast.LENGTH_SHORT).show()
                finish()
                return
            }
        }

        val isAdmin = userProfile.username.equals("FitnessKind", ignoreCase = true)
        val finalProfile = if (isAdmin) {
            userProfile.copy(
                isVerified = true,
                favoriteStudio = "Koblenz",
                instagram = "Fitnessking.official",
                studios = listOf("Bergheim", "Euskirchen", "Lohmar", "Bendorf", "Koblenz", "Mülheim-Kärlich", "Groß-Gerau / Büttelborn")
            )
        } else userProfile

        val tvTitle = findViewById<TextView>(R.id.tvProfileTitle)
        val tvProfileSubtitle = findViewById<TextView>(R.id.tvProfileSubtitle)
        tvTitle.text = finalProfile.profileName.ifEmpty { finalProfile.username }
        tvProfileSubtitle.text = "@${finalProfile.username}"

        val ivProfile = findViewById<ImageView>(R.id.ivOtherProfilePic)
        val tvUsername = findViewById<TextView>(R.id.tvOtherUsername)
        val ivVerified = findViewById<ImageView>(R.id.ivOtherVerified)
        val tvMemberSince = findViewById<TextView>(R.id.tvOtherMemberSince)
        
        val btnSteckbrief = findViewById<Button>(R.id.btnOtherSteckbrief)
        val btnStudios = findViewById<Button>(R.id.btnOtherStudios)
        val btnClose = findViewById<ImageButton>(R.id.btnOtherProfileClose)
        val btnMenu = findViewById<ImageButton>(R.id.btnOtherUserMenu)
        btnFriendStatus = findViewById(R.id.btnOtherUserAdd)
        btnChat = findViewById(R.id.btnOtherUserChat)
        val btnBack = findViewById<ImageButton>(R.id.btnBackOtherProfile)

        btnBack.setOnClickListener { finish() }
        btnClose.setOnClickListener { finish() }

        setupDashboardItems(finalProfile)
        startDashboardRotator()

        val tvLabel = findViewById<TextView>(R.id.tvOtherUserLabel)
        val cgLabels = findViewById<com.google.android.material.chip.ChipGroup>(R.id.cgOtherLabels)
        UserUIHelper.applyFitnessKindIdentity(finalProfile, tvUsername, ivVerified, tvLabel, cgLabels)
        
        val dateFormat = SimpleDateFormat("dd. MMMM yy", Locale.GERMAN)
        tvMemberSince.text = "Mitglied seit:\n${dateFormat.format(Date(finalProfile.createdAt))}"

        Glide.with(this)
            .load(if (finalProfile.profilePicUrl == "default") R.drawable.ic_person else finalProfile.profilePicUrl)
            .placeholder(R.drawable.ic_person)
            .circleCrop()
            .into(ivProfile)

        checkFriendshipStatus(finalProfile)

        btnSteckbrief.setOnClickListener { showOtherSteckbriefDialog(finalProfile) }
        btnStudios.setOnClickListener {
            val intent = Intent(this, OtherUserStudiosActivity::class.java).apply {
                putExtra("username", finalProfile.username)
                putStringArrayListExtra("studios", ArrayList(finalProfile.studios))
                putExtra("favoriteStudio", finalProfile.favoriteStudio)
            }
            startActivity(intent)
        }
        btnMenu.setOnClickListener { showOtherUserOptionsMenu(finalProfile) }
        btnClose.setOnClickListener { finish() }

        btnFriendStatus.setOnClickListener {
            // Holen des aktuellen Status aus dem Button-Tag oder einer Variable wäre ideal
            // Da wir snapshotListener haben, prüfen wir den Status indirekt über das Icon oder wir speichern ihn
            lifecycleScope.launch {
                val currentUser = localDb.userDao().getCurrentUser() ?: return@launch
                val myName = currentUser.username.lowercase().trim()
                val targetName = userProfile.username.lowercase().trim()

                db.collection("friendships")
                    .whereIn("fromUser", listOf(myName, targetName))
                    .get()
                    .addOnSuccessListener { snapshot ->
                        var currentStatus = "none"
                        var foundDocId: String? = null
                        var wasFromMe = false

                        for (doc in snapshot.documents) {
                            val from = doc.getString("fromUser")
                            val to = doc.getString("toUser")
                            val s = doc.getString("status")
                            if ((from == myName && to == targetName) || (from == targetName && to == myName)) {
                                foundDocId = doc.id
                                if (s == "accepted") currentStatus = "added"
                                else if (s == "pending") {
                                    currentStatus = if (from == myName) "pending" else "incoming"
                                    wasFromMe = (from == myName)
                                }
                            }
                        }

                        when (currentStatus) {
                            "none" -> sendFriendRequest()
                            "incoming" -> {
                                // Direkt annehmen wenn man draufklickt und es eine Anfrage an MICH ist
                                if (foundDocId != null) {
                                    db.collection("friendships").document(foundDocId).update("status", "accepted")
                                        .addOnSuccessListener {
                                            Toast.makeText(this@OtherUserProfileActivity, "Anfrage angenommen!", Toast.LENGTH_SHORT).show()
                                            FcmNotificationSender.sendNotification(targetName, "friend_accepted", myName)
                                        }
                                }
                            }
                            "pending" -> Toast.makeText(this@OtherUserProfileActivity, "Anfrage ist noch offen...", Toast.LENGTH_SHORT).show()
                            "added" -> Toast.makeText(this@OtherUserProfileActivity, "Ihr seid bereits befreundet", Toast.LENGTH_SHORT).show()
                        }
                    }
            }
        }

        btnChat.setOnClickListener {
            MenuHelper.showDirectChatMenu(this, userProfile)
        }
    }

    private fun checkFriendshipStatus(targetProfile: UserProfile) {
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
            Toast.makeText(this, "Du bist bereits mit @FitnessKind befreundet!", Toast.LENGTH_SHORT).show()
            return
        }
        lifecycleScope.launch {
            val currentUser = localDb.userDao().getCurrentUser() ?: return@launch
            val myUsername = currentUser.username.lowercase().trim()
            val targetUser = userProfile.username.lowercase().trim()

            val docId = "${myUsername}_${targetUser}"
            val data = hashMapOf(
                "fromUser" to myUsername,
                "toUser" to targetUser,
                "status" to "pending",
                "timestamp" to System.currentTimeMillis()
            )

            db.collection("friendships").document(docId).set(data)
                .addOnSuccessListener {
                    Toast.makeText(this@OtherUserProfileActivity, "Anfrage an @$targetUser gesendet!", Toast.LENGTH_SHORT).show()
                    updateFriendIcon("pending")
                    
                    // Benachrichtigung senden
                    FcmNotificationSender.sendNotification(
                        toUsername = targetUser,
                        type = "friend_request",
                        senderName = myUsername,
                        extraData = mapOf("senderUsername" to myUsername)
                    )
                }
        }
    }

    private fun updateFriendIcon(status: String) {
        val color = when (status) {
            "added" -> android.graphics.Color.parseColor("#4CAF50") // Green
            "pending", "incoming" -> android.graphics.Color.parseColor("#FFC107") // Amber/Yellow
            else -> android.graphics.Color.WHITE
        }
        btnFriendStatus.setColorFilter(color)

        when (status) {
            "none" -> btnFriendStatus.setImageResource(R.drawable.ic_friend_none)
            "added" -> btnFriendStatus.setImageResource(R.drawable.ic_friend_added)
            "pending", "incoming" -> btnFriendStatus.setImageResource(R.drawable.ic_friend_pending)
        }
    }

    private fun showOtherUserOptionsMenu(targetProfile: UserProfile) {
        val dialog = com.google.android.material.bottomsheet.BottomSheetDialog(this)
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
            Toast.makeText(this, "${targetProfile.username} wurde blockiert", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }
        optionMute.setOnClickListener {
            Toast.makeText(this, "${targetProfile.username} wurde stummgeschaltet", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }
        optionReport.setOnClickListener {
            Toast.makeText(this, "Meldung für ${targetProfile.username} wurde gesendet", Toast.LENGTH_SHORT).show()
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
        view.findViewById<ImageButton>(R.id.btnCloseOptionMenuSheet).setOnClickListener { dialog.dismiss() }

        dialog.setContentView(view)
        dialog.show()
    }

    private fun removeFriend(targetProfile: UserProfile) {
        if (targetProfile.username.equals("FitnessKind", ignoreCase = true)) {
            Toast.makeText(this, "FitnessKind kann nicht entfernt werden.", Toast.LENGTH_SHORT).show()
            return
        }
        
        lifecycleScope.launch {
            val currentUser = localDb.userDao().getCurrentUser() ?: return@launch
            val myUsername = currentUser.username
            val otherUsername = targetProfile.username

            db.collection("friendships")
                .whereIn("fromUser", listOf(myUsername, otherUsername))
                .get()
                .addOnSuccessListener { snapshot ->
                    for (doc in snapshot.documents) {
                        val from = doc.getString("fromUser")
                        val to = doc.getString("toUser")
                        if ((from == myUsername && to == otherUsername) || (from == otherUsername && to == myUsername)) {
                            doc.reference.delete().addOnSuccessListener {
                                Toast.makeText(this@OtherUserProfileActivity, "Freund entfernt", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
        }
    }

    private fun showOtherSteckbriefDialog(targetProfile: UserProfile) {
        val dialog = com.google.android.material.bottomsheet.BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_steckbrief_menu, null)
        
        val tvTitle = view.findViewById<TextView>(R.id.tvSteckbriefTitle)
        val profileDisplayName = targetProfile.profileName.ifEmpty { targetProfile.username }
        if (tvTitle != null) tvTitle.text = "Steckbrief von $profileDisplayName"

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
        
        llStudiosList.removeAllViews()
        if (targetProfile.studios.isEmpty()) {
            val tvEmpty = TextView(this)
            tvEmpty.text = "Noch kein Studio hinterlegt"
            tvEmpty.setTextColor(Color.GRAY)
            tvEmpty.setPadding(0, 8, 0, 16)
            llStudiosList.addView(tvEmpty)
        } else {
            for (studioName in targetProfile.studios) {
                val tv = TextView(this)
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

        view.findViewById<ImageButton>(R.id.btnCloseSteckbriefSheet).setOnClickListener { dialog.dismiss() }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun showRedirectDialog(platform: String, url: String) {
        AlertDialog.Builder(this)
            .setMessage("Du bist dabei FitnessKind zu verlassen. Du wirst weitergeleitet zu $platform. Möchtest du fortfahren?")
            .setPositiveButton("Fortfahren") { _, _ ->
                try {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    startActivity(intent)
                } catch (e: Exception) {
                    Toast.makeText(this, "Link konnte nicht geöffnet werden", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun showAdminEditDialog(targetProfile: UserProfile) {
        val dialog = com.google.android.material.bottomsheet.BottomSheetDialog(this)
        val dialogView = LayoutInflater.from(this).inflate(R.layout.bottom_name_change, null)
        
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
            
            AlertDialog.Builder(this, R.style.CustomAlertDialog)
                .setTitle("Geschlecht wählen")
                .setSingleChoiceItems(genders, checkedItem) { d, which ->
                    currentGender = genders[which]
                    tvSelectedGender.text = currentGender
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
                                statusList = Gson().toJson(selectedStatus),
                                rolesList = Gson().toJson(selectedRoles)
                            )
                            localDb.userDao().updateUser(updatedLocal)
                        }
                    }
                    Toast.makeText(this@OtherUserProfileActivity, "Nutzer aktualisiert", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                    finish()
                }
                .addOnFailureListener { e ->
                    Toast.makeText(this@OtherUserProfileActivity, "Fehler: ${e.message}", Toast.LENGTH_SHORT).show()
                }
        }
        
        dialog.setContentView(dialogView)
        dialog.show()
    }

    private fun showMultiSelectDialog(title: String, options: List<String>, selectedList: MutableList<String>, onDismiss: () -> Unit) {
        val checkedItems = BooleanArray(options.size) { index ->
            selectedList.contains(options[index])
        }

        AlertDialog.Builder(this, R.style.CustomAlertDialog)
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
        val sharedPref = getSharedPreferences("user_data", Context.MODE_PRIVATE)
        sharedPref.edit().apply {
            putString("simulated_user", targetProfile.username)
            apply()
        }
        
        Toast.makeText(this, "Ansicht gewechselt zu @${targetProfile.username}", Toast.LENGTH_LONG).show()
        
        val intent = Intent(this, ProfileActivity::class.java)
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

    private fun startDashboardRotator() {
        restartRotator()
    }

    private var rotatorJob: kotlinx.coroutines.Job? = null

    private fun restartRotator() {
        rotatorJob?.cancel()
        rotatorJob = lifecycleScope.launch {
            val card = findViewById<View>(R.id.cardOtherTip) ?: return@launch
            val progressValue = findViewById<View>(R.id.progressOtherValue) ?: return@launch

            while (true) {
                updateDashboardUI()
                
                val totalSteps = 100
                val duration = 5000L 
                val stepDelay = duration / totalSteps
                
                val maxWidth = card.width - (48 * resources.displayMetrics.density).toInt()
                
                for (i in 0..totalSteps) {
                    val params = progressValue.layoutParams
                    params.width = if (maxWidth > 0) (maxWidth * i) / totalSteps else 0
                    progressValue.layoutParams = params
                    delay(stepDelay)
                }

                currentDashboardIndex = (currentDashboardIndex + 1) % dashboardItems.size
            }
        }
    }

    private fun updateDashboardUI() {
        val tvTitle = findViewById<TextView>(R.id.tvOtherDashboardTitle) ?: return
        val tvText = findViewById<TextView>(R.id.tvOtherTipText) ?: return
        val card = findViewById<View>(R.id.cardOtherTip) ?: return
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

    override fun onDestroy() {
        super.onDestroy()
        rotatorJob?.cancel()
    }
}
