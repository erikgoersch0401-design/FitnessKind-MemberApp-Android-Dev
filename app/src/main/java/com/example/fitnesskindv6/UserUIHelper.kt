package com.example.fitnesskindv6

import android.graphics.Color
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isNotEmpty
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.firebase.firestore.firestore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.tasks.await

object UserUIHelper {

    fun applyFitnessKindIdentity(user: User, tvName: TextView, ivVerified: ImageView?, tvLabel: TextView? = null, cgLabels: ChipGroup? = null) {
        val staffLabels = listOf("Trainer", "Studioleitung", "Admin", "Privat", "Probleme/Objekt", "Aussen", "Arbeit", "Walk-In", "Probetraining")
        val hasSpecialLabel = user.userLabel in staffLabels || user.isAdmin
        val isVerified = user.isVerified || hasSpecialLabel
        applyIdentity(user.view_username, isVerified, tvName, ivVerified)
        
        // Multi-Label Support
        if (cgLabels != null) {
            val gson = Gson()
            val statusList: List<String> = try {
                gson.fromJson(user.statusList, object : TypeToken<List<String>>() {}.type) ?: emptyList()
            } catch (e: Exception) { emptyList() }
            
            val rolesList: List<String> = try {
                gson.fromJson(user.rolesList, object : TypeToken<List<String>>() {}.type) ?: emptyList()
            } catch (e: Exception) { emptyList() }
            
            populateLabels(statusList, rolesList, user.gender, cgLabels)
            tvLabel?.visibility = View.GONE
        } else {
            val finalLabel = if (!user.isMember && !user.isGuest && !user.isAdmin) {
                "INTERESSENT"
            } else {
                adjustLabelForGender(user.userLabel, user.gender)
            }
            applyLabel(finalLabel, tvLabel)
        }
    }

    fun applyFitnessKindIdentity(profile: UserProfile, tvName: TextView, ivVerified: ImageView?, tvLabel: TextView? = null, cgLabels: ChipGroup? = null, useUsernameAsPrimary: Boolean = false) {
        val staffLabels = listOf("Trainer", "Studioleitung", "Admin", "Privat", "Probleme/Objekt", "Aussen", "Arbeit", "Walk-In", "Probetraining")
        val hasSpecialLabel = profile.userLabel in staffLabels || profile.statusList.any { it in staffLabels } || profile.isAdmin
        val isVerified = profile.isVerified || hasSpecialLabel
        
        val displayName = if (useUsernameAsPrimary) "@${profile.save_username}" else profile.view_username
        applyIdentity(displayName, isVerified, tvName, ivVerified)
        
        if (cgLabels != null) {
            populateLabels(profile.statusList, profile.rolesList, profile.gender, cgLabels)
            tvLabel?.visibility = View.GONE
        } else {
            val finalLabel = if (!profile.isMember && !profile.isGuest && !profile.isAdmin) {
                "INTERESSENT"
            } else {
                adjustLabelForGender(profile.userLabel, profile.gender)
            }
            applyLabel(finalLabel, tvLabel)
        }
    }

    fun populateLabels(statusList: List<String>, rolesList: List<String>, gender: String, chipGroup: ChipGroup) {
        chipGroup.removeAllViews()
        val context = chipGroup.context
        
        // Combine and unique labels, filtering out "Mitglied" if others are present
        val allLabels = (statusList + rolesList).filter { it.isNotEmpty() && it != "Keines" && it != "Mitglied" }
        
        allLabels.forEach { label ->
            val chip = Chip(context)
            chip.text = adjustLabelForGender(label, gender)
            chip.isCheckable = false
            chip.isClickable = false
            chip.chipMinHeight = 24f * context.resources.displayMetrics.density
            chip.setChipIconVisible(false)
            chip.setCloseIconVisible(false)
            chip.textSize = 12f
            
            // Style
            if (label in listOf("Trainer", "Studioleitung", "Admin")) {
                chip.setChipBackgroundColorResource(android.R.color.holo_red_dark)
                chip.setTextColor(Color.WHITE)
            } else {
                chip.setChipBackgroundColorResource(android.R.color.darker_gray)
                chip.setTextColor(Color.WHITE)
            }
            
            chipGroup.addView(chip)
        }
        
        chipGroup.visibility = if (chipGroup.isNotEmpty()) View.VISIBLE else View.GONE
    }

