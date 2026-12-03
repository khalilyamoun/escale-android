package com.kyamoun.escale

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.core.content.ContextCompat
import com.kyamoun.escale.automation.AlarmScheduler
import com.kyamoun.escale.automation.AutomationEngine
import com.kyamoun.escale.automation.NotificationHelper
import com.kyamoun.escale.launcher.LauncherIcons
import com.kyamoun.escale.launcher.AppCatalog
import com.kyamoun.escale.launcher.ServiceShortcuts
import com.kyamoun.escale.launcher.ShareShortcuts
import com.kyamoun.escale.data.UsageHistory
import com.kyamoun.escale.data.ProbeHistory
import com.kyamoun.escale.domain.ItemKind
import com.kyamoun.escale.domain.LeaveVisibility
import com.kyamoun.escale.domain.VpnProviderId
import com.kyamoun.escale.ui.service.ServiceTabs
import com.kyamoun.escale.data.ConfigStore
import com.kyamoun.escale.data.FaviconCache
import com.kyamoun.escale.data.DashboardImporter
import com.kyamoun.escale.data.FlameImporter
import com.kyamoun.escale.data.HealthChecker
import com.kyamoun.escale.data.StateStore
import com.kyamoun.escale.vpn.VpnRegistry
import com.kyamoun.escale.vpn.VpnStateMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class EscaleApp : Application() {
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var services: Deferred<AppServices>
        private set
    private val visibility = LeaveVisibility()
    private val visibilityUpdates = Mutex()
    private var createdActivities = 0
    internal val serviceTabs: ServiceTabs by lazy {
        ServiceTabs(this, onTab = { id, visible ->
            dispatchVisibility(visibility.tabVisibility(id, visible, System.currentTimeMillis()))
            if (!visible) releaseTabsIfClosed()
        }, onDisconnected = {
            dispatchVisibility(visibility.browserDisconnected(System.currentTimeMillis()))
        })
    }

    override fun onCreate() {
        super.onCreate()
        services = scope.async(Dispatchers.IO) { AppServices(this@EscaleApp) { visibility.current } }
        // Locking the phone ends a visit to an app opened from Escale. Only a running process can hear it.
        ContextCompat.registerReceiver(this, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                scope.launch { services.await().automation.onScreenOff() }
            }
        }, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) = activityVisibility(started = true)
            override fun onActivityStopped(activity: Activity) = activityVisibility(false, activity.isChangingConfigurations)
            override fun onActivityCreated(activity: Activity, state: Bundle?) { createdActivities++ }
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) {
                createdActivities--
                if (activity.isFinishing) releaseTabsIfClosed()
            }
        })
        scope.launch {
            services.await().configStore.config.map {
                it.setups.any { setup -> setup.automation.afterLeave.enabled && setup.vpn.required && setup.vpn.provider != VpnProviderId.None }
            }.distinctUntilChanged().collect { enabled -> serviceTabs.setEnabled(enabled) }
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        scope.launch { services.await().widgets.update() }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!services.isCompleted) return
        scope.launch {
            services.await().apply {
                faviconCache.clearMemory()
                launcherApps.clearIcons()
            }
        }
    }

    private fun activityVisibility(started: Boolean, changingConfigurations: Boolean = false) {
        val before = visibility.activityVisible
        val now = System.currentTimeMillis()
        val change = if (started) visibility.activityStarted(now) else visibility.activityStopped(changingConfigurations, now)
        dispatchVisibility(change, visibility.activityVisible.takeIf { it != before })
    }

    private fun releaseTabsIfClosed() {
        if (createdActivities == 0 && visibility.current?.visible != true) serviceTabs.release()
    }

    private fun dispatchVisibility(change: LeaveVisibility.Change?, activityVisible: Boolean? = null) {
        if (change == null && activityVisible == null) return
        scope.launch {
            // Preserve callback order even when the first activity starts and stops during cold startup.
            visibilityUpdates.withLock {
                val ready = services.await()
                if (activityVisible == true) {
                    ready.shareShortcuts.onForeground()
                    ready.automation.onForeground()
                }
                if (change != null) ready.automation.onLeaveVisibilityChanged(change)
                if (activityVisible == false) {
                    ready.automation.onBackground()
                    ready.configStore.flushOrder()
                }
            }
        }
    }
}

/** Application-owned objects survive activity recreation, with no DI framework. */
class AppServices(val context: Context, leaveVisibility: () -> LeaveVisibility.Change?) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val configStore = ConfigStore(context)
    val stateStore = StateStore(context)
    val launcherApps = AppCatalog(context, scope)
    val usage = UsageHistory(context, configStore)
    val probes = ProbeHistory(context, configStore, stateStore) { setupId -> setupId in automation.vpnUpSetups() }
    internal val launcherIcons = LauncherIcons(context, configStore, scope)
    internal val shareShortcuts = ShareShortcuts(context, scope)
    val faviconCache = FaviconCache(context)
    internal val serviceShortcuts = ServiceShortcuts(context, scope, launcherApps, faviconCache)

    init {
        shareShortcuts.observe(configStore, launcherIcons.active)
        serviceShortcuts.observe(configStore, launcherIcons.active)
        scope.launch(Dispatchers.IO) {
            combine(configStore.config, configStore.recoveryRequired) { config, recovering ->
                if (recovering) null else Triple(config.activeSetupId, config.setups.map { it.id }, config.privacy.includeExternal)
            }.distinctUntilChanged().collect { settings ->
                if (settings != null) {
                    try { usage.setExternalPolling(settings.third) } catch (_: java.io.IOException) { /* Retried on resume. */ }
                }
            }
        }
    }

    fun recordAppOpen(id: String) = recordOpen(id, ItemKind.App)
    fun recordOpen(id: String, kind: ItemKind, setupId: String = configStore.config.value.activeSetupId) {
        if (configStore.recoveryRequired.value) return
        val vpn = vpnMonitor.state.value.vpnActive
        scope.launch { try { usage.record(setupId,id,kind,vpn) } catch (_: java.io.IOException) { /* Opening remains available. */ } }
    }
    val healthChecker = HealthChecker(context, configStore)
    val flameImporter = FlameImporter()
    val dashboardImporter = DashboardImporter(flameImporter)
    val vpnMonitor = VpnStateMonitor(context, scope, previousHandle = stateStore.state.value.vpnNetworkHandle)
    val vpnRegistry = VpnRegistry { configStore.config.value.vpn }
    val notifications = NotificationHelper(context)
    val scheduler = AlarmScheduler(context, configStore, stateStore, vpnMonitor)
    val automation = AutomationEngine(
        context, configStore, stateStore, vpnMonitor, notifications, scheduler, scope, leaveVisibility
    )
    internal val widgets = com.kyamoun.escale.widget.WidgetUpdates(this)

    init { widgets.observe() }
}

suspend fun Context.awaitAppServices(): AppServices = (applicationContext as EscaleApp).services.await()
