package com.kyamoun.badboud

import android.app.Application
import android.content.Context
import com.kyamoun.badboud.automation.AlarmScheduler
import com.kyamoun.badboud.automation.AutomationEngine
import com.kyamoun.badboud.automation.NotificationHelper
import com.kyamoun.badboud.launcher.AppCatalog
import com.kyamoun.badboud.data.UsageHistory
import com.kyamoun.badboud.data.ProbeHistory
import com.kyamoun.badboud.domain.ItemKind
import com.kyamoun.badboud.data.ConfigStore
import com.kyamoun.badboud.data.FaviconCache
import com.kyamoun.badboud.data.FlameImporter
import com.kyamoun.badboud.data.HealthChecker
import com.kyamoun.badboud.data.StateStore
import com.kyamoun.badboud.vpn.VpnRegistry
import com.kyamoun.badboud.vpn.VpnStateMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.SupervisorJob

class BadboudApp : Application() {
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var services: Deferred<AppServices>
        private set

    override fun onCreate() {
        super.onCreate()
        services = scope.async(Dispatchers.IO) { AppServices(this@BadboudApp) }
    }

    private var startedActivities = 0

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

    fun setForeground(visible: Boolean) {
        val before = startedActivities
        startedActivities = (startedActivities + if (visible) 1 else -1).coerceAtLeast(0)
        if ((before > 0) == (startedActivities > 0)) return
        scope.launch {
            val ready = services.await()
            if (visible) ready.automation.onForeground() else {
                ready.automation.onBackground()
                ready.configStore.flushOrder()
            }
        }
    }
}

/** Application-owned objects survive activity recreation, with no DI framework. */
class AppServices(val context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val configStore = ConfigStore(context)
    val stateStore = StateStore(context)
    val launcherApps = AppCatalog(context, scope)
    val usage = UsageHistory(context)
    val probes = ProbeHistory(context, configStore, stateStore)

    init {
        scope.launch(Dispatchers.IO) {
            configStore.config.map { it.privacy.includeExternal }.distinctUntilChanged().collect { enabled ->
                try { usage.setExternalPolling(enabled) } catch (_: java.io.IOException) { /* Retried on resume. */ }
            }
        }
    }

    fun recordAppOpen(id: String) = recordOpen(id, ItemKind.App)
    fun recordOpen(id: String, kind: ItemKind) {
        val vpn = vpnMonitor.state.value.vpnActive
        scope.launch { try { usage.record(id,kind,vpn) } catch (_: java.io.IOException) { /* Opening remains available. */ } }
    }
    val healthChecker = HealthChecker()
    val faviconCache = FaviconCache(context)
    val flameImporter = FlameImporter()
    val vpnMonitor = VpnStateMonitor(context, scope, previousHandle = stateStore.state.value.vpnNetworkHandle)
    val vpnRegistry = VpnRegistry { configStore.config.value.vpn }
    val notifications = NotificationHelper(context)
    val scheduler = AlarmScheduler(context, configStore, stateStore, vpnMonitor)
    val automation = AutomationEngine(
        context, configStore, stateStore, vpnMonitor, vpnRegistry, notifications, scheduler, scope
    )
}

suspend fun Context.awaitAppServices(): AppServices = (applicationContext as BadboudApp).services.await()
