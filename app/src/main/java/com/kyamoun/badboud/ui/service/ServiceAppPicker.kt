package com.kyamoun.badboud.ui.service

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.ActionRow
import com.kyamoun.badboud.ui.launcher.AppImage
import com.kyamoun.badboud.ui.theme.TextAction
import kotlinx.coroutines.launch

@Composable
internal fun ChooseServiceKind(onChoose: (ServiceKind) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.add_service)) },
        text = {
            Column {
                ActionRow(stringResource(R.string.service_kind_link)) { onChoose(ServiceKind.Link) }
                ActionRow(stringResource(R.string.service_kind_app)) { onChoose(ServiceKind.App) }
            }
        }, confirmButton = { TextAction(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } })
}

@Composable
internal fun ServiceAppPicker(services: AppServices, draftId: String, onPick: (Service) -> Unit, onDismiss: () -> Unit) {
    val inventory by services.launcherApps.inventory.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var selecting by remember { mutableStateOf(false) }
    var unavailable by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val matches = remember(inventory, query) { searchApps(inventory.serviceApps, query) }

    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.choose_app)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(query, { query = it; unavailable = false }, singleLine = true,
                    label = { Text(stringResource(R.string.search)) }, modifier = Modifier.fillMaxWidth())
                if (!inventory.loaded || selecting) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (unavailable) Text(stringResource(R.string.service_app_unavailable), color = MaterialTheme.colorScheme.error)
                if (inventory.loaded && matches.isEmpty()) Text(stringResource(R.string.no_matching_apps))
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(matches, key = { it.id }) { app ->
                        Row(Modifier.fillMaxWidth().clickable(enabled = !selecting) {
                            selecting = true
                            scope.launch {
                                val (status, current) = services.launcherApps.resolveService(app.serviceDraft(draftId))
                                selecting = false
                                if (status == AppStatus.Available && current != null) onPick(current.serviceDraft(draftId))
                                else unavailable = true
                            }
                        }.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            AppImage(services, app)
                            Column {
                                Text(app.label)
                                Text(app.pin.packageName, style = MaterialTheme.typography.bodySmall)
                                if (app.otherProfile) Text(stringResource(R.string.service_work_profile),
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }, confirmButton = { TextAction(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } })
}
