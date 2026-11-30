package com.kyamoun.badboud.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.Config
import com.kyamoun.badboud.domain.ConfigCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class BackupDocument(
    val uri: String?,
    val config: Config?,
    val error: Int?,
    val choose: () -> Unit,
    val clear: () -> Unit,
) {
    val loading get() = uri != null && config == null && error == null
}

/** Retain only the URI across recreation. Both import flows use the same bounded, validating reader. */
@Composable
internal fun rememberBackupDocument(): BackupDocument {
    val resolver = LocalContext.current.contentResolver
    var uri by rememberSaveable { mutableStateOf<String?>(null) }
    var readCount by rememberSaveable { mutableIntStateOf(0) }
    var config by remember(uri, readCount) { mutableStateOf<Config?>(null) }
    var error by remember(uri, readCount) { mutableStateOf<Int?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { choice ->
        if (choice != null) {
            uri = choice.toString()
            readCount++
        }
    }
    LaunchedEffect(uri, readCount) {
        val source = uri ?: return@LaunchedEffect
        try {
            config = withContext(Dispatchers.IO) {
                checkNotNull(resolver.openInputStream(source.toUri())).use { ConfigCodec.decode(it) }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: ConfigCodec.BackupTooLarge) {
            error = R.string.backup_too_large
        } catch (_: Exception) {
            error = R.string.invalid_backup
        }
    }
    return BackupDocument(uri, config, error,
        { launcher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
        { uri = null })
}
