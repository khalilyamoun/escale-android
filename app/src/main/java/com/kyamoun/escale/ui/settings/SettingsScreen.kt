package com.kyamoun.escale.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyamoun.escale.ui.theme.LocalTheme
import com.kyamoun.escale.ui.theme.TextAction
import com.kyamoun.escale.R
import com.kyamoun.escale.domain.*
import com.kyamoun.escale.ui.components.*
import java.util.UUID

@Composable
fun SettingsScreen(config: Config, version: String, onAppearance: ((Appearance) -> Appearance) -> Unit,
                   onGroups: ((List<Group>) -> List<Group>) -> Unit, onExport: () -> Unit, onImport: () -> Unit,
                   onFlame: () -> Unit, onSource: () -> Unit, deviceSecure: Boolean, lockEnabled: Boolean,
                   lockAfterMinutes: Int, onLockChange: (Boolean) -> Unit, onLockDelayChange: (Int) -> Unit,
                   onAppearanceEditor: () -> Unit, onShare: () -> Unit,
                   onGroupReorder: (String, Int) -> Unit, onGroupUndo: (() -> Unit) -> Unit,
                   extraSettings: @Composable () -> Unit) {
    FormColumn {
        Section(stringResource(R.string.appearance)) {
            ActionRow(stringResource(R.string.theme), stringResource(R.string.settings_theme_help), onAppearanceEditor)
            ToggleRow(stringResource(R.string.show_groups), config.appearance.showGroups,
                { show -> onAppearance { it.copy(showGroups = show) } }, stringResource(R.string.help_show_groups))
            ToggleRow(stringResource(R.string.show_addresses), config.appearance.showAddresses,
                { show -> onAppearance { it.copy(showAddresses = show) } }, stringResource(R.string.help_show_addresses))
            ToggleRow(stringResource(R.string.show_suggestions),
                config.appearance.suggestionsShown(LocalTheme.current.theme),
                { show -> onAppearance { it.copy(showSuggestions = show) } }, stringResource(R.string.help_suggestions))
        }
        Section(stringResource(R.string.groups)) {
            SettingDescription(stringResource(R.string.help_manage_groups))
            if (config.groups.isEmpty()) EmptyState(stringResource(R.string.settings_no_groups))
            GroupManager(config.groups, onGroups, onGroupReorder, onGroupUndo)
        }
        Section(stringResource(R.string.security_section)) {
            ToggleRow(stringResource(R.string.app_lock_label), lockEnabled, onLockChange,
                detail = stringResource(if (deviceSecure) R.string.help_lock else R.string.secure_screen_required), enabled = deviceSecure)
            if (lockEnabled) ChoiceField(stringResource(R.string.lock_after_label), listOf(0,1,5,15), lockAfterMinutes,
                { if (it == 0) stringResource(R.string.lock_immediately) else stringResource(R.string.timer_minutes, it) },
                onLockDelayChange, detail = stringResource(R.string.help_lock_delay))
            LocalNetworkAccess()
        }
        Section(stringResource(R.string.settings_dashboard)) { extraSettings() }
        Section(stringResource(R.string.backup)) {
            ActionRow(stringResource(R.string.export_json), stringResource(R.string.theme_history_local), onExport)
            ActionRow(stringResource(R.string.theme_share_config), onShare)
            ActionRow(stringResource(R.string.import_json), stringResource(R.string.help_import_config), onImport)
            ActionRow(stringResource(R.string.import_flame), stringResource(R.string.help_import_flame), onFlame)
        }
        Section(stringResource(R.string.about)) {
            Text(stringResource(R.string.version, version), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            ActionRow(stringResource(R.string.source_code), onSource)
        }
    }
}

@Composable
private fun GroupManager(groups: List<Group>, onChange: ((List<Group>) -> List<Group>) -> Unit,
                         onReorder: (String, Int) -> Unit, onUndo: (() -> Unit) -> Unit) {
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = groups.firstOrNull { it.id == selectedId }
    var adding by rememberSaveable { mutableStateOf(false) }
    var ordering by rememberSaveable { mutableStateOf(false) }
    if (groups.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextAction(onClick = { ordering = !ordering }) { Text(stringResource(if (ordering) R.string.done else R.string.edit)) }
    }
    OrderedRows(groups, Group::id, Group::name, ordering, { ordering = it }, { selectedId = it.id }, onReorder,
        Modifier.fillMaxWidth().heightIn(max = 360.dp), onMoved = { id, original -> onUndo { onReorder(id, original) } }) { group ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(group.name, Modifier.weight(1f).padding(vertical = 12.dp),
                style = MaterialTheme.typography.bodyMedium)
            TextAction(onClick = { onChange { current -> current.filterNot { it.id == group.id } } }) {
                Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    ActionRow(stringResource(R.string.add_group)) { adding = true }
    if (adding || selected != null) {
        var name by rememberSaveable(selected?.id) { mutableStateOf(selected?.name.orEmpty()) }
        FormDialog(onDismissRequest = { adding = false; selectedId = null },
            title = { Text(stringResource(if (selected == null) R.string.add_group else R.string.settings_rename_group)) },
            text = { OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.name)) },singleLine = true,
                colors = fieldColors()) },
            confirmButton = { TextAction(enabled = name.isNotBlank(),onClick = {
                val insert = selected == null
                val group = Group(selected?.id ?: UUID.randomUUID().toString(),name.trim())
                onChange { current -> if (insert) current + group else current.map { if (it.id == group.id) group else it } }
                adding = false
                selectedId = null
            }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextAction(onClick = { adding = false; selectedId = null }) { Text(stringResource(R.string.cancel)) } })
    }
}
