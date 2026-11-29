package com.kyamoun.badboud.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import com.kyamoun.badboud.domain.*
import com.kyamoun.badboud.ui.components.ChoiceField
import com.kyamoun.badboud.ui.theme.themeColor
import java.util.Locale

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
        label = { Text(stringResource(R.string.theme_hex)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
        supportingText = if (valid) null else ({ Text(stringResource(R.string.theme_hex_invalid)) }),
        trailingIcon = { Swatch(selected) })
    val swatches = remember(role) {
        val palette = BuiltInThemes.all.map { role.read(it.colors) }.distinct()
        // Quality colors share calibrated light/dark scales. Offer adjacent hues for those tokens.
        (palette + BuiltInThemes.all.first().colors.let { colors ->
            if (role in ThemeColorRole.VeryGood..ThemeColorRole.Unreachable) {
                listOf(colors.qualityVeryGood, colors.qualityGood, colors.qualityAverage, colors.qualityBad, colors.unreachable)
            } else listOf(colors.text, colors.accent, colors.background)
        }).distinct()
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        for (hex in swatches) Box(Modifier.size(48.dp).clickable(role = Role.Button) {
            entry = hex
            onChange(role, hex)
        }.semantics { contentDescription = hex }, contentAlignment = Alignment.Center) { Swatch(hex) }
    }
    val contrast = remember(theme.colors) { Contrast.minimumTextContrast(theme.colors) }
    if (contrast < 4.5) Text(stringResource(R.string.theme_contrast_warning, contrast),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
