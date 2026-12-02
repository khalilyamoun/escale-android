package com.kyamoun.escale.ui.quality

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kyamoun.escale.R
import com.kyamoun.escale.domain.QualitySettings
import com.kyamoun.escale.domain.ServiceStatus
import com.kyamoun.escale.domain.StatusRules
import com.kyamoun.escale.ui.components.*

@Composable
fun QualitySettingsScreen(settings: QualitySettings, onSave: (QualitySettings) -> Unit) {
    var slow by rememberSaveable(settings.slowMs) { mutableStateOf(settings.slowMs.toString()) }
    val draft = settings.copy(slowMs = slow.toIntOrNull() ?: -1)

    FormColumn {
        ToggleRow(stringResource(R.string.q_measure), settings.enabled, { onSave(settings.copy(enabled = it)) },
            detail = stringResource(R.string.help_quality_probes))
        OutlinedTextField(slow, { number -> if (number.length <= 5 && number.all(Char::isDigit)) slow = number },
            Modifier.fillMaxWidth(), singleLine = true, enabled = settings.enabled,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            textStyle = endpointInputStyle(), isError = !draft.valid(),
            label = { Text(stringResource(R.string.status_slow_limit)) },
            supportingText = {
                if (draft.valid()) SettingDescription(stringResource(R.string.help_status_slow))
                else Text(stringResource(R.string.status_slow_invalid, StatusRules.SLOW_RANGE.first, StatusRules.SLOW_RANGE.last))
            },
            colors = fieldColors())
        Button(enabled = draft.valid() && draft != settings, shape = MaterialTheme.shapes.small,
            onClick = { onSave(draft) }) { Text(stringResource(R.string.save)) }
        Section(stringResource(R.string.status_meanings)) {
            for ((status, meaning) in listOf(
                ServiceStatus.Up to R.string.status_up_meaning,
                ServiceStatus.Slow to R.string.status_slow_meaning,
                ServiceStatus.Down to R.string.status_down_meaning,
                ServiceStatus.Unknown to R.string.status_unknown_meaning,
                ServiceStatus.NeedsVpn to R.string.status_needs_vpn_meaning,
            )) {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatusMark(status, size = 10)
                    Column {
                        Text(statusName(status), style = MaterialTheme.typography.bodyLarge)
                        SettingDescription(stringResource(meaning))
                    }
                }
            }
        }
    }
}
