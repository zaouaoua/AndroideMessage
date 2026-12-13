package com.nicosaif.pigeon.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {

    @Query("SELECT * FROM conversations ORDER BY updated_at DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id")
    fun observeById(id: Long): Flow<ConversationEntity?>

    @Query("SELECT EXISTS(SELECT 1 FROM conversations WHERE id = :id)")
    suspend fun exists(id: Long): Boolean

    @Query("SELECT id FROM conversations")
    suspend fun allIds(): List<Long>

    @Upsert
    suspend fun upsert(conversations: List<ConversationEntity>)

    /** Met à jour l'aperçu seulement si le message est plus récent que l'aperçu actuel. */
    @Query(
        """UPDATE conversations
           SET last_message_kind = :kind, last_message_text = :text,
               last_message_sender_id = :senderId, updated_at = :updatedAt
           WHERE id = :id AND updated_at <= :updatedAt"""
    )
    suspend fun updateLastMessage(id: Long, kind: String, text: String?, senderId: Long, updatedAt: Long)
}

@Dao
abstract class MessageDao {

    /**
     * Ordre d'affichage pour une liste inversée (le plus récent en premier) : les messages
     * pas encore confirmés par le serveur d'abord, puis par id serveur décroissant.
     */
    @Query(
        """SELECT * FROM messages WHERE conversation_id = :conversationId
           ORDER BY (server_id IS NULL) DESC, server_id DESC, local_id DESC"""
    )
    abstract fun observeConversation(conversationId: Long): Flow<List<MessageEntity>>

    @Query("SELECT MAX(server_id) FROM messages WHERE conversation_id = :conversationId")
    abstract suspend fun maxServerId(conversationId: Long): Long?

    @Query("SELECT MIN(server_id) FROM messages WHERE conversation_id = :conversationId")
    abstract suspend fun minServerId(conversationId: Long): Long?

    @Query("SELECT * FROM messages WHERE server_id = :serverId LIMIT 1")
    abstract suspend fun findByServerId(serverId: Long): MessageEntity?

    @Query("SELECT * FROM messages WHERE client_id = :clientId LIMIT 1")
    abstract suspend fun findByClientId(clientId: String): MessageEntity?

    @Query("SELECT * FROM messages WHERE local_id = :localId")
    abstract suspend fun findByLocalId(localId: Long): MessageEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    abstract suspend fun insert(message: MessageEntity): Long

    @Update
    abstract suspend fun update(message: MessageEntity)

    @Query("UPDATE messages SET local_status = :status WHERE client_id = :clientId AND server_id IS NULL")
    abstract suspend fun setPendingStatus(clientId: String, status: LocalStatus)

    @Query("UPDATE messages SET local_status = 'FAILED' WHERE local_status = 'PENDING' AND server_id IS NULL")
    abstract suspend fun failAllPending()

    @Transaction
    open suspend fun upsertFromServer(messages: List<MessageEntity>) {
        MessageUpsert.apply(
            incoming = messages,
            findByServerId = { findByServerId(it) },
            findByClientId = { findByClientId(it) },
            insert = { insert(it) },
            update = { update(it) },
        )
    }
}
