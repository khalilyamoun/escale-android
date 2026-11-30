package com.kyamoun.escale.ui.settings

import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.kyamoun.escale.ui.theme.TextAction
import com.kyamoun.escale.AppServices
import com.kyamoun.escale.R
import com.kyamoun.escale.ui.components.ToggleRow
import com.kyamoun.escale.ui.components.LoadingLine
import com.kyamoun.escale.domain.*
import com.kyamoun.escale.ui.components.DetailGrid
import com.kyamoun.escale.ui.components.FormDialog
import com.kyamoun.escale.ui.components.DetailValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.util.UUID

internal class BackupActions(val export: () -> Unit, val share: () -> Unit, val importFile: () -> Unit)

@Composable
internal fun backupActions(services: AppServices, deviceSecure: Boolean,
                           authenticate: (() -> Unit) -> Unit, report: (String) -> Unit): BackupActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = services.configStore
    val local by store.config.collectAsStateWithLifecycle()
    val document = rememberBackupDocument()
    document.error?.let { error ->
        val message = stringResource(error)
        LaunchedEffect(document.uri, error) { document.clear(); report(message) }
    }
    val importError = stringResource(R.string.import_failed)
    val mergeLimit = stringResource(R.string.setup_merge_limit)
    val exportError = stringResource(R.string.export_failed)
    val exported = stringResource(R.string.export_complete)
    val imported = stringResource(R.string.import_complete)
    val credentialNeeded = stringResource(R.string.backup_needs_credential)
    fun name() = "escale-config-${LocalDate.now()}.json"
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            runCatching { withContext(Dispatchers.IO) {
                store.awaitWrites()
                val data = ConfigCodec.encode(store.config.value)
                checkNotNull(context.contentResolver.openOutputStream(uri,"wt")).bufferedWriter().use { it.write(data) }
            } }.fold({ report(exported) }, { report(exportError) })
        }
    }
    fun share() {
        scope.launch {
            runCatching {
                val uri = withContext(Dispatchers.IO) {
                    store.awaitWrites()
                    val root = File(context.cacheDir,"shared")
                    root.listFiles()?.filter { System.currentTimeMillis()-it.lastModified() > 86_400_000 }?.forEach { it.deleteRecursively() }
                    val dir = File(root,UUID.randomUUID().toString())
                    check(dir.mkdirs())
                    val file = File(dir,name())
                    file.writeText(ConfigCodec.encode(store.config.value))
                    FileProvider.getUriForFile(context,context.packageName + ".files",file)
                }
                val send = Intent(Intent.ACTION_SEND).setType("application/json")
                    .putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                send.clipData = ClipData.newRawUri(name(),uri)
                context.startActivity(Intent.createChooser(send,null))
            }.onFailure { report(exportError) }
        }
    }

    if (document.loading) {
        FormDialog(onDismissRequest = document.clear,
            title = { Text(stringResource(R.string.settings_reading_backup)) },
            text = { LoadingLine() },
            confirmButton = { TextAction(onClick = document.clear) { Text(stringResource(R.string.cancel)) } })
    }
    document.config?.let { backup ->
        var useBackupIcon by remember(backup, local.appearance.appIcon) { mutableStateOf(false) }
        var saving by remember(backup) { mutableStateOf(false) }
        var failure by remember(backup) { mutableStateOf<String?>(null) }
        fun save(transform: (Config) -> Config) {
            if (saving) return
            saving = true
            failure = null
            scope.launch {
                runCatching { store.update(transform) }.fold(
                    { document.clear(); report(imported) },
                    { failure = if (it is SetupLimitExceeded) mergeLimit else importError })
                saving = false
            }
        }
        fun replace(authenticated: Boolean) = save { current ->
            check(authenticated || !backup.security.enabled || current.security.enabled)
            backup.forRestore(current, useBackupIcon)
        }
        FormDialog(onDismissRequest = { if (!saving) document.clear() },
            title = { Text(stringResource(R.string.restore_backup)) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                DetailGrid(listOf(
                    DetailValue(R.string.setups, backup.setups.joinToString { it.name }),
                    DetailValue(R.string.services, backup.setups.sumOf { it.services.size }.toString()),
                    DetailValue(R.string.health_checks, backup.setups.sumOf { it.checks.size }.toString()),
                    DetailValue(R.string.settings_custom_themes, backup.appearance.customThemes.size.toString()),
                ))
                Text(stringResource(R.string.import_scope), style = MaterialTheme.typography.bodyMedium)
                if (document.hasAppIcon && backup.appearance.appIcon != local.appearance.appIcon) {
                    ToggleRow(stringResource(R.string.app_icon_restore, stringResource(backup.appearance.appIcon.label)),
                        useBackupIcon, { useBackupIcon = it }, enabled = !saving)
                }
                if (failure == null && local.setups.size >= MAX_SETUPS && backup.setups.size == 1)
                    Text(stringResource(R.string.setup_limit), style = MaterialTheme.typography.bodyMedium)
                failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            } }, confirmButton = { TextAction(enabled = !saving, onClick = {
                if (backup.security.enabled && !store.config.value.security.enabled) {
                    if (deviceSecure) authenticate { replace(true) } else failure = credentialNeeded
                } else replace(false)
            }) { Text(stringResource(R.string.replace_all), color = MaterialTheme.colorScheme.error) } }, dismissButton = {
                if (backup.setups.size == 1) TextAction(enabled = !saving && local.setups.size < MAX_SETUPS,
                    onClick = { save { it.addAsNewSetup(backup) } }) { Text(stringResource(R.string.setup_import_add)) }
                TextAction(enabled = !saving, onClick = { save { mergeBackup(it, backup) } }) {
                    Text(stringResource(R.string.merge_backup))
                }
            })
    }
    return BackupActions({ exportFile.launch(name()) }, ::share, document.choose)
}
