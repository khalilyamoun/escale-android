package com.kyamoun.badboud.automation

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.kyamoun.badboud.DashboardActivity
import com.kyamoun.badboud.ProcessAuthentication
import com.kyamoun.badboud.R
import com.kyamoun.badboud.awaitAppServices
import com.kyamoun.badboud.domain.VpnProviderId
import com.kyamoun.badboud.vpn.VpnResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class VpnTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching: Job? = null
    private var toggling: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        watching?.cancel()
        watching = scope.launch {
            val services = awaitAppServices()
            combine(services.automation.selectedConnection, services.configStore.config) { connected, config ->
                val vpn = config.vpn
                config.activeSetup.name to when {
                    !vpn.required || vpn.provider == VpnProviderId.None -> Tile.STATE_UNAVAILABLE
                    connected -> Tile.STATE_ACTIVE
                    else -> Tile.STATE_INACTIVE
                }
            }.collect { (name, value) ->
                qsTile?.apply {
                    val action = getString(when (value) {
                        Tile.STATE_ACTIVE -> R.string.vpn_turn_off
                        Tile.STATE_INACTIVE -> R.string.keep_on_30_min
                        else -> R.string.setup_no_vpn
                    })
                    val nameAndAction = getString(R.string.vpn_tile_action, name, action)
                    label = if (Build.VERSION.SDK_INT >= 29) name else nameAndAction
                    state = value
                    contentDescription = nameAndAction
                    if (Build.VERSION.SDK_INT >= 29) subtitle = action
                    updateTile()
                }
            }
        }
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun { toggle() } else toggle()
    }

    private fun toggle() {
        if (toggling?.isActive == true) return
        toggling = scope.launch {
            val services = awaitAppServices()
            val config = services.configStore.config.value
            val vpn = config.vpn
            if (!vpn.required || vpn.provider == VpnProviderId.None) return@launch
            val connect = !services.automation.isSelectedVpnInUse()
            if (ProcessAuthentication.needsUnlock(config.security)) {
                val gate = Intent().setClassName(this@VpnTileService, "${packageName}.TileDashboard")
                    .putExtra(AlarmScheduler.EXTRA_SETUP_ID, config.activeSetupId)
                    .putExtra(TILE_CONNECT, connect).putExtra("open_automation", true)
                open(gate, services.notifications)
                return@launch
            }
            val result = if (!connect)
                services.automation.setVpn(false, getString(R.string.setup_trigger_tile), foreground = true, setupId = config.activeSetupId)
            else services.automation.quickTimer(30, foreground = true, setupId = config.activeSetupId,
                trigger = getString(R.string.setup_trigger_tile))
            val intent = when (result) {
                is VpnResult.NeedsUser -> result.intent
                is VpnResult.Failed -> Intent(this@VpnTileService, DashboardActivity::class.java)
                    .putExtra("open_automation", true)
                VpnResult.Sent -> return@launch
            }
            open(intent, services.notifications)
        }
    }

    private fun open(intent: Intent, notifications: NotificationHelper) {
        try {
            launchCollapsed(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: RuntimeException) {
            notifications.guided(VpnResult.NeedsUser(intent, getString(R.string.vpn_action_needed)))
        }
    }

    private fun launchCollapsed(intent: Intent) {
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 903, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        } else launchLegacy(intent)
    }

    // The PendingIntent overload first exists on API 34. Lint flags the guarded legacy call too.
    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun launchLegacy(intent: Intent) = startActivityAndCollapse(intent)

    override fun onStopListening() { watching?.cancel(); super.onStopListening() }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    internal companion object {
        const val TILE_CONNECT = "tile_connect"
    }
}
