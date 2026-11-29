package com.kyamoun.badboud.ui.automation

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.*
import java.text.DateFormat
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun ProviderPanel(services: AppServices, vpn: VpnConfig, onChange: (VpnConfig) -> Unit) {
    var picker by remember { mutableStateOf(false) }
    ToggleRow(stringResource(R.string.vpn_required),vpn.required,{ required ->
        onChange(vpn.copy(required = required,provider = if (!required) VpnProviderId.None else
            vpn.provider.takeUnless { it == VpnProviderId.None } ?: VpnProviderId.Tailscale))
    })
    if (vpn.required) {
        val providers = remember(services) { services.vpnRegistry.all(services.context).filter { it.id != VpnProviderId.None } }
        ChoiceField(stringResource(R.string.provider),providers.map { it.id },vpn.provider,
            { id -> providers.firstOrNull { it.id == id }?.displayName ?: stringResource(R.string.none) },
            { onChange(vpn.copy(provider = it)) })
        if (vpn.provider == VpnProviderId.WireGuard || vpn.provider == VpnProviderId.OpenVpnAndroid) {
            var tunnel by rememberSaveable(vpn.provider) { mutableStateOf(vpn.tunnelName.orEmpty()) }
            var focused by remember { mutableStateOf(false) }
            LaunchedEffect(vpn.tunnelName) { if (!focused) tunnel = vpn.tunnelName.orEmpty() }
            OutlinedTextField(tunnel,{
                tunnel = it
                onChange(vpn.copy(tunnelName = it.ifBlank { null }))
            },
                label = { Text(stringResource(if (vpn.provider == VpnProviderId.WireGuard) R.string.tunnel_name else R.string.profile_name)) },
                singleLine = true,modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused })
        }
        if (vpn.provider == VpnProviderId.Other) {
            OutlinedButton(onClick = { picker = true },modifier = Modifier.fillMaxWidth()) {
                Text(vpn.customPackage ?: stringResource(R.string.choose_vpn_app))
            }
        }
    }
    if (picker) AppPickerDialog(true,{ onChange(vpn.copy(customPackage = it)); picker = false },{ picker = false })
}

@Composable
fun AutomationPanel(services: AppServices, automation: Automation, onChange: (Automation) -> Unit) {
    val idle = automation.idleOff
    var customMinutes by remember(idle.minutes) { mutableStateOf(idle.minutes.toString()) }
    val selected = if (!idle.enabled) 0 else idle.minutes.takeIf { it in listOf(30,60,120) } ?: -1
    ChoiceField(stringResource(R.string.idle_off),listOf(0,30,60,120,-1),selected,
        { value -> when(value) {
            0 -> stringResource(R.string.off); -1 -> stringResource(R.string.custom)
            60 -> stringResource(R.string.one_hour); 120 -> stringResource(R.string.two_hours)
            else -> stringResource(R.string.thirty_minutes)
        } }, { value ->
            onChange(automation.copy(idleOff = idle.copy(enabled = value != 0,
                minutes = if (value > 0) value else idle.minutes)))
            if (value == -1) customMinutes = ""
        })
    if (idle.enabled) {
        OutlinedTextField(customMinutes,{ text ->
            customMinutes = text.filter(Char::isDigit)
            customMinutes.toIntOrNull()?.takeIf { it in 1..10080 }?.let {
                onChange(automation.copy(idleOff = idle.copy(minutes = it)))
            }
        },label = { Text(stringResource(R.string.minutes)) },singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),modifier = Modifier.fillMaxWidth())
        ChoiceField(stringResource(R.string.idle_mode),IdleMode.entries.toList(),idle.mode,
            { if (it == IdleMode.Hard) stringResource(R.string.hard) else stringResource(R.string.safe) },
            { onChange(automation.copy(idleOff = idle.copy(mode = it))) })
        ToggleRow(stringResource(R.string.device_traffic),idle.countDeviceTraffic,
            { onChange(automation.copy(idleOff = idle.copy(countDeviceTraffic = it))) },
            stringResource(R.string.device_traffic_detail))
    }
    ToggleRow(stringResource(R.string.suggest_vpn),automation.suggestVpn,{ onChange(automation.copy(suggestVpn = it)) })
    ScheduleList(automation.schedules,{ onChange(automation.copy(schedules = it)) })
    val runtime by services.stateStore.state.collectAsState()
    if (idle.enabled || automation.schedules.any { it.enabled } || runtime.quickOffAt != null) AutomationPermissions(services)
}

