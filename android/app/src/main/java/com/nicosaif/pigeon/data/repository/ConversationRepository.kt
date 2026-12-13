package com.nicosaif.pigeon.data.repository

import com.nicosaif.pigeon.data.local.ConversationDao
import com.nicosaif.pigeon.data.local.ConversationEntity
import com.nicosaif.pigeon.data.remote.CreateConversationRequest
import com.nicosaif.pigeon.data.remote.PigeonApi
import com.nicosaif.pigeon.data.remote.UserDto
import com.nicosaif.pigeon.data.toEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ConversationRepository @Inject constructor(
    private val api: PigeonApi,
    private val conversationDao: ConversationDao,
) {
    fun observeConversations(): Flow<List<ConversationEntity>> = conversationDao.observeAll()

    fun observeConversation(id: Long): Flow<ConversationEntity?> = conversationDao.observeById(id)

    /** Recharge la liste depuis le serveur et l'enregistre dans Room. */
    suspend fun refresh() {
        conversationDao.upsert(api.conversations().map { it.toEntity() })
    }

    /** Récupère une conversation inconnue (par exemple annoncée par le WebSocket). */
    suspend fun fetch(id: Long) {
        conversationDao.upsert(listOf(api.conversation(id).toEntity()))
    }

    suspend fun ensureKnown(id: Long) {
        if (!conversationDao.exists(id)) fetch(id)
    }

    /** Ouvre (ou crée) la conversation 1-à-1 avec cet utilisateur et renvoie son id. */
    suspend fun openWith(userId: Long): Long {
        val conversation = api.createConversation(CreateConversationRequest(userId))
        conversationDao.upsert(listOf(conversation.toEntity()))
        return conversation.id
    }

    suspend fun searchUsers(query: String): List<UserDto> = api.searchUsers(query)
}
