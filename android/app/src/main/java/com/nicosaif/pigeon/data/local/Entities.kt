package com.nicosaif.pigeon.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** État local d'un message, indépendant du serveur. */
enum class LocalStatus { PENDING, SENT, FAILED }

/** Types de messages définis par le contrat d'API. */
object MessageKind {
    const val TEXT = "text"
    const val IMAGE = "image"
    const val AUDIO = "audio"
}

/**
 * Conversation vue par l'utilisateur connecté : l'interlocuteur et le dernier message
 * sont dénormalisés pour afficher la liste sans jointure.
 */
@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: Long,
    @ColumnInfo(name = "other_user_id") val otherUserId: Long,
    @ColumnInfo(name = "other_username") val otherUsername: String,
    @ColumnInfo(name = "last_message_kind") val lastMessageKind: String?,
    @ColumnInfo(name = "last_message_text") val lastMessageText: String?,
    @ColumnInfo(name = "last_message_sender_id") val lastMessageSenderId: Long?,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

/**
 * Message en cache. `serverId` est nul tant que le serveur n'a pas confirmé l'envoi ;
 * `clientId` (UUID généré par l'app) sert à faire correspondre la copie locale et la copie serveur.
 */
@Entity(
    tableName = "messages",
    indices = [
        Index(value = ["client_id"], unique = true),
        Index(value = ["server_id"], unique = true),
        Index(value = ["conversation_id"]),
    ],
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "local_id") val localId: Long = 0,
    @ColumnInfo(name = "server_id") val serverId: Long?,
    @ColumnInfo(name = "conversation_id") val conversationId: Long,
    @ColumnInfo(name = "sender_id") val senderId: Long,
    @ColumnInfo(name = "client_id") val clientId: String,
    val kind: String,
    val text: String?,
    @ColumnInfo(name = "media_url") val mediaUrl: String?,
    @ColumnInfo(name = "media_mime") val mediaMime: String?,
    @ColumnInfo(name = "duration_ms") val durationMs: Long?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "local_status") val localStatus: LocalStatus,
    @ColumnInfo(name = "local_media_path") val localMediaPath: String?,
)
