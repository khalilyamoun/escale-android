package com.kyamoun.escale.data

import com.kyamoun.escale.domain.WebUrl
import com.kyamoun.escale.domain.resolveOnOrigin
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI

internal data class HttpBytes(val bytes: ByteArray, val contentType: String, val finalUrl: String)

/** Limit both the response size and the destinations a server can select. */
internal object HttpFetch {
    fun get(url: String, maxBytes: Int, timeoutMs: Int = 4000, prefixOnly: Boolean = false): HttpBytes {
        var current = url
        repeat(6) { redirect ->
            val uri = URI(current)
            require(WebUrl.isValid(current)) { "HTTP or HTTPS URL required" }
            val connection = (uri.toURL().openConnection() as HttpURLConnection).apply {
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = false
                useCaches = false
            }
            try {
                val status = connection.responseCode
                if (status in listOf(301, 302, 303, 307, 308)) {
                    check(redirect < 5) { "Too many redirects" }
                    val location = connection.getHeaderField("Location") ?: error("Redirect has no location")
                    current = resolveOnOrigin(current, location) ?: error("Redirect leaves the configured site")
                } else {
                    check(status in 200..299) { "HTTP $status" }
                    check(prefixOnly || connection.contentLengthLong <= maxBytes) { "Response exceeds $maxBytes bytes" }
                    val bytes = connection.inputStream.use { input ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(4096)
                        var count = input.read(buffer)
                        while (count != -1) {
                            val remaining = maxBytes - output.size()
                            if (prefixOnly && count >= remaining) {
                                output.write(buffer, 0, remaining)
                                break
                            }
                            check(count <= remaining) { "Response exceeds $maxBytes bytes" }
                            output.write(buffer, 0, count)
                            count = input.read(buffer)
                        }
                        output.toByteArray()
                    }
                    return HttpBytes(bytes, connection.contentType.orEmpty(), current)
                }
            } finally {
                connection.disconnect()
            }
        }
        error("Too many redirects")
    }
}
