package dev.lmchat.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownBlocksTest {
    @Test
    fun plainMarkdownStaysInOneTextBlock() {
        assertEquals(
            listOf(MarkdownSourceBlock.Text("# Title\n\nBody with `code`")),
            splitMarkdownBlocks("# Title\n\nBody with `code`\n"),
        )
    }

    @Test
    fun fencedCodeBlocksAreSplitOutWithLanguageAndRemainderText() {
        val source = "Before\n\n```kotlin\nval long = something() // ``` not a closer\n```\n\nAfter"
        assertEquals(
            listOf(
                MarkdownSourceBlock.Text("Before"),
                MarkdownSourceBlock.Code("val long = something() // ``` not a closer", "kotlin"),
                MarkdownSourceBlock.Text("After"),
            ),
            splitMarkdownBlocks(source),
        )
    }

    @Test
    fun crlfLineEndingsCloseFencesAndAllowFourSpaceIndentNotToClose() {
        val source = "```kotlin\r\nval x = 1\r\n    ```\r\n    still code\r\n```\r\n**After**\r\n"
        assertEquals(
            listOf(
                MarkdownSourceBlock.Code("val x = 1\n    ```\n    still code", "kotlin"),
                MarkdownSourceBlock.Text("**After**"),
            ),
            splitMarkdownBlocks(source),
        )
    }

    @Test
    fun unclosedFenceDuringStreamingKeepsAllRemainingLinesInCode() {
        val source = "Intro\n~~~python\nprint('hi')\nprint('world')"
        assertEquals(
            listOf(
                MarkdownSourceBlock.Text("Intro"),
                MarkdownSourceBlock.Code("print('hi')\nprint('world')", "python"),
            ),
            splitMarkdownBlocks(source),
        )
    }
}
