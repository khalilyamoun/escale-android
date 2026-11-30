package com.kyamoun.badboud.ui.service

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.Service
import com.kyamoun.badboud.ui.theme.TextAction

@Composable
internal fun MissingAppDialog(services: AppServices, service: Service, onDismiss: () -> Unit,
                             onRemove: () -> Unit, report: (String) -> Unit) {
    val context = LocalContext.current
    val unavailable = stringResource(R.string.launcher_action_unavailable)
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(service.name) },
        text = { Text(stringResource(R.string.service_not_installed)) },
        confirmButton = {
            TextAction(onClick = {
                onDismiss()
                if (!services.launcherApps.install(context, service))
                    report(unavailable)
            }) { Text(stringResource(R.string.service_install)) }
        },
        dismissButton = {
            TextAction(onClick = onRemove) { Text(stringResource(R.string.service_remove)) }
        })
}
