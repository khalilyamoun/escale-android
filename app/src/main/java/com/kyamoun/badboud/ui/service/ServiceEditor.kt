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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
                  onSave: (Service, Group?) -> Unit, onDelete: (() -> Unit)? = null, onCancel: () -> Unit = {}) {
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
    var kind by rememberSaveable { mutableStateOf(original?.kind ?: ServiceKind.Link) }
    var appPackage by rememberSaveable { mutableStateOf(original?.appPackage) }
    var appUserSerial by rememberSaveable { mutableStateOf(original?.appUserSerial) }
    var iconUrl by rememberSaveable { mutableStateOf(original?.iconUrl.orEmpty()) }
    var picker by rememberSaveable { mutableStateOf(false) }
    var linkAppPicker by rememberSaveable { mutableStateOf(false) }
    var choosingKind by rememberSaveable { mutableStateOf(original == null && sharedUrl == null) }
    var touched by rememberSaveable { mutableStateOf(false) }
    var previewUrl by remember { mutableStateOf<String?>(null) }
    var permissionRevision by remember { mutableIntStateOf(0) }
    val isApp = kind == ServiceKind.App
    val appPreview = Service(draftId, name, kind = kind, appPackage = appPackage,
        appUserSerial = appUserSerial, needsVpn = needsVpn)
    val selected = if (isApp) {
        val inventory by services.launcherApps.inventory.collectAsStateWithLifecycle()
        inventory.appFor(appPreview)
    } else null

    if (picker) {
        ServiceAppPicker(services, draftId, onPick = { app ->
            if (choosingKind || name.isBlank() || !manualName || (isApp && name == selected?.label)) {
                name = app.name
                manualName = false
            }
            kind = ServiceKind.App
            appPackage = app.appPackage
            appUserSerial = app.appUserSerial
            choosingKind = false
            picker = false
        }, onDismiss = { picker = false })
    }
    if (choosingKind) {
        if (!picker) ChooseServiceKind({ choice ->
            if (choice == ServiceKind.App) picker = true else choosingKind = false
        }, onCancel)
        return
    }
    val previewOverride by produceState<String?>(null, iconUrl) {
        if (validWebUrl(iconUrl)) {
            delay(700)
            value = iconUrl.trim()
        } else value = null
    }
    LaunchedEffect(kind, url, permissionRevision) {
        previewUrl = null
        if (isApp) return@LaunchedEffect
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
        ChoiceField(stringResource(R.string.service_kind), ServiceKind.entries, kind,
            { choice -> stringResource(if (choice == ServiceKind.Link) R.string.service_kind_link else R.string.service_kind_app) },
            { choice ->
                if (choice == ServiceKind.App && !isApp) picker = true
                if (choice == ServiceKind.Link && isApp) {
                    kind = ServiceKind.Link
                    appPackage = null
                    appUserSerial = null
                    manualName = name.isNotBlank()
                }
            })
        if (isApp) {
            ActionRow(selected?.label ?: appPackage.orEmpty(), appPackage?.takeIf { selected != null }) { picker = true }
        }
        OutlinedTextField(url, { url = it; touched = true },
            label = { Text(stringResource(if (isApp) R.string.reachability_url else R.string.url)) },
            supportingText = if (isApp) {
                { SettingDescription(stringResource(R.string.reachability_url_help)) }
            } else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = MaterialTheme.typography.bodySmall.fontFamily),
            isError = touched && url.isNotBlank() && !validWebUrl(url), modifier = Modifier.fillMaxWidth())
        if (validWebUrl(url)) LocalNetworkAccess { permissionRevision++ }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (isApp) {
                ServiceIcon(services, appPreview, config.appearance.iconStyle, app = selected)
            } else previewUrl?.let { address ->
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
            if (!isApp || url.isNotBlank()) ToggleRow(stringResource(R.string.q_measure), probeEnabled, { probeEnabled = it },
                detail = stringResource(R.string.help_service_probe))
            ChoiceField(stringResource(R.string.health_check), listOf<String?>(null) + config.checks.map { it.id },
                checkId, { id -> config.checks.find { it.id == id }?.name ?: stringResource(R.string.none) },
                { checkId = it }, detail = stringResource(R.string.help_linked_check))
        }
        if (!isApp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(appPackage.orEmpty(), { appPackage = it }, label = { Text(stringResource(R.string.android_package)) },
                    supportingText = { SettingDescription(stringResource(R.string.help_service_package)) },
                    singleLine = true, modifier = Modifier.weight(1f))
                TextAction(onClick = { linkAppPicker = true }) { Text(stringResource(R.string.choose)) }
            }
        }
        if (!isApp) OutlinedTextField(iconUrl, { iconUrl = it }, label = { Text(stringResource(R.string.icon_url)) },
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
            Button(enabled = name.isNotBlank() && isValidServiceUrl(kind, url.trim())
                && (!isApp || isValidAppPackage(appPackage)) && (isApp || iconUrl.isBlank() || validWebUrl(iconUrl))
                && (groupId != newGroupId || newGroup.isNotBlank()), shape = MaterialTheme.shapes.small,
                onClick = {
                    val group = if (groupId == newGroupId) config.groups.firstOrNull { it.name.equals(newGroup.trim(), true) }
                        ?: Group(newGroupId, newGroup.trim()) else null
                    onSave(Service(draftId, name.trim(), url.trim(), group?.id ?: groupId,
                        iconUrl.trim().takeIf { !isApp && it.isNotEmpty() }, appPackage?.trim()?.ifBlank { null },
                        checkId, needsVpn, probeEnabled, kind = kind, appUserSerial = appUserSerial,
                        notes = notes.trim(), probeCertificate = original?.probeCertificate?.takeIf { it.matches(url.trim()) }), group)
                }) { Text(stringResource(R.string.save)) }
        }
    }
    if (linkAppPicker) AppPickerDialog(false, { appPackage = it; linkAppPicker = false }, { linkAppPicker = false })
}
