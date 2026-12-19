package com.example.fitnesskindv6

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.fitnesskindv6.ai.NotificationHelper
import java.util.concurrent.TimeUnit

/**
 * Prüft im Hintergrund periodisch auf neue FitnessKind-Android-Updates und
 * benachrichtigt den Nutzer, sofern "App-Updates" im Benachrichtigungen-Menü aktiv ist.
 */
class AppUpdateCheckWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        if (!NotificationHelper.isAppUpdateNotificationEnabled(applicationContext)) {
            return Result.success()
        }
        return try {
            AppUpdateHelper.checkForUpdatesNow(applicationContext, isManual = false, fromWorker = true)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "fitnesskind_android_update_check"

        fun syncSchedule(context: Context) {
            val wm = WorkManager.getInstance(context.applicationContext)
            if (!NotificationHelper.isAppUpdateNotificationEnabled(context)) {
                wm.cancelUniqueWork(UNIQUE_WORK_NAME)
                NotificationHelper.cancelAppUpdateNotification(context)
                return
            }
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<AppUpdateCheckWorker>(6, TimeUnit.HOURS)
                .setConstraints(constraints)
                .addTag(UNIQUE_WORK_NAME)
                .build()
            wm.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
