package com.example.fitnesskindv6

import androidx.room.*

@Dao
interface MuscleDao {
    @Query("SELECT * FROM muscles")
    suspend fun getAllMuscles(): List<MuscleEntity>

    @Query("SELECT * FROM muscles WHERE name LIKE '%' || :search || '%'")
    suspend fun searchMuscles(search: String): List<MuscleEntity>

    @Query("SELECT * FROM muscles WHERE exercises LIKE '%' || :search || '%'")
    suspend fun searchByExercise(search: String): List<MuscleEntity>

    @Query("SELECT exercises FROM muscles WHERE name IN (:muscleNames)")
    suspend fun getExercisesForMuscles(muscleNames: List<String>): List<String>

    @Query("SELECT * FROM muscles WHERE name = :name LIMIT 1")
    suspend fun getMuscleByName(name: String): MuscleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMuscles(muscles: List<MuscleEntity>)

    @Query("DELETE FROM muscles WHERE studioName = :studioName")
    suspend fun deleteMusclesByStudio(studioName: String)

    @Query("SELECT * FROM muscles WHERE studioName = :studioName")
    suspend fun getMusclesByStudio(studioName: String): List<MuscleEntity>
}