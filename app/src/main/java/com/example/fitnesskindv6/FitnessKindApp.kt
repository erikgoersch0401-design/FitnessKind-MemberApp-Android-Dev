package com.example.fitnesskindv6

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.*
import java.util.concurrent.TimeUnit

class FitnessKindApp : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob())

    override fun onCreate() {
        super.onCreate()
        ThemeHelper.applyTheme(this)
        AppLanguageManager.init(this)

        val db = AppDatabase.getDatabase(this)

        // Echtzeit-Cloud-Sync mit Firebase Firestore (WebTool FK) starten
        CloudContentSyncManager.startRealtimeSync(this)
        AppLanguageManager.startRealtimeSync(this)
        UserUIHelper.ensureCategoryPhotoSync()
        AccountSessionMonitor.init(this)
        CloudNotificationManager.startListening(this)

        applicationScope.launch {
            // 1. Alte Admin-Reste aus der lokalen DB entfernen (wird jetzt nur noch über Cloud/Login gesteuert)
            db.userDao().deleteUserByUsername("FitnessKing")
            db.userDao().deleteUserByUsername("Admin")
            
            // 2. Muskel-Übungs-Datenbank initial befüllen (für Schritt 4)
            prepopulateMuscles(db)

            // 3. Morning Notification einplanen
            scheduleMorningNotification()
        }

        setupLifecycleObserver()
        registerUpdaterLifecycleCallbacks()
    }

    private fun registerUpdaterLifecycleCallbacks() {
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) {}
            override fun onActivityStarted(activity: android.app.Activity) {
                SystemBarInsetsHelper.applySafeSystemInsetsIfNeeded(activity)
                AppLanguageManager.applyToActivity(activity)
            }
            override fun onActivityResumed(activity: android.app.Activity) {
                AppLanguageManager.applyToActivity(activity)
                if (activity is androidx.appcompat.app.AppCompatActivity) {
                    AppUpdateHelper.handleActivityResumed(activity)
                }
            }
            override fun onActivityPaused(activity: android.app.Activity) {}
            override fun onActivityStopped(activity: android.app.Activity) {}
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) {}
            override fun onActivityDestroyed(activity: android.app.Activity) {}
        })
    }

    private fun setupLifecycleObserver() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                // App comes to foreground
                cancelOfflineWorker()
                setUserOnlineStatus(true)
                AccountSessionMonitor.ensureMonitoringAndVerify(this@FitnessKindApp, forceServerCheck = true)
            }

            override fun onStop(owner: LifecycleOwner) {
                // App goes to background
                scheduleOfflineWorker()
            }
        })
    }

    private fun setUserOnlineStatus(isOnline: Boolean) {
        val sharedPref = getSharedPreferences("user_data", Context.MODE_PRIVATE)
        val uid = sharedPref.getString("uid", null)
        if (uid != null) {
            Firebase.firestore.collection("users").document(uid)
                .update("isOnline", isOnline)
                .addOnFailureListener { /* Dokument wurde evtl. entfernt – kein Absturz */ }
        }
    }

    private fun scheduleOfflineWorker() {
        val sharedPref = getSharedPreferences("user_data", Context.MODE_PRIVATE)
        val uid = sharedPref.getString("uid", null) ?: return

        val data = Data.Builder()
            .putString("uid", uid)
            .build()

        val request = OneTimeWorkRequestBuilder<StatusWorker>()
            .setInitialDelay(20, TimeUnit.SECONDS)
            .setInputData(data)
            .addTag("offline_worker")
            .build()

        WorkManager.getInstance(this).enqueue(request)
    }

    private fun cancelOfflineWorker() {
        WorkManager.getInstance(this).cancelAllWorkByTag("offline_worker")
    }

    fun scheduleMorningNotification() {
        val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        
        // 1. Reminder for 22:00 (Previous Night)
        val nightIntent = Intent(this, MorningReceiver::class.java).apply {
            putExtra("REMINDER_TYPE", "PREVIOUS_NIGHT")
        }
        val nightPending = PendingIntent.getBroadcast(
            this, 1, nightIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val nightCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 22)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
        }
        if (nightCal.timeInMillis <= System.currentTimeMillis()) nightCal.add(Calendar.DAY_OF_YEAR, 1)
        
        alarmManager.setInexactRepeating(AlarmManager.RTC_WAKEUP, nightCal.timeInMillis, AlarmManager.INTERVAL_DAY, nightPending)

        // 2. Reminder for 06:00 (Morning Of)
        val morningIntent = Intent(this, MorningReceiver::class.java).apply {
            putExtra("REMINDER_TYPE", "MORNING")
        }
        val morningPending = PendingIntent.getBroadcast(
            this, 2, morningIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val morningCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 6)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
        }
        if (morningCal.timeInMillis <= System.currentTimeMillis()) morningCal.add(Calendar.DAY_OF_YEAR, 1)

        alarmManager.setInexactRepeating(AlarmManager.RTC_WAKEUP, morningCal.timeInMillis, AlarmManager.INTERVAL_DAY, morningPending)
    }

    private suspend fun prepopulateMuscles(db: AppDatabase) {
        val existing = db.muscleDao().getAllMuscles()
        if (existing.isEmpty()) {
            val muscleData = listOf(
                // Geräte (Matrix G3 Serie Fokus)
                MuscleEntity(name = "Brust (Matrix G3)", category = "Geräte", exercises = "Chest Press, Pectoral Fly, Incline Press, Dip/Chin Assist"),
                MuscleEntity(name = "Rücken (Matrix G3)", category = "Geräte", exercises = "Lat Pulldown, Seated Row, Back Extension, Butterfly Reverse, Dip/Chin Assist"),
                MuscleEntity(name = "Beine (Matrix G3)", category = "Geräte", exercises = "Leg Press, Leg Extension, Seated Leg Curl, Hip Adductor, Hip Abductor, Calf Press"),
                MuscleEntity(name = "Arme (Matrix G3)", category = "Geräte", exercises = "Biceps Curl, Triceps Extension, Dip/Chin Assist"),
                MuscleEntity(name = "Schultern (Matrix G3)", category = "Geräte", exercises = "Shoulder Press, Lateral Raise, Butterfly Reverse"),
                MuscleEntity(name = "Bauch / Rumpf (Matrix G3)", category = "Geräte", exercises = "Abdominal Crunch, Rotary Torso"),

                // Kabelturm
                MuscleEntity(name = "Kabelturm", category = "Kabelturm", exercises = "Latzug am Kabel, Trizepsdrücken Kabel, Rudern Kabel, Cable Cross, Facepulls"),

                // Cardio
                MuscleEntity(name = "Cardio", category = "Cardio", exercises = "Laufband, Crosstrainer, Liegeergometer, Upright Bike, Stairmaster, Ruderergometer"),

                // Freihantel / Eigengewicht
                MuscleEntity(name = "Brust (Frei)", category = "Frei", exercises = "Bankdrücken LH, Schrägbankdrücken KH, Liegestütze, Fliegende KH"),
                MuscleEntity(name = "Rücken (Frei)", category = "Frei", exercises = "Klimmzüge, Kreuzheben, LH-Rudern, Einarmiges KH-Rudern"),
                MuscleEntity(name = "Beine (Frei)", category = "Frei", exercises = "Kniebeugen, Ausfallschritte, Wadenheben stehend, Stiff Leg Deadlift"),
                MuscleEntity(name = "Arme (Frei)", category = "Frei", exercises = "Bizeps-Curls KH, Hammer-Curls, Trizeps-Dips, French Press"),
                MuscleEntity(name = "Schultern (Frei)", category = "Frei", exercises = "Schulterdrücken KH, Seitheben KH, Frontheben, Facepulls"),
                MuscleEntity(name = "Bauch (Frei)", category = "Frei", exercises = "Crunches, Beinheben hängend, Planks, Russian Twist")
            )
            db.muscleDao().insertMuscles(muscleData)
        }
    }
}