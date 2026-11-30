package com.kyamoun.escale.widget

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.kyamoun.escale.AppServices
import com.kyamoun.escale.R
import com.kyamoun.escale.domain.Config
import com.kyamoun.escale.domain.ConfigCodec
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

@Serializable
internal data class WidgetLaunch(val service: WidgetServiceTarget? = null, val vpn: WidgetVpnCommand? = null) {
    val setupId get() = service?.setupId ?: requireNotNull(vpn).setupId
    fun isBound(context: Context, config: Config) =
        service?.isBound(context, config) ?: (vpn?.isBound(context, config) == true)
}

/** Keep the original widget and setup across the system authentication or permission activity. */
internal class WidgetLaunches(private val saved: SavedStateHandle) : ViewModel() {
    var pending by mutableStateOf(saved.get<String>("widgetLaunch")?.let {
        ConfigCodec.json.decodeFromString(WidgetLaunch.serializer(), it)
    })
        private set
    var overShare by mutableStateOf(saved.get<Boolean>("widgetOverShare") == true)
        private set

    fun receive(context: Context, intent: Intent, sharing: Boolean): Boolean {
        val launch = WidgetIntents.serviceTarget(context, intent)?.let { WidgetLaunch(service = it) }
            ?: widgetVpnCommand(intent)?.let { WidgetLaunch(vpn = it) } ?: return false
        saved["widgetLaunch"] = ConfigCodec.json.encodeToString(WidgetLaunch.serializer(), launch)
        pending = launch
        showAboveShare(sharing)
        return true
    }

    fun consumed(launch: WidgetLaunch?) {
        if (pending == launch) {
            saved.remove<String>("widgetLaunch")
            pending = null
        }
    }

    fun showAboveShare(value: Boolean) {
        saved["widgetOverShare"] = value
        overShare = value
    }
}

/** Called only inside the ordinary, unlocked dashboard. Recheck protected targets on every delivery. */
@Composable
internal fun prepareWidgetLaunch(app: AppServices, queue: WidgetLaunches, config: Config, interactive: Boolean): WidgetServiceTarget? {
    val launch = queue.pending
    var ready by remember(launch, config, interactive) { mutableStateOf(false) }
    LaunchedEffect(launch, config, interactive) {
        if (launch == null || !interactive) return@LaunchedEffect
        try {
            if (!launch.isBound(app.context, config)) {
                queue.consumed(launch)
                Toast.makeText(app.context, R.string.widget_target_changed, Toast.LENGTH_SHORT).show()
                app.widgets.update()
            } else if (config.activeSetupId != launch.setupId) {
                app.configStore.update { latest ->
                    if (launch.isBound(app.context, latest)) latest.copy(activeSetupId = launch.setupId) else latest
                }
            } else {
                ready = true
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            queue.consumed(launch)
            Toast.makeText(app.context, R.string.save_failed, Toast.LENGTH_SHORT).show()
        }
    }
    if (!ready || !interactive || launch == null || config.activeSetupId != launch.setupId) return null
    launch.vpn?.let { DispatchWidgetVpn(app, it) { queue.consumed(launch) } }
    return launch.service
}
