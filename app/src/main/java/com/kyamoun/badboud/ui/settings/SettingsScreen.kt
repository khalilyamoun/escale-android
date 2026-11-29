package com.kyamoun.badboud.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.*
import com.kyamoun.badboud.ui.home.ServiceEntry
import java.util.UUID

@Composable
fun SettingsScreen(config: Config, version: String, onAppearance: ((Appearance) -> Appearance) -> Unit,
                   onGroups: ((List<Group>) -> List<Group>) -> Unit, onExport: () -> Unit, onImport: () -> Unit,
                   onFlame: () -> Unit, onSource: () -> Unit, deviceSecure: Boolean, lockEnabled: Boolean,
                   lockAfterMinutes: Int, onLockChange: (Boolean) -> Unit, onLockDelayChange: (Int) -> Unit) {
    FormColumn {
        Section(stringResource(R.string.appearance)) { AppearancePanel(config.appearance,onAppearance) }
        HorizontalDivider()
        Section(stringResource(R.string.groups)) { GroupManager(config.groups,onGroups) }
        HorizontalDivider()
        Section(stringResource(R.string.security_section)) {
            ToggleRow(stringResource(R.string.app_lock_label), lockEnabled, onLockChange,
                detail = if (deviceSecure) null else stringResource(R.string.secure_screen_required), enabled = deviceSecure)
            if (lockEnabled) ChoiceField(stringResource(R.string.lock_after_label), listOf(0,1,5,15), lockAfterMinutes,
                { if (it == 0) stringResource(R.string.lock_immediately) else stringResource(R.string.timer_minutes, it) },
                onLockDelayChange)
            LocalNetworkAccess()
        }
        HorizontalDivider()
        Section(stringResource(R.string.backup)) {
            ActionRow(stringResource(R.string.export_json), onExport)
            ActionRow(stringResource(R.string.import_json), onImport)
            ActionRow(stringResource(R.string.import_flame), onFlame)
        }
        HorizontalDivider()
        Section(stringResource(R.string.about)) {
            Text(stringResource(R.string.version, version), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            ActionRow(stringResource(R.string.source_code), onSource)
        }
    }
}

@Composable
fun AppearancePanel(appearance: Appearance, onChange: ((Appearance) -> Appearance) -> Unit) {
    ChoiceField(stringResource(R.string.theme),ThemeId.entries.toList(),appearance.theme,
        { themeLabel(it) }, { theme -> onChange { it.copy(theme = theme) } })
    ChoiceField(stringResource(R.string.layout),Layout.entries.toList(),appearance.layout,
        { layoutLabel(it) }, { layout -> onChange { it.copy(layout = layout) } })
    if (appearance.layout == Layout.Grid) ChoiceField(stringResource(R.string.columns),listOf(2,3,4,5),
        appearance.columns,{ it.toString() },{ columns -> onChange { it.copy(columns = columns) } })
    ToggleRow(stringResource(R.string.show_groups),appearance.showGroups,{ show -> onChange { it.copy(showGroups = show) } })
    ChoiceField(stringResource(R.string.icons),IconStyle.entries.toList(),appearance.iconStyle,
        { if (it == IconStyle.Favicon) stringResource(R.string.favicon) else stringResource(R.string.monogram) },
        { style -> onChange { it.copy(iconStyle = style) } })
}

@Composable
fun AppearancePreview(services: AppServices, config: Config) {
    val appearance = config.appearance
    val samples = config.services.isEmpty()
    val entries = if (!samples) config.services else listOf(
        Service("photos", stringResource(R.string.preview_photos), "https://photos.home.arpa"),
        Service("files", stringResource(R.string.preview_files), "https://files.home.arpa"),
        Service("metrics", stringResource(R.string.preview_metrics), "https://metrics.home.arpa")
    )
    val style = if (samples) appearance.copy(iconStyle = IconStyle.Monogram) else appearance
    if (appearance.layout == Layout.Grid) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(appearance.columns) { index ->
                Box(Modifier.weight(1f)) {
                    entries.getOrNull(index)?.let { ServiceEntry(services, it, style, null, false) }
                }
            }
        }
    } else Column {
        entries.take(2).forEach {
            ServiceEntry(services, it, style, null, false)
            HorizontalDivider()
        }
    }
}

@Composable
private fun GroupManager(groups: List<Group>, onChange: ((List<Group>) -> List<Group>) -> Unit) {
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = groups.firstOrNull { it.id == selectedId }
    var adding by rememberSaveable { mutableStateOf(false) }
    groups.forEachIndexed { index, group ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(group.name, Modifier.weight(1f).clickable { selectedId = group.id }.padding(vertical = 12.dp),
                maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            TextButton(enabled = index > 0, onClick = {
                onChange { current ->
                    val from = current.indexOfFirst { it.id == group.id }
                    if (from <= 0) current else current.toMutableList().apply { add(from - 1, removeAt(from)) }
                }
            }) { Text(stringResource(R.string.move_up)) }
            TextButton(onClick = { onChange { current -> current.filterNot { it.id == group.id } } }) {
                Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    ActionRow(stringResource(R.string.add_group)) { adding = true }
    if (adding || selected != null) {
        var name by rememberSaveable(selected?.id) { mutableStateOf(selected?.name.orEmpty()) }
        AlertDialog(onDismissRequest = { adding = false; selectedId = null },
            title = { Text(stringResource(R.string.group)) },
            text = { OutlinedTextField(name,{ name = it },label = { Text(stringResource(R.string.name)) },singleLine = true) },
            confirmButton = { TextButton(enabled = name.isNotBlank(),onClick = {
                val insert = selected == null
                val group = Group(selected?.id ?: UUID.randomUUID().toString(),name.trim())
                onChange { current -> if (insert) current + group else current.map { if (it.id == group.id) group else it } }
                adding = false
                selectedId = null
            }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(onClick = { adding = false; selectedId = null }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
private fun themeLabel(theme: ThemeId): String = stringResource(when(theme) {
    ThemeId.Graphite -> R.string.graphite; ThemeId.Paper -> R.string.paper; ThemeId.Ink -> R.string.ink
    ThemeId.Slate -> R.string.slate; ThemeId.Sand -> R.string.sand; ThemeId.System -> R.string.system
})

@Composable
private fun layoutLabel(layout: Layout): String = stringResource(when(layout) {
    Layout.Grid -> R.string.grid; Layout.List -> R.string.list; Layout.Compact -> R.string.compact
})
