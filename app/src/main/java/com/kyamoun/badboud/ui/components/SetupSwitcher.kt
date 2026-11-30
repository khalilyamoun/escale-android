package com.kyamoun.badboud.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*

@Composable
internal fun setupProviderLabel(services: AppServices, provider: VpnProviderId): String = when (provider) {
    VpnProviderId.None -> stringResource(R.string.setup_no_vpn)
    VpnProviderId.Other -> stringResource(R.string.setup_other_vpn)
    else -> services.vpnRegistry.get(provider).displayName
}

@Composable
internal fun setupSummary(services: AppServices, setup: Setup): String {
    val provider = if (setup.vpn.required) setup.vpn.provider else VpnProviderId.None
    val count = setup.services.size
    return pluralStringResource(R.plurals.setup_summary, count, setupProviderLabel(services, provider), count)
}

@Composable
internal fun SetupSwitcher(services: AppServices, config: Config, onSelect: (String) -> Unit,
                           onAdd: () -> Unit, onManage: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.setup_switch)) { open = true }
            .semantics { heading() }.heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(config.activeSetup.name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            LineIcon(LineGlyph.Expand, Modifier.size(16.dp))
        }
        DropdownMenu(open, { open = false }) {
            config.setups.forEach { setup ->
                val active = setup.id == config.activeSetupId
                DropdownMenuItem(text = {
                    Column {
                        Text(setup.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        SettingDescription(setupSummary(services, setup))
                    }
                }, modifier = Modifier.semantics { selected = active },
                    trailingIcon = if (active) ({ LineIcon(LineGlyph.Check) }) else null,
                    onClick = { open = false; if (!active) onSelect(setup.id) })
            }
            HorizontalDivider()
            DropdownMenuItem(text = { Text(stringResource(R.string.setup_add_action)) },
                enabled = config.setups.size < MAX_SETUPS, onClick = { open = false; onAdd() })
            DropdownMenuItem(text = { Text(stringResource(R.string.setup_manage_action)) },
                onClick = { open = false; onManage() })
        }
    }
}
