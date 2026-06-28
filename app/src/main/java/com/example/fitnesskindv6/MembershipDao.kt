package com.example.fitnesskindv6

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface MembershipDao {
    @Query("SELECT * FROM memberships ORDER BY orderIndex ASC")
    fun getAllMemberships(): Flow<List<MembershipEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMembership(membership: MembershipEntity)

    @Update
    suspend fun updateMembership(membership: MembershipEntity)

    @Delete
    suspend fun deleteMembership(membership: MembershipEntity)

    @Query("SELECT MAX(orderIndex) FROM memberships")
    suspend fun getMaxOrderIndex(): Int?

    @Query("SELECT * FROM memberships WHERE name = :name LIMIT 1")
    suspend fun getMembershipByName(name: String): MembershipEntity?

    @Query("DELETE FROM memberships WHERE name = :name")
    suspend fun deleteMembershipsByName(name: String)
}
