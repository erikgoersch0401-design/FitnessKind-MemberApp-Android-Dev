package com.example.fitnesskindv6

import android.graphics.Color
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isNotEmpty
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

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
}
