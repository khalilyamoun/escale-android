package com.kyamoun.badboud.data

import android.content.Context
import com.kyamoun.badboud.domain.Config
import com.kyamoun.badboud.domain.ConfigCodec
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One canonical document; readers never observe half a write. */
class ConfigStore(context: Context) {
    private val file = File(context.filesDir, "config.json")
    private val mutex = Mutex()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    private val _config = MutableStateFlow(read())
    val config: StateFlow<Config> = _config.asStateFlow()

    private fun read(): Config {
        if (!file.exists()) return Config()
        return try {
            ConfigCodec.decode(file.readText())
        } catch (failure: Exception) {
            // Keep the original document available for recovery/export.
            _error.value = failure.message ?: "Invalid configuration"
            runCatching { file.copyTo(File(file.parentFile, "config.recovery.json"), overwrite = false) }
            Config()
        }
    }

    suspend fun update(transform: (Config) -> Config) = mutex.withLock {
        persist(transform(_config.value))
    }

    suspend fun replace(config: Config) = mutex.withLock { persist(config) }

    /** A connect action must see provider edits already queued by its text field. */
    suspend fun awaitWrites() = mutex.withLock { }

    private suspend fun persist(config: Config) = withContext(Dispatchers.IO) {
        // Round-trip also applies the same validation used for imported files.
        val encoded = ConfigCodec.encode(config)
        val validated = ConfigCodec.decode(encoded)
        val temporary = File(file.parentFile, "config.json.tmp")
        try {
            FileOutputStream(temporary).use { stream ->
                stream.write(ConfigCodec.encode(validated).toByteArray(Charsets.UTF_8))
                stream.fd.sync()
            }
            check(temporary.renameTo(file)) { "Could not replace config.json" }
            _config.value = validated
            _error.value = null
        } finally {
            temporary.delete()
        }
    }
}
