package com.kyamoun.badboud.ui.settings

import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.ui.theme.TextAction
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.service.validWebUrl
import androidx.lifecycle.viewmodel.compose.viewModel
import java.util.UUID
import androidx.compose.runtime.saveable.rememberSaveable

@Composable
fun FlameScreen(services: AppServices, vpnAvailable: Boolean, onVpn: () -> Unit,
                onImport: (List<Service>,List<Group>) -> Unit) {
    var url by rememberSaveable { mutableStateOf("") }
    val id = rememberSaveable { UUID.randomUUID().toString() }
    val draft: FlameDraft = viewModel()
    LaunchedEffect(id, draft) { draft.open(id) }
    if (!draft.isOpen(id)) return
    val selected = draft.selected
    fun preview() { draft.fetch(services.flameImporter, url) }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(url,{
            draft.clearSource()
            url = it
        },label = { Text(stringResource(R.string.flame_url)) },singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),modifier = Modifier.fillMaxWidth())
        LocalNetworkAccess { if (draft.error && validWebUrl(url)) preview() }
        Button(enabled = !draft.loading && validWebUrl(url), shape = MaterialTheme.shapes.small, onClick = ::preview) {
            Text(stringResource(R.string.preview))
        }
        if (draft.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (draft.error) {
            Text(stringResource(R.string.flame_unreachable),color = MaterialTheme.colorScheme.error)
            if (vpnAvailable) TextAction(onClick = onVpn) { Text(stringResource(R.string.turn_on_vpn)) }
        }
        draft.preview?.let { data ->
            Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
                TextAction(onClick = { draft.selected = data.services.map(Service::id).toSet() }) { Text(stringResource(R.string.select_all)) }
                Button(enabled = selected.isNotEmpty(), shape = MaterialTheme.shapes.small, onClick = {
                    val chosen = data.services.filter { it.id in selected }
                    onImport(chosen,data.groups.filter { group -> chosen.any { it.groupId == group.id } })
                }) { Text(stringResource(R.string.import_count,selected.size)) }
            }
            if (data.services.isEmpty()) Text(stringResource(R.string.no_flame_services),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn(Modifier.weight(1f)) {
                items(data.services,key = { it.id }) { service ->
                    Row(Modifier.fillMaxWidth().toggleable(value = service.id in selected, role = Role.Checkbox,
                        onValueChange = { checked -> draft.selected = if (checked) selected + service.id else selected - service.id })
                        .padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Checkbox(service.id in selected, null)
                        Column(Modifier.weight(1f)) {
                            Text(service.name, style = MaterialTheme.typography.titleSmall)
                            Text(service.url, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        data.groups.firstOrNull { it.id == service.groupId }?.let {
                            Text(it.name, Modifier.widthIn(max = 96.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
