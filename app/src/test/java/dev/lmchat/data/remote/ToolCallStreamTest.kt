package dev.lmchat.data.remote

import dev.lmchat.domain.ServerInfo
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ToolCallStreamTest {

    @Test fun fragmentedToolCallDeltasAreAssembled() {
        MockWebServer().use { mock ->
            mock.enqueue(
                MockResponse()
                    .setHeader("Content-Type", "text/event-stream")
                    .setBody(
                        "data: {\"choices\":[{\"delta\":{\"role\":\"assistant\",\"tool_calls\":[" +
                            "{\"index\":0,\"id\":\"call_1\",\"type\":\"function\",\"function\":{\"name\":\"web_search\",\"arguments\":\"{\\\"que\"}}]}," +
                            "\"finish_reason\":null}]}\n\n" +
                            "data: {\"choices\":[{\"delta\":{\"tool_calls\":[" +
                            "{\"index\":0,\"function\":{\"arguments\":\"ry\\\":\\\"kotlin\\\"}\"}}]}," +
                            "\"finish_reason\":null}]}\n\n" +
                            "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"tool_calls\"}]}\n\n" +
                            "data: [DONE]\n\n",
                    ),
            )
            mock.start()
            val done = CountDownLatch(1)
            var calls: List<ToolCall> = emptyList()
            var complete: String? = null
            var failure: Throwable? = null
            LmStudioClient(LmStudioClient.buildClient()).streamChat(
                ServerInfo(mock.hostName, mock.port),
                ChatRequest("model", emptyList(), tools = WebTools.definitions(), tool_choice = "auto"),
                onToken = {},
                onComplete = { complete = it; done.countDown() },
                onError = { failure = it; done.countDown() },
                onToolCalls = { calls = it },
            )
            assertTrue(done.await(5, TimeUnit.SECONDS))
            assertNull(failure)
            assertEquals("", complete)
            assertEquals(1, calls.size)
            assertEquals("call_1", calls[0].id)
            assertEquals("web_search", calls[0].name)
            assertEquals("""{"query":"kotlin"}""", calls[0].arguments)
            val body = mock.takeRequest().body.readUtf8()
            assertTrue(body.contains("\"tools\""))
            assertTrue(body.contains("\"tool_choice\":\"auto\""))
            assertTrue(body.contains("\"web_search\""))
        }
    }

    @Test fun reasoningDeltasAreDeliveredSeparatelyFromContent() {
        MockWebServer().use { mock ->
            mock.enqueue(
                MockResponse()
                    .setHeader("Content-Type", "text/event-stream")
                    .setBody(
                        "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"Think \"}}]}\n\n" +
                            "data: {\"choices\":[{\"delta\":{\"reasoning\":\"more\"}}]}\n\n" +
                            "data: {\"choices\":[{\"delta\":{\"content\":\"Answer\"}}]}\n\n" +
                            "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\n" +
                            "data: [DONE]\n\n",
                    ),
            )
            mock.start()
            val done = CountDownLatch(1)
            val reasoning = StringBuilder()
            val tokens = StringBuilder()
            var complete: String? = null
            var failure: Throwable? = null
            LmStudioClient(LmStudioClient.buildClient()).streamChat(
                ServerInfo(mock.hostName, mock.port),
                ChatRequest("model", emptyList()),
                onToken = { tokens.append(it) },
                onComplete = { complete = it; done.countDown() },
                onError = { failure = it; done.countDown() },
                onReasoning = { reasoning.append(it) },
            )
            assertTrue(done.await(5, TimeUnit.SECONDS))
            assertNull(failure)
            assertEquals("Think more", reasoning.toString())
            assertEquals("Answer", tokens.toString())
            assertEquals("Answer", complete)
        }
    }

    @Test fun nonStreamedJsonResponseDeliversContentThroughOnTokenAndOnComplete() {
        MockWebServer().use { mock ->
            mock.enqueue(
                MockResponse()
                    .setHeader("Content-Type", "application/json")
                    .setBody(
                        """{"choices":[{"message":{"role":"assistant","content":"Hello from JSON","reasoning_content":"Because"},"finish_reason":"stop"}],""" +
                            """"usage":{"prompt_tokens":4,"total_tokens":7}}""",
                    ),
            )
            mock.start()
            val done = CountDownLatch(1)
            val tokens = StringBuilder()
            val reasoning = StringBuilder()
            var complete: String? = null
            var failure: Throwable? = null
            var usage: Int? = null
            LmStudioClient(LmStudioClient.buildClient()).streamChat(
                ServerInfo(mock.hostName, mock.port),
                ChatRequest("model", emptyList()),
                onToken = { tokens.append(it) },
                onComplete = { complete = it; done.countDown() },
                onError = { failure = it; done.countDown() },
                onContextTokens = { usage = it },
                onReasoning = { reasoning.append(it) },
            )
            assertTrue(done.await(5, TimeUnit.SECONDS))
            assertNull(failure)
            assertEquals("Because", reasoning.toString())
            assertEquals("Hello from JSON", tokens.toString())
            assertEquals("Hello from JSON", complete)
            assertEquals(7, usage)
        }
    }

    @Test fun requestOmitsNullToolsAndCarriesToolMessages() {
        val request = ChatRequest(
            model = "model",
            messages = listOf(
                ChatMessageDto(
                    role = "assistant",
                    content = JsonNull,
                    tool_calls = listOf(ToolCallDto("call_1", function = FunctionCallDto("web_search", """{"query":"x"}"""))),
                ),
                ChatMessageDto(
                    role = "tool",
                    content = JsonPrimitive("Web search results"),
                    tool_call_id = "call_1",
                    name = "web_search",
                ),
            ),
        )
        val json = JSON.parseToJsonElement(request.toJsonString()).jsonObject
        assertFalse(json.containsKey("tools"))
        assertFalse(json.containsKey("temperature"))
        val messages = json["messages"]!!.jsonArray
        val assistant = messages[0].jsonObject
        assertEquals("assistant", assistant["role"]!!.jsonPrimitive.content)
        assertEquals("call_1", assistant["tool_calls"]!!.jsonArray[0].jsonObject["id"]!!.jsonPrimitive.content)
        val tool = messages[1].jsonObject
        assertEquals("call_1", tool["tool_call_id"]!!.jsonPrimitive.content)
        assertEquals("web_search", tool["name"]!!.jsonPrimitive.content)
    }
}
