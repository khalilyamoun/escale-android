package com.kyamoun.badboud.automation

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.kyamoun.badboud.MainActivity
import com.kyamoun.badboud.R
import com.kyamoun.badboud.appServices
import com.kyamoun.badboud.domain.VpnProviderId
import com.kyamoun.badboud.vpn.VpnResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class VpnTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        watching?.cancel()
        watching = scope.launch {
            appServices.vpnMonitor.state.collect { network ->
                qsTile?.apply {
                    label = getString(R.string.app_name)
                    val config = appServices.configStore.config.value.vpn
                    val enabled = config.required && config.provider != VpnProviderId.None
                    state = if (!enabled) Tile.STATE_UNAVAILABLE
                        else if (network.vpnActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                    if (Build.VERSION.SDK_INT >= 29) subtitle = getString(
                        if (network.vpnActive) R.string.tile_vpn_on else R.string.tile_vpn_off,
                    )
                    updateTile()
                }
            }
        }
    }

    override fun onClick() {
        super.onClick()
        unlockAndRun {
            scope.launch {
                val config = appServices.configStore.config.value.vpn
                if (!config.required || config.provider == VpnProviderId.None) return@launch
                val on = !appServices.vpnMonitor.state.value.vpnActive
                val result = if (on) appServices.automation.quickTimer(30, foreground = true)
                    else appServices.automation.setVpn(false, "Quick Settings", foreground = true)
                when (result) {
                    is VpnResult.NeedsUser -> launchCollapsed(result.intent)
                    is VpnResult.Failed -> launchCollapsed(
                        Intent(this@VpnTileService, MainActivity::class.java)
                            .putExtra("open_automation", true),
                    )
                    VpnResult.Sent -> Unit
                }
            }
        }
    }

    private fun launchCollapsed(intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 903, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        } catch (_: Exception) {
            appServices.notifications.guided(VpnResult.NeedsUser(intent, getString(R.string.vpn_action_needed)))
        }
    }

    override fun onStopListening() { watching?.cancel(); super.onStopListening() }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
