package com.kyamoun.badboud.data

import android.util.AtomicFile
import java.io.File
import java.io.IOException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Small private histories, read and written by their owner's I/O dispatcher. */
internal class HistoryFile<T>(file: File, private val serializer: KSerializer<T>) {
    private val disk = AtomicFile(file)
    private val json = Json { ignoreUnknownKeys = true }
    fun exists() = disk.baseFile.exists() || File(disk.baseFile.path + ".bak").exists()
    fun delete() = disk.delete()

    fun read(default: T): T = try {
        json.decodeFromString(serializer, disk.readFully().toString(Charsets.UTF_8))
    } catch (_: IOException) { default } catch (_: SerializationException) { default }

    fun write(value: T) {
        val bytes = json.encodeToString(serializer, value).toByteArray(Charsets.UTF_8)
        val stream = disk.startWrite()
        try {
            stream.write(bytes)
            disk.finishWrite(stream)
        } catch (failure: Exception) {
            disk.failWrite(stream)
            throw failure
        }
    }
}
