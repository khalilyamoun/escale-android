package com.kyamoun.badboud.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.*

@Composable
fun SettingsScreen(config: Config, version: String, onAppearance: (Appearance) -> Unit,
                   onGroups: (List<Group>) -> Unit, onExport: () -> Unit, onImport: () -> Unit,
                   onFlame: () -> Unit, onSource: () -> Unit) {
    FormColumn {
        Section(stringResource(R.string.appearance)) { AppearancePanel(config.appearance,onAppearance) }
        HorizontalDivider()
        Section(stringResource(R.string.groups)) { GroupManager(config.groups,onGroups) }
        HorizontalDivider()
        Section(stringResource(R.string.backup)) {
            OutlinedButton(onClick = onExport,modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.export_json)) }
            OutlinedButton(onClick = onImport,modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.import_json)) }
            OutlinedButton(onClick = onFlame,modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.import_flame)) }
        }
        HorizontalDivider()
        Section(stringResource(R.string.about)) {
            Text(stringResource(R.string.version,version),style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onSource) { Text(stringResource(R.string.source_code)) }
        }
    }
}

@Composable
fun AppearancePanel(appearance: Appearance, onChange: (Appearance) -> Unit) {
    ChoiceField(stringResource(R.string.theme),ThemeId.entries.toList(),appearance.theme,
        { themeLabel(it) }, { onChange(appearance.copy(theme = it)) })
    ChoiceField(stringResource(R.string.accent),Accent.entries.toList(),appearance.accent,
        { accentLabel(it) }, { onChange(appearance.copy(accent = it)) })
    ChoiceField(stringResource(R.string.layout),Layout.entries.toList(),appearance.layout,
        { layoutLabel(it) }, { onChange(appearance.copy(layout = it)) })
    if (appearance.layout == Layout.Grid) ChoiceField(stringResource(R.string.columns),listOf(2,3,4,5),
        appearance.columns,{ it.toString() },{ onChange(appearance.copy(columns = it)) })
    ToggleRow(stringResource(R.string.show_groups),appearance.showGroups,{ onChange(appearance.copy(showGroups = it)) })
    ChoiceField(stringResource(R.string.icons),IconStyle.entries.toList(),appearance.iconStyle,
        { if (it == IconStyle.Favicon) stringResource(R.string.favicon) else stringResource(R.string.monogram) },
        { onChange(appearance.copy(iconStyle = it)) })
}

@Composable
fun AppearancePreview(appearance: Appearance) {
    val labels = listOf(stringResource(R.string.preview_media),stringResource(R.string.preview_monitoring))
    val horizontal = appearance.layout == Layout.Grid
    Surface(tonalElevation = 2.dp, shape = MaterialTheme.shapes.medium) {
        if (horizontal) Row(Modifier.fillMaxWidth().padding(16.dp),horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            labels.forEach { label ->
                OutlinedCard(Modifier.weight(1f)) {
                    Column(Modifier.padding(16.dp),verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Surface(color = MaterialTheme.colorScheme.primary.copy(alpha = .14f),
                            shape = MaterialTheme.shapes.small) { Text(label.take(1),Modifier.padding(12.dp),
                            color = MaterialTheme.colorScheme.primary) }
                        Text(label,style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        } else Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement = Arrangement.spacedBy(12.dp)) {
            labels.forEach { Text(it,style = MaterialTheme.typography.titleSmall) }
        }
    }
}

@Composable
private fun GroupManager(groups: List<Group>, onChange: (List<Group>) -> Unit) {
    var selected by remember { mutableStateOf<Group?>(null) }
    var adding by remember { mutableStateOf(false) }
    groups.forEachIndexed { index, group ->
        Row(Modifier.fillMaxWidth(),verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            TextButton(onClick = { selected = group },modifier = Modifier.weight(1f)) { Text(group.name) }
            TextButton(enabled = index > 0,onClick = {
                val changed = groups.toMutableList()
                changed[index] = groups[index - 1]; changed[index - 1] = group; onChange(changed)
            }) { Text(stringResource(R.string.move_up)) }
            TextButton(onClick = { onChange(groups.filterNot { it.id == group.id }) }) {
                Text(stringResource(R.string.delete),color = MaterialTheme.colorScheme.error)
            }
        }
    }
    TextButton(onClick = { adding = true }) { Text(stringResource(R.string.add_group)) }
    if (adding || selected != null) {
        var name by remember(selected?.id) { mutableStateOf(selected?.name.orEmpty()) }
        AlertDialog(onDismissRequest = { adding = false; selected = null },
            title = { Text(stringResource(R.string.group)) },
            text = { OutlinedTextField(name,{ name = it },label = { Text(stringResource(R.string.name)) },singleLine = true) },
            confirmButton = { TextButton(enabled = name.isNotBlank(),onClick = {
                val group = Group(selected?.id ?: java.util.UUID.randomUUID().toString(),name.trim())
                onChange(if (selected == null) groups + group else groups.map { if (it.id == group.id) group else it })
                adding = false; selected = null
            }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton(onClick = { adding = false; selected = null }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
fun themeLabel(theme: ThemeId): String = stringResource(when(theme) {
    ThemeId.Graphite -> R.string.graphite; ThemeId.Paper -> R.string.paper; ThemeId.Ink -> R.string.ink
    ThemeId.Slate -> R.string.slate; ThemeId.Sand -> R.string.sand; ThemeId.System -> R.string.system
})

@Composable
fun accentLabel(accent: Accent): String = stringResource(when(accent) {
    Accent.Cobalt -> R.string.cobalt; Accent.Indigo -> R.string.indigo; Accent.Amber -> R.string.amber
    Accent.Rose -> R.string.rose; Accent.Graphite -> R.string.graphite
})

@Composable
fun layoutLabel(layout: Layout): String = stringResource(when(layout) {
    Layout.Grid -> R.string.grid; Layout.List -> R.string.list; Layout.Compact -> R.string.compact
})
