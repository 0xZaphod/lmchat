package dev.lmchat.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UsageTest {
    @Test fun opencodeUsageIncludesCachedPromptTokens() {
        val usage = JSON.decodeFromString(
            Usage.serializer(),
            """{"prompt_tokens":15,"completion_tokens":5,"total_tokens":20,"opencode":{"tokens":{"input":15,"output":5,"reasoning":3,"cache_read":15000,"cache_write_5m":100,"cache_write_1h":200}}}""",
        )
        assertEquals(15320, usage.contextTokens)
    }

    @Test fun partialOpenCodeUsageStillCountsPresentFields() {
        val usage = JSON.decodeFromString(
            Usage.serializer(),
            """{"total_tokens":20,"opencode":{"tokens":{"cache_read":9000,"output":300}}}""",
        )
        assertEquals(9300, usage.contextTokens)
    }

    @Test fun standardUsageFallbacksStillWork() {
        assertEquals(20, JSON.decodeFromString(Usage.serializer(), """{"total_tokens":20}""").contextTokens)
        assertEquals(20, JSON.decodeFromString(Usage.serializer(), """{"prompt_tokens":15,"completion_tokens":5}""").contextTokens)
        assertNull(JSON.decodeFromString(Usage.serializer(), """{"prompt_tokens":15}""").contextTokens)
    }
}
