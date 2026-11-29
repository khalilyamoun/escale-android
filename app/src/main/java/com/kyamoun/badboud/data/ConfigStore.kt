package com.kyamoun.badboud.data

import android.content.Context
import com.kyamoun.badboud.domain.Config
import com.kyamoun.badboud.domain.ConfigCodec
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var scheduledWrite: Job? = null
    private var pendingOrder = false
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    private val _config = MutableStateFlow(read())
    val config: StateFlow<Config> = _config.asStateFlow()

    private fun read(): Config {
        if (!file.exists()) return Config()
        return try {
            ConfigCodec.decode(file.readText())
        } catch (failure: Exception) {
            _error.value = failure.message ?: "Invalid configuration"
            val directory = file.parentFile
            var time = System.currentTimeMillis()
            var bad = File(directory, "config.corrupt-$time.json")
            while (bad.exists()) bad = File(directory, "config.corrupt-${++time}.json")
            if (!file.renameTo(bad)) {
                runCatching { file.copyTo(bad); file.delete() }
            }
            Config()
        }
    }

    suspend fun update(transform: (Config) -> Config) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val next = transform(_config.value)
            if (next != _config.value || pendingOrder || _error.value != null) persist(next)
        }
    }

    suspend fun replace(config: Config) = update { config }

    /** Publish each slot change at once. Only the final snapshot in a burst needs a disk write. */
    suspend fun reorder(move: (Config) -> Config) = mutex.withLock {
        val next = move(_config.value)
        if (next == _config.value) return@withLock
        _config.value = next
        pendingOrder = true
        scheduledWrite?.cancel()
        scheduledWrite = writer.launch {
            delay(120)
            flushOrder()
        }
    }

    suspend fun awaitWrites() = mutex.withLock {
        if (pendingOrder) withContext(Dispatchers.IO) { persist(_config.value) }
    }

    suspend fun flushOrder() {
        try {
            awaitWrites()
        } catch (failure: java.io.IOException) {
            _error.value = failure.message ?: "Could not save order"
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: IllegalStateException) {
            _error.value = failure.message ?: "Could not save order"
        }
    }

    private fun persist(config: Config) {
        // encode validates the same model and references as import.
        val encoded = ConfigCodec.encode(config)
        val temporary = File(file.parentFile, "config.json.tmp")
        try {
            FileOutputStream(temporary).use { stream ->
                stream.write(encoded.toByteArray(Charsets.UTF_8))
                stream.fd.sync()
            }
            check(temporary.renameTo(file)) { "Could not replace config.json" }
            pendingOrder = false
            _config.value = config
            _error.value = null
        } finally {
            temporary.delete()
        }
    }
}
