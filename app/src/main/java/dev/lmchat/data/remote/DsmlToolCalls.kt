package dev.lmchat.data.remote

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.util.UUID

private val dsmlTagRegex = Regex(
    """<\s*(/?)\s*(?:[|｜]+\s*)*(?:DSML\s*)?(?:[|｜]+\s*)*(tool_calls|calls|invoke|parameter)\b([^>]*)>""",
    RegexOption.IGNORE_CASE,
)
private val nameAttrRegex = Regex(
    """\bname\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""",
    RegexOption.IGNORE_CASE,
)
private val dsmlMarkerRegex = Regex(
    """<\s*/?\s*(?:[|｜]+\s*)?DSML\b|<\s*/?\s*(?:[|｜]\s*)+(?:tool_calls|calls|invoke|parameter)\b""",
    RegexOption.IGNORE_CASE,
)

private fun nameAttribute(attributes: String): String? {
    val match = nameAttrRegex.find(attributes) ?: return null
    val raw = match.groupValues[1]
        .ifEmpty { match.groupValues[2] }
        .ifEmpty { match.groupValues[3] }
    return raw.trim().takeIf { it.isNotEmpty() }
}

internal fun containsDsmlToolCalls(text: String): Boolean {
    if (text.isBlank() || !text.contains('<')) return false
    return dsmlMarkerRegex.containsMatchIn(text)
}

/** Recover DeepSeek DSML tool calls leaked into assistant text instead of structured tool_calls. */
internal fun parseDsmlToolCalls(text: String): List<ToolCall> {
    if (!containsDsmlToolCalls(text)) return emptyList()
    val tags = dsmlTagRegex.findAll(text).toList()
    if (tags.isEmpty()) return emptyList()
    val calls = mutableListOf<ToolCall>()
    var currentName: String? = null
    var currentParams = linkedMapOf<String, String>()
    var paramName: String? = null
    var paramValueStart = -1

    fun finishParam(endExclusive: Int) {
        val name = paramName
        if (name != null && paramValueStart >= 0 && endExclusive >= paramValueStart) {
            currentParams[name] = text.substring(paramValueStart, endExclusive).trim()
        }
        paramName = null
        paramValueStart = -1
    }

    fun finishInvoke() {
        finishParam(text.length)
        val name = currentName?.trim().orEmpty()
        if (name.isNotEmpty()) {
            val arguments = buildJsonObject {
                currentParams.forEach { (key, value) -> put(key, JsonPrimitive(value)) }
            }.toString()
            calls += ToolCall(
                id = "dsml_${UUID.randomUUID()}",
                name = name,
                arguments = arguments,
            )
        }
        currentName = null
        currentParams = linkedMapOf()
    }

    for (tag in tags) {
        val closing = tag.groupValues[1] == "/"
        val kind = tag.groupValues[2].lowercase()
        val attributes = tag.groupValues[3]
        when (kind) {
            "invoke" -> if (closing) {
                finishInvoke()
            } else {
                if (currentName != null) finishInvoke()
                currentName = nameAttribute(attributes)
            }
            "parameter" -> if (closing) {
                finishParam(tag.range.first)
            } else {
                finishParam(tag.range.first)
                paramName = nameAttribute(attributes)
                paramValueStart = tag.range.last + 1
            }
            "calls", "tool_calls" -> if (closing && currentName != null) finishInvoke()
        }
    }
    if (currentName != null) finishInvoke()
    return calls
}

/** Text to show/store without leaked DSML tool-call markup. */
internal fun visibleContentWithoutDsml(text: String): String {
    if (!containsDsmlToolCalls(text)) return text
    val start = dsmlMarkerRegex.find(text)?.range?.first ?: return text
    // Leaked envelopes appear at the tail after any prose/reasoning; keep the prose.
    return text.substring(0, start).trimEnd()
}
