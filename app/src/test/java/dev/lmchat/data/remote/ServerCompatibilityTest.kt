package dev.lmchat.data.remote

import dev.lmchat.domain.Attachment
import dev.lmchat.domain.AttachmentKind
import dev.lmchat.domain.formatDurationShort
import dev.lmchat.domain.formatTokens
import dev.lmchat.domain.serverAddress
import dev.lmchat.domain.serverPort
import dev.lmchat.domain.ServerInfo
import dev.lmchat.domain.ServerType
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ServerCompatibilityTest {
    @Test fun fullUrlsDoNotRequireASeparatePort() {
        assertEquals(443, serverPort("https://models.example.com", ""))
        assertEquals(8443, serverPort("https://models.example.com:8443", ""))
        assertEquals(80, serverPort("http://models.example.com", "garbage"))
        assertEquals(1234, serverPort("100.100.10.20", "1234"))
        assertNull(serverPort("100.100.10.20", ""))
        assertNull(serverPort("https://", "1234"))
    }

    @Test fun fullUrlsAreShownWithoutTheImpliedPort() {
        assertEquals("https://opencode.ai/inference/go/openai",
            serverAddress("https://opencode.ai/inference/go/openai/", 443))
        assertEquals("100.100.10.20:1234", serverAddress("100.100.10.20", 1234))
    }

    @Test fun serverUrlsPreserveHttpsAndProxyPorts() {
        assertEquals("https://models.example.com",
            ServerInfo("https://models.example.com/", 1234).baseUrl)
        assertEquals("https://models.example.com:8443/proxy",
            ServerInfo("https://models.example.com:8443/proxy/", 1234).baseUrl)
        assertEquals("http://192.168.1.20:1234", ServerInfo("192.168.1.20", 1234).baseUrl)
        assertEquals("http://localhost:8080", ServerInfo("http://localhost:8080", 1234).baseUrl)
    }

    private fun json(text: String) = JSON.parseToJsonElement(text).jsonObject

    @Test fun contextUsageIncludesBothPromptAndCompletionTokens() {
        assertEquals(18, Usage(prompt_tokens = 16, completion_tokens = 2).contextTokens)
        assertEquals(21, Usage(prompt_tokens = 16, completion_tokens = 2, total_tokens = 21).contextTokens)
        // A prompt-only value must not be presented as the final context total.
        assertNull(Usage(prompt_tokens = 16).contextTokens)
    }

    @Test fun lmStudioUsesLoadedInstanceAndVisionFlagRatherThanTrainingMaximum() {
        val metadata = MetadataParser.lmStudio(json("""{"models":[
            {"key":"vendor/model@q3","max_context_length":262144,"loaded_instances":[],"capabilities":{"vision":true}},
            {"key":"vendor/model@q4","max_context_length":262144,"loaded_instances":[
                {"id":"model","config":{"context_length":80128}}],"capabilities":{"vision":true}}
        ]}"""), "model")!!
        assertEquals(80128, metadata.contextLength)
        assertEquals(true, metadata.supportsImages)
    }

    @Test fun unloadedTextModelHasNoConfiguredLimitAndNoImages() {
        val metadata = MetadataParser.lmStudio(json("""{"models":[{
            "key":"text-model","max_context_length":131072,"loaded_instances":[],"capabilities":{"vision":false}
        }]}"""), "text-model")!!
        assertNull(metadata.contextLength)
        assertEquals(false, metadata.supportsImages)
    }

    @Test fun unloadedVariantsMustAgreeBeforeVisionIsConfirmed() {
        val allVision = json("""{"models":[
            {"key":"model@q3","capabilities":{"vision":true}},
            {"key":"model@q4","capabilities":{"vision":true}}
        ]}""")
        assertEquals(true, MetadataParser.lmStudio(allVision, "model")!!.supportsImages)
        assertNull(MetadataParser.lmStudio(allVision, "model")!!.contextLength)
        val mixed = json("""{"models":[
            {"key":"model@q3","capabilities":{"vision":true}},
            {"key":"model@q4","capabilities":{"vision":false}}
        ]}""")
        assertNull(MetadataParser.lmStudio(mixed, "model")!!.supportsImages)
    }

    @Test fun ollamaUsesRunningContextAndExplicitCapabilities() {
        val show = json("""{"capabilities":["completion","vision"],"model_info":{"llama.context_length":131072}}""")
        val running = json("""{"models":[{"name":"model:latest","context_length":8192}]}""")
        assertEquals(8192, MetadataParser.ollama(show, running, "model")!!.contextLength)
        assertEquals(true, MetadataParser.ollama(show, running, "model")!!.supportsImages)
        assertNull(MetadataParser.ollama(show, null, "model")!!.contextLength)
        assertEquals(false, MetadataParser.ollama(json("""{"capabilities":["completion"]}"""), null, "model")!!.supportsImages)
    }

    @Test fun llamaCppUsesSlotContextWithoutDividingBySlotCount() {
        val metadata = MetadataParser.llamaCpp(json("""{
            "default_generation_settings":{"n_ctx":16384},"total_slots":4,"modalities":{"vision":true}
        }"""))!!
        assertEquals(16384, metadata.contextLength)
        assertEquals(true, metadata.supportsImages)
    }

    @Test fun genericMetadataDoesNotGuessVisionFromModelName() {
        val root = json("""{"data":[
            {"id":"vision-sounding-name","max_context_length":131072},
            {"id":"actual-vision","architecture":{"input_modalities":["text","image"]},"max_model_len":4096},
            {"id":"text","input_modalities":["text"]}
        ]}""")
        assertNull(MetadataParser.generic(root, "vision-sounding-name")!!.supportsImages)
        assertNull(MetadataParser.generic(root, "vision-sounding-name")!!.contextLength)
        assertEquals(true, MetadataParser.generic(root, "actual-vision")!!.supportsImages)
        assertEquals(4096, MetadataParser.generic(root, "actual-vision")!!.contextLength)
        assertEquals(false, MetadataParser.generic(root, "text")!!.supportsImages)
        assertNull(MetadataParser.generic(root, "missing"))
    }

    @Test fun compactTokenFormattingUsesWholeKAndM() {
        assertEquals("500", formatTokens(500))
        assertEquals("1k", formatTokens(1_000))
        assertEquals("15k", formatTokens(15_000))
        assertEquals("262k", formatTokens(262_144))
        assertEquals("1M", formatTokens(1_000_000))
        assertEquals("1.5M", formatTokens(1_500_000))
    }

    @Test fun durationFormattingIsHumanReadable() {
        assertEquals("2h 10m", formatDurationShort(7_800))
        assertEquals("1d 1h", formatDurationShort(90_000))
        assertEquals("45s", formatDurationShort(45))
    }

    @Test fun httpErrorMessageUsesProviderMessageAndRetryAfter() {
        assertEquals(
            "5-hour usage limit reached. (HTTP 429) Try again in 2h.",
            LmStudioClient.httpErrorMessage(
                429,
                """{"type":"error","error":{"type":"GoUsageLimitError","message":"5-hour usage limit reached."}}""",
                7_200,
            ),
        )
        assertEquals("HTTP 503", LmStudioClient.httpErrorMessage(503, "<html>Bad gateway</html>", null))
    }

    @Test fun openCodeGoUsageFetchesMetersWithBearerKey() = runBlocking {
        MockWebServer().use { mock ->
            mock.enqueue(MockResponse().setBody(
                """{"usage":{
                    "rolling":{"status":"rate-limited","percent":100,"resetsAt":"2026-12-25T22:00:00Z"},
                    "weekly":{"status":"ok","percent":42.5,"resetsAt":"2026-12-28T00:00:00Z"},
                    "monthly":{"status":"ok","percent":30}
                }}""",
            ))
            mock.enqueue(MockResponse().setResponseCode(401).setBody("{}"))
            mock.start()
            val client = LmStudioClient(LmStudioClient.buildClient())
            val server = ServerInfo("", 0, "oc_sk_test", ServerType.OPENCODE_GO)
            val usage = client.goUsage(server, mock.url("/usage").toString())!!
            assertEquals("Bearer oc_sk_test", mock.takeRequest().getHeader("Authorization"))
            assertTrue(usage.rolling!!.rateLimited)
            assertEquals(100.0, usage.rolling!!.percent!!, 0.01)
            assertEquals(42.5, usage.weekly!!.percent!!, 0.01)
            assertFalse(usage.monthly!!.rateLimited)
            assertNull(client.goUsage(server, mock.url("/usage").toString()))
        }
    }

    @Test fun openCodeTypesUseTheirFixedAddress() {
        assertEquals("https://opencode.ai/inference/go/openai",
            ServerInfo("192.168.1.20", 1234, type = ServerType.OPENCODE_GO).baseUrl)
        assertEquals("https://opencode.ai/inference/openai",
            ServerInfo("", 0, type = ServerType.OPENCODE_ZEN).baseUrl)
        assertEquals("https://opencode.ai/inference/openai",
            ServerType.OPENCODE_ZEN.hostAfterSwitchFrom(ServerType.OPENCODE_GO, "https://opencode.ai/inference/go/openai"))
        assertEquals("", ServerType.LM_STUDIO.hostAfterSwitchFrom(ServerType.OPENCODE_GO, "https://opencode.ai/inference/go/openai"))
        assertEquals("10.0.0.2", ServerType.OLLAMA.hostAfterSwitchFrom(ServerType.LM_STUDIO, "10.0.0.2"))
    }

    @Test fun openCodeMetadataUsesServedLimitAndMimeModalities() {
        val root = json("""{"data":[
            {"id":"vision","type":"chat","modalities":{"input":["text","image/jpeg","image/png"],"output":["text"]},
             "limit":{"context":1000000,"output":384000}},
            {"id":"text","type":"chat","modalities":{"input":["text","video/mp4"]},"limit":{"context":200000}}
        ]}""")
        assertEquals(true, MetadataParser.openCode(root, "vision")!!.supportsImages)
        assertEquals(1000000, MetadataParser.openCode(root, "vision")!!.contextLength)
        assertEquals(false, MetadataParser.openCode(root, "text")!!.supportsImages)
        assertEquals(200000, MetadataParser.openCode(root, "text")!!.contextLength)
        // The generic parser does not read OpenCode-only fields.
        assertNull(MetadataParser.generic(root, "vision")!!.contextLength)
    }

    @Test fun openCodeListsOnlyChatModelsItCanServe() {
        val models = JSON.decodeFromString(ModelList.serializer(), """{"data":[
            {"id":"kimi","type":"chat","api":{"chat-completions":{}}},
            {"id":"claude","type":"chat","api":{"messages":{}}},
            {"id":"embed","type":"embedding","api":{"embeddings":{}}},
            {"id":"router","type":"decision"},
            {"id":"plain"},
            {"id":"odd","type":{"kind":"llm"},"api":"v1"}
        ]}""").data
        // Go and Zen translate all chat models across APIs; only embeddings,
        // decision, image, audio, etc. must stay hidden.
        assertEquals(listOf("kimi", "claude"), models.chatModelsFor(ServerType.OPENCODE_GO).map { it.id })
        assertEquals(listOf("kimi", "claude"), models.chatModelsFor(ServerType.OPENCODE_ZEN).map { it.id })
        assertEquals(6, models.chatModelsFor(ServerType.OPENAI_COMPATIBLE).size)
    }

    @Test fun requestsIdentifyTheApp() = runBlocking {
        MockWebServer().use { mock ->
            mock.enqueue(MockResponse().setBody("""{"data":[]}"""))
            mock.start()
            LmStudioClient(LmStudioClient.buildClient()).probe(ServerInfo(mock.hostName, mock.port))
            assertEquals(LmStudioClient.USER_AGENT, mock.takeRequest().getHeader("User-Agent"))
        }
    }

    @Test fun ollamaMetadataRequestsIncludeAuthenticationAndModel() = runBlocking {
        MockWebServer().use { mock ->
            mock.enqueue(MockResponse().setBody("""{"capabilities":["completion","vision"]}"""))
            mock.enqueue(MockResponse().setBody("""{"models":[{"name":"vision:latest","context_length":4096}]}"""))
            mock.start()
            val info = ServerInfo(mock.hostName, mock.port, "test-key", ServerType.OLLAMA)
            val result = ModelMetadataReader(LmStudioClient.buildClient()).read(info, "vision")
            assertEquals(true, result.supportsImages)
            assertEquals(4096, result.contextLength)
            val show = mock.takeRequest()
            assertEquals("/api/show", show.path)
            assertEquals("POST", show.method)
            assertEquals("Bearer test-key", show.getHeader("Authorization"))
            assertEquals("\"vision\"", json(show.body.readUtf8())["model"].toString())
            assertEquals("/api/ps", mock.takeRequest().path)
        }
    }

    @Test fun autodetectFallsThroughToLlamaCppAndEncodesModelQuery() = runBlocking {
        MockWebServer().use { mock ->
            mock.enqueue(MockResponse().setResponseCode(404))
            mock.enqueue(MockResponse().setResponseCode(404))
            mock.enqueue(MockResponse().setBody("""{"modalities":{"vision":false},"default_generation_settings":{"n_ctx":8192}}"""))
            mock.start()
            val result = ModelMetadataReader(LmStudioClient.buildClient())
                .read(ServerInfo(mock.hostName, mock.port), "vendor/model:Q4")
            assertEquals(false, result.supportsImages)
            assertEquals(8192, result.contextLength)
            mock.takeRequest()
            mock.takeRequest()
            assertEquals("vendor/model:Q4", mock.takeRequest().requestUrl!!.queryParameter("model"))
        }
    }

    @Test fun missingMetadataPreservesUnknownVisionAndAllowsManualContextLimit() = runBlocking {
        MockWebServer().use { mock ->
            mock.enqueue(MockResponse().setResponseCode(404))
            mock.enqueue(MockResponse().setResponseCode(404))
            mock.start()
            val result = ModelMetadataReader(LmStudioClient.buildClient()).read(
                ServerInfo(mock.hostName, mock.port, type = ServerType.OPENAI_COMPATIBLE, contextLimitOverride = 32768), "model")
            assertNull(result.supportsImages)
            assertEquals(32768, result.contextLength)
        }
    }

    @Test fun olderStrataHealthConfirmsImagesOnlyForItsOwnModel() = runBlocking {
        for (images in listOf(true, false)) {
            MockWebServer().use { mock ->
                mock.enqueue(MockResponse().setBody("""{"data":[{"id":"model"}]}"""))
                mock.enqueue(MockResponse().setBody("""{"service":"strata","model":"model","images":$images}"""))
                mock.start()
                val result = ModelMetadataReader(LmStudioClient.buildClient()).read(
                    ServerInfo(mock.hostName, mock.port, "test-key", ServerType.OPENAI_COMPATIBLE), "model")
                assertEquals(images, result.supportsImages)
                assertEquals("/v1/models", mock.takeRequest().path)
                val health = mock.takeRequest()
                assertEquals("/health", health.path)
                assertEquals("Bearer test-key", health.getHeader("Authorization"))
            }
        }
        assertNull(MetadataParser.strataHealth(json("""{"service":"strata","model":"other","images":true}"""), "model"))
        assertNull(MetadataParser.strataHealth(json("""{"model":"model","images":true}"""), "model"))
        assertNull(MetadataParser.strataHealth(json("""{"service":"strata","model":"model"}"""), "model")!!.supportsImages)
    }

    @Test fun probeRejectsSuccessfulHtmlButAcceptsEmptyCompatibleModelList() = runBlocking {
        MockWebServer().use { mock ->
            mock.enqueue(MockResponse().setBody("<html>LM Studio data</html>"))
            mock.enqueue(MockResponse().setBody("""{"data":[]}"""))
            mock.start()
            val client = LmStudioClient(LmStudioClient.buildClient())
            val info = ServerInfo(mock.hostName, mock.port)
            assertFalse(client.probe(info).isCompatible)
            assertTrue(client.probe(info).isCompatible)
        }
    }

    @Test fun openCodeChatSendsTheConversationSession() {
        val request = LmStudioClient.chatHttpRequest(
            ServerInfo("", 0, "oc_sk_test", ServerType.OPENCODE_GO), ChatRequest("kimi-k3", emptyList()), "conversation-1")
        assertEquals("https://opencode.ai/inference/go/openai/v1/chat/completions", request.url.toString())
        assertEquals("conversation-1", request.header(LmStudioClient.SESSION_HEADER))
        assertEquals("Bearer oc_sk_test", request.header("Authorization"))
    }

    @Test fun allProvidersShareStreamingChatWithImagePartsAndUsage() {
        // Hosted types have a fixed address; their request shape is covered separately.
        ServerType.entries.filter { it.fixedUrl == null }.forEach { type ->
            MockWebServer().use { mock ->
                mock.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                    "data: {\"choices\":[{\"delta\":{\"content\":\"Hello\"}}]}\n\n" +
                    "data: {\"choices\":[],\"usage\":{\"prompt_tokens\":8,\"total_tokens\":10}}\n\n" +
                    "data: [DONE]\n\n"))
                mock.start()
                val client = LmStudioClient(LmStudioClient.buildClient())
                val completion = CountDownLatch(1)
                var response = ""
                var error: Throwable? = null
                var usage: Int? = null
                client.streamChat(
                    ServerInfo(mock.hostName, mock.port, "test-key", type),
                    ChatRequest("vision", listOf(ChatBodyBuilder.userMessage("Describe", listOf(
                        Attachment(AttachmentKind.IMAGE, "photo.jpg", "image/jpeg", "aW1hZ2U=")
                    ))), stream_options = StreamOptions()),
                    onToken = {}, onComplete = { response = it; completion.countDown() },
                    onError = { error = it; completion.countDown() }, onContextTokens = { usage = it },
                    sessionId = "conversation-1",
                )
                assertTrue(completion.await(5, TimeUnit.SECONDS))
                assertNull(error)
                assertEquals("Hello", response)
                assertEquals(10, usage)
                val request = mock.takeRequest()
                assertEquals("/v1/chat/completions", request.path)
                assertEquals("Bearer test-key", request.getHeader("Authorization"))
                // Only OpenCode receives its session header.
                assertNull(request.getHeader(LmStudioClient.SESSION_HEADER))
                assertTrue(request.getHeader("User-Agent")!!.startsWith("LMChat/"))
                val body = request.body.readUtf8()
                assertTrue(body.contains("\"stream\":true"))
                assertTrue(body.contains("data:image/jpeg;base64,aW1hZ2U="))
                assertTrue(body.contains("Describe"))
            }
        }
    }
}
