package com.kyamoun.badboud.ui.automation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.ConfigCodec
import com.kyamoun.badboud.widget.WidgetVpnCommand
import com.kyamoun.badboud.domain.VpnProviderId
import com.kyamoun.badboud.vpn.VpnResult
import com.kyamoun.badboud.vpn.needsTunnelPermission
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Retains one user command through rotation. Activity launchers and callbacks stay with the current UI. */
internal class ForegroundVpnRequests(private val saved: SavedStateHandle) : ViewModel() {
    data class Command(val on: Boolean, val minutes: Int?, val trigger: String = "", val setupId: String? = null,
                       val widget: WidgetVpnCommand? = null)

    sealed interface Step {
        data object Idle : Step
        data object Working : Step
        data class TunnelPermission(val command: Command, val launched: Boolean) : Step
        data class Finished(val result: VpnResult, val setupId: String?) : Step
    }

    private var canNotify = false
    private var services: AppServices? = null
    var step by mutableStateOf<Step>(saved.get<Boolean>("vpnOn")?.let {
        Step.TunnelPermission(Command(it, saved.get<Int>("vpnMinutes"), saved.get<String>("vpnTrigger").orEmpty(), saved.get<String>("vpnSetupId"),
            saved.get<String>("vpnWidget")?.let { json -> ConfigCodec.json.decodeFromString<WidgetVpnCommand>(json) }),
            saved.get<Boolean>("tunnelAsked") == true)
    } ?: Step.Idle)
        private set

    fun request(app: AppServices, input: Command) {
        if (step != Step.Idle) return
        val command = input.copy(setupId = input.setupId ?: app.configStore.config.value.activeSetupId)
        services = app
        step = Step.Working
        viewModelScope.launch {
            try {
                app.configStore.awaitWrites()
                if (app.configStore.config.value.setups.find { it.id == command.setupId }?.vpn?.provider == VpnProviderId.WireGuard && needsTunnelPermission(app.context)) {
                    saved["vpnOn"] = command.on
                    saved["vpnMinutes"] = command.minutes
                    saved["vpnTrigger"] = command.trigger
                    saved["vpnSetupId"] = command.setupId
                    saved["vpnWidget"] = command.widget?.let { ConfigCodec.json.encodeToString(WidgetVpnCommand.serializer(), it) }
                    saved["tunnelAsked"] = false
                    step = Step.TunnelPermission(command, false)
                } else dispatch(app, command)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                finish(VpnResult.Failed(failure.message ?: app.context.getString(R.string.save_failed)), command.setupId)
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
        saved.remove<String>("vpnSetupId")
        saved.remove<String>("vpnWidget")
        saved.remove<Boolean>("tunnelAsked")
        services = app
        step = Step.Working
        // A denied or unavailable permission takes the provider's guided path.
        viewModelScope.launch { dispatch(app, waiting.command) }
    }

    private suspend fun dispatch(app: AppServices, command: Command) {
        val result = try {
            val id = command.setupId ?: app.configStore.config.value.activeSetupId
            val trigger = command.trigger.ifEmpty { app.context.getString(R.string.setup_trigger_manual) }
            if (command.widget != null) app.automation.requestWidgetVpn(command.widget, foreground = true)
            else if (command.minutes == null) app.automation.setVpn(command.on, trigger, foreground = true, setupId = id)
            else app.automation.quickTimer(command.minutes, foreground = true, setupId = id, trigger = trigger)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            VpnResult.Failed(failure.message ?: app.context.getString(R.string.vpn_action_failed))
        }
        finish(result, command.setupId)
    }

    private fun finish(result: VpnResult, setupId: String?) {
        step = Step.Finished(result, setupId)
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
