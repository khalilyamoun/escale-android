package com.kyamoun.badboud.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.ExperimentalActivityApi
import androidx.activity.compose.PredictiveBackHandler
import android.Manifest
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.automation.AutomationScreen
import com.kyamoun.badboud.ui.components.*
import com.kyamoun.badboud.ui.health.HealthScreen
import com.kyamoun.badboud.ui.home.HomeScreen
import com.kyamoun.badboud.ui.service.ServiceEditor
import com.kyamoun.badboud.ui.settings.*
import com.kyamoun.badboud.ui.setup.SetupScreen
import com.kyamoun.badboud.ui.theme.BadboudTheme
import com.kyamoun.badboud.vpn.VpnResult
import com.kyamoun.badboud.vpn.guidedIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Screen { Home, Setup, Service, Health, Automation, Settings, Flame }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalActivityApi::class)
@Composable
fun BadboudRoot(services: AppServices, sharedUrl: String? = null, initialVpnScreen: Boolean = false,
                onShareConsumed: () -> Unit = {}, onAutomationConsumed: () -> Unit = {}) {
    val context = LocalContext.current
    val config by services.configStore.config.collectAsStateWithLifecycle()
    val runtime by services.stateStore.state.collectAsStateWithLifecycle()
    val network by services.vpnMonitor.state.collectAsStateWithLifecycle()
    val results by services.healthChecker.results.collectAsStateWithLifecycle()
    val refreshing by services.healthChecker.refreshing.collectAsStateWithLifecycle()
    val storageError by services.configStore.error.collectAsStateWithLifecycle()
    var screen by rememberSaveable { mutableStateOf(if (runtime.setupComplete) Screen.Home else Screen.Setup) }
    var returnScreen by rememberSaveable { mutableStateOf(Screen.Home) }
    var setupStep by rememberSaveable { mutableIntStateOf(0) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var editorSession by rememberSaveable { mutableLongStateOf(0L) }
    var sharedDraft by rememberSaveable { mutableStateOf<String?>(null) }
    var menuService by remember { mutableStateOf<Service?>(null) }
    var deleting by remember { mutableStateOf<Service?>(null) }
    var imported by remember { mutableStateOf<Config?>(null) }
    var homeMenu by remember { mutableStateOf(false) }
    var editOrder by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var pendingTimer by remember { mutableStateOf<Int?>(null) }
    var openFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current
    var foreground by remember { mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }

    fun report(message: String) { scope.launch { snackbar.showSnackbar(message) } }
    fun update(transform: (Config) -> Config) {
        scope.launch {
            runCatching { services.configStore.update(transform) }
                .onFailure { report(it.message ?: context.getString(R.string.save_failed)) }
        }
    }
    fun refresh() { scope.launch { services.healthChecker.refresh(services.configStore.config.value.checks); openFailed = false } }
    fun showVpnResult(result: VpnResult) {
        when(result) {
            VpnResult.Sent -> report(context.getString(R.string.vpn_action_complete))
            is VpnResult.Failed -> report(result.reason)
            is VpnResult.NeedsUser -> {
                report(result.message)
                runCatching { context.startActivity(result.intent) }.onFailure {
                    runCatching { context.startActivity(guidedIntent(context,services.vpnRegistry.selected().packageName)) }
                        .onFailure { failure -> report(failure.message ?: context.getString(R.string.cannot_open_app)) }
                }
            }
        }
    }
    fun vpn(on: Boolean) {
        if (!busy) scope.launch {
            busy = true
            try {
                services.configStore.awaitWrites()
                showVpnResult(services.automation.setVpn(on,"manual",foreground = true))
            }
            finally { busy = false }
        }
    }
    fun runTimer(minutes: Int) {
        if (!busy) scope.launch {
            busy = true
            try {
                services.configStore.awaitWrites()
                showVpnResult(services.automation.quickTimer(minutes,foreground = true))
            }
            finally { busy = false }
        }
    }
    val timerPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        pendingTimer?.let(::runTimer); pendingTimer = null
    }
    fun timer(minutes: Int) {
        if (Build.VERSION.SDK_INT >= 33 && !NotificationManagerCompat.from(context).areNotificationsEnabled())
            pendingTimer = minutes
        else runTimer(minutes)
    }
    fun addService() { editorSession++; editingId = null; sharedDraft = null; returnScreen = screen; screen = Screen.Service }
    fun openService(service: Service, browser: Boolean = false) {
        scope.launch { services.automation.recordActivity() }
        val launched = runCatching {
            val app = if (!browser) service.appPackage?.let(context.packageManager::getLaunchIntentForPackage) else null
            when {
                app != null -> context.startActivity(app)
                browser -> context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(service.url)))
                else -> CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context,Uri.parse(service.url))
            }
        }
        if (launched.isFailure) {
            val fallback = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(service.url))) }
            if (fallback.isFailure) {
                openFailed = service.needsVpn
                report(context.getString(R.string.service_open_failed))
            }
        }
    }
    fun saveCheck(check: HealthCheck) { update { current ->
        current.copy(checks = if (current.checks.any { it.id == check.id }) current.checks.map {
            if (it.id == check.id) check else it
        } else (current.checks + check).take(10))
    } }
    fun deleteCheck(id: String) { update { current -> current.copy(checks = current.checks.filterNot { it.id == id },
        services = current.services.map { if (it.checkId == id) it.copy(checkId = null) else it }) } }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                val content = ConfigCodec.encode(services.configStore.config.value)
                withContext(Dispatchers.IO) {
                    checkNotNull(context.contentResolver.openOutputStream(uri,"wt")).use {
                        it.write(content.toByteArray(Charsets.UTF_8))
                    }
                }
            }.onSuccess { report(context.getString(R.string.export_complete)) }
                .onFailure { report(it.message ?: context.getString(R.string.export_failed)) }
        }
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                        val bytes = input.readBytesLimited(2 * 1024 * 1024)
                        ConfigCodec.decode(bytes.toString(Charsets.UTF_8))
                    }
                }
            }.onSuccess { imported = it }.onFailure { report(it.message ?: context.getString(R.string.import_failed)) }
        }
    }
    LaunchedEffect(sharedUrl) {
        if (sharedUrl != null) {
            editorSession++
            editingId = null; sharedDraft = sharedUrl
            returnScreen = if (runtime.setupComplete) Screen.Home else Screen.Setup
            screen = Screen.Service; onShareConsumed()
        }
    }
    LaunchedEffect(initialVpnScreen) { if (initialVpnScreen) { screen = Screen.Automation; onAutomationConsumed() } }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _,event ->
            if (event == Lifecycle.Event.ON_START) {
                foreground = true; scope.launch { services.automation.onForeground() }
            } else if (event == Lifecycle.Event.ON_STOP) {
                foreground = false; scope.launch { services.automation.onBackground() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (foreground) scope.launch { services.automation.onForeground() }
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(foreground,config.checks) { if (foreground) services.healthChecker.refresh(config.checks) }
    LaunchedEffect(foreground,screen) {
        if (foreground && screen == Screen.Home) while (true) {
            delay(30_000)
            services.healthChecker.refresh(services.configStore.config.value.checks)
        }
    }
    LaunchedEffect(foreground) {
        if (foreground) services.vpnMonitor.state.map { it.vpnActive }.distinctUntilChanged().drop(1).collectLatest {
            delay(5_000)
            services.healthChecker.refresh(services.configStore.config.value.checks)
        }
    }
    val goBack = {
        screen = when(screen) {
            Screen.Service -> returnScreen
            Screen.Flame -> returnScreen
            else -> if (runtime.setupComplete) Screen.Home else Screen.Setup
        }
    }
    PredictiveBackHandler(screen != Screen.Home && screen != Screen.Setup) { progress ->
        try { progress.collect { }; goBack() } catch (_: CancellationException) { /* Gesture cancelled. */ }
    }
    val banner = BannerSelector.select(BannerInput(network.hasNetwork,network.internetValidated,
        config.vpn.required && config.vpn.provider != VpnProviderId.None,network.vpnActive,
        config.automation.suggestVpn,config.checks.map { check -> results[check.id] ?:
            HealthResult(check.id,null,null,0,0) },openFailed))
    BadboudTheme(config.appearance) {
        Scaffold(topBar = {
            TopAppBar(title = { Text(when(screen) {
                Screen.Home -> stringResource(R.string.app_name)
                Screen.Setup -> stringResource(R.string.setup_step,setupStep + 1)
                Screen.Service -> stringResource(if (editingId == null) R.string.add_service else R.string.edit_service)
                Screen.Health -> stringResource(R.string.health_checks)
                Screen.Automation -> stringResource(R.string.vpn_automation)
                Screen.Settings -> stringResource(R.string.settings)
                Screen.Flame -> stringResource(R.string.import_flame)
            }) },navigationIcon = {
                if (screen != Screen.Home && screen != Screen.Setup) IconButton(onClick = goBack) { LineIcon(LineGlyph.Back,description = stringResource(R.string.back)) }
            },actions = {
                if (screen == Screen.Home) {
                    IconButton(onClick = ::refresh) { LineIcon(LineGlyph.Refresh,description = stringResource(R.string.refresh)) }
                    IconButton(onClick = ::addService) { LineIcon(LineGlyph.Add,description = stringResource(R.string.add_service)) }
                    Box {
                        IconButton(onClick = { homeMenu = true }) { LineIcon(LineGlyph.More,description = stringResource(R.string.more_actions)) }
                        DropdownMenu(homeMenu,{ homeMenu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.health_checks)) },onClick = { homeMenu = false; screen = Screen.Health })
                            DropdownMenuItem(text = { Text(stringResource(R.string.vpn_automation)) },onClick = { homeMenu = false; screen = Screen.Automation })
                            DropdownMenuItem(text = { Text(stringResource(R.string.settings)) },onClick = { homeMenu = false; screen = Screen.Settings })
                            DropdownMenuItem(text = { Text(stringResource(if (editOrder) R.string.done else R.string.reorder)) },
                                onClick = { homeMenu = false; editOrder = !editOrder })
                        }
                    }
                }
            })
        },snackbarHost = { SnackbarHost(snackbar) }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (storageError != null) Surface(color = MaterialTheme.colorScheme.errorContainer) {
                    Text(stringResource(R.string.storage_recovery),Modifier.fillMaxWidth().padding(12.dp),
                        style = MaterialTheme.typography.bodySmall)
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Box(Modifier.weight(1f)) {
                    when(screen) {
                        Screen.Home -> HomeScreen(services,config,results,network.hasNetwork,network.internetValidated,
                            network.vpnActive,refreshing,busy,editOrder,banner,::refresh,::vpn,::timer,
                            { screen = Screen.Health },{ openService(it) },{ menuService = it },{ id,delta ->
                                update { current ->
                                    val service = current.services.firstOrNull { it.id == id }
                                    val siblings = current.services.filter { !current.appearance.showGroups || it.groupId == service?.groupId }
                                    val from = siblings.indexOfFirst { it.id == id }
                                    val to = (from + delta).coerceIn(0,(siblings.size - 1).coerceAtLeast(0))
                                    if (from < 0 || from == to) current else {
                                        val moved = siblings.toMutableList().apply { add(to,removeAt(from)) }
                                        var index = 0
                                        current.copy(services = current.services.map {
                                            if (!current.appearance.showGroups || it.groupId == service?.groupId) moved[index++] else it
                                        })
                                    }
                                }
                            })
                        Screen.Setup -> SetupScreen(services,config,setupStep,{ setupStep = it },{
                            scope.launch { services.stateStore.update { it.copy(setupComplete = true) }; screen = Screen.Home }
                        },::update,::addService,{ importFile.launch(arrayOf("application/json","text/plain","application/octet-stream")) },{
                            returnScreen = Screen.Setup; screen = Screen.Flame
                        },results,refreshing,::refresh,::saveCheck,::deleteCheck)
                        Screen.Service -> key(editorSession) { ServiceEditor(services,config,config.services.find { it.id == editingId },sharedDraft,
                            { service,group ->
                                scope.launch {
                                    runCatching { services.configStore.update { current -> current.copy(
                                        services = if (current.services.any { it.id == service.id }) current.services.map {
                                            if (it.id == service.id) service else it
                                        } else current.services + service,
                                        groups = if (group != null && current.groups.none { it.id == group.id }) current.groups + group else current.groups)
                                    } }.onSuccess { screen = returnScreen; sharedDraft = null }
                                        .onFailure { report(it.message ?: context.getString(R.string.save_failed)) }
                                }
                            },editingId?.let { id -> { deleting = config.services.find { it.id == id } } }) }
                        Screen.Health -> HealthScreen(config.checks,results,config.services.firstOrNull()?.url,
                            refreshing,::refresh,::saveCheck,::deleteCheck)
                        Screen.Automation -> AutomationScreen(services,config,{ value -> update { it.copy(vpn = value) } },
                            { value -> update { it.copy(automation = value) } },busy,{ vpn(true) },{ vpn(false) },::timer)
                        Screen.Settings -> SettingsScreen(config,context.packageManager.getPackageInfo(context.packageName,0).versionName.orEmpty(),
                            { value -> update { it.copy(appearance = value) } },{ groups -> update { current -> current.copy(groups = groups,
                                services = current.services.map { if (groups.none { group -> group.id == it.groupId }) it.copy(groupId = null) else it }) } },
                            { export.launch("badboud-config.json") },{ importFile.launch(arrayOf("application/json","text/plain","application/octet-stream")) },
                            { returnScreen = Screen.Settings; screen = Screen.Flame },{
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(context.getString(R.string.source_url)))) }
                            })
                        Screen.Flame -> FlameScreen(services,config.vpn.required,{ vpn(true) },{ chosen,groups ->
                            scope.launch {
                                runCatching { services.configStore.update { current ->
                                    FlameMapper.merge(current,FlamePreview(groups,chosen),chosen.map { it.id }.toSet())
                                } }.onSuccess { screen = returnScreen; report(context.getString(R.string.import_complete)) }
                                    .onFailure { report(it.message ?: context.getString(R.string.import_failed)) }
                            }
                        })
                    }
                }
            }
        }
        menuService?.let { service ->
            AlertDialog(onDismissRequest = { menuService = null },title = { Text(service.name) },text = {
                Column {
                    TextButton(onClick = { menuService = null; openService(service,true) }) { Text(stringResource(R.string.open_browser)) }
                    TextButton(onClick = { menuService = null; editorSession++; editingId = service.id; sharedDraft = null; returnScreen = Screen.Home; screen = Screen.Service }) {
                        Text(stringResource(R.string.edit))
                    }
                    TextButton(onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText(service.name,service.url)); menuService = null
                    }) { Text(stringResource(R.string.copy_url)) }
                    TextButton(onClick = { menuService = null; deleting = service }) { Text(stringResource(R.string.delete),color = MaterialTheme.colorScheme.error) }
                }
            },confirmButton = { TextButton(onClick = { menuService = null }) { Text(stringResource(R.string.close)) } })
        }
        deleting?.let { service ->
            AlertDialog(onDismissRequest = { deleting = null },title = { Text(stringResource(R.string.delete_service,service.name)) },
                confirmButton = { TextButton(onClick = {
                    scope.launch {
                        runCatching { services.configStore.update { it.copy(services = it.services.filterNot { s -> s.id == service.id }) } }
                            .onSuccess { deleting = null; if (screen == Screen.Service) screen = returnScreen }
                            .onFailure { report(it.message ?: context.getString(R.string.save_failed)) }
                    }
                }) { Text(stringResource(R.string.delete),color = MaterialTheme.colorScheme.error) } },
                dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } })
        }
        if (pendingTimer != null) AlertDialog(onDismissRequest = { pendingTimer = null },
            title = { Text(stringResource(R.string.quick_timer)) },
            text = { Text(stringResource(R.string.notification_reason)) },
            confirmButton = { TextButton(onClick = {
                timerPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }) { Text(stringResource(R.string.allow_notifications)) } },
            dismissButton = { TextButton(onClick = { pendingTimer?.let(::runTimer); pendingTimer = null }) {
                Text(stringResource(R.string.start_timer))
            } })
        imported?.let { backup ->
            AlertDialog(onDismissRequest = { imported = null },title = { Text(stringResource(R.string.restore_backup)) },
                text = { Text(stringResource(R.string.backup_summary,backup.services.size,backup.groups.size,backup.checks.size)) },
                confirmButton = { TextButton(onClick = {
                    scope.launch {
                        runCatching { services.configStore.replace(backup) }.onSuccess {
                            imported = null; report(context.getString(R.string.import_complete))
                        }.onFailure { report(it.message ?: context.getString(R.string.import_failed)) }
                    }
                }) { Text(stringResource(R.string.restore)) } },
                dismissButton = { TextButton(onClick = { imported = null }) { Text(stringResource(R.string.cancel)) } })
        }
    }
}

private fun java.io.InputStream.readBytesLimited(limit: Int): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        require(output.size() + count <= limit) { "Backup is too large" }
        output.write(buffer,0,count)
    }
    return output.toByteArray()
}
