package com.example.fitnesskindv6

import androidx.room.*

@Dao
interface CheckInDao {
    @Query("SELECT * FROM check_ins ORDER BY timestampIn DESC")
    suspend fun getAllCheckIns(): List<CheckInEntity>

    @Insert
    suspend fun insertCheckIn(checkIn: CheckInEntity)

    @Update
    suspend fun updateCheckIn(checkIn: CheckInEntity)

    @Query("SELECT * FROM check_ins WHERE timestampOut IS NULL LIMIT 1")
    suspend fun getActiveCheckIn(): CheckInEntity?

    @Query("SELECT COUNT(*) FROM check_ins WHERE timestampIn >= :startOfWeek")
    suspend fun getCheckInCountForWeek(startOfWeek: Long): Int

    @Insert
    suspend fun insert(checkIn: CheckInEntity) // Wichtig für handleCheckInAction()

    @Update
    suspend fun update(checkIn: CheckInEntity) // Wichtig für handleCheckInAction()
}

