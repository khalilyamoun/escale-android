package com.kyamoun.badboud.ui.components

import android.content.Intent
import android.net.VpnService
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.kyamoun.badboud.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class InstalledApp(val label: String, val packageName: String, val vpn: Boolean)

@Composable
fun AppPickerDialog(vpnFirst: Boolean, onPick: (String?) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<InstalledApp>?>(null) }
    var search by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val vpnPackages = pm.queryIntentServices(Intent(VpnService.SERVICE_INTERFACE), 0)
                .map { it.serviceInfo.packageName }.toSet()
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { InstalledApp(it.loadLabel(pm).toString(), it.activityInfo.packageName,
                    it.activityInfo.packageName in vpnPackages) }
                .distinctBy { it.packageName }
                .let { all -> if (vpnFirst) all.filter { it.vpn }.ifEmpty { all } else all }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
        }
    }
    val matches = remember(apps, search) {
        apps?.filter { it.label.contains(search, true) || it.packageName.contains(search, true) }
    }
    AppChoiceDialog(search, { search = it }, onDismiss) {
        item { AppChoiceRow(stringResource(if (vpnFirst) R.string.system_vpn_settings else R.string.none), null, onClick = { onPick(null) }) }
        when {
            matches == null -> item { LoadingLine() }
            matches.isEmpty() -> item {
                EmptyState(stringResource(if (search.isBlank()) R.string.drawer_no_available_apps else R.string.no_matching_apps))
            }
            else -> items(matches, key = { it.packageName }) { app ->
                AppChoiceRow(app.label, app.packageName, onClick = { onPick(app.packageName) })
            }
        }
    }
}
