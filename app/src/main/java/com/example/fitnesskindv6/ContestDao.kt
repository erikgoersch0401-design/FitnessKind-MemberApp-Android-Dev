package com.example.fitnesskindv6

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface ContestDao {
    @Insert
    suspend fun insertEntry(entry: ContestEntry): Long

    @Query("SELECT * FROM contest_entries ORDER BY timestamp DESC")
    suspend fun getAllEntries(): List<ContestEntry>

    @Query("SELECT * FROM contest_entries WHERE identifier = :identifier AND isWinner = 1 ORDER BY timestamp DESC")
    suspend fun getWinnersByIdentifier(identifier: String): List<ContestEntry>

    @Query("SELECT COUNT(*) FROM contest_entries")
    suspend fun getEntryCount(): Int

    @Query("SELECT * FROM contest_entries WHERE identifier = :identifier AND prizeCategory = :category LIMIT 1")
    suspend fun getEntryByIdentifierAndCategory(identifier: String, category: String): ContestEntry?

    @Query("UPDATE contest_entries SET identifier = :newUserIdentifier WHERE identifier = :oldGuestIdentifier")
    suspend fun migrateGuestVouchers(oldGuestIdentifier: String, newUserIdentifier: String)

    @androidx.room.Delete
    suspend fun deleteEntry(entry: ContestEntry)
}
