package dev.lmchat.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSearchTest {
    private val messages = listOf(
        UiMessage("1", "user", "Alpha beta", 1, "done", null),
        UiMessage("2", "assistant", "Gamma delta", 2, "done", null),
        UiMessage(
            "3", "user", "Attachment only", 3, "done", null,
            attachments = listOf(Attachment(AttachmentKind.DOCUMENT, "Notes.txt", null, text = "Phrase inside the document")),
        ),
        UiMessage(
            "4", "assistant", "", 4, "done", null,
            trace = listOf(TraceEntry(TraceKind.TOOL, toolName = "web_search")),
        ),
        UiMessage(
            "5", "assistant", "Visible reply", 5, "done", null,
            reasoning = "hidden reasoning phrase",
            trace = listOf(TraceEntry(TraceKind.THOUGHT, text = "hidden thought phrase")),
        ),
    )

    @Test fun matchesCaseInsensitiveContentAttachmentsAndTrace() {
        assertEquals(listOf("1"), searchChatMessages(messages, "  ALPHA ").map { it.id })
        assertEquals(listOf("3"), searchChatMessages(messages, "phrase inside").map { it.id })
        assertEquals(listOf("3"), searchChatMessages(messages, "notes.txt").map { it.id })
        assertEquals(listOf("4"), searchChatMessages(messages, "WEB_SEARCH").map { it.id })
        assertEquals(messages, searchChatMessages(messages, "   "))
    }

    @Test fun reasoningAndThoughtsAreNotSearched() {
        assertEquals(emptyList<String>(), searchChatMessages(messages, "hidden reasoning").map { it.id })
        assertEquals(emptyList<String>(), searchChatMessages(messages, "hidden thought").map { it.id })
    }

    @Test fun hitsCountEveryHighlightedOccurrenceAcrossMessages() {
        val messages = listOf(
            UiMessage("a", "assistant", "alpha one alpha two", 1, "done", null),
            UiMessage("b", "user", "Alpha again", 2, "done", null),
        )
        val hits = searchChatHits(messages, "alpha")
        assertEquals(3, hits.size)
        assertEquals(listOf("a", "a", "b"), hits.map { it.message.id })
        assertEquals(listOf(0, 1, 0), hits.map { it.occurrence })
        assertEquals(listOf("a", "b"), searchChatMessages(messages, "alpha").map { it.id })
    }

    @Test fun hitSnippetCentersOnSelectedOccurrence() {
        val message = UiMessage("m", "assistant", "alpha first ... alpha second ... alpha third", 1, "done", null)
        val hits = searchChatHits(listOf(message), "alpha")
        assertEquals(3, hits.size)
        val second = chatSearchHitSnippet(hits[1], "alpha", radius = 8)
        assertTrue(second, second.contains("alpha second"))
        assertTrue(second.startsWith("…"))
        val excerpt = chatSearchHitExcerpt(hits[1], "alpha", radius = 8)
        assertEquals(0, excerpt.activeOccurrence)
    }

    @Test fun markdownStrippingPreservesCodeUnderscores() {
        val message = UiMessage("m", "assistant", "Use **bold** and `snake_case` and *em*.", 1, "done", null)
        val hits = searchChatHits(listOf(message), "snake_case")
        assertEquals(1, hits.size)
        val snippet = chatSearchHitSnippet(hits.single(), "snake_case")
        assertTrue(snippet, snippet.contains("snake_case"))
    }

    @Test fun snippetCentersOnMatchAndCollapsesWhitespace() {
        val text = "one\n\n two three FOUR five " + "x".repeat(100)
        val snippet = searchSnippet(text, "four", radius = 8)
        assertTrue(snippet, snippet.contains("FOUR"))
        assertTrue(snippet.startsWith("…"))
        assertTrue(snippet.endsWith("…"))
        val spaced = searchSnippet("a hotel  room here", "hotel  room", radius = 3)
        assertTrue(spaced, spaced.contains("hotel room"))
        assertEquals("", searchSnippet(null, "x"))
    }
}
