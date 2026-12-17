package com.example.fitnesskindv6

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

/**
 * Legacy-Einstiegspunkt für Experience: leitet direkt in den integrierten Community-Tab
 * (ProfileActivity mit statischer Navigationsleiste) weiter und hält die gemeinsamen
 * Datenmodelle ExperiencePost & ExperienceStory für Helper und Profile bereit.
 */
class ExperienceActivity : AppCompatActivity() {

    data class ExperiencePost(
        val id: String = "",
        val authorUid: String = "",
        val authorName: String = "Mitglied",
        val studioName: String = "",
        val location: String = "",
        val type: String = "moments", // "moments" / "feed" | "video_feed" / "clips"
        val mediaType: String = "image", // "image" | "gif" | "video"
        val caption: String = "",
        val mediaUrls: List<String> = emptyList(),
        val isAiGenerated: Boolean = false,
        val pollQuestion: String = "",
        val pollOptions: List<String> = emptyList(),
        val pollVotes: Map<String, Int> = emptyMap(),
        val taggedUids: List<String> = emptyList(),
        val taggedUsernames: List<String> = emptyList(),
        val timestamp: Long = 0L,
        val likesCount: Long = 0L,
        val commentsCount: Long = 0L,
        val likedBy: List<String> = emptyList()
    )

    data class ExperienceStory(
        val id: String = "",
        val authorUid: String = "",
        val authorName: String = "Mitglied",
        val authorPicUrl: String = "",
        val studioName: String = "",
        val text: String = "",
        val mediaUrl: String = "",
        val mediaType: String = "image", // "image" | "video" | "text"
        val timestamp: Long = 0L,
        val expiresAt: Long = 0L,
        val viewedBy: List<String> = emptyList()
    ) {
        fun effectiveExpiresAt(): Long =
            if (expiresAt > 0L) expiresAt else timestamp + 24L * 60L * 60L * 1000L

        fun isVideo(): Boolean =
            mediaType.equals("video", ignoreCase = true) ||
                mediaUrl.contains(".mp4", ignoreCase = true) ||
                mediaUrl.contains(".webm", ignoreCase = true) ||
                mediaUrl.contains(".mov", ignoreCase = true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val targetIntent = Intent(this, ProfileActivity::class.java).apply {
            putExtra("NAVIGATE_TO", "COMMUNITY")
            addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        }
        startActivity(targetIntent)
        finish()
    }
}
