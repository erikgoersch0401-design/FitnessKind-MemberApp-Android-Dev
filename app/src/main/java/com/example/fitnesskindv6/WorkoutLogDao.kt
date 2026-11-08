package com.example.fitnesskindv6

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface WorkoutLogDao {

    // Einfügen eines neuen Trainingsergebnisses
    @Insert
    suspend fun insertLog(log: WorkoutLogEntity)

    // Holt alle Logs für die Historie (Neueste zuerst)
    @Query("SELECT * FROM workout_logs ORDER BY date DESC")
    suspend fun getAllLogs(): List<WorkoutLogEntity>

    // Holt Logs für einen spezifischen Plan (für Statistiken)
    @Query("SELECT * FROM workout_logs WHERE planId = :planId")
    suspend fun getLogsForPlan(planId: Long): List<WorkoutLogEntity>

    // Optional: Löschen der gesamten Historie
    @Query("DELETE FROM workout_logs")
    suspend fun deleteAllLogs()
}