package com.kyamoun.badboud.ui.automation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.ui.theme.TextAction
import com.kyamoun.badboud.R
import com.kyamoun.badboud.ui.components.fieldColors
import com.kyamoun.badboud.domain.VpnAction
import com.kyamoun.badboud.domain.VpnSchedule
import com.kyamoun.badboud.ui.components.*
import com.kyamoun.badboud.ui.theme.LocalTheme
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.UUID

@Composable
internal fun ScheduleList(schedules: List<VpnSchedule>, showExample: Boolean, onReorder: (String, Int) -> Unit,
                          onChange: ((List<VpnSchedule>) -> List<VpnSchedule>) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    val editing = schedules.firstOrNull { it.id == editingId }
    var adding by rememberSaveable { mutableStateOf(false) }
    var ordering by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SectionHeading(stringResource(R.string.schedules), Modifier.weight(1f))
        if (schedules.isNotEmpty()) TextAction(onClick = { ordering = !ordering }) {
            Text(stringResource(if (ordering) R.string.done else R.string.edit))
        }
    }
    SettingDescription(stringResource(R.string.help_schedule))
    if (showExample) SettingDescription(stringResource(R.string.help_schedule_example))
    if (schedules.isEmpty() && !showExample) EmptyState(stringResource(R.string.no_schedules))
    OrderedRows(schedules, VpnSchedule::id, VpnSchedule::time, ordering, { ordering = it },
        { editingId = it.id }, onReorder, Modifier.fillMaxWidth().heightIn(max = 360.dp)) { schedule ->
        Row(Modifier.fillMaxWidth(),verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(stringResource(if (schedule.action == VpnAction.On) R.string.schedule_on else R.string.schedule_off,schedule.time))
                Text(schedule.days.sortedBy { it.value }.joinToString(" ") {
                    it.getDisplayName(TextStyle.SHORT,locale)
                },style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val description = stringResource(if (schedule.action == VpnAction.On) R.string.schedule_on else R.string.schedule_off, schedule.time)
            Switch(schedule.enabled, { enabled ->
                onChange { current -> current.map { if (it.id == schedule.id) it.copy(enabled = enabled) else it } }
            }, modifier = Modifier.semantics { contentDescription = description }, colors = switchColors())
        }
    }
    ActionRow(stringResource(R.string.add_schedule)) { adding = true }
    if (adding || editing != null) ScheduleEditor(editing,{ adding = false; editingId = null },{ item ->
        val insert = editing == null
        onChange { current -> if (insert) current + item else current.map { if (it.id == item.id) item else it } }
        adding = false; editingId = null
    },editing?.let { item -> { onChange { current -> current.filterNot { it.id == item.id } }; editingId = null } })
}

@Composable
private fun ScheduleEditor(original: VpnSchedule?, onDismiss: () -> Unit,
                           onSave: (VpnSchedule) -> Unit, onDelete: (() -> Unit)?) {
    val locale = LocalConfiguration.current.locales[0]
    var time by rememberSaveable { mutableStateOf(original?.time ?: "22:00") }
    var action by rememberSaveable { mutableStateOf(original?.action ?: VpnAction.On) }
    var days by rememberSaveable { mutableStateOf((original?.days ?: DayOfWeek.values().toSet()).map { it.value }.toIntArray()) }
    val valid = Regex("\\d{2}:\\d{2}").matches(time) && runCatching { LocalTime.parse(time) }.isSuccess
    FormDialog(onDismissRequest = onDismiss,title = { Text(stringResource(if (original == null) R.string.add_schedule else R.string.edit_schedule)) },text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ChoiceField(stringResource(R.string.action),VpnAction.entries.toList(),action,
                { if (it == VpnAction.On) stringResource(R.string.on) else stringResource(R.string.off) },{ action = it })
            OutlinedTextField(time,{ time = it },label = { Text(stringResource(R.string.time_24h)) },singleLine = true,
                modifier = Modifier.fillMaxWidth(), textStyle = endpointInputStyle(),
                supportingText = if (!valid) ({ Text(stringResource(R.string.schedule_time_hint)) }) else null,
                isError = !valid,keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                colors = fieldColors())
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = (maxWidth / (64.dp * LocalDensity.current.fontScale)).toInt().coerceIn(1, 4)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    DayOfWeek.values().toList().chunked(columns).forEach { weekPart ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            weekPart.forEach { day ->
                                val picked = day.value in days
                                val dayName = day.getDisplayName(TextStyle.FULL, locale)
                                Surface(checked = picked, onCheckedChange = { checked ->
                                    days = if (checked) days + day.value else days.filterNot { it == day.value }.toIntArray()
                                }, modifier = Modifier.weight(1f).semantics { contentDescription = dayName },
                                    shape = MaterialTheme.shapes.extraSmall,
                                    color = if (picked) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface) {
                                    Column(Modifier.heightIn(min = 48.dp), horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center) {
                                        Text(day.getDisplayName(TextStyle.SHORT, locale), style = MaterialTheme.typography.labelLarge)
                                        if (picked) HorizontalDivider(Modifier.width(16.dp), color = LocalTheme.current.actionText)
                                    }
                                }
                            }
                            repeat(columns - weekPart.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            if (onDelete != null) TextAction(onClick = onDelete) { Text(stringResource(R.string.delete),
                color = MaterialTheme.colorScheme.error) }
        }
    },confirmButton = { TextAction(enabled = valid && days.isNotEmpty(),onClick = {
        onSave(VpnSchedule(original?.id ?: UUID.randomUUID().toString(),action,time,days.map(DayOfWeek::of).toSet(),original?.enabled ?: true))
    }) { Text(stringResource(R.string.save)) } },dismissButton = {
        TextAction(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
    })
}
