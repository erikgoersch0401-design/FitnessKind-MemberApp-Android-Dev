package com.example.fitnesskindv6

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface NewsDao {
    @Query("SELECT * FROM news ORDER BY createdAt DESC")
    fun getAllNewsFlow(): Flow<List<NewsEntity>>

    @Query("SELECT * FROM news ORDER BY createdAt DESC")
    suspend fun getAllNews(): List<NewsEntity>

    @Query("SELECT * FROM news WHERE cloudId = :cloudId LIMIT 1")
    suspend fun getNewsByCloudId(cloudId: String): NewsEntity?

    @Query("DELETE FROM news WHERE cloudId = :cloudId")
    suspend fun deleteByCloudId(cloudId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNews(news: NewsEntity)

    @Update
    suspend fun updateNews(news: NewsEntity)

    @Delete
    suspend fun deleteNews(news: NewsEntity)

    @Query("SELECT * FROM news WHERE id = :id")
    suspend fun getNewsById(id: Int): NewsEntity?
}