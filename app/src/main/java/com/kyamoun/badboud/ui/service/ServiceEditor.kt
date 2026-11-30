package com.kyamoun.badboud.ui.service

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyamoun.badboud.ui.theme.LocalTheme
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
                  onSave: (String, Service, Group?) -> Unit, onDelete: (() -> Unit)? = null, onCancel: () -> Unit = {}) {
    var targetId by rememberSaveable { mutableStateOf(config.activeSetupId) }
    val target = config.setups.find { it.id == targetId }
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
    var showAddress by rememberSaveable { mutableStateOf(original?.showAddress ?: true) }
    var checkId by rememberSaveable { mutableStateOf(original?.checkId) }
    var kind by rememberSaveable { mutableStateOf(original?.kind ?: ServiceKind.Link) }
    var appPackage by rememberSaveable { mutableStateOf(original?.appPackage) }
    var appUserSerial by rememberSaveable { mutableStateOf(original?.appUserSerial) }
    var iconUrl by rememberSaveable { mutableStateOf(original?.iconUrl.orEmpty()) }
    var picker by rememberSaveable { mutableStateOf(false) }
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
            if (appPackage == null || name.isBlank() || !manualName || (isApp && name == selected?.label)) {
                name = app.name
                manualName = false
            }
            kind = ServiceKind.App
            appPackage = app.appPackage
            appUserSerial = app.appUserSerial
            picker = false
        }, onDismiss = { picker = false })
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
        if (sharedUrl != null && (config.setups.size > 1 || target == null)) {
            ChoiceField(stringResource(R.string.setup_label), config.setups.map { it.id }, targetId,
                { id -> config.setups.firstOrNull { it.id == id }?.name.orEmpty() }, { id ->
                    if (id != targetId) {
                        targetId = id
                        groupId = null
                        checkId = null
                        newGroup = ""
                    }
                })
        }
        val selectedTab = if (isApp) 1 else 0
        PrimaryTabRow(selectedTabIndex = selectedTab, containerColor = MaterialTheme.colorScheme.background,
            contentColor = LocalTheme.current.actionText, indicator = {
                TabRowDefaults.PrimaryIndicator(Modifier.tabIndicatorOffset(selectedTab, true),
                    color = LocalTheme.current.actionText)
            }) {
            ServiceTab(!isApp, stringResource(R.string.service_kind_link)) {
                if (isApp) {
                    kind = ServiceKind.Link
                    appPackage = null
                    appUserSerial = null
                    manualName = name.isNotBlank()
                }
            }
            ServiceTab(isApp, stringResource(R.string.service_kind_app)) {
                if (!isApp) {
                    kind = ServiceKind.App
                    if (appPackage.isNullOrBlank()) picker = true
                }
            }
        }
        if (isApp) {
            ActionRow(selected?.label ?: appPackage?.ifBlank { null } ?: stringResource(R.string.choose_app),
                appPackage?.takeIf { selected != null }) { picker = true }
        }
        ServiceAddressField(url, { url = it; touched = true },
            label = stringResource(if (isApp) R.string.reachability_url else R.string.url),
            help = if (isApp) stringResource(R.string.reachability_url_help) else null,
            invalid = touched && url.isNotBlank() && !validWebUrl(url))
        if (validWebUrl(url)) LocalNetworkAccess { permissionRevision++ }
        OutlinedTextField(name, { name = it; manualName = true }, label = { Text(stringResource(R.string.name)) },
            trailingIcon = if (isApp || previewUrl != null) {
                {
                    if (isApp) ServiceIcon(services, appPreview, config.appearance.iconStyle, app = selected)
                    else previewUrl?.let { address ->
                        ServiceIcon(services, Service(draftId, name, address, iconUrl = previewOverride),
                            config.appearance.iconStyle, permissionRevision)
                    }
                }
            } else null,
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            colors = fieldColors())
        Column {
            ChoiceField(stringResource(R.string.group), listOf<String?>(null) + target?.groups.orEmpty().map { it.id } + newGroupId,
                groupId, { id -> if (id == newGroupId) stringResource(R.string.new_group)
                    else target?.groups.orEmpty().find { it.id == id }?.name ?: stringResource(R.string.none) }, { groupId = it })
            if (groupId == newGroupId) OutlinedTextField(newGroup, { newGroup = it },
                label = { Text(stringResource(R.string.new_group)) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                colors = fieldColors())
            ToggleRow(stringResource(R.string.show_address), showAddress, { showAddress = it },
                detail = stringResource(if (config.appearance.showAddresses) R.string.help_show_address
                    else R.string.help_show_address_off))
            ToggleRow(stringResource(R.string.needs_vpn), needsVpn, { needsVpn = it },
                detail = stringResource(R.string.help_service_vpn))
            if (!isApp || url.isNotBlank()) ToggleRow(stringResource(R.string.q_measure), probeEnabled, { probeEnabled = it },
                detail = stringResource(R.string.help_service_probe))
            ChoiceField(stringResource(R.string.health_check), listOf<String?>(null) + target?.checks.orEmpty().map { it.id },
                checkId, { id -> target?.checks.orEmpty().find { it.id == id }?.name ?: stringResource(R.string.none) },
                { checkId = it }, detail = stringResource(R.string.help_linked_check))
        }
        if (!isApp) ServiceAddressField(iconUrl, { iconUrl = it }, label = stringResource(R.string.icon_url),
            help = stringResource(R.string.help_service_icon), invalid = iconUrl.isNotBlank() && !validWebUrl(iconUrl))
        OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.service_notes)) },
            supportingText = { SettingDescription(stringResource(R.string.notes_hint)) }, minLines = 2, maxLines = 4,
            modifier = Modifier.fillMaxWidth(),
            colors = fieldColors())
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (onDelete != null) TextAction(onClick = onDelete) {
                Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.weight(1f))
            Button(enabled = target != null && name.isNotBlank() && isValidServiceUrl(kind, url.trim())
                && (!isApp || isValidAppPackage(appPackage)) && (isApp || iconUrl.isBlank() || validWebUrl(iconUrl))
                && (groupId != newGroupId || newGroup.isNotBlank()), shape = MaterialTheme.shapes.small,
                onClick = {
                    val group = if (groupId == newGroupId) target?.groups.orEmpty().firstOrNull { it.name.equals(newGroup.trim(), true) }
                        ?: Group(newGroupId, newGroup.trim()) else null
                    onSave(targetId, Service(draftId, name.trim(), url.trim(), group?.id ?: groupId,
                        iconUrl.trim().takeIf { !isApp && it.isNotEmpty() }, appPackage?.trim()?.ifBlank { null }?.takeIf { isApp },
                        checkId, needsVpn, probeEnabled, kind = kind, appUserSerial = appUserSerial,
                        notes = notes.trim(), showAddress = showAddress, probeCertificate = original?.probeCertificate?.takeIf { it.matches(url.trim()) }), group)
                }) { Text(stringResource(R.string.save)) }
        }
    }
}

@Composable
private fun ServiceTab(selected: Boolean, label: String, onSelect: () -> Unit) {
    Tab(selected = selected, onClick = onSelect, selectedContentColor = LocalTheme.current.actionText,
        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant) {
        Text(label, Modifier.fillMaxWidth().heightIn(min = 48.dp).wrapContentHeight()
            .padding(horizontal = 8.dp, vertical = 8.dp), style = MaterialTheme.typography.titleSmall,
            textAlign = TextAlign.Center)
    }
}

@Composable
private fun ServiceAddressField(
    value: String, onChange: (String) -> Unit, label: String, help: String?, invalid: Boolean,
) {
    val message = if (invalid) stringResource(R.string.service_url_format) else help
    OutlinedTextField(value, onChange, label = { Text(label) }, isError = invalid,
        supportingText = if (message != null) {
            { Text(message, style = MaterialTheme.typography.labelMedium) }
        } else null,
        textStyle = endpointInputStyle(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        singleLine = true, modifier = Modifier.fillMaxWidth(),
        colors = fieldColors())
}
