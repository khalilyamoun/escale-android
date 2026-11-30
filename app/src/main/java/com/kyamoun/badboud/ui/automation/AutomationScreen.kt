package com.kyamoun.badboud.ui.automation

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import com.kyamoun.badboud.ui.theme.TextAction
import com.kyamoun.badboud.vpn.CONTROL_TUNNELS
import com.kyamoun.badboud.vpn.needsTunnelPermission
import androidx.core.net.toUri
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.automation.NotificationHelper
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.*
import java.text.DateFormat
import java.util.Date

@Composable
fun ProviderPanel(services: AppServices, vpn: VpnConfig, onChange: ((VpnConfig) -> VpnConfig) -> Unit) {
    var picker by rememberSaveable { mutableStateOf(false) }
    ToggleRow(stringResource(R.string.vpn_required),vpn.required,{ required ->
        onChange { current -> current.copy(required = required, provider = if (!required) VpnProviderId.None else
            current.provider.takeUnless { it == VpnProviderId.None } ?: VpnProviderId.Tailscale) }
    }, detail = stringResource(R.string.help_vpn_required))
    if (vpn.required) {
        ToggleRow(stringResource(R.string.connect_before_open), vpn.connectBeforeOpen,
            { enabled -> onChange { it.copy(connectBeforeOpen = enabled) } }, detail = stringResource(R.string.connect_before_help))
        val providers by produceState(VpnProviderId.entries.filter { it != VpnProviderId.None }, services) {
            value = withContext(Dispatchers.IO) {
                services.vpnRegistry.all(services.context).map { it.id }.filter { it != VpnProviderId.None }
            }
        }
        ChoiceField(stringResource(R.string.provider),providers,vpn.provider,
            { id -> services.vpnRegistry.get(id).displayName },
            { id -> onChange { it.copy(provider = id) } }, detail = stringResource(R.string.help_vpn_provider))
        if (vpn.provider == VpnProviderId.WireGuard || vpn.provider == VpnProviderId.OpenVpnAndroid) {
            var tunnel by rememberSaveable(vpn.provider) { mutableStateOf(vpn.tunnelName.orEmpty()) }
            var focused by remember { mutableStateOf(false) }
            LaunchedEffect(vpn.tunnelName) { if (!focused) tunnel = vpn.tunnelName.orEmpty() }
            OutlinedTextField(tunnel,{
                tunnel = it
                val name = it.ifBlank { null }
                onChange { current -> current.copy(tunnelName = name) }
            },
                label = { Text(stringResource(if (vpn.provider == VpnProviderId.WireGuard) R.string.tunnel_name else R.string.profile_name)) },
                supportingText = { SettingDescription(stringResource(R.string.help_vpn_profile)) },
                singleLine = true,modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
                colors = fieldColors())
        }
        if (vpn.provider == VpnProviderId.WireGuard) WireGuardPermission()
        if (vpn.provider == VpnProviderId.Other) {
            ActionRow(vpn.customPackage ?: stringResource(R.string.choose_vpn_app), stringResource(R.string.help_vpn_other)) { picker = true }
        }
    }
    if (picker) AppPickerDialog(true,{ selected -> onChange { it.copy(customPackage = selected) }; picker = false },{ picker = false })
}

@Composable
fun AutomationPanel(services: AppServices, automation: Automation, showScheduleExample: Boolean = false,
                    onChange: ((Automation) -> Automation) -> Unit) {
    val idle = automation.idleOff
    var custom by rememberSaveable { mutableStateOf(idle.enabled && idle.minutes !in listOf(30,60,120)) }
    var customMinutes by rememberSaveable { mutableStateOf(idle.minutes.toString()) }
    val selected = if (!idle.enabled) 0 else if (custom) -1 else idle.minutes.takeIf { it in listOf(30,60,120) } ?: -1
    ChoiceField(stringResource(R.string.idle_off),listOf(0,30,60,120,-1),selected,
        { value -> when(value) {
            0 -> stringResource(R.string.off); -1 -> stringResource(R.string.custom)
            60 -> stringResource(R.string.one_hour); 120 -> stringResource(R.string.two_hours)
            else -> stringResource(R.string.thirty_minutes)
        } }, { value ->
            custom = value == -1
            if (custom) customMinutes = idle.minutes.toString()
            onChange { current -> current.copy(idleOff = current.idleOff.copy(
                enabled = value != 0, minutes = if (value > 0) value else current.idleOff.minutes)) }
        }, detail = stringResource(R.string.help_idle_off))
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
        ChoiceField(stringResource(R.string.idle_mode),IdleMode.entries.toList(),idle.mode,
            { if (it == IdleMode.Hard) stringResource(R.string.hard) else stringResource(R.string.safe) },
            { mode -> onChange { it.copy(idleOff = it.idleOff.copy(mode = mode)) } }, detail = stringResource(R.string.help_idle_mode))
        ToggleRow(stringResource(R.string.device_traffic),idle.countDeviceTraffic,
            { count -> onChange { it.copy(idleOff = it.idleOff.copy(countDeviceTraffic = count)) } },
            stringResource(R.string.device_traffic_detail))
    }
    val leave = automation.afterLeave
    ChoiceField(stringResource(R.string.turn_off_after_leaving), LeaveOff.choices, leave.seconds,
        { seconds -> when {
            seconds == null -> stringResource(R.string.off)
            seconds == 0 -> stringResource(R.string.leave_immediately)
            seconds < 60 -> stringResource(R.string.timer_seconds, seconds)
            else -> stringResource(R.string.timer_minutes, seconds / 60)
        } },
        { seconds -> onChange { it.copy(afterLeave = it.afterLeave.copy(seconds = seconds)) } },
        detail = stringResource(R.string.help_after_leaving),
        menuHelp = stringResource(R.string.help_after_leaving_apps))
    if (leave.enabled) {
        ChoiceField(stringResource(R.string.leave_timer_mode), IdleMode.entries, leave.mode,
            { mode -> stringResource(if (mode == IdleMode.Hard) R.string.hard else R.string.safe) },
            { mode -> onChange { it.copy(afterLeave = it.afterLeave.copy(mode = mode)) } })
    }
    ToggleRow(stringResource(R.string.suggest_vpn),automation.suggestVpn,{ suggest -> onChange { it.copy(suggestVpn = suggest) } },
        detail = stringResource(R.string.help_suggest_vpn))
    Spacer(Modifier.height(12.dp))
    val setupId = services.configStore.config.value.activeSetupId
    ScheduleList(automation.schedules, showScheduleExample, { id, index ->
        services.scope.launch {
            services.configStore.reorderActive(setupId) { current ->
                current.editSetup(setupId) { setup -> setup.copy(automation = setup.automation.copy(
                    schedules = moveItem(setup.automation.schedules, id, index, VpnSchedule::id))) }
            }
        }
    }) { change -> onChange { it.copy(schedules = change(it.schedules)) } }
    val runtime by services.stateStore.state.collectAsStateWithLifecycle()
    if (idle.enabled || leave.enabled || automation.schedules.any { it.enabled } || (runtime.ownerSetupId == setupId && runtime.quickOffAt != null)) {
        AutomationPermissions(services)
    }
}

