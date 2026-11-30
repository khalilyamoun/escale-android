package com.kyamoun.badboud.ui.settings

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.ui.components.LoadingLine
import com.kyamoun.badboud.ui.components.endpointInputStyle
import com.kyamoun.badboud.ui.components.fieldColors
import com.kyamoun.badboud.domain.Group
import com.kyamoun.badboud.domain.Service
import com.kyamoun.badboud.ui.components.EmptyState
import com.kyamoun.badboud.ui.components.EndpointText
import com.kyamoun.badboud.ui.service.validWebUrl
import com.kyamoun.badboud.ui.theme.LocalTheme
import com.kyamoun.badboud.ui.theme.TextAction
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
    val selected = draft.selected
    val data = draft.preview
    fun preview() { draft.fetch(services.flameImporter, url) }

    val edge = if (LocalTheme.current.compact) 16.dp else 20.dp
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxSize(),
            contentPadding = PaddingValues(horizontal = edge, vertical = 16.dp)) {
            item(key = "source") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(url, {
                        draft.clearSource()
                        url = it
                    }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.flame_url)) },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        textStyle = endpointInputStyle(),
                        colors = fieldColors())
                    LocalNetworkAccess { if (draft.error && validWebUrl(url)) preview() }
                    if (data == null) {
                        Button(enabled = !draft.loading && validWebUrl(url), shape = MaterialTheme.shapes.small,
                            onClick = ::preview) { Text(stringResource(R.string.preview)) }
                    } else {
                        TextAction(onClick = ::preview) { Text(stringResource(R.string.preview)) }
                    }
                    if (draft.loading) LoadingLine()
                    if (draft.error) {
                        Text(stringResource(if (offerVpn) R.string.flame_unreachable else R.string.flame_unavailable),
                            color = MaterialTheme.colorScheme.error)
                        if (offerVpn) TextAction(onClick = onVpn) { Text(stringResource(R.string.vpn_turn_on)) }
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
