package dev.lmchat.data.remote

import dev.lmchat.BuildConfig
import dev.lmchat.domain.ServerInfo
import dev.lmchat.domain.ServerProbeResult
import dev.lmchat.domain.formatDurationShort
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSources
import okio.Timeout
import java.util.concurrent.TimeUnit
import java.io.IOException

/**
 * Shared OpenAI-compatible chat client for local inference servers.
 *
 * Supported servers expose:
 *   GET  /v1/models
 *   POST /v1/chat/completions  (supports `stream: true` as SSE `data:` lines)
 */
class LmStudioClient(private val client: OkHttpClient) {

    private val metadataReader = ModelMetadataReader(client)

    suspend fun modelMetadata(server: ServerInfo, modelId: String) = metadataReader.read(server, modelId)

    /**
     * Fetch only a chat model list with short timeouts, for the server form's
     * preferred-model picker.
     */
    suspend fun probeModels(server: ServerInfo): List<String> {
        val quick = client.newBuilder()
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
        return LmStudioClient(quick).probe(server).models
    }

    /** OpenCode Go 5-hour / weekly / monthly usage meters; null on error or no key. */
    suspend fun goUsage(server: ServerInfo, url: String = GO_USAGE_URL): GoUsage? = withContext(Dispatchers.IO) {
        val key = server.apiKey?.takeIf { it.isNotBlank() } ?: return@withContext null
        val quick = client.newBuilder()
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $key")
            .get()
            .build()
        try {
            quick.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val root = JSON.parseToJsonElement(resp.body?.string().orEmpty()) as? JsonObject
                    ?: return@withContext null
                val usage = root["usage"] ?: return@withContext null
                JSON.decodeFromJsonElement(GoUsage.serializer(), usage)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Probe a server for a valid OpenAI-compatible model list.
     */
    suspend fun probe(server: ServerInfo): ServerProbeResult = withContext(Dispatchers.IO) {
        try {
            val listRequest = Request.Builder()
                .url(server.modelsUrl())
                .get()
                .apply { server.apiKey?.takeIf { it.isNotBlank() }?.let { header("Authorization", "Bearer $it") } }
                .build()
            client.newCall(listRequest).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext ServerProbeResult(
                        reachable = true,
                        isCompatible = false,
                        error = "HTTP ${resp.code}",
                    )
                }
                try {
                    val root = JSON.parseToJsonElement(body).jsonObject
                    require(root["data"] is kotlinx.serialization.json.JsonArray) { "Missing model list" }
                    val models = JSON.decodeFromString(ModelList.serializer(), body).data
                    return@withContext ServerProbeResult(
                        reachable = true,
                        isCompatible = true,
                        models = models.chatModelsFor(server.type).map { it.id },
                    )
                } catch (e: Exception) {
                    // Port is open and returned 200, but not an OpenAI-compatible model list.
                    return@withContext ServerProbeResult(
                        reachable = true,
                        isCompatible = false,
                        error = "This endpoint did not return an OpenAI-compatible model list.",
                    )
                }
            }
        } catch (e: Exception) {
            ServerProbeResult(reachable = false, error = e.message ?: "Connection failed")
        }
    }

