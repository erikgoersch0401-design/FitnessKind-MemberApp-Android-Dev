package com.example.fitnesskindv6

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {
    @Transaction
    @Query("SELECT * FROM chat_sessions ORDER BY createdAt DESC")
    fun getAllChatSessions(): Flow<List<ChatSessionWithMessages>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: ChatSessionEntity): Long

    @Transaction
    @Query("SELECT * FROM chat_sessions WHERE userId = :userId ORDER BY createdAt DESC")
    fun getChatHistoryForUser(userId: Int): Flow<List<ChatSessionWithMessages>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity)

    @Query("DELETE FROM chat_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: Long)

    @Query("DELETE FROM chat_sessions WHERE userId = :userId")
    suspend fun deleteAllSessionsForUser(userId: Int)

    @Query("DELETE FROM chat_messages WHERE text LIKE '%' || :oldName || '%'")
    suspend fun deleteMessagesContaining(oldName: String)

    @Query("UPDATE chat_messages SET text = REPLACE(text, :oldName, :newName)")
    suspend fun renameInMessages(oldName: String, newName: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDirectMessage(message: DirectMessageEntity)

    @Query("SELECT * FROM direct_messages WHERE chatId = :chatId ORDER BY timestamp ASC")
    fun getDirectMessages(chatId: String): Flow<List<DirectMessageEntity>>
}