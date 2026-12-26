package dev.lmchat.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatExportTest {
    @Test fun markdownIncludesSystemPromptRolesAndAttachments() {
        val markdown = chatMarkdown(
            title = "Trip notes",
            systemPrompt = "Be concise.",
            messages = listOf(
                UiMessage(
                    id = "u1", role = "user", content = "Find a **hotel**",
                    createdAt = 1, status = "done", error = null,
                    attachments = listOf(
                        Attachment(AttachmentKind.IMAGE, "room.png", "image/png"),
                        Attachment(AttachmentKind.DOCUMENT, "notes.pdf", "application/pdf", text = "Hotel details"),
                    ),
                ),
                UiMessage("a1", "assistant", "# Answer\n\n- item", 2, "done", null),
                UiMessage("a2", "assistant", "", 3, "streaming", null),
            ),
        )
        assertEquals(
            """
            # Trip notes

            ## System

            Be concise.

            ## User

            Find a **hotel**

            [image: room.png]

            [document: notes.pdf]

            ```
            Hotel details
            ```

            ## Assistant

            # Answer

            - item
            """.trimIndent() + "\n",
            markdown,
        )
    }

    @Test fun documentWithBackticksUsesLongerFence() {
        val markdown = chatMarkdown(
            title = "Docs",
            systemPrompt = null,
            messages = listOf(
                UiMessage(
                    id = "u1", role = "user", content = "",
                    createdAt = 1, status = "done", error = null,
                    attachments = listOf(Attachment(AttachmentKind.DOCUMENT, "a.txt", "text/plain", text = "a ``` b")),
                ),
            ),
        )
        assertTrue(markdown.contains("````\na ``` b\n````"))
    }

    @Test fun exportFileNameSanitizesIllegalCharacters() {
        assertEquals("a_b_c.md", exportFileName("a/b:c"))
        assertEquals("chat.md", exportFileName("..."))
        assertTrue(exportFileName("A title").startsWith("A title"))
    }
}
