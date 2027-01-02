package com.example.fitnesskindv6

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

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
    version = 77, // Version 77: Inhalts-Sprache (language) für Cloud-News, Kurse & Challenges (Migration 76 -> 77)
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

        val MIGRATION_72_73 = object : Migration(72, 73) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE users ADD COLUMN accountStatus TEXT NOT NULL DEFAULT 'prospect'"
                )
                db.execSQL(
                    """
                    UPDATE users
                    SET accountStatus = CASE
                        WHEN isGuest = 1 THEN 'guest'
                        WHEN isMember = 1 THEN 'member'
                        ELSE 'prospect'
                    END
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_73_74 = object : Migration(73, 74) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN audioUrl TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN audioDurationMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN mediaMime TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_74_75 = object : Migration(74, 75) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notifications ADD COLUMN cloudId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE notifications ADD COLUMN recipientUsername TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE notifications ADD COLUMN senderUid TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE notifications ADD COLUMN senderName TEXT NOT NULL DEFAULT ''")
                db.execSQL("DELETE FROM notifications WHERE userUid = ''")
            }
        }

        val MIGRATION_75_76 = object : Migration(75, 76) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE memberships ADD COLUMN scope TEXT NOT NULL DEFAULT 'global'")
                db.execSQL("ALTER TABLE memberships ADD COLUMN studioId TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_76_77 = object : Migration(76, 77) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE news ADD COLUMN language TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE courses ADD COLUMN language TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE challenges ADD COLUMN language TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "fitness_kind_database"
                )
                    .addMigrations(MIGRATION_72_73, MIGRATION_73_74, MIGRATION_74_75, MIGRATION_75_76, MIGRATION_76_77)
                    .fallbackToDestructiveMigrationFrom(*(1..71).toList().toIntArray())
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}