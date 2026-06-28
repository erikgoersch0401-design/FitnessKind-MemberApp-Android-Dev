package com.example.fitnesskindv6

import androidx.room.Embedded
import androidx.room.Relation

/**
 * Diese Klasse ist kein @Entity, sondern ein reines Daten-Objekt (POJO),
 * das Room sagt, wie es eine Session mit all ihren Nachrichten zusammenfügen soll.
 */
data class ChatSessionWithMessages(
    @Embedded
    val session: ChatSessionEntity,

    @Relation(
        parentColumn = "id",    // Die Primärschlüssel-Spalte in ChatSessionEntity
        entityColumn = "sessionId" // Die Fremdschlüssel-Spalte in ChatMessageEntity
    )
    val messages: List<ChatMessageEntity>
)
