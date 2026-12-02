package com.kyamoun.escale.data

import android.content.ContentResolver
import android.net.Uri
import com.kyamoun.escale.domain.DashboardImport
import com.kyamoun.escale.domain.DashboardSource
import com.kyamoun.escale.domain.FlamePreview
import com.kyamoun.escale.domain.WebUrl
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads services from another dashboard: from the address the user typed, or from a file they picked. */
class DashboardImporter(private val flame: FlameImporter) {
    suspend fun fromAddress(source: DashboardSource, address: String): FlamePreview = withContext(Dispatchers.IO) {
        if (source == DashboardSource.Flame) return@withContext flame.preview(address)
        val base = address.trim().trimEnd('/')
        val uri = URI(base)
        require(source.byAddress && WebUrl.isValid(base) && uri.query == null && uri.fragment == null) {
            "Enter the HTTP or HTTPS address of the dashboard"
        }
        // Requests stay on the address the user entered; HttpFetch follows redirects only on that origin.
        val entries = DashboardImport.paths(source).flatMap { path ->
            val text = HttpFetch.get(if (path == "/") "$base/" else base + path, MAX_BYTES).bytes.toString(Charsets.UTF_8)
            DashboardImport.parse(source, text)
        }
        DashboardImport.preview(entries, source, WebUrl.dedupeKey(base))
    }

    suspend fun fromFile(source: DashboardSource, resolver: ContentResolver, file: Uri): FlamePreview = withContext(Dispatchers.IO) {
        require(source.byFile) { "This dashboard is imported by address" }
        val bytes = resolver.openInputStream(file)?.use { input ->
            val buffer = input.readNBytesCompat(MAX_BYTES + 1)
            require(buffer.size <= MAX_BYTES) { "The file is larger than 4 MB" }
            buffer
        } ?: throw IllegalArgumentException("The file could not be read")
        DashboardImport.preview(DashboardImport.parse(source, bytes.toString(Charsets.UTF_8)), source, file.toString())
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(16 * 1024)
        while (out.size() < limit) {
            val read = read(chunk, 0, minOf(chunk.size, limit - out.size()))
            if (read < 0) break
            out.write(chunk, 0, read)
        }
        return out.toByteArray()
    }

    private companion object { const val MAX_BYTES = 4 * 1024 * 1024 }
}
