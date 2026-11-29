package com.kyamoun.badboud.data

import com.kyamoun.badboud.domain.WebUrl
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI

internal data class HttpBytes(val bytes: ByteArray, val contentType: String, val finalUrl: String)

/** Bounded reads and redirects; never permits a redirect to file/content/etc. */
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
                    current = uri.resolve(location).toString()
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
