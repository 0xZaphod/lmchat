package dev.lmchat.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.lmchat.LMChatApplication
import dev.lmchat.data.local.MessageEntity
import dev.lmchat.domain.ServerInfo
import dev.lmchat.ui.theme.LMChatTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class StreamingScrollTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun gesturesAndReadingPositionSurviveGrowingMarkdownReply() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as LMChatApplication
        val container = app.container
        val server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) = MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody("""{"data":[{"id":"scroll-test"}]}""")
            }
            start()
        }
        val conversation = container.chatRepository.createConversation(
            ServerInfo(server.url("/").toString(), server.port), "scroll-test", null,
        )
        val replyId = UUID.randomUUID().toString()
        val dao = container.database.messageDao()
        var reply = (1..80).joinToString("\n\n") { "**Paragraph $it**: a synthetic response with enough text to wrap across several lines on the phone." }
        var updates: kotlinx.coroutines.Job? = null
        try {
            repeat(20) { index ->
                dao.insert(MessageEntity(UUID.randomUUID().toString(), conversation.id, "user",
                    "Earlier message $index\n".repeat(4), index.toLong()))
            }
            dao.insert(MessageEntity(replyId, conversation.id, "assistant", reply, 100, "streaming"))
            compose.setContent { LMChatTheme { ChatScreen(conversation.id, {}, {}) } }
            val list = compose.onNode(hasScrollToIndexAction())
            fun range() = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
            fun position() = range().value()
            fun maxPosition() = range().maxValue()
            fun atBottom() = maxPosition() - position() <= 1f
            compose.waitUntil(10000) {
                runCatching { maxPosition() > 0f && atBottom() }.getOrDefault(false)
            }
            compose.waitForIdle()
            delay(300)
            compose.waitForIdle()
            val bottomScrollStart = position()
            repeat(5) { index ->
                reply += "\n\nUnsolicited viewport movement check $index."
                dao.updateContent(replyId, reply, "streaming", null)
                delay(100)
            }
            compose.waitForIdle()
            delay(200)
            compose.waitForIdle()
            assertTrue("Default-off must not chase streaming text", maxPosition() > bottomScrollStart + 5f)
            assertEquals("Default-off must hold the reading position", bottomScrollStart, position(), 1f)
            compose.onNodeWithContentDescription("Jump to latest message").assertIsDisplayed()
            // Enter the oversized native Markdown view, then drag back while text
            // keeps arriving through the same Room -> ViewModel -> UI path as SSE.
            compose.waitForIdle()
            val beforeGesture = position()
            val runningUpdates = launch(Dispatchers.IO) {
                repeat(30) { index ->
                    reply += "\n\nStreaming paragraph $index with **bold** and `code`."
                    dao.updateContent(replyId, reply, "streaming", null)
                    delay(60)
                }
            }
            updates = runningUpdates
            list.performTouchInput { swipeDown(durationMillis = 600) }
            compose.waitForIdle()
            assertTrue("Dragging toward earlier text must move the viewport", position() < beforeGesture - 5f)
            compose.onNodeWithContentDescription("Jump to latest message").assertIsDisplayed()
            runningUpdates.join()
            compose.waitForIdle()
            delay(100)
            compose.waitForIdle()
            val readingPosition = position()
            repeat(8) { index ->
                reply += "\n\nMore streamed text $index."
                dao.updateContent(replyId, reply, "streaming", null)
                delay(100)
            }
            compose.waitForIdle()
            delay(200)
            compose.waitForIdle()
            assertEquals(
                "Streaming updates while scrolled away must not move the reading position",
                readingPosition,
                position(),
                0.0001f,
            )
            compose.onNodeWithContentDescription("Jump to latest message").assertIsDisplayed()
            val beforeFinish = position()
            reply += "\n\nFinal text arriving with completion."
            dao.updateContent(replyId, reply, "done", null)
            delay(300)
            compose.waitForIdle()
            assertEquals(
                "Finishing a reply must not move the reading position",
                beforeFinish,
                position(),
                0.0001f,
            )
            compose.onNodeWithContentDescription("Jump to latest message").assertIsDisplayed()
            list.performScrollToIndex(3)
            compose.waitForIdle()
            delay(150)
            compose.waitForIdle()
            val historyPosition = position()
            assertTrue("Programmatic scroll away must not snap back", maxPosition() - historyPosition > 0.5f)
            dao.updateContent(replyId, "$reply\n\nFinal text", "done", null)
            delay(300)
            compose.waitForIdle()
            assertEquals("Finishing a reply must not pull history back down", historyPosition, position(), 0.0001f)
            compose.onNodeWithContentDescription("Jump to latest message").assertIsDisplayed().performClick()
            compose.waitUntil(5000) { atBottom() }
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Jump to latest message").assertDoesNotExist()
            reply += "\n\nFollowing must resume after tapping the arrow.\n".repeat(20)
            dao.updateContent(replyId, reply, "streaming", null)
            delay(350)
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Jump to latest message").assertDoesNotExist()
            assertTrue("Arrow must resume following at the bottom", atBottom())
            compose.onNodeWithContentDescription("Jump to latest message").assertDoesNotExist()
            // Manual scroll away, then swipe back to the bottom: following must resume by itself.
            list.performTouchInput { swipeDown(durationMillis = 400) }
            compose.waitForIdle()
            delay(100)
            compose.waitForIdle()
            assertTrue("Manual scroll away must pause following", !atBottom())
            compose.onNodeWithContentDescription("Jump to latest message").assertIsDisplayed()
            list.performTouchInput { swipeUp(durationMillis = 400) }
            compose.waitUntil(5000) { atBottom() }
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Jump to latest message").assertDoesNotExist()
            reply += "\n\nFollowing resumes after manual return.\n".repeat(10)
            dao.updateContent(replyId, reply, "streaming", null)
            delay(350)
            compose.waitForIdle()
            assertTrue("Manual return to bottom must resume following", atBottom())
            compose.onNodeWithContentDescription("Jump to latest message").assertDoesNotExist()
        } finally {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                try {
                    updates?.cancelAndJoin()
                    container.chatRepository.deleteConversation(conversation.id)
                } finally {
                    server.shutdown()
                }
            }
        }
    }
}
