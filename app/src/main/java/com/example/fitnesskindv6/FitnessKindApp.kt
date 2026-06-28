package com.example.fitnesskindv6

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.*

class FitnessKindApp : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob())

    override fun onCreate() {
        super.onCreate()
        ThemeHelper.applyTheme(this)

        val db = AppDatabase.getDatabase(this)

        applicationScope.launch {
            // 1. Admin Account sicherstellen
            val admin = db.userDao().getUserByUsername("FitnessKind")
            if (admin == null) {
                db.userDao().insertUser(User(
                    username = "FitnessKind",
                    displayName = "FitnessKind Admin",
                    bio = "Offizieller FitnessKind Account",
                    isVerified = true
                ))
            }

            // 2. Muskel-Übungs-Datenbank initial befüllen (für Schritt 4)
            prepopulateMuscles(db)

            // 3. Morning Notification einplanen
            scheduleMorningNotification()
        }
    }

    fun scheduleMorningNotification() {
        val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(this, MorningReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val calendar = Calendar.getInstance().apply {
            timeInMillis = System.currentTimeMillis()
            set(Calendar.HOUR_OF_DAY, 8)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
        }

        // Falls es schon nach 8 Uhr ist, für morgen planen
        if (calendar.timeInMillis <= System.currentTimeMillis()) {
            calendar.add(Calendar.DAY_OF_YEAR, 1)
        }

        alarmManager.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            calendar.timeInMillis,
            AlarmManager.INTERVAL_DAY,
            pendingIntent
        )
    }

    private suspend fun prepopulateMuscles(db: AppDatabase) {
        val existing = db.muscleDao().getAllMuscles()
        if (existing.isEmpty()) {
            val muscleData = listOf(
                // Geräte
                MuscleEntity(name = "Brust (Geräte)", category = "Geräte", exercises = "Brustpresse, Butterfly, Butterfly und Reverse, Dip/Chin- Assist-"),
                MuscleEntity(name = "Rücken (Geräte)", category = "Geräte", exercises = "Rückenzug (Latzug), Rudern sitzend, Rückenstrecker, Butterfly und Reverse, Dip/Chin- Assist-"),
                MuscleEntity(name = "Beine (Geräte)", category = "Geräte", exercises = "Beinstrecker, Beinbeuger liegend, Wadenpresse, Abduktionsmaschine, Adduktionsmaschine"),
                MuscleEntity(name = "Arme (Geräte)", category = "Geräte", exercises = "Bizepsmaschine, Trizepsmaschine, Dip/Chin- Assist-"),
                MuscleEntity(name = "Schultern (Geräte)", category = "Geräte", exercises = "Schulterpresse, Seitehebenmaschine"),
                MuscleEntity(name = "Bauch / Rumpf (Geräte)", category = "Geräte", exercises = "Bauchmuskelmaschine, Rotatory Torso, Bauchmuskelmaschine MX-S51"),

                // Kabelturm
                MuscleEntity(name = "Kabelturm Übungen", category = "Kabelturm", exercises = "latzug, Trizeps drücken, Rudern, Kabelziehen (Cabel Crossover)"),

                // Cardio
                MuscleEntity(name = "Cardio Geräte", category = "Cardio", exercises = "Crosstrainer, Liegeergometer, Laufband, Fahrradergometer, Spinningrad, Stairmaster (Treppensteigen), Ruderergometer, Performencetrainer"),

                // Zirkeltraining
                MuscleEntity(name = "Zirkeltraining", category = "Zirkeltraining", exercises = "Brustpresse im Zirkel, Abduktions und Adduktionsmaschine im Zirkel, Butterfly im Zirkel, Schulterpresse im Zirkel, Kniebeugenständer im Zirkel, Beinpresse im Zirkel, Bauchmuskelmaschine im Zirkel, Beinstrecker im Zirkel, Bizepsmaschine im Zirkel"),

                // Freie Übungen
                MuscleEntity(name = "Brust (Frei)", category = "Frei", exercises = "Bankdrücken, Schrägbankdrücken, Liegestütze, KH-Drücken"),
                MuscleEntity(name = "Rücken (Frei)", category = "Frei", exercises = "Klimmzüge, Kreuzheben, Langhantelrudern, Einarmiges Rudern"),
                MuscleEntity(name = "Beine (Frei)", category = "Frei", exercises = "Kniebeugen, Ausfallschritte, Wadenheben (stehend)"),
                MuscleEntity(name = "Arme (Frei)", category = "Frei", exercises = "Bizeps-Curls, Hammer-Curls, Konzentrations-Curls, Trizeps-Kickbacks, Dips"),
                MuscleEntity(name = "Schultern (Frei)", category = "Frei", exercises = "Schulterdrücken (LH), Schulterdrücken (KH), Seitheben (KH), Facepulls"),
                MuscleEntity(name = "Bauch (Frei)", category = "Frei", exercises = "Crunches, Beinheben, Planks, Russian Twist")
            )
            db.muscleDao().insertMuscles(muscleData)
        }
    }
}