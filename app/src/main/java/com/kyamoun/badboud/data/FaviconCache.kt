package com.kyamoun.badboud.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.LruCache
import com.kyamoun.badboud.domain.Service
import com.kyamoun.badboud.domain.WebUrl
import java.io.File
import java.net.URI
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

data class PageMetadata(val title: String?, val iconUrl: String?)

class FaviconCache(context: Context) {
    private val appContext = context.applicationContext
    private val directory = File(context.cacheDir, "icons")
    fun clearMemory() { memory.evictAll() }

    private val locks = Array(32) { Mutex() }
    private val memory = object : LruCache<String, Bitmap>(1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    suspend fun metadata(url: String): PageMetadata = withContext(Dispatchers.IO) {
        val response = HttpFetch.get(url, 256 * 1024, prefixOnly = true)
        val html = response.bytes.toString(Charsets.UTF_8)
        val title = Regex("<title\\b[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(html)?.groupValues?.get(1)?.let(::unescape)?.trim()?.take(160)?.takeIf { it.isNotBlank() }
        val icon = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE).findAll(html).firstNotNullOfOrNull { tag ->
            val attributes = Regex("([\\w-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))")
                .findAll(tag.value).associate { match ->
                    match.groupValues[1].lowercase(java.util.Locale.ROOT) to
                        match.groupValues.drop(2).firstOrNull { it.isNotEmpty() }.orEmpty()
                }
            val rel = attributes["rel"].orEmpty().lowercase(java.util.Locale.ROOT).split(Regex("\\s+"))
            attributes["href"]?.takeIf { "icon" in rel || "apple-touch-icon" in rel }
                ?.takeUnless { attributes["type"].orEmpty().contains("svg", ignoreCase = true) }
                ?.let { runCatching { URI(response.finalUrl).resolve(unescape(it)).toString() }.getOrNull() }
                ?.takeIf(::isHttp)
        }
        PageMetadata(title, icon)
    }

    suspend fun load(service: Service): Bitmap? = load(service, cachedOnly = false)

    /** Launcher widgets can draw an existing icon without fetching a site's metadata in the background. */
    internal suspend fun cached(service: Service): Bitmap? = load(service, cachedOnly = true)

    private suspend fun load(service: Service, cachedOnly: Boolean): Bitmap? = try { withContext(Dispatchers.IO) {
        val uri = runCatching { URI(service.url) }.getOrNull() ?: return@withContext null
        val host = uri.host ?: return@withContext null
        if (!isHttp(service.url)) return@withContext null
        val origin = URI(uri.scheme, null, uri.host, uri.port, null, null, null).toString()
        val explicit = service.iconUrl?.takeIf { it.isNotBlank() }
        val source = explicit ?: origin
        // Ports and overrides often distinguish several dashboards on one machine.
        val hostKey = sha1(host.lowercase(java.util.Locale.ROOT))
        val key = if (explicit == null && uri.port == -1 && uri.scheme.equals("https", true)) hostKey
            else "$hostKey-${sha1(source)}"
        val memoryKey = "$key:$source"
        memory.get(memoryKey)?.let { return@withContext it }
        val lock = locks[(key.hashCode() and Int.MAX_VALUE) % locks.size]
        if (cachedOnly) {
            // A launcher refresh must not wait for an in-flight foreground download.
            if (!lock.tryLock()) return@withContext null
        } else lock.lock()
        try {
            memory.get(memoryKey)?.let { return@withContext it }
            if (!cachedOnly) directory.mkdirs()
            val cached = File(directory, "$key.png")
            val sourceFile = File(directory, "$key.source")
            // A local-host miss before Android 17 LAN permission is granted must be retried after grant.
            val permissionSuffix = if (Build.VERSION.SDK_INT >= 37) {
                if (appContext.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED)
                    "-lan" else "-no-lan"
            } else ""
            val failed = File(directory, "$key.failed$permissionSuffix")
            val previousSource = sourceFile.takeIf(File::exists)?.readText()
            if (previousSource != source) {
                if (cachedOnly) return@withContext null
                cached.delete()
                failed.delete()
                sourceFile.writeText(source)
            }
            if (cached.exists()) {
                BitmapFactory.decodeFile(cached.path)?.let {
                    memory.put(memoryKey, it)
                    return@withContext it
                }
                cached.delete()
            }
            if (cachedOnly) return@withContext null
            if (failed.exists() && System.currentTimeMillis() - failed.lastModified() in 0 until 86_400_000L) {
                return@withContext null
            }
            val bitmap = if (explicit != null) fetchBitmap(explicit) else {
                fetchBitmap("$origin/apple-touch-icon.png")
                    ?: pageIcon(service.url)?.let { fetchBitmap(it) }
                    ?: fetchBitmap("$origin/favicon.ico")
            }
            if (bitmap == null) {
                failed.writeText("failed")
                return@withContext null
            }
            val temp = File(directory, "$key.tmp")
            runCatching {
                check(temp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) })
                check(temp.renameTo(cached))
            }.onFailure { temp.delete() }
            failed.delete()
            memory.put(memoryKey, bitmap)
            bitmap
        } finally {
            lock.unlock()
        }
    } } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private suspend fun pageIcon(url: String): String? = try {
        metadata(url).iconUrl
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private fun fetchBitmap(url: String): Bitmap? = try {
        if (URI(url).path.orEmpty().endsWith(".svg", ignoreCase = true)) null else {
            val response = HttpFetch.get(url, 64 * 1024)
            if (response.contentType.contains("svg", ignoreCase = true)) null else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(response.bytes, 0, response.bytes.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) null else {
                    var sample = 1
                    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 128) sample *= 2
                    BitmapFactory.decodeByteArray(response.bytes, 0, response.bytes.size,
                        BitmapFactory.Options().apply { inSampleSize = sample })
                }
            }
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private fun isHttp(url: String): Boolean = WebUrl.isValid(url)

    private fun sha1(text: String) = MessageDigest.getInstance("SHA-1")
        .digest(text.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun unescape(text: String) = text.replace("&amp;", "&").replace("&lt;", "<")
        .replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
}
