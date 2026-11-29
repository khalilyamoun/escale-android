package com.kyamoun.badboud.ui.quality

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.QualitySettings
import com.kyamoun.badboud.ui.components.*

@Composable
fun QualitySettingsScreen(settings: QualitySettings, onSave: (QualitySettings) -> Unit) {
    val initial = listOf(settings.veryGoodMs,settings.veryGoodLoss,settings.goodMs,settings.goodLoss,
        settings.averageMs,settings.averageLoss,settings.badMs,settings.badLoss)
    var fields by rememberSaveable(initial) { mutableStateOf<List<String>>(initial.map(Int::toString)) }
    val v = fields.map { it.toIntOrNull() ?: -1 }
    val draft = settings.copy(veryGoodMs=v[0],veryGoodLoss=v[1],goodMs=v[2],goodLoss=v[3],
        averageMs=v[4],averageLoss=v[5],badMs=v[6],badLoss=v[7])
    FormColumn {
        ToggleRow(stringResource(R.string.q_measure),settings.enabled,{ onSave(settings.copy(enabled=it)) },
            detail = stringResource(R.string.help_quality_probes))
        SettingDescription(stringResource(R.string.help_quality_limits))
        listOf(R.string.q_very_good,R.string.q_good,R.string.q_average,R.string.q_bad).forEachIndexed { i,label ->
            Section(stringResource(label)) {
                if (label == R.string.q_bad) SettingDescription(stringResource(R.string.help_quality_bad))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (offset in 0..1) {
                        val index = 2*i+offset
                        OutlinedTextField(fields[index],{ number ->
                            if (number.length <= 5 && number.all(Char::isDigit))
                                fields = fields.mapIndexed { i, old -> if (i == index) number else old }
                        },Modifier.weight(1f),singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),
                            label={ Text(stringResource(if(offset==0) R.string.q_limit_ms else R.string.q_limit_loss)) })
                    }
                }
            }
        }
        if (!draft.valid()) Text(stringResource(R.string.q_invalid),color=MaterialTheme.colorScheme.error)
        Button(enabled=draft.valid() && draft!=settings,onClick={ onSave(draft) }) { Text(stringResource(R.string.save)) }
    }
}
