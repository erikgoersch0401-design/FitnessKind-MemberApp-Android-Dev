package com.example.fitnesskindv6

import android.app.Activity
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.card.MaterialCardView
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Gemeinsame Hilfsfunktionen für das Experience-Profil-Layout in „Mein Bereich“ und OtherUserProfileActivity.
 */
object ExperienceProfileHelper {

    data class ExplicitHighlightDoc(
        val id: String = "",
        val title: String = "",
        val coverUrl: String = "",
        val storyIds: List<String> = emptyList(),
        val timestamp: Long = 0L
    )

    data class HighlightItem(
        val id: String,
        val title: String,
        val coverUrl: String,
        val stories: List<ExperienceActivity.ExperienceStory>,
        val timestamp: Long
    )

    fun openProfile(
        context: Context,
        uid: String,
        displayName: String,
        cachedProfile: UserProfile?
    ) {
        val cleanUid = uid.trim()
        if (cleanUid.isBlank()) return
        val intent = Intent(context, OtherUserProfileActivity::class.java).apply {
            if (cachedProfile != null) {
                putExtra("user_profile", cachedProfile)
            }
            putExtra("target_uid", cleanUid)
            putExtra("target_name", displayName.ifBlank { "Mitglied" })
            cachedProfile?.save_username?.takeIf { it.isNotBlank() }?.let {
                putExtra("target_username", it)
            }
        }
        context.startActivity(intent)
    }

    fun formatShortDate(timestamp: Long): String =
        if (timestamp > 0L) {
            SimpleDateFormat("dd.MM.yyyy", Locale.GERMAN).format(Date(timestamp))
        } else {
            "Datum"
        }

    fun resolveAttrColor(context: Context, attrRes: Int, fallback: Int): Int {
        val tv = TypedValue()
        return if (context.theme.resolveAttribute(attrRes, tv, true)) tv.data else fallback
    }

    fun parseStory(doc: DocumentSnapshot): ExperienceActivity.ExperienceStory {
        val ts = (doc.get("timestamp") as? Number)?.toLong() ?: 0L
        val exp = (doc.get("expiresAt") as? Number)?.toLong() ?: 0L
        val mediaUrl = doc.getString("mediaUrl").orEmpty().trim()
        return ExperienceActivity.ExperienceStory(
            id = doc.id,
            authorUid = doc.getString("authorUid").orEmpty().trim(),
            authorName = doc.getString("authorName")?.ifBlank { "Mitglied" } ?: "Mitglied",
            authorPicUrl = doc.getString("authorPicUrl").orEmpty().trim(),
            studioName = doc.getString("studioName").orEmpty().trim(),
            text = doc.getString("text").orEmpty().trim(),
            mediaUrl = mediaUrl,
            mediaType = doc.getString("mediaType")?.trim().orEmpty()
                .ifBlank { if (mediaUrl.isBlank()) "text" else "image" },
            timestamp = ts,
            expiresAt = exp,
            viewedBy = (doc.get("viewedBy") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
        )
    }

    fun parsePost(doc: DocumentSnapshot): ExperienceActivity.ExperiencePost {
        val rawUrls = (doc.get("mediaUrls") as? List<*>)
            ?.mapNotNull { it?.toString()?.takeIf { s -> s.isNotBlank() } }
            ?: emptyList()
        val rawLiked = (doc.get("likedBy") as? List<*>)
            ?.mapNotNull { it?.toString() }
            ?: emptyList()
        val rawType = doc.getString("type")?.ifBlank { "feed" } ?: "feed"
        val firstUrl = rawUrls.firstOrNull().orEmpty()
        val explicitMediaType = doc.getString("mediaType").orEmpty().trim().lowercase(Locale.ROOT)
        val resolvedMediaType = if (explicitMediaType.isNotBlank()) {
            explicitMediaType
        } else {
            when {
                rawType == "video_feed" || rawType == "clips" ||
                    firstUrl.contains(".mp4", ignoreCase = true) ||
                    firstUrl.contains(".mov", ignoreCase = true) ||
                    firstUrl.contains(".webm", ignoreCase = true) -> "video"
                firstUrl.contains(".gif", ignoreCase = true) -> "gif"
                else -> "image"
            }
        }
        val rawPollOptions = (doc.get("pollOptions") as? List<*>)
            ?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }
            ?: emptyList()
        val rawPollVotes = (doc.get("pollVotes") as? Map<*, *>)
            ?.entries
            ?.mapNotNull { (k, v) ->
                val uid = k?.toString()?.takeIf { it.isNotBlank() }
                val idx = (v as? Number)?.toInt()
                if (uid != null && idx != null) uid to idx else null
            }
            ?.toMap()
            ?: emptyMap()
        val rawTaggedUids = (doc.get("taggedUids") as? List<*>)
            ?.mapNotNull { it?.toString()?.takeIf { s -> s.isNotBlank() } }
            ?: emptyList()
        val rawTaggedNames = (doc.get("taggedUsernames") as? List<*>)
            ?.mapNotNull { it?.toString()?.takeIf { s -> s.isNotBlank() } }
            ?: emptyList()
        return ExperienceActivity.ExperiencePost(
            id = doc.id,
            authorUid = doc.getString("authorUid").orEmpty(),
            authorName = doc.getString("authorName")?.ifBlank { "Mitglied" } ?: "Mitglied",
            studioName = doc.getString("studioName").orEmpty(),
            location = doc.getString("location").orEmpty().trim(),
            type = rawType,
            mediaType = resolvedMediaType,
            caption = doc.getString("caption").orEmpty(),
            mediaUrls = rawUrls,
            isAiGenerated = doc.getBoolean("isAiGenerated") == true,
            pollQuestion = doc.getString("pollQuestion").orEmpty().trim(),
            pollOptions = rawPollOptions,
            pollVotes = rawPollVotes,
            taggedUids = rawTaggedUids,
            taggedUsernames = rawTaggedNames,
            timestamp = (doc.get("timestamp") as? Number)?.toLong() ?: 0L,
            likesCount = (doc.get("likesCount") as? Number)?.toLong() ?: rawLiked.size.toLong(),
            likedBy = rawLiked
        )
    }

