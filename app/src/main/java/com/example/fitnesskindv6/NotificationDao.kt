package com.example.fitnesskindv6

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface NotificationDao {
    @Query("SELECT * FROM notifications ORDER BY timestamp DESC")
    fun getAllNotifications(): Flow<List<NotificationEntity>>

    @Insert
    suspend fun insert(notification: NotificationEntity)

    @Update
    suspend fun update(notification: NotificationEntity)

    @Delete
    suspend fun delete(notification: NotificationEntity)

    @Query("DELETE FROM notifications")
    suspend fun deleteAll()

    @Query("UPDATE notifications SET isRead = 1 WHERE isRead = 0")
    suspend fun markAllAsRead()

    @Query("DELETE FROM notifications WHERE isProtected = 0 AND timestamp < :threshold")
    suspend fun deleteOldNotifications(threshold: Long)

    @Query("UPDATE notifications SET isProtected = :isProtected WHERE id = :id")
    suspend fun updateProtection(id: Int, isProtected: Boolean)
}
