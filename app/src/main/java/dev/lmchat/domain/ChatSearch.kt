package dev.lmchat.domain

/** True when a case-insensitive keyword or phrase matches searchable message content. */
fun matchesChatSearch(message: UiMessage, query: String): Boolean {
    val needle = query.trim()
    if (needle.isEmpty()) return false
    return message.content.contains(needle, ignoreCase = true) ||
        message.attachments.any { attachment ->
            attachment.name?.contains(needle, ignoreCase = true) == true ||
                attachment.text?.contains(needle, ignoreCase = true) == true
        } ||
        message.trace.any { entry ->
            entry.kind != TraceKind.THOUGHT &&
                (entry.text.contains(needle, ignoreCase = true) ||
                    entry.toolName.contains(needle, ignoreCase = true))
        }
}

enum class ChatSearchField { CONTENT, ATTACHMENT_NAME, ATTACHMENT_TEXT, TRACE_TEXT, TRACE_TOOL }

data class ChatSearchHit(
    val message: UiMessage,
    val field: ChatSearchField,
    val fieldIndex: Int,
    val occurrence: Int,
)

private fun countOccurrences(text: String, needle: String): Int {
    if (text.isEmpty() || needle.isEmpty()) return 0
    var count = 0
    var start = 0
    while (start <= text.length - needle.length) {
        val index = text.indexOf(needle, start, ignoreCase = true)
        if (index < 0) break
        count++
        start = index + needle.length
    }
    return count
}

/** Every match occurrence in order, so counts, active highlighting and arrows follow the terms. */
fun searchChatHits(messages: List<UiMessage>, query: String): List<ChatSearchHit> {
    val needle = query.trim()
    if (needle.isEmpty()) return emptyList()
    return buildList {
        messages.forEach { message ->
            fun addField(field: ChatSearchField, fieldIndex: Int, text: String) {
                repeat(countOccurrences(text, needle)) { occurrence ->
                    add(ChatSearchHit(message, field, fieldIndex, occurrence))
                }
            }
            addField(ChatSearchField.CONTENT, -1, message.content)
            message.attachments.forEachIndexed { index, attachment ->
                addField(ChatSearchField.ATTACHMENT_NAME, index, attachment.name.orEmpty())
                addField(ChatSearchField.ATTACHMENT_TEXT, index, attachment.text.orEmpty())
            }
            message.trace.forEachIndexed { index, entry ->
                if (entry.kind != TraceKind.THOUGHT) {
                    addField(ChatSearchField.TRACE_TEXT, index, entry.text)
                    addField(ChatSearchField.TRACE_TOOL, index, entry.toolName)
                }
            }
        }
    }
}

/** Messages matching a case-insensitive keyword or phrase in visible or stored text. */
fun searchChatMessages(messages: List<UiMessage>, query: String): List<UiMessage> {
    if (query.isBlank()) return messages
    return searchChatHits(messages, query).map { it.message }.distinctBy { it.id }
}

/** Searchable text from the message that actually contains the match, for result snippets. */
fun chatSearchSnippet(message: UiMessage, query: String, radius: Int = 48): String {
    val needle = query.trim()
    if (needle.isNotEmpty()) {
        if (message.content.contains(needle, ignoreCase = true)) return searchSnippet(message.content, needle, radius)
        message.attachments.firstOrNull { it.text?.contains(needle, ignoreCase = true) == true }
            ?.let { return searchSnippet(it.text, needle, radius) }
        message.attachments.firstOrNull { it.name?.contains(needle, ignoreCase = true) == true }
            ?.let { return searchSnippet(it.name, needle, radius) }
        message.trace.firstOrNull { entry ->
            entry.kind != TraceKind.THOUGHT && entry.text.contains(needle, ignoreCase = true)
        }?.let { return searchSnippet(it.text, needle, radius) }
        message.trace.firstOrNull { entry ->
            entry.kind != TraceKind.THOUGHT && entry.toolName.contains(needle, ignoreCase = true)
        }?.let { return searchSnippet(it.toolName, needle, radius) }
    }
    return searchSnippet(message.content, query, radius)
}


data class ChatSearchExcerpt(val text: String, val activeOccurrence: Int?)

/** Excerpt around the selected occurrence of a search hit, with Markdown markers stripped. */
fun chatSearchHitSnippet(hit: ChatSearchHit, query: String, radius: Int = 70): String =
    chatSearchHitExcerpt(hit, query, radius).text

