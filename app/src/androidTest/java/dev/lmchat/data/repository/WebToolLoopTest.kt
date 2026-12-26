package dev.lmchat.data.repository

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.lmchat.data.local.AppDatabase
import dev.lmchat.data.remote.LmStudioClient
import dev.lmchat.data.remote.SearchClient
import dev.lmchat.domain.ServerInfo
import dev.lmchat.domain.TraceKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WebToolLoopTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private val ddgHtml = """
        <html><body><div class="result results_links">
        <a class="result__a" href="https://example.com/result">Example Result</a>
        <a class="result__snippet">Snippet about the example.</a>
        </div></body></html>
    """.trimIndent()

    private fun sse(body: String) = MockResponse()
        .setHeader("Content-Type", "text/event-stream")
        .setBody(body)

    private fun toolCallStream() = sse(
        "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"Need current info. \"},\"finish_reason\":null}]}\n\n" +
            "data: {\"choices\":[{\"delta\":{\"content\":\"Let me check. \"},\"finish_reason\":null}]}\n\n" +
            "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_1\"," +
            "\"type\":\"function\",\"function\":{\"name\":\"web_search\",\"arguments\":\"{\\\"query\\\":\\\"test\\\"}\"}}]}," +
            "\"finish_reason\":null}]}\n\n" +
            "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"tool_calls\"}]}\n\n" +
            "data: [DONE]\n\n",
    )

    @Test fun searchResultIsFedBackAndFinalAnswerIsTheOnlyAssistantRow() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val llm = MockWebServer()
        val searchServer = MockWebServer()
        llm.start()
        searchServer.start()
        try {
            llm.enqueue(toolCallStream())
            llm.enqueue(sse(
                "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"Found it. \"},\"finish_reason\":null}]}\n\n" +
                    "data: {\"choices\":[{\"delta\":{\"content\":\"Final answer with [link](https://example.com/result).\"}}]}\n\n" +
                    "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\n" +
                    "data: [DONE]\n\n",
            ))
            searchServer.enqueue(MockResponse().setBody(ddgHtml))

            val repo = ChatRepository(
                db = db,
                client = LmStudioClient(LmStudioClient.buildClient()),
                scope = scope,
                searchClient = SearchClient(
                    okhttp3.OkHttpClient.Builder().followRedirects(false).build(),
                    ddgHtmlUrl = searchServer.url("/html").toString(),
                ),
            )
            val info = ServerInfo("127.0.0.1", llm.port)
            val chat = repo.createConversation(info, "model", null)
            val activities = mutableListOf<String?>()
            val assistantId = repo.sendChat(
                conversation = chat,
                server = info,
                model = "model",
                userText = "What is the latest?",
                userAttachments = emptyList(),
                webTools = true,
                onToolActivity = { activities += it },
                onProgress = { _, _ -> },
            )
            val messages = withTimeout(10_000) {
                repo.observeMessages(chat.id).first { rows ->
                    rows.any { it.id == assistantId && it.status != "streaming" }
                }
            }
            assertEquals(2, messages.size)
            val assistant = messages.first { it.id == assistantId }
            assertEquals("done", assistant.status)
            assertTrue(assistant.content.startsWith("Final answer"))
            assertFalse(assistant.content.contains("Let me check."))
            val trace = assistant.trace
            assertEquals(
                listOf(TraceKind.THOUGHT, TraceKind.TEXT, TraceKind.TOOL, TraceKind.THOUGHT),
                trace.map { it.kind },
            )
            assertTrue(trace[0].text.contains("Need current info."))
            assertEquals("Let me check.", trace[1].text)
            assertEquals("web_search", trace[2].toolName)
            assertTrue(trace[2].arguments.contains("\"query\""))
            assertTrue(trace[2].result.orEmpty().contains("Example Result"))
            assertTrue(trace[3].text.contains("Found it."))
            assertTrue((trace[0].durationMs ?: 0L) > 0L)
            assertTrue((trace[3].durationMs ?: 0L) > 0L)
            assertTrue(activities.any { it == "Searching the web…" })
            assertEquals(1, searchServer.requestCount)

            val firstRequest = llm.takeRequest().body.readUtf8()
            assertTrue(firstRequest.contains("\"tools\""))
            assertTrue(firstRequest.contains("web_search"))
            val second = llm.takeRequest().body.readUtf8()
            val secondJson = dev.lmchat.data.remote.JSON.parseToJsonElement(second).jsonObject
            val sent = secondJson["messages"]!!.jsonArray.map { it.jsonObject }
            val toolMessage = sent.last()
            assertEquals("tool", toolMessage["role"]!!.jsonPrimitive.content)
            assertEquals("call_1", toolMessage["tool_call_id"]!!.jsonPrimitive.content)
            assertTrue(toolMessage["content"]!!.jsonPrimitive.content.contains("Example Result"))
            val assistantCall = sent[sent.size - 2]
            assertEquals("assistant", assistantCall["role"]!!.jsonPrimitive.content)
            assertEquals(1, assistantCall["tool_calls"]!!.jsonArray.size)
        } finally {
            scope.cancel()
            db.close()
            llm.shutdown()
            searchServer.shutdown()
        }
    }

    @Test fun leakedDsmlToolCallsAreRecoveredAndExecuted() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val llm = MockWebServer()
        val searchServer = MockWebServer()
        llm.start()
        searchServer.start()
        fun chunk(content: String): String {
            val escaped = content.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
            return "data: {\"choices\":[{\"delta\":{\"content\":\"$escaped\"},\"finish_reason\":null}]}\n\n"
        }
        try {
            val dsml = "< | DSML | calls>< | DSML | invoke name=\"web_search\">< | DSML | parameter name=\"query\" string=\"true\">test query</ | DSML | parameter></ | DSML | invoke></ | DSML | calls>"
            val split = dsml.length / 2
            llm.enqueue(sse(
                chunk("Let me check. ") +
                    chunk(dsml.substring(0, split)) +
                    chunk(dsml.substring(split)) +
                    "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\n" +
                    "data: [DONE]\n\n",
            ))
            llm.enqueue(sse(
                chunk("Recovered answer.") +
                    "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\n" +
                    "data: [DONE]\n\n",
            ))
            searchServer.enqueue(MockResponse().setBody(ddgHtml))
            val repo = ChatRepository(
                db = db,
                client = LmStudioClient(LmStudioClient.buildClient()),
                scope = scope,
                searchClient = SearchClient(
                    okhttp3.OkHttpClient.Builder().followRedirects(false).build(),
                    ddgHtmlUrl = searchServer.url("/html").toString(),
                ),
            )
            val info = ServerInfo("127.0.0.1", llm.port)
            val chat = repo.createConversation(info, "model", null)
            val assistantId = repo.sendChat(
                conversation = chat,
                server = info,
                model = "model",
                userText = "Search this",
                userAttachments = emptyList(),
                webTools = true,
                onProgress = { _, _ -> },
            )
            val messages = withTimeout(10_000) {
                repo.observeMessages(chat.id).first { rows ->
                    rows.any { it.id == assistantId && it.status != "streaming" }
                }
            }
            val assistant = messages.first { it.id == assistantId }
            assertEquals("done", assistant.status)
            assertEquals("Recovered answer.", assistant.content)
            assertFalse(assistant.content.contains("DSML"))
            val toolEntry = assistant.trace.first { it.kind == TraceKind.TOOL }
            assertEquals("web_search", toolEntry.toolName)
            assertTrue(toolEntry.arguments.contains("test query"))
            assertTrue(toolEntry.result.orEmpty().contains("Example Result"))
            assertTrue(assistant.trace.filter { it.kind == TraceKind.TEXT }.any { it.text == "Let me check." })
            assertEquals(1, searchServer.requestCount)
            assertEquals(2, llm.requestCount)
        } finally {
            scope.cancel()
            db.close()
            llm.shutdown()
            searchServer.shutdown()
        }
    }

    @Test fun disabledWebToolsSendNoToolsField() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val llm = MockWebServer()
        llm.start()
        try {
            llm.enqueue(sse("data: {\"choices\":[{\"delta\":{\"content\":\"Plain reply\"}}]}\n\n" +
                "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\n" +
                "data: [DONE]\n\n"))
            val repo = ChatRepository(db, LmStudioClient(LmStudioClient.buildClient()), scope)
            val info = ServerInfo("127.0.0.1", llm.port)
            val chat = repo.createConversation(info, "model", null)
            val assistantId = repo.sendChat(
                conversation = chat,
                server = info,
                model = "model",
                userText = "Hello",
                userAttachments = emptyList(),
                onProgress = { _, _ -> },
            )
            withTimeout(10_000) {
                repo.observeMessages(chat.id).first { rows ->
                    rows.any { it.id == assistantId && it.status != "streaming" }
                }
            }
            val body = llm.takeRequest().body.readUtf8()
            assertFalse(body.contains("\"tools\""))
            assertFalse(body.contains("tool_choice"))
        } finally {
            scope.cancel()
            db.close()
            llm.shutdown()
        }
    }
}
