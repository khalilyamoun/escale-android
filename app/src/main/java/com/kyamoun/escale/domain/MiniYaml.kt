package com.kyamoun.escale.domain

/**
 * A small YAML reader for dashboard configs: block maps and sequences, plain and quoted scalars, flow
 * lists and maps, block scalars and comments. Anchors, aliases and tags are read as plain text. Values are
 * `Map<String, Any?>`, `List<Any?>` or `String`; it never evaluates anything.
 */
object MiniYaml {
    private class Line(val indent: Int, val text: String, val raw: String)

    fun parse(source: String): Any? {
        val lines = ArrayList<Line>()
        for (raw in source.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            val expanded = raw.replace("\t", "  ")
            val trimmed = expanded.trimStart()
            if (trimmed.isEmpty() || trimmed.startsWith("#") || trimmed == "---" || trimmed == "...") {
                lines += Line(-1, "", expanded) // kept for block scalars, skipped elsewhere
                continue
            }
            lines += Line(expanded.length - trimmed.length, stripComment(trimmed).trimEnd(), expanded)
        }
        return Reader(lines).document()
    }

    private class Reader(private val lines: MutableList<Line>) {
        private var i = 0

        fun document(): Any? {
            skipBlank()
            return if (i < lines.size) node(lines[i].indent) else null
        }

        private fun skipBlank() { while (i < lines.size && lines[i].indent < 0) i++ }

        private fun node(indent: Int): Any? {
            skipBlank()
            if (i >= lines.size) return null
            return if (isItem(lines[i].text)) sequence(indent) else map(indent)
        }

        private fun sequence(indent: Int): List<Any?> {
            val out = ArrayList<Any?>()
            while (true) {
                skipBlank()
                if (i >= lines.size) break
                val line = lines[i]
                if (line.indent != indent || !isItem(line.text)) break
                val rest = line.text.substring(1).trimStart()
                val restIndent = indent + (line.text.length - rest.length)
                when {
                    rest.isEmpty() -> {
                        i++; skipBlank()
                        out += if (i < lines.size && lines[i].indent > indent) node(lines[i].indent) else null
                    }
                    isItem(rest) || keyOf(rest) != null -> {
                        lines[i] = Line(restIndent, rest, line.raw) // the item's first line opens a nested block
                        out += node(restIndent)
                    }
                    else -> { i++; out += value(rest, indent) }
                }
            }
            return out
        }

        private fun map(indent: Int): Map<String, Any?> {
            val out = LinkedHashMap<String, Any?>()
            while (true) {
                skipBlank()
                if (i >= lines.size) break
                val line = lines[i]
                if (line.indent < indent) break
                if (line.indent > indent) { i++; continue } // a continuation line this reader does not join
                if (isItem(line.text)) break
                val split = keyOf(line.text)
                if (split == null) { i++; continue }
                val (key, rest) = split
                i++
                out[key] = if (rest.isEmpty()) {
                    skipBlank()
                    when {
                        i >= lines.size -> null
                        lines[i].indent > indent -> node(lines[i].indent)
                        lines[i].indent == indent && isItem(lines[i].text) -> sequence(indent)
                        else -> null
                    }
                } else value(rest, indent)
            }
            return out
        }

        private fun value(text: String, indent: Int): Any? {
            val body = text.removeAnchor()
            if (body.startsWith("|") || body.startsWith(">")) return block(indent, folded = body.startsWith(">"))
            if (body.startsWith("[") || body.startsWith("{")) return Flow(body).read()
            return scalar(body)
        }

        private fun block(indent: Int, folded: Boolean): String {
            val parts = ArrayList<String>()
            var base = -1
            while (i < lines.size) {
                val line = lines[i]
                if (line.indent in 0..indent) break
                if (line.indent > indent && base < 0) base = line.indent
                parts += if (line.indent < 0) "" else line.raw.drop(base.coerceAtLeast(0)).trimEnd()
                i++
            }
            while (parts.lastOrNull() == "") parts.removeAt(parts.size - 1)
            return if (folded) parts.joinToString(" ").trim() else parts.joinToString("\n")
        }
    }

    private fun isItem(text: String) = text == "-" || text.startsWith("- ")