    /**
     * Stream a chat completion.
     *
     * @return an [EventSource] the caller must [EventSource.cancel] to stop early.
     * [onComplete] receives the full assembled text; it is also delivered via [onToken] deltas.
     */
    fun streamChat(
        server: ServerInfo,
        request: ChatRequest,
        onToken: (String) -> Unit,
        onComplete: (String) -> Unit,
        onError: (Throwable) -> Unit,
        onContextTokens: (Int) -> Unit = {},
        sessionId: String? = null,
        onToolCalls: (List<ToolCall>) -> Unit = {},
        onReasoning: (String) -> Unit = {},
    ): EventSource {
        val okRequest = chatHttpRequest(server, request, sessionId)

        val listener = object : okhttp3.sse.EventSourceListener() {
            private val buffer = StringBuilder()
            private var receivedEnd = false
            private var openedStream = false
            private val toolCalls = sortedMapOf<Int, ToolCallBuilder>()

            private fun recordToolCalls(deltas: List<ToolCallDelta>?) {
                if (deltas.isNullOrEmpty()) return
                for (delta in deltas) {
                    val builder = toolCalls.getOrPut(delta.index) { ToolCallBuilder() }
                    if (!delta.id.isNullOrBlank()) builder.id = delta.id
                    delta.function?.name?.takeIf { it.isNotBlank() }?.let { builder.name.append(it) }
                    delta.function?.arguments?.let { builder.arguments.append(it) }
                }
            }

            private fun finishComplete() {
                val calls = toolCalls.entries.map { (index, builder) ->
                    ToolCall(
                        id = builder.id.ifBlank { "call_$index" },
                        name = builder.name.toString(),
                        arguments = builder.arguments.toString(),
                    )
                }.filter { it.name.isNotBlank() }
                if (calls.isNotEmpty()) onToolCalls(calls)
                onComplete(buffer.toString())
            }

            override fun onOpen(eventSource: EventSource, response: Response) {
                openedStream = true
            }

            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                if (data == "[DONE]") {
                    receivedEnd = true
                    return
                }
                try {
                    val chunk = JSON.decodeFromString(ChatCompletionChunk.serializer(), data)
                    val choice = chunk.choices.firstOrNull()
                    if (choice?.finishReason != null) receivedEnd = true
                    val token = choice?.delta?.content
                    if (!token.isNullOrEmpty()) {
                        buffer.append(token)
                        onToken(token)
                    }
                    val delta = choice?.delta
                    val reasoning = delta?.reasoning_content?.takeIf { it.isNotEmpty() }
                        ?: delta?.reasoning?.takeIf { it.isNotEmpty() }
                    if (reasoning != null) onReasoning(reasoning)
                    recordToolCalls(delta?.tool_calls)
                    // Process text first: usage on the same frame includes it.
                    chunk.usage?.contextTokens?.takeIf { it >= 0 }?.let(onContextTokens)
                } catch (_: Exception) {
                    // Ignore non-JSON keep-alive lines.
                }
            }

            override fun onClosed(eventSource: EventSource) {
                if (receivedEnd) finishComplete()
                else onError(IOException("Connection closed before the response finished. Please retry."))
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                val full = buffer.toString()
                if (receivedEnd) {
                    finishComplete()
                    response?.close()
                    return
                }
                if (full.isNotEmpty()) {
                    // The repository already has these tokens; retain them as an error,
                    // rather than silently treating a broken stream as a complete reply.
                    onError(IOException("Connection lost before the response finished. Please retry.", t))
                    response?.close()
                    return
                }
                if (openedStream) {
                    // SSE has already consumed the body, even if only a role or
                    // keep-alive frame arrived. It cannot be read again as JSON.
                    onError(IOException("Server closed the response before sending any text. Check the server logs and selected model, then retry.", t))
                    response?.close()
                    return
                }
                val resp = response
                if (resp != null) {
                    if (resp.isSuccessful) {
                        // The server answered a single non-streamed JSON body instead of SSE
                        // (OpenAI-compatible servers do this when `stream` is absent or
                        // ignored). Recover the full completion from the body.
                        try {
                            val body = resp.body?.string().orEmpty()
                            val root = JSON.parseToJsonElement(body)
                            root.jsonObject["usage"]?.jsonObject?.let { usage ->
                                JSON.decodeFromJsonElement(Usage.serializer(), usage).contextTokens
                            }
                                ?.takeIf { it >= 0 }?.let(onContextTokens)
                            val message = root.jsonObject["choices"]?.jsonArray
                                ?.firstOrNull()?.jsonObject
                                ?.get("message")?.jsonObject
                            val reasoning = (message?.get("reasoning_content") as? JsonPrimitive)
                                ?.takeUnless { it is JsonNull }
                                ?.contentOrNull
                                ?.takeIf { it.isNotEmpty() }
                                ?: (message?.get("reasoning") as? JsonPrimitive)
                                    ?.takeUnless { it is JsonNull }
                                    ?.contentOrNull
                                    ?.takeIf { it.isNotEmpty() }
                            if (reasoning != null) onReasoning(reasoning)
                            val calls = (message?.get("tool_calls") as? JsonArray)
                                ?.mapNotNull { element ->
                                    runCatching {
                                        JSON.decodeFromJsonElement(ToolCallDto.serializer(), element)
                                    }.getOrNull()
                                }
                                ?.map { ToolCall(it.id, it.function.name, it.function.arguments) }
                                .orEmpty()
                            if (calls.isNotEmpty()) onToolCalls(calls)
                            val content = (message?.get("content") as? JsonPrimitive)
                                ?.takeUnless { it is JsonNull }
                                ?.contentOrNull
                            val text = content ?: ""
                            // Feed the repository's buffer/UI just like a streamed token.
                            if (text.isNotEmpty()) onToken(text)
                            onComplete(text)
                        } catch (_: Exception) {
                            onError(RuntimeException(t?.message ?: "Unexpected server response"))
                        }
                        resp.close()
                        return
                    }
                    val body = try { resp.body?.string().orEmpty() } catch (_: Exception) { "" }
                    onError(RuntimeException(httpErrorMessage(resp.code, body, resp.header("Retry-After")?.toLongOrNull())))
                    resp.close()
                    return
                }
                onError(RuntimeException(t?.message ?: "Connection failed"))
            }
        }

