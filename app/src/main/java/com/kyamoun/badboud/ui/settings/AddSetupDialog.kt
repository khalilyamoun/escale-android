package com.kyamoun.badboud.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.*
import com.kyamoun.badboud.ui.theme.TextAction
import kotlinx.coroutines.launch

private enum class StartFrom(val label: Int) {
    Empty(R.string.setup_empty), Copy(R.string.setup_copy_existing), File(R.string.setup_export_file)
}

@Composable
internal fun AddSetupDialog(services: AppServices, config: Config, onDismiss: () -> Unit,
                            initialSourceId: String? = null) {
    val document = rememberBackupDocument()
    var start by rememberSaveable { mutableStateOf(if (initialSourceId == null) StartFrom.Empty else StartFrom.Copy) }
    var localId by rememberSaveable { mutableStateOf(initialSourceId ?: config.activeSetupId) }
    var fileId by rememberSaveable(document.uri) { mutableStateOf<String?>(null) }
    val backup = document.config
    val source = when (start) {
        StartFrom.Empty -> null
        StartFrom.Copy -> config.setups.find { it.id == localId }
        StartFrom.File -> backup?.let { it.setups.find { item -> item.id == fileId } ?: it.activeSetup }
    }
    var typedName by rememberSaveable { mutableStateOf<String?>(null) }
    val name = typedName ?: source?.let { config.nextSetupName(it.name) }.orEmpty()
    val taken = name.isNotBlank() && !config.isSetupNameAvailable(name)
    var encodedVpn by rememberSaveable(start, localId, document.uri, fileId) { mutableStateOf<String?>(null) }
    val vpn = encodedVpn?.let { ConfigCodec.json.decodeFromString(VpnConfig.serializer(), it) } ?: source?.vpn ?: VpnConfig()
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    FormDialog(onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(if (initialSourceId == null) R.string.setup_add else R.string.setup_duplicate)) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (initialSourceId == null) {
                ChoiceField(stringResource(R.string.setup_start_from), StartFrom.entries, start, { stringResource(it.label) },
                    { start = it })
                if (start == StartFrom.Copy) {
                    ChoiceField(stringResource(R.string.setup_label), config.setups, source ?: config.activeSetup,
                        { it.name }, { localId = it.id })
                }
                if (start == StartFrom.File) {
                    ActionRow(stringResource(R.string.setup_choose_file), document.choose)
                    if (document.loading) LoadingLine()
                    document.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                    if (backup != null && source != null) {
                        if (backup.setups.size > 1) ChoiceField(stringResource(R.string.setup_label), backup.setups,
                            source, { it.name }, { fileId = it.id })
                        SettingDescription(stringResource(R.string.setup_import_summary, source.name, setupSummary(services, source)))
                        DetailGrid(listOf(DetailValue(R.string.health_checks, source.checks.size.toString())))
                    }
                }
            }
            OutlinedTextField(name, { typedName = it }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.setup_name)) }, singleLine = true,
                isError = taken, supportingText = if (taken) ({ Text(stringResource(R.string.setup_name_taken)) }) else null,
                colors = fieldColors())
            SetupVpnChoice(services, vpn) { encodedVpn = ConfigCodec.json.encodeToString(VpnConfig.serializer(), it) }
            if (config.setups.size >= MAX_SETUPS) SettingDescription(stringResource(R.string.setup_limit))
            if (failed) Text(stringResource(R.string.save_failed), color = MaterialTheme.colorScheme.error)
        } }, confirmButton = {
            TextAction(enabled = !saving && name.isNotBlank() && !taken && config.setups.size < MAX_SETUPS &&
                (start == StartFrom.Empty || source != null), onClick = {
                if (saving) return@TextAction
                val chosenName = name.trim()
                val mode = start
                val fromId = source?.id
                saving = true
                failed = false
                scope.launch {
                    runCatching { services.configStore.update { current ->
                        when (mode) {
                            StartFrom.Empty -> current.addSetup(chosenName, vpn)
                            StartFrom.Copy -> current.addSetup(chosenName, vpn, current.setups.first { it.id == fromId })
                            StartFrom.File -> {
                                val file = checkNotNull(backup)
                                val item = file.setups.first { it.id == fromId }
                                current.addAsNewSetup(file.copy(activeSetupId = item.id, setups = listOf(item)), chosenName, vpn)
                            }
                        }
                    } }.fold({ onDismiss() }, { saving = false; failed = true })
                }
            }) { Text(stringResource(R.string.setup_add_action)) }
        }, dismissButton = { TextAction(onClick = onDismiss, enabled = !saving) { Text(stringResource(R.string.cancel)) } })
}

@Composable
private fun SetupVpnChoice(services: AppServices, vpn: VpnConfig, onChange: (VpnConfig) -> Unit) {
    var choosingApp by rememberSaveable { mutableStateOf(false) }
    val provider = if (vpn.required) vpn.provider else VpnProviderId.None
    ChoiceField(stringResource(R.string.vpn), VpnProviderId.entries, provider, { setupProviderLabel(services, it) }, { id ->
        if (id != provider) onChange(vpn.copy(required = id != VpnProviderId.None, provider = id,
            tunnelName = null, customPackage = null))
    })
    if (provider == VpnProviderId.WireGuard || provider == VpnProviderId.OpenVpnAndroid)
        OutlinedTextField(vpn.tunnelName.orEmpty(), { onChange(vpn.copy(tunnelName = it.ifBlank { null })) },
            Modifier.fillMaxWidth(), singleLine = true, colors = fieldColors(), label = {
                Text(stringResource(if (provider == VpnProviderId.WireGuard) R.string.tunnel_name else R.string.profile_name))
            })
    if (provider == VpnProviderId.Other) {
        ActionRow(vpn.customPackage ?: stringResource(R.string.choose_vpn_app)) { choosingApp = true }
        if (choosingApp) AppPickerDialog(true, { onChange(vpn.copy(customPackage = it)); choosingApp = false }, { choosingApp = false })
    }
}
