package com.kyamoun.badboud.widget

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.ProcessAuthentication
import com.kyamoun.badboud.ui.automation.ForegroundVpnRequests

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
