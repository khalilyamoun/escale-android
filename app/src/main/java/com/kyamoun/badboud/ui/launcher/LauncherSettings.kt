package com.kyamoun.badboud.ui.launcher

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.LauncherOptions
import com.kyamoun.badboud.launcher.HomeRole
import com.kyamoun.badboud.launcher.changeHomeRole
import com.kyamoun.badboud.launcher.readHomeRole
import com.kyamoun.badboud.ui.components.ActionRow
import com.kyamoun.badboud.ui.components.SettingDescription
import com.kyamoun.badboud.ui.components.ToggleRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LauncherSettings(options: LauncherOptions, onChange: ((LauncherOptions) -> LauncherOptions) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var role by remember { mutableStateOf<HomeRole?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var changing by remember { mutableStateOf(false) }
    val rolePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { revision++ }
    LifecycleResumeEffect(Unit) { revision++; onPauseOrDispose {} }
    LaunchedEffect(revision) { role = withContext(Dispatchers.IO) { readHomeRole(context) } }

    fun choose(enabled: Boolean) {
        changing = true
        scope.launch {
            try {
                val target = withContext(Dispatchers.IO) { changeHomeRole(context, enabled) }
                rolePicker.launch(target)
            } catch (_: RuntimeException) {
                runCatching { rolePicker.launch(Intent(Settings.ACTION_HOME_SETTINGS)) }
                    .onFailure { Toast.makeText(context, R.string.home_settings_unavailable, Toast.LENGTH_SHORT).show() }
            } finally {
                changing = false
                revision++
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ToggleRow(stringResource(R.string.use_as_home), role?.enabled == true, ::choose,
            detail = stringResource(R.string.help_use_home), enabled = role != null && !changing)
        val status = when (role?.defaultHome) {
            true -> R.string.default_home_yes
            false -> R.string.default_home_no
            null -> R.string.settings_reading_home_role
        }
        SettingDescription(stringResource(status))
        if (role?.enabled == true && role?.defaultHome == false) {
            ActionRow(stringResource(R.string.choose_default_home)) { choose(true) }
        }
    }
    ToggleRow(stringResource(R.string.hide_status_bar), options.hideStatusBar,
        { value -> onChange { it.copy(hideStatusBar = value) } },
        detail = stringResource(R.string.help_hide_status), enabled = !options.immersive)
    ToggleRow(stringResource(R.string.immersive), options.immersive,
        { value -> onChange { it.copy(immersive = value) } }, detail = stringResource(R.string.help_immersive))
    ToggleRow(stringResource(R.string.show_wallpaper), options.showWallpaper,
        { value -> onChange { it.copy(showWallpaper = value) } }, detail = stringResource(R.string.help_wallpaper))
}
