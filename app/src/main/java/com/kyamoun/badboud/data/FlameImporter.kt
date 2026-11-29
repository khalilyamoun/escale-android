package com.kyamoun.badboud.data

import com.kyamoun.badboud.domain.FlameMapper
import com.kyamoun.badboud.domain.FlamePreview
import com.kyamoun.badboud.domain.WebUrl
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

class FlameImporter {
    suspend fun preview(baseUrl: String): FlamePreview = withContext(Dispatchers.IO) {
        val base = baseUrl.trim().trimEnd('/')
        val uri = URI(base)
        require(WebUrl.isValid(base) && uri.query == null && uri.fragment == null) {
            "Enter the HTTP or HTTPS base URL of Flame"
        }
        coroutineScope {
            val apps = async { HttpFetch.get("$base/api/apps", 4 * 1024 * 1024).bytes.toString(Charsets.UTF_8) }
            val categories = async { HttpFetch.get("$base/api/categories", 4 * 1024 * 1024).bytes.toString(Charsets.UTF_8) }
            FlameMapper.map(apps.await(), categories.await(), source = WebUrl.dedupeKey(base))
        }
    }
}
