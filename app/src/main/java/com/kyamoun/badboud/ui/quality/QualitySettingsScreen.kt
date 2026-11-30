package com.kyamoun.badboud.ui.quality

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.QualityLevel
import com.kyamoun.badboud.domain.QualitySettings
import com.kyamoun.badboud.ui.components.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QualitySettingsScreen(settings: QualitySettings, onSave: (QualitySettings) -> Unit) {
    val initial = listOf(settings.veryGoodMs, settings.veryGoodLoss, settings.goodMs, settings.goodLoss,
        settings.averageMs, settings.averageLoss, settings.badMs, settings.badLoss)
    var fields by rememberSaveable(initial) { mutableStateOf<List<String>>(initial.map(Int::toString)) }
    val values = fields.map { it.toIntOrNull() ?: -1 }
    val draft = settings.copy(veryGoodMs = values[0], veryGoodLoss = values[1],
        goodMs = values[2], goodLoss = values[3], averageMs = values[4], averageLoss = values[5],
        badMs = values[6], badLoss = values[7])

    FormColumn {
        ToggleRow(stringResource(R.string.q_measure), settings.enabled, { onSave(settings.copy(enabled = it)) },
            detail = stringResource(R.string.help_quality_probes))
        SettingDescription(stringResource(R.string.help_quality_limits))
        listOf(QualityLevel.VeryGood, QualityLevel.Good, QualityLevel.Average, QualityLevel.Bad).forEachIndexed { tier, level ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QualityMark(level)
                    SectionHeading(levelName(level))
                }
                if (level == QualityLevel.Bad) SettingDescription(stringResource(R.string.help_quality_bad))
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val columns = if (maxWidth >= 312.dp * LocalDensity.current.fontScale) 2 else 1
                    FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = columns,
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (offset in 0..1) {
                            val index = 2 * tier + offset
                            OutlinedTextField(fields[index], { number ->
                                if (number.length <= 5 && number.all(Char::isDigit)) {
                                    fields = fields.toMutableList().also { it[index] = number }
                                }
                            }, Modifier.weight(1f), singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                textStyle = endpointInputStyle(),
                                label = { Text(stringResource(if (offset == 0) R.string.q_limit_ms else R.string.q_limit_loss)) },
                                colors = fieldColors())
                        }
                    }
                }
            }
        }
        if (!draft.valid()) Text(stringResource(R.string.q_invalid), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error)
        Button(enabled = draft.valid() && draft != settings, shape = MaterialTheme.shapes.small,
            onClick = { onSave(draft) }) { Text(stringResource(R.string.save)) }
        Section(stringResource(R.string.settings_other_results)) {
            for ((level, detail) in listOf(
                QualityLevel.VeryBad to R.string.settings_very_bad_reason,
                QualityLevel.Unreachable to R.string.settings_unreachable_reason,
                QualityLevel.Unknown to R.string.settings_unknown_reason,
            )) {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QualityMark(level)
                    Column {
                        Text(levelName(level), style = MaterialTheme.typography.bodyLarge)
                        SettingDescription(stringResource(detail))
                    }
                }
            }
        }
    }
}
