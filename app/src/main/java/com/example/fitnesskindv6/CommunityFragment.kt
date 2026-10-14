package com.example.fitnesskindv6

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class CommunityFragment : Fragment() {

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        val view = inflater.inflate(R.layout.fragment_community, container, false)
        val db = AppDatabase.getDatabase(requireContext())

        val searchContainer = view.findViewById<View>(R.id.searchContainer)
        val cvFriends = view.findViewById<View>(R.id.cvFriends)
        val cvMessages = view.findViewById<View>(R.id.cvMessages)
        val cvMap = view.findViewById<View>(R.id.cvMap)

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

        return view
    }
}
