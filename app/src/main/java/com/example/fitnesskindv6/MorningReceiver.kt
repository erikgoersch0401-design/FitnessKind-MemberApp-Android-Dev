package com.example.fitnesskindv6

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.fitnesskindv6.ai.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class MorningReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val db = AppDatabase.getDatabase(context)
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.GERMAN)
        val today = sdf.format(Date())

        CoroutineScope(Dispatchers.IO).launch {
            val plan = db.calendarDao().getPlanForDate(today)
            if (plan != null) {
                // Fetch simulated occupancy for favorite studio or first available
                val studio = db.studioDao().getFavoriteStudio() ?: db.studioDao().getAllStudios().firstOrNull()
                val occupancyInfo = if (studio != null) {
                    val timeSeed = System.currentTimeMillis() / (10 * 60 * 1000)
                    val occupancy = (studio.name.hashCode() + timeSeed.toInt()).let { if (it < 0) -it else it } % 60
                    val status = when {
                        occupancy <= 15 -> "wenig besucht"
                        occupancy <= 30 -> "gut besucht"
                        occupancy <= 50 -> "stark besucht"
                        else -> "voll"
                    }
                    "\n\nDein Studio (${studio.name}) ist aktuell $status."
                } else ""

                NotificationHelper.showNotification(
                    context,
                    "Guten Morgen! 🏋️",
                    "Dein heutiger Plan: ${plan.planName}.$occupancyInfo",
                    1003
                )
            }
        }
    }
}
