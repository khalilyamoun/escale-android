package com.kyamoun.escale.widget

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kyamoun.escale.AppServices
import com.kyamoun.escale.ProcessAuthentication
import com.kyamoun.escale.ui.automation.ForegroundVpnRequests

/** The dashboard calls this behind its authentication and resumed-activity gates. */
@Composable
internal fun DispatchWidgetVpn(app: AppServices, command: WidgetVpnCommand, onConsumed: () -> Unit) {
    val requests: ForegroundVpnRequests = viewModel()
    LaunchedEffect(command) {
        val config = app.configStore.config.value
        if (ProcessAuthentication.needsUnlock(config.security) || config.activeSetupId != command.setupId) return@LaunchedEffect
        if (requests.step == ForegroundVpnRequests.Step.Idle && command.isBound(app.context, config)) {
            requests.request(app, ForegroundVpnRequests.Command(command.on, command.minutes,
                setupId = command.setupId, widget = command))
        }
        onConsumed()
    }
}
