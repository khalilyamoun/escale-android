package com.kyamoun.badboud.ui.automation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.VpnProviderId
import com.kyamoun.badboud.vpn.VpnResult
import com.kyamoun.badboud.vpn.needsTunnelPermission
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Retains one user command through rotation. Activity launchers and callbacks stay with the current UI. */
internal class ForegroundVpnRequests(private val saved: SavedStateHandle) : ViewModel() {
    data class Command(val on: Boolean, val minutes: Int?, val trigger: String = "Manual")

    sealed interface Step {
        data object Idle : Step
        data object Working : Step
        data class TunnelPermission(val command: Command, val launched: Boolean) : Step
        data class Finished(val result: VpnResult) : Step
    }

    private var canNotify = false
    private var services: AppServices? = null
    var step by mutableStateOf<Step>(saved.get<Boolean>("vpnOn")?.let {
        Step.TunnelPermission(Command(it, saved.get<Int>("vpnMinutes"), saved.get<String>("vpnTrigger") ?: "Manual"),
            saved.get<Boolean>("tunnelAsked") == true)
    } ?: Step.Idle)
        private set

    fun request(app: AppServices, command: Command) {
        if (step != Step.Idle) return
        services = app
        step = Step.Working
        viewModelScope.launch {
            try {
                app.configStore.awaitWrites()
                if (app.configStore.config.value.vpn.provider == VpnProviderId.WireGuard && needsTunnelPermission(app.context)) {
                    saved["vpnOn"] = command.on
                    saved["vpnMinutes"] = command.minutes
                    saved["vpnTrigger"] = command.trigger
                    saved["tunnelAsked"] = false
                    step = Step.TunnelPermission(command, false)
                } else dispatch(app, command)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                finish(VpnResult.Failed(failure.message ?: app.context.getString(R.string.save_failed)))
            }
        }
    }

    fun markPermissionLaunched(ready: Step.TunnelPermission): Boolean {
        if (step !== ready || ready.launched) return false
        saved["tunnelAsked"] = true
        step = ready.copy(launched = true)
        return true
    }

    fun permissionReturned(app: AppServices) {
        val waiting = step as? Step.TunnelPermission ?: return
        if (!waiting.launched) return
        saved.remove<Boolean>("vpnOn")
        saved.remove<Int>("vpnMinutes")
        saved.remove<String>("vpnTrigger")
        saved.remove<Boolean>("tunnelAsked")
        services = app
        step = Step.Working
        // A denied or unavailable permission takes the provider's guided path.
        viewModelScope.launch { dispatch(app, waiting.command) }
    }

    private suspend fun dispatch(app: AppServices, command: Command) {
        val result = try {
            if (command.minutes == null) app.automation.setVpn(command.on, command.trigger, foreground = true)
            else app.automation.quickTimer(command.minutes, foreground = true)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            VpnResult.Failed(failure.message ?: app.context.getString(R.string.vpn_action_failed))
        }
        finish(result)
    }

    private fun finish(result: VpnResult) {
        step = Step.Finished(result)
        notifyIfAway()
    }

    fun allowBackgroundNotification(allowed: Boolean) {
        canNotify = allowed
        notifyIfAway()
    }

    private fun notifyIfAway() {
        val finished = step as? Step.Finished ?: return
        val guide = finished.result as? VpnResult.NeedsUser ?: return
        if (canNotify && runCatching { services?.notifications?.guided(guide) }.getOrNull() == true) consume(finished)
        // With notifications unavailable, keep guidance for the next resumed, unlocked dashboard.
    }

    fun consume(finished: Step.Finished): Boolean {
        if (step !== finished) return false
        step = Step.Idle
        return true
    }
}
