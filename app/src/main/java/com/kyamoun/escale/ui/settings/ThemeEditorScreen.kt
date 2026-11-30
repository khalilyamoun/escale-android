package com.kyamoun.escale.ui.settings

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kyamoun.escale.ui.theme.TextAction
import com.kyamoun.escale.AppServices
import com.kyamoun.escale.R
import com.kyamoun.escale.domain.*
import com.kyamoun.escale.ui.components.*
import com.kyamoun.escale.ui.theme.LocalTheme
import com.kyamoun.escale.ui.theme.ThemeContent
import java.util.UUID
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThemeEditorScreen(services: AppServices, appearance: Appearance, directory: List<Service>, onAppearance: ((Appearance) -> Appearance) -> Unit) {
    val darkSystem = isSystemInDarkTheme()
    val theme = appearance.resolve(darkSystem)
    val custom = appearance.customThemes.any { it.id == theme.id }
    var editingName by rememberSaveable(theme.id) { mutableStateOf(false) }
    var deleting by rememberSaveable(theme.id) { mutableStateOf(false) }
    val radiusState = key(theme.id, theme.shape.cornerRadiusDp) {
        rememberSliderState(value = theme.shape.cornerRadiusDp.toFloat(), steps = 19, trackRange = 0f..20f)
    }
    val radius = radiusState.value.roundToInt()
    val preview = theme.copy(shape = ThemeShape(radius))

    fun edit(transform: (Theme) -> Theme) {
        onAppearance { current ->
            if (current.selectedThemeId != theme.id) current else {
                val updated = transform(current.resolve(darkSystem))
                current.select(theme.id).copy(customThemes = current.customThemes.map { if (it.id == theme.id) updated else it })
            }
        }
    }
    fun duplicate() {
        val id = UUID.randomUUID().toString()
        onAppearance { current ->
            val base = current.resolve(darkSystem)
            val names = (BuiltInThemes.all + current.customThemes).map { it.name }
            val name = generateSequence(2) { it + 1 }.map { "${base.name} $it" }
                .first { candidate -> names.none { it.equals(candidate, ignoreCase = true) } }
            val copy = base.copy(id = id, name = name, baseThemeId = base.baseThemeId ?: base.id.takeIf { it in BuiltInThemes.byId })
            current.select(id).copy(customThemes = current.customThemes + copy)
        }
    }
    // Keep editing controls legible even while trying identical foreground and background colors.
    val controls = if (custom) BuiltInThemes.byId.getValue(if (theme.isDark) "graphite" else "paper") else theme
    ThemeContent(controls) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val stickyPreview = maxHeight >= 480.dp * LocalDensity.current.fontScale
                val previewHeight = maxHeight * .45f
                Column {
                    if (stickyPreview) Box(Modifier.widthIn(max = 720.dp).align(Alignment.CenterHorizontally)
                        .fillMaxWidth().heightIn(max = previewHeight).verticalScroll(rememberScrollState())
                        .padding(horizontal = if (controls.density == ThemeDensity.Compact) 16.dp else 20.dp,
                            vertical = 8.dp)) { HomePreview(services, preview, directory, appearance.showAddresses) }
                    FormColumn(Modifier.weight(1f)) {
                        if (!stickyPreview) HomePreview(services, preview, directory, appearance.showAddresses)
                        val iconFailed by services.launcherIcons.failed.collectAsStateWithLifecycle()
                        val activeIcon by services.launcherIcons.active.collectAsStateWithLifecycle()
                        AppIconPicker(activeIcon ?: appearance.appIcon, iconFailed, services.launcherIcons::retry) { icon ->
                            onAppearance { it.copy(appIcon = icon) }
                        }
                        ThemeChoice(appearance, onAppearance)
                        if (!custom) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Button(onClick = ::duplicate, shape = MaterialTheme.shapes.small) {
                                    Text(stringResource(R.string.theme_customize))
                                }
                                SettingDescription(stringResource(R.string.help_custom_theme))
                            }
                        } else {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextAction(onClick = { editingName = true }) { Text(stringResource(R.string.theme_rename)) }
                                TextAction(onClick = ::duplicate) { Text(stringResource(R.string.theme_duplicate)) }
                            }
                            Section(stringResource(R.string.theme_palette)) {
                                ToggleRow(stringResource(R.string.theme_dark), theme.isDark, { value -> edit { it.copy(isDark = value) } },
                                    detail = stringResource(R.string.help_theme_dark))
                                ThemeColorEditor(theme) { role, hex -> edit { it.copy(colors = role.set(it.colors, hex)) } }
                            }
                            Section(stringResource(R.string.appearance)) {
                                val label = stringResource(R.string.theme_radius)
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                    Text(stringResource(R.string.theme_dp, radius), style = MaterialTheme.typography.bodySmall)
                                }
                                Slider(state = radiusState, onValueChange = { radiusState.value = it },
                                    modifier = Modifier.semantics { contentDescription = label },
                                    colors = SliderDefaults.colors(thumbColor = LocalTheme.current.actionText,
                                        inactiveTrackColor = LocalTheme.current.colors.background,
                                        inactiveTickColor = LocalTheme.current.colors.textMuted,
                                        activeTickColor = LocalTheme.current.colors.onAccent),
                                    onValueChangeFinished = {
                                        val chosen = radiusState.value.roundToInt()
                                        edit { it.copy(shape = ThemeShape(chosen)) }
                                    })
                                ThemeTypeFields(theme, ::edit)
                                LayoutFields(theme, { value -> edit { it.copy(layout = value) } },
                                    { value -> edit { it.copy(columns = value) } })
                            }
                            SuggestionsEditor(theme.suggestions) { transform ->
                                edit { it.copy(suggestions = transform(it.suggestions)) }
                            }
                            ActionRow(stringResource(R.string.theme_reset), stringResource(R.string.help_theme_reset)) {
                                onAppearance { it.select(theme.baseThemeId ?: "graphite") }
                            }
                            ActionRow(stringResource(R.string.settings_delete_theme), null, danger = true) { deleting = true }
                        }
                    }
                }
            }
        }
        if (editingName) RenameTheme(appearance, theme, { editingName = false }) { value ->
            edit { it.copy(name = value) }
            editingName = false
        }
        if (deleting) FormDialog(onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.theme_delete_prompt, theme.name)) },
            confirmButton = { TextAction(onClick = {
                deleting = false
                onAppearance { current ->
                    val next = if (current.selectedThemeId == theme.id) current.select(theme.baseThemeId ?: "graphite") else current
                    next.copy(customThemes = next.customThemes.filterNot { it.id == theme.id })
                }
            }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextAction(onClick = { deleting = false }) { Text(stringResource(R.string.cancel)) } })
    }
}

