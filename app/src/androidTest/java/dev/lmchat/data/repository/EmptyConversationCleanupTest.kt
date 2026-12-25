package dev.lmchat.data.repository

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.lmchat.data.local.AppDatabase
import dev.lmchat.data.remote.LmStudioClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmptyConversationCleanupTest {
    @Test fun alreadyDeletedChatDoesNotReportAsNewlyDeletedEmptyChat() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            AppDatabase::class.java,
        ).build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val repo = ChatRepository(db, LmStudioClient(LmStudioClient.buildClient()), scope)
            val chat = repo.createConversation(null, null, null)
            assertTrue(repo.deleteConversationIfEmpty(chat.id))
            // Manual whole-chat deletion removes the row before the screen disposes.
            repo.deleteConversation(chat.id)
            assertFalse(repo.deleteConversationIfEmpty(chat.id))
        } finally {
            scope.cancel()
            db.close()
        }
    }
}
