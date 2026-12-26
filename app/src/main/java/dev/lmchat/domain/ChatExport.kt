package dev.lmchat.domain

private fun roleLabel(role: String): String = when (role) {
    "user" -> "User"
    "assistant" -> "Assistant"
    "system" -> "System"
    else -> role.replaceFirstChar { it.uppercase() }
}

/** Plain Markdown transcript suitable for another model or human reading. */
fun chatMarkdown(title: String, systemPrompt: String?, messages: List<UiMessage>): String {
    val sections = buildList {
        add("# ${title.ifBlank { "Chat" }}")
        systemPrompt?.trim()?.takeIf { it.isNotBlank() }?.let { add("## System\n\n$it") }
        messages.forEach { message ->
            val body = message.content.trim()
            val attachments = message.attachments.joinToString("\n\n") { attachment ->
                val name = attachment.name?.trim()?.takeIf { it.isNotBlank() }
                    ?: attachment.kind.name.lowercase()
                if (attachment.kind == AttachmentKind.IMAGE) {
                    "[image: $name]"
                } else {
                    val text = attachment.text?.trim().orEmpty()
                    if (text.isBlank()) "[document: $name]" else "[document: $name]\n\n${fencedDocument(text)}"
                }
            }
            val text = listOf(body, attachments).filter { it.isNotBlank() }.joinToString("\n\n")
            if (text.isNotBlank()) add("## ${roleLabel(message.role)}\n\n$text")
        }
    }
    return sections.joinToString("\n\n") + "\n"
}

private fun fencedDocument(text: String): String {
    val ticks = Regex("`+").findAll(text).maxOfOrNull { it.value.length } ?: 0
    val fence = "`".repeat(maxOf(3, ticks + 1))
    return "$fence\n$text\n$fence"
}

fun exportFileName(title: String): String {
    val base = title.trim()
        .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]+"), "_")
        .trim('.', ' ')
        .take(80)
        .ifBlank { "chat" }
    return "$base.md"
}
