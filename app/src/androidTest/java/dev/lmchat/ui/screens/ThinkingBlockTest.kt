package dev.lmchat.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.lmchat.LMChatApplication
import dev.lmchat.data.local.MessageEntity
import dev.lmchat.data.remote.REQUEST_JSON
import dev.lmchat.data.remote.SearchClient
import dev.lmchat.data.remote.SearchResult
import dev.lmchat.data.remote.WebTools
import dev.lmchat.domain.TraceEntry
import dev.lmchat.domain.TraceKind
import dev.lmchat.ui.theme.LMChatTheme
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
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

    @Test fun toolTraceShowsInlineRowAndOpensDetailsSheet() {
        val chat = runBlocking { container.chatRepository.createConversation(null, null, null) }
        val trace = """[{"kind":"TEXT","text":"Checking."},{"kind":"TOOL","toolName":"web_search","arguments":"{\"query\":\"test query\"}","result":"Result body content"}]"""
        val replyId = UUID.randomUUID().toString()
        try {
            runBlocking {
                container.database.messageDao().insert(
                    MessageEntity(replyId, chat.id, "assistant", "Final answer", 1, trace = trace),
                )
            }
            compose.setContent { LMChatTheme { ChatScreen(chat.id, {}, {}) } }
            compose.waitUntil(5000) {
                compose.onAllNodes(hasText("Searched for “test query”")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onAllNodes(hasText("Result body content", substring = true))
                .fetchSemanticsNodes()
                .also { assertTrue("Closed tool details must not show result body", it.isEmpty()) }
            compose.onNodeWithText("Searched for “test query”").performTouchInput { click() }
            compose.waitUntil(5000) {
                compose.onAllNodes(hasText("Result body content", substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
        } finally {
            runBlocking { container.chatRepository.deleteConversation(chat.id) }
        }
    }

    @Test fun toolOverviewSeparatesCollapsesAndExpandsResults() {
        val chat = runBlocking { container.chatRepository.createConversation(null, null, null) }
        val result = SearchClient.formatResults(
            "local models",
            listOf(
                SearchResult("First result", "https://example.com/one", "First snippet text"),
                SearchResult("Second result", "https://github.com/two", "Second snippet text"),
            ),
        )
        val trace = REQUEST_JSON.encodeToString(
            listOf(
                TraceEntry(
                    kind = TraceKind.TOOL,
                    toolName = WebTools.TOOL_SEARCH,
                    arguments = """{"query":"local models"}""",
                    result = result,
                ),
            ),
        )
        val replyId = UUID.randomUUID().toString()
        try {
            runBlocking {
                container.database.messageDao().insert(
                    MessageEntity(replyId, chat.id, "assistant", "Final answer", 1, trace = trace),
                )
            }
            compose.setContent { LMChatTheme { ChatScreen(chat.id, {}, {}) } }
            compose.waitUntil(5000) {
                compose.onAllNodes(hasText("Searched for “local models”")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Searched for “local models”").performClick()
            compose.waitUntil(5000) {
                compose.onAllNodes(hasText("First result")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.waitForIdle()
            assertTrue(
                "Collapsed results must show snippets",
                compose.onAllNodes(hasText("First snippet text", substring = true)).fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodes(hasText("Second snippet text", substring = true)).fetchSemanticsNodes().isNotEmpty(),
            )
            compose.onAllNodesWithContentDescription("Expand result")[0].performClick()
            compose.waitUntil(5000) {
                compose.onAllNodesWithContentDescription("Collapse result").fetchSemanticsNodes().isNotEmpty()
            }
            assertTrue(
                "Expanding one result must leave the other collapsed",
                compose.onAllNodesWithContentDescription("Expand result").fetchSemanticsNodes().size == 1,
            )
            compose.onAllNodesWithContentDescription("Collapse result")[0].performClick()
            compose.waitUntil(5000) {
                compose.onAllNodesWithContentDescription("Expand result").fetchSemanticsNodes().size == 2
            }
            compose.onAllNodesWithContentDescription("Expand result")[1].performClick()
            compose.waitUntil(5000) {
                compose.onAllNodesWithContentDescription("Collapse result").fetchSemanticsNodes().size == 1
            }
        } finally {
            runBlocking { container.chatRepository.deleteConversation(chat.id) }
        }
    }

    @Test fun thoughtTraceDisplaysDuration() {
        val chat = runBlocking { container.chatRepository.createConversation(null, null, null) }
        val trace = REQUEST_JSON.encodeToString(
            listOf(TraceEntry(TraceKind.THOUGHT, text = "Thought body.", durationMs = 12_000)),
        )
        val replyId = UUID.randomUUID().toString()
        try {
            runBlocking {
                container.database.messageDao().insert(
                    MessageEntity(replyId, chat.id, "assistant", "Answer", 1, trace = trace),
                )
            }
            compose.setContent { LMChatTheme { ChatScreen(chat.id, {}, {}) } }
            compose.waitUntil(5000) {
                compose.onAllNodes(hasText("Thoughts")).fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodes(hasText("12s")).fetchSemanticsNodes().isNotEmpty()
            }
        } finally {
            runBlocking { container.chatRepository.deleteConversation(chat.id) }
        }
    }

    @Test fun streamingThoughtFollowsNewestLines() {
        val settings = container.settings
        val previousThinking = settings.showThinking.value
        settings.setShowThinking(true)
        val chat = runBlocking { container.chatRepository.createConversation(null, null, null) }
        val replyId = UUID.randomUUID().toString()
        val dao = container.database.messageDao()
        var reasoning = (1..12).joinToString("\n") { "Thought line $it" }
        try {
            runBlocking {
                dao.insert(
                    MessageEntity(replyId, chat.id, "assistant", "", 1, status = "streaming", reasoning = reasoning),
                )
            }
            compose.setContent { LMChatTheme { ChatScreen(chat.id, {}, {}) } }
            fun thoughtRange() = compose.onAllNodes(hasScrollAction(), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .first {
                    it.config.contains(SemanticsProperties.VerticalScrollAxisRange) &&
                        it.boundsInRoot.height in 40f..with(compose.density) { 160.dp.toPx() }
                }.config[SemanticsProperties.VerticalScrollAxisRange]
            compose.waitUntil(5000) {
                runCatching { thoughtRange().maxValue() > 0f }.getOrDefault(false)
            }
            repeat(30) { index ->
                reasoning += "\nStreaming line $index adds more thought text."
                runBlocking {
                    dao.updateContentReasoningTrace(replyId, "", reasoning, null, "streaming", null)
                }
                Thread.sleep(40)
            }
            compose.waitUntil(5000) {
                runCatching {
                    val range = thoughtRange()
                    range.maxValue() > 0f && range.value() >= range.maxValue() - 1f
                }.getOrDefault(false)
            }
        } finally {
            settings.setShowThinking(previousThinking)
            runBlocking { container.chatRepository.deleteConversation(chat.id) }
        }
    }
}
