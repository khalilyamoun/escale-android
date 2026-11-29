package com.kyamoun.badboud.ui.service

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.ui.theme.TextAction
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.*
import com.kyamoun.badboud.ui.home.ServiceIcon
import com.kyamoun.badboud.ui.settings.LocalNetworkAccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.util.UUID

fun validWebUrl(text: String): Boolean = WebUrl.isValid(text.trim())

@Composable
fun ServiceEditor(services: AppServices, config: Config, original: Service?, sharedUrl: String?,
                  onSave: (Service, Group?) -> Unit, onDelete: (() -> Unit)? = null) {
    val draftId = rememberSaveable { original?.id ?: UUID.randomUUID().toString() }
    val newGroupId = rememberSaveable { UUID.randomUUID().toString() }
    var manualName by rememberSaveable { mutableStateOf(original != null) }
    var name by rememberSaveable { mutableStateOf(original?.name.orEmpty()) }
    var url by rememberSaveable { mutableStateOf(original?.url ?: sharedUrl.orEmpty()) }
    var groupId by rememberSaveable { mutableStateOf(original?.groupId) }
    var newGroup by rememberSaveable { mutableStateOf("") }
    var needsVpn by rememberSaveable { mutableStateOf(original?.needsVpn ?: true) }
    var probeEnabled by rememberSaveable { mutableStateOf(original?.probeEnabled ?: true) }
    var notes by rememberSaveable { mutableStateOf(original?.notes.orEmpty()) }
    var checkId by rememberSaveable { mutableStateOf(original?.checkId) }
    var appPackage by rememberSaveable { mutableStateOf(original?.appPackage.orEmpty()) }
    var iconUrl by rememberSaveable { mutableStateOf(original?.iconUrl.orEmpty()) }
    var picker by rememberSaveable { mutableStateOf(false) }
    var touched by rememberSaveable { mutableStateOf(false) }
    var previewUrl by remember { mutableStateOf<String?>(null) }
    var permissionRevision by remember { mutableIntStateOf(0) }
    val previewOverride by produceState<String?>(null, iconUrl) {
        if (validWebUrl(iconUrl)) {
            delay(700)
            value = iconUrl.trim()
        } else value = null
    }
    LaunchedEffect(url, permissionRevision) {
        previewUrl = null
        if (!manualName) name = ""
        if (validWebUrl(url)) {
            delay(700)
            val address = url.trim()
            previewUrl = address
            if (!manualName) {
                val metadata = try {
                    services.faviconCache.metadata(address)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                if (!manualName) name = metadata?.title.orEmpty()
            }
        }
    }
    FormColumn {
        OutlinedTextField(url, { url = it; touched = true }, label = { Text(stringResource(R.string.url)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = MaterialTheme.typography.bodySmall.fontFamily),
            isError = touched && url.isNotBlank() && !validWebUrl(url), modifier = Modifier.fillMaxWidth())
        if (validWebUrl(url)) LocalNetworkAccess { permissionRevision++ }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            previewUrl?.let { address ->
                ServiceIcon(services, Service(draftId, name, address, iconUrl = previewOverride),
                    config.appearance.iconStyle, permissionRevision)
            }
            OutlinedTextField(name, { name = it; manualName = true }, label = { Text(stringResource(R.string.name)) },
                singleLine = true, modifier = Modifier.weight(1f))
        }
        HorizontalDivider()
        Column {
            ChoiceField(stringResource(R.string.group), listOf<String?>(null) + config.groups.map { it.id } + newGroupId,
                groupId, { id -> if (id == newGroupId) stringResource(R.string.new_group)
                    else config.groups.find { it.id == id }?.name ?: stringResource(R.string.none) }, { groupId = it })
            if (groupId == newGroupId) OutlinedTextField(newGroup, { newGroup = it },
                label = { Text(stringResource(R.string.new_group)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            ToggleRow(stringResource(R.string.needs_vpn), needsVpn, { needsVpn = it },
                detail = stringResource(R.string.help_service_vpn))
            ToggleRow(stringResource(R.string.q_measure), probeEnabled, { probeEnabled = it },
                detail = stringResource(R.string.help_service_probe))
            ChoiceField(stringResource(R.string.health_check), listOf<String?>(null) + config.checks.map { it.id },
                checkId, { id -> config.checks.find { it.id == id }?.name ?: stringResource(R.string.none) },
                { checkId = it }, detail = stringResource(R.string.help_linked_check))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(appPackage, { appPackage = it }, label = { Text(stringResource(R.string.android_package)) },
                supportingText = { SettingDescription(stringResource(R.string.help_service_package)) },
                singleLine = true, modifier = Modifier.weight(1f))
            TextAction(onClick = { picker = true }) { Text(stringResource(R.string.choose)) }
        }
        OutlinedTextField(iconUrl, { iconUrl = it }, label = { Text(stringResource(R.string.icon_url)) },
            supportingText = { SettingDescription(stringResource(R.string.help_service_icon)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), singleLine = true,
            isError = iconUrl.isNotBlank() && !validWebUrl(iconUrl), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.service_notes)) },
            supportingText = { SettingDescription(stringResource(R.string.notes_hint)) }, minLines = 2, maxLines = 4,
            modifier = Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (onDelete != null) TextAction(onClick = onDelete) {
                Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.weight(1f))
            Button(enabled = name.isNotBlank() && validWebUrl(url) && (iconUrl.isBlank() || validWebUrl(iconUrl))
                && (groupId != newGroupId || newGroup.isNotBlank()), shape = MaterialTheme.shapes.small,
                onClick = {
                    val group = if (groupId == newGroupId) config.groups.firstOrNull { it.name.equals(newGroup.trim(), true) }
                        ?: Group(newGroupId, newGroup.trim()) else null
                    onSave(Service(draftId, name.trim(), url.trim(), group?.id ?: groupId,
                        iconUrl.trim().ifBlank { null }, appPackage.trim().ifBlank { null }, checkId, needsVpn, probeEnabled,
                        notes = notes.trim(), probeCertificate = original?.probeCertificate?.takeIf { it.matches(url.trim()) }), group)
                }) { Text(stringResource(R.string.save)) }
        }
    }
    if (picker) AppPickerDialog(false, { appPackage = it.orEmpty(); picker = false }, { picker = false })
}