    private fun adjustLabelForGender(label: String, gender: String): String {
        return when (gender) {
            "weiblich" -> when (label) {
                "Athlet" -> "Athletin"
                "Sponsor" -> "Sponsorin"
                "Influencer" -> "Influencerin"
                "Trainer" -> "Trainerin"
                else -> label
            }
            "divers" -> when (label) {
                "Athlet" -> "Athlet*in"
                "Sponsor" -> "Sponsor*in"
                "Influencer" -> "Influencer*in"
                "Trainer" -> "Trainer*in"
                else -> label
            }
            else -> label
        }
    }

    private fun applyLabel(label: String, tvLabel: TextView?) {
        if (tvLabel != null) {
            val displayLabel = if (label == "Verifiziert" || label == "Blauer Haken") "" else label
            
            if (displayLabel.isNotEmpty() && displayLabel != "Keines") {
                tvLabel.text = displayLabel
                tvLabel.visibility = View.VISIBLE
                tvLabel.setBackgroundResource(R.drawable.bg_user_label)
                tvLabel.setTextColor(Color.WHITE)
            } else {
                tvLabel.visibility = View.GONE
            }
        }
    }

    private fun applyIdentity(displayName: String, isVerified: Boolean, tvName: TextView, ivVerified: ImageView?) {
        tvName.text = displayName
        
        if (displayName == "Konto gelöscht") {
            tvName.setTextColor(Color.GRAY)
            ivVerified?.visibility = View.GONE
            return
        }

        if (isVerified) {
            tvName.setTextColor(Color.parseColor("#FFD700")) // Gold color for admin/verified
            ivVerified?.visibility = View.VISIBLE
            ivVerified?.setImageResource(R.drawable.ic_verified) 
            ivVerified?.setColorFilter(null) // Ensure original vector colors are used
        } else {
            tvName.setTextColor(Color.WHITE)
            ivVerified?.visibility = View.GONE
        }
    }

    fun applyIdentityPublic(displayName: String, isVerified: Boolean, tvName: TextView, ivVerified: ImageView?) {
        applyIdentity(displayName, isVerified, tvName, ivVerified)
    }

    /**
     * Zentralisierte Logik für den Freundschaftsstatus-Button.
     * Setzt Icon, Farbe und Interaktionsstatus basierend auf:
     * - none: Keine Anfrage (Aktion: Senden)
     * - pending/incoming: Anfrage offen (Aktion: Warten/Annehmen im Profil)
     * - accepted/added: Befreundet
     */
    fun applyFriendshipStatus(status: String, btnAction: ImageButton) {
        val color = when (status) {
            "accepted", "added" -> Color.parseColor("#4CAF50") // Grün
            "pending", "incoming" -> Color.parseColor("#FFC107") // Gelb/Amber
            "none" -> Color.WHITE
            else -> Color.WHITE
        }
        btnAction.setColorFilter(color)

        when (status) {
            "none" -> {
                btnAction.setImageResource(R.drawable.ic_add_friend)
                btnAction.isEnabled = true
                btnAction.alpha = 1.0f
            }
            "accepted", "added" -> {
                btnAction.setImageResource(R.drawable.ic_friend_added)
                btnAction.isEnabled = false
                btnAction.alpha = 1.0f
            }
            "pending", "incoming" -> {
                btnAction.setImageResource(R.drawable.ic_friend_pending)
                btnAction.isEnabled = status == "incoming" 
                btnAction.alpha = 1.0f
            }
            else -> {
                btnAction.setImageResource(R.drawable.ic_add_friend)
                btnAction.isEnabled = true
                btnAction.alpha = 1.0f
            }
        }
    }

    // --- ZENTRALE KATEGORIE-FOTOS & GLIDE-CACHE-VERSIONIERUNG ---

    private val CATEGORY_LABELS = mapOf(
        "kundenservice" to "Kundenservice",
        "trainer" to "Trainer",
        "studioleitung" to "Studioleitung",
        "redakteur" to "Redakteur / Marketing",
        "empfang" to "Empfang & Service",
        "service" to "Service",
        "admin" to "Admin"
    )

    private val CATEGORY_KEYS = listOf(
        "kundenservice",
        "trainer",
        "studioleitung",
        "redakteur",
        "empfang",
        "service"
    )

    data class CategoryPhotoInfo(
        val url: String = "",
        val updatedAt: Long = 0L
    )

    private val categoryPhotoMap = java.util.concurrent.ConcurrentHashMap<String, CategoryPhotoInfo>()
    private val categoryListeners = mutableListOf<com.google.firebase.firestore.ListenerRegistration>()
    private val categoryObservers = java.util.concurrent.CopyOnWriteArraySet<() -> Unit>()
    @Volatile
    private var categorySyncStarted = false

