package dev.lmchat.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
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
import dev.lmchat.ui.theme.LMChatTheme
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ChatListSearchTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val container get() =
        (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as LMChatApplication).container

    @Test fun searchAllChatsFindsMessageAndOpensChatWithQuery() = runBlocking {
        val hotelChat = container.chatRepository.createConversation(null, null, null)
        val otherChat = container.chatRepository.createConversation(null, null, null)
        try {
            container.chatRepository.renameConversation(hotelChat.id, "Trip planning")
            container.chatRepository.renameConversation(otherChat.id, "Code chat")
            val dao = container.database.messageDao()
            dao.insert(MessageEntity(UUID.randomUUID().toString(), hotelChat.id, "user", "Find a quiet hotel", 1))
            dao.insert(MessageEntity(UUID.randomUUID().toString(), otherChat.id, "user", "Refactor Kotlin code", 2))

            var openedId: String? = null
            var openedQuery: String? = null
            var openedMessageId: String? = null
            compose.setContent {
                LMChatTheme {
                    ChatListScreen(
                        viewModel = ChatListViewModel(container),
                        onOpenChat = { id, query, messageId ->
                            openedId = id
                            openedQuery = query
                            openedMessageId = messageId
                        },
                        onOpenSettings = {},
                    )
                }
            }
            compose.waitUntil(5000) { compose.onAllNodesWithText("Trip planning").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("Search chats").performClick()
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Search all chats").performTextInput("hotel")
            compose.waitUntil(5000) {
                compose.onAllNodesWithText("Trip planning").fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodesWithText("Code chat").fetchSemanticsNodes().isEmpty()
            }
            compose.onNodeWithText("Trip planning").assertIsDisplayed()
            compose.onNodeWithText("Find a quiet hotel", substring = true).assertIsDisplayed()
            compose.onNodeWithText("Trip planning").performClick()
            assertEquals(hotelChat.id, openedId)
            assertEquals("hotel", openedQuery)
            assertEquals(true, openedMessageId != null)
        } finally {
            runBlocking(NonCancellable) {
                container.chatRepository.deleteConversation(hotelChat.id)
                container.chatRepository.deleteConversation(otherChat.id)
            }
        }
    }
}
