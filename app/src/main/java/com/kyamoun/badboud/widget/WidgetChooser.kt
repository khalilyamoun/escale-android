package com.kyamoun.badboud.widget

import android.appwidget.AppWidgetManager
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.Config
import com.kyamoun.badboud.domain.WidgetKind
import com.kyamoun.badboud.ui.components.ActionRow
import com.kyamoun.badboud.ui.components.FormDialog
import com.kyamoun.badboud.ui.components.SettingDescription
import com.kyamoun.badboud.ui.components.ToggleRow
import com.kyamoun.badboud.ui.theme.TextAction
import java.io.IOException
import kotlinx.coroutines.launch

@Composable
internal fun AddWidgetRow() = WidgetChooser(R.string.widgets_add)

@Composable
internal fun WidgetSettingsRow(app: AppServices, config: Config) {
    WidgetChooser(R.string.widgets_title) {
        ToggleRow(stringResource(R.string.widgets_hide_names), config.security.hideWidgetServiceNames, { hide ->
            app.scope.launch {
                try {
                    app.configStore.update { it.copy(security = it.security.copy(hideWidgetServiceNames = hide)) }
                } catch (_: IOException) {
                    Toast.makeText(app.context, R.string.save_failed, Toast.LENGTH_SHORT).show()
                } catch (_: IllegalStateException) {
                    Toast.makeText(app.context, R.string.save_failed, Toast.LENGTH_SHORT).show()
                }
            }
        })
    }
}

@Composable
private fun WidgetChooser(label: Int, settings: @Composable () -> Unit = {}) {
    var open by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    ActionRow(stringResource(label), stringResource(R.string.widgets_help)) { open = true }
    if (open) FormDialog(onDismissRequest = { open = false },
        title = { Text(stringResource(label)) },
        text = {
            Column {
                settings()
                if (AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported) {
                    WidgetKind.entries.forEach { kind ->
                        ActionRow(stringResource(kind.title)) {
                            open = false
                            context.startActivity(WidgetConfigureActivity.pinIntent(context, kind))
                        }
                    }
                } else SettingDescription(stringResource(R.string.widgets_manual))
            }
        }, confirmButton = { TextAction(onClick = { open = false }) { Text(stringResource(R.string.close)) } })
}
