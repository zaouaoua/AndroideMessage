package com.nicosaif.pigeon.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MessageDaoTest {

    private lateinit var db: PigeonDatabase
    private lateinit var messageDao: MessageDao
    private lateinit var conversationDao: ConversationDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, PigeonDatabase::class.java).build()
        messageDao = db.messageDao()
        conversationDao = db.conversationDao()
    }

    @After
    fun tearDown() = db.close()

    private fun message(serverId: Long?, clientId: String, status: LocalStatus = LocalStatus.SENT) = MessageEntity(
        serverId = serverId, conversationId = 3, senderId = 1, clientId = clientId,
        kind = MessageKind.TEXT, text = "t$clientId", mediaUrl = null, mediaMime = null,
        durationMs = null, createdAt = 1_000, localStatus = status, localMediaPath = null,
    )

    @Test
    fun upsertConfirmsPendingMessageWithoutDuplicate() = runTest {
        val localId = messageDao.insert(message(null, "c1", LocalStatus.PENDING))
        messageDao.upsertFromServer(listOf(message(42, "c1")))
        messageDao.upsertFromServer(listOf(message(42, "c1")))

        val rows = messageDao.observeConversation(3).first()
        assertEquals(1, rows.size)
        assertEquals(localId, rows.single().localId)
        assertEquals(42L, rows.single().serverId)
        assertEquals(LocalStatus.SENT, rows.single().localStatus)
    }

    @Test
    fun orderPutsUnsentMessagesFirstThenNewest() = runTest {
        messageDao.upsertFromServer(listOf(message(1, "a"), message(2, "b")))
        messageDao.insert(message(null, "p", LocalStatus.PENDING))

        val rows = messageDao.observeConversation(3).first()
        assertEquals(listOf("p", "b", "a"), rows.map { it.clientId })
        assertEquals(2L, messageDao.maxServerId(3))
        assertEquals(1L, messageDao.minServerId(3))
    }

    @Test
    fun failedStatusDoesNotOverrideServerConfirmation() = runTest {
        messageDao.insert(message(null, "c1", LocalStatus.PENDING))
        messageDao.upsertFromServer(listOf(message(5, "c1")))
        messageDao.setPendingStatus("c1", LocalStatus.FAILED)
        assertEquals(LocalStatus.SENT, messageDao.findByClientId("c1")?.localStatus)
    }

    @Test
    fun conversationPreviewOnlyMovesForward() = runTest {
        conversationDao.upsert(
            listOf(ConversationEntity(3, 2, "bob", MessageKind.TEXT, "récent", 2, 5_000, 1_000)),
        )
        conversationDao.updateLastMessage(3, MessageKind.TEXT, "ancien", 1, 4_000)
        assertEquals("récent", conversationDao.observeById(3).first()?.lastMessageText)
        conversationDao.updateLastMessage(3, MessageKind.IMAGE, null, 1, 6_000)
        val conversation = conversationDao.observeById(3).first()
        assertEquals(MessageKind.IMAGE, conversation?.lastMessageKind)
        assertNull(conversation?.lastMessageText)
    }
}