        return EventSources.createFactory(client).newEventSource(okRequest, listener)
    }

    companion object {
        internal fun chatHttpRequest(server: ServerInfo, request: ChatRequest, sessionId: String?): Request =
            Request.Builder()
                .url(server.chatCompletionsUrl())
                .post(request.toJsonString().toRequestBody("application/json".toMediaType()))
                .apply {
                    server.apiKey?.takeIf { it.isNotBlank() }?.let { header("Authorization", "Bearer $it") }
                    header("Accept", "text/event-stream")
                    // OpenCode Go requires a stable per-conversation ID for routing and caching.
                    if (server.type.isOpenCode) sessionId?.takeIf { it.isNotBlank() }?.let { header(SESSION_HEADER, it) }
                }
                .build()

        const val SESSION_HEADER = "x-opencode-session"
        const val GO_USAGE_URL = "https://opencode.ai/inference/go/v1/usage"
        val USER_AGENT = "LMChat/${BuildConfig.VERSION_NAME}"

        /** Readable provider error message plus the server's Retry-After hint, if any. */
        internal fun httpErrorMessage(code: Int, body: String, retryAfterSeconds: Long?): String {
            val parsed = runCatching { JSON.parseToJsonElement(body.take(4_000)).jsonObject["error"] }.getOrNull()
            val serverMessage = (parsed as? JsonObject)?.get("message")?.let { (it as? JsonPrimitive)?.contentOrNull }
                ?: (parsed as? JsonPrimitive)?.contentOrNull
            val base = serverMessage?.takeIf { it.isNotBlank() }?.let { "$it (HTTP $code)" } ?: "HTTP $code"
            val retry = retryAfterSeconds?.takeIf { it > 0 }
                ?.let { " Try again in ${formatDurationShort(it)}." }.orEmpty()
            return base + retry
        }

        /** Identify the app rather than the HTTP library; OpenCode Go requires it. */
        private val userAgent = Interceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build())
        }

        fun buildClient(timeoutSeconds: Long = 30L): OkHttpClient =
            OkHttpClient.Builder()
                .addInterceptor(userAgent)
                .connectTimeout(timeoutSeconds, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.SECONDS) // SSE streams stay open
                .writeTimeout(60, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()

        /** Short-timeout client for web search/fetch; redirects are followed manually. */
        fun buildSearchClient(): OkHttpClient =
            OkHttpClient.Builder()
                .addInterceptor(userAgent)
                .followRedirects(false)
                .followSslRedirects(false)
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .callTimeout(25, TimeUnit.SECONDS)
                // Re-check at connect time so DNS rebinding cannot reach a private address.
                .dns(object : Dns {
                    override fun lookup(hostname: String): List<java.net.InetAddress> {
                        val addresses = Dns.SYSTEM.lookup(hostname)
                        if (addresses.isEmpty() || addresses.any { !isPublicAddress(it) }) {
                            throw java.net.UnknownHostException("Blocked private or local address for $hostname")
                        }
                        return addresses
                    }
                })
                .build()

        /** Separate client with a short timeout used by the network scanner. */
        fun buildScannerClient(): OkHttpClient =
            OkHttpClient.Builder()
                .addInterceptor(userAgent)
                .connectTimeout(1, TimeUnit.SECONDS)
                .readTimeout(3, TimeUnit.SECONDS)
                .writeTimeout(3, TimeUnit.SECONDS)
                .build()
    }
}

private class ToolCallBuilder {
    var id: String = ""
    val name = StringBuilder()
    val arguments = StringBuilder()
}
