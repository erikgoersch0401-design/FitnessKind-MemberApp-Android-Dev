package com.example.fitnesskindv6

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {
    @Query("SELECT * FROM users")
    fun getAllUsers(): Flow<List<User>>

    @Query("SELECT * FROM users WHERE username = :username LIMIT 1")
    suspend fun getUserByUsername(username: String): User?

    @Query("SELECT * FROM users WHERE isCurrent = 1 LIMIT 1")
    suspend fun getCurrentUser(): User?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUser(user: User): Long

    @Update
    suspend fun updateUser(user: User)

    @Transaction
    suspend fun setCurrentUser(user: User) {
        resetCurrentUsers()
        updateUser(user.copy(isCurrent = true))
    }

    @Query("UPDATE users SET isCurrent = 0")
    suspend fun resetCurrentUsers()

    @Query("UPDATE users SET isOnline = :isOnline, lastActive = :lastActive WHERE id = :userId")
    suspend fun updateOnlineStatus(userId: Int, isOnline: Boolean, lastActive: Long = System.currentTimeMillis())

    @Query("SELECT COUNT(*) FROM users WHERE isOnline = 1 AND userLabel = 'Kundenberater'")
    suspend fun getOnlineBeraterCount(): Int

    @Delete
    suspend fun deleteUser(user: User)

    @Query("DELETE FROM users")
    suspend fun deleteAllUsers()

    @Query("DELETE FROM users WHERE isGuest = 1")
    suspend fun deleteGuests()
}