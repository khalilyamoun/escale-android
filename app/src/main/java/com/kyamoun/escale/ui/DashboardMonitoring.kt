package com.kyamoun.escale.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kyamoun.escale.AppServices
import com.kyamoun.escale.domain.Config
import com.kyamoun.escale.domain.StatusRules
import com.kyamoun.escale.domain.needsConfirmation
import com.kyamoun.escale.domain.probeStatus
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

private fun screenPower(context: Context) = callbackFlow {
    val power = context.getSystemService(PowerManager::class.java)
    val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) { trySend(power.isInteractive) }
    }
    ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_SCREEN_ON).apply {
        addAction(Intent.ACTION_SCREEN_OFF)
    }, ContextCompat.RECEIVER_NOT_EXPORTED)
    trySend(power.isInteractive)
    awaitClose { context.unregisterReceiver(receiver) }
}.distinctUntilChanged()

internal data class RefreshRequest(val single: String? = null)
internal class DashboardRefresh(private val events: MutableSharedFlow<RefreshRequest>) {
    fun all() { events.tryEmit(RefreshRequest()) }
    fun probe(id: String) { events.tryEmit(RefreshRequest(id)) }
}

@Composable
internal fun dashboardRefresh(services: AppServices, config: Config, visible: Boolean, home: Boolean): DashboardRefresh {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val setupId = config.activeSetupId
    val events = remember(setupId) { MutableSharedFlow<RefreshRequest>(extraBufferCapacity = 8) }
    val probes = remember(config.services) {
        config.services.filter { it.probeEnabled && it.url.isNotBlank() }.map { Triple(it.id,it.url,it.probeCertificate) }.toSet()
    }
    val checks = remember(config.checks) { config.checks.toSet() }
    LaunchedEffect(lifecycle, setupId, visible, home, checks, probes, config.connectionQuality.enabled) {
        if (!visible) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            screenPower(services.context).collectLatest { on ->
                if (on) coroutineScope {
                    fun refreshHealth() = launch {
                        if (services.configStore.config.value.activeSetupId == setupId) {
                            services.healthChecker.refresh(setupId, config.checks)
                        }
                    }
                    fun refreshProbes(ids: Set<String>? = null) = launch { if (home) services.probes.refresh(setupId, ids) }
                    refreshHealth()
                    refreshProbes()
                    if (home) {
                        launch { while (true) { delay(StatusRules.RECHECK_MS); refreshHealth(); refreshProbes() } }
                        // One failure is checked again soon, so a down mark is confirmed rather than a single blip.
                        launch {
                            services.probes.history.map { history ->
                                val setup = services.configStore.config.value.setups.find { it.id == setupId }
                                val now = System.currentTimeMillis()
                                setup?.services.orEmpty().filter { service ->
                                    val samples = history[setupId]?.get(service.id)?.takeIf { it.url == service.url }?.samples.orEmpty()
                                    service.url.isNotBlank() && needsConfirmation(probeStatus(samples, setup!!.connectionQuality, now, service.probeEnabled))
                                }.map { it.id }.toSet()
                            }.distinctUntilChanged().collectLatest { ids ->
                                if (ids.isNotEmpty()) { delay(StatusRules.CONFIRM_MS); refreshProbes(ids) }
                            }
                        }
                    }
                    // Recheck when this setup's own VPN connects or drops, not when another app's VPN changes.
                    launch { services.automation.vpnUp.map { setupId in it }.distinctUntilChanged().drop(1).collectLatest {
                        delay(StatusRules.SETTLE_MS)
                        refreshHealth()
                        refreshProbes()
                    } }
                    events.collect { event ->
                        if (event.single == null) { refreshHealth(); refreshProbes() }
                        else refreshProbes(setOf(event.single))
                    }
                }
            }
        }
    }
    return remember(events) { DashboardRefresh(events) }
}