    fun buildHighlightItems(
        archivedStories: List<ExperienceActivity.ExperienceStory>,
        explicitDocs: List<ExplicitHighlightDoc>
    ): List<HighlightItem> {
        val storyById = archivedStories.associateBy { it.id }
        val consumedIds = mutableSetOf<String>()
        val items = mutableListOf<HighlightItem>()

        for (hl in explicitDocs) {
            val resolved = hl.storyIds.mapNotNull { storyById[it] }.sortedBy { it.timestamp }
            if (resolved.isEmpty()) continue
            resolved.forEach { consumedIds.add(it.id) }
            val cover = hl.coverUrl.ifBlank {
                resolved.firstOrNull { it.mediaUrl.isNotBlank() }?.mediaUrl.orEmpty()
            }
            val ts = hl.timestamp.takeIf { it > 0L } ?: (resolved.maxOfOrNull { it.timestamp } ?: 0L)
            items.add(
                HighlightItem(
                    id = "hl_${hl.id}",
                    title = hl.title.ifBlank { "Highlight" },
                    coverUrl = cover,
                    stories = resolved,
                    timestamp = ts
                )
            )
        }

        val remainingStories = archivedStories.filter { it.id !in consumedIds }
        val dateFmt = SimpleDateFormat("dd.MM.", Locale.GERMAN)
        for (st in remainingStories) {
            val label = when {
                st.timestamp > 0L -> dateFmt.format(Date(st.timestamp))
                st.studioName.isNotBlank() -> st.studioName
                else -> "Archiv"
            }
            items.add(
                HighlightItem(
                    id = "st_${st.id}",
                    title = label,
                    coverUrl = st.mediaUrl,
                    stories = listOf(st),
                    timestamp = st.timestamp
                )
            )
        }

        return items.sortedByDescending { it.timestamp }
    }

    /**
     * Wiederverwendbares 3-spaltiges 1×2-Hochformat-Raster für „Mein Bereich“ und OtherUserProfileActivity.
     */
    class ExperienceProfileGridAdapter(
        private val onPostClick: (ExperienceActivity.ExperiencePost) -> Unit,
        private val onPostLongPress: (ExperienceActivity.ExperiencePost) -> Unit
    ) : RecyclerView.Adapter<ExperienceProfileGridAdapter.VH>() {

        private var items: List<ExperienceActivity.ExperiencePost> = emptyList()

        fun submitPosts(list: List<ExperienceActivity.ExperiencePost>) {
            items = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_experience_my_grid_tile, parent, false)
            val density = parent.resources.displayMetrics.density
            val availWidth = (parent.width - parent.paddingLeft - parent.paddingRight)
                .takeIf { it > 0 } ?: parent.resources.displayMetrics.widthPixels
            val colWidth = (availWidth / 3).coerceAtLeast((90 * density).toInt())
            val card = view.findViewById<MaterialCardView>(R.id.cardMyGridTile)
            card.layoutParams = card.layoutParams.apply {
                height = colWidth * 2
            }
            return VH(view)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            holder.bind(items[position], onPostClick, onPostLongPress)
        }

        class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val card: MaterialCardView = itemView.findViewById(R.id.cardMyGridTile)
            private val ivMedia: ImageView = itemView.findViewById(R.id.ivMyTileMedia)
            private val tvTextOnly: TextView = itemView.findViewById(R.id.tvMyTileTextOnly)
            private val tvAiBadge: TextView = itemView.findViewById(R.id.tvMyTileAiBadge)
            private val tvKindBadge: TextView = itemView.findViewById(R.id.tvMyTileKindBadge)

