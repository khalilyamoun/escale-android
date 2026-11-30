package com.kyamoun.badboud.ui.automation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.Config
import com.kyamoun.badboud.domain.VpnConfig
import com.kyamoun.badboud.domain.VpnProviderId
import com.kyamoun.badboud.ui.components.*
import com.kyamoun.badboud.vpn.CONTROL_TUNNELS
import com.kyamoun.badboud.vpn.needsTunnelPermission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun VpnConnectionSection(services: AppServices, config: Config, vpnOn: Boolean, busy: Boolean,
                                  onChange: ((VpnConfig) -> VpnConfig) -> Unit, onToggle: (Boolean) -> Unit) {
    val vpn = config.vpn
    Section(stringResource(R.string.vpn_connection)) {
        VpnConnectionFields(services, vpn, onChange)
        if (vpn.required && vpn.provider != VpnProviderId.None) {
            val shared = config.setups.any {
                it.id != config.activeSetupId && it.vpn.required && it.vpn.provider == vpn.provider &&
                    (vpn.provider != VpnProviderId.Other || it.vpn.customPackage == vpn.customPackage)
            }
            if (shared) SettingDescription(stringResource(if (vpn.provider == VpnProviderId.Tailscale)
                R.string.shared_tailscale_provider else R.string.shared_vpn_provider))
            Button(onClick = { onToggle(!vpnOn) }, enabled = !busy, shape = MaterialTheme.shapes.small) {
                Text(stringResource(if (vpnOn) R.string.vpn_turn_off else R.string.vpn_turn_on))
            }
        }
    }
}

@Composable
internal fun VpnConnectionFields(services: AppServices, vpn: VpnConfig,
                                 onChange: ((VpnConfig) -> VpnConfig) -> Unit) {
    val provider = if (vpn.required) vpn.provider else VpnProviderId.None
    val providers by produceState(VpnProviderId.entries.toList(), services) {
        value = withContext(Dispatchers.IO) {
            listOf(VpnProviderId.None) + services.vpnRegistry.all(services.context)
                .map { it.id }.filter { it != VpnProviderId.None }
        }
    }
    ChoiceField(stringResource(R.string.vpn_app), providers, provider, { setupProviderLabel(services, it) },
        { choice -> onChange { it.withProvider(choice) } }, detail = stringResource(R.string.vpn_app_help))
    if (provider == VpnProviderId.WireGuard || provider == VpnProviderId.OpenVpnAndroid) {
        var tunnel by rememberSaveable(provider) { mutableStateOf(vpn.tunnelName.orEmpty()) }
        var focused by remember { mutableStateOf(false) }
        LaunchedEffect(vpn.tunnelName, focused) { if (!focused) tunnel = vpn.tunnelName.orEmpty() }
        OutlinedTextField(tunnel, { text ->
            tunnel = text
            onChange { current ->
                if (current.required && current.provider == provider) current.copy(tunnelName = text.ifBlank { null }) else current
            }
        }, label = { Text(stringResource(if (provider == VpnProviderId.WireGuard) R.string.tunnel_name else R.string.profile_name)) },
            supportingText = { SettingDescription(stringResource(R.string.help_vpn_profile)) },
            singleLine = true, modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
            colors = fieldColors())
    }
    if (provider == VpnProviderId.WireGuard) WireGuardPermission()
    if (provider == VpnProviderId.Other) {
        var choosingApp by rememberSaveable { mutableStateOf(false) }
        ActionRow(stringResource(R.string.vpn_app_to_open), vpn.customPackage ?: stringResource(R.string.system_vpn_settings)) {
            choosingApp = true
        }
        if (choosingApp) AppPickerDialog(true, { selected ->
            onChange { current -> if (current.required && current.provider == provider) current.copy(customPackage = selected) else current }
            choosingApp = false
        }, { choosingApp = false })
    }
}

@Composable
private fun WireGuardPermission() {
    val context = LocalContext.current
    var revision by remember { mutableIntStateOf(0) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { revision++ }
    LifecycleResumeEffect(context) {
        revision++
        onPauseOrDispose {}
    }
    val needed by produceState(false, context, revision) { value = needsTunnelPermission(context) }
    if (needed) ActionRow(stringResource(R.string.allow_tunnel_control), stringResource(R.string.help_tunnel_permission)) {
        request.launch(CONTROL_TUNNELS)
    }
}