@Composable
fun AutomationPermissions(services: AppServices) {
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
    if (!appNotifications || channelBlocked) {
        ActionRow(stringResource(R.string.allow_notifications), stringResource(R.string.notification_reason)) {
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
    if (Build.VERSION.SDK_INT >= 31 && !services.scheduler.canScheduleExact()) {
        ActionRow(stringResource(R.string.allow_exact_alarms), stringResource(R.string.inexact_notice)) {
            runCatching { exactRequest.launch(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                "package:${context.packageName}".toUri())) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AutomationScreen(services: AppServices, config: Config, onVpnConfig: ((VpnConfig) -> VpnConfig) -> Unit,
                     onAutomation: ((Automation) -> Automation) -> Unit, busy: Boolean,
                     onConnect: () -> Unit, onDisconnect: () -> Unit, onTimer: (Int) -> Unit) {
    val runtime by services.stateStore.state.collectAsStateWithLifecycle()
    val locale = LocalConfiguration.current.locales[0]
    val logDate = remember(locale) { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale) }
    FormColumn {
        Section(stringResource(R.string.vpn)) {
            ProviderPanel(services,config.vpn,onVpnConfig)
            if (config.vpn.required && config.vpn.provider != VpnProviderId.None && config.setups.any {
                it.id != config.activeSetupId && it.vpn.required && it.vpn.provider == config.vpn.provider
            }) {
                SettingDescription(stringResource(if (config.vpn.provider == VpnProviderId.Tailscale)
                    R.string.shared_tailscale_provider else R.string.shared_vpn_provider))
            }
            if (config.vpn.required && config.vpn.provider != VpnProviderId.None) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onConnect, enabled = !busy, shape = MaterialTheme.shapes.small) {
                    Text(stringResource(R.string.connect))
                }
                TextAction(onClick = onDisconnect, enabled = !busy) {
                    Text(stringResource(R.string.disconnect))
                }
            }
        }
        if (config.vpn.required && config.vpn.provider != VpnProviderId.None) {
            Section(stringResource(R.string.quick_timer)) {
                SettingDescription(stringResource(R.string.help_quick_timer))
                runtime.quickOffAt?.takeIf { runtime.ownerSetupId == config.activeSetupId }?.let { deadline ->
                    Text(stringResource(R.string.until_time, DateFormat.getTimeInstance(DateFormat.SHORT, locale).format(Date(deadline))),
                        style = MaterialTheme.typography.bodySmall)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(30,60,120).forEach { minutes ->
                        TextAction(onClick = { onTimer(minutes) }, enabled = !busy) {
                            Text(stringResource(when(minutes) {
                                60 -> R.string.one_hour
                                120 -> R.string.two_hours
                                else -> R.string.thirty_minutes
                            }))
                        }
                    }
                }
            }
            Section(stringResource(R.string.automation)) { AutomationPanel(services, config.automation, onChange = onAutomation) }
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

@Composable
private fun WireGuardPermission() {
    val context = LocalContext.current
    var revision by remember { mutableIntStateOf(0) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { revision++ }
    val needed by produceState(false, context, revision) {
        value = needsTunnelPermission(context)
    }
    if (needed) ActionRow(stringResource(R.string.allow_tunnel_control), stringResource(R.string.help_tunnel_permission)) {
        request.launch(CONTROL_TUNNELS)
    }
}
