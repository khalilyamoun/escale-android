package com.kyamoun.badboud.ui.settings

import androidx.compose.foundation.clickable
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
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.service.validWebUrl
import kotlinx.coroutines.launch

@Composable
fun FlameScreen(services: AppServices, vpnAvailable: Boolean, onVpn: () -> Unit,
                onImport: (List<Service>,List<Group>) -> Unit) {
    var url by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<FlamePreview?>(null) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().padding(16.dp),verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(url,{ url = it },label = { Text(stringResource(R.string.flame_url)) },singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),modifier = Modifier.fillMaxWidth())
        Button(enabled = !loading && validWebUrl(url),onClick = {
            scope.launch {
                loading = true; error = false
                runCatching { services.flameImporter.preview(url.trim()) }
                    .onSuccess { preview = it; selected = it.services.map(Service::id).toSet() }
                    .onFailure { error = true }
                loading = false
            }
        }) { Text(stringResource(R.string.preview)) }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error) {
            Text(stringResource(R.string.flame_unreachable),color = MaterialTheme.colorScheme.error)
            if (vpnAvailable) TextButton(onClick = onVpn) { Text(stringResource(R.string.turn_on_vpn)) }
        }
        preview?.let { data ->
            Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { selected = data.services.map(Service::id).toSet() }) { Text(stringResource(R.string.select_all)) }
                Button(enabled = selected.isNotEmpty(),onClick = {
                    val chosen = data.services.filter { it.id in selected }
                    onImport(chosen,data.groups.filter { group -> chosen.any { it.groupId == group.id } })
                }) { Text(stringResource(R.string.import_count,selected.size)) }
            }
            LazyColumn(Modifier.weight(1f)) {
                items(data.services,key = { it.id }) { service ->
                    Row(Modifier.fillMaxWidth().clickable {
                        selected = if (service.id in selected) selected - service.id else selected + service.id
                    }.padding(vertical = 8.dp),verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(service.id in selected,{ checked ->
                            selected = if (checked) selected + service.id else selected - service.id
                        })
                        Column {
                            Text(service.name)
                            Text(service.url,style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            data.groups.firstOrNull { it.id == service.groupId }?.let { Text(it.name,
                                style = MaterialTheme.typography.labelSmall) }
                        }
                    }
                }
            }
        }
    }
}
