package com.example.fitnesskindv6

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface TrainingPlanDao {
    @Query("SELECT * FROM training_plans")
    suspend fun getAllPlans(): List<TrainingPlanEntity>

    @Query("SELECT * FROM training_plans")
    fun getAllPlansFlow(): Flow<List<TrainingPlanEntity>>

    @Query("SELECT * FROM training_plans WHERE isSubscribed = 1")
    suspend fun getSubscribedPlans(): List<TrainingPlanEntity>

    @Query("SELECT * FROM training_plans WHERE isSubscribed = 1")
    fun getSubscribedPlansFlow(): Flow<List<TrainingPlanEntity>>

    @Query("SELECT * FROM training_plans WHERE isOfficial = 1")
    fun getOfficialPlansFlow(): Flow<List<TrainingPlanEntity>>

    @Query("SELECT * FROM training_plans WHERE cloudId = :cloudId LIMIT 1")
    suspend fun getPlanByCloudId(cloudId: String): TrainingPlanEntity?

    @Query("DELETE FROM training_plans WHERE cloudId = :cloudId")
    suspend fun deleteByCloudId(cloudId: String)

    @Query("SELECT * FROM training_plans WHERE id = :id")
    suspend fun getPlanById(id: Long): TrainingPlanEntity?

    @Query("SELECT * FROM training_plans WHERE name LIKE :query OR category LIKE :query")
    suspend fun searchPlans(query: String): List<TrainingPlanEntity>

    @Query("SELECT * FROM training_plans WHERE category = :category")
    suspend fun getPlansByCategory(category: String): List<TrainingPlanEntity>

    @Query("SELECT * FROM training_plans WHERE (name LIKE :query OR category LIKE :query) AND category = :category")
    suspend fun searchPlansByCategory(query: String, category: String): List<TrainingPlanEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlans(plans: List<TrainingPlanEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlan(plan: TrainingPlanEntity): Long

    @Update
    suspend fun updatePlan(plan: TrainingPlanEntity)

    @Delete
    suspend fun deletePlan(plan: TrainingPlanEntity)

    @Query("DELETE FROM training_plans")
    suspend fun deleteAll()
}