    /** Splits `key: value` at the first `: ` (or a trailing colon) outside quotes. */
    private fun keyOf(text: String): Pair<String, String>? {
        var quote: Char? = null
        var index = 0
        while (index < text.length) {
            val c = text[index]
            when {
                quote != null -> if (c == quote) quote = null
                (c == '"' || c == '\'') && index == 0 -> quote = c
                c == '{' || c == '[' -> if (index == 0) return null
                c == ':' && (index == text.length - 1 || text[index + 1] == ' ') -> {
                    val key = scalar(text.substring(0, index).trim()) ?: return null
                    return key to text.substring(index + 1).trim()
                }
            }
            index++
        }
        return null
    }

    private fun stripComment(text: String): String {
        var quote: Char? = null
        for (index in text.indices) {
            val c = text[index]
            if (quote != null) { if (c == quote) quote = null; continue }
            if (c == '"' || c == '\'') { if (index == 0 || text[index - 1] == ' ' || text[index - 1] == ':') quote = c }
            else if (c == '#' && index > 0 && text[index - 1] == ' ') return text.substring(0, index)
        }
        return text
    }

    private fun String.removeAnchor(): String =
        if (startsWith("&") || startsWith("!")) substringAfter(' ', "").trimStart() else this

    internal fun scalar(text: String): String? {
        val t = text.trim().removeAnchor()
        if (t.isEmpty() || t == "~" || t == "null" || t == "Null" || t == "NULL") return null
        if (t.length >= 2 && t.first() == '\'' && t.last() == '\'') return t.substring(1, t.length - 1).replace("''", "'")
        if (t.length >= 2 && t.first() == '"' && t.last() == '"') return unescape(t.substring(1, t.length - 1))
        return t
    }

    private fun unescape(s: String): String {
        val out = StringBuilder()
        var index = 0
        while (index < s.length) {
            val c = s[index]
            if (c != '\\' || index == s.length - 1) { out.append(c); index++; continue }
            when (val n = s[index + 1]) {
                'n' -> out.append('\n'); 't' -> out.append('\t'); '"' -> out.append('"'); '\\' -> out.append('\\')
                '/' -> out.append('/')
                'u' -> if (index + 5 < s.length + 0 && index + 6 <= s.length) {
                    s.substring(index + 2, index + 6).toIntOrNull(16)?.let { out.append(it.toChar()); index += 4 } ?: out.append("\\u")
                } else out.append("\\u")
                else -> out.append(n)
            }
            index += 2
        }
        return out.toString()
    }

    /** Flow collections on one line: `[a, "b c"]`, `{name: x, url: y}`. */
    private class Flow(private val s: String) {
        private var p = 0
        fun read(): Any? = item()

        private fun ws() { while (p < s.length && s[p] == ' ') p++ }

        private fun item(): Any? {
            ws()
            if (p >= s.length) return null
            return when (s[p]) {
                '[' -> list()
                '{' -> obj()
                else -> word()
            }
        }

        private fun list(): List<Any?> {
            p++
            val out = ArrayList<Any?>()
            while (true) {
                ws()
                if (p >= s.length) return out
                if (s[p] == ']') { p++; return out }
                if (s[p] == ',') { p++; continue }
                out += item()
            }
        }

        private fun obj(): Map<String, Any?> {
            p++
            val out = LinkedHashMap<String, Any?>()
            while (true) {
                ws()
                if (p >= s.length) return out
                if (s[p] == '}') { p++; return out }
                if (s[p] == ',') { p++; continue }
                val key = word(stopAtColon = true) ?: return out
                ws()
                if (p < s.length && s[p] == ':') { p++; out[key] = item() } else out[key] = null
            }
        }

        private fun word(stopAtColon: Boolean = false): String? {
            ws()
            if (p < s.length && (s[p] == '"' || s[p] == '\'')) {
                val quote = s[p]
                val start = p
                p++
                while (p < s.length && !(s[p] == quote && (quote == '\'' || s[p - 1] != '\\'))) p++
                p = (p + 1).coerceAtMost(s.length)
                return scalar(s.substring(start, p))
            }
            val start = p
            while (p < s.length && s[p] != ',' && s[p] != ']' && s[p] != '}' &&
                !(stopAtColon && s[p] == ':' && (p + 1 >= s.length || s[p + 1] == ' '))) p++
            return scalar(s.substring(start, p))
        }
    }
}
