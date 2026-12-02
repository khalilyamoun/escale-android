package com.kyamoun.escale.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kyamoun.escale.AppServices
import com.kyamoun.escale.R
import com.kyamoun.escale.ui.components.LoadingLine
import com.kyamoun.escale.ui.components.endpointInputStyle
import com.kyamoun.escale.ui.components.fieldColors
import com.kyamoun.escale.domain.DashboardSource
import com.kyamoun.escale.domain.Group
import com.kyamoun.escale.ui.components.ChoiceField
import com.kyamoun.escale.domain.Service
import com.kyamoun.escale.ui.components.EmptyState
import com.kyamoun.escale.ui.components.EndpointText
import com.kyamoun.escale.ui.service.validWebUrl
import com.kyamoun.escale.ui.theme.LocalTheme
import com.kyamoun.escale.ui.theme.TextAction
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FlameScreen(services: AppServices, offerVpn: Boolean, onVpn: () -> Unit,
                onImport: (List<Service>, List<Group>) -> Unit) {
    var url by rememberSaveable { mutableStateOf("") }
    val id = rememberSaveable { UUID.randomUUID().toString() }
    val draft: FlameDraft = viewModel()
    LaunchedEffect(id, draft) { draft.open(id) }
    if (!draft.isOpen(id)) return
    var source by rememberSaveable { mutableStateOf(DashboardSource.Flame) }
    val context = LocalContext.current
    val selected = draft.selected
    val data = draft.preview
    fun preview() { draft.load { services.dashboardImporter.fromAddress(source, url) } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
        if (file != null) draft.load { services.dashboardImporter.fromFile(source, context.contentResolver, file) }
    }
    fun chooseFile() { runCatching { picker.launch(arrayOf("*/*")) } }

    val edge = if (LocalTheme.current.compact) 16.dp else 20.dp
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = edge, vertical = 16.dp)) {
            item(key = "source") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ChoiceField(stringResource(R.string.import_source), DashboardSource.entries, source,
                        { stringResource(it.label()) }, { choice -> draft.clearSource(); source = choice },
                        detail = stringResource(source.help()))
                    if (source.byAddress) {
                        OutlinedTextField(url, {
                            draft.clearSource()
                            url = it
                        }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.flame_url)) },
                            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            textStyle = endpointInputStyle(),
                            colors = fieldColors())
                        LocalNetworkAccess { if (draft.error && validWebUrl(url)) preview() }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (source.byAddress) {
                            if (data == null) {
                                Button(enabled = !draft.loading && validWebUrl(url), shape = MaterialTheme.shapes.small,
                                    onClick = ::preview) { Text(stringResource(R.string.preview)) }
                            } else {
                                TextAction(onClick = ::preview) { Text(stringResource(R.string.preview)) }
                            }
                        }
                        if (source.byFile) {
                            if (source.byAddress) TextAction(enabled = !draft.loading, onClick = ::chooseFile) {
                                Text(stringResource(R.string.import_choose_file))
                            } else Button(enabled = !draft.loading, shape = MaterialTheme.shapes.small, onClick = ::chooseFile) {
                                Text(stringResource(R.string.import_choose_file))
                            }
                        }
                    }
                    if (draft.loading) LoadingLine()
                    if (draft.error) {
                        val vpnHint = offerVpn && source.byAddress
                        Text(stringResource(if (vpnHint) R.string.flame_unreachable else R.string.flame_unavailable),
                            color = MaterialTheme.colorScheme.error)
                        if (vpnHint) TextAction(onClick = onVpn) { Text(stringResource(R.string.vpn_turn_on)) }
                    }
                }
            }
            if (data != null) {
                if (data.services.isEmpty()) {
                    item(key = "empty") { EmptyState(stringResource(R.string.no_flame_services)) }
                } else {
                    item(key = "selection") {
                        FlowRow(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            TextAction(onClick = { draft.selected = data.services.map(Service::id).toSet() }) {
                                Text(stringResource(R.string.select_all))
                            }
                            Button(enabled = selected.isNotEmpty(), shape = MaterialTheme.shapes.small, onClick = {
                                val chosen = data.services.filter { it.id in selected }
                                onImport(chosen, data.groups.filter { group -> chosen.any { it.groupId == group.id } })
                            }) { Text(stringResource(R.string.import_count, selected.size)) }
                        }
                    }
                    items(data.services, key = { "service:" + it.id }) { service ->
                        val checked = service.id in selected
                        Row(Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox,
                            onValueChange = { value ->
                                draft.selected = if (value) selected + service.id else selected - service.id
                            }).heightIn(min = 48.dp).padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Checkbox(checked, onCheckedChange = null,
                                colors = CheckboxDefaults.colors(checkedBorderColor = LocalTheme.current.actionText))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(service.name, style = MaterialTheme.typography.titleSmall)
                                EndpointText(service.url)
                                data.groups.firstOrNull { it.id == service.groupId }?.let { group ->
                                    Text(group.name, style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun DashboardSource.label(): Int = when (this) {
    DashboardSource.Flame -> R.string.source_flame
    DashboardSource.Homepage -> R.string.source_homepage
    DashboardSource.Dashy -> R.string.source_dashy
    DashboardSource.Homer -> R.string.source_homer
    DashboardSource.Heimdall -> R.string.source_heimdall
    DashboardSource.Glance -> R.string.source_glance
    DashboardSource.Homarr -> R.string.source_homarr
    DashboardSource.Bookmarks -> R.string.source_bookmarks
}

private fun DashboardSource.help(): Int = when (this) {
    DashboardSource.Flame -> R.string.source_flame_help
    DashboardSource.Homepage -> R.string.source_homepage_help
    DashboardSource.Dashy -> R.string.source_dashy_help
    DashboardSource.Homer -> R.string.source_homer_help
    DashboardSource.Heimdall -> R.string.source_heimdall_help
    DashboardSource.Glance -> R.string.source_glance_help
    DashboardSource.Homarr -> R.string.source_homarr_help
    DashboardSource.Bookmarks -> R.string.source_bookmarks_help
}
