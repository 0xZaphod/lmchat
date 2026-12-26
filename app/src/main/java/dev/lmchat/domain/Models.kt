package dev.lmchat.domain

import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * @param fixedUrl hosted providers have one OpenAI-compatible address; the user
 * supplies only an API key.
 */
enum class ServerType(val label: String, val defaultPort: Int, val fixedUrl: String? = null) {
    AUTO("Auto-detect", 1234),
    LM_STUDIO("LM Studio", 1234),
    OLLAMA("Ollama", 11434),
    LLAMA_CPP("llama.cpp", 8080),
    OPENAI_COMPATIBLE("OpenAI-compatible (vLLM, LocalAI, others)", 8000),
    OPENCODE_GO("OpenCode Go (subscription)", 443, "https://opencode.ai/inference/go/openai"),
    OPENCODE_ZEN("OpenCode Zen (pay as you go)", 443, "https://opencode.ai/inference/openai");

    val isOpenCode: Boolean get() = this == OPENCODE_GO || this == OPENCODE_ZEN

    /** Host to show after switching from [previous] to this type in a server form. */
    fun hostAfterSwitchFrom(previous: ServerType, host: String): String = when {
        fixedUrl != null -> fixedUrl
        previous.fixedUrl != null && host.trim() == previous.fixedUrl -> ""
        else -> host
    }

    companion object {
        fun fromStorage(value: String?): ServerType = entries.firstOrNull { it.name == value } ?: AUTO
    }
}

data class ModelMetadata(
    val supportsImages: Boolean? = null,
    val contextLength: Int? = null,
) {
    /** Keep last known values when a transient refresh returns no field. */
    fun mergeWith(previous: ModelMetadata?): ModelMetadata = if (previous == null) this else ModelMetadata(
        supportsImages = supportsImages ?: previous.supportsImages,
        contextLength = contextLength ?: previous.contextLength,
    )
}

/** True when [host] is a full HTTP(S) URL, which owns its scheme and port. */
fun isFullUrl(host: String): Boolean {
    val address = host.trim()
    return address.startsWith("https://", true) || address.startsWith("http://", true)
}

/** Address shown to the user: a full URL as entered, a bare host with its port. */
fun serverAddress(host: String, port: Int): String =
    if (isFullUrl(host)) host.trim().trimEnd('/') else "${host.trim()}:$port"

/** Full URLs supply their own port; bare hosts require a separate valid port. */
fun serverPort(host: String, portText: String): Int? {
    val address = host.trim()
    if (address.startsWith("https://", true) || address.startsWith("http://", true)) {
        return address.toHttpUrlOrNull()?.port
    }
    return portText.toIntOrNull()?.takeIf { it in 1..65535 }
}

/** Compact token count: whole k below 1M (15k, 262k), M at 1M and above (1M, 1.5M). */
fun formatTokens(tokens: Int): String = when {
    tokens >= 1_000_000 ->
        "${"%.1f".format(java.util.Locale.US, tokens / 1_000_000f).removeSuffix(".0")}M"
    tokens >= 1_000 -> "${(tokens / 1_000f).roundToInt()}k"
    else -> tokens.toString()
}

/** Human countdown such as "2h 15m" or "3d 4h". */
fun formatDurationShort(seconds: Long): String {
    val s = seconds.coerceAtLeast(0)
    val d = s / 86_400
    val h = (s % 86_400) / 3_600
    val m = (s % 3_600) / 60
    return when {
        d > 0 -> if (h > 0) "${d}d ${h}h" else "${d}d"
        h > 0 -> if (m > 0) "${h}h ${m}m" else "${h}h"
        m > 0 -> "${m}m"
        else -> "${s}s"
    }
}

/** A server endpoint the user has configured or discovered. */
data class ServerInfo(
    val host: String,
    val port: Int,
    val apiKey: String? = null,
    val type: ServerType = ServerType.AUTO,
    val contextLimitOverride: Int? = null,
) {
    // A full URL owns its scheme and port; the separate port is for bare hosts.
    val baseUrl: String get() {
        type.fixedUrl?.let { return it }
        val address = host.trim().trimEnd('/')
        return if (address.startsWith("https://", ignoreCase = true) ||
            address.startsWith("http://", ignoreCase = true)) address
        else "http://$address:$port"
    }
    val label: String get() = baseUrl.removePrefix("http://")
}

/** Result of probing a host on the local network. */
data class DiscoveredServer(
    val host: String,
    val port: Int,
    val isCompatible: Boolean,
    val models: List<String> = emptyList(),
) {
    val serverInfo: ServerInfo get() = ServerInfo(host, port, null)
}

/** Attachment kinds a chat message can carry. */
enum class AttachmentKind { IMAGE, DOCUMENT }

/**
 * An attachment attached to a user message.
 *
 * @param base64 raw base64 of the original file bytes (images: the decoded/resized image)
 * @param text for documents: extracted plain text that gets sent to the model
 */
data class Attachment(
    val kind: AttachmentKind,
    val name: String?,
    val mimeType: String?,
    val base64: String? = null,
    val text: String? = null,
) {
    companion object {
        fun newId(): String = UUID.randomUUID().toString()
    }

    /** Data URI usable in an OpenAI-style `image_url` part. */
    fun dataUri(): String? =
        if (kind == AttachmentKind.IMAGE && base64 != null) "data:${mimeType ?: "image/jpeg"};base64,$base64" else null
}

@Serializable
enum class TraceKind { THOUGHT, TEXT, TOOL }

/** One ordered step in an assistant turn: reasoning, interim text, or a tool call. */
@Serializable
data class TraceEntry(
    val kind: TraceKind,
    val text: String = "",
    val toolName: String = "",
    val arguments: String = "",
    val result: String? = null,
    val durationMs: Long? = null,
)

/** A message as rendered in the UI (room rows + attachments merged). */
data class UiMessage(
    val id: String,
    val role: String, // "user" | "assistant" | "system"
    val content: String,
    val createdAt: Long,
    val status: String, // "done" | "streaming" | "error"
    val error: String?,
    val attachments: List<Attachment> = emptyList(),
    val reasoning: String? = null,
    val trace: List<TraceEntry> = emptyList(),
) {
    val isUser: Boolean get() = role == "user"
    val isAssistant: Boolean get() = role == "assistant"
}

/** Result of probing an OpenAI-compatible model server. */
data class ServerProbeResult(
    val reachable: Boolean,
    val isCompatible: Boolean = false,
    val models: List<String> = emptyList(),
    val error: String? = null,
)

/** Server connection state for the chat top-bar indicator. */
enum class ConnectionStatus {
    CONNECTED,
    CHECKING,
    ERROR,
}
