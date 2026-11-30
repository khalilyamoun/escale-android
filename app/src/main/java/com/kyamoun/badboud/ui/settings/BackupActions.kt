package com.kyamoun.badboud.ui.settings

import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.net.toUri
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.kyamoun.badboud.ui.theme.TextAction
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.ui.components.LoadingLine
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.DetailGrid
import com.kyamoun.badboud.ui.components.FormDialog
import com.kyamoun.badboud.ui.components.DetailValue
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
    var previewUri by rememberSaveable { mutableStateOf<String?>(null) }
    var preview by remember(previewUri) { mutableStateOf<Config?>(null) }
    val invalid = stringResource(R.string.invalid_backup)
    val tooLarge = stringResource(R.string.backup_too_large)
    val importError = stringResource(R.string.import_failed)
    val exportError = stringResource(R.string.export_failed)
    val exported = stringResource(R.string.export_complete)
    val imported = stringResource(R.string.import_complete)
    val credentialNeeded = stringResource(R.string.backup_needs_credential)
    fun name() = "badboud-config-${LocalDate.now()}.json"
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            runCatching { withContext(Dispatchers.IO) {
                store.awaitWrites()
                val data = ConfigCodec.encode(store.config.value)
                checkNotNull(context.contentResolver.openOutputStream(uri,"wt")).bufferedWriter().use { it.write(data) }
            } }.fold({ report(exported) }, { report(exportError) })
        }
    }
    val read = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        previewUri = uri?.toString()
    }
    LaunchedEffect(previewUri) {
        val source = previewUri ?: return@LaunchedEffect
        try {
            preview = withContext(Dispatchers.IO) {
                checkNotNull(context.contentResolver.openInputStream(source.toUri())).use { ConfigCodec.decode(it) }
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: ConfigCodec.BackupTooLarge) {
            previewUri = null
            report(tooLarge)
        } catch (_: Exception) {
            previewUri = null
            report(invalid)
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

    if (previewUri != null && preview == null) {
        FormDialog(onDismissRequest = { previewUri = null },
            title = { Text(stringResource(R.string.settings_reading_backup)) },
            text = { LoadingLine() },
            confirmButton = { TextAction(onClick = { previewUri = null }) { Text(stringResource(R.string.cancel)) } })
    }
    preview?.let { backup ->
        fun save(merge: Boolean) {
            scope.launch {
                runCatching { store.update { if (merge) mergeBackup(it,backup) else backup } }
                    .fold({ previewUri = null; report(imported) }, { report(importError) })
            }
        }
        FormDialog(onDismissRequest = { previewUri = null }, title = { Text(stringResource(R.string.restore_backup)) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                DetailGrid(listOf(
                    DetailValue(R.string.services, backup.services.size.toString()),
                    DetailValue(R.string.health_checks, backup.checks.size.toString()),
                    DetailValue(R.string.settings_custom_themes, backup.appearance.customThemes.size.toString()),
                ))
                Text(stringResource(R.string.import_scope), style = MaterialTheme.typography.bodyMedium)
            } }, confirmButton = { TextAction(onClick = {
                if (backup.security.enabled && !store.config.value.security.enabled) {
                    if (deviceSecure) authenticate { save(false) } else report(credentialNeeded)
                } else save(false)
            }) { Text(stringResource(R.string.replace_all), color = MaterialTheme.colorScheme.error) } }, dismissButton = {
                TextAction(onClick = { save(true) }) { Text(stringResource(R.string.merge_backup)) }
            })
    }
    return BackupActions({ exportFile.launch(name()) }, ::share, {
        read.launch(arrayOf("application/json","text/plain","application/octet-stream"))
    })
}
