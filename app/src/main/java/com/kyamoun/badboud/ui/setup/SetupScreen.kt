package com.kyamoun.badboud.ui.setup

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.automation.*
import com.kyamoun.badboud.ui.components.*
import com.kyamoun.badboud.ui.health.HealthScreen
import com.kyamoun.badboud.ui.settings.*

@Composable
fun SetupScreen(services: AppServices, config: Config, step: Int, onStep: (Int) -> Unit,
                onFinish: () -> Unit, onConfig: ((Config) -> Config) -> Unit,
                onAddService: () -> Unit, onImport: () -> Unit, onFlame: () -> Unit,
                results: Map<String,HealthResult>, refreshing: Boolean, onRefresh: () -> Unit,
                onSaveCheck: (HealthCheck) -> Unit, onDeleteCheck: (String) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        LinearProgressIndicator(progress = { (step + 1) / 4f },modifier = Modifier.fillMaxWidth())
        Box(Modifier.weight(1f)) {
            when(step) {
                0 -> FormColumn {
                    Text(stringResource(R.string.setup_vpn_question),style = MaterialTheme.typography.titleLarge)
                    ProviderPanel(services,config.vpn,{ value -> onConfig { it.copy(vpn = value) } })
                }
                1 -> FormColumn {
                    Text(stringResource(R.string.services),style = MaterialTheme.typography.titleLarge)
                    Text(stringResource(R.string.service_count,config.services.size),style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = onAddService,modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_service)) }
                    OutlinedButton(onClick = onFlame,modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.import_flame)) }
                    OutlinedButton(onClick = onImport,modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.import_json)) }
                    HorizontalDivider()
                    AppearancePanel(config.appearance,{ value -> onConfig { it.copy(appearance = value) } })
                    AppearancePreview(config.appearance)
                }
                2 -> HealthScreen(config.checks,results,config.services.firstOrNull()?.url,refreshing,onRefresh,onSaveCheck,onDeleteCheck)
                else -> FormColumn {
                    Text(stringResource(R.string.automation),style = MaterialTheme.typography.titleLarge)
                    if (config.vpn.required && config.vpn.provider != VpnProviderId.None)
                        AutomationPanel(services,config.automation,{ value -> onConfig { it.copy(automation = value) } })
                    else Text(stringResource(R.string.vpn_not_configured),color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().padding(16.dp),horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (step > 0) TextButton(onClick = { onStep(step - 1) }) { Text(stringResource(R.string.back)) }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { if (step < 3) onStep(step + 1) else onFinish() }) { Text(stringResource(R.string.skip)) }
            Button(onClick = { if (step < 3) onStep(step + 1) else onFinish() }) {
                Text(stringResource(if (step < 3) R.string.next else R.string.finish))
            }
        }
    }
}
