package dev.lmchat.ui.screens

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.lmchat.LMChatApplication
import dev.lmchat.MainActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmptyChatRotationTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun rotationKeepsOpenEmptyChatAndBackCleansItUp() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as LMChatApplication
        val settings = app.container.settings
        val repo = app.container.chatRepository
        val dao = app.container.database.conversationDao()
        val previousHost = settings.host
        val title = "rotation-empty-${System.currentTimeMillis()}"
        val chat = runBlocking { repo.createConversation(null, null, null) }
        runBlocking { repo.renameConversation(chat.id, title) }
        try {
            settings.host = "10.0.0.1"
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText(title).performClick()
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithContentDescription("Back").fetchSemanticsNodes().isNotEmpty()
                }
                scenario.recreate()
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithContentDescription("Back").fetchSemanticsNodes().isNotEmpty()
                }
                // Allow any dispose-triggered cleanup coroutine time to finish before checking.
                Thread.sleep(800)
                assertNotNull("Rotation must not delete the open empty chat", runBlocking { dao.getById(chat.id) })

                pressBack()
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithText("LMChat", substring = false).fetchSemanticsNodes().isNotEmpty()
                }
                assertNull("Explicit back exit should clean up an unused empty chat", runBlocking { dao.getById(chat.id) })
            }
        } finally {
            settings.host = previousHost
            runBlocking { repo.deleteConversation(chat.id) }
        }
    }
}
