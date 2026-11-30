package com.kyamoun.badboud.ui.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.kyamoun.badboud.ui.theme.TextAction
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.UsagePreferences
import com.kyamoun.badboud.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PrivacySettings(services: AppServices, prefs: UsagePreferences, onExternal: (Boolean)->Unit, report:(String)->Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirm by rememberSaveable { mutableStateOf(false) }
    var granted by remember { mutableStateOf(false) }
    var resume by remember { mutableIntStateOf(0) }
    val failed = stringResource(R.string.usage_failed)
    LifecycleResumeEffect(Unit) { resume++; onPauseOrDispose {} }
    LaunchedEffect(resume,prefs.includeExternal) {
        granted = withContext(Dispatchers.IO) { services.usage.hasUsageAccess() }
        try { services.usage.setExternalPolling(prefs.includeExternal && granted) }
        catch (_: java.io.IOException) { report(failed) }
    }
    fun requestAccess() {
        runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }.onFailure { report(failed) }
    }
    FormColumn {
        ToggleRow(stringResource(R.string.usage_external), prefs.includeExternal, {
            onExternal(it)
            if (it && !granted) requestAccess()
        }, detail = stringResource(R.string.help_usage_access))
        if (prefs.includeExternal && !granted) ActionRow(stringResource(R.string.usage_grant),::requestAccess)
        ActionRow(stringResource(R.string.usage_clear), stringResource(R.string.help_clear_history),
            danger = true) { confirm = true }
    }
    if (confirm) FormDialog(onDismissRequest={ confirm=false },title={ Text(stringResource(R.string.usage_clear_question)) },
        confirmButton={ TextAction(onClick={
            confirm=false
            scope.launch { runCatching { services.usage.clear() }.onFailure { report(failed) } }
        }) { Text(stringResource(R.string.usage_clear), color = MaterialTheme.colorScheme.error) } },
        dismissButton={ TextAction(onClick={ confirm=false }) { Text(stringResource(R.string.cancel)) } })
}
