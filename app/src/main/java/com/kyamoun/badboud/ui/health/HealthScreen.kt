package com.kyamoun.badboud.ui.health

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.ui.theme.TextAction
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.*
import com.kyamoun.badboud.ui.home.Dot
import com.kyamoun.badboud.ui.service.validWebUrl
import com.kyamoun.badboud.ui.theme.*
import java.text.DateFormat
import java.util.Date
import java.util.UUID

@Composable
fun HealthScreen(checks: List<HealthCheck>, results: Map<String,HealthResult>,
                 suggestedUrl: String?, refreshing: Boolean, onRefresh: () -> Unit,
                 onSave: (HealthCheck) -> Unit, onDelete: (String) -> Unit, onReorder: (String, Int) -> Unit) {
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var ordering by rememberSaveable { mutableStateOf(false) }
    val editing = checks.firstOrNull { it.id == editingId }
    var adding by rememberSaveable { mutableStateOf(false) }
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    var held by remember { mutableStateOf<Pair<Map<String, HealthResult>, Boolean>?>(null) }
    val displayResults = held?.first ?: results
    val displayRefreshing = held?.second ?: refreshing
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.health_summary, checks.size, 10), Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall, color = muted)
            if (checks.isNotEmpty()) TextAction(onClick = { ordering = !ordering }) {
                Text(stringResource(if (ordering) R.string.done else R.string.edit))
            }
            IconButton(onClick = onRefresh, enabled = !refreshing) {
                LineIcon(LineGlyph.Refresh, description = stringResource(R.string.refresh))
            }
            TextAction(onClick = { adding = true }, enabled = checks.size < 10) {
                LineIcon(LineGlyph.Add)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.add_check))
            }
        }
        if (displayRefreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
        HorizontalDivider()
        if (checks.isEmpty()) Text(stringResource(R.string.no_checks), Modifier.padding(vertical = 20.dp), color = muted)
        OrderedRows(checks, HealthCheck::id, HealthCheck::name, ordering, { ordering = it },
            { editingId = it.id }, onReorder, Modifier.weight(1f),
            onDragging = { held = if (it) results to refreshing else null }) { check ->
            val result = displayResults[check.id]
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Dot(when(result?.up) { true -> UpColor; false -> DownColor; null -> UnknownColor })
                    Text(check.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(stringResource(when(result?.up) { true -> R.string.up; false -> R.string.down; null -> R.string.unknown }),
                        style = MaterialTheme.typography.labelMedium, color = muted)
                }
                Text(check.url, style = MaterialTheme.typography.bodySmall, color = muted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (result != null) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.last_change, formatter.format(Date(result.lastChangedAt))),
                            Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = muted)
                        result.latencyMs?.let { Text(stringResource(R.string.latency_ms, it),
                            style = MaterialTheme.typography.bodySmall) }
                    }
                    result.error?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error) }
                }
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
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name,{ name = it },label = { Text(stringResource(R.string.name)) },singleLine = true)
                OutlinedTextField(url,{ url = it },label = { Text(stringResource(R.string.url)) },singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                OutlinedTextField(timeout,{ timeout = it.filter(Char::isDigit) },
                    label = { Text(stringResource(R.string.timeout_ms)) },singleLine = true,
                    supportingText = { SettingDescription(stringResource(R.string.help_check_timeout)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                ChoiceField(stringResource(R.string.accept_status),listOf("2xx-3xx","any"),accept,
                    { if (it == "any") stringResource(R.string.any_status) else stringResource(R.string.success_status) },
                    { accept = it }, detail = stringResource(R.string.help_accepted_status))
                if (onDelete != null) TextAction(onClick = onDelete) { Text(stringResource(R.string.delete),
                    color = MaterialTheme.colorScheme.error) }
            }
        }, confirmButton = {
            TextAction(enabled = name.isNotBlank() && validWebUrl(url) && (timeout.toIntOrNull() ?: 0) in 250..60000,
                onClick = { onSave(HealthCheck(original?.id ?: UUID.randomUUID().toString(),name.trim(),
                    url.trim(),timeout.toInt(),accept)) }) { Text(stringResource(R.string.save)) }
        }, dismissButton = { TextAction(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } })
}
