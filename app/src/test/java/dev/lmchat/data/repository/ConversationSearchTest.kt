package dev.lmchat.data.repository

import dev.lmchat.data.local.ConversationEntity
import dev.lmchat.data.local.ConversationWithPreview
import dev.lmchat.domain.Attachment
import dev.lmchat.domain.AttachmentKind
import dev.lmchat.domain.TraceEntry
import dev.lmchat.domain.TraceKind
import dev.lmchat.domain.UiMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationSearchTest {
    private fun conversation(id: String, title: String) = ConversationWithPreview(
        ConversationEntity(id, title, 1, 1),
        "latest",
    )

    @Test fun matchesTitleContentAttachmentsAndNonThoughtTraceWithUnicodeCaseFolding() {
        val conversations = listOf(
            conversation("title", "Café trip"),
            conversation("attachment", "Docs"),
            conversation("trace", "Tools"),
            conversation("hidden", "Hidden"),
        )
        val messages = mapOf(
            "attachment" to listOf(
                UiMessage(
                    "a", "user", "See file", 1, "done", null,
                    attachments = listOf(Attachment(AttachmentKind.DOCUMENT, "plan.txt", null, text = "Quarterly forecast")),
                ),
            ),
            "trace" to listOf(
                UiMessage(
                    "b", "assistant", "", 2, "done", null,
                    trace = listOf(TraceEntry(TraceKind.TOOL, toolName = "web_search")),
                ),
            ),
            "hidden" to listOf(
                UiMessage(
                    "c", "assistant", "normal answer", 3, "done", null,
                    reasoning = "secret phrase",
                    trace = listOf(TraceEntry(TraceKind.THOUGHT, text = "secret phrase")),
                ),
            ),
        )

        assertEquals(listOf("title"), conversationSearchMatches(conversations, messages, "CAFÉ").map { it.conversationId })
        val attachment = conversationSearchMatches(conversations, messages, "forecast").single()
        assertEquals("attachment", attachment.conversationId)
        assertTrue(attachment.snippet.orEmpty().contains("Quarterly forecast"))
        assertEquals(listOf("trace"), conversationSearchMatches(conversations, messages, "WEB_SEARCH").map { it.conversationId })
        assertTrue(conversationSearchMatches(conversations, messages, "secret phrase").isEmpty())
    }
}
