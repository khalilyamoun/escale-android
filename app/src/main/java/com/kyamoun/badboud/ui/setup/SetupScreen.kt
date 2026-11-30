package com.kyamoun.badboud.ui.setup

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.ui.theme.TextAction
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.automation.*
import com.kyamoun.badboud.ui.components.*
import kotlinx.coroutines.launch
import com.kyamoun.badboud.ui.health.HealthScreen
import com.kyamoun.badboud.ui.settings.*

@Composable
fun SetupScreen(services: AppServices, config: Config, step: Int, onStep: (Int) -> Unit,
                onFinish: () -> Unit, onConfig: ((Config) -> Config) -> Unit,
                onAddService: () -> Unit, onImport: () -> Unit, onFlame: () -> Unit,
                results: Map<String,HealthResult>, refreshing: Boolean, onRefresh: () -> Unit,
                onSaveCheck: (HealthCheck) -> Unit, onDeleteCheck: (String) -> Unit,
                busy: Boolean, onTestConnect: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        val stepHelp = when (step) {
            0 -> R.string.help_setup_vpn
            1 -> R.string.help_setup_services
            2 -> R.string.help_setup_health
            else -> R.string.help_setup_automation
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            SettingDescription(stringResource(stepHelp), Modifier.widthIn(max = 720.dp).fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp))
        }
        Box(Modifier.weight(1f)) {
            when(step) {
                0 -> FormColumn {
                    Image(painterResource(R.drawable.ic_badboud), stringResource(R.string.app_name), Modifier.size(56.dp),
                        colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary))
                    Section(stringResource(R.string.setup_vpn_question)) {
                        ProviderPanel(services,config.vpn) { change -> onConfig { it.copy(vpn = change(it.vpn)) } }
                        if (config.vpn.required && config.vpn.provider != VpnProviderId.None)
                            TextAction(enabled = !busy, onClick = onTestConnect) { Text(stringResource(R.string.test_connection)) }
                    }
                }
                1 -> FormColumn {
                    Section(stringResource(R.string.services)) {
                        ActionRow(stringResource(R.string.add_service), onAddService)
                        ActionRow(stringResource(R.string.import_flame), onFlame)
                        ActionRow(stringResource(R.string.import_json), onImport)
                    }
                    HorizontalDivider()
                    Section(stringResource(R.string.appearance)) {
                        AppearancePanel(config.appearance) { change -> onConfig { it.copy(appearance = change(it.appearance)) } }
                    }
                    Section(stringResource(R.string.preview)) { AppearancePreview(services, config) }
                }
                2 -> HealthScreen(config.checks,results,config.services.firstOrNull { it.url.isNotBlank() }?.url,refreshing,onRefresh,onSaveCheck,onDeleteCheck) { id, index ->
                    services.scope.launch {
                        services.configStore.reorder { it.copy(checks = moveItem(it.checks, id, index, HealthCheck::id)) }
                    }
                }
                else -> FormColumn {
                    Section(stringResource(R.string.automation)) {
                        if (config.vpn.required && config.vpn.provider != VpnProviderId.None)
                            AutomationPanel(services, config.automation, showScheduleExample = true) { change ->
                                onConfig { it.copy(automation = change(it.automation)) }
                            }
                        else Text(stringResource(R.string.vpn_not_configured),color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (step > 0) TextAction(onClick = { onStep(step - 1) }) { Text(stringResource(R.string.back)) }
            Spacer(Modifier.weight(1f))
            val next = { if (step < 3) onStep(step + 1) else onFinish() }
            TextAction(onClick = next) { Text(stringResource(R.string.skip)) }
            Button(onClick = next, shape = MaterialTheme.shapes.small) {
                Text(stringResource(if (step < 3) R.string.next else R.string.finish))
            }
        }
    }
}
