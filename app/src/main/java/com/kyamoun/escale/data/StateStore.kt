package com.kyamoun.escale.data

import android.content.Context
import com.kyamoun.escale.domain.WidgetVpnNotice
import com.kyamoun.escale.domain.HOME_SETUP_ID
import com.kyamoun.escale.domain.AppVisit
import com.kyamoun.escale.domain.LeaveCycle
import com.kyamoun.escale.domain.Setup
import com.kyamoun.escale.domain.UNKNOWN_VPN_HANDLE
import com.kyamoun.escale.domain.VpnConfig
import com.kyamoun.escale.domain.VpnProviderId
import com.kyamoun.escale.domain.sameTunnelAs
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
    val setupName: String? = null,
)

/** A dispatched command, or its guided fallback awaiting a connection. */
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
    val initialHandle: Long? = UNKNOWN_VPN_HANDLE,
    val guided: Boolean = false,
    val fromLeave: Boolean = false,
    val setupId: String = HOME_SETUP_ID,
    val foreground: Boolean = false,
    val setupName: String? = null,
    val leaveDelaySeconds: Int? = null,
    val leaveConfirmed: Boolean = false,
    val fromWidget: Boolean = false,
) {
    val guidedTimer: Boolean get() = guided && timerMinutes != null
}

@Serializable
data class RuntimeState(
    val ownerSetupId: String? = HOME_SETUP_ID,
    val ownerVpn: VpnConfig? = null,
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
    val verifiedVpn: VpnConfig? = null,
    val verifiedHandle: Long? = null,
    val verifiedPackageUid: Int? = null,
    val leaveCycle: LeaveCycle? = null,
    // Activity restarts the idle timer. An explicit 30-minute snooze still protects a later departure.
    val leaveHoldUntil: Long? = null,
    val widgetVpnNotice: WidgetVpnNotice? = null,
    val lastWidgetTapAt: Long? = null,
    /** An app service opened from Escale; departures do not start the leave timer while it holds. */
    val appVisit: AppVisit? = null,
) {
    val leaveProtectedUntil: Long? get() = keepUntil ?: leaveHoldUntil

    fun snoozeIdle(now: Long, afterLeaveEnabled: Boolean): RuntimeState {
        val until = now + 30 * 60_000L
        return copy(lastActivity = now, pendingPrompt = false, lastPromptAt = null, keepUntil = until,
            leaveHoldUntil = until.takeIf { afterLeaveEnabled }, leaveCycle = leaveCycle?.copy(promptAt = null))
    }

    /** Replacing or adopting a live network retires every deadline belonging to the old session. */
    fun forVpnSession(owner: Setup?, handle: Long?, now: Long, bytes: Long): RuntimeState = RuntimeState(
        ownerSetupId = owner?.id, ownerVpn = owner?.vpn, vpnNetworkHandle = handle,
        vpnSessionStart = now.takeIf { handle != null }, lastActivity = now,
        trafficAt = now, trafficBytes = bytes, clockOffset = clockOffset, bootCount = bootCount,
        logs = logs, setupComplete = setupComplete, lastWidgetTapAt = lastWidgetTapAt,
    )

    fun verified(vpn: VpnConfig, handle: Long?, ownerUid: Int?): Boolean =
        vpn.required && handle != null && verifiedHandle == handle && verifiedVpn?.sameTunnelAs(vpn) == true &&
            (ownerUid == null || ownerUid == verifiedPackageUid || (vpn.provider == VpnProviderId.Other && vpn.customPackage == null))
}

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
    private val failed = MutableStateFlow(false)
    val writeFailed: StateFlow<Boolean> = failed

    suspend fun update(transform: (RuntimeState) -> RuntimeState) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val next = transform(mutable.value)
            if (next == mutable.value) return@withLock
            // commit keeps a receiver's completed action durable before goAsync finishes.
            if (!preferences.edit().putString("state", json.encodeToString(next)).commit()) {
                failed.value = true
                throw AutomationStorageException()
            }
            failed.value = false
            mutable.value = next
        }
    }

    suspend fun log(trigger: String, action: String, result: String, latencyMs: Long = 0, setupName: String? = null) {
        update { previous ->
            previous.copy(logs = (listOf(AutomationEvent(
                System.currentTimeMillis(), trigger, action, result, latencyMs, setupName,
            )) + previous.logs).take(50))
        }
    }
}

internal class AutomationStorageException : IllegalStateException("Could not save automation state")
