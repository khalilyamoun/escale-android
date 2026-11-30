package com.kyamoun.badboud.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.R
import com.kyamoun.badboud.ui.components.endpointInputStyle
import com.kyamoun.badboud.ui.components.fieldColors
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.ChoiceField
import com.kyamoun.badboud.ui.theme.LocalTheme
import com.kyamoun.badboud.ui.theme.themeColor
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ThemeColorEditor(theme: Theme, onChange: (ThemeColorRole, String) -> Unit) {
    var role by rememberSaveable { mutableStateOf(ThemeColorRole.Accent) }
    val selected = role.read(theme.colors)
    var entry by rememberSaveable(theme.id, role) { mutableStateOf(selected) }
    ChoiceField(stringResource(R.string.theme_token), ThemeColorRole.entries, role,
        { stringResource(it.label) }, { role = it })
    val normalized = "#" + entry.trim().removePrefix("#").uppercase(Locale.ROOT)
    val valid = Contrast.isHex(normalized)
    OutlinedTextField(value = entry, onValueChange = { candidate ->
        entry = candidate
        val hex = "#" + candidate.trim().removePrefix("#").uppercase(Locale.ROOT)
        if (Contrast.isHex(hex)) onChange(role, hex)
    }, modifier = Modifier.fillMaxWidth(), singleLine = true, isError = !valid,
        textStyle = endpointInputStyle(),
        label = { Text(stringResource(R.string.theme_hex)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
        supportingText = if (valid) null else ({ Text(stringResource(R.string.theme_hex_invalid)) }),
        trailingIcon = { Swatch(selected) },
        colors = fieldColors())
    val swatches = remember(role, selected) {
        val base = BuiltInThemes.byId.getValue("graphite").colors
        val related = if (role in ThemeColorRole.VeryGood..ThemeColorRole.VeryBad) {
            listOf(base.qualityVeryGood, base.qualityGood, base.qualityAverage, base.qualityBad, base.qualityVeryBad, base.unreachable)
        } else listOf(base.text, base.accent, base.background)
        (BuiltInThemes.all.map { role.read(it.colors) } + related + selected).distinctBy { it.uppercase(Locale.ROOT) }
    }
    FlowRow(Modifier.fillMaxWidth().selectableGroup()) {
        for (hex in swatches) {
            val chosen = selected.equals(hex, ignoreCase = true)
            Box(Modifier.size(48.dp).selectable(selected = chosen, role = Role.RadioButton, onClick = {
                entry = hex
                onChange(role, hex)
            }).semantics { contentDescription = hex }, contentAlignment = Alignment.Center) {
                if (chosen) Box(Modifier.size(28.dp).border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape))
                Swatch(hex)
            }
        }
    }
    val contrast = remember(theme.colors) { Contrast.minimumTextContrast(theme.colors) }
    if (contrast < 4.5) Text(stringResource(R.string.theme_contrast_warning, contrast),
        style = MaterialTheme.typography.labelMedium, color = LocalTheme.current.colors.warning)
}

@Composable
private fun Swatch(hex: String) {
    Box(Modifier.size(20.dp).background(themeColor(hex), CircleShape)
        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
}

private val ThemeColorRole.label: Int get() = when (this) {
    ThemeColorRole.Background -> R.string.theme_background
    ThemeColorRole.Surface -> R.string.theme_surface
    ThemeColorRole.Raised -> R.string.theme_surface_raised
    ThemeColorRole.Outline -> R.string.theme_outline
    ThemeColorRole.Text -> R.string.theme_text
    ThemeColorRole.Muted -> R.string.theme_muted
    ThemeColorRole.Accent -> R.string.theme_accent
    ThemeColorRole.OnAccent -> R.string.theme_on_accent
    ThemeColorRole.VeryGood -> R.string.theme_quality_very_good
    ThemeColorRole.Good -> R.string.theme_quality_good
    ThemeColorRole.Average -> R.string.theme_quality_average
    ThemeColorRole.Bad -> R.string.theme_quality_bad
    ThemeColorRole.VeryBad -> R.string.theme_quality_very_bad
    ThemeColorRole.Unreachable -> R.string.theme_unreachable
    ThemeColorRole.Unknown -> R.string.theme_status_unknown
    ThemeColorRole.Warning -> R.string.theme_warning
}
