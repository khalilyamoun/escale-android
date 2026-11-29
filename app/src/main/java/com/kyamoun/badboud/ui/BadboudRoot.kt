package com.kyamoun.badboud.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import com.kyamoun.badboud.ui.theme.TextAction
import com.kyamoun.badboud.BuildConfig
import androidx.activity.ExperimentalActivityApi
import androidx.activity.compose.PredictiveBackHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.automation.AutomationScreen
import com.kyamoun.badboud.ui.automation.vpnActions
import com.kyamoun.badboud.ui.components.*
import com.kyamoun.badboud.ui.health.HealthScreen
import com.kyamoun.badboud.ui.home.*
import com.kyamoun.badboud.ui.launcher.LauncherSettings
import com.kyamoun.badboud.ui.quality.*
import com.kyamoun.badboud.ui.theme.LocalTheme
import com.kyamoun.badboud.ui.service.ServiceEditor
import com.kyamoun.badboud.ui.settings.*
import com.kyamoun.badboud.ui.setup.SetupScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Screen { Home, Setup, Service, Health, Automation, Settings, Flame, Appearance, Launcher, Privacy, Quality }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalActivityApi::class)
@Composable
fun BadboudRoot(services: AppServices, sharedUrl: String? = null, initialVpnScreen: Boolean = false,
                onShareConsumed: () -> Unit, onAutomationConsumed: () -> Unit,
                deviceSecure: Boolean, onLockChange: (Boolean) -> Unit, onOpenDrawer: () -> Unit,
                launcherMode: Boolean, requestAuthentication: (() -> Unit) -> Unit) {
    val resources = LocalResources.current
    val context = LocalContext.current
    val config by services.configStore.config.collectAsStateWithLifecycle()
    val runtime by services.stateStore.state.collectAsStateWithLifecycle()
    val network by services.vpnMonitor.state.collectAsStateWithLifecycle()
    val results by services.healthChecker.results.collectAsStateWithLifecycle()
    val probes by services.probes.history.collectAsStateWithLifecycle()
    val refreshing by services.healthChecker.refreshing.collectAsStateWithLifecycle()
    val storageError by services.configStore.error.collectAsStateWithLifecycle()
    var screen by rememberSaveable { mutableStateOf(if (runtime.setupComplete) Screen.Home else Screen.Setup) }
    var returnScreen by rememberSaveable { mutableStateOf(Screen.Home) }
    var setupStep by rememberSaveable { mutableIntStateOf(0) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var editorSession by rememberSaveable { mutableLongStateOf(0L) }
    var sharedDraft by rememberSaveable { mutableStateOf<String?>(null) }
    var menuService by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    var moving by rememberSaveable { mutableStateOf<String?>(null) }
    var homeMenu by remember { mutableStateOf(false) }
    var editOrder by rememberSaveable { mutableStateOf(false) }
    var lanRevision by remember { mutableIntStateOf(0) }
    var openFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current

    fun report(message: String) { scope.launch { snackbar.showSnackbar(message) } }
    fun update(transform: (Config) -> Config) {
        services.scope.launch {
            runCatching { services.configStore.update(transform) }
                .onFailure { report(it.message ?: resources.getString(R.string.save_failed)) }
        }
    }
    val monitor = dashboardRefresh(services,config,visible=true,home=screen == Screen.Home)
    fun refresh() { openFailed = false; monitor.all() }
    fun undoMove(action: () -> Unit) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            if (snackbar.showSnackbar(resources.getString(R.string.move_complete),resources.getString(R.string.undo_move),
                    duration=SnackbarDuration.Long) == SnackbarResult.ActionPerformed) action()
        }
    }
    val backup = backupActions(services,deviceSecure,requestAuthentication,::report)
    val vpnActions = vpnActions(services, ::report)
    fun addService() { editorSession++; editingId = null; sharedDraft = null; returnScreen = screen; screen = Screen.Service }
    fun openService(service: Service, browser: Boolean = false) {
        services.scope.launch { services.automation.recordActivity() }
        scope.launch {
            val app = if (browser || service.appPackage == null) null else withContext(Dispatchers.IO) {
                runCatching { context.packageManager.getLaunchIntentForPackage(service.appPackage) }.getOrNull()
            }
            if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@launch
            val url = service.url.toUri()
            val launched = runCatching {
                when {
                    app != null -> context.startActivity(app)
                    browser -> context.startActivity(Intent(Intent.ACTION_VIEW, url))
                    else -> CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, url)
                }
            }
            if (launched.isFailure && runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url)) }.isFailure) {
                openFailed = service.needsVpn
                report(resources.getString(R.string.service_open_failed))
            } else services.recordOpen(service.id,ItemKind.Service)
        }
    }
    fun saveCheck(check: HealthCheck) { update { current ->
        current.copy(checks = if (current.checks.any { it.id == check.id }) current.checks.map {
            if (it.id == check.id) check else it
        } else (current.checks + check).take(10))
    } }
    fun deleteCheck(id: String) { update { current -> current.copy(checks = current.checks.filterNot { it.id == id },
        services = current.services.map { if (it.checkId == id) it.copy(checkId = null) else it }) } }

    LaunchedEffect(sharedUrl) {
        if (sharedUrl != null) {
            editorSession++
            editingId = null; sharedDraft = sharedUrl
            returnScreen = if (runtime.setupComplete) Screen.Home else Screen.Setup
            screen = Screen.Service; onShareConsumed()
        }
    }
    LaunchedEffect(initialVpnScreen) { if (initialVpnScreen) { screen = Screen.Automation; onAutomationConsumed() } }
    val goBack = {
        screen = when(screen) {
            Screen.Service -> returnScreen
            Screen.Flame -> returnScreen
            Screen.Appearance, Screen.Launcher, Screen.Privacy, Screen.Quality -> Screen.Settings
            else -> if (runtime.setupComplete) Screen.Home else Screen.Setup
        }
    }
    PredictiveBackHandler(screen != Screen.Home && (screen != Screen.Setup || setupStep > 0)) { progress ->
        try { progress.collect { }; if (screen == Screen.Setup) setupStep-- else goBack() } catch (_: CancellationException) { /* Gesture cancelled. */ }
    }
    val banner = BannerSelector.select(BannerInput(network.hasNetwork,network.internetValidated,
        config.vpn.required && config.vpn.provider != VpnProviderId.None,network.vpnActive,
        config.automation.suggestVpn,config.checks.map { check -> results[check.id] ?:
            HealthResult(check.id,null,null,0,0) },openFailed))
    Scaffold(topBar = {
        TopAppBar(title = { Text(when(screen) {
            Screen.Home -> stringResource(R.string.app_name)
            Screen.Setup -> stringResource(R.string.setup_step,setupStep + 1)
            Screen.Service -> stringResource(if (editingId == null) R.string.add_service else R.string.edit_service)
            Screen.Health -> stringResource(R.string.health_checks)
            Screen.Automation -> stringResource(R.string.vpn_automation)
            Screen.Settings -> stringResource(R.string.settings)
            Screen.Flame -> stringResource(R.string.import_flame)
            Screen.Appearance -> stringResource(R.string.appearance)
            Screen.Launcher -> stringResource(R.string.launcher_options_title)
            Screen.Privacy -> stringResource(R.string.usage_privacy)
            Screen.Quality -> stringResource(R.string.q_title)
        }) },navigationIcon = {
            if (screen != Screen.Home && screen != Screen.Setup) IconButton(onClick = goBack) { LineIcon(LineGlyph.Back,description = stringResource(R.string.back)) }
        },actions = {
            if (screen == Screen.Home || (launcherMode && screen == Screen.Setup)) {
                TextAction(onClick=onOpenDrawer) { Text(stringResource(R.string.home_apps)) }
            }
            if (screen == Screen.Home) {
                if (editOrder) TextAction(onClick={ editOrder=false }) { Text(stringResource(R.string.done)) }
                IconButton(onClick = ::addService) { LineIcon(LineGlyph.Add,description = stringResource(R.string.add_service)) }
                Box {
                    IconButton(onClick = { homeMenu = true }) { LineIcon(LineGlyph.More,description = stringResource(R.string.more_actions)) }
                    DropdownMenu(homeMenu,{ homeMenu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.refresh)) }, onClick = { homeMenu = false; refresh() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.health_checks)) },onClick = { homeMenu = false; screen = Screen.Health })
                        DropdownMenuItem(text = { Text(stringResource(R.string.vpn_automation)) },onClick = { homeMenu = false; screen = Screen.Automation })
                        DropdownMenuItem(text = { Text(stringResource(R.string.settings)) },onClick = { homeMenu = false; screen = Screen.Settings })
                        DropdownMenuItem(text = { Text(stringResource(if (editOrder) R.string.done else R.string.edit)) },
                            onClick = { homeMenu = false; editOrder = !editOrder })
                    }
                }
            }
        })
    },snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (screen == Screen.Health ||
                (screen == Screen.Home && (config.checks.isNotEmpty() || config.services.isNotEmpty()))) {
                LocalNetworkAccess { lanRevision++; refresh() }
            }
            if (storageError != null) Surface(color = MaterialTheme.colorScheme.errorContainer) {
                Text(stringResource(R.string.storage_recovery),Modifier.fillMaxWidth().padding(12.dp),
                    style = MaterialTheme.typography.bodySmall)
            }
            if (vpnActions.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Box(Modifier.weight(1f)) {
                when(screen) {
                    Screen.Home -> {
                        val row = homeSuggestions(services, config, probes, openFailed || (config.checks.isNotEmpty() &&
                            config.checks.all { results[it.id]?.up == false }), { openService(it) },
                            { key -> update { it.copy(privacy=it.privacy.copy(blocked=it.privacy.blocked + key)) } },
                            { report(resources.getString(R.string.cannot_open_app)) })
                        val position = LocalTheme.current.theme.suggestions.position
                        HomeScreen(services,config,results,network.hasNetwork,network.internetValidated,
                            network.vpnActive,refreshing,vpnActions.busy,editOrder,banner,::refresh,vpnActions.toggle,vpnActions.timer,
                            { screen = Screen.Health },{ openService(it) },{ menuService = it.id },{ editOrder = it },
                            lanRevision,openFailed,onMoveMenu={ moving=it.id },onUndo=::undoMove,
                            qualityIndicator={ QualityIndicator(it,config.connectionQuality,probes[it.id]) },
                            suggestionsTop={ if (position==SuggestionPosition.Top) row() },
                            suggestionsAboveDock={ if (position==SuggestionPosition.AboveDock) row() })
                    }
                    Screen.Setup -> SetupScreen(services,config,setupStep,{ setupStep = it },{
                        scope.launch {
                            runCatching { services.stateStore.update { it.copy(setupComplete = true) } }
                                .onSuccess { screen = Screen.Home }
                                .onFailure { report(resources.getString(R.string.save_failed)) }
                        }
                    },::update,::addService,backup.importFile,{
                        returnScreen = Screen.Setup; screen = Screen.Flame
                    },results,refreshing,::refresh,::saveCheck,::deleteCheck,vpnActions.busy,{ vpnActions.toggle(true) })
                    Screen.Service -> key(editorSession) { ServiceEditor(services,config,config.services.find { it.id == editingId },sharedDraft,
                        { service,group ->
                            scope.launch {
                                runCatching { services.configStore.update { current -> current.copy(
                                    services = if (current.services.any { it.id == service.id }) current.services.map {
                                        if (it.id == service.id) service else it
                                    } else current.services + service,
                                    groups = if (group != null && current.groups.none { it.id == group.id }) current.groups + group else current.groups)
                                } }.onSuccess { screen = returnScreen; sharedDraft = null }
                                    .onFailure { report(it.message ?: resources.getString(R.string.save_failed)) }
                            }
                        },editingId?.let { id -> { deleting = id } }) }
                    Screen.Health -> HealthScreen(config.checks,results,config.services.firstOrNull()?.url,
                        refreshing,::refresh,::saveCheck,::deleteCheck) { id,index ->
                            services.scope.launch { services.configStore.reorder { current ->
                                current.copy(checks=moveItem(current.checks,id,index,HealthCheck::id))
                            } }
                        }
                    Screen.Automation -> AutomationScreen(services,config,{ value -> update { it.copy(vpn = value(it.vpn)) } },
                        { value -> update { it.copy(automation = value(it.automation)) } },vpnActions.busy,{ vpnActions.toggle(true) },{ vpnActions.toggle(false) },vpnActions.timer)
                    Screen.Settings -> SettingsScreen(config,BuildConfig.VERSION_NAME,
                        { value -> update { it.copy(appearance = value(it.appearance)) } },{ transform -> update { current ->
                            val groups = transform(current.groups)
                            current.copy(groups = groups,
                            services = current.services.map { if (groups.none { group -> group.id == it.groupId }) it.copy(groupId = null) else it }) } },
                        backup.export,backup.importFile,
                        { returnScreen = Screen.Settings; screen = Screen.Flame },{
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,resources.getString(R.string.source_url).toUri())) }
                                .onFailure { report(resources.getString(R.string.cannot_open_app)) }
                        }, deviceSecure, config.security.enabled, config.security.afterMinutes, onLockChange,
                        { minutes -> update { it.copy(security = it.security.copy(afterMinutes = minutes)) } },
                        onAppearanceEditor = { screen = Screen.Appearance }, onShare = backup.share, onGroupReorder = { id,index ->
                            services.scope.launch { services.configStore.reorder { current ->
                                current.copy(groups=moveItem(current.groups,id,index,Group::id))
                            } }
                        }, onGroupUndo=::undoMove, extraSettings = {
                            ActionRow(stringResource(R.string.launcher_options_title)) { screen=Screen.Launcher }
                            ActionRow(stringResource(R.string.q_title)) { screen=Screen.Quality }
                            ActionRow(stringResource(R.string.usage_privacy)) { screen=Screen.Privacy }
                            HorizontalDivider()
                        })
                    Screen.Appearance -> ThemeEditorScreen(services,config.appearance,config.services) { change ->
                        update { it.copy(appearance=change(it.appearance)) }
                    }
                    Screen.Launcher -> FormColumn { LauncherSettings(config.launcher) { change ->
                        update { it.copy(launcher=change(it.launcher)) }
                    } }
                    Screen.Quality -> QualitySettingsScreen(config.connectionQuality) { settings ->
                        update { it.copy(connectionQuality=settings) }
                    }
                    Screen.Privacy -> PrivacySettings(services,config.privacy,{ enabled ->
                        update { it.copy(privacy=it.privacy.copy(includeExternal=enabled)) }
                    },::report)
                    Screen.Flame -> FlameScreen(services,config.vpn.required,{ vpnActions.toggle(true) },{ chosen,groups ->
                        scope.launch {
                            runCatching { services.configStore.update { current ->
                                FlameMapper.merge(current,FlamePreview(groups,chosen),chosen.map { it.id }.toSet())
                            } }.onSuccess { screen = returnScreen; report(resources.getString(R.string.import_complete)) }
                                .onFailure { report(it.message ?: resources.getString(R.string.import_failed)) }
                        }
                    })
                }
            }
        }
    }
    config.services.find { it.id==menuService }?.let { service ->
        ServiceDetails(service,config.connectionQuality,probes[service.id],config.checks.find { it.id==service.checkId },
            results[service.checkId],onDismiss={ menuService=null },
            onRecheck={ monitor.probe(service.id) },onOpen={ menuService=null; openService(service) },
            onBrowser={ menuService=null; openService(service,true) },onCopy={
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText(service.name,service.url))
                menuService=null
            },onEdit={
                menuService=null; editorSession++; editingId=service.id; sharedDraft=null
                returnScreen=Screen.Home; screen=Screen.Service
            },onMove={ menuService=null; moving=service.id },onDelete={ menuService=null; deleting=service.id })
    }
    config.services.find { it.id==moving }?.let { service -> MoveServiceDialog(services,config,service,{ moving=null },::undoMove) }
    config.services.find { it.id==deleting }?.let { service ->
        AlertDialog(onDismissRequest = { deleting = null },title = { Text(stringResource(R.string.delete_service,service.name)) },
            confirmButton = { TextAction(onClick = {
                scope.launch {
                    runCatching { services.configStore.update { it.copy(services = it.services.filterNot { s -> s.id == service.id }) } }
                        .onSuccess { deleting = null; if (screen == Screen.Service) screen = returnScreen }
                        .onFailure { report(it.message ?: resources.getString(R.string.save_failed)) }
                }
            }) { Text(stringResource(R.string.delete),color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextAction(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } })
    }
}
