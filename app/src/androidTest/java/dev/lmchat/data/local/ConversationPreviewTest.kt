package dev.lmchat.data.local

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.lmchat.LMChatApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConversationPreviewTest {
    @Test
    fun previewReturnsLatestMessageContentPerConversation() = runBlocking {
        val container = (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as LMChatApplication).container
        val repo = container.chatRepository
        val dao = container.database.messageDao()
        val older = repo.createConversation(null, null, null)
        val newer = repo.createConversation(null, null, null)
        try {
            dao.insert(MessageEntity(java.util.UUID.randomUUID().toString(), older.id, "user", "First prompt", 10))
            dao.insert(MessageEntity(java.util.UUID.randomUUID().toString(), older.id, "assistant", "Latest answer", 20))
            // Blank streaming placeholder while thinking must not hide the last non-empty preview.
            dao.insert(MessageEntity(java.util.UUID.randomUUID().toString(), older.id, "assistant", "", 25, "streaming"))
            dao.insert(MessageEntity(java.util.UUID.randomUUID().toString(), newer.id, "user", "Other chat prompt", 30))
            val rows = container.database.conversationDao().observeAllWithPreview().first()
            val byId = rows.associateBy { it.conversation.id }
            assertEquals("Latest answer", byId[older.id]?.lastMessage)
            assertEquals("Other chat prompt", byId[newer.id]?.lastMessage)
        } finally {
            repo.deleteConversation(older.id)
            repo.deleteConversation(newer.id)
        }
    }
}
