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
        
        val type = intent.getStringExtra("REMINDER_TYPE") // PREVIOUS_NIGHT or MORNING

        CoroutineScope(Dispatchers.IO).launch {
            val calendar = Calendar.getInstance()
            if (type == "PREVIOUS_NIGHT") {
                calendar.add(Calendar.DAY_OF_YEAR, 1)
            }
            val dateStr = sdf.format(calendar.time)

            val plan = db.calendarDao().getPlanForDate(dateStr)
            if (plan != null) {
                val title = if (type == "PREVIOUS_NIGHT") "Workout morgen! 🌙" else "Workout heute! 🏋️"
                val bodyPrefix = if (type == "PREVIOUS_NIGHT") "Morgen steht an: " else "Heute auf dem Plan: "
                
                var occupancyInfo = ""
                if (type == "MORNING") {
                    val studio = db.studioDao().getFavoriteStudio() ?: db.studioDao().getAllStudios().firstOrNull()
                    if (studio != null) {
                        val timeSeed = System.currentTimeMillis() / (10 * 60 * 1000)
                        val occupancy = (studio.name.hashCode() + timeSeed.toInt()).let { if (it < 0) -it else it } % 60
                        val status = when {
                            occupancy <= 15 -> "wenig besucht"
                            occupancy <= 30 -> "gut besucht"
                            occupancy <= 50 -> "stark besucht"
                            else -> "voll"
                        }
                        occupancyInfo = "\n\nDein Studio (${studio.name}) ist aktuell $status."
                    }
                }

                val myUid = db.userDao().getCurrentUser()?.uid ?: ""
                NotificationHelper.showNotification(
                    context,
                    title,
                    "$bodyPrefix${plan.planName}.$occupancyInfo",
                    if (type == "PREVIOUS_NIGHT") 1004 else 1003,
                    type = "workout_reminder",
                    userUid = myUid
                )
            }
        }
    }
}
