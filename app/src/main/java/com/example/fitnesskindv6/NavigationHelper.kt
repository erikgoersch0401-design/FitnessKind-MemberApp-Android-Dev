package com.example.fitnesskindv6

import android.app.Activity
import android.content.Intent
import android.view.View

object NavigationHelper {

    fun setupBottomNavigation(activity: Activity) {
        val navHome = activity.findViewById<View>(R.id.navHome)
        val navTraining = activity.findViewById<View>(R.id.navTraining)
        val navCommunity = activity.findViewById<View>(R.id.navCommunity)
        val navKiCoach = activity.findViewById<View>(R.id.navKiCoach)

        navHome?.setOnClickListener {
            navigateToTab(activity, "HOME")
        }
        navTraining?.setOnClickListener {
            navigateToTab(activity, "TRAINING")
        }
        navCommunity?.setOnClickListener {
            navigateToTab(activity, "COMMUNITY")
        }
        navKiCoach?.setOnClickListener {
            navigateToTab(activity, "CROWNBOT")
        }
    }

    private fun navigateToTab(activity: Activity, target: String) {
        val intent = Intent(activity, ProfileActivity::class.java).apply {
            putExtra("NAVIGATE_TO", target)
            addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        }
        activity.startActivity(intent)
    }
}
