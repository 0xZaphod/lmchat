package dev.lmchat.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.lmchat.LMChatApplication
import dev.lmchat.data.local.MessageEntity
import dev.lmchat.ui.theme.LMChatTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ChatOpenPositionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val container get() =
        (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as LMChatApplication).container

    @Test fun existingChatOpensDirectlyAtLatestMessage() {
        val chat = runBlocking { container.chatRepository.createConversation(null, null, null) }
        try {
            runBlocking {
                repeat(29) { i ->
                    val role = if (i % 2 == 0) "user" else "assistant"
                    val content = if (role == "user") "Message $i body text"
                        else "# Reply $i\n\nMarkdown paragraph with `code`.\n\n```kotlin\nval x = $i\n```"
                    container.database.messageDao().insert(
                        MessageEntity(UUID.randomUUID().toString(), chat.id, role, content, i.toLong()),
                    )
                }
                container.database.messageDao().insert(
                    MessageEntity(UUID.randomUUID().toString(), chat.id, "user", "Message 29 body text", 29),
                )
            }
            compose.setContent { LMChatTheme { ChatScreen(chat.id, {}, {}) } }
            compose.waitUntil(5000) {
                compose.onAllNodesWithText("Message 29 body text").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Message 29 body text").assertIsDisplayed()
            compose.onNodeWithText("Message 0 body text").assertDoesNotExist()
            compose.waitForIdle()
            val listBottom = compose.onNode(hasScrollToIndexAction()).fetchSemanticsNode().boundsInRoot.bottom
            val lastBottom = compose.onNodeWithText("Message 29 body text").fetchSemanticsNode().boundsInRoot.bottom
            val gap = listBottom - lastBottom
            // Below text: bubble bottom padding + action row (~34dp) + list bottom content padding (16dp).
            org.junit.Assert.assertTrue("Bottom gap was $gap px", gap in 100f..260f)
        } finally {
            runBlocking { container.chatRepository.deleteConversation(chat.id) }
        }
    }
}
