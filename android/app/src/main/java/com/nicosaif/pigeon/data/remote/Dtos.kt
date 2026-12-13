package com.nicosaif.pigeon.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// DTO conformes à docs/api.md. Les horodatages sont en millisecondes depuis l'epoch (UTC).

@Serializable
data class UserDto(
    val id: Long,
    val username: String,
)

@Serializable
data class TokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("token_type") val tokenType: String = "bearer",
    val user: UserDto,
)

@Serializable
data class MessageDto(
    val id: Long,
    @SerialName("conversation_id") val conversationId: Long,
    @SerialName("sender_id") val senderId: Long,
    val kind: String,
    val text: String? = null,
    @SerialName("media_url") val mediaUrl: String? = null,
    @SerialName("media_mime") val mediaMime: String? = null,
    @SerialName("duration_ms") val durationMs: Long? = null,
    @SerialName("client_id") val clientId: String,
    @SerialName("created_at") val createdAt: Long,
)

@Serializable
data class ConversationDto(
    val id: Long,
    @SerialName("other_user") val otherUser: UserDto,
    @SerialName("last_message") val lastMessage: MessageDto? = null,
    @SerialName("updated_at") val updatedAt: Long,
    @SerialName("created_at") val createdAt: Long,
)

@Serializable
data class RegisterRequest(
    val username: String,
    val password: String,
)

@Serializable
data class CreateConversationRequest(
    @SerialName("user_id") val userId: Long,
)

@Serializable
data class SendTextRequest(
    val text: String,
    @SerialName("client_id") val clientId: String,
)

/** Message reçu sur le WebSocket : `{"type": "message.new", "message": MessagePublic}`. */
@Serializable
data class SocketEvent(
    val type: String,
    val message: MessageDto? = null,
)
