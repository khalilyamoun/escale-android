package com.kyamoun.badboud.ui.components

import android.content.Intent
import android.net.VpnService
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.ui.theme.TextAction
import com.kyamoun.badboud.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class InstalledApp(val label: String, val packageName: String, val vpn: Boolean)

@Composable
fun AppPickerDialog(vpnFirst: Boolean, onPick: (String?) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<InstalledApp>>(emptyList()) }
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
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.choose_app)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(search, { search = it }, label = { Text(stringResource(R.string.search)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                TextAction(onClick = { onPick(null) }) { Text(stringResource(R.string.none)) }
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(apps.filter { it.label.contains(search,true) || it.packageName.contains(search,true) },
                        key = { it.packageName }) { app ->
                        Column(Modifier.fillMaxWidth().clickable { onPick(app.packageName) }.padding(vertical = 12.dp)) {
                            Text(app.label)
                            Text(app.packageName, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }, confirmButton = { TextAction(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } })
}