    fun ensureCategoryPhotoSync() {
        if (categorySyncStarted) return
        synchronized(this) {
            if (categorySyncStarted) return
            categorySyncStarted = true
            try {
                val db = com.google.firebase.Firebase.firestore
                for (catKey in CATEGORY_KEYS) {
                    val reg = db.collection("users").document(catKey)
                        .addSnapshotListener { doc, err ->
                            if (err != null || doc == null || !doc.exists()) return@addSnapshotListener
                            val url = doc.getString("profilePicUrl")?.trim().orEmpty()
                            val ts = doc.getLong("photoUpdatedAt")
                                ?: doc.getLong("updatedAt")
                                ?: 0L
                            val prev = categoryPhotoMap[catKey]
                            val next = CategoryPhotoInfo(url, ts)
                            if (prev != next) {
                                categoryPhotoMap[catKey] = next
                                val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
                                mainHandler.post {
                                    categoryObservers.forEach { observer ->
                                        try { observer() } catch (_: Exception) {}
                                    }
                                }
                            }
                        }
                    categoryListeners.add(reg)
                }
            } catch (_: Exception) {
                categorySyncStarted = false
            }
        }
    }

    fun addCategoryPhotoObserver(observer: () -> Unit) {
        ensureCategoryPhotoSync()
        categoryObservers.add(observer)
    }

    fun removeCategoryPhotoObserver(observer: () -> Unit) {
        categoryObservers.remove(observer)
    }

    private fun normalizeCategoryKey(raw: String): String? {
        val clean = raw.trim().lowercase(java.util.Locale.ROOT)
        return when {
            clean == "kundenservice" -> "kundenservice"
            clean == "trainer" || clean == "trainerin" || clean == "trainer*in" -> "trainer"
            clean == "studioleitung" -> "studioleitung"
            clean == "redakteur" || clean.contains("redakteur") || clean.contains("marketing") -> "redakteur"
            clean == "empfang" || clean.contains("empfang") -> "empfang"
            clean == "service" -> "service"
            else -> null
        }
    }

