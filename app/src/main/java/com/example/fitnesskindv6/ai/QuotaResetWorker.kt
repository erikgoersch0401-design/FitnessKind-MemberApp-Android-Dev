package com.example.fitnesskindv6.ai

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.fitnesskindv6.AppDatabase
import com.example.fitnesskindv6.R
import java.util.concurrent.TimeUnit

class QuotaResetWorker(appContext: Context, workerParams: WorkerParameters) :
    CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val apiKey = applicationContext.getString(R.string.gemini_api_key)
        val db = AppDatabase.getDatabase(applicationContext)
        val crownBot = CrownbotClient(apiKey, db)
        
        // Sende eine kleine Testnachricht zur Prüfung
        val response = crownBot.sendMessage("Ping")
        
        // Prüfung: Wenn kein SYSTEM_ERROR vorliegt, ist die Kommunikation wiederhergestellt
        return if (!response.startsWith("SYSTEM_ERROR:", ignoreCase = true)) {
            // Erfolg: API antwortet wieder
            val activeUserUid = db.userDao().getCurrentUser()?.uid ?: ""
            NotificationHelper.showNotification(
                applicationContext,
                "CrownBot ist wieder bereit! ⚡",
                "Dein tägliches Limit wurde zurückgesetzt. Lass uns gemeinsam an deinen Zielen arbeiten!",
                type = "ai_quota_reset",
                userUid = activeUserUid
            )
            Result.success()
        } else {
            // Immer noch ein Fehler oder Limit erreicht
            Result.failure()
        }
    }

    companion object {
        fun scheduleNextCheck(context: Context) {
            val workRequest = OneTimeWorkRequestBuilder<QuotaResetWorker>()
                .setInitialDelay(12, TimeUnit.HOURS)
                .addTag("quota_check")
                .build()
            
            WorkManager.getInstance(context).enqueue(workRequest)
        }
    }
}
