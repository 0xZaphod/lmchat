package dev.lmchat.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DsmlToolCallsTest {
    private val screenshotSample = """
        Some prose before the call.
        < | DSML | calls> < | DSML | invoke name="web_search"> < | DSML | parameter name="query" string="true">Lasea Sverige lavendelolja Silexan receptfritt läkemedel Schwabe</ | DSML | parameter> </ | DSML | invoke> < | DSML | invoke name="web_search"> < | DSML | parameter name="query" string="true">Silexan trademark Dr. Willmar Schwabe extract supplier only manufacturer</ | DSML | parameter> </ | DSML | invoke> </ | DSML | calls>
    """.trimIndent()

    @Test fun parsesLeakedDsmlCallsAndPreservesProse() {
        assertTrue(containsDsmlToolCalls(screenshotSample))
        val calls = parseDsmlToolCalls(screenshotSample)
        assertEquals(2, calls.size)
        assertEquals("web_search", calls[0].name)
        assertEquals(
            """{"query":"Lasea Sverige lavendelolja Silexan receptfritt läkemedel Schwabe"}""",
            calls[0].arguments,
        )
        assertEquals("web_search", calls[1].name)
        assertTrue(calls[1].arguments.contains("Dr. Willmar Schwabe"))
        assertEquals("Some prose before the call.", visibleContentWithoutDsml(screenshotSample))
    }

    @Test fun parsesAsciiSinglePipesAndMultipleParameters() {
        val text = """
            <|DSML|calls><|DSML|invoke name='fetch_url'>
            <|DSML|parameter name="url" string="true">https://example.com/a?b=1</|DSML|parameter>
            <|DSML|parameter name="note" string="true">two words</|DSML|parameter>
            </|DSML|invoke></|DSML|calls>
        """.trimIndent()
        assertTrue(containsDsmlToolCalls(text))
        val call = parseDsmlToolCalls(text).single()
        assertEquals("fetch_url", call.name)
        assertEquals(
            """{"url":"https://example.com/a?b=1","note":"two words"}""",
            call.arguments,
        )
        assertEquals("", visibleContentWithoutDsml(text))
    }

    @Test fun parsesCanonicalToolCallsEnvelopeAndStripsOrphanClosers() {
        val canonical = """
            Answer intro.
            <｜｜DSML｜｜ tool_calls><｜｜DSML｜｜ invoke name="web_search">
            <｜｜DSML｜｜ parameter name="query" string="true">canonical query</｜｜DSML｜｜ parameter>
            </｜｜DSML｜｜ invoke></｜｜DSML｜｜ tool_calls>
        """.trimIndent()
        assertTrue(containsDsmlToolCalls(canonical))
        val call = parseDsmlToolCalls(canonical).single()
        assertEquals("web_search", call.name)
        assertEquals("""{"query":"canonical query"}""", call.arguments)
        assertEquals("Answer intro.", visibleContentWithoutDsml(canonical))

        val orphan = "Some text. </｜｜DSML｜｜ parameter></｜｜DSML｜｜ invoke></｜｜DSML｜｜ calls>"
        assertTrue(containsDsmlToolCalls(orphan))
        assertEquals("Some text.", visibleContentWithoutDsml(orphan))
        assertTrue(parseDsmlToolCalls(orphan).isEmpty())
    }

    @Test fun ignoresRegularTextAndPlainNonDsmlTags() {
        assertFalse(containsDsmlToolCalls("Plain answer with <tag> and a > b"))
        assertTrue(parseDsmlToolCalls("Plain answer with <tag>").isEmpty())
        val plain = "<invoke name=\"web_search\"><parameter name=\"query\">example</parameter></invoke>"
        assertFalse(containsDsmlToolCalls(plain))
        assertTrue(parseDsmlToolCalls(plain).isEmpty())
        assertEquals(plain, visibleContentWithoutDsml(plain))
    }
}
