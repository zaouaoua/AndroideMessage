package com.nicosaif.pigeon.data

import com.nicosaif.pigeon.data.local.ConversationEntity
import com.nicosaif.pigeon.data.local.LocalStatus
import com.nicosaif.pigeon.data.local.MessageEntity
import com.nicosaif.pigeon.data.remote.ConversationDto
import com.nicosaif.pigeon.data.remote.MessageDto

fun MessageDto.toEntity(): MessageEntity = MessageEntity(
    serverId = id,
    conversationId = conversationId,
    senderId = senderId,
    clientId = clientId,
    kind = kind,
    text = text,
    mediaUrl = mediaUrl,
    mediaMime = mediaMime,
    durationMs = durationMs,
    createdAt = createdAt,
    localStatus = LocalStatus.SENT,
    localMediaPath = null,
)

fun ConversationDto.toEntity(): ConversationEntity = ConversationEntity(
    id = id,
    otherUserId = otherUser.id,
    otherUsername = otherUser.username,
    lastMessageKind = lastMessage?.kind,
    lastMessageText = lastMessage?.text,
    lastMessageSenderId = lastMessage?.senderId,
    updatedAt = updatedAt,
    createdAt = createdAt,
)
