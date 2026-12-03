package com.kyamoun.escale.ui

import com.kyamoun.escale.ui.quality.LocalStatusClock

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import com.kyamoun.escale.ui.theme.TextAction
import com.kyamoun.escale.BuildConfig
import androidx.activity.ExperimentalActivityApi
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.first
import com.kyamoun.escale.AppServices
import com.kyamoun.escale.R
import com.kyamoun.escale.domain.*
import com.kyamoun.escale.ui.automation.AutomationScreen
import com.kyamoun.escale.ui.components.*
import com.kyamoun.escale.ui.health.HealthScreen
import com.kyamoun.escale.ui.home.*
import com.kyamoun.escale.ui.launcher.LauncherSettings
import com.kyamoun.escale.ui.quality.*
import com.kyamoun.escale.ui.theme.LocalTheme
import com.kyamoun.escale.ui.service.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.focusable
import androidx.compose.ui.Alignment
import com.kyamoun.escale.ui.settings.*
import com.kyamoun.escale.ui.setup.IntroSlides
import com.kyamoun.escale.ui.setup.SetupScreen
import kotlinx.coroutines.launch
import com.kyamoun.escale.launcher.component

private enum class Screen { Home, Setup, Service, Health, Automation, Settings, Flame, Appearance, Launcher, Privacy, Quality, Setups }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalActivityApi::class)
@Composable
internal fun EscaleRoot(services: AppServices, config: Config, setupStep: Int, onSetupStep: (Int) -> Unit,
                shareDestination: ShareDestination?, onShareArrived: (ShareDestination) -> Unit,
                initialVpnScreen: Boolean = false, onAutomationConsumed: () -> Unit,
                deviceSecure: Boolean, onLockChange: (Boolean) -> Unit, onOpenDrawer: () -> Unit,
                launcherMode: Boolean, requestAuthentication: (() -> Unit) -> Unit,
                drawerDraft: String?, onDrawerDraftConsumed: () -> Unit) {
    val resources = LocalResources.current
    val context = LocalContext.current
    val setupId = config.activeSetupId
    var addingSetup by rememberSaveable { mutableStateOf(false) }
    val runtime by services.stateStore.state.collectAsStateWithLifecycle()
    val network by services.vpnMonitor.state.collectAsStateWithLifecycle()
    val selectedVpn by services.automation.selectedConnection.collectAsStateWithLifecycle(
        initialValue = services.automation.isSelectedVpnInUse())
    val results = services.healthChecker.results.collectAsStateWithLifecycle().value[config.activeSetupId].orEmpty()
    val probes = services.probes.history.collectAsStateWithLifecycle().value[config.activeSetupId].orEmpty()
    val refreshing by services.healthChecker.refreshing.collectAsStateWithLifecycle()
    val storageError by services.configStore.error.collectAsStateWithLifecycle()
    var screen by rememberSaveable { mutableStateOf(if (runtime.setupComplete) Screen.Home else Screen.Setup) }
    val introVisible = screen == Screen.Setup && setupStep < 0
    val introState = rememberSaveableStateHolder()
    var returnScreen by rememberSaveable { mutableStateOf(Screen.Home) }
    var initialServiceJson by rememberSaveable { mutableStateOf<String?>(null) }
    val initialService = remember(initialServiceJson) {
        initialServiceJson?.let { ConfigCodec.json.decodeFromString(Service.serializer(), it) }
    }
    var search by rememberSaveable { mutableStateOf(false) }
    var editingService by rememberSaveable { mutableStateOf(false) }
    var editorSession by rememberSaveable { mutableLongStateOf(0L) }
    var menuService by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    var moving by rememberSaveable { mutableStateOf<String?>(null) }
    var homeMenu by remember { mutableStateOf(false) }
    var editOrder by rememberSaveable { mutableStateOf(false) }
    var lanRevision by remember { mutableIntStateOf(0) }
    var openFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val homeFocus=remember { FocusRequester() }
    LaunchedEffect(screen) { if(screen==Screen.Home) homeFocus.requestFocus() }

    fun report(message: String) { scope.launch { snackbar.showSnackbar(message) } }
    fun update(transform: (Config) -> Config) {
        services.scope.launch {
            runCatching { services.configStore.updateActive(setupId, transform) }
                .onFailure { report(it.message ?: resources.getString(R.string.save_failed)) }
        }
    }
    fun updateSetup(transform: (Setup) -> Setup) = update { it.editSetup(setupId, transform) }
    val monitor = dashboardRefresh(services, config,
        visible = screen == Screen.Home || screen == Screen.Health || (screen == Screen.Setup && !introVisible), home = screen == Screen.Home)
    fun refresh() { openFailed = false; monitor.all() }
    fun undoMove(action: () -> Unit) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            if (snackbar.showSnackbar(resources.getString(R.string.move_complete),resources.getString(R.string.undo_move),
                    duration=SnackbarDuration.Long) == SnackbarResult.ActionPerformed) action()
        }
    }
    val backup = backupActions(services,deviceSecure,requestAuthentication,::report)
    val opener = serviceOpening(services, config, ::report, onOpenFailed = { openFailed = it },
        onRemove = { deleting = it.id })
    val vpnActions = opener.vpn
    fun addService() {
        editorSession++; initialServiceJson=null; editingService=false; returnScreen=screen; screen=Screen.Service
    }
    fun openService(service: Service) = opener.launch(service,ServiceTarget.Default,false)
    fun share(text: String) {
        val send=Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,text)
        runCatching { context.startActivity(Intent.createChooser(send,null)) }
            .onFailure { report(resources.getString(R.string.cannot_open_app)) }
    }
    fun shareStatus() {
        val connection = resources.getString(when {
            !network.hasNetwork -> R.string.offline
            network.internetValidated -> R.string.internet
            else -> R.string.local_network
        })
        val vpn = resources.getString(if(selectedVpn) R.string.tile_vpn_on else R.string.tile_vpn_off)
        val up = config.checks.count { results[it.id]?.up==true }
        val down = config.checks.count { results[it.id]?.up==false }
        share(resources.getString(R.string.status_report,connection,vpn,up,down,config.checks.size-up-down))
    }
    fun saveCheck(check: HealthCheck) { updateSetup { current ->
        current.copy(checks = if (current.checks.any { it.id == check.id }) current.checks.map {
            if (it.id == check.id) check else it
        } else (current.checks + check).take(10))
    } }
    fun deleteCheck(id: String) { updateSetup { current -> current.copy(checks = current.checks.filterNot { it.id == id },
        services = current.services.map { if (it.checkId == id) it.copy(checkId = null) else it }) } }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val sharedItem = shareDestination?.let { at -> config.services.find { it.id == at.serviceId } }
    LaunchedEffect(shareDestination, setupId, sharedItem, lifecycle) {
        val destination = shareDestination ?: return@LaunchedEffect
        if (destination.setupId != setupId) {
            if (services.configStore.config.value.activeSetupId != destination.setupId) onShareArrived(destination)
            return@LaunchedEffect
        }
        if (sharedItem == null) {
            val stored = services.configStore.config.value.setups.find { it.id == setupId }
            if (stored?.services.orEmpty().none { it.id == destination.serviceId }) onShareArrived(destination)
        } else if (destination.open) {
            lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
            openService(sharedItem)
            onShareArrived(destination)
        }
    }
    LaunchedEffect(initialVpnScreen) { if (initialVpnScreen) {
        returnScreen = if (runtime.setupComplete) Screen.Home else Screen.Setup
        screen = Screen.Automation
        onAutomationConsumed()
    } }
    LaunchedEffect(drawerDraft) {
        if (drawerDraft != null) {
            editorSession++
            initialServiceJson = drawerDraft
            editingService = false
            returnScreen = if (runtime.setupComplete) Screen.Home else Screen.Setup
            screen = Screen.Service
            onDrawerDraftConsumed()
        }
    }
    val goBack = {
        screen = when(screen) {
            Screen.Service -> returnScreen
            Screen.Flame -> returnScreen
            Screen.Appearance, Screen.Launcher, Screen.Privacy, Screen.Quality -> Screen.Settings
            Screen.Setups, Screen.Automation -> returnScreen
            else -> if (runtime.setupComplete) Screen.Home else Screen.Setup
        }
    }
    BackHandler(launcherMode && (screen == Screen.Home || introVisible)) { /* Stay home. */ }
    PredictiveBackHandler(screen != Screen.Home && !introVisible) { progress ->
        try { progress.collect { }; if (screen == Screen.Setup) onSetupStep(setupStep - 1) else goBack() } catch (_: CancellationException) { /* Gesture cancelled. */ }
    }
    val banner = BannerSelector.select(BannerInput(network.hasNetwork,network.internetValidated,
        config.vpn.required && config.vpn.provider != VpnProviderId.None,selectedVpn,
        config.automation.suggestVpn,config.checks.map { check ->
            // A result older than the stale limit no longer says anything about now.
            results[check.id]?.takeIf { LocalStatusClock.current.now - it.checkedAt <= StatusRules.STALE_MS } ?:
                HealthResult(check.id,null,null,0,0) },openFailed))
    Scaffold(modifier=Modifier.onPreviewKeyEvent { event ->
        if(screen!=Screen.Home || !event.isCtrlPressed || search || menuService!=null || deleting!=null || moving!=null)
            return@onPreviewKeyEvent false
        if (event.key !in listOf(Key.K,Key.N,Key.R)) return@onPreviewKeyEvent false
        if (event.type==KeyEventType.KeyUp) when(event.key) {
            Key.K -> search=true
            Key.N -> addService()
            Key.R -> refresh()
        }
        true
    }.focusRequester(homeFocus).focusable(screen==Screen.Home),topBar = {
        DashboardBar(title = when(screen) {
            Screen.Home -> config.activeSetup.name
            Screen.Setups -> stringResource(R.string.setups)
            Screen.Setup -> if (introVisible) stringResource(R.string.app_name) else stringResource(R.string.setup_step,setupStep + 1)
            Screen.Service -> stringResource(if (editingService) R.string.edit_service else R.string.add_service)
            Screen.Health -> stringResource(R.string.health_checks)
            Screen.Automation -> if (config.setups.size == 1) stringResource(R.string.vpn_automation) else
                stringResource(R.string.vpn_setup_title, stringResource(R.string.vpn_automation), config.activeSetup.name)
            Screen.Settings -> stringResource(R.string.settings)
            Screen.Flame -> stringResource(R.string.import_flame)
            Screen.Appearance -> stringResource(R.string.appearance)
            Screen.Launcher -> stringResource(R.string.launcher_options_title)
            Screen.Privacy -> stringResource(R.string.usage_privacy)
            Screen.Quality -> stringResource(R.string.q_title)
        }, onBack = goBack.takeIf { screen != Screen.Home && screen != Screen.Setup },
            titleContent = if (screen == Screen.Home) ({
                SetupSwitcher(services, config, onSelect = { id -> update { it.copy(activeSetupId = id) } },
                    onAdd = { addingSetup = true }, onManage = { returnScreen = Screen.Home; screen = Screen.Setups })
            }) else null,
            homeActionCount = if (screen == Screen.Home) (if (editOrder) 5 else 4) else 0) { compact ->
            if (screen == Screen.Home || (launcherMode && screen == Screen.Setup)) {
                if (compact) IconButton(onClick = onOpenDrawer) {
                    LineIcon(LineGlyph.Apps, description = stringResource(R.string.home_apps))
                } else TextAction(onClick = onOpenDrawer) { Text(stringResource(R.string.home_apps)) }
            }
            if (screen == Screen.Home) {
                if (editOrder) {
                    if (compact) IconButton(onClick = { editOrder = false }) {
                        LineIcon(LineGlyph.Check, description = stringResource(R.string.done))
                    } else TextAction(onClick = { editOrder = false }) { Text(stringResource(R.string.done)) }
                }
                IconButton(onClick={ search=true }) { LineIcon(LineGlyph.Search,description=stringResource(R.string.search_services)) }
                IconButton(onClick = ::addService) { LineIcon(LineGlyph.Add,description = stringResource(R.string.add_service)) }
                Box {
                    IconButton(onClick = { homeMenu = true }) { LineIcon(LineGlyph.More,description = stringResource(R.string.more_actions)) }
                    DropdownMenu(homeMenu,{ homeMenu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.refresh)) }, onClick = { homeMenu = false; refresh() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.share_status)) }, onClick={ homeMenu=false; shareStatus() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.health_checks)) },onClick = { homeMenu = false; screen = Screen.Health })
                        DropdownMenuItem(text = { Text(stringResource(R.string.vpn_automation)) },onClick = {
                            homeMenu = false; returnScreen = Screen.Home; screen = Screen.Automation
                        })
                        DropdownMenuItem(text = { Text(stringResource(R.string.settings)) },onClick = { homeMenu = false; screen = Screen.Settings })
                        DropdownMenuItem(text = { Text(stringResource(if (editOrder) R.string.done else R.string.edit)) },
                            onClick = { homeMenu = false; editOrder = !editOrder })
                    }
                }
            }
        }
    },snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            // A permission explanation and a pending VPN open can appear together in a short window.
            BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().heightIn(max = maxHeight * .45f)
                    .verticalScroll(rememberScrollState())) {
                    if (screen == Screen.Health ||
                        (screen == Screen.Home && (config.checks.isNotEmpty() || config.services.any { it.url.isNotBlank() }))) {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) { LocalNetworkAccess { lanRevision++; refresh() } }
                    }
                    if (storageError != null) Surface(color = MaterialTheme.colorScheme.errorContainer) {
                        Text(stringResource(R.string.storage_recovery),Modifier.fillMaxWidth().padding(12.dp),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    }
                    if (opener.waiting) Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
                        Text(stringResource(R.string.vpn_open_wait),Modifier.weight(1f),style=MaterialTheme.typography.labelMedium)
                        TextAction(onClick=opener.openAnyway) { Text(stringResource(R.string.vpn_open_anyway)) }
                        TextAction(onClick=opener.cancel) { Text(stringResource(R.string.cancel)) }
                    }
                    if (vpnActions.busy) LoadingLine()
                }
            }
            Box(Modifier.weight(1f)) {
                when(screen) {
                    Screen.Home -> {
                        val row = homeSuggestions(services, config, probes, results, openFailed || (config.checks.isNotEmpty() &&
                            config.checks.all { results[it.id]?.up == false }), ::openService, { menuService = it.id },
                            { key -> update { it.setSuggestionBlocked(key, true) } },
                            { report(resources.getString(R.string.cannot_open_app)) })
                        HomeScreen(services,config,results,network.hasNetwork,network.internetValidated,
                            selectedVpn,refreshing,vpnActions.busy,editOrder,banner,::refresh,vpnActions.toggle,vpnActions.timer,
                            { screen = Screen.Health },{ openService(it) },{ menuService = it.id },{ editOrder = it },
                            lanRevision,onMoveMenu={ moving=it.id },onUndo=::undoMove,
                            qualityIndicator={ QualityIndicator(it,config.activeSetup,probes[it.id],results[it.checkId]) },
                            suggestions=row,
                            highlightId = shareDestination?.takeIf { !it.open && it.setupId == setupId }?.serviceId,
                            onHighlightShown = { shareDestination?.let(onShareArrived) })
                    }
                    Screen.Setup -> if (introVisible) {
                        introState.SaveableStateProvider("slides") { IntroSlides { onSetupStep(0) } }
                    } else SetupScreen(services,config,setupStep,onSetupStep,{
                        scope.launch {
                            runCatching { services.stateStore.update { it.copy(setupComplete = true) } }
                                .onSuccess { screen = Screen.Home }
                                .onFailure { report(resources.getString(R.string.save_failed)) }
                        }
                    },::update,::addService,backup.importFile,{
                        returnScreen = Screen.Setup; screen = Screen.Flame
                    },results,refreshing,::refresh,::saveCheck,::deleteCheck,selectedVpn,vpnActions.busy,vpnActions.toggle)
                    Screen.Service -> key(editorSession) {
                        val original = initialService.takeIf { editingService }
                        ServiceEditor(services,config,initialService,null,
                        { target,service,group,_ ->
                            scope.launch {
                                runCatching { services.configStore.update { current ->
                                    current.saveServiceDraft(original, service, group, target)
                                        ?: error(resources.getString(R.string.service_edit_conflict))
                                } }.onSuccess { screen = returnScreen }
                                    .onFailure { report(it.message ?: resources.getString(R.string.save_failed)) }
                            }
                        },original?.let { item -> { deleting = item.id } }, onCancel = goBack) }
                    Screen.Health -> HealthScreen(config.activeSetup,config.checks,results,config.services.firstOrNull { it.url.isNotBlank() }?.url,
                        refreshing,::refresh,::saveCheck,::deleteCheck) { id,index ->
                            services.scope.launch { services.configStore.reorderActive(setupId) { current ->
                                current.editSetup { it.copy(checks=moveItem(it.checks,id,index,HealthCheck::id)) }
                            } }
                        }
                    Screen.Automation -> AutomationScreen(services,config,{ value -> updateSetup { it.copy(vpn = value(it.vpn)) } },
                        { value -> updateSetup { it.copy(automation = value(it.automation)) } },selectedVpn,vpnActions.busy,vpnActions.toggle,vpnActions.timer)
                    Screen.Settings -> SettingsScreen(config,BuildConfig.VERSION_NAME,
                        { value -> update { it.copy(appearance = value(it.appearance)) } },{ transform -> updateSetup { current ->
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
                            services.scope.launch { services.configStore.reorderActive(setupId) { current ->
                                current.editSetup { it.copy(groups=moveItem(it.groups,id,index,Group::id)) }
                            } }
                        }, onGroupUndo=::undoMove, extraSettings = {
                            ActionRow(stringResource(R.string.setups), stringResource(R.string.settings_setups_help)) {
                                returnScreen = Screen.Settings; screen = Screen.Setups
                            }
                            ActionRow(stringResource(R.string.vpn_automation),
                                stringResource(R.string.settings_vpn_summary, config.activeSetup.name)) {
                                returnScreen = Screen.Settings; screen = Screen.Automation
                            }
                            com.kyamoun.escale.widget.WidgetSettingsRow(services, config)
                            ActionRow(stringResource(R.string.launcher_options_title), stringResource(R.string.settings_launcher_help)) { screen=Screen.Launcher }
                            ActionRow(stringResource(R.string.q_title), stringResource(R.string.settings_quality_help)) { screen=Screen.Quality }
                            ActionRow(stringResource(R.string.usage_privacy), stringResource(R.string.settings_privacy_help)) { screen=Screen.Privacy }
                        })
                    Screen.Setups -> SetupManager(services, config, ::report)
                    Screen.Appearance -> ThemeEditorScreen(services,config.appearance,config.services) { change ->
                        update { it.copy(appearance=change(it.appearance)) }
                    }
                    Screen.Launcher -> FormColumn { LauncherSettings(config.launcher) { change ->
                        update { it.copy(launcher=change(it.launcher)) }
                    } }
                    Screen.Quality -> QualitySettingsScreen(config.connectionQuality) { settings ->
                        updateSetup { it.copy(connectionQuality=settings) }
                    }
                    Screen.Privacy -> PrivacySettings(services,config.privacy,{ enabled ->
                        update { it.copy(privacy=it.privacy.copy(includeExternal=enabled)) }
                    },::report)
                    Screen.Flame -> FlameScreen(services,config.vpn.required && config.vpn.provider != VpnProviderId.None &&
                        config.automation.suggestVpn && !selectedVpn,
                        { vpnActions.toggle(true) },{ chosen,groups ->
                        scope.launch {
                            runCatching { services.configStore.updateActive(setupId) { current ->
                                FlameMapper.merge(current,FlamePreview(groups,chosen),chosen.map { it.id }.toSet())
                            } }.onSuccess { screen = returnScreen; report(resources.getString(R.string.import_complete)) }
                                .onFailure { report(it.message ?: resources.getString(R.string.import_failed)) }
                        }
                    })
                }
            }
        }
    }
    if (addingSetup) AddSetupDialog(services, config, onDismiss = { addingSetup = false })
    if (search && screen==Screen.Home) ServiceSearch(services,config,{ search=false; openService(it) },
        { search=false; menuService=it.id },{ search=false })
    // Opening a service's details checks it now when its last result is older than half a minute.
    LaunchedEffect(menuService) {
        val id = menuService ?: return@LaunchedEffect
        if (System.currentTimeMillis() - (probes[id]?.samples?.lastOrNull()?.time ?: 0L) > 30_000) monitor.probe(id)
    }
    config.services.find { it.id==menuService }?.let { service ->
        val key = usageKey(ItemKind.Service,service.id)
        ServiceDetails(services,config,service,probes[service.id],results[service.checkId],selectedVpn,
            vpnActions.busy,onConnectOpen={ menuService=null; opener.launch(service,ServiceTarget.Default,true) },
            onCertificate={ pin -> updateSetup { current -> current.copy(services=current.services.map {
                if (it.id == service.id && it.url == service.url && it.probeCertificate == service.probeCertificate)
                    it.copy(probeCertificate = pin) else it
            }) } },onDismiss={ menuService=null }) { action ->
            if (action !in setOf(ServiceCommand.Copy,ServiceCommand.Recheck,ServiceCommand.Pin,ServiceCommand.Block)) menuService=null
            when(action) {
                ServiceCommand.Open -> openService(service)
                ServiceCommand.Browser -> opener.launch(service,ServiceTarget.Browser,false)
                ServiceCommand.App -> opener.launch(service,ServiceTarget.AndroidApp,false)
                ServiceCommand.AppInfo -> {
                    val app = services.launcherApps.inventory.value.appFor(service)
                    if (app == null || !services.launcherApps.appInfo(app))
                        report(resources.getString(R.string.launcher_action_unavailable))
                }
                ServiceCommand.Recheck -> monitor.probe(service.id)
                ServiceCommand.Copy -> {
                    val clipboard=context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText(service.name,service.url))
                    if (android.os.Build.VERSION.SDK_INT<33) android.widget.Toast.makeText(context,R.string.copied_url,android.widget.Toast.LENGTH_SHORT).show()
                }
                ServiceCommand.Share -> share(service.url)
                ServiceCommand.Edit,ServiceCommand.Duplicate -> {
                    editorSession++
                    editingService = action == ServiceCommand.Edit
                    val initial = if (editingService) service else service.copy(id = java.util.UUID.randomUUID().toString(),
                        name = resources.getString(R.string.service_copy_name, service.name), probeCertificate = null)
                    initialServiceJson = ConfigCodec.json.encodeToString(Service.serializer(), initial)
                    returnScreen=Screen.Home; screen=Screen.Service
                }
                ServiceCommand.Move -> moving=service.id
                ServiceCommand.Pin -> update { it.setServicePinned(service.id,key !in it.dockKeys()) }
                ServiceCommand.Block -> update { current ->
                    current.setSuggestionBlocked(key, key !in current.blockedSuggestions)
                }
                ServiceCommand.Shortcut -> scope.launch {
                    val owner = services.launcherIcons.active.value?.component(context)
                    if (owner == null || !services.serviceShortcuts.request(config.activeSetup, service, owner))
                        report(resources.getString(R.string.shortcut_add_failed))
                }
                ServiceCommand.Delete -> deleting=service.id
            }
        }
    }
    config.services.find { it.id==moving }?.let { service -> MoveServiceDialog(services,config,service,{ moving=null },::undoMove) }
    config.services.find { it.id==deleting }?.let { service ->
        FormDialog(onDismissRequest = { deleting = null },title = { Text(stringResource(R.string.delete_service,service.name)) },
            confirmButton = { TextAction(onClick = {
                scope.launch {
                    var removed: DeletedService? = null
                    runCatching { services.configStore.updateActive(setupId) { current ->
                        removed=DeletedService.capture(current,service.id)
                        current.removeService(service.id)
                    } }.onSuccess {
                        deleting=null
                        if(screen==Screen.Service) screen=returnScreen
                        removed?.let { saved ->
                            snackbar.currentSnackbarData?.dismiss()
                            if (snackbar.showSnackbar(resources.getString(R.string.service_deleted,service.name),
                                resources.getString(R.string.undo_move),duration=SnackbarDuration.Long)==SnackbarResult.ActionPerformed)
                                update(saved::restore)
                        }
                    }
                        .onFailure { report(it.message ?: resources.getString(R.string.save_failed)) }
                }
            }) { Text(stringResource(R.string.delete),color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextAction(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } })
    }
}
