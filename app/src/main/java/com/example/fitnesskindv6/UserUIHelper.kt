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
    private val categoryUsersPhotoMap = java.util.concurrent.ConcurrentHashMap<String, CategoryPhotoInfo>()
    private val categoryStaffPhotoMap = java.util.concurrent.ConcurrentHashMap<String, CategoryPhotoInfo>()
    private val categoryListeners = mutableListOf<com.google.firebase.firestore.ListenerRegistration>()
    private val categoryObservers = java.util.concurrent.CopyOnWriteArraySet<() -> Unit>()
    @Volatile
    private var categorySyncStarted = false

    private fun readTimestampFlex(doc: com.google.firebase.firestore.DocumentSnapshot, field: String): Long {
        val raw = try { doc.get(field) } catch (_: Exception) { null } ?: return 0L
        return when (raw) {
            is Number -> raw.toLong()
            is com.google.firebase.Timestamp -> raw.toDate().time
            is String -> raw.trim().toLongOrNull() ?: raw.trim().toDoubleOrNull()?.toLong() ?: 0L
            else -> 0L
        }
    }

    private fun readStringListFlex(doc: com.google.firebase.firestore.DocumentSnapshot, field: String): List<String> {
        val raw = try { doc.get(field) } catch (_: Exception) { null } ?: return emptyList()
        return when (raw) {
            is List<*> -> raw.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
            is String -> raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            else -> emptyList()
        }
    }

    private fun notifyCategoryObservers() {
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        mainHandler.post {
            categoryObservers.forEach { observer ->
                try { observer() } catch (_: Exception) {}
            }
        }
    }

    private fun recomputeCategoryPhoto(catKey: String): Boolean {
        val fromUsers = categoryUsersPhotoMap[catKey]
        val fromStaff = categoryStaffPhotoMap[catKey]
        val usersValid = fromUsers != null && isValidPhotoUrl(fromUsers.url)
        val staffValid = fromStaff != null && isValidPhotoUrl(fromStaff.url)

        val chosen = when {
            usersValid && staffValid -> {
                if (fromStaff!!.updatedAt > fromUsers!!.updatedAt) fromStaff else fromUsers
            }
            usersValid -> fromUsers!!
            staffValid -> fromStaff!!
            else -> CategoryPhotoInfo("", 0L)
        }
        val prev = categoryPhotoMap[catKey]
        if (prev != chosen) {
            categoryPhotoMap[catKey] = chosen
            return true
        }
        return false
    }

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
                            if (err != null) return@addSnapshotListener
                            val url = if (doc != null && doc.exists()) doc.getString("profilePicUrl")?.trim().orEmpty() else ""
                            val ts = if (doc != null && doc.exists()) {
                                val pTs = readTimestampFlex(doc, "photoUpdatedAt")
                                if (pTs > 0L) pTs else readTimestampFlex(doc, "updatedAt")
                            } else 0L
                            categoryUsersPhotoMap[catKey] = CategoryPhotoInfo(url, ts)
                            if (recomputeCategoryPhoto(catKey)) {
                                notifyCategoryObservers()
                            }
                        }
                    categoryListeners.add(reg)
                }

                // Fallback & Live-Sync aus webtool_admins: Falls ein Mitarbeiter-Foto im WebTool
                // hochgeladen wurde (z.B. bevor users/{kategorie} synchronisiert war), wird es
                // sofort fuer die jeweilige Kategorie sichtbar (letzte Aenderung gewinnt).
                val staffReg = db.collection("webtool_admins")
                    .addSnapshotListener { snap, err ->
                        if (err != null || snap == null) return@addSnapshotListener
                        val bestByCat = mutableMapOf<String, CategoryPhotoInfo>()
                        for (doc in snap.documents) {
                            val url = doc.getString("profilePicUrl")?.trim().orEmpty()
                            if (!isValidPhotoUrl(url)) continue
                            val pTs = readTimestampFlex(doc, "photoUpdatedAt")
                            val ts = if (pTs > 0L) pTs else readTimestampFlex(doc, "updatedAt")
                            val cats = linkedSetOf<String>()
                            readStringListFlex(doc, "categories").forEach { rawCat ->
                                normalizeCategoryKey(rawCat)?.let { cats.add(it) }
                            }
                            if (cats.isEmpty()) {
                                doc.getString("staffTitle")?.let { title ->
                                    normalizeCategoryKey(title)?.let { cats.add(it) }
                                }
                            }
                            for (catKey in cats) {
                                val prev = bestByCat[catKey]
                                if (prev == null || ts >= prev.updatedAt) {
                                    bestByCat[catKey] = CategoryPhotoInfo(url, ts)
                                }
                            }
                        }
                        var changed = false
                        for (catKey in CATEGORY_KEYS) {
                            val next = bestByCat[catKey] ?: CategoryPhotoInfo("", 0L)
                            categoryStaffPhotoMap[catKey] = next
                            if (recomputeCategoryPhoto(catKey)) {
                                changed = true
                            }
                        }
                        if (changed) {
                            notifyCategoryObservers()
                        }
                    }
                categoryListeners.add(staffReg)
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
            clean == "kundenservice" || clean.contains("kundenservice") -> "kundenservice"
            clean == "trainer" || clean == "trainerin" || clean == "trainer*in" || clean.contains("trainer") -> "trainer"
            clean == "studioleitung" || clean.contains("studioleitung") -> "studioleitung"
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

        // Normale Community-Nutzer: Wenn aktives Cloud-BitMe gesetzt ist, dieses in einheitlicher Groesse laden;
        // normales Community-Foto bleibt daneben unveraendert erhalten und greift sofort nach BitMe-Loeschung!
        if (!isStaffOrServiceProfile(profile)) {
            val bitMeUrl = profile.bitMeImageUrl.trim()
            if (profile.useBitMeAvatar && isValidPhotoUrl(bitMeUrl)) {
                return bitMeUrl to (if (profile.bitMeUpdatedAt > 0L) profile.bitMeUpdatedAt else ownVersion)
            }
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

        val baseRequest = com.bumptech.glide.Glide.with(context)
            .load(cleanUrl)
            .placeholder(R.drawable.ic_person)
            .error(R.drawable.ic_person)
            .circleCrop()

        val finalRequest = if (photoVersion > 0L) {
            baseRequest.signature(com.bumptech.glide.signature.ObjectKey("${cleanUrl}_$photoVersion"))
        } else {
            baseRequest
        }
        finalRequest.into(imageView)
    }

    fun parseUserProfileDoc(doc: com.google.firebase.firestore.DocumentSnapshot): UserProfile? {
        if (!doc.exists()) return null
        val docId = doc.id
        val catLabel = CATEGORY_LABELS[docId.lowercase(java.util.Locale.ROOT)]
        val raw = try {
            doc.toObject(UserProfile::class.java)
        } catch (_: Exception) {
            UserProfile(
                uid = doc.getString("uid")?.trim().orEmpty().ifBlank { docId },
                save_username = doc.getString("save_username")?.trim().orEmpty(),
                view_username = doc.getString("view_username")?.trim().orEmpty(),
                profileName = doc.getString("profileName")?.trim().orEmpty(),
                profilePicUrl = doc.getString("profilePicUrl")?.trim().orEmpty().ifBlank { "default" },
                photoUpdatedAt = readTimestampFlex(doc, "photoUpdatedAt"),
                updatedAt = readTimestampFlex(doc, "updatedAt"),
                isServiceAccount = (doc.getBoolean("isServiceAccount") == true) || catLabel != null,
                categories = readStringListFlex(doc, "categories"),
                bio = doc.getString("bio").orEmpty(),
                instagram = doc.getString("instagram").orEmpty(),
                tiktok = doc.getString("tiktok").orEmpty(),
                xPlatform = doc.getString("xPlatform").orEmpty(),
                studios = readStringListFlex(doc, "studios"),
                favoriteStudio = doc.getString("favoriteStudio").orEmpty(),
                isVerified = doc.getBoolean("isVerified") == true,
                userLabel = doc.getString("userLabel").orEmpty(),
                statusList = readStringListFlex(doc, "statusList"),
                rolesList = readStringListFlex(doc, "rolesList"),
                createdAt = readTimestampFlex(doc, "createdAt").takeIf { it > 0L } ?: System.currentTimeMillis()
            )
        } ?: return null

        val pTs = readTimestampFlex(doc, "photoUpdatedAt")
        val uTs = readTimestampFlex(doc, "updatedAt")
        val serviceFlag = raw.isServiceAccount || (doc.getBoolean("isServiceAccount") == true) || catLabel != null
        val parsedCats = if (raw.categories.isNotEmpty()) raw.categories else readStringListFlex(doc, "categories")

        return raw.copy(
            uid = raw.uid.ifBlank { docId },
            save_username = raw.save_username.ifBlank { if (catLabel != null) docId else "" },
            view_username = raw.view_username.ifBlank { catLabel ?: raw.profileName.ifBlank { raw.save_username } },
            profileName = raw.profileName.ifBlank { catLabel ?: raw.view_username },
            photoUpdatedAt = if (raw.photoUpdatedAt > 0L) raw.photoUpdatedAt else pTs,
            updatedAt = if (raw.updatedAt > 0L) raw.updatedAt else uTs,
            isServiceAccount = serviceFlag,
            categories = parsedCats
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
            // 1. Primär aus PII-freien public_profiles laden (erlaubt für alle angemeldeten Mitglieder)
            try {
                val snapPublic = db.collection("public_profiles")
                    .whereIn(com.google.firebase.firestore.FieldPath.documentId(), chunk)
                    .get()
                    .await()
                for (doc in snapPublic.documents) {
                    val p = parseUserProfileDoc(doc)
                    if (p != null && p.uid.isNotEmpty()) {
                        result[doc.id] = p
                        result[p.uid] = p
                    }
                }
            } catch (_: Exception) {}

            val stillMissingAfterPublic = chunk.filter { !result.containsKey(it) }
            if (stillMissingAfterPublic.isNotEmpty()) {
                try {
                    val snapById = db.collection("users")
                        .whereIn(com.google.firebase.firestore.FieldPath.documentId(), stillMissingAfterPublic)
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
            }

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

    fun isLatinNameChar(ch: Char): Boolean {
        if (!ch.isLetter()) return false
        val code = ch.code
        return (code in 0x0041..0x005A) ||
            (code in 0x0061..0x007A) ||
            (code in 0x00C0..0x00D6) ||
            (code in 0x00D8..0x00F6) ||
            (code in 0x00F8..0x024F) ||
            (code in 0x1E00..0x1EFF)
    }

    fun isLatinNameOnly(value: String): Boolean {
        val trimmed = value.trim()
        return trimmed.isNotEmpty() && trimmed.all { isLatinNameChar(it) }
    }

    fun latinNameInputFilter(): android.text.InputFilter = android.text.InputFilter { source, _, _, _, _, _ ->
        source.filter { isLatinNameChar(it) }
    }
}
