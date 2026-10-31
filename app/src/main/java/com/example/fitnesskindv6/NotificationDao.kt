package com.example.fitnesskindv6

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface NotificationDao {
    @Query("SELECT * FROM notifications WHERE userUid = :userUid ORDER BY timestamp DESC")
    fun getAllNotifications(userUid: String): Flow<List<NotificationEntity>>

    @Insert
    suspend fun insert(notification: NotificationEntity)

    @Update
    suspend fun update(notification: NotificationEntity)

    @Delete
    suspend fun delete(notification: NotificationEntity)

    @Query("DELETE FROM notifications WHERE userUid = :userUid")
    suspend fun deleteAll(userUid: String)

    @Query("UPDATE notifications SET isRead = 1 WHERE isRead = 0 AND userUid = :userUid")
    suspend fun markAllAsRead(userUid: String)

    @Query("DELETE FROM notifications WHERE isProtected = 0 AND timestamp < :threshold AND userUid = :userUid")
    suspend fun deleteOldNotifications(threshold: Long, userUid: String)

    @Query("UPDATE notifications SET isProtected = :isProtected WHERE id = :id")
    suspend fun updateProtection(id: Int, isProtected: Boolean)
}
