package dev.lmchat.data.repository

import androidx.room.withTransaction
import dev.lmchat.data.local.AppDatabase
import dev.lmchat.data.local.AttachmentEntity
import dev.lmchat.data.local.ConversationEntity
import dev.lmchat.data.local.ConversationSearchMatch
import dev.lmchat.data.local.ConversationWithPreview
import dev.lmchat.data.local.MessageEntity
import dev.lmchat.data.local.MessageWithAttachments
import dev.lmchat.data.remote.ChatBodyBuilder
import dev.lmchat.data.remote.ChatMessageDto
import dev.lmchat.data.remote.ChatRequest
import dev.lmchat.data.remote.FunctionCallDto
import dev.lmchat.data.remote.LmStudioClient
import dev.lmchat.data.remote.REQUEST_JSON
import dev.lmchat.data.remote.SearchClient
import dev.lmchat.data.remote.StreamOptions
import dev.lmchat.data.remote.ToolCall
import dev.lmchat.data.remote.ToolCallDto
import dev.lmchat.data.remote.WebTools
import dev.lmchat.data.remote.parseDsmlToolCalls
import dev.lmchat.data.remote.visibleContentWithoutDsml
import dev.lmchat.domain.Attachment
import dev.lmchat.domain.AttachmentKind
import dev.lmchat.domain.ServerInfo
import dev.lmchat.domain.ServerProbeResult
import dev.lmchat.domain.TraceEntry
import dev.lmchat.domain.TraceKind
import dev.lmchat.domain.UiMessage
import dev.lmchat.domain.chatSearchHitSnippet
import dev.lmchat.domain.matchesChatSearch
import dev.lmchat.domain.searchChatHits
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.sse.EventSource
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

private fun List<TraceEntry>.toTraceJson(): String? =
    takeIf { it.isNotEmpty() }?.let { REQUEST_JSON.encodeToString(it) }

/** Some reasoning models reject any temperature except 1.0 with an upstream HTTP 400. */
internal fun requiresTemperatureOne(error: Throwable): Boolean {
    val message = error.message?.lowercase().orEmpty()
    if (!message.contains("temperature")) return false
    return message.contains("only 1") ||
        message.contains("must be 1") ||
        message.contains("must equal 1") ||
        message.contains("only supports 1") ||
        message.contains("temperature=1") ||
        message.contains("temperature 1") ||
        (message.contains("default") && message.contains("(1)"))
}

internal fun conversationSearchMatches(
    conversations: List<ConversationWithPreview>,
    messagesByConversation: Map<String, List<UiMessage>>,
    query: String,
): List<ConversationSearchMatch> {
    val needle = query.trim()
    if (needle.isEmpty()) return emptyList()
    return conversations.mapNotNull { item ->
        val conversation = item.conversation
        val messages = messagesByConversation[conversation.id].orEmpty()
        val hits = searchChatHits(messages, needle)
        val latestHit = hits.lastOrNull()
        val titleMatches = conversation.title.contains(needle, ignoreCase = true)
        if (!titleMatches && latestHit == null) return@mapNotNull null
        val snippet = latestHit?.let { chatSearchHitSnippet(it, needle) }
        ConversationSearchMatch(
            conversationId = conversation.id,
            title = conversation.title,
            model = conversation.model,
            updatedAt = conversation.updatedAt,
            snippet = snippet,
            matchCount = hits.size + if (titleMatches) 1 else 0,
            messageId = latestHit?.message?.id,
        )
    }
}

/**
 * Owns all conversation/message persistence and the chat streaming lifecycle.
 *
 * Streaming model:
 *  - the user message and an empty "streaming" assistant placeholder are
 *    persisted immediately,
 *  - tokens are accumulated and flushed to Room every [FLUSH_MS] (and on
 *    completion) so the UI can observe progress via [observeMessages],
 *  - [onProgress] additionally reports every token for buttery-smooth UI.
 */
