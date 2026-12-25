package dev.lmchat.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.lmchat.LMChatApplication
import dev.lmchat.data.local.MessageEntity
import dev.lmchat.ui.theme.LMChatTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ThinkingBlockTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val container get() =
        (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as LMChatApplication).container

    @Test fun thoughtKeepsMaxHeightCapAndToggles() {
        val reasoning = (1..80).joinToString("\n") { "Step $it reasoning" } + "\nUNIQUE_END_MARKER"
        val settings = container.settings
        val previousThinking = settings.showThinking.value
        settings.setShowThinking(true)
        val chat = runBlocking { container.chatRepository.createConversation(null, null, null) }
        try {
            runBlocking {
                container.database.messageDao().insert(
                    MessageEntity(UUID.randomUUID().toString(), chat.id, "user", "Think about this", 1),
                )
                container.database.messageDao().insert(
                    MessageEntity(UUID.randomUUID().toString(), chat.id, "assistant", "Reply", 2, reasoning = reasoning),
                )
            }
            compose.setContent { LMChatTheme { ChatScreen(chat.id, {}, {}) } }
            compose.waitUntil(5000) {
                compose.onAllNodes(hasText("UNIQUE_END_MARKER", substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
            // Inner thought scroll box keeps its 6-line max height cap (well below LazyColumn's height).
            val maxAllowedHeightPx = with(compose.density) { 160.dp.toPx() }
            assertTrue(
                compose.onAllNodes(hasScrollAction(), useUnmergedTree = true).fetchSemanticsNodes().any {
                    it.config.contains(SemanticsProperties.VerticalScrollAxisRange) &&
                        it.boundsInRoot.height in 40f..maxAllowedHeightPx
                },
            )

            compose.onNodeWithText("Thoughts").performTouchInput { click() }
            compose.waitUntil(5000) {
                compose.onAllNodesWithContentDescription("Expand thinking").fetchSemanticsNodes().isNotEmpty()
            }
        } finally {
            settings.setShowThinking(previousThinking)
            runBlocking { container.chatRepository.deleteConversation(chat.id) }
        }
    }
}
