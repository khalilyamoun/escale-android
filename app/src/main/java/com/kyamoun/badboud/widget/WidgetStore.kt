package com.kyamoun.badboud.widget

import android.content.Context
import com.kyamoun.badboud.domain.ConfigCodec
import com.kyamoun.badboud.domain.WidgetBinding
import kotlinx.serialization.SerializationException

/** Widget IDs belong to the launcher installation and stay outside configuration exports. */
internal class WidgetStore(context: Context) {
    private val prefs = context.getSharedPreferences("widget_bindings", Context.MODE_PRIVATE)

    fun get(id: Int): WidgetBinding? {
        val json = prefs.getString(id.toString(), null) ?: return null
        return try {
            ConfigCodec.json.decodeFromString(WidgetBinding.serializer(), json)
        } catch (_: SerializationException) {
            null
        }
    }

    /** Configuration must reach disk before Android receives RESULT_OK. Call on IO. */
    fun put(id: Int, binding: WidgetBinding, onlyIfAbsent: Boolean = false): Boolean = synchronized(writeLock) {
        if (onlyIfAbsent && prefs.contains(id.toString())) true else {
            val json = ConfigCodec.json.encodeToString(WidgetBinding.serializer(), binding)
            prefs.edit().putString(id.toString(), json).commit()
        }
    }

    fun remove(id: Int) = synchronized(writeLock) { prefs.edit().remove(id.toString()).apply() }

    fun remap(oldIds: IntArray, newIds: IntArray) = synchronized(writeLock) {
        val existing = prefs.all
        val pairs = oldIds.zip(newIds).filter { (old, _) -> existing[old.toString()] is String }
        val edit = prefs.edit()
        for ((old, _) in pairs) edit.remove(old.toString())
        for ((old, new) in pairs) edit.putString(new.toString(), existing[old.toString()] as String)
        edit.apply()
    }

    private companion object { val writeLock = Any() }
}
