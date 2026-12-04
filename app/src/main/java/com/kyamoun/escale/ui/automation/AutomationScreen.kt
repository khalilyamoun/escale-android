package com.kyamoun.escale.ui.automation

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import com.kyamoun.escale.ui.theme.TextAction
import androidx.core.net.toUri
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.launch
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kyamoun.escale.automation.NotificationHelper
import com.kyamoun.escale.AppServices
import com.kyamoun.escale.R
import com.kyamoun.escale.quickVpnTimers
import com.kyamoun.escale.domain.*
import com.kyamoun.escale.ui.components.*
import java.text.DateFormat
import java.util.Date

@Composable
private fun TurnOffSettings(automation: Automation, onChange: ((Automation) -> Automation) -> Unit) {
    val leave = automation.afterLeave
    ChoiceField(stringResource(R.string.vpn_after_leaving), LeaveOff.choices, leave.seconds,
        { seconds -> when {
            seconds == null -> stringResource(R.string.off)
            seconds == 0 -> stringResource(R.string.leave_immediately)
            seconds < 60 -> stringResource(R.string.timer_seconds, seconds)
            else -> stringResource(R.string.timer_minutes, seconds / 60)
        } }, { seconds -> onChange { it.copy(afterLeave = it.afterLeave.copy(seconds = seconds)) } },
        detail = stringResource(R.string.vpn_after_leaving_help))
    val idle = automation.idleOff
    var custom by rememberSaveable { mutableStateOf(idle.enabled && idle.minutes !in listOf(30,60,120)) }
    var customMinutes by rememberSaveable { mutableStateOf(idle.minutes.toString()) }
    val selected = if (!idle.enabled) 0 else if (custom) -1 else idle.minutes.takeIf { it in listOf(30,60,120) } ?: -1
    ChoiceField(stringResource(R.string.vpn_when_idle),listOf(0,30,60,120,-1),selected,
        { value -> when(value) {
            0 -> stringResource(R.string.off); -1 -> stringResource(R.string.custom)
            60 -> stringResource(R.string.one_hour); 120 -> stringResource(R.string.two_hours)
            else -> stringResource(R.string.thirty_minutes)
        } }, { value ->
            custom = value == -1
            if (custom) customMinutes = idle.minutes.toString()
            onChange { current -> current.copy(idleOff = current.idleOff.copy(
                enabled = value != 0, minutes = if (value > 0) value else current.idleOff.minutes)) }
        }, detail = stringResource(R.string.vpn_when_idle_help))
    if (idle.enabled) {
        if (selected == -1) OutlinedTextField(customMinutes,{ text ->
            customMinutes = text.filter(Char::isDigit)
            customMinutes.toIntOrNull()?.takeIf { it in 1..10080 }?.let {
                val minutes = it
                onChange { current -> current.copy(idleOff = current.idleOff.copy(minutes = minutes)) }
            }
        },label = { Text(stringResource(R.string.minutes)) },singleLine = true,
            isError = (customMinutes.toIntOrNull() ?: 0) !in 1..10080,
            supportingText = if ((customMinutes.toIntOrNull() ?: 0) !in 1..10080)
                ({ Text(stringResource(R.string.custom_idle_range)) }) else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),modifier = Modifier.fillMaxWidth(),
            colors = fieldColors())
        ToggleRow(stringResource(R.string.vpn_count_traffic),idle.countDeviceTraffic,
            { count -> onChange { it.copy(idleOff = it.idleOff.copy(countDeviceTraffic = count)) } },
            stringResource(R.string.vpn_count_traffic_help))
    }
    ToggleRow(stringResource(R.string.vpn_ask_before_off), automation.askBeforeTurningOff,
        { ask -> onChange { it.copy(askBeforeTurningOff = ask) } }, stringResource(R.string.vpn_ask_before_off_help),
        enabled = idle.enabled || leave.enabled)
}

@Composable
internal fun AutomationPanel(services: AppServices, setupId: String, automation: Automation, onboarding: Boolean = false,
                             onChange: ((Automation) -> Automation) -> Unit) {
    Section(stringResource(R.string.turn_off_automatically)) { TurnOffSettings(automation, onChange) }
    Column(Modifier.fillMaxWidth()) {
        ScheduleList(automation.schedules, { id, index ->
            services.scope.launch {
                services.configStore.reorderActive(setupId) { current ->
                    current.editSetup(setupId) { setup -> setup.copy(automation = setup.automation.copy(
                        schedules = moveItem(setup.automation.schedules, id, index, VpnSchedule::id))) }
                }
            }
        }) { change -> onChange { it.copy(schedules = change(it.schedules)) } }
    }
    val runtime by services.stateStore.state.collectAsStateWithLifecycle()
    val hasTimer = automation.idleOff.enabled || automation.afterLeave.enabled || automation.schedules.any { it.enabled } ||
        (runtime.ownerSetupId == setupId && runtime.quickOffAt != null)
    val config by services.configStore.config.collectAsStateWithLifecycle()
    // Usage access only helps when leaving an app opened from Escale would otherwise wait for the screen lock.
    val opensVpnApps = automation.afterLeave.enabled && config.setups.find { it.id == setupId }?.services
        ?.any { it.kind == ServiceKind.App && it.needsVpn } == true
    if (!onboarding || hasTimer) AutomationPermissions(services, hasTimer, opensVpnApps)
}

