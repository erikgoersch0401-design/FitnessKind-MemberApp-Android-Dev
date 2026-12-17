package com.example.fitnesskindv6

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.card.MaterialCardView
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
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
    private var friendshipListener: ListenerRegistration? = null
    private var userDocListener: ListenerRegistration? = null
    private var followersListener: ListenerRegistration? = null
    private var followingListener: ListenerRegistration? = null
    private var followRelationListener: ListenerRegistration? = null
    private var targetPostsListener: ListenerRegistration? = null
    private var targetStoriesListener: ListenerRegistration? = null
    private var targetHighlightsListener: ListenerRegistration? = null
    private var firstPostAlertListener: ListenerRegistration? = null

    private var myUidCached: String = ""
    private var myNameCached: String = "Mitglied"
    private var isFriendAccepted: Boolean = false
    private var isFollowingTarget: Boolean = false
    private var isFirstPostBellActive: Boolean = false
    private var targetFollowersCount: Int = 0
    private var targetFollowingCount: Int = 0
    private var targetPosts: List<ExperienceActivity.ExperiencePost> = emptyList()
    private var targetArchivedStories: List<ExperienceActivity.ExperienceStory> = emptyList()
    private var targetExplicitHighlights: List<ExperienceProfileHelper.ExplicitHighlightDoc> = emptyList()
    private var targetHighlightItems: List<ExperienceProfileHelper.HighlightItem> = emptyList()
    private var isHighlightsExpanded: Boolean = false
    private var activeSectionTab: String = "posts"

    private var profileOrbitController: ExperienceProfileOrbitController? = null
    private var highlightRingAnimator: ObjectAnimator? = null
    private var highlightStarAnimator: ObjectAnimator? = null

    private lateinit var otherProfileRoot: View
    private lateinit var llOtherSocialIcons: LinearLayout
    private lateinit var tvOrbitDisplayName: TextView
    private lateinit var tvOrbitHandle: TextView
    private lateinit var llOtherBioWrap: View
    private lateinit var tvOtherBio: TextView
    private lateinit var tvOtherBioMore: TextView
    private lateinit var tvOtherPostsCount: TextView
    private lateinit var tvOtherPostsLabel: TextView
    private lateinit var tvOtherFollowersCount: TextView
    private lateinit var tvOtherFollowingCount: TextView
    private lateinit var flOtherBottomSwapSlot: View
    private lateinit var llOtherStatsRow: View
    private lateinit var llOtherHighlightsToggle: View
    private lateinit var ivOtherHighlightsGlowRing: ImageView
    private lateinit var ivOtherHighlightsStar: ImageView
    private lateinit var ivOtherHighlightsArrow: ImageView
    private lateinit var llOtherHighlightsDrawer: View
    private lateinit var hsvOtherHighlights: HorizontalScrollView
    private lateinit var llOtherHighlightsList: LinearLayout
    private lateinit var btnOtherFollow: Button
    private lateinit var tabOtherPosts: View
    private lateinit var tvTabOtherPosts: TextView
    private lateinit var vTabOtherPostsInd: View
    private lateinit var tabOtherDashboard: View
    private lateinit var tvTabOtherDashboard: TextView
    private lateinit var vTabOtherDashboardInd: View
    private lateinit var llOtherPostsContainer: View
    private lateinit var llOtherDashboardContainer: View
    private lateinit var rvOtherExperiencePosts: RecyclerView
    private lateinit var llOtherEmptyState: View
    private lateinit var tvOtherEmptyHeadline: TextView
    private lateinit var llOtherFirstPostBellToggle: MaterialCardView
    private lateinit var ivOtherFirstPostBellIcon: ImageView
    private lateinit var tvOtherFirstPostBellLabel: TextView
    private lateinit var otherGridAdapter: ExperienceProfileHelper.ExperienceProfileGridAdapter

    private val categoryPhotoObserver: () -> Unit = {
        if (!isFinishing && !isDestroyed && ::userProfile.isInitialized) {
            findViewById<ImageView>(R.id.ivOtherProfilePic)?.let { iv ->
                UserUIHelper.loadProfileAvatar(iv, userProfile, 14)
            }
        }
    }

    data class DashboardItem(val title: String, val content: String, val bgColor: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.bottom_other_user_profile)

        val targetUsername = intent.getStringExtra("target_username") ?: intent.getStringExtra("TARGET_USERNAME")
        val targetUidExtra = intent.getStringExtra("target_uid").orEmpty().trim()
        val targetNameExtra = intent.getStringExtra("target_name").orEmpty().trim()
        val profileJson = intent.getStringExtra("user_profile_json")
        val profileObj = if (android.os.Build.VERSION.SDK_INT >= 33) {
            intent.getSerializableExtra("user_profile", UserProfile::class.java) ?: intent.getSerializableExtra("TARGET_USER", UserProfile::class.java)
        } else {
            @Suppress("DEPRECATION")
            (intent.getSerializableExtra("user_profile") ?: intent.getSerializableExtra("TARGET_USER")) as? UserProfile
        }

        userProfile = when {
            profileObj != null -> profileObj
            profileJson != null -> Gson().fromJson(profileJson, UserProfile::class.java)
            targetUidExtra.isNotBlank() -> UserProfile(
                uid = targetUidExtra,
                view_username = targetNameExtra.ifBlank { "Mitglied" },
                save_username = targetUsername?.takeIf { it.isNotBlank() } ?: targetUidExtra
            )
            targetUsername != null -> UserProfile(save_username = targetUsername)
            else -> {
                Toast.makeText(this, "Profil konnte nicht geladen werden", Toast.LENGTH_SHORT).show()
                finish()
                return
            }
        }

        val finalProfile = userProfile

        bindExperienceMixViews()

        val ivProfile = findViewById<ImageView>(R.id.ivOtherProfilePic)
        val tvUsername = findViewById<TextView>(R.id.tvOtherUsername)
        val ivVerified = findViewById<ImageView>(R.id.ivOtherVerified)
        val tvMemberSince = findViewById<TextView>(R.id.tvOtherMemberSince)

        val btnStudios = findViewById<Button>(R.id.btnOtherStudios)
        val btnMenu = findViewById<ImageButton>(R.id.btnOtherUserMenu)
        btnFriendStatus = findViewById(R.id.btnOtherUserAdd)
        btnChat = findViewById(R.id.btnOtherUserChat)
        val btnBack = findViewById<ImageButton>(R.id.btnBackOtherProfile)

        btnBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        UserUIHelper.addCategoryPhotoObserver(categoryPhotoObserver)

        bindExperienceProfileHeader(finalProfile)

        // Daten aktuell aus der Cloud laden
        refreshProfileDataFromCloud(finalProfile.save_username)

        setupDashboardItems(finalProfile)
        startDashboardRotator()

        val tvLabel = findViewById<TextView>(R.id.tvOtherUserLabel)
        val cgLabels = findViewById<com.google.android.material.chip.ChipGroup>(R.id.cgOtherLabels)
        UserUIHelper.applyFitnessKindIdentity(finalProfile, tvUsername, ivVerified, tvLabel, cgLabels)

        val dateFormat = SimpleDateFormat("dd. MMMM yy", Locale.GERMAN)
        tvMemberSince.text = "Mitglied seit: ${dateFormat.format(Date(finalProfile.createdAt))}"

        UserUIHelper.loadProfileAvatar(ivProfile, finalProfile, 14)

        checkFriendshipStatus(finalProfile)
        attachExperienceProfileListeners(finalProfile)

        btnStudios.setOnClickListener {
            val intent = Intent(this, OtherUserStudiosActivity::class.java).apply {
                putExtra("uid", userProfile.uid)
                putExtra("view_username", userProfile.view_username)
                putStringArrayListExtra("studios", ArrayList(userProfile.studios))
                putExtra("favoriteStudio", userProfile.favoriteStudio)
            }
            startActivity(intent)
        }
        btnMenu.setOnClickListener { showOtherUserOptionsMenu(userProfile) }

        btnFriendStatus.setOnClickListener {
            lifecycleScope.launch {
                val currentUser = localDb.userDao().getCurrentUser() ?: return@launch
                val myUid = currentUser.uid
                val targetUid = userProfile.uid

                val sortedList = listOf(myUid, targetUid).sorted()
                val docId = "${sortedList[0]}_${sortedList[1]}"

                db.collection("friendships").document(docId).get()
                    .addOnSuccessListener { doc ->
                        var currentStatus = "none"
                        
                        if (doc.exists()) {
                            val s = doc.getString("status")
                            val fromUid = doc.getString("fromUid")
                            if (s == "accepted") currentStatus = "accepted"
                            else if (s == "pending") {
                                currentStatus = if (fromUid == myUid) "pending" else "incoming"
                            }
                        }

                        when (currentStatus) {
                            "none" -> sendFriendRequest()
                            "incoming" -> {
                                db.collection("friendships").document(docId).update("status", "accepted")
                                    .addOnSuccessListener {
                                        // Atomic Counters Update
                                        val myRef = db.collection("users").document(myUid)
                                        val otherRef = db.collection("users").document(targetUid)

                                        db.runTransaction { transaction ->
                                            transaction.update(myRef, "friendCount", FieldValue.increment(1))
                                            transaction.update(myRef, "friendRequestsReceivedCount", FieldValue.increment(-1))
                                            transaction.update(otherRef, "friendCount", FieldValue.increment(1))
                                            transaction.update(otherRef, "friendRequestsPendingCount", FieldValue.increment(-1))
                                            null
                                        }

                                        Toast.makeText(this@OtherUserProfileActivity, "Anfrage angenommen!", Toast.LENGTH_SHORT).show()
                                        FcmNotificationSender.sendNotification(
                                            toUid = userProfile.uid,
                                            type = "friend_accepted",
                                            senderName = currentUser.save_username,
                                            senderUid = myUid
                                        )
                                    }
                            }
                            "pending" -> Toast.makeText(this@OtherUserProfileActivity, "Anfrage ist noch offen...", Toast.LENGTH_SHORT).show()
                            "accepted" -> Toast.makeText(this@OtherUserProfileActivity, "Ihr seid bereits befreundet", Toast.LENGTH_SHORT).show()
                        }
                    }
            }
        }

        btnChat.setOnClickListener {
            MenuHelper.showDirectChatMenu(this, userProfile)
        }
    }

    private fun checkFriendshipStatus(targetProfile: UserProfile) {
        lifecycleScope.launch {
            val currentUser = localDb.userDao().getCurrentUser() ?: return@launch
            val myUid = currentUser.uid
            myUidCached = myUid
            myNameCached = currentUser.view_username.ifBlank { currentUser.save_username.ifBlank { "Mitglied" } }
            val otherUid = targetProfile.uid.ifBlank { targetProfile.save_username.trim().lowercase(Locale.ROOT) }
            if (otherUid.isBlank()) return@launch

            // Eindeutige ID basierend auf UIDs statt Namen
            val sortedList = listOf(myUid, otherUid).sorted()
            val docId = "${sortedList[0]}_${sortedList[1]}"

            friendshipListener?.remove()
            friendshipListener = db.collection("friendships").document(docId).addSnapshotListener { doc, _ ->
                var status = "none"
                if (doc != null && doc.exists()) {
                    val s = doc.getString("status")
                    val from = doc.getString("fromUid") // Wir nutzen jetzt fromUid

                    if (s == "accepted") {
                        status = "accepted"
                    } else if (s == "pending") {
                        status = if (from == myUid) "pending" else "incoming"
                    }
                }
                isFriendAccepted = (status == "accepted")
                UserUIHelper.applyFriendshipStatus(status, btnFriendStatus)
            }

            // Live-Update für Identitätsmerkmale & Profilbild (inkl. photoUpdatedAt & Kategorie-Foto)
            userDocListener?.remove()
            userDocListener = db.collection("users").document(otherUid).addSnapshotListener { uDoc, _ ->
                val updatedProfile = uDoc?.let { UserUIHelper.parseUserProfileDoc(it) } ?: return@addSnapshotListener
                userProfile = updatedProfile
                bindExperienceProfileHeader(updatedProfile)
                val tvUsername = findViewById<TextView>(R.id.tvOtherUsername)
                val ivVerified = findViewById<ImageView>(R.id.ivOtherVerified)
                val tvLabel = findViewById<TextView>(R.id.tvOtherUserLabel)
                val cgLabels = findViewById<com.google.android.material.chip.ChipGroup>(R.id.cgOtherLabels)
                UserUIHelper.applyFitnessKindIdentity(updatedProfile, tvUsername, ivVerified, tvLabel, cgLabels)

                val ivProfile = findViewById<ImageView>(R.id.ivOtherProfilePic)
                UserUIHelper.loadProfileAvatar(ivProfile, updatedProfile, 14)
            }
        }
    }

    private fun sendFriendRequest() {
        lifecycleScope.launch {
            val currentUser = localDb.userDao().getCurrentUser() ?: return@launch
            val myUid = currentUser.uid
            val myUsername = currentUser.save_username
            val targetUid = userProfile.uid
            val targetUsername = userProfile.save_username

            val sortedList = listOf(myUid, targetUid).sorted()
            val docId = "${sortedList[0]}_${sortedList[1]}"
            
            val data = hashMapOf(
                "uids" to sortedList,
                "users" to listOf(myUsername, targetUsername),
                "fromUid" to myUid,
                "toUid" to targetUid,
                "status" to "pending",
                "timestamp" to System.currentTimeMillis()
            )

            db.collection("friendships").document(docId).set(data)
                .addOnSuccessListener {
                    // Atomic Counters Update
                    val myRef = db.collection("users").document(myUid)
                    val otherRef = db.collection("users").document(targetUid)

                    db.runBatch { batch ->
                        batch.update(myRef, "friendRequestsPendingCount", FieldValue.increment(1))
                        batch.update(otherRef, "friendRequestsReceivedCount", FieldValue.increment(1))
                    }

                    Toast.makeText(this@OtherUserProfileActivity, "Anfrage an @$targetUsername gesendet!", Toast.LENGTH_SHORT).show()
                    UserUIHelper.applyFriendshipStatus("pending", btnFriendStatus)
                    
                    // Benachrichtigung senden
                    FcmNotificationSender.sendNotification(
                        toUid = targetUid,
                        type = "friend_request",
                        senderName = myUsername,
                        extraData = mapOf("senderUsername" to myUsername),
                        senderUid = myUid
                    )
                }
        }
    }

    private fun updateFriendIcon(status: String) {
        UserUIHelper.applyFriendshipStatus(status, btnFriendStatus)
    }

    private fun showOtherUserOptionsMenu(targetProfile: UserProfile) {
        val dialog = com.google.android.material.bottomsheet.BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_other_user_options, null)
        view.findViewById<TextView>(R.id.tvOptionMenuTitle).text = "@${targetProfile.save_username}"

        val optionBlock = view.findViewById<TextView>(R.id.optionBlock)
        val optionMute = view.findViewById<TextView>(R.id.optionMute)
        val optionReport = view.findViewById<TextView>(R.id.optionReport)
        val optionEdit = view.findViewById<TextView>(R.id.optionEdit)
        val btnRemoveFriend = view.findViewById<TextView>(R.id.optionRemoveFriend) ?: null

        lifecycleScope.launch {
            val currentUser = localDb.userDao().getCurrentUser()
            if (currentUser?.isAdmin == true) {
                optionEdit.visibility = View.VISIBLE
            }
        }

        if (targetProfile.save_username.equals("FitnessKing", ignoreCase = true)) {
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
            Toast.makeText(this, "${targetProfile.view_username} wurde blockiert", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }
        optionMute.setOnClickListener {
            Toast.makeText(this, "${targetProfile.view_username} wurde stummgeschaltet", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }
        optionReport.setOnClickListener {
            Toast.makeText(this, "Meldung für ${targetProfile.view_username} wurde gesendet", Toast.LENGTH_SHORT).show()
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
        val isSystemAccount = targetProfile.rolesList.contains("Admin") || targetProfile.rolesList.contains("System")
        if (isSystemAccount) {
            Toast.makeText(this, "System-Accounts können nicht entfernt werden.", Toast.LENGTH_SHORT).show()
            return
        }
        
        lifecycleScope.launch {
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

                    Toast.makeText(this@OtherUserProfileActivity, "Freund entfernt", Toast.LENGTH_SHORT).show()
                }
                .addOnFailureListener {
                    Toast.makeText(this@OtherUserProfileActivity, "Fehler beim Entfernen", Toast.LENGTH_SHORT).show()
                }
        }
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
        
        etUsername.setText(targetProfile.save_username)
        etDisplayName.setText(targetProfile.view_username)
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

            val newSaveUsername = etUsername.text.toString().trim().lowercase()
            val newViewUsername = etDisplayName.text.toString().trim()
            val isVerified = switchVerified.isChecked

            if (newSaveUsername.isEmpty() || newViewUsername.isEmpty()) return@setOnClickListener

            val primaryLabel = if (selectedStatus.contains("Admin")) "Admin" 
                               else if (selectedStatus.contains("Studioleitung")) "Studioleitung"
                               else if (selectedStatus.contains("Trainer")) "Trainer"
                               else "Mitglied"

            val updatedData = mutableMapOf<String, Any>(
                "save_username" to newSaveUsername,
                "view_username" to newViewUsername,
                "userLabel" to primaryLabel,
                "isVerified" to isVerified,
                "statusList" to selectedStatus,
                "rolesList" to selectedRoles,
                "gender" to currentGender,
                "isAdmin" to (primaryLabel == "Admin")
            )

            val docId = targetProfile.uid
            db.collection("users").document(docId).update(updatedData)
                .addOnSuccessListener {
                    lifecycleScope.launch {
                        val currentUser = localDb.userDao().getCurrentUser()
                        if (currentUser?.uid == targetProfile.uid) {
                            val updatedLocal = currentUser.copy(
                                save_username = newSaveUsername,
                                view_username = newViewUsername,
                                userLabel = primaryLabel,
                                isVerified = isVerified,
                                gender = currentGender,
                                statusList = Gson().toJson(selectedStatus),
                                rolesList = Gson().toJson(selectedRoles),
                                isAdmin = (primaryLabel == "Admin")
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
            putString("simulated_user", targetProfile.save_username)
            apply()
        }
        
        Toast.makeText(this, "Ansicht gewechselt zu @${targetProfile.save_username}", Toast.LENGTH_LONG).show()
        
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

    private fun refreshProfileDataFromCloud(username: String) {
        val uid = userProfile.uid.ifBlank { username.trim().lowercase(Locale.ROOT) }
        if (uid.isEmpty()) return

        db.collection("users").document(uid).get()
            .addOnSuccessListener { doc ->
                val cloudProfile = UserUIHelper.parseUserProfileDoc(doc) ?: return@addOnSuccessListener
                bindExperienceProfileHeader(cloudProfile)

                val tvUsername = findViewById<TextView>(R.id.tvOtherUsername)
                val ivVerified = findViewById<ImageView>(R.id.ivOtherVerified)
                val tvLabel = findViewById<TextView>(R.id.tvOtherUserLabel)
                val cgLabels = findViewById<com.google.android.material.chip.ChipGroup>(R.id.cgOtherLabels)

                UserUIHelper.applyFitnessKindIdentity(cloudProfile, tvUsername, ivVerified, tvLabel, cgLabels)

                val ivProfile = findViewById<ImageView>(R.id.ivOtherProfilePic)
                UserUIHelper.loadProfileAvatar(ivProfile, cloudProfile, 14)

                // Falls Admin-Werte geändert wurden
                setupDashboardItems(cloudProfile)
                updateDashboardUI()

                val dateFormat = SimpleDateFormat("dd. MMMM yy", Locale.GERMAN)
                findViewById<TextView>(R.id.tvOtherMemberSince)?.text =
                    "Mitglied seit: ${dateFormat.format(Date(cloudProfile.createdAt))}"

                // userProfile Instanz für spätere Klicks (z.B. Chat) aktualisieren
                userProfile = cloudProfile
            }
    }

    private fun bindExperienceMixViews() {
        otherProfileRoot = findViewById(R.id.otherProfileRoot)
        llOtherSocialIcons = findViewById(R.id.llOtherSocialIcons)
        tvOrbitDisplayName = findViewById(R.id.tvOtherOrbitDisplayName)
        tvOrbitHandle = findViewById(R.id.tvOtherOrbitHandle)
        llOtherBioWrap = findViewById(R.id.llOtherBioWrap)
        tvOtherBio = findViewById(R.id.tvOtherBio)
        tvOtherBioMore = findViewById(R.id.tvOtherBioMore)
        tvOtherPostsCount = findViewById(R.id.tvOtherPostsCount)
        tvOtherPostsLabel = findViewById(R.id.tvOtherPostsLabel)
        tvOtherFollowersCount = findViewById(R.id.tvOtherFollowersCount)
        tvOtherFollowingCount = findViewById(R.id.tvOtherFollowingCount)
        flOtherBottomSwapSlot = findViewById(R.id.flOtherBottomSwapSlot)
        llOtherStatsRow = findViewById(R.id.llOtherStatsRow)
        llOtherHighlightsToggle = findViewById(R.id.llOtherHighlightsToggle)
        ivOtherHighlightsGlowRing = findViewById(R.id.ivOtherHighlightsGlowRing)
        ivOtherHighlightsStar = findViewById(R.id.ivOtherHighlightsStar)
        ivOtherHighlightsArrow = findViewById(R.id.ivOtherHighlightsArrow)
        llOtherHighlightsDrawer = findViewById(R.id.llOtherHighlightsDrawer)
        hsvOtherHighlights = findViewById(R.id.hsvOtherHighlights)
        llOtherHighlightsList = findViewById(R.id.llOtherHighlightsList)
        btnOtherFollow = findViewById(R.id.btnOtherFollow)
        tabOtherPosts = findViewById(R.id.tabOtherPosts)
        tvTabOtherPosts = findViewById(R.id.tvTabOtherPosts)
        vTabOtherPostsInd = findViewById(R.id.vTabOtherPostsInd)
        tabOtherDashboard = findViewById(R.id.tabOtherDashboard)
        tvTabOtherDashboard = findViewById(R.id.tvTabOtherDashboard)
        vTabOtherDashboardInd = findViewById(R.id.vTabOtherDashboardInd)
        llOtherPostsContainer = findViewById(R.id.llOtherPostsContainer)
        llOtherDashboardContainer = findViewById(R.id.llOtherDashboardContainer)
        rvOtherExperiencePosts = findViewById(R.id.rvOtherExperiencePosts)
        llOtherEmptyState = findViewById(R.id.llOtherEmptyState)
        tvOtherEmptyHeadline = findViewById(R.id.tvOtherEmptyHeadline)
        llOtherFirstPostBellToggle = findViewById(R.id.llOtherFirstPostBellToggle)
        ivOtherFirstPostBellIcon = findViewById(R.id.ivOtherFirstPostBellIcon)
        tvOtherFirstPostBellLabel = findViewById(R.id.tvOtherFirstPostBellLabel)

        val density = resources.displayMetrics.density
        profileOrbitController = ExperienceProfileOrbitController(
            topBubble = tvOrbitDisplayName,
            bottomBubble = tvOrbitHandle,
            orbitRadiusXPx = 36f * density,
            orbitRadiusYPx = 38f * density
        )

        otherGridAdapter = ExperienceProfileHelper.ExperienceProfileGridAdapter(
            onPostClick = { post -> openPostPreview(post) },
            onPostLongPress = { post -> openPostPreview(post) }
        )
        rvOtherExperiencePosts.layoutManager = GridLayoutManager(this, 3)
        rvOtherExperiencePosts.adapter = otherGridAdapter

        llOtherHighlightsToggle.setOnClickListener { toggleOtherHighlightsExpanded() }
        btnOtherFollow.setOnClickListener { toggleFollowTarget() }
        llOtherFirstPostBellToggle.setOnClickListener { toggleOtherFirstPostBell() }
        tabOtherPosts.setOnClickListener { switchSectionTab("posts") }
        tabOtherDashboard.setOnClickListener { switchSectionTab("dashboard") }

        switchSectionTab("posts")
    }

    private fun bindExperienceProfileHeader(profile: UserProfile) {
        val displayName = profile.view_username.ifBlank { profile.save_username.ifBlank { "Mitglied" } }
        val handle = profile.save_username.ifBlank { displayName.lowercase(Locale.ROOT) }
        findViewById<TextView>(R.id.tvProfileTitle)?.text = displayName
        findViewById<TextView>(R.id.tvProfileSubtitle)?.text = "@$handle"

        tvOrbitDisplayName.text = displayName
        tvOrbitHandle.text = "@$handle"

        ExperienceProfileHelper.bindBioWithMorePreview(
            activity = this,
            rootToBlur = otherProfileRoot,
            tvBio = tvOtherBio,
            tvMore = tvOtherBioMore,
            bioWrap = llOtherBioWrap,
            bioText = profile.bio,
            displayName = displayName,
            handle = handle,
            profile = profile
        )
        ExperienceProfileHelper.bindSocialIconRail(
            context = this,
            container = llOtherSocialIcons,
            instagram = profile.instagram,
            tiktok = profile.tiktok,
            xPlatform = profile.xPlatform
        )

        tvOtherEmptyHeadline.text = "$displayName hat noch keinen Beitrag gepostet."
    }

    private fun attachExperienceProfileListeners(profile: UserProfile) {
        val targetUid = profile.uid.ifBlank { profile.save_username.trim().lowercase(Locale.ROOT) }
        if (targetUid.isBlank()) return

        targetPostsListener?.remove()
        targetPostsListener = db.collection("experience_posts")
            .whereEqualTo("authorUid", targetUid)
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null) return@addSnapshotListener
                targetPosts = snap.documents
                    .map { ExperienceProfileHelper.parsePost(it) }
                    .sortedByDescending { it.timestamp }
                updateStatsAndGrid()
            }

        followersListener?.remove()
        followersListener = db.collection("experience_follows")
            .whereEqualTo("followingUid", targetUid)
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null) return@addSnapshotListener
                targetFollowersCount = snap.size()
                updateStatsAndGrid()
            }

        followingListener?.remove()
        followingListener = db.collection("experience_follows")
            .whereEqualTo("followerUid", targetUid)
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null) return@addSnapshotListener
                targetFollowingCount = snap.size()
                updateStatsAndGrid()
            }

        targetStoriesListener?.remove()
        targetStoriesListener = db.collection("experience_stories")
            .whereEqualTo("authorUid", targetUid)
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null) return@addSnapshotListener
                targetArchivedStories = snap.documents
                    .map { ExperienceProfileHelper.parseStory(it) }
                    .sortedByDescending { it.timestamp }
                rebuildAndRenderHighlights()
            }

        targetHighlightsListener?.remove()
        targetHighlightsListener = db.collection("experience_highlights")
            .whereEqualTo("authorUid", targetUid)
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null) return@addSnapshotListener
                targetExplicitHighlights = snap.documents.map { doc ->
                    val rawIds = (doc.get("storyIds") as? List<*>)
                        ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
                        ?: emptyList()
                    ExperienceProfileHelper.ExplicitHighlightDoc(
                        id = doc.id,
                        title = doc.getString("title").orEmpty().trim(),
                        coverUrl = doc.getString("coverUrl").orEmpty().trim(),
                        storyIds = rawIds,
                        timestamp = (doc.get("timestamp") as? Number)?.toLong() ?: 0L
                    )
                }.sortedByDescending { it.timestamp }
                rebuildAndRenderHighlights()
            }

        lifecycleScope.launch {
            val current = localDb.userDao().getCurrentUser() ?: return@launch
            myUidCached = current.uid
            myNameCached = current.view_username.ifBlank { current.save_username.ifBlank { "Mitglied" } }
            if (myUidCached.isBlank()) return@launch

            if (myUidCached == targetUid) {
                btnOtherFollow.visibility = View.GONE
            } else {
                btnOtherFollow.visibility = View.VISIBLE
                followRelationListener?.remove()
                followRelationListener = db.collection("experience_follows")
                    .document("${myUidCached}_${targetUid}")
                    .addSnapshotListener { doc, _ ->
                        isFollowingTarget = (doc?.exists() == true)
                        refreshFollowButtonUi()
                    }
            }

            firstPostAlertListener?.remove()
            firstPostAlertListener = db.collection("experience_post_alerts")
                .document("${myUidCached}_${targetUid}")
                .addSnapshotListener { doc, _ ->
                    isFirstPostBellActive = (doc?.exists() == true && doc.getBoolean("active") == true)
                    refreshFirstPostBellUi()
                }
        }
    }

    private fun updateStatsAndGrid() {
        val count = targetPosts.size
        tvOtherPostsCount.text = count.toString()
        tvOtherPostsLabel.text = if (count == 1) "Beitrag" else "Beiträge"
        tvOtherFollowersCount.text = targetFollowersCount.toString()
        tvOtherFollowingCount.text = targetFollowingCount.toString()

        if (targetPosts.isEmpty()) {
            rvOtherExperiencePosts.visibility = View.GONE
            llOtherEmptyState.visibility = View.VISIBLE
            otherGridAdapter.submitPosts(emptyList())
            refreshFirstPostBellUi()
        } else {
            llOtherEmptyState.visibility = View.GONE
            rvOtherExperiencePosts.visibility = View.VISIBLE
            otherGridAdapter.submitPosts(targetPosts)
        }
    }

    private fun toggleFollowTarget() {
        val targetUid = userProfile.uid.ifBlank { userProfile.save_username.trim().lowercase(Locale.ROOT) }
        if (myUidCached.isBlank() || targetUid.isBlank() || myUidCached == targetUid) return
        val docRef = db.collection("experience_follows").document("${myUidCached}_${targetUid}")
        val nextFollowing = !isFollowingTarget
        isFollowingTarget = nextFollowing
        refreshFollowButtonUi()
        if (nextFollowing) {
            val data = hashMapOf(
                "followerUid" to myUidCached,
                "followingUid" to targetUid,
                "timestamp" to System.currentTimeMillis()
            )
            docRef.set(data)
        } else {
            docRef.delete()
        }
    }

    private fun refreshFollowButtonUi() {
        val selectedRed = ExperienceProfileHelper.resolveAttrColor(this, R.attr.selected_red, Color.parseColor("#CC0000"))
        val surfaceBg = ExperienceProfileHelper.resolveAttrColor(this, R.attr.surface_bg, Color.DKGRAY)
        val textPrimary = ExperienceProfileHelper.resolveAttrColor(this, R.attr.text_primary, Color.WHITE)
        if (isFollowingTarget) {
            btnOtherFollow.text = "Gefolgt"
            btnOtherFollow.backgroundTintList = ColorStateList.valueOf(surfaceBg)
            btnOtherFollow.setTextColor(textPrimary)
        } else {
            btnOtherFollow.text = "Folgen"
            btnOtherFollow.backgroundTintList = ColorStateList.valueOf(selectedRed)
            btnOtherFollow.setTextColor(Color.WHITE)
        }
    }

    private fun toggleOtherFirstPostBell() {
        val targetUid = userProfile.uid.ifBlank { userProfile.save_username.trim().lowercase(Locale.ROOT) }
        if (myUidCached.isBlank() || targetUid.isBlank()) return
        val nextActive = !isFirstPostBellActive
        isFirstPostBellActive = nextActive
        refreshFirstPostBellUi()

        val displayName = userProfile.view_username.ifBlank { userProfile.save_username.ifBlank { "Mitglied" } }
        val payload = hashMapOf(
            "subscriberUid" to myUidCached,
            "targetUid" to targetUid,
            "targetName" to displayName,
            "active" to nextActive,
            "updatedAt" to System.currentTimeMillis()
        )
        db.collection("experience_post_alerts")
            .document("${myUidCached}_${targetUid}")
            .set(payload)
            .addOnSuccessListener {
                val msg = if (nextActive) {
                    "Glocke aktiviert: Du erhältst beim ersten Beitrag eine Mitteilung."
                } else {
                    "Glocke deaktiviert."
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
    }

    private fun refreshFirstPostBellUi() {
        val displayName = userProfile.view_username.ifBlank { userProfile.save_username.ifBlank { "Mitglied" } }
        tvOtherEmptyHeadline.text = "$displayName hat noch keinen Beitrag gepostet."
        val density = resources.displayMetrics.density
        val selectedRed = ExperienceProfileHelper.resolveAttrColor(this, R.attr.selected_red, Color.parseColor("#CC0000"))
        val normalColor = ExperienceProfileHelper.resolveAttrColor(this, R.attr.text_primary, Color.WHITE)
        val tintColor = if (isFirstPostBellActive) selectedRed else normalColor

        ivOtherFirstPostBellIcon.imageTintList = ColorStateList.valueOf(tintColor)
        tvOtherFirstPostBellLabel.setTextColor(tintColor)
        tvOtherFirstPostBellLabel.text = if (isFirstPostBellActive) "Benachrichtigung aktiv" else "Benachrichtigen"
        llOtherFirstPostBellToggle.strokeColor = if (isFirstPostBellActive) selectedRed else Color.parseColor("#4D888888")
        llOtherFirstPostBellToggle.strokeWidth = ((if (isFirstPostBellActive) 1.8f else 1.2f) * density).toInt().coerceAtLeast(1)
    }

    private fun switchSectionTab(tab: String) {
        activeSectionTab = tab
        val selectedRed = ExperienceProfileHelper.resolveAttrColor(this, R.attr.selected_red, Color.parseColor("#CC0000"))
        val secondary = ExperienceProfileHelper.resolveAttrColor(this, R.attr.text_secondary, Color.GRAY)
        val isPosts = (tab == "posts")

        llOtherPostsContainer.visibility = if (isPosts) View.VISIBLE else View.GONE
        llOtherDashboardContainer.visibility = if (isPosts) View.GONE else View.VISIBLE

        tvTabOtherPosts.setTextColor(if (isPosts) selectedRed else secondary)
        vTabOtherPostsInd.setBackgroundColor(if (isPosts) selectedRed else Color.TRANSPARENT)
        tvTabOtherDashboard.setTextColor(if (!isPosts) selectedRed else secondary)
        vTabOtherDashboardInd.setBackgroundColor(if (!isPosts) selectedRed else Color.TRANSPARENT)
    }

    private fun rebuildAndRenderHighlights() {
        targetHighlightItems = ExperienceProfileHelper.buildHighlightItems(
            targetArchivedStories,
            targetExplicitHighlights
        )
        llOtherStatsRow.animate().cancel()
        llOtherHighlightsDrawer.animate().cancel()

        if (targetHighlightItems.isEmpty()) {
            isHighlightsExpanded = false
            llOtherHighlightsToggle.visibility = View.GONE
            llOtherHighlightsDrawer.visibility = View.GONE
            llOtherHighlightsDrawer.translationY = 0f
            llOtherHighlightsDrawer.alpha = 1f
            llOtherStatsRow.visibility = View.VISIBLE
            llOtherStatsRow.translationY = 0f
            llOtherStatsRow.alpha = 1f
            ivOtherHighlightsArrow.rotation = 0f
            ivOtherHighlightsArrow.imageTintList = ColorStateList.valueOf(
                ExperienceProfileHelper.resolveAttrColor(this, R.attr.text_primary, Color.WHITE)
            )
            llOtherHighlightsList.removeAllViews()
            stopHighlightsAnimation()
            return
        }

        llOtherHighlightsToggle.visibility = View.VISIBLE
        llOtherStatsRow.translationY = 0f
        llOtherStatsRow.alpha = 1f
        llOtherHighlightsDrawer.translationY = 0f
        llOtherHighlightsDrawer.alpha = 1f
        llOtherStatsRow.visibility = if (isHighlightsExpanded) View.GONE else View.VISIBLE
        llOtherHighlightsDrawer.visibility = if (isHighlightsExpanded) View.VISIBLE else View.GONE
        ivOtherHighlightsArrow.rotation = if (isHighlightsExpanded) 90f else 0f
        ivOtherHighlightsArrow.imageTintList = ColorStateList.valueOf(
            if (isHighlightsExpanded) Color.parseColor("#FFB300")
            else ExperienceProfileHelper.resolveAttrColor(this, R.attr.text_primary, Color.WHITE)
        )

        llOtherHighlightsList.removeAllViews()
        val inflater = LayoutInflater.from(this)
        for (item in targetHighlightItems) {
            val cell = inflater.inflate(R.layout.item_experience_highlight, llOtherHighlightsList, false)
            val ivCover = cell.findViewById<ImageView>(R.id.ivHighlightCover)
            val tvThumb = cell.findViewById<TextView>(R.id.tvHighlightTextThumb)
            val tvLabel = cell.findViewById<TextView>(R.id.tvHighlightLabel)

            tvLabel.text = item.title
            if (item.coverUrl.isNotBlank()) {
                ivCover.visibility = View.VISIBLE
                tvThumb.visibility = View.GONE
                Glide.with(this).load(item.coverUrl).centerCrop().into(ivCover)
            } else {
                ivCover.visibility = View.GONE
                tvThumb.visibility = View.VISIBLE
                tvThumb.text = item.stories.firstOrNull()?.text?.ifBlank { item.title } ?: item.title
            }
            cell.setOnClickListener {
                ExperienceProfileHelper.showHighlightStoryViewer(
                    activity = this,
                    firestore = db,
                    initialStories = item.stories,
                    authorProfile = userProfile,
                    currentUid = myUidCached,
                    isFriend = isFriendAccepted
                )
            }
            llOtherHighlightsList.addView(cell)
        }
        startHighlightsAnimation()
    }

    private fun toggleOtherHighlightsExpanded() {
        if (targetHighlightItems.isEmpty()) return
        val density = resources.displayMetrics.density
        val slotHeight = flOtherBottomSwapSlot.height.takeIf { it > 0 }?.toFloat() ?: (74f * density)

        llOtherStatsRow.animate().cancel()
        llOtherHighlightsDrawer.animate().cancel()
        hsvOtherHighlights.translationY = 0f
        hsvOtherHighlights.alpha = 1f

        isHighlightsExpanded = !isHighlightsExpanded
        ivOtherHighlightsArrow.animate()
            .rotation(if (isHighlightsExpanded) 90f else 0f)
            .setDuration(240L)
            .setInterpolator(DecelerateInterpolator())
            .start()
        ivOtherHighlightsArrow.imageTintList = ColorStateList.valueOf(
            if (isHighlightsExpanded) Color.parseColor("#FFB300")
            else ExperienceProfileHelper.resolveAttrColor(this, R.attr.text_primary, Color.WHITE)
        )

        val interp = DecelerateInterpolator()
        if (isHighlightsExpanded) {
            llOtherStatsRow.visibility = View.VISIBLE
            llOtherStatsRow.animate()
                .translationY(slotHeight)
                .alpha(0f)
                .setDuration(260L)
                .setInterpolator(interp)
                .withEndAction {
                    if (isHighlightsExpanded) llOtherStatsRow.visibility = View.GONE
                }
                .start()

            llOtherHighlightsDrawer.visibility = View.VISIBLE
            llOtherHighlightsDrawer.translationY = -slotHeight
            llOtherHighlightsDrawer.alpha = 0f
            llOtherHighlightsDrawer.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(260L)
                .setInterpolator(interp)
                .start()
        } else {
            llOtherHighlightsDrawer.visibility = View.VISIBLE
            llOtherHighlightsDrawer.animate()
                .translationY(-slotHeight)
                .alpha(0f)
                .setDuration(260L)
                .setInterpolator(interp)
                .withEndAction {
                    if (!isHighlightsExpanded) llOtherHighlightsDrawer.visibility = View.GONE
                }
                .start()

            llOtherStatsRow.visibility = View.VISIBLE
            llOtherStatsRow.translationY = slotHeight
            llOtherStatsRow.alpha = 0f
            llOtherStatsRow.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(260L)
                .setInterpolator(interp)
                .start()
        }
    }

    private fun startHighlightsAnimation() {
        if (targetHighlightItems.isEmpty() || isFinishing || isDestroyed) {
            stopHighlightsAnimation()
            return
        }
        if (highlightRingAnimator == null) {
            highlightRingAnimator = ObjectAnimator.ofFloat(ivOtherHighlightsGlowRing, View.ROTATION, 0f, 360f).apply {
                duration = 7000L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
            }
        }
        if (highlightRingAnimator?.isRunning != true) highlightRingAnimator?.start()

        if (highlightStarAnimator == null) {
            highlightStarAnimator = ObjectAnimator.ofPropertyValuesHolder(
                ivOtherHighlightsStar,
                PropertyValuesHolder.ofFloat(View.SCALE_X, 0.90f, 1.12f),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.90f, 1.12f),
                PropertyValuesHolder.ofFloat(View.ALPHA, 0.86f, 1.0f)
            ).apply {
                duration = 1400L
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                interpolator = AccelerateDecelerateInterpolator()
            }
        }
        if (highlightStarAnimator?.isRunning != true) highlightStarAnimator?.start()
    }

    private fun stopHighlightsAnimation() {
        highlightRingAnimator?.cancel()
        highlightRingAnimator = null
        if (::ivOtherHighlightsGlowRing.isInitialized) ivOtherHighlightsGlowRing.rotation = 0f
        highlightStarAnimator?.cancel()
        highlightStarAnimator = null
        if (::ivOtherHighlightsStar.isInitialized) {
            ivOtherHighlightsStar.scaleX = 1f
            ivOtherHighlightsStar.scaleY = 1f
            ivOtherHighlightsStar.alpha = 1f
        }
    }

    private fun openPostPreview(post: ExperienceActivity.ExperiencePost) {
        ExperienceProfileHelper.showPostPreviewDialog(
            activity = this,
            rootToBlur = otherProfileRoot,
            firestore = db,
            initialPost = post,
            currentUid = myUidCached,
            currentUserName = myNameCached,
            cachedAuthorProfile = userProfile
        )
    }

    override fun onResume() {
        super.onResume()
        profileOrbitController?.start()
        startHighlightsAnimation()
    }

    override fun onPause() {
        super.onPause()
        profileOrbitController?.stop()
        stopHighlightsAnimation()
    }

    override fun onDestroy() {
        super.onDestroy()
        profileOrbitController?.stop()
        stopHighlightsAnimation()
        UserUIHelper.removeCategoryPhotoObserver(categoryPhotoObserver)
        friendshipListener?.remove()
        userDocListener?.remove()
        followersListener?.remove()
        followingListener?.remove()
        followRelationListener?.remove()
        targetPostsListener?.remove()
        targetStoriesListener?.remove()
        targetHighlightsListener?.remove()
        firstPostAlertListener?.remove()
        rotatorJob?.cancel()
    }
}
