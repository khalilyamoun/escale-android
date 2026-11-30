package com.kyamoun.badboud.ui.setup

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.ColorFilter
import com.kyamoun.badboud.ui.theme.LocalTheme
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
    val setupId = config.activeSetupId
    var firstName by rememberSaveable(setupId) { mutableStateOf(config.activeSetup.name) }
    val nameTaken = firstName.isNotBlank() && !config.isSetupNameAvailable(firstName, setupId)
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when(step) {
                0 -> FormColumn {
                    Image(painterResource(R.drawable.ic_badboud), stringResource(R.string.app_name), Modifier.size(56.dp),
                        colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary))
                    Section(stringResource(R.string.setup_first_title)) {
                        SettingDescription(stringResource(R.string.setup_first_definition))
                        SettingDescription(stringResource(R.string.setup_first_examples))
                        SettingDescription(stringResource(R.string.setup_first_optional))
                    }
                    OutlinedTextField(value = firstName, onValueChange = { firstName = it }, modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.setup_name)) }, singleLine = true, colors = fieldColors(),
                        isError = nameTaken,
                        supportingText = if (nameTaken) ({ Text(stringResource(R.string.setup_name_taken)) }) else null)
                }
                1 -> FormColumn {
                    Section(stringResource(R.string.setup_vpn_question)) {
                        SettingDescription(stringResource(R.string.help_setup_vpn))
                        ProviderPanel(services,config.vpn) { change -> onConfig { current ->
                            current.editSetup(setupId) { it.copy(vpn = change(it.vpn)) }
                        } }
                        if (config.vpn.required && config.vpn.provider != VpnProviderId.None)
                            TextAction(enabled = !busy, onClick = onTestConnect) { Text(stringResource(R.string.test_connection)) }
                    }
                }
                2 -> FormColumn {
                    Section(stringResource(R.string.services)) {
                        SettingDescription(stringResource(R.string.help_setup_services))
                        ActionRow(stringResource(R.string.add_service), onAddService)
                        ActionRow(stringResource(R.string.import_flame), onFlame)
                        ActionRow(stringResource(R.string.import_json), onImport)
                    }
                    Section(stringResource(R.string.appearance)) {
                        AppearancePanel(config.appearance) { change -> onConfig { it.copy(appearance = change(it.appearance)) } }
                    }
                    AppearancePreview(services, config)
                }
                3 -> HealthScreen(config.checks,results,config.services.firstOrNull { it.url.isNotBlank() }?.url,refreshing,onRefresh,onSaveCheck,onDeleteCheck,
                    introduction = stringResource(R.string.help_setup_health)) { id, index ->
                    services.scope.launch {
                        services.configStore.reorderActive(setupId) { current -> current.editSetup(setupId) {
                            it.copy(checks = moveItem(it.checks, id, index, HealthCheck::id))
                        } }
                    }
                }
                else -> FormColumn {
                    Section(stringResource(R.string.automation)) {
                        SettingDescription(stringResource(R.string.help_setup_automation))
                        if (config.vpn.required && config.vpn.provider != VpnProviderId.None)
                            AutomationPanel(services, config.automation, showScheduleExample = true) { change ->
                                onConfig { current -> current.editSetup(setupId) { it.copy(automation = change(it.automation)) } }
                            }
                        else EmptyState(stringResource(R.string.vpn_not_configured))
                    }
                }
            }
        }
        HorizontalDivider()
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            fun advance() { if (step < 4) onStep(step + 1) else onFinish() }
            SetupNavigation(step, { onStep(step - 1) }, ::advance,
                enabled = step != 0 || (firstName.isNotBlank() && !nameTaken)) {
                if (step == 0 && firstName.trim() != config.activeSetup.name) {
                    val name = firstName.trim()
                    onConfig { it.renameSetup(setupId, name) }
                }
                advance()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SetupNavigation(step: Int, back: () -> Unit, skip: () -> Unit, enabled: Boolean, next: () -> Unit) {
    FlowRow(Modifier.widthIn(max = 720.dp).fillMaxWidth()
        .padding(horizontal = if (LocalTheme.current.compact) 16.dp else 20.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
        if (step > 0) TextAction(onClick = back) { Text(stringResource(R.string.back)) }
        TextAction(onClick = skip) { Text(stringResource(R.string.skip)) }
        Button(onClick = next, enabled = enabled, shape = MaterialTheme.shapes.small) {
            Text(stringResource(if (step < 4) R.string.next else R.string.finish))
        }
    }
}
