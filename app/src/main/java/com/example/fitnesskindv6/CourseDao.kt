package com.example.fitnesskindv6

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface CourseDao {
    @Query("SELECT * FROM courses")
    suspend fun getAllCourses(): List<CourseEntity>

    @Query("SELECT * FROM courses")
    fun getAllCoursesFlow(): Flow<List<CourseEntity>>

    @Query("SELECT * FROM courses WHERE isSubscribed = 1")
    suspend fun getSubscribedCourses(): List<CourseEntity>

    @Query("SELECT * FROM courses WHERE isSubscribed = 1")
    fun getSubscribedCoursesFlow(): Flow<List<CourseEntity>>

    @Query("SELECT * FROM courses WHERE cloudId = :cloudId LIMIT 1")
    suspend fun getCourseByCloudId(cloudId: String): CourseEntity?

    @Query("DELETE FROM courses WHERE cloudId = :cloudId")
    suspend fun deleteByCloudId(cloudId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCourse(course: CourseEntity)

    @Update
    suspend fun updateCourse(course: CourseEntity)

    @Delete
    suspend fun deleteCourse(course: CourseEntity)
}
