package dev.lmchat.ui.components

import android.text.Spanned
import android.widget.TextView
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.lmchat.ui.theme.LMChatTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AssistantMarkdownTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun renderer() = createMarkdownRenderer(context, -1, -3355444, -15658735, -7829368)
    private fun Spanned.hasSpan(name: String) =
        getSpans(0, length, Any::class.java).any { it.javaClass.simpleName == name }

    @Test fun commonMarkdownIsStyledRatherThanShownAsMarkup() {
        val rendered = renderer().toMarkdown("""
            # Heading

            **bold**, *italic*, ~~removed~~, `inline`

            > quotation

            - first
            - second

            1. ordered

            [Example](https://example.com)

            ```kotlin
            val greeting = "hello"
            ```
        """.trimIndent())
        assertTrue(rendered.toString().contains("Heading"))
        assertFalse(rendered.toString().contains("**bold**"))
        for (span in listOf("HeadingSpan", "StrongEmphasisSpan", "EmphasisSpan", "StrikethroughSpan",
            "CodeSpan", "BlockQuoteSpan", "BulletListItemSpan", "OrderedListItemSpan", "LinkSpan", "CodeBlockSpan")) {
            assertTrue("Missing $span", rendered.hasSpan(span))
        }
    }

    @Test fun tablesAndUnfinishedStreamingBlocksRenderWithoutCrashing() {
        val renderer = renderer()
        val markdown = """
            | Name | Value |
            | --- | --- |
            | answer | **42** |

            ```kotlin
            val answer = 42
            ```
        """.trimIndent()
        // Model tokens may stop anywhere, including inside a table or fence.
        for (end in 0..markdown.length) renderer.toMarkdown(markdown.take(end))
        val rendered = renderer.toMarkdown(markdown)
        assertTrue(rendered.hasSpan("TableRowSpan"))
        assertTrue(rendered.hasSpan("CodeBlockSpan"))
    }

    @Test fun scrollingHoldsNativeTextSteadyAndCatchesUpWhenItStops() {
        val text = mutableStateOf("Initial response")
        val scrolling = mutableStateOf(false)
        var view: TextView? = null
        compose.setContent {
            LMChatTheme { AssistantMarkdown(text.value, isScrolling = scrolling.value) }
        }
        fun findTextView(node: View): TextView? {
            if (node is TextView) return node
            if (node is ViewGroup) for (index in 0 until node.childCount) {
                findTextView(node.getChildAt(index))?.let { return it }
            }
            return null
        }
        compose.runOnIdle {
            view = findTextView(compose.activity.findViewById(android.R.id.content))
        }
        // Ensure the initial response has rendered before holding during scroll.
        compose.waitUntil(5000) {
            var ready = false
            compose.runOnIdle { ready = view?.text?.toString() == "Initial response" }
            ready
        }
        compose.runOnIdle { scrolling.value = true }
        compose.runOnIdle { text.value = "Newest **streamed** response" }
        Thread.sleep(250)
        compose.runOnIdle {
            assertEquals("Initial response", view!!.text.toString())
            assertTrue(view!!.isTextSelectable)
            scrolling.value = false
        }
        compose.waitUntil(5000) {
            var caughtUp = false
            compose.runOnIdle { caughtUp = view?.text?.toString() == "Newest streamed response" }
            caughtUp
        }
    }

    @Test fun scrolledBackMessageRendersMarkdownImmediatelyWithoutRawMarkup() {
        val markdown = "# Revisit\n\n**cached bold** and `code`\n\n- one\n- two"
        val cold = "# Cold message\n\n**cold bold**"
        val visible = mutableStateOf(true)
        val showCold = mutableStateOf(false)
        compose.setContent {
            LMChatTheme {
                androidx.compose.foundation.layout.Column {
                    if (visible.value) AssistantMarkdown(markdown, Modifier.fillMaxWidth())
                    if (showCold.value) AssistantMarkdown(cold, Modifier.fillMaxWidth(), isScrolling = true)
                }
            }
        }
        fun allTextViews(node: View): List<TextView> {
            if (node is TextView) return listOf(node)
            val out = mutableListOf<TextView>()
            if (node is ViewGroup) for (index in 0 until node.childCount) {
                out += allTextViews(node.getChildAt(index))
            }
            return out
        }
        fun views() = allTextViews(compose.activity.findViewById(android.R.id.content))
        fun Spanned.hasNoRaw() = !toString().contains("**") && !toString().contains("# Cold") && !toString().contains("# Revisit")

        compose.waitUntil(5000) {
            var ok = false
            compose.runOnIdle {
                val tvs = views()
                ok = tvs.isNotEmpty() && tvs[0].text.toString().contains("cached bold") &&
                    (tvs[0].text as? Spanned)?.hasSpan("StrongEmphasisSpan") == true
            }
            ok
        }
        // Dispose like a LazyColumn item leaving composition, then re-enter.
        compose.runOnIdle { visible.value = false }
        compose.waitForIdle()
        compose.runOnIdle { visible.value = true }
        compose.runOnIdle {
            val t = views().single().text as Spanned
            assertTrue("Re-entered message showed raw markdown instead of cached: $t", t.hasSpan("StrongEmphasisSpan") && t.hasNoRaw())
        }

        // Cold message entering while scrolling must never display raw markup and should format promptly.
        compose.runOnIdle { showCold.value = true }
        compose.waitUntil(5000) {
            var ok = false
            compose.runOnIdle {
                val tvs = views()
                if (tvs.size >= 2) {
                    for (tv in tvs) assertTrue("Raw markup visible: ${tv.text}", (tv.text as Spanned).hasNoRaw())
                    ok = (tvs.last().text as Spanned).hasSpan("StrongEmphasisSpan")
                }
            }
            ok
        }
    }

    @Test fun streamingUpdatesReachSelectableNativeTextInsideAChatList() {
        val text = mutableStateOf("**Hel")
        var view: TextView? = null
        compose.setContent {
            LMChatTheme {
                LazyColumn(Modifier.fillMaxWidth()) {
                    item { AssistantMarkdown(text.value, Modifier.fillMaxWidth()) }
                }
            }
        }
        fun findTextView(node: View): TextView? {
            if (node is TextView) return node
            if (node is ViewGroup) for (index in 0 until node.childCount) {
                findTextView(node.getChildAt(index))?.let { return it }
            }
            return null
        }
        compose.waitForIdle()
        compose.runOnIdle {
            view = findTextView(compose.activity.findViewById(android.R.id.content))
        }
        assertNotNull(view)
        compose.runOnIdle { text.value = "# Result\n\n**Hello**, `world`\n\n```kotlin\nval done = true" }
        compose.waitUntil(5000) {
            var complete = false
            compose.runOnIdle { complete = view?.text?.contains("Hello") == true }
            complete
        }
        compose.onNodeWithText("val done = true").assertIsDisplayed()
        compose.runOnIdle {
            assertTrue(view!!.isTextSelectable)
            assertTrue(view!!.measuredWidth > 0)
            assertTrue(view!!.measuredHeight > 0)
            val rendered = view!!.text as Spanned
            assertTrue(rendered.hasSpan("HeadingSpan"))
            assertTrue(rendered.hasSpan("StrongEmphasisSpan"))
            assertFalse(rendered.toString().contains("**Hello**"))
        }
    }

    @Test
    fun fencedCodeBlocksRenderUnwrappedWithHorizontalScroll() {
        val code = "val aVeryLongVariableName = anotherVeryLongVariableName.withATransformation() + suffix"
        compose.setContent {
            LMChatTheme {
                AssistantMarkdown("```kotlin\n$code\n```", Modifier.fillMaxWidth())
            }
        }
        val node = compose.onNodeWithText(code).fetchSemanticsNode()
        assertTrue(node.config.contains(androidx.compose.ui.semantics.SemanticsProperties.HorizontalScrollAxisRange))
    }
}
