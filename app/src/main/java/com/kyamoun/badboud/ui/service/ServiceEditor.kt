package com.kyamoun.badboud.ui.service

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.input.ImeAction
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
fun ServiceEditor(
    services: AppServices, config: Config, original: Service?, sharedDraft: SharedDraft?,
    onSave: (String, Service, Group?, String?) -> Unit, onDelete: (() -> Unit)? = null, onCancel: () -> Unit = {},
    initialTargetId: String? = null, newServiceId: String? = null,
    onOpenExisting: (String, Service) -> Unit = { _, _ -> }, onEditExisting: (String, Service) -> Unit = { _, _ -> },
) {
    var targetId by rememberSaveable {
        val initial = initialTargetId?.takeIf { id -> original != null || config.setups.any { it.id == id } }
        mutableStateOf(initial ?: config.activeSetupId)
    }
    val target = config.setups.find { it.id == targetId }
    val draftId = rememberSaveable { original?.id ?: newServiceId ?: UUID.randomUUID().toString() }
    val newGroupId = rememberSaveable { UUID.randomUUID().toString() }
    var manualName by rememberSaveable { mutableStateOf(original != null || sharedDraft?.title != null) }
    var name by rememberSaveable { mutableStateOf(original?.name ?: sharedDraft?.title.orEmpty()) }
    var nameFromAddress by rememberSaveable { mutableStateOf<String?>(null) }
    var url by rememberSaveable { mutableStateOf(original?.url ?: sharedDraft?.url.orEmpty()) }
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
    var touched by rememberSaveable { mutableStateOf(sharedDraft != null) }
    var previewUrl by remember { mutableStateOf<String?>(null) }
    var permissionRevision by remember { mutableIntStateOf(0) }
    val isApp = kind == ServiceKind.App
    val duplicate = remember(target?.services, url, isApp, sharedDraft, draftId) {
        if (sharedDraft != null && !isApp) duplicateSharedService(target?.services.orEmpty(), url, draftId) else null
    }
    var approvedId by rememberSaveable(targetId, url) { mutableStateOf<String?>(null) }
    val awaitingChoice = duplicate != null && duplicate.id != approvedId
    val canSave = target != null && !awaitingChoice && name.isNotBlank() && isValidServiceUrl(kind, url.trim()) &&
        (!isApp || isValidAppPackage(appPackage)) && (isApp || iconUrl.isBlank() || validWebUrl(iconUrl)) &&
        (groupId != newGroupId || newGroup.isNotBlank())
    fun save() {
        if (!canSave) return
        val group = if (groupId == newGroupId) target.groups.firstOrNull { it.name.equals(newGroup.trim(), true) }
            ?: Group(newGroupId, newGroup.trim()) else null
        val service = Service(draftId, name.trim(), url.trim(), group?.id ?: groupId,
            iconUrl.trim().takeIf { !isApp && it.isNotEmpty() }, appPackage?.trim()?.ifBlank { null }?.takeIf { isApp },
            checkId, needsVpn, probeEnabled, kind = kind, appUserSerial = appUserSerial,
            notes = notes.trim(), showAddress = showAddress,
            probeCertificate = original?.probeCertificate?.takeIf { it.matches(url.trim()) })
        onSave(targetId, service, group, approvedId)
    }
    val nameFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    var needsInitialFocus by rememberSaveable { mutableStateOf(sharedDraft != null) }
    LaunchedEffect(windowFocused, needsInitialFocus) {
        if (needsInitialFocus && windowFocused) {
            withFrameNanos { }
            if (nameFocus.requestFocus()) {
                keyboard?.show()
                needsInitialFocus = false
            }
        }
    }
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
        val address = url.trim()
        if (!manualName && nameFromAddress != address) name = ""
        if (validWebUrl(url)) {
            delay(700)
            previewUrl = address
            if (!manualName && name.isBlank()) {
                val metadata = try {
                    services.faviconCache.metadata(address)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                if (!manualName) {
                    name = metadata?.title.orEmpty()
                    nameFromAddress = address
                }
            }
        }
    }
    FormColumn {
        if (duplicate != null && awaitingChoice) {
            SharedDuplicate(duplicate.name, onOpen = { onOpenExisting(targetId, duplicate) },
                onEdit = { onEditExisting(targetId, duplicate) }, onAdd = { approvedId = duplicate.id })
        }
        if (sharedDraft != null && original == null && (config.setups.size > 1 || target == null)) {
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
            help = when {
                isApp -> stringResource(R.string.reachability_url_help)
                sharedDraft != null -> stringResource(R.string.share_scheme_hint)
                else -> null
            },
            invalid = touched && (url.isNotBlank() || (sharedDraft != null && !isApp)) && !validWebUrl(url))
        if (sharedDraft == null && validWebUrl(url)) LocalNetworkAccess { permissionRevision++ }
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
            singleLine = true, modifier = Modifier.fillMaxWidth().focusRequester(nameFocus),
            keyboardOptions = if (sharedDraft != null) KeyboardOptions(imeAction = ImeAction.Done) else KeyboardOptions.Default,
            keyboardActions = if (sharedDraft != null) KeyboardActions(onDone = { save() }) else KeyboardActions.Default,
            colors = fieldColors())
        if (sharedDraft != null) {
            EditorActions(canSave, ::save, onCancel = onCancel)
            if (validWebUrl(url)) LocalNetworkAccess { permissionRevision++ }
        }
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
                detail = when {
                    target?.vpn?.required != true || target.vpn.provider == VpnProviderId.None -> stringResource(R.string.service_vpn_unconfigured)
                    isApp -> stringResource(R.string.service_vpn_app)
                    else -> stringResource(R.string.service_vpn_web, stringResource(R.string.vpn_before_web))
                })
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
        if (sharedDraft == null) EditorActions(canSave, ::save, onDelete = onDelete)
    }
}

@Composable
private fun EditorActions(canSave: Boolean, save: () -> Unit, onCancel: (() -> Unit)? = null,
                          onDelete: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (onDelete != null) TextAction(onClick = onDelete) {
            Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.weight(1f))
        if (onCancel != null) TextAction(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
        Button(enabled = canSave, shape = MaterialTheme.shapes.small, onClick = save) { Text(stringResource(R.string.save)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SharedDuplicate(name: String, onOpen: () -> Unit, onEdit: () -> Unit, onAdd: () -> Unit) {
    Column {
        Text(stringResource(R.string.share_already_saved, name), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextAction(onClick = onOpen) { Text(stringResource(R.string.q_open)) }
            TextAction(onClick = onEdit) { Text(stringResource(R.string.share_edit_existing)) }
            TextAction(onClick = onAdd) { Text(stringResource(R.string.share_add_anyway)) }
        }
        HorizontalDivider()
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
