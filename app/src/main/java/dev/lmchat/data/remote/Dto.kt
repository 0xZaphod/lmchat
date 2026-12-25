package dev.lmchat.data.remote

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/* ---------- OpenAI-compatible DTOs for the LM Studio server ---------- */

@Serializable
data class ModelList(
    val data: List<ModelDto> = emptyList(),
)

@Serializable
data class ModelDto(
    val id: String,
    @SerialName("object") val modelObject: String? = null,
    val owned_by: String? = null,
    val display_name: String? = null,
    // OpenCode: "chat", "embedding" or "decision", and the request formats it accepts.
    // Kept loose so another server's differently shaped fields cannot break the list.
    val type: JsonElement? = null,
    val api: JsonElement? = null,
) {
    internal val isOpenCodeChat: Boolean get() = (type as? JsonPrimitive)?.contentOrNull == "chat"
    internal val acceptsChatCompletions: Boolean get() = (api as? JsonObject)?.containsKey("chat-completions") == true

    val displayId: String get() = display_name ?: id
}

/**
 * OpenCode lists embedding and decision models too. Go serves each chat model only
 * in the formats it lists; Zen translates between formats, so any chat model works.
 */
internal fun List<ModelDto>.chatModelsFor(type: dev.lmchat.domain.ServerType): List<ModelDto> =
    if (type.isOpenCode) filter { it.isOpenCodeChat } else this

@Serializable
data class ChatCompletionChunk(
    val id: String? = null,
    @SerialName("object") val chunkObject: String? = null,
    val choices: List<ChunkChoice> = emptyList(),
    val usage: Usage? = null,
)

@Serializable
data class StreamOptions(
    val include_usage: Boolean = true,
)

@Serializable
data class ChunkChoice(
    val index: Int = 0,
    val delta: ChunkDelta = ChunkDelta(),
    @SerialName("finish_reason") val finishReason: String? = null,
)

@Serializable
data class ChunkDelta(
    val role: String? = null,
    val content: String? = null,
    val reasoning_content: String? = null,
    val reasoning: String? = null,
    val tool_calls: List<ToolCallDelta>? = null,
)

@Serializable
data class ToolCallDelta(
    val index: Int = 0,
    val id: String? = null,
    val type: String? = null,
    val function: FunctionCallDelta? = null,
)

@Serializable
data class FunctionCallDelta(
    val name: String? = null,
    val arguments: String? = null,
)

@Serializable
data class FunctionCallDto(
    val name: String,
    val arguments: String,
)

@Serializable
data class ToolCallDto(
    val id: String,
    val type: String = "function",
    val function: FunctionCallDto,
)

/** A fully assembled streaming tool call. */
data class ToolCall(
    val id: String,
    val name: String,
    val arguments: String,
)

@Serializable
data class ToolDefinition(
    val type: String = "function",
    val function: FunctionDefinition,
)

@Serializable
data class FunctionDefinition(
    val name: String,
    val description: String,
    val parameters: JsonObject,
)

@Serializable
data class Usage(
    val prompt_tokens: Int? = null,
    val completion_tokens: Int? = null,
    val total_tokens: Int? = null,
) {
    val contextTokens: Int?
        get() = total_tokens ?: prompt_tokens?.let { prompt -> completion_tokens?.let { prompt + it } }
}

/** OpenCode Go 5-hour / weekly / monthly meters from GET /inference/go/v1/usage. */
@Serializable
data class GoUsage(
    val rolling: GoUsageWindow? = null,
    val weekly: GoUsageWindow? = null,
    val monthly: GoUsageWindow? = null,
)

@Serializable
data class GoUsageWindow(
    val status: String = "ok",
    val percent: Double? = null,
    val resetsAt: String? = null,
) {
    val rateLimited: Boolean get() = status == "rate-limited"
}

/* ---------- Request builders ---------- */

@Serializable
data class ChatRequest(
    val model: String,
    val messages: List<ChatMessageDto>,
    val stream: Boolean = true,
    val temperature: Double? = null,
    val top_p: Double? = null,
    val max_tokens: Int? = null,
    val stream_options: StreamOptions? = null,
    val tools: List<ToolDefinition>? = null,
    val tool_choice: String? = null,
)

@Serializable
data class ChatMessageDto(
    val role: String,
    val content: JsonElement,
    val tool_calls: List<ToolCallDto>? = null,
    val tool_call_id: String? = null,
    val name: String? = null,
)
