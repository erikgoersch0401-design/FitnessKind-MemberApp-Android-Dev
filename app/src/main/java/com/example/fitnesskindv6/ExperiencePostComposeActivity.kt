package com.example.fitnesskindv6

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.google.android.material.card.MaterialCardView
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.storage.storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class ExperiencePostComposeActivity : AppCompatActivity() {

    private data class TaggedMember(val uid: String, val displayName: String, val username: String)

    private val firestore = Firebase.firestore
    private val localDb by lazy { AppDatabase.getDatabase(this) }

    private lateinit var mediaUri: Uri
    private var mediaMime: String = "image/jpeg"
    private var mediaKind: String = "image" // "image" | "gif" | "video"
    private var authorUid: String = ""
    private var authorName: String = "Mitglied"
    private var defaultStudio: String = ""

    private var selectedLocation: String = ""
    private val taggedMembers: MutableList<TaggedMember> = mutableListOf()

    private lateinit var ivThumb: ImageView
    private lateinit var tvAiBadge: TextView
    private lateinit var tvMediaKind: TextView
    private lateinit var etCaption: EditText
    private lateinit var tvCaptionCount: TextView
    private lateinit var switchAiGenerated: SwitchCompat
    private lateinit var tvLocation: TextView
    private lateinit var btnClearLocation: ImageButton
    private lateinit var tvTaggedSummary: TextView
    private lateinit var hsvTaggedChips: View
    private lateinit var llTaggedChips: LinearLayout
    private lateinit var switchPoll: SwitchCompat
    private lateinit var llPollBox: View
    private lateinit var etPollQuestion: EditText
    private lateinit var etPollOpt1: EditText
    private lateinit var etPollOpt2: EditText
    private lateinit var etPollOpt3: EditText
    private lateinit var etPollOpt4: EditText
    private lateinit var btnAddPollOption: Button
    private lateinit var btnShare: Button
    private lateinit var pbUploading: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_experience_post_compose)

        val root = findViewById<View>(R.id.rootExpCompose)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        val uriStr = intent.getStringExtra("MEDIA_URI") ?: run { finish(); return }
        mediaUri = Uri.parse(uriStr)
        mediaMime = intent.getStringExtra("MEDIA_MIME").orEmpty().ifBlank { "image/jpeg" }
        mediaKind = intent.getStringExtra("EXPERIENCE_MEDIA_KIND").orEmpty().ifBlank {
            when {
                mediaMime.startsWith("video/") -> "video"
                mediaMime == "image/gif" -> "gif"
                else -> "image"
            }
        }
        authorUid = intent.getStringExtra("AUTHOR_UID").orEmpty()
        authorName = intent.getStringExtra("AUTHOR_NAME").orEmpty().ifBlank { "Mitglied" }
        defaultStudio = intent.getStringExtra("DEFAULT_STUDIO").orEmpty()

        bindViews()
        bindInteractions()
        loadAuthorFallbackIfNeeded()
    }

    private fun bindViews() {
        ivThumb = findViewById(R.id.ivComposeThumb)
        tvAiBadge = findViewById(R.id.tvComposeAiBadge)
        tvMediaKind = findViewById(R.id.tvComposeMediaKind)
        etCaption = findViewById(R.id.etComposeCaption)
        tvCaptionCount = findViewById(R.id.tvComposeCaptionCount)
        switchAiGenerated = findViewById(R.id.switchComposeAiGenerated)
        tvLocation = findViewById(R.id.tvComposeLocation)
        btnClearLocation = findViewById(R.id.btnComposeClearLocation)
        tvTaggedSummary = findViewById(R.id.tvComposeTaggedSummary)
        hsvTaggedChips = findViewById(R.id.hsvComposeTaggedChips)
        llTaggedChips = findViewById(R.id.llComposeTaggedChips)
        switchPoll = findViewById(R.id.switchComposePoll)
        llPollBox = findViewById(R.id.llComposePollBox)
        etPollQuestion = findViewById(R.id.etComposePollQuestion)
        etPollOpt1 = findViewById(R.id.etComposePollOpt1)
        etPollOpt2 = findViewById(R.id.etComposePollOpt2)
        etPollOpt3 = findViewById(R.id.etComposePollOpt3)
        etPollOpt4 = findViewById(R.id.etComposePollOpt4)
        btnAddPollOption = findViewById(R.id.btnComposeAddPollOption)
        btnShare = findViewById(R.id.btnComposeShare)
        pbUploading = findViewById(R.id.pbComposeUploading)

        tvMediaKind.text = when (mediaKind) {
            "video" -> "Video"
            "gif" -> "GIF"
            else -> "Foto"
        }
        Glide.with(this).load(mediaUri).centerCrop().into(ivThumb)
    }

    private fun bindInteractions() {
        findViewById<ImageButton>(R.id.btnComposeBack).setOnClickListener { finish() }

        etCaption.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val len = s?.length ?: 0
                tvCaptionCount.text = "$len / 5000"
                val color = if (len >= 5000) {
                    resolveAttrColor(R.attr.selected_red, Color.parseColor("#CC0000"))
                } else {
                    resolveAttrColor(R.attr.text_secondary, Color.GRAY)
                }
                tvCaptionCount.setTextColor(color)
            }
        })

        switchAiGenerated.setOnCheckedChangeListener { _, checked ->
            tvAiBadge.visibility = if (checked) View.VISIBLE else View.GONE
        }

        findViewById<View>(R.id.llComposeLocationRow).setOnClickListener { openLocationPickerDialog() }
        btnClearLocation.setOnClickListener {
            selectedLocation = ""
            refreshLocationUi()
        }

        findViewById<View>(R.id.llComposeTagUsersRow).setOnClickListener { openUserTagPickerDialog() }

        switchPoll.setOnCheckedChangeListener { _, checked ->
            llPollBox.visibility = if (checked) View.VISIBLE else View.GONE
        }

        btnAddPollOption.setOnClickListener {
            when {
                etPollOpt3.visibility != View.VISIBLE -> etPollOpt3.visibility = View.VISIBLE
                etPollOpt4.visibility != View.VISIBLE -> {
                    etPollOpt4.visibility = View.VISIBLE
                    btnAddPollOption.visibility = View.GONE
                }
            }
        }

        btnShare.setOnClickListener { publishPost() }
    }

    private fun loadAuthorFallbackIfNeeded() {
        if (authorUid.isNotBlank() && authorName != "Mitglied") return
        lifecycleScope.launch {
            val u = withContext(Dispatchers.IO) { localDb.userDao().getCurrentUser() }
            if (u != null) {
                if (authorUid.isBlank()) authorUid = u.uid
                if (authorName == "Mitglied") {
                    authorName = u.view_username.ifBlank { u.save_username.ifBlank { "Mitglied" } }
                }
            }
        }
    }

    private fun refreshLocationUi() {
        if (selectedLocation.isBlank()) {
            tvLocation.text = "Kein Ort ausgewählt (Studio oder freien Ort wählen)"
            tvLocation.setTextColor(resolveAttrColor(R.attr.text_secondary, Color.GRAY))
            btnClearLocation.visibility = View.GONE
        } else {
            tvLocation.text = selectedLocation
            tvLocation.setTextColor(resolveAttrColor(R.attr.text_primary, Color.WHITE))
            btnClearLocation.visibility = View.VISIBLE
        }
    }

    private fun refreshTaggedUsersUi() {
        llTaggedChips.removeAllViews()
        if (taggedMembers.isEmpty()) {
            tvTaggedSummary.text = "Tippen, um Mitglieder hinzuzufügen"
            hsvTaggedChips.visibility = View.GONE
            return
        }
        tvTaggedSummary.text = "${taggedMembers.size} markiert"
        hsvTaggedChips.visibility = View.VISIBLE

        val density = resources.displayMetrics.density
        val surface = resolveAttrColor(R.attr.app_bg, Color.DKGRAY)
        val textCol = resolveAttrColor(R.attr.text_primary, Color.WHITE)
        val strokeCol = resolveAttrColor(R.attr.selected_red, Color.parseColor("#CC0000"))

        for (member in taggedMembers.toList()) {
            val chip = MaterialCardView(this).apply {
                radius = 14f * density
                setCardBackgroundColor(surface)
                strokeColor = strokeCol
                strokeWidth = (1f * density).toInt().coerceAtLeast(1)
                cardElevation = 0f
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (6 * density).toInt() }
            }
            val label = TextView(this).apply {
                val handle = member.username.ifBlank { member.displayName }
                text = "@$handle  ×"
                textSize = 12f
                setTextColor(textCol)
                setPadding((10 * density).toInt(), (5 * density).toInt(), (10 * density).toInt(), (5 * density).toInt())
            }
            chip.addView(label)
            chip.setOnClickListener {
                taggedMembers.removeAll { it.uid == member.uid }
                refreshTaggedUsersUi()
            }
            llTaggedChips.addView(chip)
        }
    }

    private fun openLocationPickerDialog() {
        lifecycleScope.launch {
            val studios = withContext(Dispatchers.IO) {
                try {
                    localDb.studioDao().getAllStudios().map { it.name }.filter { it.isNotBlank() }.distinct()
                } catch (_: Exception) {
                    emptyList()
                }
            }
            val density = resources.displayMetrics.density
            val pad = (18 * density).toInt()
            val wrap = LinearLayout(this@ExperiencePostComposeActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(pad, (10 * density).toInt(), pad, (6 * density).toInt())
            }
            val etCustom = EditText(this@ExperiencePostComposeActivity).apply {
                hint = "Eigenen Ort eingeben (z. B. Köln)"
                setText(selectedLocation.ifBlank { defaultStudio })
            }
            wrap.addView(etCustom)

            if (studios.isNotEmpty()) {
                val tvHint = TextView(this@ExperiencePostComposeActivity).apply {
                    text = "Oder FitnessKind-Studio wählen:"
                    textSize = 12f
                    setPadding(0, (12 * density).toInt(), 0, (6 * density).toInt())
                }
                wrap.addView(tvHint)
                for (studioName in studios) {
                    val btn = Button(this@ExperiencePostComposeActivity, null, android.R.attr.borderlessButtonStyle).apply {
                        text = studioName
                        isAllCaps = false
                        gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
                        setOnClickListener { etCustom.setText(studioName) }
                    }
                    wrap.addView(btn)
                }
            }

            AlertDialog.Builder(this@ExperiencePostComposeActivity, R.style.CustomAlertDialog)
                .setTitle("Ort markieren")
                .setView(wrap)
                .setPositiveButton("Übernehmen") { _, _ ->
                    selectedLocation = etCustom.text.toString().trim()
                    refreshLocationUi()
                }
                .setNegativeButton("Abbrechen", null)
                .show()
        }
    }

    private fun openUserTagPickerDialog() {
        val density = resources.displayMetrics.density
        val pad = (18 * density).toInt()
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (10 * density).toInt(), pad, (6 * density).toInt())
        }
        val etSearch = EditText(this).apply {
            hint = "Mitglied nach Namen suchen..."
        }
        val llResults = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, (8 * density).toInt(), 0, 0)
        }
        val sv = android.widget.ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (260 * density).toInt()
            )
            addView(llResults)
        }
        wrap.addView(etSearch)
        wrap.addView(sv)

        val dialog = AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle("Nutzer markieren")
            .setView(wrap)
            .setPositiveButton("Fertig", null)
            .create()

        var allLoadedUsers: List<TaggedMember> = emptyList()

        fun renderMatches(query: String) {
            llResults.removeAllViews()
            val q = query.trim().lowercase()
            val filtered = allLoadedUsers.filter {
                q.isEmpty() || it.displayName.lowercase().contains(q) || it.username.lowercase().contains(q)
            }.take(25)
            if (filtered.isEmpty()) {
                llResults.addView(TextView(this).apply {
                    text = "Keine passenden Mitglieder gefunden."
                    textSize = 13f
                    setPadding(0, (8 * density).toInt(), 0, (8 * density).toInt())
                })
                return
            }
            for (m in filtered) {
                val already = taggedMembers.any { it.uid == m.uid }
                val row = Button(this, null, android.R.attr.borderlessButtonStyle).apply {
                    val handle = m.username.ifBlank { m.displayName }
                    text = if (already) "✓ ${m.displayName} (@$handle)" else "${m.displayName} (@$handle)"
                    isAllCaps = false
                    gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
                    setOnClickListener {
                        if (taggedMembers.any { it.uid == m.uid }) {
                            taggedMembers.removeAll { it.uid == m.uid }
                        } else {
                            taggedMembers.add(m)
                        }
                        refreshTaggedUsersUi()
                        renderMatches(etSearch.text.toString())
                    }
                }
                llResults.addView(row)
            }
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                renderMatches(s?.toString().orEmpty())
            }
        })

        dialog.show()

        lifecycleScope.launch {
            try {
                val snap = firestore.collection("users").limit(80).get().await()
                allLoadedUsers = snap.documents.mapNotNull { doc ->
                    val uid = doc.getString("uid").orEmpty().ifBlank { doc.id }
                    if (uid.isBlank() || uid == authorUid || uid.startsWith("T-Uid")) return@mapNotNull null
                    if (doc.getBoolean("isServiceAccount") == true) return@mapNotNull null
                    val saveName = doc.getString("save_username").orEmpty().trim()
                    val viewName = doc.getString("view_username").orEmpty().trim().ifBlank { saveName }
                    if (viewName.isBlank()) return@mapNotNull null
                    TaggedMember(uid = uid, displayName = viewName, username = saveName.ifBlank { viewName })
                }.sortedBy { it.displayName.lowercase() }
                if (dialog.isShowing && !isFinishing && !isDestroyed) {
                    renderMatches(etSearch.text.toString())
                }
            } catch (_: Exception) {
                if (dialog.isShowing) {
                    renderMatches(etSearch.text.toString())
                }
            }
        }
    }

    private fun publishPost() {
        if (authorUid.isBlank()) {
            Toast.makeText(this, "Profil wird noch geladen, bitte kurz warten.", Toast.LENGTH_SHORT).show()
            return
        }

        val pollEnabled = switchPoll.isChecked
        val pollQuestion = etPollQuestion.text.toString().trim()
        val pollOptions = if (pollEnabled) {
            listOf(etPollOpt1, etPollOpt2, etPollOpt3, etPollOpt4)
                .map { it.text.toString().trim() }
                .filter { it.isNotEmpty() }
                .distinct()
        } else emptyList()

        if (pollEnabled && (pollQuestion.isBlank() || pollOptions.size < 2)) {
            Toast.makeText(this, "Bitte eine Umfrage-Frage und mindestens 2 Optionen eingeben.", Toast.LENGTH_SHORT).show()
            return
        }

        btnShare.isEnabled = false
        pbUploading.visibility = View.VISIBLE

        val caption = etCaption.text.toString().trim().take(5000)
        val isAiGenerated = switchAiGenerated.isChecked
        val location = selectedLocation.trim()
        val studioName = location.ifBlank { defaultStudio }
        val postType = if (mediaKind == "video") "video_feed" else "moments"

        lifecycleScope.launch {
            try {
                val maxBytes = 49L * 1024L * 1024L
                val sizeBytes = try {
                    contentResolver.openAssetFileDescriptor(mediaUri, "r")?.use { it.length } ?: -1L
                } catch (_: Exception) {
                    -1L
                }
                if (sizeBytes > maxBytes) {
                    throw IllegalStateException("Datei ist größer als 49 MB.")
                }

                val now = System.currentTimeMillis()
                val ext = when {
                    mediaKind == "video" || mediaMime.startsWith("video/") -> "mp4"
                    mediaKind == "gif" || mediaMime == "image/gif" -> "gif"
                    else -> "jpg"
                }
                val contentType = when (ext) {
                    "mp4" -> "video/mp4"
                    "gif" -> "image/gif"
                    else -> "image/jpeg"
                }

                // Bestehend freigegebener 2-Segment-Storage-Pfad (chat_media/{bucket}/{file})
                val storageRef = Firebase.storage.reference
                    .child("chat_media/exp_post_${authorUid}/$now.$ext")
                val metadata = StorageMetadata.Builder().setContentType(contentType).build()
                storageRef.putFile(mediaUri, metadata).await()
                val downloadUrl = storageRef.downloadUrl.await().toString()

                val postData = hashMapOf<String, Any>(
                    "authorUid" to authorUid,
                    "authorName" to authorName,
                    "studioName" to studioName,
                    "location" to location,
                    "type" to postType,
                    "mediaType" to mediaKind,
                    "caption" to caption,
                    "mediaUrls" to listOf(downloadUrl),
                    "isAiGenerated" to isAiGenerated,
                    "pollQuestion" to if (pollEnabled) pollQuestion else "",
                    "pollOptions" to pollOptions,
                    "pollVotes" to emptyMap<String, Int>(),
                    "taggedUids" to taggedMembers.map { it.uid },
                    "taggedUsernames" to taggedMembers.map { it.username.ifBlank { it.displayName } },
                    "timestamp" to now,
                    "likesCount" to 0L,
                    "commentsCount" to 0L,
                    "likedBy" to emptyList<String>()
                )

                val addedRef = firestore.collection("experience_posts").add(postData).await()

                // Glocke für den ersten Beitrag auslösen, falls abonniert
                try {
                    val alertSnap = firestore.collection("experience_post_alerts")
                        .whereEqualTo("targetUid", authorUid)
                        .whereEqualTo("active", true)
                        .get()
                        .await()
                    for (alertDoc in alertSnap.documents) {
                        val subscriberUid = alertDoc.getString("subscriberUid").orEmpty().trim()
                        if (subscriberUid.isBlank()) continue
                        CloudNotificationManager.sendNotificationToUser(
                            targetUidOrUsername = subscriberUid,
                            type = "EXPERIENCE_FIRST_POST",
                            senderName = authorName,
                            extraData = mapOf(
                                "postId" to addedRef.id,
                                "authorUid" to authorUid
                            ),
                            senderUid = authorUid,
                            explicitTitle = "Neuer Beitrag von $authorName",
                            explicitMessage = "$authorName hat den ersten Beitrag in Experience gepostet."
                        )
                        alertDoc.reference.update("active", false)
                    }
                } catch (_: Exception) {
                }

                Toast.makeText(this@ExperiencePostComposeActivity, "Beitrag geteilt!", Toast.LENGTH_SHORT).show()
                setResult(Activity.RESULT_OK, Intent().putExtra("CREATED_POST_ID", addedRef.id))
                finish()
            } catch (e: Exception) {
                btnShare.isEnabled = true
                pbUploading.visibility = View.GONE
                Toast.makeText(
                    this@ExperiencePostComposeActivity,
                    "Teilen fehlgeschlagen: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun resolveAttrColor(attrRes: Int, fallback: Int): Int {
        val tv = TypedValue()
        return if (theme.resolveAttribute(attrRes, tv, true)) tv.data else fallback
    }
}
