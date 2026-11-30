package com.kyamoun.badboud.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.R
import com.kyamoun.badboud.ui.theme.TextAction

@Composable
internal fun AppChoiceDialog(
    query: String, onQueryChange: (String) -> Unit, onDismiss: () -> Unit,
    content: LazyListScope.() -> Unit,
) {
    AlertDialog(onDismissRequest = onDismiss, text = {
        // One scroll area keeps the search and results reachable above a landscape keyboard.
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
            item {
                Text(stringResource(R.string.choose_app),
                    Modifier.padding(bottom = 16.dp).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
                OutlinedTextField(query, onQueryChange, singleLine = true, label = { Text(stringResource(R.string.search)) },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    colors = fieldColors())
            }
            content()
        }
    }, confirmButton = {
        TextAction(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
    })
}

@Composable
internal fun AppChoiceRow(
    label: String, packageName: String?, onClick: () -> Unit,
    enabled: Boolean = true, profile: String? = null, icon: (@Composable () -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .heightIn(min = 48.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        icon?.invoke()
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            if (packageName != null) EndpointText(packageName)
            if (profile != null) SettingDescription(profile)
        }
    }
}
