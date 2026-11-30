package com.kyamoun.badboud.domain

import java.net.URI
import kotlinx.serialization.Serializable

@Serializable
data class SharedDraft(val url: String, val title: String? = null)

private const val SHARE_LIMIT = 8192
private const val TITLE_LIMIT = 160
private val webLink = Regex("""https?://[^\s<>"'“”‘’]+""", RegexOption.IGNORE_CASE)
private val scheme = Regex("""^[a-z][a-z0-9+.\-]*:""", RegexOption.IGNORE_CASE)
private val reservedSchemes = setOf("javascript", "file", "intent", "data", "content", "mailto", "tel", "ftp", "http", "https")
private val nestedPayload = Regex("""(?:^|[\s(\[{'"])(?:javascript|data|intent):""", RegexOption.IGNORE_CASE)
private val linkLabels = setOf("title:", "url:", "link:")
private val invitation = Regex("""(?:look at this|check (?:this out|out|this)|see|visit|read(?: this)?|here(?:'s|’s| is) (?:the |a )?(?:link|url))""", RegexOption.IGNORE_CASE)
private val space = Regex("""\s+""")
private val opening = "([{\"'<“‘"
private data class Address(val url: String, val prefix: String = "")

/** Bound the copied text before string conversion, including for a large Android Spanned. */
private fun bounded(value: CharSequence?, limit: Int): String {
    if (value == null) return ""
    var end = minOf(value.length, limit)
    if (end > 0 && end < value.length && value[end - 1].isHighSurrogate() && value[end].isLowSurrogate()) end--
    return value.subSequence(0, end).toString()
}

private data class ShareField(val text: String, val cutWord: Boolean) {
    companion object {
        fun read(source: CharSequence?): ShareField {
            val head = bounded(source, SHARE_LIMIT)
            val cutWord = source != null && head.length < source.length &&
                head.lastOrNull()?.isWhitespace() == false && !source[head.length].isWhitespace()
            return ShareField(head.trim(), cutWord)
        }
    }
}

private fun stripProseEnding(token: String): String {
    var candidate = token.trimEnd('.', ',', '!', '?', ';', '”', '’')
    for ((open, close) in listOf('(' to ')', '[' to ']', '{' to '}')) {
        val excess = candidate.count { it == close } - candidate.count { it == open }
        if (excess > 0) candidate = candidate.dropLast(minOf(excess, candidate.takeLastWhile { it == close }.length))
    }
    return candidate
}

private fun bareAddress(text: String): String? {
    if (text.isEmpty() || text.any { it.isWhitespace() } || text.substringBefore(':', "").lowercase() in reservedSchemes) return null
    val normalized = runCatching { WebUrl.normalize(text) }.getOrNull() ?: return null
    val uri = URI(normalized)
    val host = uri.host ?: return null
    if (uri.rawUserInfo != null || uri.rawAuthority.endsWith(':') || (uri.port != -1 && uri.port !in 1..65535)) return null
    return normalized.takeIf { '.' in host || ':' in host || host.equals("localhost", true) || uri.port > 0 }
}

private fun hasLinkBoundary(prefix: String): Boolean {
    val line = prefix.substringAfterLast('\n').substringAfterLast('\r')
    // A script, intent or inline data payload may contain quoted URLs and whitespace.
    if (nestedPayload.containsMatchIn(line)) return false
    if (line.length < prefix.length) {
        val previous = prefix.dropLast(line.length).trimEnd().substringAfterLast('\n').substringAfterLast('\r')
        if (previous.isNotEmpty() && previous.last() in ":([{=,\"'" &&
            nestedPayload.containsMatchIn(previous)) return false
    }
    val word = line.takeLastWhile { !it.isWhitespace() }
    val afterComma = word.endsWith(',') && word.dropLast(1).all(Char::isLetterOrDigit)
    if (!word.all { it in opening } && !afterComma && word.lowercase() !in linkLabels) return false
    val previous = line.dropLast(word.length).trimEnd().takeLastWhile { !it.isWhitespace() }.trimStart { it in opening }
    return !previous.endsWith(':') || previous.dropLast(1).lowercase() !in reservedSchemes
}

private fun ShareField.webAddress(): Address? {
    if (!cutWord && WebUrl.isValid(text)) return Address(text)
    for (match in webLink.findAll(text)) {
        if (cutWord && match.range.last == text.lastIndex) continue
        val prefix = text.substring(0, match.range.first)
        if (!hasLinkBoundary(prefix)) continue
        val url = stripProseEnding(match.value)
        if (WebUrl.isValid(url)) return Address(url, prefix)
    }
    return null
}

private fun looksLikeUri(text: String): Boolean {
    val name = scheme.find(text)?.value?.dropLast(1)?.lowercase() ?: return false
    return name in reservedSchemes || text.getOrNull(name.length + 1)?.isWhitespace() == false
}

private fun inferredTitle(prefix: String): String? {
    val line = prefix.trimEnd { it.isWhitespace() || it in opening || it in ":|-–—" }
        .substringAfterLast('\n').trim()
    return line.takeIf { it.length in 1..TITLE_LIMIT && it.any(Char::isLetterOrDigit) &&
        !it.endsWith('.') && !it.endsWith('!') && !it.endsWith('?') && !invitation.matches(it) &&
        !looksLikeUri(it) && !webLink.containsMatchIn(it) && bareAddress(it) == null }
}

private fun ShareField.metadataTitle(): String? {
    if (text.isBlank() || looksLikeUri(text) || webLink.containsMatchIn(text) || bareAddress(text) != null) return null
    return bounded(text.replace(space, " "), TITLE_LIMIT).trimEnd().ifEmpty { null }
}

/** Share sheet text stays editable even when the sender supplied no usable URL. */
fun parseSharedText(text: CharSequence?, subject: CharSequence? = null, title: CharSequence? = null): SharedDraft {
    val metadata = listOf(ShareField.read(subject), ShareField.read(title))
    val fields = listOf(ShareField.read(text)) + metadata
    val address = fields.firstNotNullOfOrNull { it.webAddress() } ?: fields.firstNotNullOfOrNull { field ->
        if (field.cutWord) null else bareAddress(field.text)?.let { Address(it) }
    }
    val name = metadata.firstNotNullOfOrNull { it.metadataTitle() } ?: address?.let { inferredTitle(it.prefix) }
    val fallback = fields.firstOrNull { it.text.isNotEmpty() }
    // A clipped URL may still be syntactically valid. Keep it visible for correction, never fetch it.
    val url = address?.url ?: fallback?.let { if (it.cutWord) it.text + " …" else it.text }.orEmpty()
    return SharedDraft(url, name)
}

fun sharedLink(text: String): String? = parseSharedText(text).url.takeIf(WebUrl::isValid)

fun duplicateSharedService(services: List<Service>, url: String, excludedId: String? = null): Service? {
    val address = url.trim()
    if (!WebUrl.isValid(address)) return null
    val key = WebUrl.dedupeKey(address)
    return services.firstOrNull { it.id != excludedId && it.kind == ServiceKind.Link && WebUrl.dedupeKey(it.url) == key }
}
