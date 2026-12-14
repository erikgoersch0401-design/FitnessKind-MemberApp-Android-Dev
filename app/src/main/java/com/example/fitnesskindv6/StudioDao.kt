package com.example.fitnesskindv6

import androidx.room.*

import kotlinx.coroutines.flow.Flow

@Dao
interface StudioDao {
    @Query("SELECT * FROM studios")
    suspend fun getAllStudios(): List<StudioEntity>

    @Query("SELECT * FROM studios")
    fun getAllStudiosFlow(): Flow<List<StudioEntity>>

    @Query("SELECT * FROM studios WHERE isFavorite = 1 LIMIT 1")
    suspend fun getFavoriteStudio(): StudioEntity?

    @Query("SELECT * FROM studios WHERE isFavorite = 1 LIMIT 1")
    fun getFavoriteStudioFlow(): Flow<StudioEntity?>

    @Query("SELECT * FROM studios WHERE name = :name LIMIT 1")
    suspend fun getStudioByName(name: String): StudioEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStudio(studio: StudioEntity)

    @Update
    suspend fun updateStudio(studio: StudioEntity)

    @Query("DELETE FROM studios WHERE id = :studioId")
    suspend fun deleteStudio(studioId: Int)

    @Query("UPDATE studios SET isFavorite = 0")
    suspend fun clearAllFavorites()

    @Query("UPDATE studios SET isFavorite = 1 WHERE id = :studioId")
    suspend fun setFavorite(studioId: Int)
}