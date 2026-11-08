package com.example.fitnesskindv6

import androidx.room.*

@Dao
interface CalendarDao {
    @Query("SELECT * FROM training_calendar WHERE dateString = :date LIMIT 1")
    suspend fun getPlanForDate(date: String): CalendarEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlan(item: CalendarEntity)

    @Query("DELETE FROM training_calendar WHERE dateString = :date")
    suspend fun deletePlanForDate(date: String)

    @Query("SELECT * FROM training_calendar WHERE dateString >= :today ORDER BY dateString ASC LIMIT 1")
    suspend fun getNextPlannedTraining(today: String): CalendarEntity?

    @Query("DELETE FROM training_calendar WHERE planId = :planId AND dateString > :date AND strftime('%w', dateString) = strftime('%w', :date)")
    suspend fun deleteFutureRepeats(planId: Long, date: String)
}
