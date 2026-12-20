package com.example.fitnesskindv6

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import java.util.Locale

class TrainingService : Service() {

    companion object {
        const val CHANNEL_ID = "TrainingServiceChannel"
        const val NOTIFICATION_ID = 101
        
        const val ACTION_START = "ACTION_START"
        const val ACTION_NEXT = "ACTION_NEXT"
        const val ACTION_PAUSE_RESUME = "ACTION_PAUSE_RESUME"
        const val ACTION_STOP = "ACTION_STOP"
        
        const val EXTRA_PLAN_NAME = "EXTRA_PLAN_NAME"
    }

    private val handler = Handler(Looper.getMainLooper())
    private val updateRunnable = object : Runnable {
        override fun run() {
            if (TrainingManager.isTrainingRunning) {
                updateNotification()
                handler.postDelayed(this, 1000)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val planName = intent?.getStringExtra(EXTRA_PLAN_NAME) ?: TrainingManager.planName

        when (action) {
            ACTION_START -> {
                startForegroundService(planName)
                handler.post(updateRunnable)
            }
            ACTION_NEXT -> {
                sendBroadcast(Intent("TRAINING_ACTION_NEXT"))
            }
            ACTION_PAUSE_RESUME -> {
                TrainingManager.isPaused = !TrainingManager.isPaused
                if (TrainingManager.isPaused) {
                    TrainingManager.lastPauseTimestamp = System.currentTimeMillis()
                } else {
                    val pauseDuration = System.currentTimeMillis() - TrainingManager.lastPauseTimestamp
                    TrainingManager.totalPausedTime += pauseDuration
                    if (TrainingManager.currentSectionStartTime > 0) {
                        TrainingManager.currentSectionStartTime += pauseDuration
                    }
                }
                sendBroadcast(Intent("TRAINING_ACTION_PAUSE_RESUME"))
                updateNotification()
            }
            ACTION_STOP -> {
                sendBroadcast(Intent("TRAINING_ACTION_STOP"))
                stopForeground(true)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundService(planName: String) {
        createNotificationChannel()
        val notification = buildNotification(planName, "Training gestartet")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification() {
        val planName = TrainingManager.planName
        
        val currentExercise = if (TrainingManager.currentExerciseIndex in TrainingManager.allExercises.indices) 
            TrainingManager.allExercises[TrainingManager.currentExerciseIndex] else null
            
        val sectionTitle = when {
            TrainingManager.isResting -> "Pause"
            currentExercise != null -> {
                if (currentExercise.type == ActiveExerciseAdapter.Type.EXERCISE) {
                    "${currentExercise.name} (Satz ${currentExercise.currentSet}/${currentExercise.totalSets})"
                } else {
                    currentExercise.name
                }
            }
            else -> "Training"
        }

        // Timer Berechnung
        val elapsed = if (TrainingManager.currentSectionStartTime > 0) {
            val totalSec = (System.currentTimeMillis() - TrainingManager.currentSectionStartTime) / 1000
            val remaining = (TrainingManager.currentSectionDurationMillis / 1000) - totalSec
            if (remaining > 0) {
                String.format(Locale.getDefault(), "%02d:%02d", remaining / 60, remaining % 60)
            } else "00:00"
        } else "--:--"

        val status = if (TrainingManager.isPaused) "Pausiert" else "Läuft: $elapsed"
        
        val notification = buildNotification(sectionTitle, status)
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    private fun buildNotification(title: String, content: String): Notification {
        val intent = Intent(this, ActiveTrainingActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)

        val nextIntent = Intent(this, TrainingService::class.java).apply { action = ACTION_NEXT }
        val nextPendingIntent = PendingIntent.getService(this, 1, nextIntent, PendingIntent.FLAG_IMMUTABLE)

        val pauseIntent = Intent(this, TrainingService::class.java).apply { action = ACTION_PAUSE_RESUME }
        val pausePendingIntent = PendingIntent.getService(this, 3, pauseIntent, PendingIntent.FLAG_IMMUTABLE)

        val stopIntent = Intent(this, TrainingService::class.java).apply { action = ACTION_STOP }
        val stopPendingIntent = PendingIntent.getService(this, 2, stopIntent, PendingIntent.FLAG_IMMUTABLE)

        val pauseIcon = if (TrainingManager.isPaused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(content)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(pendingIntent)
            .addAction(pauseIcon, if (TrainingManager.isPaused) "Fortsetzen" else "Pause", pausePendingIntent)
            .addAction(android.R.drawable.ic_media_next, "Weiter", nextPendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Beenden", stopPendingIntent)
            .setStyle(androidx.media.app.NotificationCompat.MediaStyle()
                .setShowActionsInCompactView(0, 1, 2))
            .setOngoing(true)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                "Training Service Channel",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(serviceChannel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}