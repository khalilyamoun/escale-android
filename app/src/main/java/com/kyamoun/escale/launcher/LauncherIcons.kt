package com.kyamoun.escale.launcher

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.kyamoun.escale.data.ConfigStore
import com.kyamoun.escale.domain.AppIcon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

internal fun AppIcon.component(context: Context) = ComponentName(context, "${context.packageName}.$alias")

internal class LauncherIcons(
    private val context: Context,
    private val store: ConfigStore,
    private val scope: CoroutineScope,
) {
    private val applied = MutableStateFlow<AppIcon?>(null)
    val active = applied.asStateFlow()
    private val error = MutableStateFlow(false)
    val failed = error.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            combine(store.config, store.recoveryRequired) { config, recovering ->
                config.appearance.appIcon.takeUnless { recovering }
            }.distinctUntilChanged().collect { icon -> if (icon != null) reconcile() }
        }
    }

    fun retry() { scope.launch(Dispatchers.IO) { reconcile() } }

    /** Read the latest saved choice inside the lock, including during concurrent update broadcasts. */
    @Synchronized
    fun reconcile() {
        if (store.recoveryRequired.value) return
        val selected = store.config.value.appearance.appIcon
        val manager = context.packageManager
        try {
            val enabled = AppIcon.entries.filterTo(mutableSetOf()) { icon ->
                when (manager.getComponentEnabledSetting(icon.component(context))) {
                    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == AppIcon.Doorway
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                    else -> false
                }
            }
            val changes = selected.changesFrom(enabled)
            if (changes.isNotEmpty()) {
                if (Build.VERSION.SDK_INT >= 33) {
                    manager.setComponentEnabledSettings(changes.map { (icon, enable) ->
                        PackageManager.ComponentEnabledSetting(icon.component(context), state(enable), PackageManager.DONT_KILL_APP)
                    })
                } else {
                    changes.forEach { (icon, enable) ->
                        manager.setComponentEnabledSetting(icon.component(context), state(enable), PackageManager.DONT_KILL_APP)
                    }
                }
            }
            applied.value = selected
            error.value = false
        } catch (failure: RuntimeException) {
            error.value = true
            Log.w("Escale", "Could not set launcher icon", failure)
        }
    }

    private fun state(enable: Boolean) = if (enable) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
}
