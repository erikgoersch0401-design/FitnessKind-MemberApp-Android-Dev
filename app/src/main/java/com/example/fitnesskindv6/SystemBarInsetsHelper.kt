package com.example.fitnesskindv6

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.max

/**
 * Zentrale Systemleisten-, Kamera-Aussparungs- & Tastatur-Absicherung fuer Android 15/16 (targetSdk 36).
 *
 * Verhindert ueber alle Activities und Menues der App hinweg, dass Titel, Knoepfe, Suchleisten,
 * Eingabefelder, Karten oder untere Aktionszeilen unter Statusleiste, Display-Cutout (Kamera),
 * Gestenbalken, Drei-Knopf-Navigation oder geoeffneter Tastatur verschwinden.
 * Verwendet ausschliesslich echte Android WindowInsetsCompat-Werte statt geratener Pixel-Abstaende.
 */
object SystemBarInsetsHelper {

    private const val TAG_APPLIED_KEY = 0x53424948 // "SBIH"

    /**
     * Activities, die bereits eine eigene, fein abgestimmte WindowInsets-Steuerung im eigenen Code besitzen.
     * Alle uebrigen Activities (u. a. DirectChatActivity, GroupChatActivity, CommunityMapActivity,
     * OtherUserProfileActivity, ActiveTrainingActivity, CreateTrainingPlanActivity, TrainingPlanAssistantActivity,
     * ExperienceActivity, CheckInHistoryActivity, ContestActivity, WettkampfActivity, WettkampfSearchActivity,
     * NewsDetailActivity, StudioMapActivity, VoucherActivity, AdminExerciseManagementActivity,
     * DashboardActivity, MigrationActivity, JoinActivity) werden zentral abgesichert.
     */
    private val CUSTOM_INSET_ACTIVITIES = setOf(
        "ProfileActivity",
        "IronSoulActivity",
        "AdminContestActivity",
        "AdminCourseActivity",
        "AdminMembershipActivity",
        "AdminNewsActivity",
        "AdminSettingsActivity",
        "AdminStudioActivity",
        "AdminSupportActivity",
        "AdminTrainingPlansActivity",
        "AdminUserManagementActivity",
        "AgileaInfoActivity",
        "BitMeEditorActivity",
        "ChatImageViewerActivity",
        "EditMembershipActivity",
        "ExperiencePostComposeActivity",
        "LoginActivity",
        "LoginFormActivity",
        "MediaPreviewActivity",
        "MessagesActivity",
        "OtherUserStudiosActivity",
        "OwnMembershipDetailsActivity",
        "RegisterActivity",
        "SearchTrainingPlansActivity",
        "StudiosActivity",
        "TrainingCalendarActivity",
        "TrainingsplaeneActivity",
        "VitalwerteActivity",
        "WorkoutHistoryActivity"
    )

    private data class InitialPadding(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int
    )

    private val ALWAYS_DARK_HEADER_ACTIVITIES = setOf(
        "IronSoulActivity",
        "BitMeEditorActivity",
        "CommunityMapActivity",
        "ExperiencePostComposeActivity",
        "ChatImageViewerActivity",
        "MediaPreviewActivity"
    )

    fun syncSystemBarAppearance(activity: Activity) {
        val window = activity.window ?: return
        val decor = window.decorView ?: return
        val isDark = ThemeHelper.isDarkMode(activity) || activity.javaClass.simpleName in ALWAYS_DARK_HEADER_ACTIVITIES
        val controller = WindowCompat.getInsetsController(window, decor)
        controller.isAppearanceLightStatusBars = !isDark
        controller.isAppearanceLightNavigationBars = !isDark
    }

    fun applySafeSystemInsetsIfNeeded(activity: Activity) {
        syncSystemBarAppearance(activity)
        val simpleName = activity.javaClass.simpleName
        if (simpleName in CUSTOM_INSET_ACTIVITIES) return
        applySafeSystemInsets(activity, includeIme = simpleName != "MainActivity")
    }

    fun applySafeSystemInsets(activity: Activity, includeIme: Boolean = true) {
        val window = activity.window ?: return
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val root = content.getChildAt(0) ?: return
        if (root.getTag(TAG_APPLIED_KEY) != null) return

        WindowCompat.setDecorFitsSystemWindows(window, false)
        val initial = InitialPadding(
            left = root.paddingLeft,
            top = root.paddingTop,
            right = root.paddingRight,
            bottom = root.paddingBottom
        )
        root.setTag(TAG_APPLIED_KEY, initial)

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, windowInsets ->
            val base = (v.getTag(TAG_APPLIED_KEY) as? InitialPadding) ?: initial
            val safeBars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime: Insets = if (includeIme) {
                windowInsets.getInsets(WindowInsetsCompat.Type.ime())
            } else {
                Insets.NONE
            }
            v.setPadding(
                base.left + safeBars.left,
                base.top + safeBars.top,
                base.right + safeBars.right,
                base.bottom + max(safeBars.bottom, ime.bottom)
            )
            windowInsets
        }
        ViewCompat.requestApplyInsets(root)
    }

    /**
     * Komfort-Helper fuer Activities mit eigenem Root-View (z. B. IronSoulActivity).
     * Haelt Kopfzeile unter Statusleiste/Kamera und untere Knoepfe ueber Gestenbalken/3-Knopf-Leiste/Tastatur.
     */
    fun applyEdgeToEdgePadding(
        activity: Activity,
        rootView: View,
        topTarget: View? = null,
        bottomTarget: View? = null,
        includeIme: Boolean = true
    ) {
        WindowCompat.setDecorFitsSystemWindows(activity.window, false)
        val rootInit = InitialPadding(rootView.paddingLeft, rootView.paddingTop, rootView.paddingRight, rootView.paddingBottom)
        val topInit = topTarget?.let { InitialPadding(it.paddingLeft, it.paddingTop, it.paddingRight, it.paddingBottom) }
        val botInit = bottomTarget?.let { InitialPadding(it.paddingLeft, it.paddingTop, it.paddingRight, it.paddingBottom) }

        ViewCompat.setOnApplyWindowInsetsListener(rootView) { _, windowInsets ->
            val safe = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = if (includeIme) windowInsets.getInsets(WindowInsetsCompat.Type.ime()) else Insets.NONE
            val bottomInset = max(safe.bottom, ime.bottom)

            if (topTarget != null && bottomTarget != null && topInit != null && botInit != null) {
                rootView.setPadding(
                    rootInit.left + safe.left,
                    rootInit.top,
                    rootInit.right + safe.right,
                    rootInit.bottom
                )
                topTarget.setPadding(
                    topInit.left,
                    topInit.top + safe.top,
                    topInit.right,
                    topInit.bottom
                )
                bottomTarget.setPadding(
                    botInit.left,
                    botInit.top,
                    botInit.right,
                    botInit.bottom + bottomInset
                )
            } else {
                rootView.setPadding(
                    rootInit.left + safe.left,
                    rootInit.top + safe.top,
                    rootInit.right + safe.right,
                    rootInit.bottom + bottomInset
                )
            }
            WindowInsetsCompat.CONSUMED
        }
        ViewCompat.requestApplyInsets(rootView)
    }
}