@Composable
fun AutomationPermissions(services: AppServices) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    val notificationRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val exactRequest = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh++ }
    val notificationsEnabled = remember(refresh) { NotificationManagerCompat.from(context).areNotificationsEnabled() }
    if (!notificationsEnabled) {
        Text(stringResource(R.string.notification_reason),style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = {
            if (Build.VERSION.SDK_INT >= 33) notificationRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
            else exactRequest.launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,context.packageName))
        }) { Text(stringResource(R.string.allow_notifications)) }
    }
    if (!services.scheduler.canScheduleExact()) {
        Text(stringResource(R.string.inexact_notice),style = MaterialTheme.typography.bodySmall)
        if (Build.VERSION.SDK_INT >= 31) OutlinedButton(onClick = {
            runCatching { exactRequest.launch(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:${context.packageName}"))) }
        }) { Text(stringResource(R.string.allow_exact_alarms)) }
    }
}

@Composable
fun AutomationScreen(services: AppServices, config: Config, onVpnConfig: (VpnConfig) -> Unit,
                     onAutomation: (Automation) -> Unit, busy: Boolean,
                     onConnect: () -> Unit, onDisconnect: () -> Unit, onTimer: (Int) -> Unit) {
    val runtime by services.stateStore.state.collectAsState()
    FormColumn {
        Section(stringResource(R.string.vpn)) {
            ProviderPanel(services,config.vpn,onVpnConfig)
            if (config.vpn.required) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onConnect,enabled = !busy,modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.connect))
                }
                OutlinedButton(onClick = onDisconnect,enabled = !busy,modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.disconnect))
                }
            }
        }
        if (config.vpn.required && config.vpn.provider != VpnProviderId.None) {
            ChoiceField(stringResource(R.string.quick_timer),listOf(30,60,120),30,
                { stringResource(when(it) { 60 -> R.string.on_one_hour; 120 -> R.string.on_two_hours; else -> R.string.on_thirty_minutes }) },
                onTimer)
        }
        HorizontalDivider()
        if (config.vpn.required && config.vpn.provider != VpnProviderId.None)
            Section(stringResource(R.string.automation)) { AutomationPanel(services,config.automation,onAutomation) }
        HorizontalDivider()
        Section(stringResource(R.string.event_log)) {
            if (runtime.logs.isEmpty()) Text(stringResource(R.string.no_events),color = MaterialTheme.colorScheme.onSurfaceVariant)
            runtime.logs.forEach { event ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(event.time)),
                        style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.event_action,event.trigger,event.action),style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.event_result,event.result,event.latencyMs),style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun ScheduleList(schedules: List<VpnSchedule>, onChange: (List<VpnSchedule>) -> Unit) {
    var editing by remember { mutableStateOf<VpnSchedule?>(null) }
    var adding by remember { mutableStateOf(false) }
    Text(stringResource(R.string.schedules),style = MaterialTheme.typography.titleMedium)
    schedules.forEach { schedule ->
        Row(Modifier.fillMaxWidth(),verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable { editing = schedule }.padding(vertical = 8.dp)) {
                Text(stringResource(if (schedule.action == VpnAction.On) R.string.schedule_on else R.string.schedule_off,schedule.time))
                Text(schedule.days.sortedBy { it.value }.joinToString(" ") {
                    it.getDisplayName(TextStyle.SHORT,Locale.getDefault())
                },style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(schedule.enabled,{ enabled -> onChange(schedules.map { if (it.id == schedule.id) it.copy(enabled = enabled) else it }) })
        }
    }
    TextButton(onClick = { adding = true }) { Text(stringResource(R.string.add_schedule)) }
    if (adding || editing != null) ScheduleEditor(editing,{ adding = false; editing = null },{ item ->
        onChange(if (editing == null) schedules + item else schedules.map { if (it.id == item.id) item else it })
        adding = false; editing = null
    },editing?.let { item -> { onChange(schedules.filterNot { it.id == item.id }); editing = null } })
}

@Composable
private fun ScheduleEditor(original: VpnSchedule?, onDismiss: () -> Unit,
                           onSave: (VpnSchedule) -> Unit, onDelete: (() -> Unit)?) {
    var time by remember { mutableStateOf(original?.time ?: "22:00") }
    var action by remember { mutableStateOf(original?.action ?: VpnAction.On) }
    var days by remember { mutableStateOf(original?.days ?: DayOfWeek.values().toList().toSet()) }
    val valid = Regex("\\d{2}:\\d{2}").matches(time) && runCatching { LocalTime.parse(time) }.isSuccess
    AlertDialog(onDismissRequest = onDismiss,title = { Text(stringResource(R.string.schedule)) },text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ChoiceField(stringResource(R.string.action),VpnAction.entries.toList(),action,
                { if (it == VpnAction.On) stringResource(R.string.on) else stringResource(R.string.off) },{ action = it })
            OutlinedTextField(time,{ time = it },label = { Text(stringResource(R.string.time_24h)) },singleLine = true,
                isError = !valid,keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii))
            Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                DayOfWeek.values().toList().forEach { day ->
                    val picked = day in days
                    Surface(onClick = { days = if (picked) days - day else days + day },
                        modifier = Modifier.weight(1f),shape = MaterialTheme.shapes.small,
                        color = if (picked) MaterialTheme.colorScheme.primary.copy(alpha = .15f) else MaterialTheme.colorScheme.surface) {
                        Text(day.getDisplayName(TextStyle.NARROW,Locale.getDefault()),Modifier.padding(vertical = 12.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            color = if (picked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            if (onDelete != null) TextButton(onClick = onDelete) { Text(stringResource(R.string.delete),
                color = MaterialTheme.colorScheme.error) }
        }
    },confirmButton = { TextButton(enabled = valid && days.isNotEmpty(),onClick = {
        onSave(VpnSchedule(original?.id ?: UUID.randomUUID().toString(),action,time,days,original?.enabled ?: true))
    }) { Text(stringResource(R.string.save)) } },dismissButton = {
        TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
    })
}
