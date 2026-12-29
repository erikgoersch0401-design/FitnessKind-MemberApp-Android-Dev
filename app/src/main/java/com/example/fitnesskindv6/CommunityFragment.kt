package com.example.fitnesskindv6

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.card.MaterialCardView
import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.firestore
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.storage.storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private typealias ExperiencePost = ExperienceActivity.ExperiencePost
private typealias ExperienceStory = ExperienceActivity.ExperienceStory

class CommunityFragment : Fragment() {

    private val firestore = Firebase.firestore
    private val localDb by lazy { AppDatabase.getDatabase(requireContext()) }

    private var experienceRootView: View? = null
    private lateinit var rvFeed: RecyclerView
    private lateinit var llStoriesBar: View
    private lateinit var vStoriesBottomDivider: View
    private lateinit var llOwnStory: View
    private lateinit var cvOwnStoryRing: MaterialCardView
    private lateinit var ivOwnStoryAvatar: ImageView
    private lateinit var hsvOtherStories: View
    private lateinit var llOtherStories: LinearLayout
    private lateinit var tvNoStoriesAvailable: TextView
    private lateinit var cardMyAreaHeader: View
    private lateinit var llExpMySocialIcons: LinearLayout
    private lateinit var ivMyAvatar: ImageView
    private lateinit var tvMyDisplayName: TextView
    private lateinit var tvMyHandle: TextView
    private lateinit var llExpMyBioWrap: View
    private lateinit var tvMyBio: TextView
    private lateinit var tvMyBioMore: TextView
    private lateinit var tvMyPostsCount: TextView
    private lateinit var tvMyPostsLabel: TextView
    private lateinit var tvMyFollowersCount: TextView
    private lateinit var tvMyFollowingCount: TextView
    private lateinit var tvMyFriendsCount: TextView
    private lateinit var tvMyFriendsLabel: TextView
    private lateinit var flExpMyBottomSwapSlot: View
    private lateinit var llExpMyStatsRow: View
    private lateinit var llExpMyHighlightsToggle: View
    private lateinit var ivExpHighlightsGlowRing: ImageView
    private lateinit var ivExpHighlightsStar: ImageView
    private lateinit var ivExpMyHighlightsArrow: ImageView
    private lateinit var llExpMyHighlightsDrawer: View
    private lateinit var hsvExpMyHighlights: HorizontalScrollView
    private lateinit var llExpMyHighlightsList: LinearLayout

    private lateinit var llExpMyEmptyState: View
    private lateinit var tvExpMyEmptyHeadline: TextView
    private lateinit var llExpFirstPostBellToggle: MaterialCardView
    private lateinit var ivExpFirstPostBellIcon: ImageView
    private lateinit var tvExpFirstPostBellLabel: TextView

    // Schwebende linke Experience-Taskleiste: [Feed | Moments | (+) | Chats | Mein Bereich]
    private lateinit var experienceLeftBar: View
    private lateinit var btnExpLeftBarToggleEye: View
    private lateinit var ivExpLeftBarEyeIcon: ImageView
    private var isLeftBarHidden: Boolean = false
    private lateinit var navExpFeed: View
    private lateinit var ivNavExpFeed: ImageView
    private lateinit var tvNavExpFeed: TextView
    private lateinit var navExpClips: View
    private lateinit var ivNavExpClips: ImageView
    private lateinit var tvNavExpClips: TextView
    private lateinit var navExpCreate: View
    private lateinit var navExpChats: View
    private lateinit var tvMessageCounter: TextView
    private lateinit var cvNavExpProfileRing: MaterialCardView
    private lateinit var ivNavExpProfilePic: ImageView
    private lateinit var tvNavExpMine: TextView
    private lateinit var navExpMine: View
    private lateinit var swipeContentLayout: CommunitySwipeLayout
    private lateinit var btnCommunitySwipeFeed: TextView
    private lateinit var btnCommunitySwipeMoments: TextView
    private lateinit var btnCommunitySwipeMine: TextView
    private lateinit var flCommunitySwipeIndicatorTrack: View
    private lateinit var vCommunitySwipeIndicator: View
    private val communityTabsOrder = listOf("feed", "moments", "mine")