            fun bind(
                post: ExperienceActivity.ExperiencePost,
                onPostClick: (ExperienceActivity.ExperiencePost) -> Unit,
                onPostLongPress: (ExperienceActivity.ExperiencePost) -> Unit
            ) {
                val url = post.mediaUrls.firstOrNull().orEmpty()
                if (url.isNotBlank()) {
                    ivMedia.visibility = View.VISIBLE
                    tvTextOnly.visibility = View.GONE
                    Glide.with(itemView).load(url).centerCrop().into(ivMedia)
                } else {
                    ivMedia.visibility = View.GONE
                    tvTextOnly.visibility = View.VISIBLE
                    tvTextOnly.text = post.caption.ifBlank { "Beitrag" }
                }

                tvAiBadge.visibility = if (post.isAiGenerated) View.VISIBLE else View.GONE

                val kindLabel = when {
                    post.mediaType == "video" || post.type == "video_feed" || post.type == "clips" -> "Video"
                    post.mediaType == "gif" || url.contains(".gif", ignoreCase = true) -> "GIF"
                    post.pollQuestion.isNotBlank() -> "Umfrage"
                    else -> ""
                }
                if (kindLabel.isNotBlank()) {
                    tvKindBadge.visibility = View.VISIBLE
                    tvKindBadge.text = kindLabel
                } else {
                    tvKindBadge.visibility = View.GONE
                }

                card.setOnClickListener { onPostClick(post) }
                card.setOnLongClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    onPostLongPress(post)
                    true
                }
            }
        }
    }

    fun showPostPreviewDialog(
        activity: AppCompatActivity,
        rootToBlur: View?,
        firestore: FirebaseFirestore,
        initialPost: ExperienceActivity.ExperiencePost,
        currentUid: String,
        currentUserName: String,
        cachedAuthorProfile: UserProfile?,
        onOpenAuthor: ((String, String) -> Unit)? = null
    ) {
        val dialog = Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar)
        dialog.setContentView(R.layout.dialog_experience_moment_preview)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

        val backdrop = dialog.findViewById<View>(R.id.flMomentPreviewBackdrop)
        val previewCard = dialog.findViewById<View>(R.id.cardMomentPreviewBox)
        val ivAvatar = dialog.findViewById<ImageView>(R.id.ivMomentPreviewAvatar)
        val tvAuthor = dialog.findViewById<TextView>(R.id.tvMomentPreviewAuthor)
        val tvMeta = dialog.findViewById<TextView>(R.id.tvMomentPreviewMeta)
        val btnClose = dialog.findViewById<ImageButton>(R.id.btnMomentPreviewClose)
        val flMediaWrap = dialog.findViewById<View>(R.id.flMomentPreviewMediaWrap)
        val ivMedia = dialog.findViewById<ImageView>(R.id.ivMomentPreviewMedia)
        val vvVideo = dialog.findViewById<VideoView>(R.id.vvMomentPreviewVideo)
        val tvTextOnly = dialog.findViewById<TextView>(R.id.tvMomentPreviewTextOnly)
        val llPlaceholder = dialog.findViewById<View>(R.id.llMomentPreviewPlaceholder)
        val tvCounter = dialog.findViewById<TextView>(R.id.tvMomentPreviewCounter)
        val tvAiBadge = dialog.findViewById<TextView>(R.id.tvMomentPreviewAiBadge)
        val tvCaption = dialog.findViewById<TextView>(R.id.tvMomentPreviewCaption)
        val tvMetaTags = dialog.findViewById<TextView>(R.id.tvMomentPreviewMetaTags)
        val llPoll = dialog.findViewById<LinearLayout>(R.id.llMomentPreviewPoll)
        val llComment = dialog.findViewById<View>(R.id.llPreviewActionComment)
        val llLike = dialog.findViewById<View>(R.id.llPreviewActionLike)
        val ivLikeIcon = dialog.findViewById<ImageView>(R.id.ivPreviewLikeIcon)
        val tvLikeLabel = dialog.findViewById<TextView>(R.id.tvPreviewLikeLabel)
        val llShare = dialog.findViewById<View>(R.id.llPreviewActionShare)
        val btnMore = dialog.findViewById<ImageButton>(R.id.btnPreviewActionMore)

        var currentPost = initialPost
        var carouselIdx = 0

        fun refreshLikeState() {
            val post = currentPost
            val redColor = resolveAttrColor(activity, R.attr.selected_red, Color.parseColor("#CC0000"))
            val defaultColor = resolveAttrColor(activity, R.attr.text_primary, Color.WHITE)
            val liked = currentUid.isNotBlank() && post.likedBy.contains(currentUid)
            val tint = if (liked) redColor else defaultColor
            ivLikeIcon.imageTintList = ColorStateList.valueOf(tint)
            tvLikeLabel.setTextColor(tint)
            tvLikeLabel.text = if (post.likesCount > 0L) {
                if (liked) "Gefällt (${post.likesCount})" else "Liken (${post.likesCount})"
            } else {
                if (liked) "Gefällt" else "Liken"
            }
        }

        fun bindMediaAt(post: ExperienceActivity.ExperiencePost) {
            try { vvVideo.stopPlayback() } catch (_: Exception) {}
            if (post.mediaUrls.isEmpty()) {
                ivMedia.visibility = View.GONE
                vvVideo.visibility = View.GONE
                tvCounter.visibility = View.GONE
                tvTextOnly.visibility = View.VISIBLE
                tvTextOnly.text = post.caption.ifBlank { "Beitrag" }
                return
            }
            val safeIdx = carouselIdx.coerceIn(0, post.mediaUrls.lastIndex)
            carouselIdx = safeIdx
            val url = post.mediaUrls[safeIdx]
            val isVid = post.mediaType.equals("video", ignoreCase = true) ||
                url.contains(".mp4", ignoreCase = true) ||
                url.contains(".webm", ignoreCase = true) ||
                url.contains(".mov", ignoreCase = true)
            tvTextOnly.visibility = View.GONE
            if (isVid) {
                ivMedia.visibility = View.GONE
                vvVideo.visibility = View.VISIBLE
                vvVideo.setVideoURI(Uri.parse(url))
                vvVideo.setOnPreparedListener { mp ->
                    mp.isLooping = true
                    mp.start()
                }
            } else {
                vvVideo.visibility = View.GONE
                ivMedia.visibility = View.VISIBLE
                if (!activity.isFinishing && !activity.isDestroyed) {
                    Glide.with(activity).load(url).centerCrop().into(ivMedia)
                }
            }
            if (post.mediaUrls.size > 1) {
                tvCounter.visibility = View.VISIBLE
                tvCounter.text = "${safeIdx + 1} / ${post.mediaUrls.size}"
            } else if (isVid) {
                tvCounter.visibility = View.VISIBLE
                tvCounter.text = "Video"
            } else if (url.contains(".gif", ignoreCase = true)) {
                tvCounter.visibility = View.VISIBLE
                tvCounter.text = "GIF"
            } else {
                tvCounter.visibility = View.GONE
            }
        }

        fun renderPoll(post: ExperienceActivity.ExperiencePost) {
            llPoll.removeAllViews()
            if (post.pollQuestion.isBlank() || post.pollOptions.isEmpty()) {
                llPoll.visibility = View.GONE
                return
            }
            llPoll.visibility = View.VISIBLE
            val density = activity.resources.displayMetrics.density
            val textPrimary = resolveAttrColor(activity, R.attr.text_primary, Color.WHITE)
            val textSecondary = resolveAttrColor(activity, R.attr.text_secondary, Color.GRAY)
            val selectedRed = resolveAttrColor(activity, R.attr.selected_red, Color.parseColor("#CC0000"))
            val appBg = resolveAttrColor(activity, R.attr.app_bg, Color.DKGRAY)

            val qView = TextView(activity).apply {
                text = "Abstimmung: ${post.pollQuestion}"
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(textPrimary)
                setPadding(0, (4 * density).toInt(), 0, (6 * density).toInt())
            }
            llPoll.addView(qView)

            val totalVotes = post.pollVotes.size
            val myVoteIdx = post.pollVotes[currentUid]
            post.pollOptions.forEachIndexed { idx, optionText ->
                val count = post.pollVotes.values.count { it == idx }
                val pct = if (totalVotes > 0) (count * 100) / totalVotes else 0
                val isSelected = (myVoteIdx == idx)

                val card = MaterialCardView(activity).apply {
                    radius = 10f * density
                    setCardBackgroundColor(appBg)
                    strokeColor = if (isSelected) selectedRed else Color.parseColor("#33888888")
                    strokeWidth = ((if (isSelected) 1.5f else 1f) * density).toInt().coerceAtLeast(1)
                    cardElevation = 0f
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = (5 * density).toInt() }
                }
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding((10 * density).toInt(), (7 * density).toInt(), (10 * density).toInt(), (7 * density).toInt())
                }
                val tvOpt = TextView(activity).apply {
                    text = optionText
                    textSize = 12.5f
                    setTextColor(if (isSelected) selectedRed else textPrimary)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                val tvStats = TextView(activity).apply {
                    text = if (totalVotes > 0) "$pct% ($count)" else "Abstimmen"
                    textSize = 11.5f
                    setTextColor(if (isSelected) selectedRed else textSecondary)
                }
                row.addView(tvOpt)
                row.addView(tvStats)
                card.addView(row)
                card.setOnClickListener {
                    if (currentUid.isBlank() || post.id.isBlank()) return@setOnClickListener
                    val updatedVotes = post.pollVotes.toMutableMap().apply { put(currentUid, idx) }
                    val updatedPost = post.copy(pollVotes = updatedVotes)
                    currentPost = updatedPost
                    renderPoll(updatedPost)
                    firestore.collection("experience_posts").document(post.id)
                        .update("pollVotes.$currentUid", idx)
                }
                llPoll.addView(card)
            }
        }

        llPlaceholder.visibility = View.GONE
        tvAiBadge.visibility = if (initialPost.isAiGenerated) View.VISIBLE else View.GONE
        if (cachedAuthorProfile != null) {
            UserUIHelper.loadProfileAvatar(ivAvatar, cachedAuthorProfile, 6)
            tvAuthor.text = cachedAuthorProfile.view_username.ifBlank { initialPost.authorName }
        } else {
            UserUIHelper.loadProfileAvatarUrl(ivAvatar, null, defaultPaddingDp = 6)
            tvAuthor.text = initialPost.authorName
            if (initialPost.authorUid.isNotBlank()) {
                activity.lifecycleScope.launch {
                    val fetched = UserUIHelper.fetchUsersByUids(firestore, listOf(initialPost.authorUid))
                    val loaded = fetched[initialPost.authorUid]
                    if (loaded != null && dialog.isShowing && !activity.isFinishing && !activity.isDestroyed) {
                        UserUIHelper.loadProfileAvatar(ivAvatar, loaded, 6)
                        tvAuthor.text = loaded.view_username.ifBlank { initialPost.authorName }
                    }
                }
            }
        }
        tvMeta.text = formatShortDate(initialPost.timestamp)
        bindMediaAt(initialPost)
        flMediaWrap.setOnClickListener {
            if (currentPost.mediaUrls.size > 1) {
                carouselIdx = (carouselIdx + 1) % currentPost.mediaUrls.size
                bindMediaAt(currentPost)
            }
        }

        if (initialPost.mediaUrls.isNotEmpty() && initialPost.caption.isNotBlank()) {
            tvCaption.visibility = View.VISIBLE
            tvCaption.text = initialPost.caption
        } else {
            tvCaption.visibility = View.GONE
        }

        val metaParts = mutableListOf<String>()
        val loc = initialPost.location.ifBlank { initialPost.studioName }
        if (loc.isNotBlank()) metaParts.add("Ort: $loc")
        if (initialPost.taggedUsernames.isNotEmpty()) {
            metaParts.add("Markiert: " + initialPost.taggedUsernames.joinToString(", ") { "@$it" })
        }
        if (metaParts.isNotEmpty()) {
            tvMetaTags.visibility = View.VISIBLE
            tvMetaTags.text = metaParts.joinToString(" · ")
        } else {
            tvMetaTags.visibility = View.GONE
        }

        renderPoll(initialPost)
        refreshLikeState()

        if (onOpenAuthor != null && initialPost.authorUid.isNotBlank()) {
            val openClick = View.OnClickListener {
                dialog.dismiss()
                onOpenAuthor(initialPost.authorUid, tvAuthor.text.toString())
            }
            ivAvatar.setOnClickListener(openClick)
            tvAuthor.setOnClickListener(openClick)
        }

        backdrop.setOnClickListener { dialog.dismiss() }
        previewCard.setOnClickListener { }
        btnClose.setOnClickListener { dialog.dismiss() }

        llComment.setOnClickListener {
            showCommentsSheet(activity, firestore, currentPost, currentUid, currentUserName)
        }
        llLike.setOnClickListener {
            if (currentUid.isBlank() || currentPost.id.isBlank()) return@setOnClickListener
            val alreadyLiked = currentPost.likedBy.contains(currentUid)
            val updateMap = if (alreadyLiked) {
                mapOf("likedBy" to FieldValue.arrayRemove(currentUid), "likesCount" to FieldValue.increment(-1))
            } else {
                mapOf("likedBy" to FieldValue.arrayUnion(currentUid), "likesCount" to FieldValue.increment(1))
            }
            firestore.collection("experience_posts").document(currentPost.id).update(updateMap)
            val nextLiked = if (alreadyLiked) currentPost.likedBy - currentUid else currentPost.likedBy + currentUid
            val nextCount = (currentPost.likesCount + if (alreadyLiked) -1L else 1L).coerceAtLeast(0L)
            currentPost = currentPost.copy(likedBy = nextLiked, likesCount = nextCount)
            refreshLikeState()
        }
        llShare.setOnClickListener { sharePost(activity, currentPost) }
        btnMore.setOnClickListener { showOptionsSheet(activity, firestore, currentPost, currentUid, currentUserName) }

        dialog.setOnDismissListener {
            try { vvVideo.stopPlayback() } catch (_: Exception) {}
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                rootToBlur?.setRenderEffect(null)
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && rootToBlur != null) {
            rootToBlur.setRenderEffect(RenderEffect.createBlurEffect(22f, 22f, Shader.TileMode.CLAMP))
        }
        previewCard.scaleX = 0.90f
        previewCard.scaleY = 0.90f
        previewCard.alpha = 0f
        dialog.show()
        previewCard.animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(180L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    fun sharePost(context: Context, post: ExperienceActivity.ExperiencePost) {
        val shareText = buildString {
            append("${post.authorName} auf FitnessKind Experience")
            if (post.studioName.isNotBlank()) append(" (${post.studioName})")
            if (post.caption.isNotBlank()) append(":\n${post.caption}")
            post.mediaUrls.firstOrNull()?.let { url ->
                if (url.isNotBlank()) append("\n$url")
            }
        }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Beitrag teilen"))
    }

    fun showOptionsSheet(
        activity: AppCompatActivity,
        firestore: FirebaseFirestore,
        post: ExperienceActivity.ExperiencePost,
        currentUid: String,
        currentUserName: String
    ) {
        MenuFactory.createStandardMenu(activity, R.layout.bottom_sheet_experience_moment_options) { view, d ->
            val btnClose = view.findViewById<ImageButton>(R.id.btnCloseMomentOptions)
            val btnCopy = view.findViewById<Button>(R.id.btnMomentOptionCopy)
            val rgReason = view.findViewById<RadioGroup>(R.id.rgMomentReportReason)
            val etNote = view.findViewById<EditText>(R.id.etMomentReportNote)
            val btnSubmitReport = view.findViewById<Button>(R.id.btnSubmitMomentReport)

            btnClose.setOnClickListener { d.dismiss() }
            btnCopy.setOnClickListener {
                val content = listOfNotNull(
                    post.caption.takeIf { it.isNotBlank() },
                    post.mediaUrls.firstOrNull()?.takeIf { it.isNotBlank() }
                ).joinToString("\n").ifBlank { "FitnessKind Experience" }
                val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("Experience Beitrag", content))
                Toast.makeText(activity, "In Zwischenablage kopiert", Toast.LENGTH_SHORT).show()
                d.dismiss()
            }
            btnSubmitReport.setOnClickListener {
                if (post.id.isBlank()) {
                    d.dismiss()
                    return@setOnClickListener
                }
                val checkedId = rgReason.checkedRadioButtonId
                val reason = view.findViewById<RadioButton>(checkedId)?.text?.toString().orEmpty()
                    .ifBlank { "Sonstiges" }
                val note = etNote.text.toString().trim()
                btnSubmitReport.isEnabled = false
                btnSubmitReport.text = "Wird gemeldet..."
                val reportData = hashMapOf(
                    "postId" to post.id,
                    "authorUid" to post.authorUid,
                    "authorName" to post.authorName,
                    "reporterUid" to currentUid,
                    "reporterName" to currentUserName,
                    "reason" to reason,
                    "note" to note,
                    "timestamp" to System.currentTimeMillis()
                )
                firestore.collection("experience_reports").add(reportData)
                    .addOnSuccessListener {
                        Toast.makeText(activity, "Beitrag wurde gemeldet. Vielen Dank.", Toast.LENGTH_SHORT).show()
                        d.dismiss()
                    }
                    .addOnFailureListener {
                        btnSubmitReport.isEnabled = true
                        btnSubmitReport.text = "Melden"
                        Toast.makeText(activity, "Melden fehlgeschlagen.", Toast.LENGTH_SHORT).show()
                    }
            }
        }.show()
    }

    fun showCommentsSheet(
        activity: AppCompatActivity,
        firestore: FirebaseFirestore,
        post: ExperienceActivity.ExperiencePost,
        currentUid: String,
        currentUserName: String
    ) {
        if (post.id.isBlank()) return
        var listenerReg: ListenerRegistration? = null
        val density = activity.resources.displayMetrics.density
        val dialog = MenuFactory.createStandardMenu(activity, R.layout.bottom_sheet_experience_comments) { view, d ->
            val btnClose = view.findViewById<ImageButton>(R.id.btnCloseExpComments)
            val tvEmpty = view.findViewById<TextView>(R.id.tvExpCommentsEmpty)
            val llList = view.findViewById<LinearLayout>(R.id.llExpCommentsList)
            val etInput = view.findViewById<EditText>(R.id.etExpCommentInput)
            val btnSend = view.findViewById<ImageButton>(R.id.btnExpCommentSend)

            btnClose.setOnClickListener { d.dismiss() }

            val commentsRef = firestore.collection("experience_posts")
                .document(post.id)
                .collection("comments")

            listenerReg = commentsRef
                .orderBy("timestamp", Query.Direction.ASCENDING)
                .limit(100)
                .addSnapshotListener { snap, _ ->
                    if (snap == null || activity.isFinishing || activity.isDestroyed) return@addSnapshotListener
                    llList.removeAllViews()
                    if (snap.isEmpty) {
                        tvEmpty.visibility = View.VISIBLE
                        return@addSnapshotListener
                    }
                    tvEmpty.visibility = View.GONE
                    val primaryColor = resolveAttrColor(activity, R.attr.text_primary, Color.WHITE)
                    val secondaryColor = resolveAttrColor(activity, R.attr.text_secondary, Color.GRAY)
                    for (doc in snap.documents) {
                        val author = doc.getString("authorName")?.ifBlank { "Mitglied" } ?: "Mitglied"
                        val text = doc.getString("text").orEmpty().trim()
                        val ts = (doc.get("timestamp") as? Number)?.toLong() ?: 0L
                        if (text.isBlank()) continue
                        val row = LinearLayout(activity).apply {
                            orientation = LinearLayout.VERTICAL
                            setPadding(0, (6 * density).toInt(), 0, (10 * density).toInt())
                        }
                        val timeStr = if (ts > 0L) {
                            SimpleDateFormat("dd.MM, HH:mm", Locale.GERMAN).format(Date(ts))
                        } else "gerade eben"
                        row.addView(TextView(activity).apply {
                            this.text = "$author · $timeStr"
                            textSize = 11.5f
                            setTextColor(secondaryColor)
                        })
                        row.addView(TextView(activity).apply {
                            this.text = text
                            textSize = 14f
                            setTextColor(primaryColor)
                        })
                        llList.addView(row)
                    }
                }

            btnSend.setOnClickListener {
                val commentText = etInput.text.toString().trim()
                if (commentText.isBlank() || currentUid.isBlank()) return@setOnClickListener
                btnSend.isEnabled = false
                val data = hashMapOf(
                    "authorUid" to currentUid,
                    "authorName" to currentUserName,
                    "text" to commentText,
                    "timestamp" to System.currentTimeMillis()
                )
                commentsRef.add(data)
                    .addOnSuccessListener {
                        etInput.setText("")
                        btnSend.isEnabled = true
                    }
                    .addOnFailureListener {
                        btnSend.isEnabled = true
                        Toast.makeText(activity, "Kommentar konnte nicht gesendet werden.", Toast.LENGTH_SHORT).show()
                    }
            }
        }
        dialog.setOnDismissListener {
            listenerReg?.remove()
            listenerReg = null
        }
        dialog.show()
    }

    fun showHighlightStoryViewer(
        activity: AppCompatActivity,
        firestore: FirebaseFirestore,
        initialStories: List<ExperienceActivity.ExperienceStory>,
        authorProfile: UserProfile?,
        currentUid: String,
        isFriend: Boolean
    ) {
        if (initialStories.isEmpty()) return
        val dialog = Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.setContentView(R.layout.dialog_experience_story_viewer)

        val ivImage = dialog.findViewById<ImageView>(R.id.ivStoryViewerImage)
        val vvVideo = dialog.findViewById<VideoView>(R.id.vvStoryViewerVideo)
        val tvCenterText = dialog.findViewById<TextView>(R.id.tvStoryViewerCenterText)
        val tvCaption = dialog.findViewById<TextView>(R.id.tvStoryViewerCaption)
        val llSegments = dialog.findViewById<LinearLayout>(R.id.llStoryProgressSegments)
        val ivAuthorAvatar = dialog.findViewById<ImageView>(R.id.ivStoryViewerAvatar)
        val tvAuthor = dialog.findViewById<TextView>(R.id.tvStoryViewerAuthor)
        val tvMeta = dialog.findViewById<TextView>(R.id.tvStoryViewerMeta)
        val btnDelete = dialog.findViewById<Button>(R.id.btnStoryViewerDelete)
        val btnClose = dialog.findViewById<ImageButton>(R.id.btnStoryViewerClose)
        val viewPrev = dialog.findViewById<View>(R.id.viewStoryPrevTap)
        val viewNext = dialog.findViewById<View>(R.id.viewStoryNextTap)

        btnDelete.visibility = View.GONE

        val handler = Handler(Looper.getMainLooper())
        val density = activity.resources.displayMetrics.density
        val segmentBars = mutableListOf<ProgressBar>()
        var currentIndex = 0
        var activeTicker: Runnable? = null

        for (i in initialStories.indices) {
            val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = 0
                progressTintList = ColorStateList.valueOf(
                    resolveAttrColor(activity, R.attr.selected_red, Color.parseColor("#CC0000"))
                )
                progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#55FFFFFF"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                    if (i < initialStories.lastIndex) marginEnd = (3 * density).toInt()
                }
            }
            llSegments.addView(bar)
            segmentBars.add(bar)
        }

        fun showAt(index: Int) {
            activeTicker?.let { handler.removeCallbacks(it) }
            try { vvVideo.stopPlayback() } catch (_: Exception) {}
            vvVideo.visibility = View.GONE
            if (index !in initialStories.indices) {
                dialog.dismiss()
                return
            }
            currentIndex = index
            val story = initialStories[index]

            for (i in segmentBars.indices) {
                segmentBars[i].progress = if (i < index) 100 else 0
            }

            if (authorProfile != null) {
                UserUIHelper.loadProfileAvatar(ivAuthorAvatar, authorProfile, 6)
            } else {
                UserUIHelper.loadProfileAvatarUrl(ivAuthorAvatar, story.authorPicUrl, defaultPaddingDp = 6)
            }
            tvAuthor.text = authorProfile?.view_username?.ifBlank { story.authorName } ?: story.authorName

            val roleTag = if (isFriend) "Freund" else "Highlight"
            val timeStr = if (story.timestamp > 0L) {
                SimpleDateFormat("dd.MM.yyyy", Locale.GERMAN).format(Date(story.timestamp))
            } else ""
            tvMeta.text = listOfNotNull(
                roleTag,
                story.studioName.takeIf { it.isNotBlank() },
                timeStr.takeIf { it.isNotBlank() }
            ).joinToString(" · ")

            fun startTicker(durationMs: Long) {
                val safeDuration = durationMs.coerceIn(3000L, 60000L)
                val startMs = System.currentTimeMillis()
                val currentBar = segmentBars.getOrNull(index)
                val ticker = object : Runnable {
                    override fun run() {
                        if (!dialog.isShowing || activity.isFinishing || activity.isDestroyed) return
                        val elapsed = System.currentTimeMillis() - startMs
                        val pct = ((elapsed * 100L) / safeDuration).toInt().coerceIn(0, 100)
                        currentBar?.progress = pct
                        if (elapsed >= safeDuration) {
                            showAt(currentIndex + 1)
                        } else {
                            handler.postDelayed(this, 50L)
                        }
                    }
                }
                activeTicker = ticker
                handler.postDelayed(ticker, 50L)
            }

            if (story.mediaUrl.isNotBlank() && story.isVideo()) {
                ivImage.visibility = View.GONE
                tvCenterText.visibility = View.GONE
                vvVideo.visibility = View.VISIBLE
                tvCaption.visibility = if (story.text.isNotBlank()) View.VISIBLE else View.GONE
                tvCaption.text = story.text
                vvVideo.setVideoURI(Uri.parse(story.mediaUrl))
                vvVideo.setOnPreparedListener { mp ->
                    if (!dialog.isShowing || currentIndex != index) return@setOnPreparedListener
                    vvVideo.start()
                    val dur = mp.duration.toLong()
                    startTicker(if (dur > 0L) dur else 10000L)
                }
                vvVideo.setOnCompletionListener {
                    if (dialog.isShowing && currentIndex == index) showAt(currentIndex + 1)
                }
                vvVideo.setOnErrorListener { _, _, _ ->
                    Toast.makeText(activity, "Video konnte nicht geladen werden.", Toast.LENGTH_SHORT).show()
                    true
                }
            } else if (story.mediaUrl.isNotBlank()) {
                ivImage.visibility = View.VISIBLE
                tvCenterText.visibility = View.GONE
                if (!activity.isFinishing && !activity.isDestroyed) {
                    Glide.with(activity).load(story.mediaUrl).fitCenter().into(ivImage)
                }
                tvCaption.visibility = if (story.text.isNotBlank()) View.VISIBLE else View.GONE
                tvCaption.text = story.text
                startTicker(5000L)
            } else {
                ivImage.visibility = View.GONE
                tvCaption.visibility = View.GONE
                tvCenterText.visibility = View.VISIBLE
                tvCenterText.text = story.text.ifBlank { "Highlight" }
                startTicker(5000L)
            }

            if (currentUid.isNotBlank() && story.id.isNotBlank() && !story.viewedBy.contains(currentUid)) {
                firestore.collection("experience_stories").document(story.id)
                    .update("viewedBy", FieldValue.arrayUnion(currentUid))
            }
        }

        btnClose.setOnClickListener { dialog.dismiss() }
        viewPrev.setOnClickListener { if (currentIndex > 0) showAt(currentIndex - 1) else showAt(0) }
        viewNext.setOnClickListener { showAt(currentIndex + 1) }

        dialog.setOnDismissListener {
            try { vvVideo.stopPlayback() } catch (_: Exception) {}
            handler.removeCallbacksAndMessages(null)
        }

        showAt(0)
        dialog.show()
    }

    /**
     * Zeigt die vollständige Profil-Biografie als Pop-up im Stil der Beitragsvorschau (mit Hintergrund-Blur)
     * und erlaubt im eigenen Profil direkte Eingabe/Bearbeitung in einem Textfeld.
     */
    fun showBioPreviewPopup(
        activity: Activity,
        rootToBlur: View?,
        displayName: String,
        handle: String,
        bioText: String,
        profile: UserProfile? = null,
        avatarUrl: String? = null,
        startInEditMode: Boolean = false,
        onSaveBio: ((String, (Boolean) -> Unit) -> Unit)? = null
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val cleanBio = bioText.trim()
        val canEdit = onSaveBio != null
        val initialEditMode = canEdit && (startInEditMode || cleanBio.isBlank())
        if (!canEdit && cleanBio.isBlank()) return

        val dialog = Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar)
        dialog.setContentView(R.layout.dialog_experience_bio_preview)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        dialog.window?.setSoftInputMode(
            if (initialEditMode) {
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
            } else {
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            }
        )

        val backdrop = dialog.findViewById<View>(R.id.flBioPreviewBackdrop)
        val previewCard = dialog.findViewById<View>(R.id.cardBioPreviewBox)
        val ivAvatar = dialog.findViewById<ImageView>(R.id.ivBioPreviewAvatar)
        val tvAuthor = dialog.findViewById<TextView>(R.id.tvBioPreviewAuthor)
        val tvHandle = dialog.findViewById<TextView>(R.id.tvBioPreviewHandle)
        val btnEdit = dialog.findViewById<ImageButton>(R.id.btnBioPreviewEdit)
        val btnClose = dialog.findViewById<ImageButton>(R.id.btnBioPreviewClose)
        val tvBioPreviewText = dialog.findViewById<TextView>(R.id.tvBioPreviewText)
        val llEditContainer = dialog.findViewById<LinearLayout>(R.id.llBioPreviewEditContainer)
        val etBioInput = dialog.findViewById<EditText>(R.id.etBioPreviewInput)
        val tvCharCount = dialog.findViewById<TextView>(R.id.tvBioPreviewCharCount)
        val btnCancel = dialog.findViewById<Button>(R.id.btnBioPreviewCancel)
        val btnSave = dialog.findViewById<Button>(R.id.btnBioPreviewSave)

        if (profile != null) {
            UserUIHelper.loadProfileAvatar(ivAvatar, profile, 6)
        } else {
            UserUIHelper.loadProfileAvatarUrl(ivAvatar, avatarUrl, defaultPaddingDp = 6)
        }
        tvAuthor.text = displayName.ifBlank { "Mitglied" }
        val cleanHandle = handle.trim().removePrefix("@").ifBlank { "mitglied" }
        tvHandle.text = "@$cleanHandle"
        tvBioPreviewText.text = cleanBio

        val maxBioLen = MenuHelper.MAX_BIO_LENGTH
        etBioInput.filters = arrayOf(InputFilter.LengthFilter(maxBioLen))

        fun updateCounter(length: Int) {
            tvCharCount.text = "$length / $maxBioLen Zeichen"
            val color = if (length >= maxBioLen) {
                resolveAttrColor(activity, R.attr.selected_red, Color.parseColor("#CC0000"))
            } else {
                resolveAttrColor(activity, R.attr.text_secondary, Color.GRAY)
            }
            tvCharCount.setTextColor(color)
        }

        val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        var isEditing = false

        fun applyMode(editMode: Boolean, focusInput: Boolean) {
            isEditing = editMode && canEdit
            if (isEditing) {
                tvBioPreviewText.visibility = View.GONE
                btnEdit.visibility = View.GONE
                llEditContainer.visibility = View.VISIBLE
                val editableText = cleanBio.take(maxBioLen)
                if (etBioInput.text.toString() != editableText) {
                    etBioInput.setText(editableText)
                }
                updateCounter(etBioInput.text?.length ?: 0)
                if (focusInput) {
                    etBioInput.requestFocus()
                    etBioInput.setSelection(etBioInput.text?.length ?: 0)
                    etBioInput.post {
                        imm?.showSoftInput(etBioInput, InputMethodManager.SHOW_IMPLICIT)
                    }
                }
            } else {
                imm?.hideSoftInputFromWindow(etBioInput.windowToken, 0)
                llEditContainer.visibility = View.GONE
                tvBioPreviewText.visibility = View.VISIBLE
                btnEdit.visibility = if (canEdit) View.VISIBLE else View.GONE
            }
        }

        etBioInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                updateCounter(s?.length ?: 0)
            }
        })

        btnEdit.setOnClickListener {
            applyMode(editMode = true, focusInput = true)
        }
        btnCancel.setOnClickListener {
            if (cleanBio.isBlank()) {
                dialog.dismiss()
            } else {
                etBioInput.setText(cleanBio.take(maxBioLen))
                applyMode(editMode = false, focusInput = false)
            }
        }
        btnSave.setOnClickListener {
            val saveFn = onSaveBio ?: return@setOnClickListener
            val candidate = etBioInput.text?.toString().orEmpty().trim().take(maxBioLen)
            btnSave.isEnabled = false
            btnCancel.isEnabled = false
            saveFn(candidate) { success ->
                if (!dialog.isShowing) return@saveFn
                btnSave.isEnabled = true
                btnCancel.isEnabled = true
                if (success) {
                    imm?.hideSoftInputFromWindow(etBioInput.windowToken, 0)
                    dialog.dismiss()
                }
            }
        }

        applyMode(editMode = initialEditMode, focusInput = false)

        backdrop.setOnClickListener { if (!isEditing) dialog.dismiss() }
        previewCard.setOnClickListener { }
        btnClose.setOnClickListener {
            imm?.hideSoftInputFromWindow(etBioInput.windowToken, 0)
            dialog.dismiss()
        }

        dialog.setOnDismissListener {
            imm?.hideSoftInputFromWindow(etBioInput.windowToken, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                rootToBlur?.setRenderEffect(null)
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && rootToBlur != null) {
            rootToBlur.setRenderEffect(
                RenderEffect.createBlurEffect(22f, 22f, Shader.TileMode.CLAMP)
            )
        }
        previewCard.scaleX = 0.90f
        previewCard.scaleY = 0.90f
        previewCard.alpha = 0f
        dialog.show()
        previewCard.animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(180L)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                if (initialEditMode && dialog.isShowing) {
                    etBioInput.requestFocus()
                    etBioInput.setSelection(etBioInput.text?.length ?: 0)
                    imm?.showSoftInput(etBioInput, InputMethodManager.SHOW_IMPLICIT)
                }
            }
            .start()
    }

    /**
     * Bindet die Biografie inkl. automatischem „Mehr“-Link bei voller 5-Zeilen-Grenze und Klick-Popup.
     */
    fun bindBioWithMorePreview(
        activity: Activity,
        rootToBlur: View?,
        tvBio: TextView,
        tvMore: TextView,
        bioWrap: View,
        bioText: String,
        displayName: String,
        handle: String,
        profile: UserProfile? = null,
        avatarUrl: String? = null,
        onSaveBio: ((String, (Boolean) -> Unit) -> Unit)? = null
    ) {
        val cleanBio = bioText.trim()
        if (cleanBio.isBlank()) {
            tvBio.text = "Noch keine Biografie hinterlegt."
            tvBio.setTextColor(resolveAttrColor(activity, R.attr.text_secondary, Color.GRAY))
            tvMore.visibility = View.GONE
            if (onSaveBio != null) {
                val openEmptyEditor = View.OnClickListener {
                    showBioPreviewPopup(
                        activity = activity,
                        rootToBlur = rootToBlur,
                        displayName = displayName,
                        handle = handle,
                        bioText = "",
                        profile = profile,
                        avatarUrl = avatarUrl,
                        startInEditMode = true,
                        onSaveBio = onSaveBio
                    )
                }
                bioWrap.isClickable = true
                tvBio.isClickable = true
                tvMore.isClickable = false
                bioWrap.setOnClickListener(openEmptyEditor)
                tvBio.setOnClickListener(openEmptyEditor)
                tvMore.setOnClickListener(null)
            } else {
                bioWrap.setOnClickListener(null)
                tvBio.setOnClickListener(null)
                tvMore.setOnClickListener(null)
                bioWrap.isClickable = false
                tvBio.isClickable = false
                tvMore.isClickable = false
            }
            return
        }

        tvBio.text = cleanBio
        tvBio.setTextColor(resolveAttrColor(activity, R.attr.text_primary, Color.WHITE))
        val openBioClick = View.OnClickListener {
            showBioPreviewPopup(
                activity = activity,
                rootToBlur = rootToBlur,
                displayName = displayName,
                handle = handle,
                bioText = cleanBio,
                profile = profile,
                avatarUrl = avatarUrl,
                startInEditMode = false,
                onSaveBio = onSaveBio
            )
        }
        bioWrap.isClickable = true
        tvBio.isClickable = true
        tvMore.isClickable = true
        bioWrap.setOnClickListener(openBioClick)
        tvBio.setOnClickListener(openBioClick)
        tvMore.setOnClickListener(openBioClick)

        tvMore.visibility = View.GONE
        tvBio.post {
            if (activity.isFinishing || activity.isDestroyed) return@post
            val l = tvBio.layout
            val truncated = (l != null && (l.lineCount > 5 || (l.lineCount > 0 && l.getEllipsisCount(l.lineCount - 1) > 0))) ||
                cleanBio.count { it == '\n' } >= 5
            tvMore.visibility = if (truncated) View.VISIBLE else View.GONE
        }
    }

    private fun normalizeSocialHandle(raw: String): String {
        var s = raw.trim()
        if (s.contains("instagram.com/", ignoreCase = true)) {
            s = s.substringAfter("instagram.com/").substringBefore("?").trim('/')
        } else if (s.contains("tiktok.com/", ignoreCase = true)) {
            s = s.substringAfter("tiktok.com/").substringBefore("?").trim('/')
        } else if (s.contains("x.com/", ignoreCase = true)) {
            s = s.substringAfter("x.com/").substringBefore("?").trim('/')
        } else if (s.contains("twitter.com/", ignoreCase = true)) {
            s = s.substringAfter("twitter.com/").substringBefore("?").trim('/')
        }
        return s.removePrefix("@").trim()
    }

    /**
     * Rendert links neben dem Profilbild nur tatsächlich gepflegte Social-Media-App-Icons inkl. Weiterleitungs-Dialog.
     */
    fun bindSocialIconRail(
        context: Context,
        container: LinearLayout,
        instagram: String,
        tiktok: String,
        xPlatform: String
    ) {
        container.removeAllViews()
        val entries = mutableListOf<Triple<String, Int, String>>()
        val cleanInsta = normalizeSocialHandle(instagram)
        if (cleanInsta.isNotBlank()) {
            entries.add(Triple("Instagram", R.drawable.ic_instagram, "https://www.instagram.com/$cleanInsta"))
        }
        val cleanTiktok = normalizeSocialHandle(tiktok)
        if (cleanTiktok.isNotBlank()) {
            entries.add(Triple("TikTok", R.drawable.ic_tiktok, "https://www.tiktok.com/@$cleanTiktok"))
        }
        val cleanX = normalizeSocialHandle(xPlatform)
        if (cleanX.isNotBlank()) {
            entries.add(Triple("X", R.drawable.ic_x_logo, "https://x.com/$cleanX"))
        }

        if (entries.isEmpty()) {
            container.visibility = View.GONE
            return
        }

        val density = context.resources.displayMetrics.density
        val iconSize = (28 * density).toInt()
        val pad = (4 * density).toInt()
        val iconTint = ColorStateList.valueOf(resolveAttrColor(context, R.attr.text_primary, Color.WHITE))
        val rippleTv = TypedValue()
        val hasRipple = context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, rippleTv, true)

        entries.forEachIndexed { idx, (platform, iconRes, url) ->
            val btn = ImageButton(context).apply {
                layoutParams = LinearLayout.LayoutParams(iconSize, iconSize).apply {
                    if (idx < entries.lastIndex) bottomMargin = (4 * density).toInt()
                }
                setPadding(pad, pad, pad, pad)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageResource(iconRes)
                imageTintList = iconTint
                contentDescription = "$platform öffnen"
                if (hasRipple) {
                    setBackgroundResource(rippleTv.resourceId)
                } else {
                    setBackgroundColor(Color.TRANSPARENT)
                }
                setOnClickListener {
                    AlertDialog.Builder(context)
                        .setMessage("Du bist dabei FitnessKind zu verlassen. Du wirst weitergeleitet zu $platform. Möchtest du fortfahren?")
                        .setPositiveButton("Fortfahren") { _, _ ->
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            } catch (_: Exception) {
                                Toast.makeText(context, "Link konnte nicht geöffnet werden", Toast.LENGTH_SHORT).show()
                            }
                        }
                        .setNegativeButton("Abbrechen", null)
                        .show()
                }
            }
            container.addView(btn)
        }
        container.visibility = View.VISIBLE
    }
}
