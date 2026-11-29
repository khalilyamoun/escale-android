package com.kyamoun.badboud.data

import android.content.Context
import com.kyamoun.badboud.domain.VpnConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class AutomationEvent(
    val time: Long,
    val trigger: String,
    val action: String,
    val result: String,
    val latencyMs: Long = 0,
)

/** A direct command awaiting system confirmation. A short receiver can finish after dispatch. */
@Serializable
data class PendingChange(
    val vpn: VpnConfig,
    val on: Boolean,
    val trigger: String,
    val startedAt: Long,
    val verifyAt: Long,
    val alternate: Boolean = false,
    val timerMinutes: Int? = null,
    val idleMinutes: Int? = null,
)

@Serializable
data class RuntimeState(
    val lastActivity: Long = System.currentTimeMillis(),
    val vpnNetworkHandle: Long? = null,
    val vpnSessionStart: Long? = null,
    val turnedOnByUs: Boolean = false,
    val scheduledSession: Boolean = false,
    val quickOffAt: Long? = null,
    val pendingQuickMinutes: Int? = null,
    val pendingQuickUntil: Long? = null,
    val pendingChange: PendingChange? = null,
    val clockOffset: Long? = null,
    val bootCount: Int? = null,
    val pendingPrompt: Boolean = false,
    val lastPromptAt: Long? = null,
    val keepUntil: Long? = null,
    val trafficBytes: Long = -1,
    val trafficAt: Long = 0,
    val logs: List<AutomationEvent> = emptyList(),
    val setupComplete: Boolean = false,
)

/** Runtime state is separate from the portable config document. */
class StateStore(context: Context) {
    private val preferences = context.getSharedPreferences("runtime", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mutex = Mutex()
    private val mutable = MutableStateFlow(
        runCatching {
            preferences.getString("state", null)?.let { json.decodeFromString<RuntimeState>(it) }
        }.getOrNull() ?: RuntimeState(),
    )
    val state: StateFlow<RuntimeState> = mutable

    suspend fun update(transform: (RuntimeState) -> RuntimeState) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val next = transform(mutable.value)
            if (next == mutable.value) return@withLock
            // commit keeps a receiver's completed action durable before goAsync finishes.
            check(preferences.edit().putString("state", json.encodeToString(next)).commit()) {
                "Could not save automation state"
            }
            mutable.value = next
        }
    }

    suspend fun log(trigger: String, action: String, result: String, latencyMs: Long = 0) {
        update { previous ->
            previous.copy(logs = (listOf(AutomationEvent(
                System.currentTimeMillis(), trigger, action, result, latencyMs,
            )) + previous.logs).take(50))
        }
    }
}
