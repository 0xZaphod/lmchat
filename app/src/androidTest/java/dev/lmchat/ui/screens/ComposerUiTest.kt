package dev.lmchat.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.lmchat.LMChatApplication
import dev.lmchat.data.local.MessageEntity
import dev.lmchat.domain.ServerInfo
import dev.lmchat.ui.theme.LMChatTheme
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ComposerUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val container get() =
        (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as LMChatApplication).container

    private fun cleanupChat(id: String) {
        runBlocking(NonCancellable) { container.chatRepository.deleteConversation(id) }
    }

    @Test fun attachSheetAndContextChipOpenDetails() {
        val chat = runBlocking { container.chatRepository.createConversation(ServerInfo("192.0.2.1", 1234), null, null) }
        try {
            compose.setContent { LMChatTheme { ChatScreen(chat.id, {}, {}) } }
            compose.waitUntil(5000) { compose.onAllNodesWithText("Start a conversation").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Start a conversation").assertIsDisplayed()
            compose.onNodeWithContentDescription("Context usage unknown limit. Tap for details", substring = true)
                .performClick()
            compose.mainClock.advanceTimeBy(1000)
            compose.waitForIdle()
            compose.onNode(hasText("tokens used", substring = true)).assertIsDisplayed()
            androidx.test.espresso.Espresso.pressBack()
            compose.mainClock.advanceTimeBy(1000)
            compose.waitForIdle()

            compose.onNodeWithContentDescription("Attach").performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithText("Choose image").fetchSemanticsNodes().isNotEmpty() }
            compose.mainClock.advanceTimeBy(1000)
            compose.waitForIdle()
            compose.onNodeWithText("Choose image").assertIsDisplayed()
            compose.onNodeWithText("Take photo").assertIsDisplayed()
            compose.onNodeWithText("Attach document").assertIsDisplayed()
        } finally {
            cleanupChat(chat.id)
        }
    }


    @Test fun inChatSearchFiltersMessagesAndRestoresChat() {
        val chat = runBlocking { container.chatRepository.createConversation(null, null, null) }
        try {
            runBlocking {
                container.database.messageDao().insert(
                    MessageEntity(UUID.randomUUID().toString(), chat.id, "user", "Alpha first", 1),
                )
                container.database.messageDao().insert(
                    MessageEntity(UUID.randomUUID().toString(), chat.id, "user", "Beta second", 2),
                )
            }
            compose.setContent { LMChatTheme { ChatScreen(chat.id, {}, {}) } }
            compose.waitUntil(5000) { compose.onAllNodesWithText("Beta second").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("Search in chat").performClick()
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Search query").performTextInput("alpha")
            compose.waitForIdle()
            compose.onNodeWithText("Alpha first").assertExists()
            compose.onNodeWithText("Beta second").assertDoesNotExist()
            compose.onNodeWithText("Message 1 of 1 · 1 match").assertExists()
            compose.onNodeWithContentDescription("Close search").performClick()
            compose.waitForIdle()
            compose.onNodeWithText("Beta second").assertExists()
        } finally {
            cleanupChat(chat.id)
        }
    }

    @Test fun welcomeDisappearsAfterFirstMessage() {
        val chat = runBlocking { container.chatRepository.createConversation(null, null, null) }
        try {
            compose.setContent { LMChatTheme { ChatScreen(chat.id, {}, {}) } }
            compose.waitUntil(5000) { compose.onAllNodesWithText("Start a conversation").fetchSemanticsNodes().isNotEmpty() }
            runBlocking {
                container.database.messageDao().insert(
                    MessageEntity(UUID.randomUUID().toString(), chat.id, "user", "First real message", 1),
                )
            }
            compose.waitUntil(5000) { compose.onAllNodesWithText("Start a conversation").fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithText("First real message").assertIsDisplayed()
        } finally {
            cleanupChat(chat.id)
        }
    }

}