fun chatSearchHitExcerpt(hit: ChatSearchHit, query: String, radius: Int = 70): ChatSearchExcerpt {
    val message = hit.message
    val raw = when (hit.field) {
        ChatSearchField.CONTENT -> message.content
        ChatSearchField.ATTACHMENT_NAME -> message.attachments.getOrNull(hit.fieldIndex)?.name.orEmpty()
        ChatSearchField.ATTACHMENT_TEXT -> message.attachments.getOrNull(hit.fieldIndex)?.text.orEmpty()
        ChatSearchField.TRACE_TEXT -> message.trace.getOrNull(hit.fieldIndex)?.text.orEmpty()
        ChatSearchField.TRACE_TOOL -> message.trace.getOrNull(hit.fieldIndex)?.toolName.orEmpty()
    }
    val source = stripMarkdownForSnippet(raw)
    val needle = query.trim()
    if (source.isEmpty() || needle.isEmpty()) {
        return ChatSearchExcerpt(searchSnippet(source, query, radius), null)
    }
    var startIndex = 0
    var matchIndex = -1
    for (i in 0..hit.occurrence) {
        matchIndex = source.indexOf(needle, startIndex, ignoreCase = true)
        if (matchIndex < 0) break
        startIndex = matchIndex + needle.length
    }
    if (matchIndex < 0) return ChatSearchExcerpt(searchSnippet(source, query, radius), null)
    val (start, end) = wordBoundaryBounds(source, matchIndex, needle.length, radius)
    val before = if (start > 0) "…" else ""
    val after = if (end < source.length) "…" else ""
    val text = "$before${source.substring(start, end).trim()}$after"
    val active = countOccurrences(source.substring(start, matchIndex), needle)
    return ChatSearchExcerpt(text, active)
}

/** Remove common Markdown markers so result snippets read as prose. */
fun stripMarkdownForSnippet(text: String): String {
    if (text.isEmpty()) return ""
    val withoutFences = text.replace(Regex("(?m)^\\s*```.*$"), " ")
    return withoutFences
        .replace(Regex("!\\[([^]]*)]\\([^)]*\\)"), "$1")
        .replace(Regex("\\[([^]]+)]\\([^)]*\\)"), "$1")
        .replace(Regex("(?m)^\\s{0,3}#{1,6}\\s+"), "")
        .replace(Regex("(?m)^\\s*[-*+]\\s+"), "")
        .replace(Regex("(?m)^\\s*>\\s?"), "")
        .replace(Regex("`+"), "")
        .replace(Regex("(\\*\\*|__|~~|\\*)"), "")
        .replace(Regex("\\s+"), " ")
        .trim()
}

private fun excerptForOccurrence(source: String, query: String, occurrence: Int, radius: Int): String {
    val needle = query.trim()
    if (source.isEmpty() || needle.isEmpty()) return searchSnippet(source, query, radius)
    var startIndex = 0
    var matchIndex = -1
    for (i in 0..occurrence) {
        matchIndex = source.indexOf(needle, startIndex, ignoreCase = true)
        if (matchIndex < 0) break
        startIndex = matchIndex + needle.length
    }
    if (matchIndex < 0) return searchSnippet(source, query, radius)
    return wordBoundaryExcerpt(source, matchIndex, needle.length, radius)
}

private fun wordBoundaryBounds(source: String, matchIndex: Int, matchLength: Int, radius: Int): Pair<Int, Int> {
    var start = (matchIndex - radius).coerceAtLeast(0)
    if (start > 0) {
        val nextSpace = source.indexOf(' ', start)
        if (nextSpace in (start + 1) until matchIndex) start = nextSpace + 1
    }
    var end = (matchIndex + matchLength + radius).coerceAtMost(source.length)
    if (end < source.length) {
        val previousSpace = source.lastIndexOf(' ', end)
        if (previousSpace > matchIndex + matchLength) end = previousSpace
    }
    return start to end
}

private fun wordBoundaryExcerpt(source: String, matchIndex: Int, matchLength: Int, radius: Int): String {
    val (start, end) = wordBoundaryBounds(source, matchIndex, matchLength, radius)
    return buildString {
        if (start > 0) append("…")
        append(source.substring(start, end).trim())
        if (end < source.length) append("…")
    }
}

/** A compact one-line excerpt around the first match for chat-list search results. */
fun searchSnippet(text: String?, query: String, radius: Int = 48): String {
    val source = stripMarkdownForSnippet(text.orEmpty())
    if (source.isEmpty()) return ""
    val needle = query.replace(Regex("\\s+"), " ").trim()
    val match = if (needle.isEmpty()) -1 else source.indexOf(needle, ignoreCase = true)
    if (match < 0) return source.take(radius * 2).let { if (source.length > it.length) "$it…" else it }
    return wordBoundaryExcerpt(source, match, needle.length, radius)
}
