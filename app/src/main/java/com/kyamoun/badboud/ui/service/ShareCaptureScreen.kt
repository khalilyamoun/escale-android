package com.kyamoun.badboud.ui.service

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.Config
import com.kyamoun.badboud.domain.ConfigCodec
import com.kyamoun.badboud.domain.Service
import com.kyamoun.badboud.ui.components.DashboardBar
import com.kyamoun.badboud.ui.components.LoadingLine

@Composable
internal fun ShareCaptureScreen(app: AppServices, config: Config, capture: ShareCapture,
                                request: ShareRequest, onCancel: () -> Unit) {
    var originalJson by rememberSaveable { mutableStateOf<String?>(null) }
    var editSetup by rememberSaveable { mutableStateOf<String?>(null) }
    val original = remember(originalJson) {
        originalJson?.let { ConfigCodec.json.decodeFromString(Service.serializer(), it) }
    }
    val cancel = { if (!capture.saving) onCancel() }
    BackHandler(onBack = cancel)
    Scaffold(topBar = {
        DashboardBar(stringResource(if (original == null) R.string.add_service else R.string.edit_service),
            onBack = cancel, homeActionCount = 0) {}
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            if (capture.saving) LoadingLine()
            capture.error?.let { message ->
                Text(stringResource(message), Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            key(original?.id) {
                ServiceEditor(app, config, original, request.draft,
                    onSave = { target, draft, group, duplicate -> capture.save(app, target, original, draft, group, duplicate) },
                    onCancel = cancel, initialTargetId = editSetup ?: request.targetId,
                    newServiceId = request.id,
                    onOpenExisting = { target, service -> capture.open(app, target, service) },
                    onEditExisting = { target, service ->
                        editSetup = target
                        originalJson = ConfigCodec.json.encodeToString(Service.serializer(), service)
                    })
            }
        }
    }
}
