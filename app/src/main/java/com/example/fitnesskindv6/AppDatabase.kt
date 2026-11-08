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
    version = 65, // Incrementing version to resolve schema conflict and trigger destructive migration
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

    @androidx.room.Dao
    interface ExerciseDao {
        @androidx.room.Query("SELECT exercises, name as muskelgruppe FROM muscles")
        suspend fun getMusclesWithExercises(): List<MuscleExercises>
    }

    data class MuscleExercises(val exercises: String, val muskelgruppe: String)

    suspend fun getExerciseDaoWorkaround(): List<Exercise> {
        val all = muscleDao().getAllMuscles()
        val result = mutableListOf<Exercise>()
        all.forEach { muscle ->
            val exList = muscle.exercises.split(",").map { it.trim() }
            exList.forEach { exName ->
                if (exName.isNotEmpty()) {
                    result.add(Exercise(exName, muscle.name, muscle.category))
                }
            }
        }
        return result
    }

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