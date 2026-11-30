package com.kyamoun.badboud.ui.launcher

import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.launcher.InstalledAppDetails
import com.kyamoun.badboud.ui.components.*
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppDetailsSheet(services: AppServices, app: DrawerApp, allowPin: Boolean, pinned: Boolean,
                             onDismiss: ()->Unit, onInfo: ()->Unit, onUninstall: ()->Unit,
                             onAddService: ()->Unit, onPin: ()->Unit) {
    val config by services.configStore.config.collectAsStateWithLifecycle()
    var details by remember(app.id, app.iconRevision) { mutableStateOf<InstalledAppDetails?>(null) }
    var loading by remember(app.id, app.iconRevision) { mutableStateOf(true) }
    LaunchedEffect(app.id, app.iconRevision) {
        details = services.launcherApps.details(app)
        loading = false
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val last by produceState<Long?>(null, app.id, allowPin, config.activeSetupId, config.privacy.includeExternal, lifecycle) {
        value = null
        if (allowPin) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val external = config.privacy.includeExternal
            if (external) services.usage.snapshot(config.activeSetupId, true, services.launcherApps.inventory.value.apps)
            value = services.usage.counts(config.activeSetupId, ItemKind.App, app.id, external).last
        }
    }
    val locale=LocalConfiguration.current.locales[0]
    val formatter=remember(locale) { DateFormat.getDateTimeInstance(DateFormat.MEDIUM,DateFormat.SHORT,locale) }
    val missing=stringResource(R.string.q_no_value)
    fun date(value: Long?) = value?.let { formatter.format(Date(it)) } ?: missing
    val context=LocalContext.current
    ModalBottomSheet(onDismissRequest=onDismiss,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=20.dp,vertical=8.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
                AppImage(services,app)
                Column(Modifier.weight(1f)) {
                    Text(app.label,style=MaterialTheme.typography.titleLarge)
                    EndpointText(app.pin.packageName)
                }
            }
            if (loading) EmptyState(stringResource(R.string.drawer_loading_details))
            else DetailGrid(buildList {
                add(DetailValue(R.string.app_version,details?.version ?: missing))
                add(DetailValue(R.string.app_apk_size,details?.apkBytes?.let { Formatter.formatFileSize(context,it) } ?: missing))
                add(DetailValue(R.string.app_installed,date(details?.installed)))
                add(DetailValue(R.string.app_updated,date(details?.updated)))
                if(allowPin) add(DetailValue(R.string.last_opened,date(last)))
            })
            HorizontalDivider()
            Column {
                if (allowPin) SheetAction(R.string.drawer_add_service, LineGlyph.Add, onClick = onAddService)
                SheetAction(R.string.launcher_app_info,LineGlyph.Info,onClick=onInfo)
                if(allowPin) SheetAction(if(pinned) R.string.unpin_from_home else R.string.pin_dock,LineGlyph.Pin,onClick=onPin)
                SheetAction(R.string.launcher_uninstall, LineGlyph.Delete, danger = true, onClick = onUninstall)
            }
        }
    }
}
