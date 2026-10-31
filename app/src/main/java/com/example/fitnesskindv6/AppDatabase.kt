package com.example.fitnesskindv6

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        User::class,
        TrainingPlanEntity::class,
        WorkoutLogEntity::class,
        MuscleEntity::class,
        CheckInEntity::class,
        StudioEntity::class,
        ChatSessionEntity::class,
        ChatMessageEntity::class,
        NotificationEntity::class,
        CalendarEntity::class,
        ContestEntry::class,
        ChallengeEntity::class,
        CourseEntity::class,
        MembershipEntity::class,
        NewsEntity::class,
        DirectMessageEntity::class
    ],
    version = 62 , // Version erhöht für MuscleEntity studioName Erweiterung
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun userDao(): UserDao
    abstract fun trainingPlanDao(): TrainingPlanDao
    abstract fun workoutLogDao(): WorkoutLogDao
    abstract fun muscleDao(): MuscleDao
    abstract fun checkInDao(): CheckInDao
    abstract fun studioDao(): StudioDao
    abstract fun chatDao(): ChatDao
    abstract fun notificationDao(): NotificationDao
    abstract fun calendarDao(): CalendarDao
    abstract fun contestDao(): ContestDao
    abstract fun challengeDao(): ChallengeDao
    abstract fun courseDao(): CourseDao
    abstract fun membershipDao(): MembershipDao
    abstract fun newsDao(): NewsDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "fitness_kind_database"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}