    private fun isValidPhotoUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val trimmed = url.trim()
        return trimmed != "default" && trimmed != "default_group"
    }

    private fun isStaffOrServiceProfile(profile: UserProfile): Boolean {
        val uidLower = profile.uid.trim().lowercase(java.util.Locale.ROOT)
        val saveLower = profile.save_username.trim().lowercase(java.util.Locale.ROOT)
        return profile.isServiceAccount ||
            uidLower in CATEGORY_KEYS ||
            saveLower in CATEGORY_KEYS ||
            profile.uid.startsWith("WT-", ignoreCase = true) ||
            profile.categories.isNotEmpty()
    }

    /**
     * Ermittelt die wirksame Profilbild-URL inkl. Cache-Version (photoUpdatedAt).
     * WICHTIG: Normale Community-Nutzer behalten IMMER ihr eigenes Community-Foto.
     * Kategorie-Fotos greifen nur fuer zentrale Kategorie-/Service-Profile sowie interne Mitarbeiter.
     */
    fun resolveProfilePhoto(profile: UserProfile?): Pair<String, Long> {
        if (profile == null) return "" to 0L
        ensureCategoryPhotoSync()

        val ownUrl = profile.profilePicUrl.trim()
        val ownHasPhoto = isValidPhotoUrl(ownUrl)
        val ownVersion = if (profile.photoUpdatedAt > 0L) profile.photoUpdatedAt else profile.updatedAt

        // Normale Community-Nutzer: Community-Foto niemals ersetzen oder verwerfen!
        if (!isStaffOrServiceProfile(profile)) {
            return if (ownHasPhoto) ownUrl to ownVersion else "" to 0L
        }

        // Fuer zentrale Kategorie-Profile & interne Mitarbeiter: Kategorie-Foto aufloesen (letzte Aenderung gewinnt)
        val candidateKeys = linkedSetOf<String>()
        normalizeCategoryKey(profile.uid)?.let { candidateKeys.add(it) }
        normalizeCategoryKey(profile.save_username)?.let { candidateKeys.add(it) }
        profile.categories.forEach { normalizeCategoryKey(it)?.let { k -> candidateKeys.add(k) } }
        normalizeCategoryKey(profile.userLabel)?.let { candidateKeys.add(it) }
        profile.statusList.forEach { normalizeCategoryKey(it)?.let { k -> candidateKeys.add(k) } }
        profile.rolesList.forEach { normalizeCategoryKey(it)?.let { k -> candidateKeys.add(k) } }

        var bestUrl = if (ownHasPhoto) ownUrl else ""
        var bestTs = if (ownHasPhoto) ownVersion else -1L

        for (key in candidateKeys) {
            val info = categoryPhotoMap[key] ?: continue
            if (!isValidPhotoUrl(info.url)) continue
            if (bestUrl.isEmpty() || info.updatedAt > bestTs) {
                bestUrl = info.url
                bestTs = info.updatedAt
            }
        }

        return bestUrl to bestTs.coerceAtLeast(0L)
    }

    fun loadProfileAvatar(
        imageView: ImageView,
        profile: UserProfile?,
        defaultPaddingDp: Int = 8
    ) {
        val (url, version) = resolveProfilePhoto(profile)
        loadProfileAvatarUrl(imageView, url, version, defaultPaddingDp)
    }

    fun loadProfileAvatarUrl(
        imageView: ImageView,
        url: String?,
        photoVersion: Long = 0L,
        defaultPaddingDp: Int = 8
    ) {
        val context = imageView.context ?: return
        if (context is android.app.Activity && (context.isDestroyed || context.isFinishing)) return

        if (!isValidPhotoUrl(url)) {
            try {
                com.bumptech.glide.Glide.with(context).clear(imageView)
            } catch (_: Exception) {}
            imageView.setImageResource(R.drawable.ic_person)
            imageView.imageTintList = android.content.res.ColorStateList.valueOf(
                ThemeHelper.getColorFromAttr(context, R.attr.text_secondary)
            )
            imageView.colorFilter = null
            val padding = (defaultPaddingDp * imageView.resources.displayMetrics.density).toInt()
            imageView.setPadding(padding, padding, padding, padding)
            return
        }

        val cleanUrl = url!!.trim()
        imageView.imageTintList = null
        imageView.colorFilter = null
        imageView.setPadding(0, 0, 0, 0)

        val request = com.bumptech.glide.Glide.with(context)
            .load(cleanUrl)
            .placeholder(R.drawable.ic_person)
            .error(R.drawable.ic_person)
            .circleCrop()

        if (photoVersion > 0L) {
            request.signature(com.bumptech.glide.signature.ObjectKey("${cleanUrl}_$photoVersion"))
        }
        request.into(imageView)
    }

    fun parseUserProfileDoc(doc: com.google.firebase.firestore.DocumentSnapshot): UserProfile? {
        if (!doc.exists()) return null
        val raw = doc.toObject(UserProfile::class.java) ?: return null
        val docId = doc.id
        val catLabel = CATEGORY_LABELS[docId.lowercase(java.util.Locale.ROOT)]
        return raw.copy(
            uid = raw.uid.ifBlank { docId },
            save_username = raw.save_username.ifBlank { if (catLabel != null) docId else "" },
            view_username = raw.view_username.ifBlank { catLabel ?: raw.profileName.ifBlank { raw.save_username } },
            profileName = raw.profileName.ifBlank { catLabel ?: raw.view_username },
            isServiceAccount = raw.isServiceAccount || catLabel != null
        )
    }

    /**
     * Laedt Nutzerprofile sicher ueber Dokument-ID (FieldPath.documentId) mit Fallback auf Feld 'uid'.
     * Dadurch werden auch zentrale Kategorie-Profile (kundenservice, trainer, studioleitung,
     * redakteur, empfang, service) immer gefunden, selbst wenn ein Dokument nur ueber die ID angelegt wurde.
     */
    suspend fun fetchUsersByUids(
        db: com.google.firebase.firestore.FirebaseFirestore,
        uids: List<String>
    ): Map<String, UserProfile> {
        ensureCategoryPhotoSync()
        val distinct = uids.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val result = mutableMapOf<String, UserProfile>()
        if (distinct.isEmpty()) return result

        for (chunk in distinct.chunked(10)) {
            try {
                val snapById = db.collection("users")
                    .whereIn(com.google.firebase.firestore.FieldPath.documentId(), chunk)
                    .get()
                    .await()
                for (doc in snapById.documents) {
                    val p = parseUserProfileDoc(doc)
                    if (p != null && p.uid.isNotEmpty()) {
                        result[doc.id] = p
                        result[p.uid] = p
                    }
                }
            } catch (_: Exception) {}

            val missing = chunk.filter { !result.containsKey(it) }
            if (missing.isNotEmpty()) {
                try {
                    val snapByUid = db.collection("users")
                        .whereIn("uid", missing)
                        .get()
                        .await()
                    for (doc in snapByUid.documents) {
                        val p = parseUserProfileDoc(doc)
                        if (p != null && p.uid.isNotEmpty()) {
                            result[p.uid] = p
                        }
                    }
                } catch (_: Exception) {}
            }
        }
        return result
    }
}
