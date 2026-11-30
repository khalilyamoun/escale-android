package com.kyamoun.badboud.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.MainActivity
import com.kyamoun.badboud.ProcessAuthentication
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.Config
import com.kyamoun.badboud.domain.WidgetBinding
import com.kyamoun.badboud.domain.WidgetKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A separate result-bearing activity uses the dashboard's normal authentication gate. */
class WidgetConfigureActivity : MainActivity() {
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var kind: WidgetKind? = null
    private var pinning = false

    override fun onCreate(savedInstanceState: Bundle?) {
        pinning = savedInstanceState?.getBoolean(PIN) ?: (intent.action == PIN)
        widgetId = savedInstanceState?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID)
            ?: intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val pinKind = savedInstanceState?.getString(EXTRA_KIND) ?: intent.getStringExtra(EXTRA_KIND)
        kind = if (pinning) WidgetKind.entries.find { it.name == pinKind }
            else widgetKind(this, widgetId)
        setResult(RESULT_CANCELED, resultIntent())
        super.onCreate(savedInstanceState)
        if (kind == null) finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(PIN, pinning)
        outState.putInt(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        outState.putString(EXTRA_KIND, kind?.name)
        super.onSaveInstanceState(outState)
    }

    @Composable
    internal fun WidgetConfiguration(app: AppServices, config: Config) {
        val type = kind ?: return
        val saved = remember(widgetId) { if (pinning) null else WidgetStore(this).get(widgetId)?.takeIf { it.kind == type } }
        val writer = remember { ViewModelProvider(this)[WidgetConfigSave::class.java] }
        var pinFailed by remember { mutableStateOf(false) }
        LaunchedEffect(writer.finished) {
            if (writer.finished) {
                setResult(RESULT_OK, resultIntent())
                finish()
            }
        }
        WidgetForm(config, type, saved, writer.busy, if (pinFailed) R.string.widgets_manual else writer.error,
            if (pinning) R.string.widgets_add else R.string.save, ::finish) { binding ->
            val latest = app.configStore.config.value
            if (!app.configStore.recoveryRequired.value && !ProcessAuthentication.needsUnlock(latest.security)) {
                if (pinning) {
                    val target = latest.setups.find { it.id == binding.setupId }
                    if (target != null && binding.servicesIn(target) != null) {
                        if (requestWidgetPin(this, binding)) finish() else pinFailed = true
                    }
                } else writer.save(app, widgetId, binding)
            }
        }
    }

    private fun resultIntent() = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)

    internal companion object {
        private const val PIN = "com.kyamoun.badboud.PIN_WIDGET"
        private const val EXTRA_KIND = "widget_kind"
        fun pinIntent(context: Context, kind: WidgetKind): Intent =
            Intent(context, WidgetConfigureActivity::class.java).setAction(PIN).putExtra(EXTRA_KIND, kind.name)
    }
}

internal class WidgetConfigSave : ViewModel() {
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<Int?>(null)
        private set
    var finished by mutableStateOf(false)
        private set

    fun save(app: AppServices, id: Int, binding: WidgetBinding) {
        if (busy || finished) return
        busy = true
        error = null
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val target = app.configStore.config.value.setups.find { it.id == binding.setupId }
                    when {
                        app.configStore.recoveryRequired.value || target == null || binding.servicesIn(target) == null ||
                            widgetKind(app.context, id) != binding.kind -> R.string.widget_save_changed
                        !WidgetStore(app.context).put(id, binding) -> R.string.save_failed
                        else -> null
                    }
                }
                error = result
                if (result == null) {
                    app.widgets.update(intArrayOf(id))
                    finished = true
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = R.string.save_failed
            } finally {
                busy = false
            }
        }
    }
}