@Composable
private fun AutomationPermissions(services: AppServices, hasTimer: Boolean, opensVpnApps: Boolean = false) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    val notificationRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val exactRequest = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh++ }
    var requested by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        refresh++
        onPauseOrDispose {}
    }
    val manager = remember(context) { context.getSystemService(NotificationManager::class.java) }
    val appNotifications = remember(manager, refresh) { manager.areNotificationsEnabled() }
    val channelBlocked = remember(manager, refresh) {
        manager.getNotificationChannel(NotificationHelper.AUTOMATION_CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
    }
    val needsExact = hasTimer && Build.VERSION.SDK_INT >= 31 && !services.scheduler.canScheduleExact()
    val needsUsage = opensVpnApps && remember(refresh) { !services.usage.hasUsageAccess() }
    if (!appNotifications || channelBlocked || needsExact || needsUsage) Section(stringResource(R.string.vpn_permissions)) {
        if (needsUsage) {
            ActionRow(stringResource(R.string.allow_usage_for_leave), stringResource(R.string.allow_usage_for_leave_help)) {
                runCatching { exactRequest.launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
            }
        }
        if (!appNotifications || channelBlocked) {
            ActionRow(stringResource(R.string.allow_notifications), stringResource(R.string.vpn_notifications_help)) {
                if (Build.VERSION.SDK_INT >= 33 && !requested &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    requested = true
                    notificationRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    val intent = if (appNotifications && channelBlocked) {
                        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_CHANNEL_ID, NotificationHelper.AUTOMATION_CHANNEL)
                    } else Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    runCatching { exactRequest.launch(intent.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }
                }
            }
        }
        if (needsExact && Build.VERSION.SDK_INT >= 31) {
            ActionRow(stringResource(R.string.allow_exact_alarms), stringResource(R.string.inexact_notice)) {
                runCatching { exactRequest.launch(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    "package:${context.packageName}".toUri())) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutomationScreen(services: AppServices, config: Config, onVpnConfig: ((VpnConfig) -> VpnConfig) -> Unit,
                     onAutomation: ((Automation) -> Automation) -> Unit, vpnOn: Boolean, busy: Boolean,
                     onToggle: (Boolean) -> Unit, onTimer: (Int) -> Unit) {
    val runtime by services.stateStore.state.collectAsStateWithLifecycle()
    val locale = LocalConfiguration.current.locales[0]
    val logDate = remember(locale) { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale) }
    FormColumn {
        VpnConnectionSection(services, config, vpnOn, busy, onVpnConfig, onToggle)
        if (config.vpn.required && config.vpn.provider != VpnProviderId.None) {
            Section(stringResource(R.string.when_opening_services)) {
                ToggleRow(stringResource(R.string.vpn_before_web), config.vpn.connectBeforeOpen,
                    { enabled -> onVpnConfig { it.copy(connectBeforeOpen = enabled) } }, stringResource(R.string.vpn_before_web_help))
                ToggleRow(stringResource(R.string.vpn_open_directly), config.vpn.openDirectly,
                    { enabled -> onVpnConfig { it.copy(openDirectly = enabled) } }, stringResource(R.string.vpn_open_directly_help),
                    enabled = config.vpn.connectBeforeOpen)
                ToggleRow(stringResource(R.string.vpn_suggest_on), config.automation.suggestVpn,
                    { enabled -> onAutomation { it.copy(suggestVpn = enabled) } }, stringResource(R.string.vpn_suggest_on_help))
            }
            AutomationPanel(services, config.activeSetupId, config.automation, onChange = onAutomation)
            Section(stringResource(R.string.backup_window)) {
                if (config.vpn.provider in BackupWindow.providers) {
                    ChoiceField(stringResource(R.string.backup_window_title), BackupWindow.choices, config.automation.backupWindow,
                        { minutes -> when (minutes) {
                            null -> stringResource(R.string.off)
                            60 -> stringResource(R.string.one_hour)
                            120 -> stringResource(R.string.two_hours)
                            else -> stringResource(R.string.thirty_minutes)
                        } }, { minutes -> onAutomation { it.copy(backupWindow = minutes) } },
                        detail = stringResource(R.string.backup_window_help))
                } else SettingDescription(stringResource(R.string.backup_window_unsupported))
            }
            Section(stringResource(R.string.quick_timer)) {
                SettingDescription(stringResource(R.string.help_quick_timer))
                runtime.quickOffAt?.takeIf { runtime.ownerSetupId == config.activeSetupId }?.let { deadline ->
                    Text(stringResource(R.string.until_time, DateFormat.getTimeInstance(DateFormat.SHORT, locale).format(Date(deadline))),
                        style = MaterialTheme.typography.bodySmall)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    quickVpnTimers.forEach { (minutes, label) ->
                        TextAction(onClick = { onTimer(minutes) }, enabled = !busy) {
                            Text(stringResource(label))
                        }
                    }
                }
            }
        }
        Section(stringResource(R.string.event_log)) {
            if (runtime.logs.isEmpty()) EmptyState(stringResource(R.string.no_events))
            runtime.logs.forEach { event ->
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val action = stringResource(R.string.event_action,event.trigger,event.action)
                        Text(event.setupName?.let { stringResource(R.string.event_action, it, action) } ?: action, Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(R.string.latency_ms,event.latencyMs),style = MaterialTheme.typography.bodySmall)
                    }
                    Text(event.result, style = MaterialTheme.typography.bodyMedium)
                    Text(logDate.format(Date(event.time)),
                        style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
