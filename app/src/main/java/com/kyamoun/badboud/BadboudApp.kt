package com.kyamoun.badboud

import android.app.Application
import android.content.Context
import com.kyamoun.badboud.automation.AlarmScheduler
import com.kyamoun.badboud.automation.AutomationEngine
import com.kyamoun.badboud.automation.NotificationHelper
import com.kyamoun.badboud.data.ConfigStore
import com.kyamoun.badboud.data.FaviconCache
import com.kyamoun.badboud.data.FlameImporter
import com.kyamoun.badboud.data.HealthChecker
import com.kyamoun.badboud.data.StateStore
import com.kyamoun.badboud.vpn.VpnRegistry
import com.kyamoun.badboud.vpn.VpnStateMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class BadboudApp : Application() {
    lateinit var services: AppServices
        private set

    override fun onCreate() {
        super.onCreate()
        services = AppServices(this)
    }
}

/** Application-owned objects survive activity recreation, with no DI framework. */
class AppServices(val context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val configStore = ConfigStore(context)
    val stateStore = StateStore(context)
    val healthChecker = HealthChecker()
    val faviconCache = FaviconCache(context)
    val flameImporter = FlameImporter()
    val vpnMonitor = VpnStateMonitor(context, scope)
    val vpnRegistry = VpnRegistry { configStore.config.value.vpn }
    val notifications = NotificationHelper(context)
    val scheduler = AlarmScheduler(context, configStore, stateStore, vpnMonitor)
    val automation = AutomationEngine(
        context, configStore, stateStore, vpnMonitor, vpnRegistry, notifications, scheduler, scope
    )
}

val Context.appServices: AppServices
    get() = (applicationContext as BadboudApp).services