@Composable
private fun ThemeTypeFields(theme: Theme, edit: ((Theme) -> Theme) -> Unit) {
    ChoiceField(stringResource(R.string.theme_density), ThemeDensity.entries, theme.density, {
        stringResource(if (it == ThemeDensity.Compact) R.string.compact else R.string.theme_comfortable)
    }, { value -> edit { it.copy(density = value) } }, detail = stringResource(R.string.help_density))
    IconStyleField(theme.iconStyle) { value -> edit { it.copy(iconStyle = value) } }
    ChoiceField(stringResource(R.string.theme_shape), IconShape.entries, theme.iconShape, { stringResource(when (it) {
        IconShape.Square -> R.string.theme_square
        IconShape.Rounded -> R.string.theme_rounded
        IconShape.Circle -> R.string.theme_circle
        IconShape.None -> R.string.theme_no_shape
    }) }, { value -> edit { it.copy(iconShape = value) } })
    ChoiceField(stringResource(R.string.theme_font), ThemeFont.entries, theme.fontFamily, { stringResource(when (it) {
        ThemeFont.Geist -> R.string.theme_geist
        ThemeFont.GeistMono -> R.string.theme_geist_mono
        ThemeFont.System -> R.string.system
    }) }, { value -> edit { it.copy(fontFamily = value) } })
}

@Composable
private fun SuggestionsEditor(settings: SuggestionLayout, edit: ((SuggestionLayout) -> SuggestionLayout) -> Unit) {
    Section(stringResource(R.string.theme_suggestions)) {
        ChoiceField(stringResource(R.string.layout), SuggestionPosition.entries, settings.position, { stringResource(when (it) {
            SuggestionPosition.Off -> R.string.theme_suggest_off
            SuggestionPosition.Top -> R.string.theme_suggest_top
            SuggestionPosition.AboveDock -> R.string.theme_suggest_dock
        }) }, { value -> edit { it.copy(position = value) } }, detail = stringResource(
            if (settings.position == SuggestionPosition.AboveDock) R.string.help_suggestions_dock else R.string.help_suggestions))
        if (settings.position != SuggestionPosition.Off) {
            ChoiceField(stringResource(R.string.theme_suggestion_count), (3..6).toList(), settings.count,
                { it.toString() }, { value -> edit { it.copy(count = value) } })
            ToggleRow(stringResource(R.string.theme_suggestion_title), settings.showTitle, { value -> edit { it.copy(showTitle = value) } })
        }
    }
}

@Composable
private fun RenameTheme(appearance: Appearance, theme: Theme, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable(theme.id) { mutableStateOf(theme.name) }
    val taken = (BuiltInThemes.all + appearance.customThemes).any { it.id != theme.id && it.name.equals(name.trim(), true) }
    FormDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.theme_rename)) },
        text = {
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.name)) }, singleLine = true,
                isError = taken, supportingText = if (!taken) null else ({ Text(stringResource(R.string.theme_name_taken)) }),
                colors = fieldColors())
        },
        confirmButton = { TextAction(onClick = { onSave(name.trim()) }, enabled = name.isNotBlank() && !taken) {
            Text(stringResource(R.string.save))
        } },
        dismissButton = { TextAction(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } })
}
