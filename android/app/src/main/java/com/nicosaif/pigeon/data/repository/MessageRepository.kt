package com.nicosaif.pigeon.data.repository

import android.content.Context
import android.util.Log
import com.nicosaif.pigeon.data.SessionStore
import com.nicosaif.pigeon.data.local.ConversationDao
import com.nicosaif.pigeon.data.local.LocalStatus
import com.nicosaif.pigeon.data.local.MessageDao
import com.nicosaif.pigeon.data.local.MessageEntity
import com.nicosaif.pigeon.data.local.MessageKind
import com.nicosaif.pigeon.data.remote.MessageDto
import com.nicosaif.pigeon.data.remote.PigeonApi
import com.nicosaif.pigeon.data.remote.SendTextRequest
import com.nicosaif.pigeon.data.toEntity
import com.nicosaif.pigeon.di.ApplicationScope
import com.nicosaif.pigeon.media.ImageCompressor
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Messages : Room est la source de vérité, le réseau ne fait qu'y écrire.
 * Les envois tournent dans la portée de l'application pour survivre à la fermeture d'un écran.
 */
@Singleton
class MessageRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: PigeonApi,
    private val messageDao: MessageDao,
    private val conversationDao: ConversationDao,
    private val sessionStore: SessionStore,
    private val imageCompressor: ImageCompressor,
    @ApplicationScope private val scope: CoroutineScope,
) {
    fun observeMessages(conversationId: Long): Flow<List<MessageEntity>> =
        messageDao.observeConversation(conversationId)

    /** Enregistre des messages serveur (REST ou WebSocket) sans créer de doublon. */
    suspend fun upsertFromServer(messages: List<MessageDto>) {
        if (messages.isEmpty()) return
        messageDao.upsertFromServer(messages.map { it.toEntity() })
        messages.groupBy { it.conversationId }.forEach { (conversationId, list) ->
            val last = list.maxBy { it.id }
            conversationDao.updateLastMessage(conversationId, last.kind, last.text, last.senderId, last.createdAt)
        }
    }

    /** Charge les derniers messages, ou rattrape ceux qui manquent si le cache n'est pas vide. */
    suspend fun refreshLatest(conversationId: Long) {
        val maxId = messageDao.maxServerId(conversationId)
        if (maxId == null) {
            upsertFromServer(api.messages(conversationId, limit = PigeonApi.PAGE_SIZE))
        } else {
            catchUp(conversationId, maxId)
        }
    }

    /** Rattrapage `?after=` page par page. */
    suspend fun catchUp(conversationId: Long, afterId: Long) {
        var cursor = afterId
        while (true) {
            val page = api.messages(conversationId, after = cursor, limit = PigeonApi.PAGE_SIZE)
            upsertFromServer(page)
            if (page.size < PigeonApi.PAGE_SIZE) break
            cursor = page.maxOf { it.id }
        }
    }

    /** Rattrape toutes les conversations dont on a déjà des messages en cache. */
    suspend fun catchUpAll() {
        for (conversationId in conversationDao.allIds()) {
            val maxId = messageDao.maxServerId(conversationId) ?: continue
            catchUp(conversationId, maxId)
        }
    }

    /** Charge une page plus ancienne. Renvoie false quand le début de l'historique est atteint. */
    suspend fun loadOlder(conversationId: Long): Boolean {
        val minId = messageDao.minServerId(conversationId)
        val page = api.messages(conversationId, before = minId, limit = PigeonApi.PAGE_SIZE)
        upsertFromServer(page)
        return page.size >= PigeonApi.PAGE_SIZE
    }

    /** À appeler au démarrage : un envoi interrompu par l'arrêt de l'app est marqué en échec. */
    suspend fun failInterruptedSends() = messageDao.failAllPending()

    fun sendText(conversationId: Long, text: String) {
        scope.launch {
            val message = insertPending(conversationId, MessageKind.TEXT, text = text)
            deliver(message)
        }
    }

    /** Compresse la photo prise par l'appareil, puis l'envoie. Le fichier source est supprimé. */
    fun sendImage(conversationId: Long, source: File) {
        scope.launch {
            val target = mediaDir().resolve("${UUID.randomUUID()}.jpg")
            try {
                imageCompressor.compress(source, target)
            } catch (e: Exception) {
                Log.e(TAG, "Compression impossible", e)
                return@launch
            } finally {
                source.delete()
            }
            val message = insertPending(
                conversationId, MessageKind.IMAGE,
                mediaMime = MIME_JPEG, localMediaPath = target.absolutePath,
            )
            deliver(message)
        }
    }

    fun sendAudio(conversationId: Long, file: File, durationMs: Long) {
        scope.launch {
            val message = insertPending(
                conversationId, MessageKind.AUDIO,
                mediaMime = MIME_AUDIO, durationMs = durationMs, localMediaPath = file.absolutePath,
            )
            deliver(message)
        }
    }

    /** Renvoie un message en échec avec le même `client_id` (idempotent côté serveur). */
    fun retry(localId: Long) {
        scope.launch {
            val message = messageDao.findByLocalId(localId) ?: return@launch
            if (message.localStatus != LocalStatus.FAILED) return@launch
            messageDao.setPendingStatus(message.clientId, LocalStatus.PENDING)
            deliver(message)
        }
    }

    private suspend fun insertPending(
        conversationId: Long,
        kind: String,
        text: String? = null,
        mediaMime: String? = null,
        durationMs: Long? = null,
        localMediaPath: String? = null,
    ): MessageEntity {
        val now = System.currentTimeMillis()
        val senderId = sessionStore.load().userId ?: 0L
        val message = MessageEntity(
            serverId = null,
            conversationId = conversationId,
            senderId = senderId,
            clientId = UUID.randomUUID().toString(),
            kind = kind,
            text = text,
            mediaUrl = null,
            mediaMime = mediaMime,
            durationMs = durationMs,
            createdAt = now,
            localStatus = LocalStatus.PENDING,
            localMediaPath = localMediaPath,
        )
        val localId = messageDao.insert(message)
        conversationDao.updateLastMessage(conversationId, kind, text, senderId, now)
        return message.copy(localId = localId)
    }

    private suspend fun deliver(message: MessageEntity) {
        try {
            val dto = when (message.kind) {
                MessageKind.TEXT -> api.sendText(
                    message.conversationId,
                    SendTextRequest(text = message.text.orEmpty(), clientId = message.clientId),
                )
                else -> {
                    val file = File(requireNotNull(message.localMediaPath) { "Fichier local absent" })
                    val mime = message.mediaMime ?: if (message.kind == MessageKind.IMAGE) MIME_JPEG else MIME_AUDIO
                    api.sendMedia(
                        conversationId = message.conversationId,
                        kind = message.kind.toRequestBody(TEXT_PLAIN),
                        clientId = message.clientId.toRequestBody(TEXT_PLAIN),
                        durationMs = message.durationMs?.toString()?.toRequestBody(TEXT_PLAIN),
                        file = MultipartBody.Part.createFormData(
                            "file", file.name, file.asRequestBody(mime.toMediaType()),
                        ),
                    )
                }
            }
            upsertFromServer(listOf(dto))
        } catch (e: CancellationException) {
            withContext(NonCancellable) { messageDao.setPendingStatus(message.clientId, LocalStatus.FAILED) }
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Échec de l'envoi de ${message.clientId}", e)
            messageDao.setPendingStatus(message.clientId, LocalStatus.FAILED)
        }
    }

    private fun mediaDir(): File =
        context.filesDir.resolve(DefaultAuthRepository.MEDIA_DIR).apply { mkdirs() }

    private companion object {
        const val TAG = "MessageRepository"
        const val MIME_JPEG = "image/jpeg"
        const val MIME_AUDIO = "audio/mp4"
        val TEXT_PLAIN = "text/plain".toMediaType()
    }
}