    // Community-Kopf: Eigenes Profilbild + Suchleiste + nach oben oeffnendes Plus-Menue (Iron Soul)
    private lateinit var cvCommunityHeaderProfile: MaterialCardView
    private lateinit var ivCommunityHeaderProfile: ImageView
    private lateinit var tvCommunityHeaderInitials: TextView
    private lateinit var etCommunitySearch: EditText
    private lateinit var btnCommunitySearchClear: ImageButton
    private lateinit var plusMenuBackdrop: View
    private lateinit var cardExpPlusUpMenu: MaterialCardView
    private lateinit var btnPlusMenuIronSoul: View
    private lateinit var vPlusMenuIronSoulDivider: View
    private lateinit var btnPlusMenuPost: View
    private lateinit var btnPlusMenuStory: View
    private var isPlusUpMenuOpen: Boolean = false
    private val plusMenuBackCallback = object : androidx.activity.OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            closePlusUpMenu()
        }
    }
    private var currentUserIsStaffOrAdmin: Boolean = false
    private var headerCloudPhotoUrl: String = ""
    private var headerCloudBitMeUrl: String = ""
    private var headerCloudUseBitMe: Boolean = false
    private var headerCloudDisplayMode: String = ""
    private var myHeaderAvatarListener: ListenerRegistration? = null
    private var headerAvatarFlipJob: kotlinx.coroutines.Job? = null

    private var snapHelper: PagerSnapHelper? = null
    private var postsListener: ListenerRegistration? = null
    private var storiesListener: ListenerRegistration? = null
    private var friendshipsListener: ListenerRegistration? = null
    private var unreadChatsListener: ListenerRegistration? = null
    private var followersListener: ListenerRegistration? = null
    private var followingListener: ListenerRegistration? = null
    private var myArchivedStoriesListener: ListenerRegistration? = null
    private var myHighlightsListener: ListenerRegistration? = null
    private var myPostsListener: ListenerRegistration? = null
    private var firstPostAlertListener: ListenerRegistration? = null

    private var activeTab: String = "feed" // "feed" | "moments" | "mine"
    private var liveFirstPagePosts: List<ExperiencePost> = emptyList()
    private val olderPagedPosts: MutableList<ExperiencePost> = mutableListOf()
    private var lastMomentDocSnapshot: DocumentSnapshot? = null
    private var hasMoreCloudPosts: Boolean = false
    private var isLoadingMoreMoments: Boolean = false
    private var showMomentsLoadingFooter: Boolean = false
    private var hasTriggeredBottomSinceScrollAway: Boolean = false
    private var displayedMomentsPageCount: Int = 1
    private var displayedFeedItemCount: Int = 15
    private var lastMomentsLoadFinishedAt: Long = 0L
    private val momentsLoaderHandler = Handler(Looper.getMainLooper())
    private var pseudoLoaderRunnable: Runnable? = null

    private var momentsOverlaysVisible: Boolean = false
    private val momentsIdleHandler = Handler(Looper.getMainLooper())
    private var momentsIdleRunnable: Runnable? = null

    private var allPosts: List<ExperiencePost> = emptyList()
    private var allStories: List<ExperienceStory> = emptyList()
    private var acceptedFriendUids: Set<String> = emptySet()
    private var myFollowersCount: Int = 0
    private var myFollowingCount: Int = 0
    private var myOwnPosts: List<ExperiencePost> = emptyList()
    private var isFirstPostBellActive: Boolean = false
    private var pendingCreateMediaKind: String = "image"
    private var myArchivedStories: List<ExperienceStory> = emptyList()
    private var myExplicitHighlightDocs: List<ExperienceProfileHelper.ExplicitHighlightDoc> = emptyList()
    private var myHighlightItems: List<ExperienceProfileHelper.HighlightItem> = emptyList()
    private var isHighlightsExpanded: Boolean = false
    private var highlightRingAnimator: ObjectAnimator? = null
    private var highlightStarAnimator: ObjectAnimator? = null
    private var profileOrbitController: ExperienceProfileOrbitController? = null
    private val storyAuthorProfiles: MutableMap<String, UserProfile> = mutableMapOf()

    private var currentUserUid: String = ""
    private var currentUserName: String = "Mitglied"
    private var currentUserSaveName: String = "mitglied"
    private var currentUserPicUrl: String = ""
    private var currentFavStudio: String = ""

    private val selectedStoryMediaUris: MutableList<Uri> = mutableListOf()
    private var selectedStoryPreviewIndex: Int = 0
    private var activeStoryUiRefresh: (() -> Unit)? = null
    private var activeStoryHandler: Handler? = null
    private var activeBlurredRoot: View? = null
    private var activeCommentsListener: ListenerRegistration? = null

    private val storyMediaPickerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
            val data = result.data ?: return@registerForActivityResult
            val picked = mutableListOf<Uri>()
            val clipData = data.clipData
            if (clipData != null) {
                for (i in 0 until clipData.itemCount) {
                    clipData.getItemAt(i)?.uri?.let { picked.add(it) }
                }
            } else {
                data.data?.let { picked.add(it) }
            }
            if (picked.isEmpty()) return@registerForActivityResult
            var added = 0
            for (uri in picked) {
                if (selectedStoryMediaUris.none { it.toString() == uri.toString() }) {
                    selectedStoryMediaUris.add(uri)
                    added++
                }
            }
            if (added > 0) {
                selectedStoryPreviewIndex = selectedStoryMediaUris.lastIndex
            }
            activeStoryUiRefresh?.invoke()
        }

    private val postComposeLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
            if (isUiAlive() && activeTab == "mine") {
                renderFilteredPosts()
            }
        }

    private val postEditorLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            val data = result.data ?: return@registerForActivityResult
            val editedUri = data.getStringExtra("MEDIA_URI") ?: return@registerForActivityResult
            val editedMime = data.getStringExtra("MEDIA_MIME").orEmpty().ifBlank { "image/jpeg" }
            val mediaKind = data.getStringExtra("EXPERIENCE_MEDIA_KIND").orEmpty().ifBlank { pendingCreateMediaKind }
            val composeIntent = Intent(ctx, ExperiencePostComposeActivity::class.java).apply {
                putExtra("MEDIA_URI", editedUri)
                putExtra("MEDIA_MIME", editedMime)
                putExtra("EXPERIENCE_MEDIA_KIND", mediaKind)
                putExtra("AUTHOR_UID", currentUserUid)
                putExtra("AUTHOR_NAME", currentUserName)
                putExtra("DEFAULT_STUDIO", currentFavStudio)
            }
            postComposeLauncher.launch(composeIntent)
        }

    private val postMediaPickerLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            val pickedUri = result.data?.data ?: result.data?.clipData?.let { clip ->
                if (clip.itemCount > 0) clip.getItemAt(0)?.uri else null
            } ?: return@registerForActivityResult
            val editIntent = Intent(ctx, MediaPreviewActivity::class.java).apply {
                putExtra("MEDIA_URI", pickedUri.toString())
                putExtra("EXPERIENCE_MODE", true)
                putExtra("EXPERIENCE_MEDIA_KIND", pendingCreateMediaKind)
            }
            postEditorLauncher.launch(editIntent)
        }

    private lateinit var feedSingleAdapter: ExperienceFeedSingleAdapter
    private lateinit var momentMosaicAdapter: ExperienceMomentMosaicAdapter
    private lateinit var myGridAdapter: ExperienceProfileHelper.ExperienceProfileGridAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.fragment_community, container, false)
        experienceRootView = view

        val ctx = requireContext()

        rvFeed = view.findViewById(R.id.rvExperienceFeed)
        llStoriesBar = view.findViewById(R.id.llExperienceStoriesBar)
        vStoriesBottomDivider = view.findViewById(R.id.vExpStoriesBottomDivider)
        llOwnStory = view.findViewById(R.id.llExpOwnStory)
        cvOwnStoryRing = view.findViewById(R.id.cvExpOwnStoryRing)
        ivOwnStoryAvatar = view.findViewById(R.id.ivExpOwnStoryAvatar)
        hsvOtherStories = view.findViewById(R.id.hsvOtherStories)
        llOtherStories = view.findViewById(R.id.llOtherStories)
        tvNoStoriesAvailable = view.findViewById(R.id.tvNoStoriesAvailable)
        cardMyAreaHeader = view.findViewById(R.id.cardExpMyAreaHeader)
        llExpMySocialIcons = view.findViewById(R.id.llExpMySocialIcons)
        ivMyAvatar = view.findViewById(R.id.ivExpMyAvatar)
        tvMyDisplayName = view.findViewById(R.id.tvExpMyDisplayName)
        tvMyHandle = view.findViewById(R.id.tvExpMyHandle)
        llExpMyBioWrap = view.findViewById(R.id.llExpMyBioWrap)
        tvMyBio = view.findViewById(R.id.tvExpMyBio)
        tvMyBioMore = view.findViewById(R.id.tvExpMyBioMore)
        profileOrbitController = ExperienceProfileOrbitController(
            topBubble = tvMyDisplayName,
            bottomBubble = tvMyHandle,
            orbitRadiusXPx = 36f * resources.displayMetrics.density,
            orbitRadiusYPx = 38f * resources.displayMetrics.density
        )
        tvMyPostsCount = view.findViewById(R.id.tvExpMyPostsCount)
        tvMyPostsLabel = view.findViewById(R.id.tvExpMyPostsLabel)
        tvMyFollowersCount = view.findViewById(R.id.tvExpMyFollowersCount)
        tvMyFollowingCount = view.findViewById(R.id.tvExpMyFollowingCount)
        tvMyFriendsCount = view.findViewById(R.id.tvExpMyFriendsCount)
        tvMyFriendsLabel = view.findViewById(R.id.tvExpMyFriendsLabel)
        view.findViewById<View>(R.id.llExpMyFriendsStat).setOnClickListener {
            MenuHelper.showFriendsMenu(requireContext(), viewLifecycleOwner)
        }
        flExpMyBottomSwapSlot = view.findViewById(R.id.flExpMyBottomSwapSlot)
        llExpMyStatsRow = view.findViewById(R.id.llExpMyStatsRow)
        llExpMyHighlightsToggle = view.findViewById(R.id.llExpMyHighlightsToggle)
        ivExpHighlightsGlowRing = view.findViewById(R.id.ivExpHighlightsGlowRing)
        ivExpHighlightsStar = view.findViewById(R.id.ivExpHighlightsStar)
        ivExpMyHighlightsArrow = view.findViewById(R.id.ivExpMyHighlightsArrow)
        llExpMyHighlightsDrawer = view.findViewById(R.id.llExpMyHighlightsDrawer)
        hsvExpMyHighlights = view.findViewById(R.id.hsvExpMyHighlights)
        llExpMyHighlightsList = view.findViewById(R.id.llExpMyHighlightsList)
        llExpMyEmptyState = view.findViewById(R.id.llExpMyEmptyState)
        tvExpMyEmptyHeadline = view.findViewById(R.id.tvExpMyEmptyHeadline)
        llExpFirstPostBellToggle = view.findViewById(R.id.llExpFirstPostBellToggle)
        ivExpFirstPostBellIcon = view.findViewById(R.id.ivExpFirstPostBellIcon)
        tvExpFirstPostBellLabel = view.findViewById(R.id.tvExpFirstPostBellLabel)

        experienceLeftBar = view.findViewById(R.id.experienceLeftBar)
        btnExpLeftBarToggleEye = view.findViewById(R.id.btnExpLeftBarToggleEye)
        ivExpLeftBarEyeIcon = view.findViewById(R.id.ivExpLeftBarEyeIcon)
        isLeftBarHidden = false
        navExpFeed = view.findViewById(R.id.navExpFeed)
        ivNavExpFeed = view.findViewById(R.id.ivNavExpFeed)
        tvNavExpFeed = view.findViewById(R.id.tvNavExpFeed)
        navExpClips = view.findViewById(R.id.navExpClips)
        ivNavExpClips = view.findViewById(R.id.ivNavExpClips)
        tvNavExpClips = view.findViewById(R.id.tvNavExpClips)
        navExpCreate = view.findViewById(R.id.navExpCreate)
        navExpChats = view.findViewById(R.id.navExpChats)
        tvMessageCounter = view.findViewById(R.id.tvMessageCounter)
        navExpMine = view.findViewById(R.id.navExpMine)
        cvNavExpProfileRing = view.findViewById(R.id.cvNavExpProfileRing)
        ivNavExpProfilePic = view.findViewById(R.id.ivNavExpProfilePic)
        tvNavExpMine = view.findViewById(R.id.tvNavExpMine)

        cvCommunityHeaderProfile = view.findViewById(R.id.cvCommunityHeaderProfile)
        ivCommunityHeaderProfile = view.findViewById(R.id.ivCommunityHeaderProfile)
        tvCommunityHeaderInitials = view.findViewById(R.id.tvCommunityHeaderInitials)
        etCommunitySearch = view.findViewById(R.id.etCommunitySearch)
        btnCommunitySearchClear = view.findViewById(R.id.btnCommunitySearchClear)
        plusMenuBackdrop = view.findViewById(R.id.plusMenuBackdrop)
        cardExpPlusUpMenu = view.findViewById(R.id.cardExpPlusUpMenu)
        btnPlusMenuIronSoul = view.findViewById(R.id.btnPlusMenuIronSoul)
        vPlusMenuIronSoulDivider = view.findViewById(R.id.vPlusMenuIronSoulDivider)
        btnPlusMenuPost = view.findViewById(R.id.btnPlusMenuPost)
        btnPlusMenuStory = view.findViewById(R.id.btnPlusMenuStory)

        cvCommunityHeaderProfile.setOnClickListener {
            closePlusUpMenu()
            switchTab("mine")
        }

        etCommunitySearch.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                btnCommunitySearchClear.visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        etCommunitySearch.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                openCommunitySearch(etCommunitySearch.text?.toString().orEmpty().trim())
                true
            } else false
        }
        btnCommunitySearchClear.setOnClickListener {
            etCommunitySearch.setText("")
            btnCommunitySearchClear.visibility = View.GONE
        }

        view.findViewById<View>(R.id.navExpMap).setOnClickListener {
            closePlusUpMenu()
            startActivity(Intent(requireContext(), CommunityMapActivity::class.java))
        }
        view.findViewById<ImageButton>(R.id.btnExperienceSearch).setOnClickListener {
            closePlusUpMenu()
            openCommunitySearch(etCommunitySearch.text?.toString().orEmpty().trim())
        }
        llOwnStory.setOnClickListener {
            closePlusUpMenu()
            showStoryCreateBottomSheet()
        }
        llExpMyHighlightsToggle.setOnClickListener { toggleMyHighlightsExpanded() }
        llExpFirstPostBellToggle.setOnClickListener { toggleFirstPostBell() }

        btnExpLeftBarToggleEye.setOnClickListener {
            closePlusUpMenu()
            toggleLeftBarVisibility()
        }
        navExpFeed.setOnClickListener {
            closePlusUpMenu()
            switchTab("feed")
        }
        navExpClips.setOnClickListener {
            closePlusUpMenu()
            switchTab("moments")
        }
        navExpCreate.setOnClickListener { togglePlusUpMenu() }
        plusMenuBackdrop.setOnClickListener { closePlusUpMenu() }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, plusMenuBackCallback)
        btnPlusMenuIronSoul.setOnClickListener {
            closePlusUpMenu()
            if (currentUserIsStaffOrAdmin) {
                Toast.makeText(requireContext(), "Iron Soul ist nur für Mitglieder und Interessenten verfügbar.", Toast.LENGTH_SHORT).show()
            } else {
                startActivity(Intent(requireContext(), IronSoulActivity::class.java))
            }
        }
        btnPlusMenuPost.setOnClickListener {
            closePlusUpMenu()
            showCreateDialog(false)
        }
        btnPlusMenuStory.setOnClickListener {
            closePlusUpMenu()
            showStoryCreateBottomSheet()
        }
        navExpChats.setOnClickListener {
            closePlusUpMenu()
            startActivity(Intent(requireContext(), MessagesActivity::class.java))
        }
        navExpMine.setOnClickListener {
            closePlusUpMenu()
            switchTab("mine")
        }

        swipeContentLayout = view.findViewById(R.id.llExperienceContent)
        btnCommunitySwipeFeed = view.findViewById(R.id.btnCommunitySwipeFeed)
        btnCommunitySwipeMoments = view.findViewById(R.id.btnCommunitySwipeMoments)
        btnCommunitySwipeMine = view.findViewById(R.id.btnCommunitySwipeMine)
        flCommunitySwipeIndicatorTrack = view.findViewById(R.id.flCommunitySwipeIndicatorTrack)
        vCommunitySwipeIndicator = view.findViewById(R.id.vCommunitySwipeIndicator)

        btnCommunitySwipeFeed.setOnClickListener {
            closePlusUpMenu()
            switchTab("feed")
        }
        btnCommunitySwipeMoments.setOnClickListener {
            closePlusUpMenu()
            switchTab("moments")
        }
        btnCommunitySwipeMine.setOnClickListener {
            closePlusUpMenu()
            switchTab("mine")
        }

        flCommunitySwipeIndicatorTrack.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if ((right - left) != (oldRight - oldLeft)) {
                syncSwipeIndicatorPosition(animated = false)
            }
        }

        swipeContentLayout.swipeCallbacks = object : CommunitySwipeLayout.SwipeCallbacks {
            override fun canSwipeNext(): Boolean {
                val idx = communityTabsOrder.indexOf(activeTab)
                return idx in 0 until communityTabsOrder.lastIndex
            }

            override fun canSwipePrev(): Boolean {
                val idx = communityTabsOrder.indexOf(activeTab)
                return idx > 0
            }

            override fun onSwipeDrag(deltaX: Float, widthPx: Int) {
                if (!isUiAlive()) return
                if (isPlusUpMenuOpen) closePlusUpMenu()
                val idx = communityTabsOrder.indexOf(activeTab).coerceAtLeast(0)
                val atStart = idx == 0 && deltaX > 0f
                val atEnd = idx == communityTabsOrder.lastIndex && deltaX < 0f
                val dampedShift = if (atStart || atEnd) deltaX * 0.18f else deltaX * 0.35f
                rvFeed.animate().cancel()
                rvFeed.translationX = dampedShift
                if (cardMyAreaHeader.visibility == View.VISIBLE) {
                    cardMyAreaHeader.animate().cancel()
                    cardMyAreaHeader.translationX = dampedShift
                }
                val trackW = flCommunitySwipeIndicatorTrack.width
                if (trackW > 0) {
                    val segW = trackW / communityTabsOrder.size.toFloat()
                    val dragFraction = (-deltaX / widthPx.toFloat()).coerceIn(-1f, 1f)
                    val targetPos = (idx + dragFraction).coerceIn(0f, communityTabsOrder.lastIndex.toFloat())
                    vCommunitySwipeIndicator.animate().cancel()
                    vCommunitySwipeIndicator.translationX = targetPos * segW
                }
            }

            override fun onSwipeRelease(commitDir: Int) {
                if (!isUiAlive()) return
                val idx = communityTabsOrder.indexOf(activeTab).coerceAtLeast(0)
                val targetIdx = (idx + commitDir).coerceIn(0, communityTabsOrder.lastIndex)
                if (commitDir != 0 && targetIdx != idx) {
                    switchTab(communityTabsOrder[targetIdx], animateFromDir = commitDir)
                } else {
                    val dur = if (isReducedMotionEnabled()) 0L else 160L
                    rvFeed.animate().translationX(0f).setDuration(dur).setInterpolator(DecelerateInterpolator()).start()
                    if (cardMyAreaHeader.visibility == View.VISIBLE) {
                        cardMyAreaHeader.animate().translationX(0f).setDuration(dur).setInterpolator(DecelerateInterpolator()).start()
                    }
                    syncSwipeIndicatorPosition(animated = true)
                }
            }
        }

        myGridAdapter = ExperienceProfileHelper.ExperienceProfileGridAdapter(
            onPostClick = { post -> showMomentEnlargedPreview(post, "Mein Bereich") },
            onPostLongPress = { post -> showMomentEnlargedPreview(post, "Mein Bereich") }
        )
        feedSingleAdapter = ExperienceFeedSingleAdapter(
            onLike = { post -> handleMomentLike(post) },
            onComment = { post -> handleMomentComment(post) },
            onShare = { post -> handleMomentShare(post) },
            onMore = { post -> handleMomentMore(post) },
            onLongPress = { post -> showMomentEnlargedPreview(post, "Feed") },
            onAuthorClick = { uid, name -> openUserProfileFromExperience(uid, name) }
        )
        momentMosaicAdapter = ExperienceMomentMosaicAdapter(
            onSlotClick = { post, sizeLabel ->
                showMomentEnlargedPreview(post, sizeLabel)
            },
            onSlotLongPress = { post, sizeLabel ->
                showMomentEnlargedPreview(post, sizeLabel)
            },
            onOverlayComment = { post -> handleMomentComment(post) },
            onOverlayLike = { post -> handleMomentLike(post) },
            onOverlayShare = { post -> handleMomentShare(post) },
            onOverlayMore = { post -> handleMomentMore(post) },
            onOverlayAuthorClick = { uid, name -> openUserProfileFromExperience(uid, name) }
        )

        rvFeed.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (activeTab != "moments") return
                when (newState) {
                    RecyclerView.SCROLL_STATE_DRAGGING,
                    RecyclerView.SCROLL_STATE_SETTLING -> hideMomentsIdleOverlays(cancelTimer = true)
                    RecyclerView.SCROLL_STATE_IDLE -> scheduleMomentsIdleOverlay()
                }
            }

            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                val lm = recyclerView.layoutManager as? LinearLayoutManager ?: return
                if (activeTab == "moments") {
                    if (dy != 0) {
                        hideMomentsIdleOverlays(cancelTimer = true)
                    }
                    val total = momentMosaicAdapter.itemCount
                    if (total <= 0) return
                    val lastVisible = lm.findLastVisibleItemPosition()
                    if (lastVisible < total - 2) {
                        hasTriggeredBottomSinceScrollAway = false
                    }
                    val cooldownPassed = (System.currentTimeMillis() - lastMomentsLoadFinishedAt) > 350L
                    if (dy > 0 && lastVisible >= total - 1 && !isLoadingMoreMoments && !hasTriggeredBottomSinceScrollAway && cooldownPassed) {
                        hasTriggeredBottomSinceScrollAway = true
                        triggerMomentsNextBatchLoad()
                    }
                } else if (activeTab == "feed" && dy > 0) {
                    val total = feedSingleAdapter.itemCount
                    if (total > 0 && lm.findLastVisibleItemPosition() >= total - 2) {
                        displayedFeedItemCount += 15
                        renderFilteredPosts()
                    }
                }
            }
        })
        applyLayoutModeForTab()
        renderFilteredPosts()

        // Guest-Sperre & Cloud-Community-Hinweis aus bisherigem CommunityFragment beibehalten
        val cardCommunityNotice = view.findViewById<View>(R.id.cardCommunityNotice)
        val tvNoticeTitle = view.findViewById<TextView>(R.id.tvCommunityNoticeTitle)
        val tvNoticeText = view.findViewById<TextView>(R.id.tvCommunityNoticeText)
        viewLifecycleOwner.lifecycleScope.launch {
            CloudContentSyncManager.dashboardConfig.collectLatest { config ->
                if (!isUiAlive()) return@collectLatest
                if (config.communityNoticeActive && (config.communityNoticeTitle.isNotBlank() || config.communityNoticeText.isNotBlank())) {
                    cardCommunityNotice.visibility = View.VISIBLE
                    tvNoticeTitle.text = config.communityNoticeTitle.ifBlank { "Community-Hinweis" }
                    tvNoticeTitle.visibility = View.VISIBLE
                    tvNoticeText.text = config.communityNoticeText
                    tvNoticeText.visibility = if (config.communityNoticeText.isNotBlank()) View.VISIBLE else View.GONE
                } else {
                    cardCommunityNotice.visibility = View.GONE
                }
            }
        }

        val guestOverlay = view.findViewById<View>(R.id.guestOverlay)
        view.findViewById<View>(R.id.btnOverlayLogin).setOnClickListener {
            startActivity(Intent(requireContext(), JoinActivity::class.java))
        }

        observeCurrentUserProfile(guestOverlay)
        viewLifecycleOwner.lifecycleScope.launch {
            val fav = localDb.studioDao().getFavoriteStudio()
            if (!isUiAlive()) return@launch
            if (fav != null && fav.name.isNotBlank()) {
                currentFavStudio = fav.name
            }
            renderStoriesStrip()
            attachFirestoreListeners()
        }

        updateLeftBarUi()
        return view
    }

    private fun isUiAlive(): Boolean {
        val act = activity ?: return false
        return isAdded && view != null && !act.isFinishing && !act.isDestroyed
    }

    private fun openCommunitySearch(initialQuery: String = "") {
        hideMomentsIdleOverlays(cancelTimer = true)
        val frag = CommunitySearchFragment().apply {
            if (initialQuery.isNotBlank()) {
                arguments = Bundle().apply { putString("INITIAL_QUERY", initialQuery) }
            }
        }
        parentFragmentManager.beginTransaction()
            .setCustomAnimations(R.anim.slide_in_up, R.anim.no_animation, R.anim.no_animation, R.anim.slide_out_down)
            .add(R.id.fragment_container, frag)
            .addToBackStack("community_search")
            .commit()
    }

    private fun togglePlusUpMenu() {
        if (isPlusUpMenuOpen) closePlusUpMenu() else openPlusUpMenu()
    }

    private fun openPlusUpMenu() {
        isPlusUpMenuOpen = true
        plusMenuBackCallback.isEnabled = true
        val showIronSoul = !currentUserIsStaffOrAdmin
        btnPlusMenuIronSoul.visibility = if (showIronSoul) View.VISIBLE else View.GONE
        vPlusMenuIronSoulDivider.visibility = if (showIronSoul) View.VISIBLE else View.GONE
        plusMenuBackdrop.visibility = View.VISIBLE
        cardExpPlusUpMenu.visibility = View.VISIBLE
        cardExpPlusUpMenu.alpha = 0f
        cardExpPlusUpMenu.translationY = 18f
        cardExpPlusUpMenu.animate().alpha(1f).translationY(0f).setDuration(160).start()
    }

    private fun closePlusUpMenu() {
        if (!isPlusUpMenuOpen) return
        isPlusUpMenuOpen = false
        plusMenuBackCallback.isEnabled = false
        plusMenuBackdrop.visibility = View.GONE
        cardExpPlusUpMenu.visibility = View.GONE
    }

    private fun renderCommunityHeaderAvatar() {
        if (!isUiAlive() || !::ivCommunityHeaderProfile.isInitialized) return
        headerAvatarFlipJob?.cancel()
        val photoUrl = headerCloudPhotoUrl.ifBlank { currentUserPicUrl }.trim()
        val hasPhoto = photoUrl.isNotBlank() && photoUrl != "default"
        val bitMeUrl = headerCloudBitMeUrl.trim()
        val hasBitMe = bitMeUrl.isNotBlank()
        val mode = headerCloudDisplayMode.ifBlank { if (headerCloudUseBitMe && hasBitMe) "bitme" else "photo" }

        fun loadImg(url: String) {
            if (!isUiAlive()) return
            tvCommunityHeaderInitials.visibility = View.GONE
            ivCommunityHeaderProfile.visibility = View.VISIBLE
            Glide.with(this@CommunityFragment).load(url).circleCrop().into(ivCommunityHeaderProfile)
        }

        when {
            mode == "flip" && hasPhoto && hasBitMe -> {
                loadImg(photoUrl)
                headerAvatarFlipJob = viewLifecycleOwner.lifecycleScope.launch {
                    var showBitMe = false
                    while (true) {
                        kotlinx.coroutines.delay(4000L)
                        if (!isUiAlive()) break
                        showBitMe = !showBitMe
                        loadImg(if (showBitMe) bitMeUrl else photoUrl)
                    }
                }
            }
            mode == "bitme" && hasBitMe -> loadImg(bitMeUrl)
            hasPhoto -> loadImg(photoUrl)
            hasBitMe -> loadImg(bitMeUrl)
            else -> {
                ivCommunityHeaderProfile.visibility = View.GONE
                val initials = currentUserName.trim().split(" ").filter { it.isNotBlank() }
                    .take(2).joinToString("") { it.first().uppercase() }.ifBlank { "FK" }
                tvCommunityHeaderInitials.text = initials
                tvCommunityHeaderInitials.visibility = View.VISIBLE
            }
        }
    }

    private fun attachHeaderProfileSyncListener(uid: String) {
        myHeaderAvatarListener?.remove()
        if (uid.isBlank()) return
        myHeaderAvatarListener = firestore.collection("users").document(uid)
            .addSnapshotListener { snap, _ ->
                if (!isUiAlive() || snap == null || !snap.exists()) return@addSnapshotListener
                headerCloudPhotoUrl = snap.getString("profilePicUrl").orEmpty().trim()
                headerCloudBitMeUrl = snap.getString("bitMeImageUrl").orEmpty().trim()
                headerCloudUseBitMe = snap.getBoolean("useBitMeAvatar") == true
                headerCloudDisplayMode = snap.getString("profileDisplayMode").orEmpty().trim().lowercase(Locale.ROOT)
                val isSvc = snap.getBoolean("isServiceAccount") == true || uid.equals("kundenservice", ignoreCase = true)
                val isAdm = snap.getBoolean("isAdmin") == true
                val roles = (snap.get("rolesList") as? List<*>)?.map { it.toString().lowercase(Locale.ROOT) }.orEmpty()
                val roleStr = snap.getString("role").orEmpty().lowercase(Locale.ROOT)
                val staffRoles = setOf("admin", "super_admin", "studio_admin", "staff", "support", "trainer", "studioleitung", "empfang", "service", "mitarbeiter", "system")
                currentUserIsStaffOrAdmin = isSvc || isAdm || roleStr in staffRoles || roles.any { it in staffRoles }
                renderCommunityHeaderAvatar()
            }
    }

    private fun observeCurrentUserProfile(guestOverlay: View) {
        viewLifecycleOwner.lifecycleScope.launch {
            localDb.userDao().getCurrentUserFlow().collectLatest { user ->
                if (!isUiAlive()) return@collectLatest
                user?.let {
                    guestOverlay.visibility = if (it.isGuest) View.VISIBLE else View.GONE
                    val uidChanged = currentUserUid != it.uid
                    currentUserUid = it.uid
                    currentUserName = it.view_username.ifBlank { it.save_username.ifBlank { "Mitglied" } }
                    currentUserSaveName = it.save_username.ifBlank { currentUserName.lowercase(Locale.ROOT) }
                    currentUserPicUrl = it.profileImageUri.orEmpty()

                    tvMyDisplayName.text = currentUserName
                    tvMyHandle.text = "@$currentUserSaveName"
                    val prefBio = requireContext().getSharedPreferences("user_data", Context.MODE_PRIVATE)
                        .getString("steckbrief", "").orEmpty().trim()
                    val effectiveBio = it.bio?.trim().orEmpty().ifBlank { prefBio }
                    activity?.let { act ->
                        ExperienceProfileHelper.bindBioWithMorePreview(
                            activity = act,
                            rootToBlur = experienceRootView,
                            tvBio = tvMyBio,
                            tvMore = tvMyBioMore,
                            bioWrap = llExpMyBioWrap,
                            bioText = effectiveBio,
                            displayName = currentUserName,
                            handle = currentUserSaveName,
                            avatarUrl = currentUserPicUrl,
                            onSaveBio = if (it.isGuest) null else { newBio, onDone ->
                                val appAct = act as? androidx.appcompat.app.AppCompatActivity
                                if (appAct != null) {
                                    MenuHelper.saveUserBio(appAct, newBio) { ok, _ -> onDone(ok) }
                                } else {
                                    onDone(false)
                                }
                            }
                        )
                    }
                    ExperienceProfileHelper.bindSocialIconRail(
                        context = requireContext(),
                        container = llExpMySocialIcons,
                        instagram = it.instagram,
                        tiktok = it.tiktok,
                        xPlatform = it.xPlatform
                    )

                    UserUIHelper.loadProfileAvatarUrl(ivNavExpProfilePic, currentUserPicUrl, defaultPaddingDp = 4)
                    UserUIHelper.loadProfileAvatarUrl(ivMyAvatar, currentUserPicUrl, defaultPaddingDp = 14)
                    UserUIHelper.loadProfileAvatarUrl(ivOwnStoryAvatar, currentUserPicUrl, defaultPaddingDp = 10)
                    currentUserIsStaffOrAdmin = it.isAdmin || currentUserUid.equals("kundenservice", ignoreCase = true)
                    renderCommunityHeaderAvatar()
                    updateMyAreaStats()
                    if (uidChanged && currentUserUid.isNotBlank()) {
                        attachHeaderProfileSyncListener(currentUserUid)
                        attachFriendshipsListener(currentUserUid)
                        attachMessengerCounter(currentUserUid)
                        attachFollowListeners(currentUserUid)
                        attachHighlightsListeners(currentUserUid)
                        attachMyProfileExtrasListeners(currentUserUid)
                    }
                    updateMyEmptyStateUi()
                    renderStoriesStrip()
                    if (uidChanged && activeTab == "mine") {
                        renderFilteredPosts()
                    }
                }
            }
        }
    }

    private fun attachMessengerCounter(myUid: String) {
        unreadChatsListener?.remove()
        unreadChatsListener = firestore.collection("direct_chats")
            .whereArrayContains("uids", myUid)
            .addSnapshotListener { snapshot, _ ->
                if (!isUiAlive() || snapshot == null) return@addSnapshotListener
                val count = snapshot.documents.count { doc ->
                    val isReadByMe = doc.getBoolean("readBy_$myUid") ?: true
                    !isReadByMe
                }
                if (count > 0) {
                    tvMessageCounter.visibility = View.VISIBLE
                    tvMessageCounter.text = if (count > 9) "9+" else count.toString()
                } else {
                    tvMessageCounter.visibility = View.GONE
                }
            }
    }

    private fun attachFriendshipsListener(myUid: String) {
        friendshipsListener?.remove()
        friendshipsListener = firestore.collection("friendships")
            .whereArrayContains("uids", myUid)
            .whereEqualTo("status", "accepted")
            .addSnapshotListener { snap, _ ->
                if (!isUiAlive() || snap == null) return@addSnapshotListener
                val friendSet = mutableSetOf<String>()
                for (doc in snap.documents) {
                    val uids = (doc.get("uids") as? List<*>)?.mapNotNull { it?.toString()?.trim() } ?: continue
                    uids.firstOrNull { it.isNotBlank() && it != myUid }?.let { friendSet.add(it) }
                }
                acceptedFriendUids = friendSet
                updateMyAreaStats()
                renderStoriesStrip()
            }
    }

    private fun attachFollowListeners(myUid: String) {
        followersListener?.remove()
        followersListener = firestore.collection("experience_follows")
            .whereEqualTo("followingUid", myUid)
            .addSnapshotListener { snap, err ->
                if (!isUiAlive() || err != null || snap == null) return@addSnapshotListener
                myFollowersCount = snap.size()
                updateMyAreaStats()
            }
        followingListener?.remove()
        followingListener = firestore.collection("experience_follows")
            .whereEqualTo("followerUid", myUid)
            .addSnapshotListener { snap, err ->
                if (!isUiAlive() || err != null || snap == null) return@addSnapshotListener
                myFollowingCount = snap.size()
                updateMyAreaStats()
            }
    }

    private fun attachMyProfileExtrasListeners(myUid: String) {
        myPostsListener?.remove()
        myPostsListener = firestore.collection("experience_posts")
            .whereEqualTo("authorUid", myUid)
            .addSnapshotListener { snap, err ->
                if (!isUiAlive() || err != null || snap == null) return@addSnapshotListener
                myOwnPosts = snap.documents
                    .map { ExperienceProfileHelper.parsePost(it) }
                    .sortedByDescending { it.timestamp }
                updateMyAreaStats()
                if (activeTab == "mine") {
                    renderFilteredPosts()
                }
            }

        firstPostAlertListener?.remove()
        firstPostAlertListener = firestore.collection("experience_post_alerts")
            .document("${myUid}_${myUid}")
            .addSnapshotListener { snap, _ ->
                if (!isUiAlive()) return@addSnapshotListener
                isFirstPostBellActive = snap?.exists() == true && snap.getBoolean("active") == true
                updateMyEmptyStateUi()
            }
    }

    private fun toggleFirstPostBell() {
        val ctx = context ?: return
        if (currentUserUid.isBlank()) {
            Toast.makeText(ctx, "Profil wird noch geladen, bitte kurz warten.", Toast.LENGTH_SHORT).show()
            return
        }
        val nextActive = !isFirstPostBellActive
        isFirstPostBellActive = nextActive
        updateMyEmptyStateUi()

        val docId = "${currentUserUid}_${currentUserUid}"
        val payload = hashMapOf(
            "subscriberUid" to currentUserUid,
            "targetUid" to currentUserUid,
            "targetName" to currentUserName,
            "active" to nextActive,
            "updatedAt" to System.currentTimeMillis()
        )
        firestore.collection("experience_post_alerts")
            .document(docId)
            .set(payload)
            .addOnSuccessListener {
                val safeCtx = context ?: return@addOnSuccessListener
                val msg = if (nextActive) {
                    "Glocke aktiviert: Du erhältst beim ersten Beitrag eine Mitteilung."
                } else {
                    "Glocke deaktiviert."
                }
                Toast.makeText(safeCtx, msg, Toast.LENGTH_SHORT).show()
            }
    }

    private fun updateMyEmptyStateUi() {
        if (!isUiAlive()) return
        val cleanName = currentUserName.ifBlank { "Mitglied" }
        tvExpMyEmptyHeadline.text = "$cleanName hat noch keinen Beitrag gepostet."
        val density = resources.displayMetrics.density
        val selectedRed = resolveAttrColor(R.attr.selected_red, Color.parseColor("#CC0000"))
        val normalColor = resolveAttrColor(R.attr.text_primary, Color.WHITE)
        val tintColor = if (isFirstPostBellActive) selectedRed else normalColor

        ivExpFirstPostBellIcon.imageTintList = ColorStateList.valueOf(tintColor)
        tvExpFirstPostBellLabel.setTextColor(tintColor)
        tvExpFirstPostBellLabel.text = if (isFirstPostBellActive) "Benachrichtigung aktiv" else "Benachrichtigen"
        llExpFirstPostBellToggle.strokeColor = if (isFirstPostBellActive) selectedRed else Color.parseColor("#4D888888")
        llExpFirstPostBellToggle.strokeWidth = ((if (isFirstPostBellActive) 1.8f else 1.2f) * density).toInt().coerceAtLeast(1)
    }

    private fun attachHighlightsListeners(myUid: String) {
        myArchivedStoriesListener?.remove()
        myArchivedStoriesListener = firestore.collection("experience_stories")
            .whereEqualTo("authorUid", myUid)
            .addSnapshotListener { snap, err ->
                if (!isUiAlive() || err != null || snap == null) return@addSnapshotListener
                myArchivedStories = snap.documents
                    .map { ExperienceProfileHelper.parseStory(it) }
                    .sortedByDescending { it.timestamp }
                rebuildAndRenderMyHighlights()
            }

        myHighlightsListener?.remove()
        myHighlightsListener = firestore.collection("experience_highlights")
            .whereEqualTo("authorUid", myUid)
            .addSnapshotListener { snap, err ->
                if (!isUiAlive() || err != null || snap == null) return@addSnapshotListener
                myExplicitHighlightDocs = snap.documents.map { doc ->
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
                rebuildAndRenderMyHighlights()
            }
    }

    private fun rebuildAndRenderMyHighlights() {
        if (!isUiAlive()) return
        myHighlightItems = ExperienceProfileHelper.buildHighlightItems(myArchivedStories, myExplicitHighlightDocs)

        if (myHighlightItems.isEmpty()) {
            llExpMyStatsRow.animate().cancel()
            llExpMyHighlightsDrawer.animate().cancel()
            isHighlightsExpanded = false
            llExpMyHighlightsToggle.visibility = View.GONE
            llExpMyHighlightsDrawer.visibility = View.GONE
            llExpMyHighlightsDrawer.translationY = 0f
            llExpMyHighlightsDrawer.alpha = 1f
            llExpMyStatsRow.visibility = View.VISIBLE
            llExpMyStatsRow.translationY = 0f
            llExpMyStatsRow.alpha = 1f
            ivExpMyHighlightsArrow.rotation = 0f
            ivExpMyHighlightsArrow.imageTintList = ColorStateList.valueOf(
                resolveAttrColor(R.attr.text_primary, Color.WHITE)
            )
            llExpMyHighlightsList.removeAllViews()
            stopHighlightsButtonAnimation()
            return
        }

        llExpMyHighlightsToggle.visibility = View.VISIBLE
        llExpMyStatsRow.animate().cancel()
        llExpMyHighlightsDrawer.animate().cancel()
        llExpMyStatsRow.translationY = 0f
        llExpMyStatsRow.alpha = 1f
        llExpMyHighlightsDrawer.translationY = 0f
        llExpMyHighlightsDrawer.alpha = 1f
        hsvExpMyHighlights.translationY = 0f
        hsvExpMyHighlights.alpha = 1f
        llExpMyStatsRow.visibility = if (isHighlightsExpanded) View.GONE else View.VISIBLE
        llExpMyHighlightsDrawer.visibility = if (isHighlightsExpanded) View.VISIBLE else View.GONE
        ivExpMyHighlightsArrow.rotation = if (isHighlightsExpanded) 90f else 0f
        ivExpMyHighlightsArrow.imageTintList = ColorStateList.valueOf(
            if (isHighlightsExpanded) Color.parseColor("#FFB300")
            else resolveAttrColor(R.attr.text_primary, Color.WHITE)
        )

        llExpMyHighlightsList.removeAllViews()
        val ctx = context ?: return
        val inflater = LayoutInflater.from(ctx)
        for (item in myHighlightItems) {
            val cell = inflater.inflate(R.layout.item_experience_highlight, llExpMyHighlightsList, false)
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
                showStoryViewer(item.stories, null, isOwnStory = true, isFriend = false)
            }
            llExpMyHighlightsList.addView(cell)
        }

        syncHighlightsButtonAnimation()
    }

    private fun toggleMyHighlightsExpanded() {
        if (myHighlightItems.isEmpty() || !isUiAlive()) return
        val density = resources.displayMetrics.density
        val slotHeight = flExpMyBottomSwapSlot.height.takeIf { it > 0 }?.toFloat() ?: (74f * density)

        llExpMyStatsRow.animate().cancel()
        llExpMyHighlightsDrawer.animate().cancel()
        hsvExpMyHighlights.translationY = 0f
        hsvExpMyHighlights.alpha = 1f

        isHighlightsExpanded = !isHighlightsExpanded
        val targetRot = if (isHighlightsExpanded) 90f else 0f
        ivExpMyHighlightsArrow.animate()
            .rotation(targetRot)
            .setDuration(240L)
            .setInterpolator(DecelerateInterpolator())
            .start()
        ivExpMyHighlightsArrow.imageTintList = ColorStateList.valueOf(
            if (isHighlightsExpanded) Color.parseColor("#FFB300")
            else resolveAttrColor(R.attr.text_primary, Color.WHITE)
        )

        val interp = DecelerateInterpolator()
        if (isHighlightsExpanded) {
            llExpMyStatsRow.visibility = View.VISIBLE
            llExpMyStatsRow.animate()
                .translationY(slotHeight)
                .alpha(0f)
                .setDuration(260L)
                .setInterpolator(interp)
                .withEndAction {
                    if (isUiAlive() && isHighlightsExpanded) {
                        llExpMyStatsRow.visibility = View.GONE
                    }
                }
                .start()

            llExpMyHighlightsDrawer.visibility = View.VISIBLE
            llExpMyHighlightsDrawer.translationY = -slotHeight
            llExpMyHighlightsDrawer.alpha = 0f
            llExpMyHighlightsDrawer.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(260L)
                .setInterpolator(interp)
                .start()
        } else {
            llExpMyHighlightsDrawer.visibility = View.VISIBLE
            llExpMyHighlightsDrawer.animate()
                .translationY(-slotHeight)
                .alpha(0f)
                .setDuration(260L)
                .setInterpolator(interp)
                .withEndAction {
                    if (isUiAlive() && !isHighlightsExpanded) {
                        llExpMyHighlightsDrawer.visibility = View.GONE
                    }
                }
                .start()

            llExpMyStatsRow.visibility = View.VISIBLE
            llExpMyStatsRow.translationY = slotHeight
            llExpMyStatsRow.alpha = 0f
            llExpMyStatsRow.animate()
                .translationY(0f)
                .alpha(1f)
                .setDuration(260L)
                .setInterpolator(interp)
                .start()
        }
    }

    private fun syncHighlightsButtonAnimation() {
        val shouldAnimate = isUiAlive() &&
            activeTab == "mine" &&
            myHighlightItems.isNotEmpty()
        if (!shouldAnimate) {
            stopHighlightsButtonAnimation()
            return
        }
        if (highlightRingAnimator == null) {
            highlightRingAnimator = ObjectAnimator.ofFloat(ivExpHighlightsGlowRing, View.ROTATION, 0f, 360f).apply {
                duration = 7000L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
            }
        }
        if (highlightRingAnimator?.isRunning != true) {
            highlightRingAnimator?.start()
        }

        if (highlightStarAnimator == null) {
            highlightStarAnimator = ObjectAnimator.ofPropertyValuesHolder(
                ivExpHighlightsStar,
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
        if (highlightStarAnimator?.isRunning != true) {
            highlightStarAnimator?.start()
        }
    }

    private fun stopHighlightsButtonAnimation() {
        highlightRingAnimator?.cancel()
        highlightRingAnimator = null
        if (::ivExpHighlightsGlowRing.isInitialized) {
            ivExpHighlightsGlowRing.rotation = 0f
        }

        highlightStarAnimator?.cancel()
        highlightStarAnimator = null
        if (::ivExpHighlightsStar.isInitialized) {
            ivExpHighlightsStar.scaleX = 1f
            ivExpHighlightsStar.scaleY = 1f
            ivExpHighlightsStar.alpha = 1f
        }
    }

    private fun isReducedMotionEnabled(): Boolean {
        val ctx = context ?: return false
        return try {
            android.provider.Settings.Global.getFloat(
                ctx.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        } catch (_: Throwable) {
            false
        }
    }

    private fun switchTab(tab: String, animateFromDir: Int = 0) {
        if (activeTab == tab || !isUiAlive()) {
            rvFeed.translationX = 0f
            cardMyAreaHeader.translationX = 0f
            syncSwipeIndicatorPosition(animated = true)
            return
        }
        val oldIdx = communityTabsOrder.indexOf(activeTab).coerceAtLeast(0)
        val newIdx = communityTabsOrder.indexOf(tab).coerceAtLeast(0)
        val dir = if (animateFromDir != 0) animateFromDir else (newIdx - oldIdx).coerceIn(-1, 1)

        hideMomentsIdleOverlays(cancelTimer = true)
        activeTab = tab
        applyLayoutModeForTab()
        updateLeftBarUi(pulseActiveNav = true)
        renderFilteredPosts()

        if (!isReducedMotionEnabled() && dir != 0) {
            val offsetPx = (resources.displayMetrics.widthPixels * 0.18f) * dir
            rvFeed.animate().cancel()
            rvFeed.translationX = offsetPx
            rvFeed.alpha = 0.72f
            rvFeed.animate()
                .translationX(0f)
                .alpha(1f)
                .setDuration(190L)
                .setInterpolator(DecelerateInterpolator())
                .start()
            if (cardMyAreaHeader.visibility == View.VISIBLE) {
                cardMyAreaHeader.animate().cancel()
                cardMyAreaHeader.translationX = offsetPx
                cardMyAreaHeader.alpha = 0.72f
                cardMyAreaHeader.animate()
                    .translationX(0f)
                    .alpha(1f)
                    .setDuration(190L)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
            } else {
                cardMyAreaHeader.translationX = 0f
                cardMyAreaHeader.alpha = 1f
            }
        } else {
            rvFeed.translationX = 0f
            rvFeed.alpha = 1f
            cardMyAreaHeader.translationX = 0f
            cardMyAreaHeader.alpha = 1f
        }

        if (activeTab == "moments") {
            scheduleMomentsIdleOverlay()
        }
    }

    private fun syncSwipeIndicatorPosition(animated: Boolean) {
        if (!isUiAlive() || !::flCommunitySwipeIndicatorTrack.isInitialized) return
        val trackW = flCommunitySwipeIndicatorTrack.width
        if (trackW <= 0) {
            flCommunitySwipeIndicatorTrack.post { syncSwipeIndicatorPosition(animated = false) }
            return
        }
        val segW = trackW / communityTabsOrder.size
        val lp = vCommunitySwipeIndicator.layoutParams
        if (lp.width != segW) {
            lp.width = segW
            vCommunitySwipeIndicator.layoutParams = lp
        }
        val idx = communityTabsOrder.indexOf(activeTab).coerceAtLeast(0)
        val targetX = idx * segW.toFloat()
        vCommunitySwipeIndicator.animate().cancel()
        if (animated && !isReducedMotionEnabled()) {
            vCommunitySwipeIndicator.animate()
                .translationX(targetX)
                .setDuration(180L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        } else {
            vCommunitySwipeIndicator.translationX = targetX
        }
    }

    private fun pulseNavItem(target: View) {
        if (isReducedMotionEnabled()) return
        target.animate().cancel()
        target.animate()
            .scaleX(1.12f)
            .scaleY(1.12f)
            .setDuration(90L)
            .withEndAction {
                if (isUiAlive()) {
                    target.animate().scaleX(1f).scaleY(1f).setDuration(110L).start()
                }
            }
            .start()
    }

    private fun applyLayoutModeForTab() {
        val ctx = context ?: return
        val density = resources.displayMetrics.density
        when (activeTab) {
            "feed" -> {
                if (rvFeed.layoutManager !is LinearLayoutManager || rvFeed.layoutManager is GridLayoutManager) {
                    rvFeed.layoutManager = LinearLayoutManager(ctx)
                }
                if (rvFeed.adapter !== feedSingleAdapter) {
                    rvFeed.adapter = feedSingleAdapter
                }
                rvFeed.setPadding(0, 0, 0, 0)
                if (snapHelper == null) snapHelper = PagerSnapHelper()
                snapHelper?.attachToRecyclerView(rvFeed)
            }
            "moments" -> {
                snapHelper?.attachToRecyclerView(null)
                if (rvFeed.layoutManager !is LinearLayoutManager || rvFeed.layoutManager is GridLayoutManager) {
                    rvFeed.layoutManager = LinearLayoutManager(ctx)
                }
                if (rvFeed.adapter !== momentMosaicAdapter) {
                    rvFeed.adapter = momentMosaicAdapter
                }
                val hPad = (10 * density).toInt()
                val topPad = (4 * density).toInt()
                val bottomPad = (16 * density).toInt()
                rvFeed.setPadding(hPad, topPad, hPad, bottomPad)
            }
            else -> {
                snapHelper?.attachToRecyclerView(null)
                val glm = rvFeed.layoutManager as? GridLayoutManager
                if (glm == null || glm.spanCount != 3) {
                    rvFeed.layoutManager = GridLayoutManager(ctx, 3)
                }
                if (rvFeed.adapter !== myGridAdapter) {
                    rvFeed.adapter = myGridAdapter
                }
                val hPad = (6 * density).toInt()
                val topPad = (8 * density).toInt()
                rvFeed.setPadding(hPad, topPad, hPad, (16 * density).toInt())
            }
        }
    }

    private fun resolveAttrColor(attrRes: Int, fallback: Int): Int {
        val ctx = context ?: return fallback
        return ExperienceProfileHelper.resolveAttrColor(ctx, attrRes, fallback)
    }

    private fun animateStartMargin(target: View?, toDp: Float, durationMs: Long = 200L) {
        val v = target ?: return
        val lp = v.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val targetPx = (toDp * resources.displayMetrics.density).toInt()
        val startPx = lp.marginStart
        if (startPx == targetPx) return
        android.animation.ValueAnimator.ofInt(startPx, targetPx).apply {
            duration = durationMs
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                val curLp = v.layoutParams as? ViewGroup.MarginLayoutParams ?: return@addUpdateListener
                curLp.marginStart = anim.animatedValue as Int
                v.layoutParams = curLp
            }
            start()
        }
    }

    private fun toggleLeftBarVisibility() {
        if (!isUiAlive()) return
        val density = resources.displayMetrics.density
        val searchBar = view?.findViewById<View>(R.id.llCommunitySearchBar)
        val contentArea = view?.findViewById<View>(R.id.llExperienceContent)
        isLeftBarHidden = !isLeftBarHidden
        experienceLeftBar.animate().cancel()
        if (isLeftBarHidden) {
            experienceLeftBar.isClickable = false
            ivExpLeftBarEyeIcon.setImageResource(R.drawable.ic_eye_hidden)
            animateStartMargin(searchBar, 0f, 180L)
            animateStartMargin(contentArea, 0f, 180L)
            experienceLeftBar.animate()
                .translationX(-24f * density)
                .alpha(0f)
                .setDuration(180L)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction {
                    if (isUiAlive() && isLeftBarHidden) {
                        experienceLeftBar.visibility = View.INVISIBLE
                    }
                }
                .start()
        } else {
            experienceLeftBar.visibility = View.VISIBLE
            experienceLeftBar.isClickable = true
            ivExpLeftBarEyeIcon.setImageResource(R.drawable.ic_eye_visible)
            animateStartMargin(searchBar, 58f, 200L)
            animateStartMargin(contentArea, 68f, 200L)
            experienceLeftBar.translationX = -24f * density
            experienceLeftBar.alpha = 0f
            experienceLeftBar.animate()
                .translationX(0f)
                .alpha(1f)
                .setDuration(200L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
    }

    private fun updateLeftBarUi(pulseActiveNav: Boolean = false) {
        if (!isUiAlive()) return
        val selectedColor = resolveAttrColor(R.attr.selected_red, Color.parseColor("#CC0000"))
        val primaryColor = resolveAttrColor(R.attr.text_primary, Color.WHITE)
        val unselectedColor = resolveAttrColor(R.attr.text_secondary, Color.GRAY)
        val density = resources.displayMetrics.density

        val feedActive = (activeTab == "feed")
        val feedColor = if (feedActive) selectedColor else unselectedColor
        ivNavExpFeed.setColorFilter(feedColor)
        tvNavExpFeed.setTextColor(feedColor)

        val momentsActive = (activeTab == "moments")
        val momentsColor = if (momentsActive) selectedColor else unselectedColor
        ivNavExpClips.setColorFilter(momentsColor)
        tvNavExpClips.setTextColor(momentsColor)

        val mineActive = (activeTab == "mine")
        tvNavExpMine.setTextColor(if (mineActive) selectedColor else unselectedColor)
        cvNavExpProfileRing.strokeColor = if (mineActive) selectedColor else unselectedColor
        cvNavExpProfileRing.strokeWidth = ((if (mineActive) 2f else 1.5f) * density).toInt().coerceAtLeast(1)

        if (::btnCommunitySwipeFeed.isInitialized) {
            btnCommunitySwipeFeed.setTextColor(if (feedActive) primaryColor else unselectedColor)
            btnCommunitySwipeFeed.setTypeface(null, if (feedActive) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
            btnCommunitySwipeFeed.isSelected = feedActive

            btnCommunitySwipeMoments.setTextColor(if (momentsActive) primaryColor else unselectedColor)
            btnCommunitySwipeMoments.setTypeface(null, if (momentsActive) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
            btnCommunitySwipeMoments.isSelected = momentsActive

            btnCommunitySwipeMine.setTextColor(if (mineActive) primaryColor else unselectedColor)
            btnCommunitySwipeMine.setTypeface(null, if (mineActive) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
            btnCommunitySwipeMine.isSelected = mineActive

            syncSwipeIndicatorPosition(animated = pulseActiveNav)
        }

        if (pulseActiveNav && !isLeftBarHidden) {
            val activeNavView = when (activeTab) {
                "feed" -> navExpFeed
                "moments" -> navExpClips
                else -> navExpMine
            }
            pulseNavItem(activeNavView)
        }

        // Mittelbereich umschalten: Feed & Moments zeigen Stories (eigener Story-Kreis auf Community-Höhe + Liste darunter), Mein Bereich zeigt persönlichen Kopfbereich
        val showStories = (activeTab == "feed" || activeTab == "moments")
        llOwnStory.visibility = if (showStories) View.VISIBLE else View.GONE
        llStoriesBar.visibility = if (showStories) View.VISIBLE else View.GONE
        vStoriesBottomDivider.visibility = if (showStories) View.VISIBLE else View.GONE
        cardMyAreaHeader.visibility = if (activeTab == "mine") View.VISIBLE else View.GONE
        if (activeTab == "mine") {
            updateMyAreaStats()
        }
        syncHighlightsButtonAnimation()
        syncProfileOrbitAnimation()
    }

    private fun syncProfileOrbitAnimation() {
        val shouldRun = isUiAlive() && activeTab == "mine"
        if (shouldRun) {
            profileOrbitController?.start()
        } else {
            profileOrbitController?.stop()
        }
    }

    private fun openUserProfileFromExperience(uid: String, displayName: String) {
        val cleanUid = uid.trim()
        if (cleanUid.isBlank()) return
        if (cleanUid == currentUserUid) {
            switchTab("mine")
            return
        }
        val ctx = context ?: return
        ExperienceProfileHelper.openProfile(
            context = ctx,
            uid = cleanUid,
            displayName = displayName,
            cachedProfile = storyAuthorProfiles[cleanUid]
        )
    }

    private fun updateMyAreaStats() {
        if (!isUiAlive()) return
        val myPostCount = if (currentUserUid.isNotBlank()) myOwnPosts.size else 0
        tvMyPostsCount.text = myPostCount.toString()
        tvMyPostsLabel.text = if (myPostCount == 1) "Beitrag" else "Beiträge"
        tvMyFollowersCount.text = myFollowersCount.toString()
        tvMyFollowingCount.text = myFollowingCount.toString()
        val myFriendsCount = if (currentUserUid.isNotBlank()) {
            acceptedFriendUids.count { !it.equals("kundenservice", ignoreCase = true) }
        } else 0
        tvMyFriendsCount.text = myFriendsCount.toString()
        tvMyFriendsLabel.text = if (myFriendsCount == 1) "Freund" else "Freunde"
    }

    private fun attachFirestoreListeners() {
        postsListener?.remove()
        postsListener = firestore.collection("experience_posts")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(15)
            .addSnapshotListener { snap, _ ->
                if (!isUiAlive() || snap == null) return@addSnapshotListener
                liveFirstPagePosts = snap.documents.map { ExperienceProfileHelper.parsePost(it) }
                if (olderPagedPosts.isEmpty()) {
                    lastMomentDocSnapshot = snap.documents.lastOrNull()
                    hasMoreCloudPosts = snap.documents.size >= 15
                }
                allPosts = (liveFirstPagePosts + olderPagedPosts).distinctBy { it.id }
                updateMyAreaStats()
                renderFilteredPosts()

                val missingPostUids = allPosts
                    .map { it.authorUid }
                    .filter { it.isNotBlank() && !storyAuthorProfiles.containsKey(it) }
                    .distinct()
                if (missingPostUids.isNotEmpty() && isAdded) {
                    viewLifecycleOwner.lifecycleScope.launch {
                        val fetched = UserUIHelper.fetchUsersByUids(firestore, missingPostUids)
                        if (fetched.isNotEmpty()) {
                            storyAuthorProfiles.putAll(fetched)
                            if (isUiAlive()) {
                                renderFilteredPosts()
                            }
                        }
                    }
                }
            }

        storiesListener?.remove()
        storiesListener = firestore.collection("experience_stories")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(60)
            .addSnapshotListener { snap, _ ->
                if (!isUiAlive() || snap == null) return@addSnapshotListener
                val now = System.currentTimeMillis()
                allStories = snap.documents.mapNotNull { doc ->
                    val story = ExperienceProfileHelper.parseStory(doc)
                    if (story.effectiveExpiresAt() <= now) return@mapNotNull null
                    story
                }
                updateMyAreaStats()
                renderStoriesStrip()

                val missingUids = allStories
                    .map { it.authorUid }
                    .filter { it.isNotBlank() && !storyAuthorProfiles.containsKey(it) }
                    .distinct()
                if (missingUids.isNotEmpty() && isAdded) {
                    viewLifecycleOwner.lifecycleScope.launch {
                        val fetched = UserUIHelper.fetchUsersByUids(firestore, missingUids)
                        if (fetched.isNotEmpty()) {
                            storyAuthorProfiles.putAll(fetched)
                            if (isUiAlive()) {
                                renderStoriesStrip()
                            }
                        }
                    }
                }
            }
    }

    private fun renderFilteredPosts() {
        if (!isUiAlive()) return
        when (activeTab) {
            "feed" -> {
                llExpMyEmptyState.visibility = View.GONE
                rvFeed.visibility = View.VISIBLE
                val feedPosts = allPosts.filter {
                    it.type == "video_feed" || it.type == "clips" || it.mediaType == "video"
                }
                val targetFeedCount = maxOf(displayedFeedItemCount, feedPosts.size)
                val feedSlots = mutableListOf<ExperiencePost?>()
                feedSlots.addAll(feedPosts)
                while (feedSlots.size < targetFeedCount) {
                    if (!hasMoreCloudPosts && feedPosts.size >= 15) {
                        feedSlots.add(feedPosts[feedSlots.size % feedPosts.size])
                    } else {
                        feedSlots.add(null)
                    }
                }
                feedSingleAdapter.submitSlots(feedSlots, currentUserUid, storyAuthorProfiles)
            }
            "moments" -> {
                llExpMyEmptyState.visibility = View.GONE
                rvFeed.visibility = View.VISIBLE
                val momentPosts = allPosts
                val targetSlots = maxOf(displayedMomentsPageCount.coerceAtLeast(1) * 15, momentPosts.size)
                val slots = mutableListOf<ExperiencePost?>()
                slots.addAll(momentPosts)
                while (slots.size < targetSlots) {
                    if (!hasMoreCloudPosts && momentPosts.size >= 15) {
                        slots.add(momentPosts[slots.size % momentPosts.size])
                    } else {
                        slots.add(null)
                    }
                }
                val blocks = buildMosaicRowBlocks(slots, showMomentsLoadingFooter)
                momentMosaicAdapter.submitBlocks(blocks, momentsOverlaysVisible, currentUserUid, storyAuthorProfiles)
            }
            else -> {
                if (myOwnPosts.isEmpty()) {
                    updateMyEmptyStateUi()
                    llExpMyEmptyState.visibility = View.VISIBLE
                    rvFeed.visibility = View.GONE
                    myGridAdapter.submitPosts(emptyList())
                } else {
                    llExpMyEmptyState.visibility = View.GONE
                    rvFeed.visibility = View.VISIBLE
                    myGridAdapter.submitPosts(myOwnPosts)
                }
            }
        }
    }

    private fun handleMomentComment(post: ExperiencePost?) {
        val ctx = context ?: return
        if (post == null || post.id.isBlank()) {
            Toast.makeText(ctx, "Kommentare sind verfügbar, sobald ein Ergebnis geladen ist.", Toast.LENGTH_SHORT).show()
        } else {
            showMomentCommentsBottomSheet(post)
        }
    }

    private fun handleMomentLike(post: ExperiencePost?): ExperiencePost? {
        val ctx = context ?: return post
        if (post == null || post.id.isBlank()) {
            Toast.makeText(ctx, "Liken ist verfügbar, sobald ein Ergebnis geladen ist.", Toast.LENGTH_SHORT).show()
            return post
        }
        if (currentUserUid.isBlank()) {
            Toast.makeText(ctx, "Profil wird noch geladen, bitte kurz warten.", Toast.LENGTH_SHORT).show()
            return post
        }
        toggleLike(post)
        val alreadyLiked = post.likedBy.contains(currentUserUid)
        val nextLiked = if (alreadyLiked) post.likedBy - currentUserUid else post.likedBy + currentUserUid
        val nextCount = (post.likesCount + if (alreadyLiked) -1L else 1L).coerceAtLeast(0L)
        return post.copy(likedBy = nextLiked, likesCount = nextCount)
    }

    private fun handleMomentShare(post: ExperiencePost?) {
        val ctx = context ?: return
        if (post == null) {
            Toast.makeText(ctx, "Weiterleiten ist verfügbar, sobald ein Ergebnis geladen ist.", Toast.LENGTH_SHORT).show()
            return
        }
        ExperienceProfileHelper.sharePost(ctx, post)
    }

    private fun handleMomentMore(post: ExperiencePost?) {
        showMomentOptionsBottomSheet(post)
    }

    private val mosaicCardIds = intArrayOf(
        R.id.cardMoment3x3,
        R.id.cardMoment2x2Left,
        R.id.cardMoment2x2TopRight,
        R.id.cardMoment2x2BottomRight,
        R.id.cardMoment1x1Left,
        R.id.cardMoment1x1Center,
        R.id.cardMoment1x1Right
    )

    private fun collectVisibleMomentCellCards(): List<View> {
        val result = mutableListOf<View>()
        if (!::rvFeed.isInitialized) return result
        for (i in 0 until rvFeed.childCount) {
            val row = rvFeed.getChildAt(i) ?: continue
            for (cardId in mosaicCardIds) {
                row.findViewById<View>(cardId)?.let { result.add(it) }
            }
        }
        return result
    }

    private fun scheduleMomentsIdleOverlay() {
        momentsIdleRunnable?.let { momentsIdleHandler.removeCallbacks(it) }
        if (!isUiAlive() || activeTab != "moments") return
        val r = Runnable {
            if (!isUiAlive() || activeTab != "moments") return@Runnable
            if (momentsOverlaysVisible) return@Runnable
            momentsOverlaysVisible = true
            momentMosaicAdapter.updateOverlaysFlagOnly(true)
            for (card in collectVisibleMomentCellCards()) {
                val topOverlay = card.findViewById<View>(R.id.llMomentCellTopOverlay)
                val bottomOverlay = card.findViewById<View>(R.id.llMomentCellBottomOverlay)
                val staticAuthor = card.findViewById<View>(R.id.tvMomentCellAuthor)
                staticAuthor?.visibility = View.GONE

                topOverlay?.let { top ->
                    top.animate().cancel()
                    top.visibility = View.VISIBLE
                    top.measure(
                        View.MeasureSpec.makeMeasureSpec(card.width.coerceAtLeast(1), View.MeasureSpec.AT_MOST),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                    )
                    val shift = top.measuredHeight.coerceAtLeast(24).toFloat()
                    top.translationY = -shift
                    top.alpha = 0f
                    top.animate()
                        .translationY(0f)
                        .alpha(1f)
                        .setDuration(220L)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
                bottomOverlay?.let { bottom ->
                    bottom.animate().cancel()
                    bottom.visibility = View.VISIBLE
                    bottom.measure(
                        View.MeasureSpec.makeMeasureSpec(card.width.coerceAtLeast(1), View.MeasureSpec.AT_MOST),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                    )
                    val shift = bottom.measuredHeight.coerceAtLeast(24).toFloat()
                    bottom.translationY = shift
                    bottom.alpha = 0f
                    bottom.animate()
                        .translationY(0f)
                        .alpha(1f)
                        .setDuration(220L)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
            }
        }
        momentsIdleRunnable = r
        momentsIdleHandler.postDelayed(r, 3000L)
    }

    private fun hideMomentsIdleOverlays(cancelTimer: Boolean) {
        if (cancelTimer) {
            momentsIdleRunnable?.let { momentsIdleHandler.removeCallbacks(it) }
            momentsIdleRunnable = null
        }
        if (!momentsOverlaysVisible) return
        momentsOverlaysVisible = false
        if (::momentMosaicAdapter.isInitialized) {
            momentMosaicAdapter.updateOverlaysFlagOnly(false)
        }
        for (card in collectVisibleMomentCellCards()) {
            val topOverlay = card.findViewById<View>(R.id.llMomentCellTopOverlay)
            val bottomOverlay = card.findViewById<View>(R.id.llMomentCellBottomOverlay)
            val staticAuthor = card.findViewById<View>(R.id.tvMomentCellAuthor)

            topOverlay?.let { top ->
                top.animate().cancel()
                val shift = top.height.coerceAtLeast(24).toFloat()
                top.animate()
                    .translationY(-shift)
                    .alpha(0f)
                    .setDuration(150L)
                    .withEndAction {
                        top.visibility = View.GONE
                        top.translationY = 0f
                        top.alpha = 1f
                    }
                    .start()
            }
            bottomOverlay?.let { bottom ->
                bottom.animate().cancel()
                val shift = bottom.height.coerceAtLeast(24).toFloat()
                bottom.animate()
                    .translationY(shift)
                    .alpha(0f)
                    .setDuration(150L)
                    .withEndAction {
                        bottom.visibility = View.GONE
                        bottom.translationY = 0f
                        bottom.alpha = 1f
                    }
                    .start()
            }
            if (staticAuthor != null && staticAuthor.tag == true) {
                staticAuthor.visibility = View.VISIBLE
            }
        }
    }

    private fun buildMosaicRowBlocks(
        slots: List<ExperiencePost?>,
        includeLoadingFooter: Boolean
    ): List<MomentRowBlock> {
        val blocks = mutableListOf<MomentRowBlock>()
        for (chunk in slots.chunked(15)) {
            val count = chunk.size
            if (count > 0) blocks.add(MomentRowBlock.Full3x3(chunk[0]))
            if (count > 1) blocks.add(MomentRowBlock.Row1x1Triple(chunk.getOrNull(1), chunk.getOrNull(2), chunk.getOrNull(3)))
            if (count > 4) blocks.add(MomentRowBlock.Mosaic2x2Left(chunk.getOrNull(4), chunk.getOrNull(5), chunk.getOrNull(6)))
            if (count > 7) blocks.add(MomentRowBlock.Full3x3(chunk[7]))
            if (count > 8) blocks.add(MomentRowBlock.Mosaic2x2Left(chunk.getOrNull(8), chunk.getOrNull(9), chunk.getOrNull(10)))
            if (count > 11) blocks.add(MomentRowBlock.Full3x3(chunk[11]))
            if (count > 12) blocks.add(MomentRowBlock.Row1x1Triple(chunk.getOrNull(12), chunk.getOrNull(13), chunk.getOrNull(14)))
        }
        if (includeLoadingFooter) {
            blocks.add(MomentRowBlock.LoadingFooter)
        }
        return blocks
    }

    private fun triggerMomentsNextBatchLoad() {
        if (isLoadingMoreMoments || !isUiAlive()) return
        isLoadingMoreMoments = true
        showMomentsLoadingFooter = true
        renderFilteredPosts()
        rvFeed.post {
            if (!isUiAlive()) return@post
            val lastIdx = momentMosaicAdapter.itemCount - 1
            if (activeTab == "moments" && lastIdx >= 0) {
                rvFeed.smoothScrollToPosition(lastIdx)
            }
        }

        val snapCursor = lastMomentDocSnapshot
        if (hasMoreCloudPosts && snapCursor != null) {
            firestore.collection("experience_posts")
                .orderBy("timestamp", Query.Direction.DESCENDING)
                .startAfter(snapCursor)
                .limit(15)
                .get()
                .addOnSuccessListener { snap ->
                    if (!isUiAlive()) return@addOnSuccessListener
                    val nextDocs = snap.documents
                    val parsedNext = nextDocs.map { ExperienceProfileHelper.parsePost(it) }
                    val existingIds = (liveFirstPagePosts + olderPagedPosts).map { it.id }.toSet()
                    val added = parsedNext.filter { it.id.isNotBlank() && it.id !in existingIds }
                    olderPagedPosts.addAll(added)
                    lastMomentDocSnapshot = nextDocs.lastOrNull() ?: snapCursor
                    hasMoreCloudPosts = nextDocs.size >= 15
                    allPosts = (liveFirstPagePosts + olderPagedPosts).distinctBy { it.id }

                    isLoadingMoreMoments = false
                    showMomentsLoadingFooter = false
                    displayedMomentsPageCount++
                    lastMomentsLoadFinishedAt = System.currentTimeMillis()
                    hasTriggeredBottomSinceScrollAway = false
                    updateMyAreaStats()
                    renderFilteredPosts()
                }
                .addOnFailureListener {
                    if (!isUiAlive()) return@addOnFailureListener
                    isLoadingMoreMoments = false
                    showMomentsLoadingFooter = false
                    lastMomentsLoadFinishedAt = System.currentTimeMillis()
                    renderFilteredPosts()
                }
        } else {
            pseudoLoaderRunnable?.let { momentsLoaderHandler.removeCallbacks(it) }
            val r = Runnable {
                if (!isUiAlive()) return@Runnable
                displayedMomentsPageCount++
                lastMomentsLoadFinishedAt = System.currentTimeMillis()
                isLoadingMoreMoments = false
                showMomentsLoadingFooter = false
                hasTriggeredBottomSinceScrollAway = false
                renderFilteredPosts()
            }
            pseudoLoaderRunnable = r
            momentsLoaderHandler.postDelayed(r, 120L)
        }
    }

    private fun applyBackgroundBlur() {
        val root = experienceRootView ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            root.setRenderEffect(
                RenderEffect.createBlurEffect(22f, 22f, Shader.TileMode.CLAMP)
            )
            activeBlurredRoot = root
        }
    }

    private fun clearBackgroundBlur() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            activeBlurredRoot?.setRenderEffect(null)
        }
        activeBlurredRoot = null
    }

    private fun showMomentEnlargedPreview(initialPost: ExperiencePost?, sourceSizeLabel: String) {
        val hostActivity = activity ?: return
        val dialog = Dialog(hostActivity, android.R.style.Theme_Translucent_NoTitleBar)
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
        val tvPlaceholderTitle = dialog.findViewById<TextView>(R.id.tvMomentPreviewPlaceholderTitle)
        val tvPlaceholderDesc = dialog.findViewById<TextView>(R.id.tvMomentPreviewPlaceholderDesc)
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
            val redColor = resolveAttrColor(R.attr.selected_red, Color.parseColor("#CC0000"))
            val defaultColor = resolveAttrColor(R.attr.text_primary, Color.WHITE)
            if (post == null) {
                ivLikeIcon.imageTintList = ColorStateList.valueOf(defaultColor)
                tvLikeLabel.setTextColor(defaultColor)
                tvLikeLabel.text = "Liken"
                return
            }
            val liked = currentUserUid.isNotBlank() && post.likedBy.contains(currentUserUid)
            val tint = if (liked) redColor else defaultColor
            ivLikeIcon.imageTintList = ColorStateList.valueOf(tint)
            tvLikeLabel.setTextColor(tint)
            tvLikeLabel.text = if (liked) "Gefällt (${post.likesCount})" else "Liken (${post.likesCount})"
        }

        fun bindMediaAt(post: ExperiencePost) {
            try { vvVideo.stopPlayback() } catch (_: Exception) {}
            if (post.mediaUrls.isEmpty()) {
                ivMedia.visibility = View.GONE
                vvVideo.visibility = View.GONE
                tvCounter.visibility = View.GONE
                tvTextOnly.visibility = View.VISIBLE
                tvTextOnly.text = post.caption.ifBlank { "Moment" }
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
                if (isUiAlive()) {
                    Glide.with(this).load(url).centerCrop().into(ivMedia)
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

        fun renderPoll(post: ExperiencePost?) {
            llPoll.removeAllViews()
            if (post == null || post.pollQuestion.isBlank() || post.pollOptions.isEmpty()) {
                llPoll.visibility = View.GONE
                return
            }
            llPoll.visibility = View.VISIBLE
            val ctx = context ?: return
            val density = resources.displayMetrics.density
            val textPrimary = resolveAttrColor(R.attr.text_primary, Color.WHITE)
            val textSecondary = resolveAttrColor(R.attr.text_secondary, Color.GRAY)
            val selectedRed = resolveAttrColor(R.attr.selected_red, Color.parseColor("#CC0000"))
            val appBg = resolveAttrColor(R.attr.app_bg, Color.DKGRAY)

            val qView = TextView(ctx).apply {
                text = "Abstimmung: ${post.pollQuestion}"
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(textPrimary)
                setPadding(0, 0, 0, (6 * density).toInt())
            }
            llPoll.addView(qView)

            val myVote = post.pollVotes[currentUserUid]
            val totalVotes = post.pollVotes.size
            post.pollOptions.forEachIndexed { idx, optionText ->
                val count = post.pollVotes.values.count { it == idx }
                val pct = if (totalVotes > 0) ((count * 100f) / totalVotes).toInt() else 0
                val isSelected = (myVote == idx)
                val card = MaterialCardView(ctx).apply {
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
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding((10 * density).toInt(), (7 * density).toInt(), (10 * density).toInt(), (7 * density).toInt())
                }
                val tvOpt = TextView(ctx).apply {
                    text = optionText
                    textSize = 12.5f
                    setTextColor(if (isSelected) selectedRed else textPrimary)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                val tvStats = TextView(ctx).apply {
                    text = if (totalVotes > 0) "$pct% ($count)" else "Abstimmen"
                    textSize = 11.5f
                    setTextColor(if (isSelected) selectedRed else textSecondary)
                }
                row.addView(tvOpt)
                row.addView(tvStats)
                card.addView(row)
                card.setOnClickListener {
                    if (currentUserUid.isBlank() || post.id.isBlank()) return@setOnClickListener
                    val updatedVotes = post.pollVotes.toMutableMap().apply { put(currentUserUid, idx) }
                    val updatedPost = post.copy(pollVotes = updatedVotes)
                    currentPost = updatedPost
                    renderPoll(updatedPost)
                    firestore.collection("experience_posts").document(post.id)
                        .update("pollVotes.$currentUserUid", idx)
                }
                llPoll.addView(card)
            }
        }

        val post = currentPost
        if (post == null) {
            ivAvatar.setOnClickListener(null)
            tvAuthor.setOnClickListener(null)
            ivAvatar.isClickable = false
            tvAuthor.isClickable = false
            UserUIHelper.loadProfileAvatarUrl(ivAvatar, null, defaultPaddingDp = 6)
            tvAuthor.text = "Anzeigename"
            tvMeta.text = "Datum"
            llPlaceholder.visibility = View.VISIBLE
            ivMedia.visibility = View.GONE
            vvVideo.visibility = View.GONE
            tvTextOnly.visibility = View.GONE
            tvCounter.visibility = View.GONE
            tvAiBadge.visibility = View.GONE
            tvCaption.visibility = View.GONE
            tvMetaTags.visibility = View.GONE
            llPoll.visibility = View.GONE
            tvPlaceholderTitle.text = "Cloud-Moment"
            tvPlaceholderDesc.text = "Hier wird der vollständige Inhalt geladen (Foto, GIF oder Karussell)."
        } else {
            llPlaceholder.visibility = View.GONE
            tvAiBadge.visibility = if (post.isAiGenerated) View.VISIBLE else View.GONE
            val authorProfile = storyAuthorProfiles[post.authorUid]
            if (authorProfile != null) {
                UserUIHelper.loadProfileAvatar(ivAvatar, authorProfile, 6)
                tvAuthor.text = authorProfile.view_username.ifBlank { post.authorName }
            } else {
                UserUIHelper.loadProfileAvatarUrl(ivAvatar, null, defaultPaddingDp = 6)
                tvAuthor.text = post.authorName
                if (post.authorUid.isNotBlank() && isAdded) {
                    viewLifecycleOwner.lifecycleScope.launch {
                        val fetched = UserUIHelper.fetchUsersByUids(firestore, listOf(post.authorUid))
                        val loaded = fetched[post.authorUid]
                        if (loaded != null) {
                            storyAuthorProfiles[post.authorUid] = loaded
                            if (dialog.isShowing && isUiAlive()) {
                                UserUIHelper.loadProfileAvatar(ivAvatar, loaded, 6)
                                tvAuthor.text = loaded.view_username.ifBlank { post.authorName }
                            }
                        }
                    }
                }
            }

            if (post.authorUid.isNotBlank()) {
                val openAuthorClick = View.OnClickListener {
                    try { vvVideo.stopPlayback() } catch (_: Exception) {}
                    dialog.dismiss()
                    openUserProfileFromExperience(post.authorUid, tvAuthor.text.toString())
                }
                ivAvatar.setOnClickListener(openAuthorClick)
                tvAuthor.setOnClickListener(openAuthorClick)
            } else {
                ivAvatar.setOnClickListener(null)
                tvAuthor.setOnClickListener(null)
                ivAvatar.isClickable = false
                tvAuthor.isClickable = false
            }

            tvMeta.text = ExperienceProfileHelper.formatShortDate(post.timestamp)

            bindMediaAt(post)
            flMediaWrap.setOnClickListener {
                if (post.mediaUrls.size > 1) {
                    carouselIdx = (carouselIdx + 1) % post.mediaUrls.size
                    bindMediaAt(post)
                }
            }

            if (post.mediaUrls.isNotEmpty() && post.caption.isNotBlank()) {
                tvCaption.visibility = View.VISIBLE
                tvCaption.text = post.caption
            } else {
                tvCaption.visibility = View.GONE
            }

            val metaParts = mutableListOf<String>()
            val loc = post.location.ifBlank { post.studioName }
            if (loc.isNotBlank()) metaParts.add("Ort: $loc")
            if (post.taggedUsernames.isNotEmpty()) {
                metaParts.add("Markiert: " + post.taggedUsernames.joinToString(", ") { "@$it" })
            }
            if (metaParts.isNotEmpty()) {
                tvMetaTags.visibility = View.VISIBLE
                tvMetaTags.text = metaParts.joinToString(" · ")
            } else {
                tvMetaTags.visibility = View.GONE
            }
            renderPoll(post)
        }
        refreshLikeState()

        backdrop.setOnClickListener { dialog.dismiss() }
        previewCard.setOnClickListener { }
        btnClose.setOnClickListener { dialog.dismiss() }

        llComment.setOnClickListener { handleMomentComment(currentPost) }

        llLike.setOnClickListener {
            currentPost = handleMomentLike(currentPost)
            refreshLikeState()
        }

        llShare.setOnClickListener { handleMomentShare(currentPost) }

        btnMore.setOnClickListener { handleMomentMore(currentPost) }

        hideMomentsIdleOverlays(cancelTimer = true)
        dialog.setOnDismissListener {
            try { vvVideo.stopPlayback() } catch (_: Exception) {}
            clearBackgroundBlur()
            if (isUiAlive() && activeTab == "moments") {
                scheduleMomentsIdleOverlay()
            }
        }

        applyBackgroundBlur()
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

    private fun showMomentOptionsBottomSheet(post: ExperiencePost?) {
        val ctx = context ?: return
        MenuFactory.createStandardMenu(ctx, R.layout.bottom_sheet_experience_moment_options) { view, d ->
            val btnClose = view.findViewById<ImageButton>(R.id.btnCloseMomentOptions)
            val btnCopy = view.findViewById<Button>(R.id.btnMomentOptionCopy)
            val rgReason = view.findViewById<RadioGroup>(R.id.rgMomentReportReason)
            val etNote = view.findViewById<EditText>(R.id.etMomentReportNote)
            val btnSubmitReport = view.findViewById<Button>(R.id.btnSubmitMomentReport)

            btnClose.setOnClickListener { d.dismiss() }
            btnCopy.setOnClickListener {
                val safeCtx = context ?: return@setOnClickListener
                val content = post?.let { p ->
                    listOfNotNull(p.caption.takeIf { it.isNotBlank() }, p.mediaUrls.firstOrNull()?.takeIf { it.isNotBlank() })
                        .joinToString("\n")
                }.orEmpty().ifBlank { "FitnessKind Experience Moment" }
                val cm = safeCtx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("Experience Moment", content))
                Toast.makeText(safeCtx, "In Zwischenablage kopiert", Toast.LENGTH_SHORT).show()
                d.dismiss()
            }

            btnSubmitReport.setOnClickListener {
                val safeCtx = context ?: return@setOnClickListener
                val checkedId = rgReason.checkedRadioButtonId
                val reason = view.findViewById<RadioButton>(checkedId)?.text?.toString().orEmpty()
                    .ifBlank { "Sonstiges" }
                val note = etNote.text.toString().trim()

                if (post == null || post.id.isBlank()) {
                    Toast.makeText(safeCtx, "Test-Vorschau: Meldefunktion bereit für echte Cloud-Moments.", Toast.LENGTH_SHORT).show()
                    d.dismiss()
                    return@setOnClickListener
                }

                btnSubmitReport.isEnabled = false
                btnSubmitReport.text = "Wird gemeldet..."
                val reportData = hashMapOf(
                    "postId" to post.id,
                    "authorUid" to post.authorUid,
                    "authorName" to post.authorName,
                    "reporterUid" to currentUserUid,
                    "reporterName" to currentUserName,
                    "reason" to reason,
                    "note" to note,
                    "timestamp" to System.currentTimeMillis()
                )
                firestore.collection("experience_reports").add(reportData)
                    .addOnSuccessListener {
                        context?.let { c -> Toast.makeText(c, "Beitrag wurde gemeldet. Vielen Dank.", Toast.LENGTH_SHORT).show() }
                        d.dismiss()
                    }
                    .addOnFailureListener {
                        btnSubmitReport.isEnabled = true
                        btnSubmitReport.text = "Melden"
                        context?.let { c -> Toast.makeText(c, "Melden fehlgeschlagen.", Toast.LENGTH_SHORT).show() }
                    }
            }
        }.show()
    }

    private fun showMomentCommentsBottomSheet(post: ExperiencePost) {
        val hostActivity = activity as? androidx.appcompat.app.AppCompatActivity ?: return
        if (post.id.isBlank()) return
        activeCommentsListener?.remove()
        activeCommentsListener = null
        ExperienceCommentsController.show(
            activity = hostActivity,
            firestore = firestore,
            initialPost = post,
            currentUid = currentUserUid,
            currentUserName = currentUserName,
            friendUids = acceptedFriendUids
        )
    }

    private fun showMomentDetailDialog(post: ExperiencePost) {
        val ctx = context ?: return
        val dialogView = LayoutInflater.from(ctx).inflate(R.layout.item_experience_post, null)
        val holder = ExperiencePostAdapter.VH(dialogView)
        val dialog = AlertDialog.Builder(ctx, R.style.CustomAlertDialog)
            .setView(dialogView)
            .setPositiveButton("Schließen", null)
            .create()

        var displayPost = post
        fun bindDialogPost() {
            holder.bind(
                post = displayPost,
                clipsMode = false,
                myUid = currentUserUid,
                carouselIndexMap = HashMap(),
                onLikeClick = { clicked ->
                    toggleLike(clicked)
                    val alreadyLiked = clicked.likedBy.contains(currentUserUid)
                    val nextLikedBy = if (alreadyLiked) {
                        clicked.likedBy - currentUserUid
                    } else {
                        clicked.likedBy + currentUserUid
                    }
                    val nextCount = (clicked.likesCount + if (alreadyLiked) -1L else 1L).coerceAtLeast(0L)
                    displayPost = clicked.copy(likedBy = nextLikedBy, likesCount = nextCount)
                    bindDialogPost()
                },
                onAuthorClick = { clicked ->
                    if (clicked.authorUid.isNotBlank()) {
                        dialog.dismiss()
                        openUserProfileFromExperience(clicked.authorUid, clicked.authorName)
                    }
                }
            )
        }
        bindDialogPost()
        dialog.show()
    }

    private fun renderStoriesStrip() {
        if (!isUiAlive()) return
        val now = System.currentTimeMillis()
        val activeStories = allStories.filter { it.effectiveExpiresAt() > now }
        val density = resources.displayMetrics.density

        val hasOwnActiveStory = currentUserUid.isNotBlank() && activeStories.any { it.authorUid == currentUserUid }
        cvOwnStoryRing.strokeWidth = ((if (hasOwnActiveStory) 2.5f else 1.5f) * density).toInt().coerceAtLeast(1)

        val groupedOthers = activeStories
            .filter { it.authorUid.isNotBlank() && it.authorUid != currentUserUid }
            .groupBy { it.authorUid }

        if (groupedOthers.isEmpty()) {
            llOtherStories.removeAllViews()
            hsvOtherStories.visibility = View.GONE
            tvNoStoriesAvailable.visibility = View.VISIBLE
            return
        }

        tvNoStoriesAvailable.visibility = View.GONE
        hsvOtherStories.visibility = View.VISIBLE
        llOtherStories.removeAllViews()

        val sortedEntries = groupedOthers.entries.sortedWith(
            compareByDescending<Map.Entry<String, List<ExperienceStory>>> { it.key in acceptedFriendUids }
                .thenByDescending { entry ->
                    currentUserUid.isNotBlank() && entry.value.any { !it.viewedBy.contains(currentUserUid) }
                }
                .thenByDescending { entry ->
                    entry.value.any { it.studioName.equals(currentFavStudio, ignoreCase = true) }
                }
                .thenByDescending { entry -> entry.value.maxOfOrNull { it.timestamp } ?: 0L }
        )

        val unseenColor = resolveAttrColor(R.attr.selected_red, Color.parseColor("#CC0000"))
        val seenColor = Color.parseColor("#66888888")
        val inflater = LayoutInflater.from(requireContext())

        for ((authorUid, authorStories) in sortedEntries) {
            val itemView = inflater.inflate(R.layout.item_experience_story, llOtherStories, false)
            val cvRing = itemView.findViewById<MaterialCardView>(R.id.cvStoryAvatarRing)
            val ivAvatar = itemView.findViewById<ImageView>(R.id.ivStoryAvatar)
            val tvAuthor = itemView.findViewById<TextView>(R.id.tvStoryAuthorName)

            val latest = authorStories.maxByOrNull { it.timestamp } ?: authorStories.first()
            val profile = storyAuthorProfiles[authorUid]
            val hasUnseen = currentUserUid.isBlank() || authorStories.any { !it.viewedBy.contains(currentUserUid) }

            cvRing.strokeColor = if (hasUnseen) unseenColor else seenColor
            cvRing.strokeWidth = ((if (hasUnseen) 2.5f else 1.5f) * density).toInt().coerceAtLeast(1)

            if (profile != null) {
                UserUIHelper.loadProfileAvatar(ivAvatar, profile, 10)
            } else {
                UserUIHelper.loadProfileAvatarUrl(ivAvatar, latest.authorPicUrl, defaultPaddingDp = 10)
            }

            tvAuthor.text = profile?.view_username?.ifBlank { latest.authorName } ?: latest.authorName

            val isFriend = authorUid in acceptedFriendUids
            val orderedAsc = authorStories.sortedBy { it.timestamp }
            itemView.setOnClickListener {
                showStoryViewer(orderedAsc, profile, isOwnStory = false, isFriend = isFriend)
            }
            llOtherStories.addView(itemView)
        }
    }

    private fun showStoryCreateBottomSheet() {
        val ctx = context ?: return
        selectedStoryMediaUris.clear()
        selectedStoryPreviewIndex = 0
        val density = resources.displayMetrics.density
        val dialog = MenuFactory.createStandardMenu(ctx, R.layout.bottom_sheet_experience_story_create) { view, d ->
            val btnClose = view.findViewById<ImageButton>(R.id.btnCloseStoryCreate)
            val btnViewActive = view.findViewById<Button>(R.id.btnViewMyActiveStories)
            val ivPreview = view.findViewById<ImageView>(R.id.ivStoryPhotoPreview)
            val tvPlaceholder = view.findViewById<TextView>(R.id.tvStoryPhotoPlaceholder)
            val tvPreviewBadge = view.findViewById<TextView>(R.id.tvStoryPreviewBadge)
            val btnRemovePhoto = view.findViewById<ImageButton>(R.id.btnRemoveStoryPhoto)
            val tvSelectedCount = view.findViewById<TextView>(R.id.tvStorySelectedCount)
            val hsvThumbs = view.findViewById<View>(R.id.hsvStorySelectedThumbs)
            val llThumbs = view.findViewById<LinearLayout>(R.id.llStorySelectedThumbs)
            val btnPickPhoto = view.findViewById<Button>(R.id.btnPickStoryPhoto)
            val etStudio = view.findViewById<EditText>(R.id.etStoryStudio)
            val etText = view.findViewById<EditText>(R.id.etStoryText)
            val btnPublish = view.findViewById<Button>(R.id.btnPublishStory)

            etStudio.setText(currentFavStudio)

            val now = System.currentTimeMillis()
            val myActiveStories = if (currentUserUid.isNotBlank()) {
                allStories.filter { it.authorUid == currentUserUid && it.effectiveExpiresAt() > now }
                    .sortedBy { it.timestamp }
            } else emptyList()

            if (myActiveStories.isNotEmpty()) {
                btnViewActive.visibility = View.VISIBLE
                btnViewActive.text = if (myActiveStories.size == 1) {
                    "Eigene aktive Storie ansehen"
                } else {
                    "Eigene aktive Stories ansehen (${myActiveStories.size})"
                }
                btnViewActive.setOnClickListener {
                    d.dismiss()
                    showStoryViewer(myActiveStories, null, isOwnStory = true, isFriend = false)
                }
            } else {
                btnViewActive.visibility = View.GONE
            }

            val selectedRedColor = resolveAttrColor(R.attr.selected_red, Color.parseColor("#CC0000"))
            val normalStrokeColor = Color.parseColor("#33888888")

            fun mimeBadgeFor(uri: Uri): String? {
                val safeCtx = context ?: return null
                val mime = safeCtx.contentResolver.getType(uri)?.lowercase(Locale.ROOT).orEmpty()
                return when {
                    mime.startsWith("video/") -> "Video"
                    mime == "image/gif" -> "GIF"
                    else -> null
                }
            }

            fun refreshSelectedMediaUi() {
                val safeCtx = context ?: return
                if (selectedStoryMediaUris.isEmpty()) {
                    ivPreview.setImageDrawable(null)
                    ivPreview.visibility = View.GONE
                    tvPlaceholder.visibility = View.VISIBLE
                    tvPreviewBadge.visibility = View.GONE
                    btnRemovePhoto.visibility = View.GONE
                    tvSelectedCount.visibility = View.GONE
                    hsvThumbs.visibility = View.GONE
                    llThumbs.removeAllViews()
                    btnPickPhoto.text = "Dateien auswählen"
                    btnPublish.text = "Storie veröffentlichen"
                    return
                }

                selectedStoryPreviewIndex = selectedStoryPreviewIndex.coerceIn(0, selectedStoryMediaUris.lastIndex)
                val currentUri = selectedStoryMediaUris[selectedStoryPreviewIndex]
                ivPreview.visibility = View.VISIBLE
                tvPlaceholder.visibility = View.GONE
                btnRemovePhoto.visibility = View.VISIBLE
                if (isUiAlive()) {
                    Glide.with(this@CommunityFragment).load(currentUri).centerCrop().into(ivPreview)
                }
                val badge = mimeBadgeFor(currentUri)
                if (badge != null) {
                    tvPreviewBadge.text = badge
                    tvPreviewBadge.visibility = View.VISIBLE
                } else {
                    tvPreviewBadge.visibility = View.GONE
                }

                btnPickPhoto.text = "Weitere Dateien hinzufügen"
                tvSelectedCount.visibility = View.VISIBLE
                if (selectedStoryMediaUris.size == 1) {
                    tvSelectedCount.text = "1 Datei ausgewählt – wird als eigene Storie veröffentlicht."
                    hsvThumbs.visibility = View.GONE
                    llThumbs.removeAllViews()
                    btnPublish.text = "Storie veröffentlichen"
                } else {
                    tvSelectedCount.text = "${selectedStoryMediaUris.size} Dateien ausgewählt – jede Datei wird als eigene Storie veröffentlicht."
                    hsvThumbs.visibility = View.VISIBLE
                    btnPublish.text = "${selectedStoryMediaUris.size} Stories veröffentlichen"

                    llThumbs.removeAllViews()
                    val thumbSize = (64 * density).toInt()
                    val gap = (8 * density).toInt()
                    val removeSize = (20 * density).toInt()
                    for ((idx, itemUri) in selectedStoryMediaUris.withIndex()) {
                        val card = MaterialCardView(safeCtx).apply {
                            layoutParams = LinearLayout.LayoutParams(thumbSize, thumbSize).apply {
                                marginEnd = gap
                            }
                            radius = 10f * density
                            cardElevation = 0f
                            strokeColor = if (idx == selectedStoryPreviewIndex) selectedRedColor else normalStrokeColor
                            strokeWidth = ((if (idx == selectedStoryPreviewIndex) 2f else 1f) * density).toInt().coerceAtLeast(1)
                            isClickable = true
                            isFocusable = true
                            setOnClickListener {
                                selectedStoryPreviewIndex = idx
                                refreshSelectedMediaUi()
                            }
                        }
                        val frame = FrameLayout(safeCtx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                        }
                        val ivThumb = ImageView(safeCtx).apply {
                            layoutParams = FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT,
                                FrameLayout.LayoutParams.MATCH_PARENT
                            )
                            scaleType = ImageView.ScaleType.CENTER_CROP
                        }
                        if (isUiAlive()) {
                            Glide.with(this@CommunityFragment).load(itemUri).centerCrop().into(ivThumb)
                        }
                        frame.addView(ivThumb)

                        val itemBadge = mimeBadgeFor(itemUri)
                        if (itemBadge != null) {
                            val tvType = TextView(safeCtx).apply {
                                text = itemBadge
                                textSize = 9f
                                setTextColor(Color.WHITE)
                                setBackgroundColor(Color.parseColor("#AA000000"))
                                setPadding((4 * density).toInt(), (1 * density).toInt(), (4 * density).toInt(), (1 * density).toInt())
                                layoutParams = FrameLayout.LayoutParams(
                                    FrameLayout.LayoutParams.WRAP_CONTENT,
                                    FrameLayout.LayoutParams.WRAP_CONTENT,
                                    Gravity.BOTTOM or Gravity.START
                                )
                            }
                            frame.addView(tvType)
                        }

                        val btnItemRemove = ImageButton(safeCtx).apply {
                            layoutParams = FrameLayout.LayoutParams(removeSize, removeSize, Gravity.TOP or Gravity.END).apply {
                                topMargin = (2 * density).toInt()
                                marginEnd = (2 * density).toInt()
                            }
                            setBackgroundColor(Color.parseColor("#AA000000"))
                            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
                            imageTintList = ColorStateList.valueOf(Color.WHITE)
                            scaleType = ImageView.ScaleType.CENTER_INSIDE
                            val pad = (3 * density).toInt()
                            setPadding(pad, pad, pad, pad)
                            contentDescription = "Datei entfernen"
                            setOnClickListener {
                                if (idx in selectedStoryMediaUris.indices) {
                                    selectedStoryMediaUris.removeAt(idx)
                                    refreshSelectedMediaUi()
                                }
                            }
                        }
                        frame.addView(btnItemRemove)
                        card.addView(frame)
                        llThumbs.addView(card)
                    }
                }
            }

            activeStoryUiRefresh = { refreshSelectedMediaUi() }
            refreshSelectedMediaUi()

            btnClose.setOnClickListener { d.dismiss() }
            btnPickPhoto.setOnClickListener {
                val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                    type = "*/*"
                    putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }
                storyMediaPickerLauncher.launch(intent)
            }
            btnRemovePhoto.setOnClickListener {
                if (selectedStoryPreviewIndex in selectedStoryMediaUris.indices) {
                    selectedStoryMediaUris.removeAt(selectedStoryPreviewIndex)
                    refreshSelectedMediaUi()
                }
            }

            btnPublish.setOnClickListener {
                val safeCtx = context ?: return@setOnClickListener
                val files = selectedStoryMediaUris.toList()
                val storyText = etText.text.toString().trim()
                val studio = etStudio.text.toString().trim().ifBlank { currentFavStudio }
                if (files.isEmpty() && storyText.isBlank()) {
                    Toast.makeText(safeCtx, "Bitte mindestens eine Datei auswählen oder einen Text eingeben.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                if (currentUserUid.isBlank()) {
                    Toast.makeText(safeCtx, "Profil wird noch geladen, bitte kurz warten.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }

                btnPublish.isEnabled = false
                btnPickPhoto.isEnabled = false

                if (files.isEmpty()) {
                    btnPublish.text = "Wird veröffentlicht..."
                    val data = buildStoryDocumentMap(
                        studio = studio,
                        text = storyText,
                        mediaUrl = "",
                        mediaType = "text",
                        nowTs = System.currentTimeMillis()
                    )
                    firestore.collection("experience_stories").add(data)
                        .addOnSuccessListener {
                            context?.let { c -> Toast.makeText(c, "Storie für 24 Stunden veröffentlicht!", Toast.LENGTH_SHORT).show() }
                            d.dismiss()
                        }
                        .addOnFailureListener {
                            btnPublish.isEnabled = true
                            btnPickPhoto.isEnabled = true
                            refreshSelectedMediaUi()
                            context?.let { c -> Toast.makeText(c, "Speichern fehlgeschlagen.", Toast.LENGTH_SHORT).show() }
                        }
                    return@setOnClickListener
                }

                viewLifecycleOwner.lifecycleScope.launch {
                    val baseTs = System.currentTimeMillis()
                    var successCount = 0
                    val failedUris = mutableListOf<Uri>()

                    for ((idx, uri) in files.withIndex()) {
                        btnPublish.text = if (files.size == 1) {
                            "Wird hochgeladen..."
                        } else {
                            "Wird hochgeladen (${idx + 1}/${files.size})..."
                        }
                        val itemTs = baseTs + idx
                        val uploaded = uploadStoryMediaToStorage(uri, currentUserUid, itemTs)
                        if (uploaded == null || uploaded.first.isBlank()) {
                            failedUris.add(uri)
                            continue
                        }
                        val (uploadedUrl, mediaType) = uploaded
                        val ok = try {
                            val data = buildStoryDocumentMap(
                                studio = studio,
                                text = storyText,
                                mediaUrl = uploadedUrl,
                                mediaType = mediaType,
                                nowTs = itemTs
                            )
                            firestore.collection("experience_stories").add(data).await()
                            true
                        } catch (_: Exception) {
                            false
                        }
                        if (ok) successCount++ else failedUris.add(uri)
                    }

                    if (!isUiAlive()) return@launch

                    val ctxAfter = context ?: return@launch
                    if (failedUris.isEmpty() && successCount > 0) {
                        val msg = if (successCount == 1) {
                            "Storie für 24 Stunden veröffentlicht!"
                        } else {
                            "$successCount Stories für 24 Stunden veröffentlicht!"
                        }
                        Toast.makeText(ctxAfter, msg, Toast.LENGTH_SHORT).show()
                        d.dismiss()
                    } else {
                        selectedStoryMediaUris.clear()
                        selectedStoryMediaUris.addAll(failedUris)
                        selectedStoryPreviewIndex = 0
                        btnPublish.isEnabled = true
                        btnPickPhoto.isEnabled = true
                        refreshSelectedMediaUi()
                        Toast.makeText(
                            ctxAfter,
                            "$successCount von ${files.size} Stories veröffentlicht (${failedUris.size} fehlgeschlagen, max. 50 MB pro Datei).",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
        dialog.setOnDismissListener {
            selectedStoryMediaUris.clear()
            selectedStoryPreviewIndex = 0
            activeStoryUiRefresh = null
        }
        dialog.show()
    }

    private fun buildStoryDocumentMap(
        studio: String,
        text: String,
        mediaUrl: String,
        mediaType: String,
        nowTs: Long
    ): HashMap<String, Any> = hashMapOf(
        "authorUid" to currentUserUid,
        "authorName" to currentUserName,
        "authorPicUrl" to currentUserPicUrl,
        "studioName" to studio,
        "text" to text,
        "mediaUrl" to mediaUrl,
        "mediaType" to mediaType,
        "timestamp" to nowTs,
        "expiresAt" to (nowTs + 24L * 60L * 60L * 1000L),
        "viewedBy" to emptyList<String>()
    )

    private suspend fun uploadStoryMediaToStorage(uri: Uri, uid: String, timestamp: Long): Pair<String, String>? {
        val ctx = context ?: return null
        return try {
            val mime = ctx.contentResolver.getType(uri)?.lowercase(Locale.ROOT).orEmpty()
            val maxBytes = 49L * 1024L * 1024L
            val sizeBytes = try {
                ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
            } catch (_: Exception) {
                -1L
            }
            if (sizeBytes > maxBytes) return null

            val storageRef = Firebase.storage.reference
            when {
                mime.startsWith("video/") -> {
                    val ext = when {
                        mime.contains("webm") -> "webm"
                        mime.contains("quicktime") || mime.contains("mov") -> "mov"
                        else -> "mp4"
                    }
                    val ref = storageRef.child("chat_media/exp_story_${uid}/$timestamp.$ext")
                    val metadata = StorageMetadata.Builder().setContentType(mime).build()
                    ref.putFile(uri, metadata).await()
                    ref.downloadUrl.await().toString() to "video"
                }
                mime == "image/gif" -> {
                    val ref = storageRef.child("chat_media/exp_story_${uid}/$timestamp.gif")
                    val metadata = StorageMetadata.Builder().setContentType("image/gif").build()
                    ref.putFile(uri, metadata).await()
                    ref.downloadUrl.await().toString() to "image"
                }
                else -> {
                    val jpegBytes = withContext(Dispatchers.IO) { compressStoryImageToJpegBytes(ctx, uri) }
                    val ref = storageRef.child("chat_media/exp_story_${uid}/$timestamp.jpg")
                    val effectiveMime = if (mime.startsWith("image/") && jpegBytes == null) mime else "image/jpeg"
                    val metadata = StorageMetadata.Builder().setContentType(effectiveMime).build()
                    if (jpegBytes != null && jpegBytes.isNotEmpty()) {
                        ref.putBytes(jpegBytes, metadata).await()
                    } else {
                        ref.putFile(uri, metadata).await()
                    }
                    ref.downloadUrl.await().toString() to "image"
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun compressStoryImageToJpegBytes(ctx: Context, uri: Uri): ByteArray? {
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, boundsOpts)
            }
            val srcW = boundsOpts.outWidth
            val srcH = boundsOpts.outHeight
            if (srcW <= 0 || srcH <= 0) return null

            val maxSide = 1080
            var sampleSize = 1
            while ((srcW / sampleSize) > maxSide * 2 || (srcH / sampleSize) > maxSide * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = ctx.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null

            val w = decoded.width.coerceAtLeast(1)
            val h = decoded.height.coerceAtLeast(1)
            val scale = minOf(1f, maxSide.toFloat() / maxOf(w, h).toFloat())
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    decoded,
                    (w * scale).toInt().coerceAtLeast(1),
                    (h * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                decoded
            }
            val baos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, baos)
            if (scaled !== decoded) scaled.recycle()
            decoded.recycle()
            baos.toByteArray()
        } catch (_: Exception) {
            null
        }
    }

    private fun showStoryViewer(
        initialStories: List<ExperienceStory>,
        authorProfile: UserProfile?,
        isOwnStory: Boolean,
        isFriend: Boolean
    ) {
        val hostActivity = activity ?: return
        if (initialStories.isEmpty()) return
        val mutableStories = initialStories.toMutableList()
        val dialog = Dialog(hostActivity, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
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

        activeStoryHandler?.removeCallbacksAndMessages(null)
        val handler = Handler(Looper.getMainLooper())
        activeStoryHandler = handler

        val density = resources.displayMetrics.density
        val segmentBars = mutableListOf<ProgressBar>()
        var currentIndex = 0
        var activeTicker: Runnable? = null

        fun rebuildSegments() {
            llSegments.removeAllViews()
            segmentBars.clear()
            for (i in mutableStories.indices) {
                val bar = ProgressBar(hostActivity, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100
                    progress = 0
                    progressTintList = ColorStateList.valueOf(
                        resolveAttrColor(R.attr.selected_red, Color.parseColor("#CC0000"))
                    )
                    progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#55FFFFFF"))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                        if (i < mutableStories.lastIndex) marginEnd = (3 * density).toInt()
                    }
                }
                llSegments.addView(bar)
                segmentBars.add(bar)
            }
        }

        fun showAt(index: Int) {
            activeTicker?.let { handler.removeCallbacks(it) }
            try { vvVideo.stopPlayback() } catch (_: Exception) {}
            vvVideo.visibility = View.GONE
            if (index !in mutableStories.indices) {
                dialog.dismiss()
                return
            }
            currentIndex = index
            val story = mutableStories[index]

            for (i in segmentBars.indices) {
                segmentBars[i].progress = when {
                    i < index -> 100
                    else -> 0
                }
            }

            if (isOwnStory) {
                UserUIHelper.loadProfileAvatarUrl(ivAuthorAvatar, currentUserPicUrl, defaultPaddingDp = 6)
            } else if (authorProfile != null) {
                UserUIHelper.loadProfileAvatar(ivAuthorAvatar, authorProfile, 6)
            } else {
                UserUIHelper.loadProfileAvatarUrl(ivAuthorAvatar, story.authorPicUrl, defaultPaddingDp = 6)
            }

            tvAuthor.text = if (isOwnStory) {
                currentUserName
            } else {
                authorProfile?.view_username?.ifBlank { story.authorName } ?: story.authorName
            }

            val authorUidToOpen = story.authorUid.ifBlank { authorProfile?.uid.orEmpty() }
            if (authorUidToOpen.isNotBlank()) {
                val openStoryAuthor = View.OnClickListener {
                    activeTicker?.let { handler.removeCallbacks(it) }
                    try { vvVideo.stopPlayback() } catch (_: Exception) {}
                    dialog.dismiss()
                    openUserProfileFromExperience(authorUidToOpen, tvAuthor.text.toString())
                }
                ivAuthorAvatar.setOnClickListener(openStoryAuthor)
                tvAuthor.setOnClickListener(openStoryAuthor)
            } else {
                ivAuthorAvatar.setOnClickListener(null)
                tvAuthor.setOnClickListener(null)
                ivAuthorAvatar.isClickable = false
                tvAuthor.isClickable = false
            }

            val roleTag = when {
                isOwnStory -> "Deine Storie"
                isFriend -> "Freund"
                else -> "Empfehlung"
            }
            val timeStr = if (story.timestamp > 0L) {
                SimpleDateFormat("HH:mm", Locale.GERMAN).format(Date(story.timestamp)) + " Uhr"
            } else ""
            tvMeta.text = listOfNotNull(
                roleTag,
                story.studioName.takeIf { it.isNotBlank() },
                timeStr.takeIf { it.isNotBlank() }
            ).joinToString(" · ")

            fun startProgressTicker(durationMs: Long) {
                val safeDuration = durationMs.coerceIn(3000L, 60000L)
                val startMs = System.currentTimeMillis()
                val currentBar = segmentBars.getOrNull(index)
                val ticker = object : Runnable {
                    override fun run() {
                        if (!dialog.isShowing || !isUiAlive()) return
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
                if (story.text.isNotBlank()) {
                    tvCaption.visibility = View.VISIBLE
                    tvCaption.text = story.text
                } else {
                    tvCaption.visibility = View.GONE
                }
                vvVideo.setVideoURI(Uri.parse(story.mediaUrl))
                vvVideo.setOnPreparedListener { mp ->
                    if (!dialog.isShowing || currentIndex != index) return@setOnPreparedListener
                    vvVideo.start()
                    val dur = mp.duration.toLong()
                    startProgressTicker(if (dur > 0L) dur else 10000L)
                }
                vvVideo.setOnCompletionListener {
                    if (dialog.isShowing && currentIndex == index) {
                        showAt(currentIndex + 1)
                    }
                }
                vvVideo.setOnErrorListener { _, _, _ ->
                    context?.let { c -> Toast.makeText(c, "Video konnte nicht geladen werden.", Toast.LENGTH_SHORT).show() }
                    true
                }
            } else if (story.mediaUrl.isNotBlank()) {
                ivImage.visibility = View.VISIBLE
                tvCenterText.visibility = View.GONE
                if (isUiAlive()) {
                    Glide.with(this).load(story.mediaUrl).fitCenter().into(ivImage)
                }
                if (story.text.isNotBlank()) {
                    tvCaption.visibility = View.VISIBLE
                    tvCaption.text = story.text
                } else {
                    tvCaption.visibility = View.GONE
                }
                startProgressTicker(5000L)
            } else {
                ivImage.visibility = View.GONE
                tvCaption.visibility = View.GONE
                tvCenterText.visibility = View.VISIBLE
                tvCenterText.text = story.text.ifBlank { "Storie" }
                startProgressTicker(5000L)
            }

            if (!isOwnStory && currentUserUid.isNotBlank() && story.id.isNotBlank() && !story.viewedBy.contains(currentUserUid)) {
                firestore.collection("experience_stories").document(story.id)
                    .update("viewedBy", FieldValue.arrayUnion(currentUserUid))
            }

            btnDelete.visibility = if (isOwnStory) View.VISIBLE else View.GONE
            btnDelete.setOnClickListener {
                if (story.id.isBlank()) return@setOnClickListener
                activeTicker?.let { handler.removeCallbacks(it) }
                try { vvVideo.stopPlayback() } catch (_: Exception) {}
                firestore.collection("experience_stories").document(story.id).delete()
                    .addOnSuccessListener {
                        context?.let { c -> Toast.makeText(c, "Storie gelöscht", Toast.LENGTH_SHORT).show() }
                        mutableStories.removeAt(currentIndex)
                        if (mutableStories.isEmpty()) {
                            dialog.dismiss()
                        } else {
                            rebuildSegments()
                            showAt(currentIndex.coerceAtMost(mutableStories.lastIndex))
                        }
                    }
                    .addOnFailureListener {
                        context?.let { c -> Toast.makeText(c, "Löschen fehlgeschlagen", Toast.LENGTH_SHORT).show() }
                    }
            }
        }

        btnClose.setOnClickListener { dialog.dismiss() }
        viewPrev.setOnClickListener {
            if (currentIndex > 0) showAt(currentIndex - 1) else showAt(0)
        }
        viewNext.setOnClickListener { showAt(currentIndex + 1) }

        dialog.setOnDismissListener {
            try { vvVideo.stopPlayback() } catch (_: Exception) {}
            handler.removeCallbacksAndMessages(null)
            if (activeStoryHandler === handler) {
                activeStoryHandler = null
            }
        }

        rebuildSegments()
        showAt(0)
        dialog.show()
    }

    private fun showCreateDialog(defaultStory: Boolean = false) {
        if (defaultStory) {
            showStoryCreateBottomSheet()
            return
        }
        val ctx = context ?: return
        MenuFactory.createStandardMenu(ctx, R.layout.bottom_sheet_experience_create_type) { view, d ->
            view.findViewById<ImageButton>(R.id.btnCloseCreateTypeSheet).setOnClickListener { d.dismiss() }
            view.findViewById<View>(R.id.cardCreateTypePhoto).setOnClickListener {
                d.dismiss()
                launchPostMediaPicker("image", "image/*")
            }
            view.findViewById<View>(R.id.cardCreateTypeGif).setOnClickListener {
                d.dismiss()
                launchPostMediaPicker("gif", "image/gif")
            }
            view.findViewById<View>(R.id.cardCreateTypeVideo).setOnClickListener {
                d.dismiss()
                launchPostMediaPicker("video", "video/*")
            }
        }.show()
    }

    private fun launchPostMediaPicker(kind: String, mimeFilter: String) {
        pendingCreateMediaKind = kind
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = mimeFilter
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        postMediaPickerLauncher.launch(Intent.createChooser(intent, "Medium aus Galerie wählen"))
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

    override fun onResume() {
        super.onResume()
        if (activeTab == "moments") {
            scheduleMomentsIdleOverlay()
        }
        syncHighlightsButtonAnimation()
        syncProfileOrbitAnimation()
    }

    override fun onPause() {
        super.onPause()
        hideMomentsIdleOverlays(cancelTimer = true)
        stopHighlightsButtonAnimation()
        profileOrbitController?.stop()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        stopHighlightsButtonAnimation()
        profileOrbitController?.stop()
        clearBackgroundBlur()
        experienceRootView = null
        activeCommentsListener?.remove()
        activeCommentsListener = null
        momentsIdleRunnable?.let { momentsIdleHandler.removeCallbacks(it) }
        momentsIdleHandler.removeCallbacksAndMessages(null)
        pseudoLoaderRunnable?.let { momentsLoaderHandler.removeCallbacks(it) }
        momentsLoaderHandler.removeCallbacksAndMessages(null)
        activeStoryHandler?.removeCallbacksAndMessages(null)
        activeStoryHandler = null
        postsListener?.remove()
        storiesListener?.remove()
        friendshipsListener?.remove()
        unreadChatsListener?.remove()
        followersListener?.remove()
        followingListener?.remove()
        myArchivedStoriesListener?.remove()
        myHighlightsListener?.remove()
        myPostsListener?.remove()
        firstPostAlertListener?.remove()
        myHeaderAvatarListener?.remove()
        myHeaderAvatarListener = null
        headerAvatarFlipJob?.cancel()
        headerAvatarFlipJob = null
        if (::rvFeed.isInitialized) {
            rvFeed.adapter = null
        }
    }

    private class ExperienceFeedSingleAdapter(
        private val onLike: (ExperiencePost?) -> ExperiencePost?,
        private val onComment: (ExperiencePost?) -> Unit,
        private val onShare: (ExperiencePost?) -> Unit,
        private val onMore: (ExperiencePost?) -> Unit,
        private val onLongPress: (ExperiencePost?) -> Unit,
        private val onAuthorClick: (String, String) -> Unit
    ) : RecyclerView.Adapter<ExperienceFeedSingleAdapter.VH>() {

        private var slots: List<ExperiencePost?> = emptyList()
        private var currentUid: String = ""
        private var authorProfiles: Map<String, UserProfile> = emptyMap()

        fun submitSlots(list: List<ExperiencePost?>, myUid: String, profiles: Map<String, UserProfile>) {
            slots = list
            currentUid = myUid
            authorProfiles = profiles
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_experience_feed_single, parent, false)
            return VH(view)
        }

        override fun getItemCount(): Int = slots.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            holder.bind(slots[position], currentUid, authorProfiles, onLike, onComment, onShare, onMore, onLongPress, onAuthorClick)
        }

        class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val cardFeedSingle: MaterialCardView = itemView.findViewById(R.id.cardFeedSingle)
            private val llTopOverlay: View = itemView.findViewById(R.id.llFeedSingleTopOverlay)
            private val ivAvatar: ImageView = itemView.findViewById(R.id.ivFeedSingleAvatar)
            private val tvAuthor: TextView = itemView.findViewById(R.id.tvFeedSingleAuthor)
            private val tvDate: TextView = itemView.findViewById(R.id.tvFeedSingleDate)
            private val flMediaWrap: View = itemView.findViewById(R.id.flFeedSingleMediaWrap)
            private val ivMedia: ImageView = itemView.findViewById(R.id.ivFeedSingleMedia)
            private val tvTextOnly: TextView = itemView.findViewById(R.id.tvFeedSingleTextOnly)
            private val llPlaceholder: View = itemView.findViewById(R.id.llFeedSinglePlaceholder)
            private val tvBadge: TextView = itemView.findViewById(R.id.tvFeedSingleBadge)
            private val tvAiBadge: TextView = itemView.findViewById(R.id.tvFeedSingleAiBadge)
            private val llBottomOverlay: View = itemView.findViewById(R.id.llFeedSingleBottomOverlay)
            private val tvCaption: TextView = itemView.findViewById(R.id.tvFeedSingleCaption)
            private val btnComment: ImageButton = itemView.findViewById(R.id.btnFeedSingleComment)
            private val btnLike: ImageButton = itemView.findViewById(R.id.btnFeedSingleLike)
            private val btnShare: ImageButton = itemView.findViewById(R.id.btnFeedSingleShare)
            private val btnMore: ImageButton = itemView.findViewById(R.id.btnFeedSingleMore)

            fun bind(
                initialPost: ExperiencePost?,
                myUid: String,
                profiles: Map<String, UserProfile>,
                onLike: (ExperiencePost?) -> ExperiencePost?,
                onComment: (ExperiencePost?) -> Unit,
                onShare: (ExperiencePost?) -> Unit,
                onMore: (ExperiencePost?) -> Unit,
                onLongPress: (ExperiencePost?) -> Unit,
                onAuthorClick: (String, String) -> Unit
            ) {
                var boundPost = initialPost
                var carouselIdx = 0

                fun resolveAttr(attrRes: Int, fallback: Int): Int =
                    ExperienceProfileHelper.resolveAttrColor(itemView.context, attrRes, fallback)

                val hasMedia = (boundPost != null && boundPost!!.mediaUrls.isNotEmpty())
                val primaryOverlayColor = if (hasMedia) {
                    Color.WHITE
                } else {
                    resolveAttr(R.attr.text_primary, Color.WHITE)
                }
                val secondaryOverlayColor = if (hasMedia) {
                    Color.parseColor("#DDFFFFFF")
                } else {
                    resolveAttr(R.attr.text_secondary, Color.GRAY)
                }
                if (hasMedia) {
                    llTopOverlay.setBackgroundResource(R.drawable.bg_feed_scrim_top)
                } else {
                    llTopOverlay.background = null
                }
                tvAuthor.setTextColor(primaryOverlayColor)
                tvDate.setTextColor(secondaryOverlayColor)
                btnMore.imageTintList = ColorStateList.valueOf(primaryOverlayColor)
                val whiteTint = ColorStateList.valueOf(Color.WHITE)
                btnComment.imageTintList = whiteTint
                btnShare.imageTintList = whiteTint

                fun updateLikeUi() {
                    val p = boundPost
                    val red = resolveAttr(R.attr.selected_red, Color.parseColor("#CC0000"))
                    val liked = p != null && myUid.isNotBlank() && p.likedBy.contains(myUid)
                    btnLike.imageTintList = ColorStateList.valueOf(if (liked) red else Color.WHITE)
                }

                fun renderMedia(p: ExperiencePost) {
                    if (p.mediaUrls.isEmpty()) {
                        ivMedia.visibility = View.GONE
                        tvBadge.visibility = View.GONE
                        tvTextOnly.visibility = View.VISIBLE
                        tvTextOnly.text = p.caption.ifBlank { "Feed" }
                        return
                    }
                    val safeIdx = carouselIdx.coerceIn(0, p.mediaUrls.lastIndex)
                    carouselIdx = safeIdx
                    val url = p.mediaUrls[safeIdx]
                    ivMedia.visibility = View.VISIBLE
                    tvTextOnly.visibility = View.GONE
                    Glide.with(itemView).load(url).centerCrop().into(ivMedia)
                    if (p.mediaUrls.size > 1) {
                        tvBadge.visibility = View.VISIBLE
                        tvBadge.text = "${safeIdx + 1} / ${p.mediaUrls.size}"
                    } else if (url.contains(".gif", ignoreCase = true)) {
                        tvBadge.visibility = View.VISIBLE
                        tvBadge.text = "GIF"
                    } else {
                        tvBadge.visibility = View.GONE
                    }
                }

                val p = boundPost
                if (p == null) {
                    ivAvatar.setOnClickListener(null)
                    tvAuthor.setOnClickListener(null)
                    ivAvatar.isClickable = false
                    tvAuthor.isClickable = false
                    UserUIHelper.loadProfileAvatarUrl(ivAvatar, null, defaultPaddingDp = 6)
                    tvAuthor.text = "Anzeigename"
                    tvDate.text = "Datum"
                    llPlaceholder.visibility = View.VISIBLE
                    ivMedia.visibility = View.GONE
                    tvTextOnly.visibility = View.GONE
                    tvBadge.visibility = View.GONE
                    tvAiBadge.visibility = View.GONE
                    tvCaption.visibility = View.GONE
                    llBottomOverlay.visibility = View.GONE
                    llBottomOverlay.background = null
                } else {
                    llPlaceholder.visibility = View.GONE
                    val profile = profiles[p.authorUid]
                    if (profile != null) {
                        UserUIHelper.loadProfileAvatar(ivAvatar, profile, 6)
                        tvAuthor.text = profile.view_username.ifBlank { p.authorName }
                    } else {
                        UserUIHelper.loadProfileAvatarUrl(ivAvatar, null, defaultPaddingDp = 6)
                        tvAuthor.text = p.authorName
                    }
                    if (p.authorUid.isNotBlank()) {
                        val openAuthor = View.OnClickListener {
                            onAuthorClick(p.authorUid, tvAuthor.text.toString())
                        }
                        ivAvatar.setOnClickListener(openAuthor)
                        tvAuthor.setOnClickListener(openAuthor)
                    } else {
                        ivAvatar.setOnClickListener(null)
                        tvAuthor.setOnClickListener(null)
                        ivAvatar.isClickable = false
                        tvAuthor.isClickable = false
                    }
                    tvDate.text = ExperienceProfileHelper.formatShortDate(p.timestamp)
                    renderMedia(p)
                    tvAiBadge.visibility = if (p.isAiGenerated) View.VISIBLE else View.GONE
                    if (p.mediaUrls.isNotEmpty() && p.caption.isNotBlank()) {
                        llBottomOverlay.visibility = View.VISIBLE
                        llBottomOverlay.setBackgroundResource(R.drawable.bg_feed_scrim_bottom)
                        tvCaption.visibility = View.VISIBLE
                        tvCaption.text = p.caption
                        tvCaption.setTextColor(Color.WHITE)
                    } else {
                        tvCaption.visibility = View.GONE
                        llBottomOverlay.visibility = View.GONE
                        llBottomOverlay.background = null
                    }
                }
                updateLikeUi()

                flMediaWrap.setOnClickListener {
                    val cur = boundPost
                    if (cur != null && cur.mediaUrls.size > 1) {
                        carouselIdx = (carouselIdx + 1) % cur.mediaUrls.size
                        renderMedia(cur)
                    }
                }

                btnComment.setOnClickListener { onComment(boundPost) }
                btnLike.setOnClickListener {
                    boundPost = onLike(boundPost)
                    updateLikeUi()
                }
                btnShare.setOnClickListener { onShare(boundPost) }
                btnMore.setOnClickListener { onMore(boundPost) }

                val longClickHandler = View.OnLongClickListener { v ->
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    onLongPress(boundPost)
                    true
                }
                cardFeedSingle.setOnLongClickListener(longClickHandler)
                flMediaWrap.setOnLongClickListener(longClickHandler)
            }
        }
    }

    private sealed class MomentRowBlock {
        data class Full3x3(val post: ExperiencePost?) : MomentRowBlock()
        data class Mosaic2x2Left(
            val left2x2: ExperiencePost?,
            val topRight1x1: ExperiencePost?,
            val bottomRight1x1: ExperiencePost?
        ) : MomentRowBlock()
        data class Row1x1Triple(
            val left: ExperiencePost?,
            val center: ExperiencePost?,
            val right: ExperiencePost?
        ) : MomentRowBlock()
        data object LoadingFooter : MomentRowBlock()
    }

    private class ExperienceMomentMosaicAdapter(
        private val onSlotClick: (ExperiencePost?, String) -> Unit,
        private val onSlotLongPress: (ExperiencePost?, String) -> Unit,
        private val onOverlayComment: (ExperiencePost?) -> Unit,
        private val onOverlayLike: (ExperiencePost?) -> ExperiencePost?,
        private val onOverlayShare: (ExperiencePost?) -> Unit,
        private val onOverlayMore: (ExperiencePost?) -> Unit,
        private val onOverlayAuthorClick: (String, String) -> Unit
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        companion object {
            private const val VIEW_TYPE_3X3 = 0
            private const val VIEW_TYPE_2X2_LEFT = 1
            private const val VIEW_TYPE_1X1_TRIPLE = 2
            private const val VIEW_TYPE_LOADING = 3

            private fun bindMomentCell(
                card: MaterialCardView,
                initialPost: ExperiencePost?,
                sizeLabel: String,
                overlaysVisible: Boolean,
                currentUid: String,
                profiles: Map<String, UserProfile>,
                onSlotClick: (ExperiencePost?, String) -> Unit,
                onSlotLongPress: (ExperiencePost?, String) -> Unit,
                onOverlayComment: (ExperiencePost?) -> Unit,
                onOverlayLike: (ExperiencePost?) -> ExperiencePost?,
                onOverlayShare: (ExperiencePost?) -> Unit,
                onOverlayMore: (ExperiencePost?) -> Unit,
                onOverlayAuthorClick: (String, String) -> Unit
            ) {
                var boundPost = initialPost
                val density = card.resources.displayMetrics.density
                val ivMedia: ImageView = card.findViewById(R.id.ivMomentCellMedia)
                val tvTextOnly: TextView = card.findViewById(R.id.tvMomentCellTextOnly)
                val llPlaceholder: View = card.findViewById(R.id.llMomentCellPlaceholder)
                val ivPlaceholderIcon: ImageView = card.findViewById(R.id.ivMomentCellPlaceholderIcon)
                val tvPlaceholder: TextView = card.findViewById(R.id.tvMomentCellPlaceholder)
                val tvBadge: TextView = card.findViewById(R.id.tvMomentCellBadge)
                val tvAiBadge: TextView = card.findViewById(R.id.tvMomentCellAiBadge)
                val tvAuthor: TextView = card.findViewById(R.id.tvMomentCellAuthor)

                val llTopOverlay: View = card.findViewById(R.id.llMomentCellTopOverlay)
                val cvAvatarWrap: MaterialCardView = card.findViewById(R.id.cvMomentCellOverlayAvatarWrap)
                val ivOverlayAvatar: ImageView = card.findViewById(R.id.ivMomentCellOverlayAvatar)
                val tvOverlayName: TextView = card.findViewById(R.id.tvMomentCellOverlayName)
                val tvOverlayDate: TextView = card.findViewById(R.id.tvMomentCellOverlayDate)
                val llBottomOverlay: View = card.findViewById(R.id.llMomentCellBottomOverlay)
                val llOverlayActions: View = card.findViewById(R.id.llMomentCellOverlayActions)
                val btnOverlayComment: ImageButton = card.findViewById(R.id.btnMomentCellOverlayComment)
                val btnOverlayLike: ImageButton = card.findViewById(R.id.btnMomentCellOverlayLike)
                val btnOverlayShare: ImageButton = card.findViewById(R.id.btnMomentCellOverlayShare)
                val btnOverlayMore: ImageButton = card.findViewById(R.id.btnMomentCellOverlayMore)

                val isCompact = (sizeLabel == "1x1")
                val avatarDp = if (isCompact) 18 else 22
                val avatarPx = (avatarDp * density).toInt()
                cvAvatarWrap.layoutParams = cvAvatarWrap.layoutParams.apply {
                    width = avatarPx
                    height = avatarPx
                }
                cvAvatarWrap.radius = avatarPx / 2f
                tvOverlayName.textSize = if (isCompact) 10f else 11f
                tvOverlayDate.textSize = if (isCompact) 8.5f else 9.5f
                llOverlayActions.layoutParams = llOverlayActions.layoutParams.apply {
                    height = ((if (isCompact) 28 else 34) * density).toInt()
                }
                val actionPad = ((if (isCompact) 5 else 7) * density).toInt()
                listOf(btnOverlayComment, btnOverlayLike, btnOverlayShare, btnOverlayMore).forEach { btn ->
                    btn.setPadding(actionPad, actionPad, actionPad, actionPad)
                }

                fun updateOverlayLikeTint() {
                    val p = boundPost
                    val selectedRed = ExperienceProfileHelper.resolveAttrColor(
                        card.context,
                        R.attr.selected_red,
                        Color.parseColor("#CC0000")
                    )
                    val liked = p != null && currentUid.isNotBlank() && p.likedBy.contains(currentUid)
                    btnOverlayLike.imageTintList = ColorStateList.valueOf(if (liked) selectedRed else Color.WHITE)
                }

                if (boundPost == null) {
                    card.strokeColor = Color.parseColor("#4D888888")
                    llPlaceholder.visibility = View.VISIBLE
                    ivPlaceholderIcon.visibility = View.VISIBLE
                    tvPlaceholder.text = if (isCompact) "Moment\n1x1" else "Cloud-Moment\n$sizeLabel"
                    ivMedia.visibility = View.GONE
                    tvTextOnly.visibility = View.GONE
                    tvBadge.visibility = View.GONE
                    tvAiBadge.visibility = View.GONE
                    tvAuthor.tag = false
                    tvAuthor.visibility = View.GONE

                    cvAvatarWrap.setOnClickListener(null)
                    ivOverlayAvatar.setOnClickListener(null)
                    tvOverlayName.setOnClickListener(null)
                    tvAuthor.setOnClickListener(null)
                    cvAvatarWrap.isClickable = false
                    ivOverlayAvatar.isClickable = false
                    tvOverlayName.isClickable = false
                    tvAuthor.isClickable = false

                    UserUIHelper.loadProfileAvatarUrl(ivOverlayAvatar, null, defaultPaddingDp = 4)
                    tvOverlayName.text = "Anzeigename"
                    tvOverlayDate.text = "Datum"
                } else {
                    val post = boundPost!!
                    card.strokeColor = Color.parseColor("#33888888")
                    llPlaceholder.visibility = View.GONE
                    tvAiBadge.visibility = if (post.isAiGenerated) View.VISIBLE else View.GONE
                    val firstUrl = post.mediaUrls.firstOrNull().orEmpty()
                    if (firstUrl.isNotBlank()) {
                        ivMedia.visibility = View.VISIBLE
                        tvTextOnly.visibility = View.GONE
                        Glide.with(card).load(firstUrl).centerCrop().into(ivMedia)
                        if (post.mediaUrls.size > 1) {
                            tvBadge.visibility = View.VISIBLE
                            tvBadge.text = "1/${post.mediaUrls.size}"
                        } else if (firstUrl.contains(".gif", ignoreCase = true)) {
                            tvBadge.visibility = View.VISIBLE
                            tvBadge.text = "GIF"
                        } else {
                            tvBadge.visibility = View.GONE
                        }
                    } else {
                        ivMedia.visibility = View.GONE
                        tvBadge.visibility = View.GONE
                        tvTextOnly.visibility = View.VISIBLE
                        tvTextOnly.text = post.caption.ifBlank { "Moment" }
                    }
                    tvAuthor.tag = true
                    tvAuthor.text = "${post.authorName} · Likes: ${post.likesCount} · Komm.: ${post.commentsCount}"
                    tvAuthor.visibility = if (overlaysVisible) View.GONE else View.VISIBLE

                    val profile = profiles[post.authorUid]
                    if (profile != null) {
                        UserUIHelper.loadProfileAvatar(ivOverlayAvatar, profile, 4)
                        tvOverlayName.text = profile.view_username.ifBlank { post.authorName }
                    } else {
                        UserUIHelper.loadProfileAvatarUrl(ivOverlayAvatar, null, defaultPaddingDp = 4)
                        tvOverlayName.text = post.authorName
                    }
                    tvOverlayDate.text = ExperienceProfileHelper.formatShortDate(post.timestamp)

                    if (post.authorUid.isNotBlank()) {
                        val openAuthor = View.OnClickListener {
                            onOverlayAuthorClick(post.authorUid, tvOverlayName.text.toString())
                        }
                        cvAvatarWrap.setOnClickListener(openAuthor)
                        ivOverlayAvatar.setOnClickListener(openAuthor)
                        tvOverlayName.setOnClickListener(openAuthor)
                        tvAuthor.setOnClickListener(openAuthor)
                    } else {
                        cvAvatarWrap.setOnClickListener(null)
                        ivOverlayAvatar.setOnClickListener(null)
                        tvOverlayName.setOnClickListener(null)
                        tvAuthor.setOnClickListener(null)
                        cvAvatarWrap.isClickable = false
                        ivOverlayAvatar.isClickable = false
                        tvOverlayName.isClickable = false
                        tvAuthor.isClickable = false
                    }
                }
                updateOverlayLikeTint()

                llTopOverlay.animate().cancel()
                llBottomOverlay.animate().cancel()
                llTopOverlay.translationY = 0f
                llBottomOverlay.translationY = 0f
                llTopOverlay.alpha = 1f
                llBottomOverlay.alpha = 1f
                llTopOverlay.visibility = if (overlaysVisible) View.VISIBLE else View.GONE
                llBottomOverlay.visibility = if (overlaysVisible) View.VISIBLE else View.GONE

                btnOverlayComment.setOnClickListener { onOverlayComment(boundPost) }
                btnOverlayLike.setOnClickListener {
                    boundPost = onOverlayLike(boundPost)
                    updateOverlayLikeTint()
                    boundPost?.let { tvAuthor.text = "${it.authorName} · Likes: ${it.likesCount} · Komm.: ${it.commentsCount}" }
                }
                btnOverlayShare.setOnClickListener { onOverlayShare(boundPost) }
                btnOverlayMore.setOnClickListener { onOverlayMore(boundPost) }

                card.setOnClickListener { onSlotClick(boundPost, sizeLabel) }
                card.setOnLongClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    onSlotLongPress(boundPost, sizeLabel)
                    true
                }
            }
        }

        private var blocks: List<MomentRowBlock> = emptyList()
        private var overlaysVisible: Boolean = false
        private var currentUid: String = ""
        private var authorProfiles: Map<String, UserProfile> = emptyMap()

        fun submitBlocks(
            list: List<MomentRowBlock>,
            showOverlays: Boolean,
            myUid: String,
            profiles: Map<String, UserProfile>
        ) {
            blocks = list
            overlaysVisible = showOverlays
            currentUid = myUid
            authorProfiles = profiles
            notifyDataSetChanged()
        }

        fun updateOverlaysFlagOnly(visible: Boolean) {
            overlaysVisible = visible
        }

        override fun getItemViewType(position: Int): Int = when (blocks[position]) {
            is MomentRowBlock.Full3x3 -> VIEW_TYPE_3X3
            is MomentRowBlock.Mosaic2x2Left -> VIEW_TYPE_2X2_LEFT
            is MomentRowBlock.Row1x1Triple -> VIEW_TYPE_1X1_TRIPLE
            MomentRowBlock.LoadingFooter -> VIEW_TYPE_LOADING
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return when (viewType) {
                VIEW_TYPE_3X3 -> Row3x3VH(inflater.inflate(R.layout.item_experience_moment_row_3x3, parent, false))
                VIEW_TYPE_2X2_LEFT -> Row2x2VH(inflater.inflate(R.layout.item_experience_moment_row_2x2, parent, false))
                VIEW_TYPE_1X1_TRIPLE -> Row1x1VH(inflater.inflate(R.layout.item_experience_moment_row_1x1, parent, false))
                else -> LoadingVH(inflater.inflate(R.layout.item_experience_moment_loading, parent, false))
            }
        }

        override fun getItemCount(): Int = blocks.size

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val block = blocks[position]) {
                is MomentRowBlock.Full3x3 -> (holder as? Row3x3VH)?.bind(
                    block, overlaysVisible, currentUid, authorProfiles,
                    onSlotClick, onSlotLongPress, onOverlayComment, onOverlayLike, onOverlayShare, onOverlayMore, onOverlayAuthorClick
                )
                is MomentRowBlock.Mosaic2x2Left -> (holder as? Row2x2VH)?.bind(
                    block, overlaysVisible, currentUid, authorProfiles,
                    onSlotClick, onSlotLongPress, onOverlayComment, onOverlayLike, onOverlayShare, onOverlayMore, onOverlayAuthorClick
                )
                is MomentRowBlock.Row1x1Triple -> (holder as? Row1x1VH)?.bind(
                    block, overlaysVisible, currentUid, authorProfiles,
                    onSlotClick, onSlotLongPress, onOverlayComment, onOverlayLike, onOverlayShare, onOverlayMore, onOverlayAuthorClick
                )
                MomentRowBlock.LoadingFooter -> Unit
            }
        }

        class Row3x3VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val card3x3: MaterialCardView = itemView.findViewById(R.id.cardMoment3x3)
            fun bind(
                block: MomentRowBlock.Full3x3,
                overlaysVisible: Boolean,
                currentUid: String,
                profiles: Map<String, UserProfile>,
                onSlotClick: (ExperiencePost?, String) -> Unit,
                onSlotLongPress: (ExperiencePost?, String) -> Unit,
                onOverlayComment: (ExperiencePost?) -> Unit,
                onOverlayLike: (ExperiencePost?) -> ExperiencePost?,
                onOverlayShare: (ExperiencePost?) -> Unit,
                onOverlayMore: (ExperiencePost?) -> Unit,
                onOverlayAuthorClick: (String, String) -> Unit
            ) {
                bindMomentCell(
                    card3x3, block.post, "3x3", overlaysVisible, currentUid, profiles,
                    onSlotClick, onSlotLongPress, onOverlayComment, onOverlayLike, onOverlayShare, onOverlayMore, onOverlayAuthorClick
                )
            }
        }

        class Row2x2VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val cardLeft2x2: MaterialCardView = itemView.findViewById(R.id.cardMoment2x2Left)
            private val cardTopRight1x1: MaterialCardView = itemView.findViewById(R.id.cardMoment2x2TopRight)
            private val cardBottomRight1x1: MaterialCardView = itemView.findViewById(R.id.cardMoment2x2BottomRight)
            fun bind(
                block: MomentRowBlock.Mosaic2x2Left,
                overlaysVisible: Boolean,
                currentUid: String,
                profiles: Map<String, UserProfile>,
                onSlotClick: (ExperiencePost?, String) -> Unit,
                onSlotLongPress: (ExperiencePost?, String) -> Unit,
                onOverlayComment: (ExperiencePost?) -> Unit,
                onOverlayLike: (ExperiencePost?) -> ExperiencePost?,
                onOverlayShare: (ExperiencePost?) -> Unit,
                onOverlayMore: (ExperiencePost?) -> Unit,
                onOverlayAuthorClick: (String, String) -> Unit
            ) {
                bindMomentCell(
                    cardLeft2x2, block.left2x2, "2x2", overlaysVisible, currentUid, profiles,
                    onSlotClick, onSlotLongPress, onOverlayComment, onOverlayLike, onOverlayShare, onOverlayMore, onOverlayAuthorClick
                )
                bindMomentCell(
                    cardTopRight1x1, block.topRight1x1, "1x1", overlaysVisible, currentUid, profiles,
                    onSlotClick, onSlotLongPress, onOverlayComment, onOverlayLike, onOverlayShare, onOverlayMore, onOverlayAuthorClick
                )
                bindMomentCell(
                    cardBottomRight1x1, block.bottomRight1x1, "1x1", overlaysVisible, currentUid, profiles,
                    onSlotClick, onSlotLongPress, onOverlayComment, onOverlayLike, onOverlayShare, onOverlayMore, onOverlayAuthorClick
                )
            }
        }

        class Row1x1VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val cardLeft: MaterialCardView = itemView.findViewById(R.id.cardMoment1x1Left)
            private val cardCenter: MaterialCardView = itemView.findViewById(R.id.cardMoment1x1Center)
            private val cardRight: MaterialCardView = itemView.findViewById(R.id.cardMoment1x1Right)
            fun bind(
                block: MomentRowBlock.Row1x1Triple,
                overlaysVisible: Boolean,
                currentUid: String,
                profiles: Map<String, UserProfile>,
                onSlotClick: (ExperiencePost?, String) -> Unit,
                onSlotLongPress: (ExperiencePost?, String) -> Unit,
                onOverlayComment: (ExperiencePost?) -> Unit,
                onOverlayLike: (ExperiencePost?) -> ExperiencePost?,
                onOverlayShare: (ExperiencePost?) -> Unit,
                onOverlayMore: (ExperiencePost?) -> Unit,
                onOverlayAuthorClick: (String, String) -> Unit
            ) {
                bindMomentCell(
                    cardLeft, block.left, "1x1", overlaysVisible, currentUid, profiles,
                    onSlotClick, onSlotLongPress, onOverlayComment, onOverlayLike, onOverlayShare, onOverlayMore, onOverlayAuthorClick
                )
                bindMomentCell(
                    cardCenter, block.center, "1x1", overlaysVisible, currentUid, profiles,
                    onSlotClick, onSlotLongPress, onOverlayComment, onOverlayLike, onOverlayShare, onOverlayMore, onOverlayAuthorClick
                )
                bindMomentCell(
                    cardRight, block.right, "1x1", overlaysVisible, currentUid, profiles,
                    onSlotClick, onSlotLongPress, onOverlayComment, onOverlayLike, onOverlayShare, onOverlayMore, onOverlayAuthorClick
                )
            }
        }

        class LoadingVH(itemView: View) : RecyclerView.ViewHolder(itemView)
    }

    private class ExperiencePostAdapter(
        private val onLikeClick: (ExperiencePost) -> Unit,
        private val onAuthorClick: ((ExperiencePost) -> Unit)? = null
    ) : RecyclerView.Adapter<ExperiencePostAdapter.VH>() {

        private var items: List<ExperiencePost> = emptyList()
        private var clipsMode: Boolean = false
        private var currentUid: String = ""
        private val carouselIndexMap = HashMap<String, Int>()

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_experience_post, parent, false)
            return VH(view)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            holder.bind(items[position], clipsMode, currentUid, carouselIndexMap, onLikeClick, onAuthorClick)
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
                onLikeClick: (ExperiencePost) -> Unit,
                onAuthorClick: ((ExperiencePost) -> Unit)? = null
            ) {
                tvAuthor.text = post.authorName
                if (onAuthorClick != null && post.authorUid.isNotBlank()) {
                    tvAuthor.setOnClickListener { onAuthorClick(post) }
                } else {
                    tvAuthor.setOnClickListener(null)
                    tvAuthor.isClickable = false
                }
                val timeStr = if (post.timestamp > 0L) {
                    SimpleDateFormat("dd.MM, HH:mm", Locale.GERMAN).format(Date(post.timestamp))
                } else "gerade eben"
                tvMeta.text = listOfNotNull(post.studioName.takeIf { it.isNotBlank() }, timeStr).joinToString(" · ")
                val isVideoPost = (post.type == "video_feed" || post.type == "clips")
                tvTypeChip.text = when {
                    isVideoPost -> "Feed"
                    post.mediaUrls.size > 1 -> "Karussell"
                    post.mediaUrls.firstOrNull()?.contains(".gif", ignoreCase = true) == true -> "GIF"
                    else -> "Moments"
                }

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
