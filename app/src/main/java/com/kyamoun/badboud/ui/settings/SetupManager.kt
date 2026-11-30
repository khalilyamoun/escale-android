package com.kyamoun.badboud.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.*
import com.kyamoun.badboud.ui.theme.TextAction
import kotlinx.coroutines.launch

@Composable
internal fun SetupManager(services: AppServices, config: Config, report: (String) -> Unit) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var copying by rememberSaveable { mutableStateOf<String?>(null) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val failed = stringResource(R.string.save_failed)
    val scope = rememberCoroutineScope()
    fun save(transform: (Config) -> Config) {
        scope.launch {
            runCatching { services.configStore.update(transform) }.onFailure { report(failed) }
        }
    }
    fun move(id: String, offset: Int) = save { current ->
        val index = current.setups.indexOfFirst { it.id == id }
        current.copy(setups = moveItem(current.setups, id, index + offset, Setup::id))
    }
    FormColumn {
        Column {
            config.setups.forEachIndexed { index, setup ->
                key(setup.id) {
                    val active = config.activeSetupId == setup.id
                    var menu by remember { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).selectable(selected = active) {
                            if (!active) save { it.copy(activeSetupId = setup.id) }
                        }.heightIn(min = 56.dp).padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(setup.name, style = MaterialTheme.typography.bodyLarge)
                                SettingDescription(setupSummary(services, setup))
                            }
                            if (active) LineIcon(LineGlyph.Check)
                        }
                        Box {
                            IconButton(onClick = { menu = true }) {
                                LineIcon(LineGlyph.More, description = stringResource(R.string.setup_actions, setup.name))
                            }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.theme_rename)) },
                                    onClick = { menu = false; renaming = setup.id })
                                DropdownMenuItem(text = { Text(stringResource(R.string.theme_duplicate)) },
                                    enabled = config.setups.size < MAX_SETUPS, onClick = { menu = false; copying = setup.id })
                                DropdownMenuItem(text = { Text(stringResource(R.string.order_up)) }, enabled = index > 0,
                                    onClick = { menu = false; move(setup.id, -1) })
                                DropdownMenuItem(text = { Text(stringResource(R.string.order_down)) }, enabled = index < config.setups.lastIndex,
                                    onClick = { menu = false; move(setup.id, 1) })
                                DropdownMenuItem(text = { Text(stringResource(R.string.delete)) },
                                    enabled = config.setups.size > 1, onClick = { menu = false; deleting = setup.id })
                            }
                        }
                    }
                    if (index < config.setups.lastIndex) HorizontalDivider()
                }
            }
        }
        if (config.setups.size < MAX_SETUPS) ActionRow(stringResource(R.string.setup_add)) { adding = true }
        else SettingDescription(stringResource(R.string.setup_limit))
    }
    LaunchedEffect(config.setups) {
        if (copying != null && config.setups.none { it.id == copying }) copying = null
        if (renaming != null && config.setups.none { it.id == renaming }) renaming = null
        if (config.setups.size == 1 || config.setups.none { it.id == deleting }) deleting = null
    }
    if (adding || copying != null) AddSetupDialog(services, config, { adding = false; copying = null }, copying)
    config.setups.find { it.id == renaming }?.let { item ->
        var name by rememberSaveable(item.id) { mutableStateOf(item.name) }
        val taken = name.isNotBlank() && !config.isSetupNameAvailable(name, item.id)
        FormDialog(onDismissRequest = { renaming = null }, title = { Text(stringResource(R.string.setup_rename)) },
            text = { OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.setup_name)) }, isError = taken, colors = fieldColors(),
                supportingText = if (taken) ({ Text(stringResource(R.string.setup_name_taken)) }) else null) },
            confirmButton = { TextAction(enabled = !taken && name.isNotBlank(), onClick = {
                val newName = name.trim()
                save { it.renameSetup(item.id, newName) }
                renaming = null
            }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextAction(onClick = { renaming = null }) { Text(stringResource(R.string.cancel)) } })
    }
    config.setups.find { it.id == deleting }?.let { item ->
        FormDialog(onDismissRequest = { deleting = null }, title = { Text(stringResource(R.string.setup_delete_question, item.name)) },
            text = { Text(stringResource(R.string.setup_delete_detail)) },
            confirmButton = { TextAction(enabled = config.setups.size > 1, onClick = {
                save { it.deleteSetup(item.id) }
                deleting = null
            }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextAction(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } })
    }
}
