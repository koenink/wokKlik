package dev.freedive

internal fun suggestCommand(text: String, hasLabel: (String) -> Boolean = { true }): String? =
    ParsedRequest(text).suggestCommand(hasLabel)

// Without a screen, a literal label keeps priority over suggestions.
internal fun ParsedRequest.suggestCommand(hasLabel: (String) -> Boolean = { true }): String? {
    if (text.length !in 2..80) return null
    when (command) {
        null -> Unit
        is Command.Open -> if (hasLabel(command.name)) return null
        else -> return null
    }
    val request = text.trim(' ')
    val destination = if (request.all { it.code < 128 || it == '’' }) {
        englishDestination(request.lowercase())
    } else {
        chineseDestination(request)
    } ?: multilingualSuggestion(request) ?: return null
    return "Open ${destination.title}"
}
