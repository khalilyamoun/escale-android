package com.kyamoun.badboud.ui.service

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.*
import kotlinx.coroutines.delay
import java.util.UUID

fun validWebUrl(text: String): Boolean = WebUrl.isValid(text.trim())

@Composable
fun ServiceEditor(services: AppServices, config: Config, original: Service?, sharedUrl: String?,
                  onSave: (Service, Group?) -> Unit, onDelete: (() -> Unit)? = null) {
    var name by rememberSaveable(original?.id) { mutableStateOf(original?.name.orEmpty()) }
    var url by rememberSaveable(original?.id) { mutableStateOf(original?.url ?: sharedUrl.orEmpty()) }
    var groupId by rememberSaveable(original?.id) { mutableStateOf(original?.groupId) }
    var newGroup by rememberSaveable(original?.id) { mutableStateOf("") }
    var needsVpn by rememberSaveable(original?.id) { mutableStateOf(original?.needsVpn ?: true) }
    var checkId by rememberSaveable(original?.id) { mutableStateOf(original?.checkId) }
    var appPackage by rememberSaveable(original?.id) { mutableStateOf(original?.appPackage.orEmpty()) }
    var iconUrl by rememberSaveable(original?.id) { mutableStateOf(original?.iconUrl.orEmpty()) }
    var picker by remember { mutableStateOf(false) }
    var touched by rememberSaveable(original?.id) { mutableStateOf(false) }
    LaunchedEffect(url) {
        if (validWebUrl(url) && name.isBlank()) {
            delay(700)
            val metadata = runCatching { services.faviconCache.metadata(url.trim()) }.getOrNull()
            if (name.isBlank()) name = metadata?.title.orEmpty()
        }
    }
    FormColumn {
        OutlinedTextField(url, { url = it; touched = true }, label = { Text(stringResource(R.string.url)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), singleLine = true,
            isError = touched && !validWebUrl(url), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        ChoiceField(stringResource(R.string.group), listOf<String?>(null) + config.groups.map { it.id },
            groupId, { id -> config.groups.find { it.id == id }?.name ?: stringResource(R.string.none) },
            { groupId = it; newGroup = "" })
        OutlinedTextField(newGroup, { newGroup = it }, label = { Text(stringResource(R.string.new_group)) },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        ToggleRow(stringResource(R.string.needs_vpn), needsVpn, { needsVpn = it })
        ChoiceField(stringResource(R.string.health_check), listOf<String?>(null) + config.checks.map { it.id },
            checkId, { id -> config.checks.find { it.id == id }?.name ?: stringResource(R.string.none) },
            { checkId = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(appPackage, { appPackage = it }, label = { Text(stringResource(R.string.android_package)) },
                singleLine = true, modifier = Modifier.weight(1f))
            TextButton(onClick = { picker = true }, modifier = Modifier.align(androidx.compose.ui.Alignment.CenterVertically)) {
                Text(stringResource(R.string.choose))
            }
        }
        OutlinedTextField(iconUrl, { iconUrl = it }, label = { Text(stringResource(R.string.icon_url)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), singleLine = true,
            isError = iconUrl.isNotBlank() && !validWebUrl(iconUrl), modifier = Modifier.fillMaxWidth())
        Button(enabled = name.isNotBlank() && validWebUrl(url) && (iconUrl.isBlank() || validWebUrl(iconUrl)),
            onClick = {
                val group = newGroup.trim().takeIf { it.isNotEmpty() }?.let { label ->
                    config.groups.firstOrNull { it.name.equals(label,true) } ?: Group(UUID.randomUUID().toString(),label)
                }
                onSave(Service(original?.id ?: UUID.randomUUID().toString(),name.trim(),url.trim(),
                    group?.id ?: groupId,iconUrl.trim().ifBlank { null },appPackage.trim().ifBlank { null },
                    checkId,needsVpn),group)
            }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.save)) }
        if (onDelete != null) TextButton(onClick = onDelete) { Text(stringResource(R.string.delete),
            color = MaterialTheme.colorScheme.error) }
    }
    if (picker) AppPickerDialog(false, { appPackage = it.orEmpty(); picker = false }, { picker = false })
}
