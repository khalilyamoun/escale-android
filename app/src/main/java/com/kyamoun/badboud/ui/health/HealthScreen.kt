package com.kyamoun.badboud.ui.health

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.*
import com.kyamoun.badboud.ui.service.validWebUrl
import com.kyamoun.badboud.ui.theme.*
import java.text.DateFormat
import java.util.Date
import java.util.UUID

@Composable
fun HealthScreen(checks: List<HealthCheck>, results: Map<String,HealthResult>,
                 suggestedUrl: String?, refreshing: Boolean, onRefresh: () -> Unit,
                 onSave: (HealthCheck) -> Unit, onDelete: (String) -> Unit) {
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    val editing = checks.firstOrNull { it.id == editingId }
    var adding by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onRefresh, enabled = !refreshing) { Text(stringResource(R.string.refresh)) }
            TextButton(onClick = { adding = true }, enabled = checks.size < 10) { Text(stringResource(R.string.add_check)) }
        }
        if (refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (checks.isEmpty()) Text(stringResource(R.string.no_checks), Modifier.padding(vertical = 24.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn {
            items(checks,key = { it.id }) { check ->
                val result = results[check.id]
                Column(Modifier.fillMaxWidth().clickable { editingId = check.id }.padding(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(check.name,style = MaterialTheme.typography.titleMedium)
                        Text(when(result?.up) { true -> stringResource(R.string.up); false -> stringResource(R.string.down)
                            else -> stringResource(R.string.unknown) }, color = when(result?.up) {
                                true -> UpColor; false -> DownColor; else -> UnknownColor })
                    }
                    Text(check.url, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (result != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text(result.latencyMs?.let { stringResource(R.string.latency_ms,it) }
                                ?: stringResource(R.string.unknown),style = MaterialTheme.typography.bodySmall)
                            Text(stringResource(R.string.last_change,DateFormat.getDateTimeInstance(DateFormat.SHORT,
                                DateFormat.SHORT).format(Date(result.lastChangedAt))),
                                style = MaterialTheme.typography.bodySmall)
                        }
                        result.error?.let { Text(it,style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error) }
                    }
                }
                HorizontalDivider()
            }
        }
    }
    if (adding || editing != null) HealthEditor(editing,suggestedUrl,
        onDismiss = { adding = false; editingId = null },
        onSave = { onSave(it); adding = false; editingId = null },
        onDelete = editing?.let { item -> { onDelete(item.id); editingId = null } })
}

@Composable
private fun HealthEditor(original: HealthCheck?, suggestedUrl: String?, onDismiss: () -> Unit,
                         onSave: (HealthCheck) -> Unit, onDelete: (() -> Unit)?) {
    var name by rememberSaveable(original?.id) { mutableStateOf(original?.name.orEmpty()) }
    var url by rememberSaveable(original?.id) { mutableStateOf(original?.url ?: suggestedUrl.orEmpty()) }
    var timeout by rememberSaveable(original?.id) { mutableStateOf((original?.timeoutMs ?: 4000).toString()) }
    var accept by rememberSaveable(original?.id) { mutableStateOf(original?.acceptStatus ?: "2xx-3xx") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.health_check)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name,{ name = it },label = { Text(stringResource(R.string.name)) },singleLine = true)
                OutlinedTextField(url,{ url = it },label = { Text(stringResource(R.string.url)) },singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                OutlinedTextField(timeout,{ timeout = it.filter(Char::isDigit) },
                    label = { Text(stringResource(R.string.timeout_ms)) },singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                ChoiceField(stringResource(R.string.accept_status),listOf("2xx-3xx","any"),accept,
                    { if (it == "any") stringResource(R.string.any_status) else stringResource(R.string.success_status) },
                    { accept = it })
                if (onDelete != null) TextButton(onClick = onDelete) { Text(stringResource(R.string.delete),
                    color = MaterialTheme.colorScheme.error) }
            }
        }, confirmButton = {
            TextButton(enabled = name.isNotBlank() && validWebUrl(url) && (timeout.toIntOrNull() ?: 0) in 250..60000,
                onClick = { onSave(HealthCheck(original?.id ?: UUID.randomUUID().toString(),name.trim(),
                    url.trim(),timeout.toInt(),accept)) }) { Text(stringResource(R.string.save)) }
        }, dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } })
}
