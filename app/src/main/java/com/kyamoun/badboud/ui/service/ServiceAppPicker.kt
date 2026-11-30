package com.kyamoun.badboud.ui.service

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.ui.components.LoadingLine
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.launcher.AppImage
import com.kyamoun.badboud.ui.components.AppChoiceDialog
import com.kyamoun.badboud.ui.components.AppChoiceRow
import com.kyamoun.badboud.ui.components.EmptyState
import kotlinx.coroutines.launch

@Composable
internal fun ServiceAppPicker(services: AppServices, draftId: String, onPick: (Service) -> Unit, onDismiss: () -> Unit) {
    val inventory by services.launcherApps.inventory.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var selecting by remember { mutableStateOf(false) }
    var unavailable by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val matches = remember(inventory, query) { searchApps(inventory.serviceApps, query) }

    AppChoiceDialog(query, { query = it; unavailable = false }, onDismiss) {
        if (!inventory.loaded || selecting) item { LoadingLine() }
        if (unavailable) item {
            Text(stringResource(R.string.service_app_unavailable),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        if (inventory.loaded && matches.isEmpty()) item {
            EmptyState(stringResource(if (query.isBlank()) R.string.drawer_no_available_apps else R.string.no_matching_apps))
        }
        items(matches, key = { it.id }) { app ->
            AppChoiceRow(app.label, app.pin.packageName, enabled = !selecting,
                profile = if (app.otherProfile) stringResource(R.string.service_work_profile) else null,
                icon = { AppImage(services, app) }, onClick = {
                    selecting = true
                    scope.launch {
                        val (status, current) = services.launcherApps.resolveService(app.serviceDraft(draftId))
                        selecting = false
                        if (status == AppStatus.Available && current != null) onPick(current.serviceDraft(draftId))
                        else unavailable = true
                    }
                })
        }
    }
}
