package com.example.fitnesskindv6

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.card.MaterialCardView
import com.google.firebase.Firebase
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ExperienceActivity : AppCompatActivity() {

    private val firestore = Firebase.firestore
    private val localDb by lazy { AppDatabase.getDatabase(this) }

    private lateinit var rvFeed: RecyclerView
    private lateinit var hsvStories: View
    private lateinit var llStories: LinearLayout
    private lateinit var cardMyAreaHeader: View
    private lateinit var ivMyAvatar: ImageView
    private lateinit var tvMyDisplayName: TextView
    private lateinit var tvMyHandle: TextView
    private lateinit var tvMyStats: TextView
    private lateinit var cardOnboarding: View
    private lateinit var tvOnboardingTitle: TextView
    private lateinit var tvOnboardingDesc: TextView

    // Eigene Experience-Taskleiste unten
    private lateinit var navExpFeed: View
    private lateinit var ivNavExpFeed: ImageView
    private lateinit var tvNavExpFeed: TextView
    private lateinit var navExpClips: View
    private lateinit var ivNavExpClips: ImageView
    private lateinit var tvNavExpClips: TextView
    private lateinit var navExpCreate: View
    private lateinit var cvNavExpProfileRing: MaterialCardView
    private lateinit var ivNavExpProfilePic: ImageView
    private lateinit var tvNavExpMine: TextView
    private lateinit var navExpMine: View

    private var snapHelper: PagerSnapHelper? = null
    private var postsListener: ListenerRegistration? = null
    private var storiesListener: ListenerRegistration? = null

    private var activeTab: String = "feed" // "feed" | "clips" | "mine"
    private var allPosts: List<ExperiencePost> = emptyList()
    private var allStories: List<ExperienceStory> = emptyList()
    private var currentUserUid: String = ""
    private var currentUserName: String = "Mitglied"
    private var currentUserSaveName: String = "mitglied"
    private var currentFavStudio: String = "Bergheim"

    private lateinit var postAdapter: ExperiencePostAdapter

    data class ExperiencePost(
        val id: String = "",
        val authorUid: String = "",
        val authorName: String = "Mitglied",
        val studioName: String = "",
        val type: String = "feed", // "feed" | "clips"
        val caption: String = "",
        val mediaUrls: List<String> = emptyList(),
        val timestamp: Long = 0L,
        val likesCount: Long = 0L,
        val likedBy: List<String> = emptyList()
    )

    data class ExperienceStory(
        val id: String = "",
        val authorUid: String = "",
        val authorName: String = "Mitglied",
        val studioName: String = "",
        val text: String = "",
        val timestamp: Long = 0L
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_experience)

        val root = findViewById<View>(R.id.experienceRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }

        rvFeed = findViewById(R.id.rvExperienceFeed)
        hsvStories = findViewById(R.id.hsvExperienceStories)
        llStories = findViewById(R.id.llExperienceStories)
        cardMyAreaHeader = findViewById(R.id.cardExpMyAreaHeader)
        ivMyAvatar = findViewById(R.id.ivExpMyAvatar)
        tvMyDisplayName = findViewById(R.id.tvExpMyDisplayName)
        tvMyHandle = findViewById(R.id.tvExpMyHandle)
        tvMyStats = findViewById(R.id.tvExpMyStats)
        cardOnboarding = findViewById(R.id.cardExperienceOnboarding)
        tvOnboardingTitle = findViewById(R.id.tvExperienceOnboardingTitle)
        tvOnboardingDesc = findViewById(R.id.tvExperienceOnboardingDesc)

        navExpFeed = findViewById(R.id.navExpFeed)
        ivNavExpFeed = findViewById(R.id.ivNavExpFeed)
        tvNavExpFeed = findViewById(R.id.tvNavExpFeed)
        navExpClips = findViewById(R.id.navExpClips)
        ivNavExpClips = findViewById(R.id.ivNavExpClips)
        tvNavExpClips = findViewById(R.id.tvNavExpClips)
        navExpCreate = findViewById(R.id.navExpCreate)
        navExpMine = findViewById(R.id.navExpMine)
        cvNavExpProfileRing = findViewById(R.id.cvNavExpProfileRing)
        ivNavExpProfilePic = findViewById(R.id.ivNavExpProfilePic)
        tvNavExpMine = findViewById(R.id.tvNavExpMine)

        findViewById<ImageButton>(R.id.btnExperienceBack).setOnClickListener { finish() }
        findViewById<ImageButton>(R.id.btnExperienceSearch).setOnClickListener { showSearchBottomSheet() }
        findViewById<Button>(R.id.btnExpMyCreate).setOnClickListener { showCreateDialog() }
        findViewById<Button>(R.id.btnExperienceOnboardingCreate).setOnClickListener { showCreateDialog() }

        navExpFeed.setOnClickListener { switchTab("feed") }
        navExpClips.setOnClickListener { switchTab("clips") }
        navExpCreate.setOnClickListener { showCreateDialog() }
        navExpMine.setOnClickListener { switchTab("mine") }

        postAdapter = ExperiencePostAdapter(
            onLikeClick = { post -> toggleLike(post) }
        )
        rvFeed.layoutManager = LinearLayoutManager(this)
        rvFeed.adapter = postAdapter

        observeCurrentUserProfile()
        lifecycleScope.launch {
            val fav = localDb.studioDao().getFavoriteStudio()
            if (fav != null && fav.name.isNotBlank()) {
                currentFavStudio = fav.name
            }
            renderStoriesStrip()
            attachFirestoreListeners()
        }

        updateBottomBarUi()
    }

    private fun observeCurrentUserProfile() {
        lifecycleScope.launch {
            localDb.userDao().getCurrentUserFlow().collectLatest { user ->
                user?.let {
                    val uidChanged = currentUserUid != it.uid
                    currentUserUid = it.uid
                    currentUserName = it.view_username.ifBlank { it.save_username.ifBlank { "Mitglied" } }
                    currentUserSaveName = it.save_username.ifBlank { currentUserName.lowercase(Locale.ROOT) }

                    tvMyDisplayName.text = currentUserName
                    tvMyHandle.text = "@$currentUserSaveName"

                    loadAvatarInto(ivNavExpProfilePic, it.profileImageUri, defaultPadDp = 4)
                    loadAvatarInto(ivMyAvatar, it.profileImageUri, defaultPadDp = 10)
                    updateMyAreaStats()
                    if (uidChanged && activeTab == "mine") {
                        renderFilteredPosts()
                    }
                }
            }
        }
    }

    private fun loadAvatarInto(target: ImageView, rawUri: String?, defaultPadDp: Int) {
        val url = rawUri?.trim().orEmpty()
        val isDefault = url.isEmpty() || url == "default" || url == "default_group"
        val density = resources.displayMetrics.density
        if (isDefault) {
            val padPx = (defaultPadDp * density).toInt()
            target.setPadding(padPx, padPx, padPx, padPx)
            target.setImageResource(R.drawable.ic_person)
            target.imageTintList = ColorStateList.valueOf(resolveAttrColor(R.attr.text_secondary, Color.GRAY))
        } else {
            target.imageTintList = null
            target.colorFilter = null
            target.setPadding(0, 0, 0, 0)
            Glide.with(this)
                .load(url)
                .placeholder(R.drawable.ic_person)
                .circleCrop()
                .into(target)
        }
    }

    private fun showSearchBottomSheet() {
        MenuFactory.createStandardMenu(this, R.layout.bottom_sheet_experience_search) { view, dialog ->
            view.findViewById<ImageButton>(R.id.btnCloseExpSearch).setOnClickListener {
                dialog.dismiss()
            }
        }.show()
    }

    private fun switchTab(tab: String) {
        if (activeTab == tab) return
        activeTab = tab
        if (tab == "clips") {
            if (snapHelper == null) snapHelper = PagerSnapHelper()
            snapHelper?.attachToRecyclerView(rvFeed)
        } else {
            snapHelper?.attachToRecyclerView(null)
        }
        updateBottomBarUi()
        renderFilteredPosts()
    }

    private fun resolveAttrColor(attrRes: Int, fallback: Int): Int {
        val tv = TypedValue()
        return if (theme.resolveAttribute(attrRes, tv, true)) tv.data else fallback
    }

    private fun updateBottomBarUi() {
        val selectedColor = resolveAttrColor(R.attr.selected_red, Color.parseColor("#CC0000"))
        val unselectedColor = resolveAttrColor(R.attr.text_secondary, Color.GRAY)
        val density = resources.displayMetrics.density

        val feedColor = if (activeTab == "feed") selectedColor else unselectedColor
        ivNavExpFeed.setColorFilter(feedColor)
        tvNavExpFeed.setTextColor(feedColor)

        val clipsColor = if (activeTab == "clips") selectedColor else unselectedColor
        ivNavExpClips.setColorFilter(clipsColor)
        tvNavExpClips.setTextColor(clipsColor)

        val mineActive = (activeTab == "mine")
        tvNavExpMine.setTextColor(if (mineActive) selectedColor else unselectedColor)
        cvNavExpProfileRing.strokeColor = if (mineActive) selectedColor else unselectedColor
        cvNavExpProfileRing.strokeWidth = ((if (mineActive) 2f else 1.5f) * density).toInt().coerceAtLeast(1)

        // Mittelbereich umschalten: Feed zeigt Stories, Mein Bereich zeigt persönlichen Kopfbereich
        hsvStories.visibility = if (activeTab == "feed") View.VISIBLE else View.GONE
        cardMyAreaHeader.visibility = if (activeTab == "mine") View.VISIBLE else View.GONE
        if (activeTab == "mine") {
            updateMyAreaStats()
        }
    }

    private fun updateMyAreaStats() {
        val myPostCount = if (currentUserUid.isNotBlank()) allPosts.count { it.authorUid == currentUserUid } else 0
        val myStoryCount = if (currentUserUid.isNotBlank()) allStories.count { it.authorUid == currentUserUid } else 0
        tvMyStats.text = "$myPostCount Beiträge · $myStoryCount aktive Stories"
    }

    private fun attachFirestoreListeners() {
        postsListener?.remove()
        postsListener = firestore.collection("experience_posts")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(40)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                allPosts = snap.documents.map { doc ->
                    val rawUrls = (doc.get("mediaUrls") as? List<*>)?.mapNotNull { it?.toString()?.takeIf { s -> s.isNotBlank() } } ?: emptyList()
                    val rawLiked = (doc.get("likedBy") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                    ExperiencePost(
                        id = doc.id,
                        authorUid = doc.getString("authorUid").orEmpty(),
                        authorName = doc.getString("authorName")?.ifBlank { "Mitglied" } ?: "Mitglied",
                        studioName = doc.getString("studioName").orEmpty(),
                        type = doc.getString("type")?.ifBlank { "feed" } ?: "feed",
                        caption = doc.getString("caption").orEmpty(),
                        mediaUrls = rawUrls,
                        timestamp = (doc.get("timestamp") as? Number)?.toLong() ?: 0L,
                        likesCount = (doc.get("likesCount") as? Number)?.toLong() ?: rawLiked.size.toLong(),
                        likedBy = rawLiked
                    )
                }
                updateMyAreaStats()
                renderFilteredPosts()
            }

        storiesListener?.remove()
        val cutoff24h = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        storiesListener = firestore.collection("experience_stories")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(30)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                allStories = snap.documents.mapNotNull { doc ->
                    val ts = (doc.get("timestamp") as? Number)?.toLong() ?: 0L
                    if (ts < cutoff24h) return@mapNotNull null
                    ExperienceStory(
                        id = doc.id,
                        authorUid = doc.getString("authorUid").orEmpty(),
                        authorName = doc.getString("authorName")?.ifBlank { "Mitglied" } ?: "Mitglied",
                        studioName = doc.getString("studioName").orEmpty(),
                        text = doc.getString("text").orEmpty(),
                        timestamp = ts
                    )
                }
                updateMyAreaStats()
                renderStoriesStrip()
            }
    }

    private fun renderFilteredPosts() {
        val visible = when (activeTab) {
            "mine" -> if (currentUserUid.isNotBlank()) allPosts.filter { it.authorUid == currentUserUid } else emptyList()
            "clips" -> allPosts.filter { it.type == "clips" }
            else -> allPosts.filter { it.type == "feed" }
        }
        postAdapter.submitPosts(visible, isClipsMode = (activeTab == "clips"), myUid = currentUserUid)
        if (visible.isEmpty()) {
            cardOnboarding.visibility = View.VISIBLE
            when (activeTab) {
                "mine" -> {
                    tvOnboardingTitle.text = "Dein Bereich ist noch leer"
                    tvOnboardingDesc.text = "Hier erscheinen alle deine eigenen Experience-Beiträge und Workout-Clips."
                }
                "clips" -> {
                    tvOnboardingTitle.text = "Experience Clips"
                    tvOnboardingDesc.text = "Noch keine Workout-Clips im Vollbild-Feed. Teile den ersten vertikalen Trainings-Clip aus deinem Studio."
                }
                else -> {
                    tvOnboardingTitle.text = "Willkommen bei Experience"
                    tvOnboardingDesc.text = "Teile 24h-Studio-Stories, Foto-Karussells mit mehreren Bildern oder vertikale Trainings-Clips im Vollbild."
                }
            }
        } else {
            cardOnboarding.visibility = View.GONE
        }
    }

    private fun renderStoriesStrip() {
        llStories.removeAllViews()

        val addChip = createStoryChip("Deine Story", highlight = true) {
            showCreateDialog(defaultStory = true)
        }
        llStories.addView(addChip)

        if (allStories.isEmpty()) {
            llStories.addView(createStoryChip("Studio $currentFavStudio", highlight = false) {
                Toast.makeText(this, "Noch keine 24h-Story für $currentFavStudio vorhanden.", Toast.LENGTH_SHORT).show()
            })
            return
        }

        allStories.forEach { st ->
            llStories.addView(createStoryChip(st.authorName, highlight = false) {
                val timeStr = if (st.timestamp > 0L) {
                    SimpleDateFormat("HH:mm", Locale.GERMAN).format(Date(st.timestamp)) + " Uhr"
                } else ""
                AlertDialog.Builder(this, R.style.CustomAlertDialog)
                    .setTitle("${st.authorName} (${st.studioName.ifBlank { "Studio" }})")
                    .setMessage("${st.text}\n\n$timeStr")
                    .setPositiveButton("Schließen", null)
                    .show()
            })
        }
    }

    private fun createStoryChip(label: String, highlight: Boolean, onClick: () -> Unit): TextView {
        val density = resources.displayMetrics.density
        return TextView(this).apply {
            text = label
            textSize = 12.5f
            setPadding((14 * density).toInt(), (8 * density).toInt(), (14 * density).toInt(), (8 * density).toInt())
            setTextColor(Color.WHITE)
            setBackgroundColor(if (highlight) Color.parseColor("#CC0000") else Color.parseColor("#2A2A34"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = (8 * density).toInt()
            }
            setOnClickListener { onClick() }
        }
    }

    private fun showCreateDialog(defaultStory: Boolean = false) {
        val density = resources.displayMetrics.density
        val pad = (18 * density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (10 * density).toInt(), pad, (6 * density).toInt())
        }

        val rgType = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        val rbFeed = android.widget.RadioButton(this).apply { id = View.generateViewId(); text = "Feed / Karussell" }
        val rbClips = android.widget.RadioButton(this).apply { id = View.generateViewId(); text = "Clip" }
        val rbStory = android.widget.RadioButton(this).apply { id = View.generateViewId(); text = "Story (24h)" }
        rgType.addView(rbFeed)
        rgType.addView(rbClips)
        rgType.addView(rbStory)
        when {
            defaultStory -> rbStory.isChecked = true
            activeTab == "clips" -> rbClips.isChecked = true
            else -> rbFeed.isChecked = true
        }
        container.addView(rgType)

        val etStudio = EditText(this).apply {
            hint = "Studio (z. B. $currentFavStudio)"
            setText(currentFavStudio)
        }
        val etCaption = EditText(this).apply {
            hint = "Was steht heute beim Training an?"
            minLines = 3
        }
        val etMediaUrl = EditText(this).apply {
            hint = "Optional: Bild-URL(s) kommagetrennt (Karussell)"
        }
        container.addView(etStudio)
        container.addView(etCaption)
        container.addView(etMediaUrl)

        AlertDialog.Builder(this, R.style.CustomAlertDialog)
            .setTitle("Neuer Experience-Beitrag")
            .setView(container)
            .setPositiveButton("Veröffentlichen") { _, _ ->
                val caption = etCaption.text.toString().trim()
                val studio = etStudio.text.toString().trim().ifBlank { currentFavStudio }
                val rawMedia = etMediaUrl.text.toString()
                    .split(",")
                    .map { it.trim() }
                    .filter { it.startsWith("http://") || it.startsWith("https://") }
                if (caption.isBlank() && rawMedia.isEmpty()) {
                    Toast.makeText(this, "Bitte Text oder mindestens eine Bild-URL eingeben.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val now = System.currentTimeMillis()
                when (rgType.checkedRadioButtonId) {
                    rbStory.id -> {
                        val data = hashMapOf(
                            "authorUid" to currentUserUid,
                            "authorName" to currentUserName,
                            "studioName" to studio,
                            "text" to caption,
                            "timestamp" to now
                        )
                        firestore.collection("experience_stories").add(data)
                            .addOnSuccessListener {
                                Toast.makeText(this, "Story veröffentlicht!", Toast.LENGTH_SHORT).show()
                            }
                            .addOnFailureListener {
                                Toast.makeText(this, "Speichern fehlgeschlagen.", Toast.LENGTH_SHORT).show()
                            }
                    }
                    else -> {
                        val postType = if (rgType.checkedRadioButtonId == rbClips.id) "clips" else "feed"
                        val data = hashMapOf(
                            "authorUid" to currentUserUid,
                            "authorName" to currentUserName,
                            "studioName" to studio,
                            "type" to postType,
                            "caption" to caption,
                            "mediaUrls" to rawMedia,
                            "timestamp" to now,
                            "likesCount" to 0L,
                            "likedBy" to emptyList<String>()
                        )
                        firestore.collection("experience_posts").add(data)
                            .addOnSuccessListener {
                                Toast.makeText(this, "Beitrag veröffentlicht!", Toast.LENGTH_SHORT).show()
                                if (activeTab != "mine") switchTab(postType)
                            }
                            .addOnFailureListener {
                                Toast.makeText(this, "Speichern fehlgeschlagen.", Toast.LENGTH_SHORT).show()
                            }
                    }
                }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun toggleLike(post: ExperiencePost) {
        if (currentUserUid.isBlank() || post.id.isBlank()) return
        val alreadyLiked = post.likedBy.contains(currentUserUid)
        val docRef = firestore.collection("experience_posts").document(post.id)
        val updateMap = if (alreadyLiked) {
            mapOf(
                "likedBy" to FieldValue.arrayRemove(currentUserUid),
                "likesCount" to FieldValue.increment(-1)
            )
        } else {
            mapOf(
                "likedBy" to FieldValue.arrayUnion(currentUserUid),
                "likesCount" to FieldValue.increment(1)
            )
        }
        docRef.update(updateMap)
    }

    override fun onDestroy() {
        super.onDestroy()
        postsListener?.remove()
        storiesListener?.remove()
    }

    private class ExperiencePostAdapter(
        private val onLikeClick: (ExperiencePost) -> Unit
    ) : RecyclerView.Adapter<ExperiencePostAdapter.VH>() {

        private var items: List<ExperiencePost> = emptyList()
        private var clipsMode: Boolean = false
        private var currentUid: String = ""
        private val carouselIndexMap = HashMap<String, Int>()

        fun submitPosts(list: List<ExperiencePost>, isClipsMode: Boolean, myUid: String) {
            items = list
            clipsMode = isClipsMode
            currentUid = myUid
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_experience_post, parent, false)
            return VH(view)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            holder.bind(items[position], clipsMode, currentUid, carouselIndexMap, onLikeClick)
        }

        class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val tvAuthor: TextView = itemView.findViewById(R.id.tvExpAuthor)
            private val tvMeta: TextView = itemView.findViewById(R.id.tvExpMeta)
            private val tvTypeChip: TextView = itemView.findViewById(R.id.tvExpTypeChip)
            private val flMediaWrap: View = itemView.findViewById(R.id.flExpMediaWrap)
            private val ivMedia: ImageView = itemView.findViewById(R.id.ivExpMedia)
            private val tvMediaCounter: TextView = itemView.findViewById(R.id.tvExpMediaCounter)
            private val tvCaption: TextView = itemView.findViewById(R.id.tvExpCaption)
            private val btnLike: Button = itemView.findViewById(R.id.btnExpLike)
            private val tvCarouselHint: TextView = itemView.findViewById(R.id.tvExpCarouselHint)

            fun bind(
                post: ExperiencePost,
                clipsMode: Boolean,
                myUid: String,
                carouselIndexMap: HashMap<String, Int>,
                onLikeClick: (ExperiencePost) -> Unit
            ) {
                tvAuthor.text = post.authorName
                val timeStr = if (post.timestamp > 0L) {
                    SimpleDateFormat("dd.MM, HH:mm", Locale.GERMAN).format(Date(post.timestamp))
                } else "gerade eben"
                tvMeta.text = listOfNotNull(post.studioName.takeIf { it.isNotBlank() }, timeStr).joinToString(" · ")
                tvTypeChip.text = if (post.type == "clips") "Clip" else if (post.mediaUrls.size > 1) "Karussell" else "Feed"

                val lp = itemView.layoutParams
                if (lp != null) {
                    lp.height = if (clipsMode) {
                        (itemView.resources.displayMetrics.heightPixels * 0.62f).toInt()
                    } else {
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    }
                    itemView.layoutParams = lp
                }

                if (post.mediaUrls.isNotEmpty()) {
                    flMediaWrap.visibility = View.VISIBLE
                    var curIdx = (carouselIndexMap[post.id] ?: 0).coerceIn(0, post.mediaUrls.lastIndex)
                    val renderImg = {
                        Glide.with(itemView).load(post.mediaUrls[curIdx]).centerCrop().into(ivMedia)
                        if (post.mediaUrls.size > 1) {
                            tvMediaCounter.visibility = View.VISIBLE
                            tvMediaCounter.text = "${curIdx + 1} / ${post.mediaUrls.size}"
                            tvCarouselHint.visibility = View.VISIBLE
                        } else {
                            tvMediaCounter.visibility = View.GONE
                            tvCarouselHint.visibility = View.GONE
                        }
                    }
                    renderImg()
                    flMediaWrap.setOnClickListener {
                        if (post.mediaUrls.size > 1) {
                            curIdx = (curIdx + 1) % post.mediaUrls.size
                            carouselIndexMap[post.id] = curIdx
                            renderImg()
                        }
                    }
                } else {
                    flMediaWrap.visibility = View.GONE
                    tvMediaCounter.visibility = View.GONE
                    tvCarouselHint.visibility = View.GONE
                }

                tvCaption.text = post.caption
                tvCaption.visibility = if (post.caption.isNotBlank()) View.VISIBLE else View.GONE

                val liked = myUid.isNotBlank() && post.likedBy.contains(myUid)
                btnLike.text = if (liked) "Gefällt mir ✓ (${post.likesCount})" else "Gefällt mir (${post.likesCount})"
                btnLike.setOnClickListener { onLikeClick(post) }
            }
        }
    }
}
