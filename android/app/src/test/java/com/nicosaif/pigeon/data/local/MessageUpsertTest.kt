package com.nicosaif.pigeon.data.local

import com.nicosaif.pigeon.data.remote.MessageDto
import com.nicosaif.pigeon.data.toEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Faux stockage qui applique les mêmes contraintes d'unicité que Room. */
private class FakeMessageStore {
    val rows = mutableListOf<MessageEntity>()
    private var nextId = 1L

    fun insertPending(clientId: String, localMediaPath: String? = null): MessageEntity {
        val row = MessageEntity(
            localId = nextId++, serverId = null, conversationId = 3, senderId = 1,
            clientId = clientId, kind = MessageKind.TEXT, text = "Salut", mediaUrl = null,
            mediaMime = null, durationMs = null, createdAt = 1_000, localStatus = LocalStatus.PENDING,
            localMediaPath = localMediaPath,
        )
        rows += row
        return row
    }

    suspend fun upsert(incoming: List<MessageEntity>) = MessageUpsert.apply(
        incoming = incoming,
        findByServerId = { id -> rows.firstOrNull { it.serverId == id } },
        findByClientId = { cid -> rows.firstOrNull { it.clientId == cid } },
        insert = { row ->
            check(rows.none { it.clientId == row.clientId }) { "client_id en double" }
            check(row.serverId == null || rows.none { it.serverId == row.serverId }) { "id serveur en double" }
            rows += row.copy(localId = nextId++)
        },
        update = { row -> rows[rows.indexOfFirst { it.localId == row.localId }] = row },
    )
}

private fun dto(id: Long, clientId: String, kind: String = MessageKind.TEXT) = MessageDto(
    id = id, conversationId = 3, senderId = 1, kind = kind,
    text = if (kind == MessageKind.TEXT) "Salut" else null,
    mediaUrl = if (kind == MessageKind.TEXT) null else "/media/$id",
    clientId = clientId, createdAt = 2_000,
)

class MessageUpsertTest {

    @Test
    fun `la réponse REST confirme le message en attente`() = runTest {
        val store = FakeMessageStore()
        val pending = store.insertPending("c1")

        store.upsert(listOf(dto(42, "c1").toEntity()))

        val row = store.rows.single()
        assertEquals(pending.localId, row.localId)
        assertEquals(42L, row.serverId)
        assertEquals(LocalStatus.SENT, row.localStatus)
        assertEquals(2_000L, row.createdAt)
    }

    @Test
    fun `REST puis WebSocket ne créent pas de doublon`() = runTest {
        val store = FakeMessageStore()
        store.insertPending("c1")
        store.upsert(listOf(dto(42, "c1").toEntity()))
        store.upsert(listOf(dto(42, "c1").toEntity()))
        assertEquals(1, store.rows.size)
    }

    @Test
    fun `WebSocket avant la réponse REST`() = runTest {
        val store = FakeMessageStore()
        store.insertPending("c1")
        store.upsert(listOf(dto(42, "c1").toEntity())) // événement WebSocket
        store.upsert(listOf(dto(42, "c1").toEntity())) // réponse REST, arrivée ensuite
        assertEquals(1, store.rows.size)
        assertEquals(LocalStatus.SENT, store.rows.single().localStatus)
    }

    @Test
    fun `un message reçu d'un autre utilisateur est inséré une fois`() = runTest {
        val store = FakeMessageStore()
        val page = listOf(dto(1, "a").toEntity(), dto(2, "b").toEntity())
        store.upsert(page)
        store.upsert(page + dto(3, "c").toEntity()) // rattrapage qui recouvre la page précédente
        assertEquals(listOf(1L, 2L, 3L), store.rows.map { it.serverId })
    }

    @Test
    fun `le fichier local d'un média envoyé est conservé`() = runTest {
        val store = FakeMessageStore()
        store.insertPending("c1", localMediaPath = "/data/media/photo.jpg")
        store.upsert(listOf(dto(7, "c1", MessageKind.IMAGE).toEntity()))
        val row = store.rows.single()
        assertEquals("/data/media/photo.jpg", row.localMediaPath)
        assertEquals("/media/7", row.mediaUrl)
    }

    @Test
    fun `merge sans ligne existante`() {
        val merged = MessageUpsert.merge(null, dto(5, "x").toEntity().copy(localId = 99))
        assertEquals(0L, merged.localId)
        assertEquals(LocalStatus.SENT, merged.localStatus)
    }
}
