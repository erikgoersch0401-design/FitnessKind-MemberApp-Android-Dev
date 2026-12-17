package com.example.fitnesskindv6

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class CommunityFragment : Fragment() {

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.fragment_community, container, false)
        val db = AppDatabase.getDatabase(requireContext())

        val searchContainer = view.findViewById<View>(R.id.searchContainer)
        val cvFriends = view.findViewById<View>(R.id.cvFriends)
        val cvMessages = view.findViewById<View>(R.id.cvMessages)
        val cvMap = view.findViewById<View>(R.id.cvMap)
        val cvExperience = view.findViewById<View>(R.id.cvExperience)

        lifecycleScope.launch {
            val user = db.userDao().getCurrentUser()
            if (user != null && user.isGuest) {
                val guestOverlay = view.findViewById<View>(R.id.guestOverlay)
                guestOverlay.visibility = View.VISIBLE
                view.findViewById<View>(R.id.btnOverlayLogin).setOnClickListener {
                    val intent = Intent(requireContext(), JoinActivity::class.java)
                    startActivity(intent)
                }
            }
        }

        // Die Suchleiste öffnet jetzt direkt das CommunitySearchFragment (Full-Screen Slide-In)
        searchContainer.setOnClickListener {
            parentFragmentManager.beginTransaction()
                .setCustomAnimations(R.anim.slide_in_up, R.anim.no_animation, R.anim.no_animation, R.anim.slide_out_down)
                .add(R.id.fragment_container, CommunitySearchFragment())
                .addToBackStack("community_search")
                .commit()
        }

        // Freunde Button öffnet das FriendsBottomSheet
        cvFriends.setOnClickListener {
            MenuHelper.showFriendsMenu(requireContext(), viewLifecycleOwner)
        }

        cvMessages.setOnClickListener {
            val intent = Intent(requireContext(), MessagesActivity::class.java)
            startActivity(intent)
        }

        cvMap.setOnClickListener {
            val intent = Intent(requireContext(), CommunityMapActivity::class.java)
            startActivity(intent)
        }

        cvExperience.setOnClickListener {
            val intent = Intent(requireContext(), ExperienceActivity::class.java)
            startActivity(intent)
        }

        // Cloud Community-Hinweis live aus admin_config/global_dashboard beobachten
        val cardCommunityNotice = view.findViewById<View>(R.id.cardCommunityNotice)
        val tvNoticeTitle = view.findViewById<TextView>(R.id.tvCommunityNoticeTitle)
        val tvNoticeText = view.findViewById<TextView>(R.id.tvCommunityNoticeText)
        viewLifecycleOwner.lifecycleScope.launch {
            CloudContentSyncManager.dashboardConfig.collectLatest { config ->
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

        return view
    }

    override fun onResume() {
        super.onResume()
        updateMessengerCounter()
        updateFriendRequestCounter()
    }

    private fun updateFriendRequestCounter() {
        val tvCounter = view?.findViewById<TextView>(R.id.tvFriendsCounter) ?: return
        val db = Firebase.firestore
        val localDb = AppDatabase.getDatabase(requireContext())

        lifecycleScope.launch {
            val user = localDb.userDao().getCurrentUser() ?: return@launch
            val myUid = user.uid
            if (myUid.isEmpty()) return@launch

            db.collection("friendships")
                .whereEqualTo("toUid", myUid)
                .whereEqualTo("status", "pending")
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot == null) return@addSnapshotListener
                    val count = snapshot.size()
                    if (count > 0) {
                        tvCounter.visibility = View.VISIBLE
                        tvCounter.text = if (count > 9) "9+" else count.toString()
                    } else {
                        tvCounter.visibility = View.GONE
                    }
                }
        }
    }

    private fun updateMessengerCounter() {
        val tvCounter = view?.findViewById<TextView>(R.id.tvMessageCounter) ?: return
        val db = Firebase.firestore
        val localDb = AppDatabase.getDatabase(requireContext())
        
        lifecycleScope.launch {
            val user = localDb.userDao().getCurrentUser() ?: return@launch
            val myUid = user.uid
            if (myUid.isEmpty()) return@launch

            db.collection("direct_chats")
                .whereArrayContains("uids", myUid)
                .addSnapshotListener { snapshot, _ ->
                    if (snapshot == null) return@addSnapshotListener
                    
                    val count = snapshot.documents.count { doc ->
                        val isReadByMe = doc.getBoolean("readBy_$myUid") ?: true
                        !isReadByMe
                    }

                    if (count > 0) {
                        tvCounter.visibility = View.VISIBLE
                        tvCounter.text = if (count > 9) "9+" else count.toString()
                    } else {
                        tvCounter.visibility = View.GONE
                    }
                }
        }
    }
}
