package com.example.fitnesskindv6

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface ChallengeDao {
    @Query("SELECT * FROM challenges")
    suspend fun getAllChallenges(): List<ChallengeEntity>

    @Query("SELECT * FROM challenges")
    fun getAllChallengesFlow(): Flow<List<ChallengeEntity>>

    @Query("SELECT * FROM challenges WHERE isSubscribed = 1")
    suspend fun getSubscribedChallenges(): List<ChallengeEntity>

    @Query("SELECT * FROM challenges WHERE isSubscribed = 1")
    fun getSubscribedChallengesFlow(): Flow<List<ChallengeEntity>>

    @Query("SELECT * FROM challenges WHERE cloudId = :cloudId LIMIT 1")
    suspend fun getChallengeByCloudId(cloudId: String): ChallengeEntity?

    @Query("DELETE FROM challenges WHERE cloudId = :cloudId")
    suspend fun deleteByCloudId(cloudId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChallenge(challenge: ChallengeEntity)

    @Update
    suspend fun updateChallenge(challenge: ChallengeEntity)

    @Delete
    suspend fun deleteChallenge(challenge: ChallengeEntity)
}