class ChatRepository(
    private val db: AppDatabase,
    private val client: LmStudioClient,
    private val scope: CoroutineScope,
    private val onStreamStart: suspend (String) -> Unit = {},
    private val onStreamEnd: suspend (String) -> Unit = {},
    private val searchClient: SearchClient = SearchClient(LmStudioClient.buildSearchClient()),
) {

    private val conversations get() = db.conversationDao()
    private val messages get() = db.messageDao()
    private val attachments get() = db.attachmentDao()

    /** Flush interval for in-flight assistant text (ms). */
    private val FLUSH_MS = 200L

    private class ActiveStream {
        val stopRequested = AtomicBoolean(false)
        @Volatile var source: EventSource? = null
        @Volatile var toolJob: Job? = null
    }

    private val activeStreams = mutableMapOf<String, ActiveStream>()

    private suspend fun releaseStream(conversationId: String, stream: ActiveStream) {
        try {
            onStreamEnd(conversationId)
        } finally {
            synchronized(activeStreams) {
                if (activeStreams[conversationId] === stream) activeStreams.remove(conversationId)
            }
        }
    }

    /* ---------------- Conversations ---------------- */

    fun observeConversations(): Flow<List<ConversationEntity>> = conversations.observeAll()

    fun observeConversationsWithPreview(): Flow<List<dev.lmchat.data.local.ConversationWithPreview>> =
        conversations.observeAllWithPreview()

    fun observeConversationSearch(query: String): Flow<List<ConversationSearchMatch>> {
        val needle = query.trim()
        if (needle.isEmpty()) return kotlinx.coroutines.flow.flowOf(emptyList())
        return combine(observeConversationsWithPreview(), messages.observeAllWithAttachments()) { list, rows ->
            val byConversation = rows.groupBy({ it.message.conversationId }) { it.toUi() }
                .mapValues { (_, messages) -> messages.sortedBy { it.createdAt } }
            conversationSearchMatches(list, byConversation, needle)
        }
    }

    fun observeConversation(id: String): Flow<ConversationEntity?> = conversations.observe(id)

    suspend fun createConversation(
        server: ServerInfo?,
        model: String?,
        systemPrompt: String?,
    ): ConversationEntity {
        val now = System.currentTimeMillis()
        val conv = ConversationEntity(
            id = UUID.randomUUID().toString(),
            title = "New chat",
            createdAt = now,
            updatedAt = now,
            model = model?.takeIf { it.isNotBlank() },
            host = server?.host,
            serverType = server?.type?.name ?: "AUTO",
            contextLimitOverride = server?.contextLimitOverride,
            port = server?.port,
            systemPrompt = systemPrompt?.trim()?.takeIf { it.isNotBlank() },
        )
        conversations.insert(conv)
        return conv
    }

    suspend fun updateConversation(conv: ConversationEntity) = conversations.update(conv)

    suspend fun updateModel(id: String, model: String?) = conversations.updateModel(id, model)

    suspend fun renameConversation(id: String, title: String) {
        conversations.updateTitle(id, title.trim().ifBlank { "Untitled" }, System.currentTimeMillis())
    }

    suspend fun deleteConversation(id: String) = db.withTransaction {
        messages.deleteByConversation(id)
        conversations.delete(id)
    }

    suspend fun deleteConversationIfEmpty(id: String): Boolean = db.withTransaction {
        // A registered send may not have inserted its first rows yet.
        if (synchronized(activeStreams) { activeStreams.containsKey(id) }) return@withTransaction false
        if (messages.countByConversation(id) != 0) return@withTransaction false
        if (conversations.getById(id) == null) return@withTransaction false
        conversations.delete(id)
        true
    }

    /* ---------------- Messages ---------------- */

    fun observeMessages(conversationId: String): Flow<List<UiMessage>> =
        messages.observeByConversation(conversationId).map { list -> list.map { it.toUi() } }

    suspend fun deleteMessage(id: String) = db.withTransaction {
        val conversationId = messages.conversationIdForMessage(id) ?: return@withTransaction
        messages.delete(id) // Foreign-key cascade also removes attachments.
        conversations.invalidateContextTokens(conversationId)
    }

    /**
     * Remove every message (and its attachments) after the given one, keeping the
     * given message and everything before it. Powers edit-&-resend and resend.
     */
    suspend fun deleteMessagesAfter(conversationId: String, afterId: String) = db.withTransaction {
        messages.deleteAfter(afterId, conversationId)
        conversations.invalidateContextTokens(conversationId)
    }

    /** Overwrite a stored message's text in place (edit-&-resend). */
    suspend fun updateMessageContent(id: String, content: String) = db.withTransaction {
        val conversationId = messages.conversationIdForMessage(id) ?: return@withTransaction
        messages.updateContent(id, content, "done", null)
        conversations.invalidateContextTokens(conversationId)
    }

    /** Mark any "streaming" rows (left over from a crash/process death) as interrupted. */
    suspend fun cleanupStaleStreaming() {
        withContext(Dispatchers.IO) {
            messages.findActiveAll().forEach { msg ->
                // Startup cleanup can race a newly opened chat; leave live streams alone.
                if (synchronized(activeStreams) { activeStreams.containsKey(msg.conversationId) }) return@forEach
                messages.interruptStreaming(
                    msg.id,
                    if (msg.content.isBlank()) "Interrupted" else "Interrupted mid-response",
                )
            }
        }
    }

    private fun MessageWithAttachments.toUi(): UiMessage =
        UiMessage(
            id = message.id,
            role = message.role,
            content = message.content,
            createdAt = message.createdAt,
            status = message.status,
            error = message.error,
            attachments = attachments.map { it.toDomain() },
            reasoning = message.reasoning,
            trace = message.trace?.let { raw ->
                runCatching { REQUEST_JSON.decodeFromString<List<TraceEntry>>(raw) }.getOrDefault(emptyList())
            }.orEmpty(),
        )

    private fun AttachmentEntity.toDomain(): Attachment =
        Attachment(
            kind = if (kind == "image") AttachmentKind.IMAGE else AttachmentKind.DOCUMENT,
            name = name,
            mimeType = mimeType,
            base64 = if (kind == "image") data.ifBlank { null } else null,
            text = if (kind == "document") data.ifBlank { null } else null,
        )

    /* ---------------- Chat streaming ---------------- */

    /**
     * Persist the user message (with attachments), insert an assistant placeholder
     * and start streaming the completion.
     *
     * @return the id of the assistant message being streamed.
     */
    suspend fun sendChat(
        conversation: ConversationEntity,
        server: ServerInfo,
        model: String,
        userText: String,
        userAttachments: List<Attachment>,
        persistUserMessage: Boolean = true,
        webTools: Boolean = false,
        onToolActivity: (String?) -> Unit = {},
        onTraceProgress: (assistantId: String, entries: List<TraceEntry>) -> Unit = { _, _ -> },
        onProgress: (assistantId: String, fullText: String) -> Unit,
    ): String {
    val ready = CompletableDeferred<String>()
    // Register synchronously before launching IO work so an immediate Back exit
    // cannot mistake a just-started chat for an unused empty one.
    val stream = ActiveStream()
    try {
        synchronized(activeStreams) {
            check(!activeStreams.containsKey(conversation.id)) { "A reply is already being generated for this chat." }
            activeStreams[conversation.id] = stream
        }
    } catch (error: Exception) {
        ready.completeExceptionally(error)
        return ready.await()
    }
    scope.launch(Dispatchers.IO) {
        val assistantId = UUID.randomUUID().toString()
        val trace = mutableListOf<TraceEntry>()
        var activeThoughtStartedAt = 0L
        var cachedTraceJson: String? = null
        fun currentTraceJson(): String? = cachedTraceJson ?: trace.toTraceJson()?.also { cachedTraceJson = it }
        fun closeThought(): Boolean {
            val last = trace.lastOrNull() ?: return false
            if (last.kind != TraceKind.THOUGHT || last.durationMs != null) return false
            trace[trace.lastIndex] = last.copy(
                durationMs = (System.currentTimeMillis() - activeThoughtStartedAt).coerceAtLeast(1L),
            )
            cachedTraceJson = null
            return true
        }
        try {
            onStreamStart(conversation.id)
            val now = System.currentTimeMillis()

            // 1. Persist the user message + attachments.
            if (persistUserMessage && (userText.isNotBlank() || userAttachments.isNotEmpty())) {
                val userMsgId = UUID.randomUUID().toString()
                messages.insert(
                    MessageEntity(
                        id = userMsgId,
                        conversationId = conversation.id,
                        role = "user",
                        content = userText,
                        createdAt = now,
                        status = "done",
                        model = model,
                    ),
                )
                if (userAttachments.isNotEmpty()) {
                    attachments.insertAll(
                        userAttachments.map { a ->
                            AttachmentEntity(
                                id = UUID.randomUUID().toString(),
                                messageId = userMsgId,
                                kind = if (a.kind == AttachmentKind.IMAGE) "image" else "document",
                                name = a.name,
                                mimeType = a.mimeType,
                                data = if (a.kind == AttachmentKind.IMAGE) a.base64.orEmpty() else a.text.orEmpty(),
                            )
                        },
                    )
                }
                // Auto-title the conversation from the first real user message.
                if (conversation.title.isBlank() || conversation.title == "New chat") {
                    val firstLine = userText.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
                    val title = if (firstLine.length > MAX_TITLE_CHARS) {
                        firstLine.take(MAX_TITLE_CHARS).trimEnd() + "…"
                    } else firstLine
                    if (title.isNotEmpty()) {
                        conversations.updateTitle(conversation.id, title, now)
                    }
                }
            }

            // 2. Assistant placeholder.
            messages.insert(
                MessageEntity(
                    id = assistantId,
                    conversationId = conversation.id,
                    role = "assistant",
                    content = "",
                    createdAt = now + 1,
                    status = "streaming",
                    model = model,
                ),
            )

            // 3. Rebuild the full history for the request.
            val history = messages.observeByConversation(conversation.id)
                .first()
                .filter { it.message.id != assistantId }

            val requestMessages: List<ChatMessageDto> = buildList {
                conversation.systemPrompt?.takeIf { it.isNotBlank() }?.let {
                    add(ChatBodyBuilder.textMessage("system", it))
                }
                for (mwa in history) {
                    if (mwa.message.content.isBlank() && mwa.attachments.isEmpty()) continue
                    when (mwa.message.role) {
                        "assistant" -> add(ChatBodyBuilder.textMessage("assistant", mwa.message.content))
                        else -> add(
                            ChatBodyBuilder.userMessage(
                                mwa.message.content,
                                mwa.attachments.map { it.toDomain() },
                            ),
                        )
                    }
                }
            }

            // 4. Stream, looping through tool calls when web tools are enabled.
            val buffer = StringBuilder()
            var lastFlushAt = 0L
            val finished = AtomicBoolean(false)
            val previous = conversations.getById(conversation.id)
            val initialPromptTokens = if (persistUserMessage && previous?.model == model && previous.contextTokens != null) {
                // The previous total already includes the whole preceding conversation.
                previous.contextTokens + estimateMessageTokens(ChatBodyBuilder.userMessage(userText, userAttachments))
            } else {
                requestMessages.sumOf(::estimateMessageTokens)
            }
            var tokenTracker = ContextTokenTracker(initialPromptTokens)
            suspend fun persistContextTokens() {
                val count = tokenTracker.snapshot()
                conversations.updateContextTokens(conversation.id, count.tokens, count.estimated)
            }
            persistContextTokens()
            val stopRequested = stream.stopRequested
            // Serializes the periodic flush writes and the final write so an
            // in-flight flush can never overwrite the completed text (IO pool is
            // multi-threaded and launch() does not preserve order).
            val writeMutex = Mutex()

            fun emitTrace() = onTraceProgress(assistantId, trace.toList())

            fun finalizeStreaming(status: String, error: String?) {
                if (!finished.compareAndSet(false, true)) return
                closeThought()
                val text = visibleContentWithoutDsml(buffer.toString())
                val traceJson = currentTraceJson()
                scope.launch {
                    writeMutex.lock()
                    try {
                        persistContextTokens()
                        // Never replace the pre-request snapshot: it contains stale
                        // token counts, titles, and possibly server settings.
                        conversations.updateAfterResponse(conversation.id, System.currentTimeMillis())
                        if (text.isBlank() && error == null) {
                            // Nothing came back and there is no error: drop the empty placeholder.
                            messages.delete(assistantId)
                        } else {
                            // Kept even when blank so an empty-but-errored reply still
                            // shows its red error line instead of vanishing.
                            messages.updateContentReasoningTrace(
                                assistantId, text, null, traceJson, status, error,
                            )
                        }
                    } catch (_: Exception) {
                        // Best-effort persistence; the stream has already ended.
                    } finally {
                        releaseStream(conversation.id, stream)
                        writeMutex.unlock()
                    }
                }
            }

            // Tool-call chatter lives only in this turn's request list.
            val roundMessages = mutableListOf<ChatMessageDto>()
            var toolRounds = 0
            val roundSeq = AtomicInteger(0)

            suspend fun persistStreamingSnapshot() {
                try {
                    writeMutex.withLock {
                        if (!finished.get()) {
                            db.withTransaction {
                                persistContextTokens()
                                messages.updateContentReasoningTrace(
                                    assistantId,
                                    visibleContentWithoutDsml(buffer.toString()),
                                    null,
                                    currentTraceJson(),
                                    "streaming",
                                    null,
                                )
                            }
                        }
                    }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Best-effort progress snapshot; the final write persists the completed reply.
                }
            }

            // Setup is visible before the first request: callers historically get the
            // placeholder id right away while streaming continues in the background.
            ready.complete(assistantId)
            try {
                // Omit sampling overrides so every server/model uses its own recommended defaults.
                var requestTemperature: Double? = null
                while (true) {
                    val useTools = webTools && toolRounds < MAX_TOOL_ROUNDS
                    val request = ChatRequest(
                        model = model,
                        messages = requestMessages + roundMessages,
                        stream = true,
                        stream_options = StreamOptions(include_usage = true),
                        temperature = requestTemperature,
                        top_p = null,
                        tools = if (useTools) WebTools.definitions() else null,
                        tool_choice = if (useTools) "auto" else null,
                    )
                    var retryWithTemperatureOne = false
                    val roundDone = CompletableDeferred<List<ToolCall>?>()
                    val roundToolCalls = AtomicReference<List<ToolCall>>(emptyList())
                    lastFlushAt = 0L

                    fun flushIfDue() {
                        val now = System.currentTimeMillis()
                        if (now - lastFlushAt < FLUSH_MS) return
                        lastFlushAt = now
                        val toWrite = visibleContentWithoutDsml(buffer.toString())
                        val toWriteTrace = currentTraceJson()
                        val seq = roundSeq.get()
                        scope.launch {
                            writeMutex.lock()
                            try {
                                if (!finished.get() && roundSeq.get() == seq) {
                                    db.withTransaction {
                                        persistContextTokens()
                                        messages.updateContentReasoningTrace(
                                            assistantId, toWrite, null, toWriteTrace, "streaming", null,
                                        )
                                    }
                                }
                            } catch (_: Exception) {
                                // Non-fatal: we flush again and finalize later.
                            } finally {
                                writeMutex.unlock()
                            }
                        }
                    }

                    stream.source = client.streamChat(
                        server = server,
                        request = request,
                        onToken = { token ->
                            if (finished.get()) return@streamChat
                            if (buffer.isEmpty() && closeThought()) emitTrace()
                            buffer.append(token)
                            val text = visibleContentWithoutDsml(buffer.toString())
                            tokenTracker.output(text)
                            onProgress(assistantId, text)
                            flushIfDue()
                        },
                        onReasoning = { delta ->
                            if (finished.get()) return@streamChat
                            val last = trace.lastOrNull()
                            if (last?.kind == TraceKind.THOUGHT) {
                                trace[trace.lastIndex] = last.copy(text = last.text + delta)
                            } else {
                                activeThoughtStartedAt = System.currentTimeMillis()
                                trace += TraceEntry(kind = TraceKind.THOUGHT, text = delta)
                            }
                            cachedTraceJson = null
                            emitTrace()
                            flushIfDue()
                        },
                        onComplete = { _ ->
                            if (finished.get()) {
                                roundDone.complete(null)
                            } else if (stopRequested.get()) {
                                finalizeStreaming("error", "Interrupted")
                                roundDone.complete(null)
                            } else {
                                val explicitCalls = roundToolCalls.get()
                                val recoveredCalls = if (explicitCalls.isEmpty() && webTools) {
                                    parseDsmlToolCalls(buffer.toString())
                                } else {
                                    emptyList()
                                }
                                val calls = explicitCalls.ifEmpty { recoveredCalls }
                                if (calls.isNotEmpty()) {
                                    if (recoveredCalls.isNotEmpty()) {
                                        onProgress(assistantId, visibleContentWithoutDsml(buffer.toString()))
                                    }
                                    roundDone.complete(calls)
                                } else if (visibleContentWithoutDsml(buffer.toString()).isBlank()) {
                                    finalizeStreaming("error", "The server returned an empty response. Please retry.")
                                    roundDone.complete(null)
                                } else {
                                    finalizeStreaming("done", null)
                                    roundDone.complete(null)
                                }
                            }
                        },
                        onError = { e ->
                            if (buffer.isEmpty() && !stopRequested.get() &&
                                requestTemperature != 1.0 && requiresTemperatureOne(e)
                            ) {
                                requestTemperature = 1.0
                                retryWithTemperatureOne = true
                            } else {
                                finalizeStreaming(
                                    "error",
                                    if (stopRequested.get()) "Interrupted" else e.message ?: "Request failed",
                                )
                            }
                            roundDone.complete(null)
                        },
                        onContextTokens = { tokens ->
                            tokenTracker.reported(tokens)
                            // Persist independently of the screen's ViewModel lifetime.
                            // Read the latest value under the lock so queued writes cannot
                            // restore an older usage count after a newer one.
                            scope.launch {
                                writeMutex.lock()
                                try {
                                    if (!finished.get()) {
                                        persistContextTokens()
                                    }
                                } finally {
                                    writeMutex.unlock()
                                }
                            }
                        },
                        sessionId = conversation.id,
                        onToolCalls = { calls -> roundToolCalls.set(calls) },
                    )
                    if (stopRequested.get()) stream.source?.cancel()

                    val calls = roundDone.await()
                    if (retryWithTemperatureOne) continue
                    if (calls.isNullOrEmpty()) break
                    if (!useTools) {
                        // Model asked for tools after the round limit; finish with what it has.
                        if (visibleContentWithoutDsml(buffer.toString()).isBlank()) {
                            finalizeStreaming("error", "The model kept requesting tools without answering. Please retry.")
                        } else {
                            finalizeStreaming("done", null)
                        }
                        break
                    }
                    toolRounds++
                    // Keep the chain interleaved: interim text, tool calls, and thoughts between rounds.
                    roundSeq.incrementAndGet()
                    closeThought()
                    val interimText = visibleContentWithoutDsml(buffer.toString()).trim()
                    if (interimText.isNotBlank()) {
                        trace += TraceEntry(kind = TraceKind.TEXT, text = interimText)
                        cachedTraceJson = null
                    }
                    emitTrace()
                    buffer.clear()
                    onProgress(assistantId, "")
                    writeMutex.withLock {
                        if (!finished.get()) {
                            db.withTransaction {
                                persistContextTokens()
                                messages.updateContentReasoningTrace(
                                    assistantId,
                                    "",
                                    null,
                                    currentTraceJson(),
                                    "streaming",
                                    null,
                                )
                            }
                        }
                    }
                    val messageCountBefore = roundMessages.size
                    roundMessages += ChatMessageDto(
                        role = "assistant",
                        content = JsonNull,
                        tool_calls = calls.map {
                            ToolCallDto(id = it.id, function = FunctionCallDto(it.name, it.arguments))
                        },
                    )
                    val toolJob = scope.launch(Dispatchers.IO) {
                        for (call in calls) {
                            currentCoroutineContext().ensureActive()
                            if (stopRequested.get()) throw kotlinx.coroutines.CancellationException("Stopped")
                            val entryIndex = trace.size
                            trace += TraceEntry(
                                kind = TraceKind.TOOL,
                                toolName = call.name,
                                arguments = call.arguments.ifBlank { "{}" },
                            )
                            cachedTraceJson = null
                            emitTrace()
                            persistStreamingSnapshot()
                            onToolActivity(
                                if (call.name == WebTools.TOOL_FETCH) "Reading a web page…" else "Searching the web…",
                            )
                            val result = WebTools.execute(call, searchClient)
                            trace[entryIndex] = trace[entryIndex].copy(result = result)
                            cachedTraceJson = null
                            emitTrace()
                            persistStreamingSnapshot()
                            roundMessages += ChatMessageDto(
                                role = "tool",
                                content = JsonPrimitive(result),
                                tool_call_id = call.id,
                                name = call.name,
                            )
                        }
                    }
                    stream.toolJob = toolJob
                    try {
                        toolJob.join()
                    } finally {
                        stream.toolJob = null
                    }
                    onToolActivity(null)
                    if (toolJob.isCancelled || stopRequested.get()) {
                        finalizeStreaming("error", "Interrupted")
                        break
                    }
                    // Next inference starts from an empty reply buffer; carry the
                    // prompt size forward for the local estimate until server usage arrives.
                    val count = tokenTracker.snapshot()
                    tokenTracker = ContextTokenTracker(
                        count.tokens + roundMessages.drop(messageCountBefore).sumOf(::estimateMessageTokens),
                    )
                }
            } finally {
                onToolActivity(null)
            }
        } catch (error: Exception) {
            try {
                closeThought()
                messages.updateContentReasoningTrace(
                    assistantId,
                    "",
                    null,
                    currentTraceJson(),
                    "error",
                    error.message ?: "Couldn't start reply",
                )
            } finally {
                releaseStream(conversation.id, stream)
            }
            if (!ready.isCompleted) ready.completeExceptionally(error)
        }
    }
    return ready.await()
    }

    /** Stop only this chat's stream, preserving its partial response as retryable. */
    fun stopStreaming(conversationId: String) {
        val stream = synchronized(activeStreams) { activeStreams[conversationId] } ?: return
        stream.stopRequested.set(true)
        stream.source?.cancel()
        stream.toolJob?.cancel()
    }

    fun stopAllStreams() {
        val chats = synchronized(activeStreams) { activeStreams.keys.toList() }
        chats.forEach(::stopStreaming)
    }

    /* ---------------- Server probing ---------------- */

    suspend fun probe(server: ServerInfo): ServerProbeResult = client.probe(server)

    companion object {
        const val MAX_TITLE_CHARS = 48
        const val MAX_TOOL_ROUNDS = 4
    }
}
