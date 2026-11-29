package com.kyamoun.badboud.domain

private val webLink = Regex("https?://[^\\s<>\"']+", RegexOption.IGNORE_CASE)

/** A browser may share just a URL, or a title and a URL embedded in prose. */
fun sharedLink(text: String): String? {
    val entire = text.trim()
    if (WebUrl.isValid(entire)) return entire
    for (match in webLink.findAll(text)) {
        var candidate = match.value.trimEnd('.', ',', '!', ';')
        for ((open, close) in listOf('(' to ')', '[' to ']', '{' to '}')) {
            var excess = candidate.count { it == close } - candidate.count { it == open }
            while (excess > 0 && candidate.endsWith(close)) {
                candidate = candidate.dropLast(1)
                excess--
            }
        }
        if (WebUrl.isValid(candidate)) return candidate
    }
    return null
}
