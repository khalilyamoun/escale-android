package com.kyamoun.badboud.data

import android.content.Context
import com.kyamoun.badboud.domain.AppLock
import com.kyamoun.badboud.domain.Config
import com.kyamoun.badboud.domain.ConfigCodec
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One canonical document; readers never observe half a write. */
class ConfigStore internal constructor(private val file: File) {
    constructor(context: Context) : this(File(context.filesDir, "config.json"))
    private val mutex = Mutex()
    private var pendingOrder = false
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    private val _recoveryRequired = MutableStateFlow(false)
    val recoveryRequired = _recoveryRequired.asStateFlow()
    private val _config = MutableStateFlow(read() ?: run {
        _recoveryRequired.value = true
        Config(security = AppLock(enabled = true))
    })
    val config: StateFlow<Config> = _config.asStateFlow()

    private fun read(): Config? {
        _error.value = null
        return try {
            val text = try {
                Files.readAllBytes(file.toPath()).toString(Charsets.UTF_8)
            } catch (_: NoSuchFileException) {
                return Config.newInstall().also(::writeDocument)
            }
            val decoded = try {
                ConfigCodec.decodeWithMigration(text)
            } catch (invalid: IllegalArgumentException) {
                archiveInvalidFile()
                _error.value = invalid.message ?: "Invalid configuration"
                return Config.newInstall()
            }
            if (decoded.migrated) writeDocument(decoded.config)
            decoded.config
        } catch (failure: IOException) {
            _error.value = failure.message
            null
        } catch (failure: SecurityException) {
            _error.value = failure.message
            null
        }
    }

    private fun archiveInvalidFile() {
        var time = System.currentTimeMillis()
        while (true) {
            val archive = File(file.parentFile, "config.corrupt-${time++}.json")
            try {
                Files.move(file.toPath(), archive.toPath())
                return
            } catch (_: FileAlreadyExistsException) {
                // Keep an existing archive if two recoveries share a timestamp.
            }
        }
    }

    suspend fun retryLoad() = mutex.withLock {
        if (!_recoveryRequired.value) return@withLock
        val recovered = withContext(Dispatchers.IO) { read() } ?: return@withLock
        _config.value = recovered
        _recoveryRequired.value = false
    }

    private fun requireAvailable() = check(!_recoveryRequired.value) { "Configuration is unavailable" }

    suspend fun update(transform: (Config) -> Config) = mutex.withLock {
        requireAvailable()
        withContext(Dispatchers.IO) {
            val next = transform(_config.value)
            if (next != _config.value || pendingOrder || _error.value != null) persist(next)
        }
    }

    /** A delayed action from either dashboard must still belong to the displayed setup. */
    suspend fun updateActive(setupId: String, transform: (Config) -> Config) = update { current ->
        if (current.activeSetupId == setupId) transform(current) else current
    }

    suspend fun reorderActive(setupId: String, transform: (Config) -> Config) = reorder { current ->
        if (current.activeSetupId == setupId) transform(current) else current
    }

    suspend fun replace(config: Config) = update { config }

    /** The UI previews slot changes locally and submits one atomic write on release. */
    suspend fun reorder(move: (Config) -> Config) = mutex.withLock {
        if (_recoveryRequired.value) return@withLock
        val next = move(_config.value)
        if (next == _config.value) return@withLock
        _config.value = next
        pendingOrder = true
        trySavingOrder()
    }

    suspend fun awaitWrites() = mutex.withLock { requireAvailable(); savePendingOrder() }

    suspend fun flushOrder() = mutex.withLock { trySavingOrder() }

    private suspend fun savePendingOrder() {
        if (pendingOrder) withContext(Dispatchers.IO) { persist(_config.value) }
    }

    private suspend fun trySavingOrder() {
        try {
            savePendingOrder()
        } catch (failure: java.io.IOException) {
            _error.value = failure.message ?: "Could not save order"
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (failure: IllegalStateException) {
            _error.value = failure.message ?: "Could not save order"
        }
    }

    private fun persist(config: Config) {
        writeDocument(config)
        pendingOrder = false
        _config.value = config
        _error.value = null
    }

    private fun writeDocument(config: Config) {
        // encode validates the same model and references as import.
        val encoded = ConfigCodec.encode(config)
        val temporary = File(file.parentFile, "config.json.tmp")
        try {
            FileOutputStream(temporary).use { stream ->
                stream.write(encoded.toByteArray(Charsets.UTF_8))
                stream.fd.sync()
            }
            if (!temporary.renameTo(file)) throw IOException("Could not replace config.json")
        } finally {
            temporary.delete()
        }
    }
}
