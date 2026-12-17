package com.example.fitnesskindv6

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface NotificationDao {
    @Query("SELECT * FROM notifications WHERE userUid = :userUid AND userUid != '' ORDER BY timestamp DESC")
    fun getAllNotifications(userUid: String): Flow<List<NotificationEntity>>

    @Query("SELECT * FROM notifications WHERE userUid = :userUid AND userUid != '' ORDER BY timestamp DESC")
    suspend fun getNotificationsList(userUid: String): List<NotificationEntity>

    @Query("SELECT COUNT(*) FROM notifications WHERE userUid = :userUid AND userUid != '' AND isRead = 0")
    fun getUnreadCountFlow(userUid: String): Flow<Int>

    @Query("SELECT * FROM notifications WHERE cloudId = :cloudId LIMIT 1")
    suspend fun getByCloudId(cloudId: String): NotificationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(notification: NotificationEntity)

    @Update
    suspend fun update(notification: NotificationEntity)

    @Delete
    suspend fun delete(notification: NotificationEntity)

    @Query("DELETE FROM notifications WHERE cloudId = :cloudId")
    suspend fun deleteByCloudId(cloudId: String)

    @Query("DELETE FROM notifications WHERE userUid = ''")
    suspend fun deleteWhereUserUidBlank()

    @Query("DELETE FROM notifications WHERE userUid = :userUid")
    suspend fun deleteAll(userUid: String)

    @Query("UPDATE notifications SET isRead = 1 WHERE isRead = 0 AND userUid = :userUid")
    suspend fun markAllAsRead(userUid: String)

    @Query("DELETE FROM notifications WHERE isProtected = 0 AND timestamp < :threshold AND userUid = :userUid")
    suspend fun deleteOldNotifications(threshold: Long, userUid: String)

    @Query("UPDATE notifications SET isProtected = :isProtected WHERE id = :id")
    suspend fun updateProtection(id: Int, isProtected: Boolean)
}
