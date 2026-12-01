package com.kyamoun.escale.ui.settings

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyamoun.escale.data.ProbeSeries
import com.kyamoun.escale.ui.quality.QualityIndicator
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyamoun.escale.AppServices
import com.kyamoun.escale.R
import com.kyamoun.escale.domain.*
import com.kyamoun.escale.ui.components.ChoiceField
import com.kyamoun.escale.ui.components.ToggleRow
import com.kyamoun.escale.ui.home.ServiceEntry
import com.kyamoun.escale.ui.home.dashboardGridColumns
import com.kyamoun.escale.ui.theme.LocalTheme
import com.kyamoun.escale.ui.theme.ThemeContent

@Composable
internal fun ThemeChoice(appearance: Appearance, onChange: ((Appearance) -> Appearance) -> Unit) {
    val themes = BuiltInThemes.all + appearance.customThemes
    ChoiceField(stringResource(R.string.theme), themes.map { it.id } + "system", appearance.selectedThemeId,
        { id -> themes.firstOrNull { it.id == id }?.name ?: stringResource(R.string.system) },
        { id -> onChange { it.select(id) } })
}

@Composable
fun AppearancePanel(appearance: Appearance, onChange: ((Appearance) -> Appearance) -> Unit) {
    val theme = appearance.resolve(isSystemInDarkTheme())
    ThemeChoice(appearance, onChange)
    LayoutFields(theme, { layout -> onChange { it.copy(layoutOverride = layout) } },
        { columns -> onChange { it.copy(columnsOverride = columns) } })
    ToggleRow(stringResource(R.string.show_groups), appearance.showGroups, { show -> onChange { it.copy(showGroups = show) } },
        detail = stringResource(R.string.help_show_groups))
    ToggleRow(stringResource(R.string.show_addresses), appearance.showAddresses,
        { show -> onChange { it.copy(showAddresses = show) } }, detail = stringResource(R.string.help_show_addresses))
    ToggleRow(stringResource(R.string.show_suggestions), appearance.suggestionsShown(theme),
        { show -> onChange { it.copy(showSuggestions = show) } }, detail = stringResource(R.string.help_suggestions))
    IconStyleField(theme.iconStyle) { style -> onChange { it.copy(iconStyleOverride = style) } }
}

@Composable
internal fun LayoutFields(theme: Theme, onLayout: (Layout) -> Unit, onColumns: (Int) -> Unit) {
    ChoiceField(stringResource(R.string.layout), Layout.entries, theme.layout, { stringResource(when (it) {
        Layout.Grid -> R.string.grid
        Layout.List -> R.string.list
        Layout.Compact -> R.string.compact
    }) }, onLayout)
    if (theme.layout == Layout.Grid) ChoiceField(stringResource(R.string.columns), (2..5).toList(), theme.columns,
        { it.toString() }, onColumns, detail = stringResource(R.string.help_grid_columns))
}

@Composable
internal fun IconStyleField(style: IconStyle, onChange: (IconStyle) -> Unit) {
    ChoiceField(stringResource(R.string.icons), IconStyle.entries, style, { stringResource(when (it) {
        IconStyle.Favicon -> R.string.favicon
        IconStyle.Monogram -> R.string.monogram
        IconStyle.MonogramOutline -> R.string.theme_monogram_outline
        IconStyle.FaviconTinted -> R.string.theme_favicon_tinted
    }) }, onChange, detail = stringResource(R.string.help_tile_style))
}

@Composable
fun AppearancePreview(services: AppServices, config: Config) {
    HomePreview(services, config.appearance.resolve(isSystemInDarkTheme()), config.services, config.appearance.showAddresses)
}

@Composable
internal fun HomePreview(services: AppServices, theme: Theme, realServices: List<Service> = emptyList(),
                         showAddresses: Boolean = true) {
    val samples = realServices.isEmpty()
    val entries = realServices.ifEmpty { listOf(
        Service("photos", stringResource(R.string.preview_photos), "https://photos.home.arpa"),
        Service("files", stringResource(R.string.preview_files), "https://files.home.arpa"),
        Service("metrics", stringResource(R.string.preview_metrics), "https://metrics.home.arpa"),
    ) }
    ThemeContent(theme) {
        val ui = LocalTheme.current
        Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small, color = ui.colors.background,
            border = androidx.compose.foundation.BorderStroke(1.dp, ui.colors.outline)) {
            Column(Modifier.padding(if (ui.compact) 8.dp else 12.dp)) {
                Text(stringResource(R.string.settings_home_preview), style = MaterialTheme.typography.titleSmall,
                    color = ui.colors.text)
                val appearance = Appearance(layoutOverride = theme.layout, columnsOverride = theme.columns,
                    iconStyleOverride = theme.iconStyle, showAddresses = showAddresses)
                val config by services.configStore.config.collectAsStateWithLifecycle()
                val history = services.probes.history.collectAsStateWithLifecycle().value[config.activeSetupId].orEmpty()
                val checks = services.healthChecker.results.collectAsStateWithLifecycle().value[config.activeSetupId].orEmpty()
                val indicator: @Composable (Service) -> Unit = { service ->
                    val series = if (!samples) history[service.id] else remember(service.id) {
                        val latency = when (service.id) { "photos" -> 75L; "files" -> 210L; else -> 440L }
                        ProbeSeries(service.url,listOf(Probe(0,LinkRoute(false,LinkNetwork.Wifi),latency,200)),0)
                    }
                    QualityIndicator(service,config.connectionQuality,series,checks[service.checkId])
                }
                if (theme.layout == Layout.Grid) {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val columns = dashboardGridColumns(maxWidth, theme.columns, LocalDensity.current.fontScale)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            repeat(columns) { index ->
                                Box(Modifier.weight(1f)) {
                                    entries.getOrNull(index)?.let { service ->
                                        ServiceEntry(services, service, appearance, editing = false, qualityIndicator = indicator, sample = samples)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    entries.take(2).forEach { service ->
                        ServiceEntry(services, service, appearance, editing = false, qualityIndicator = indicator, sample = samples)
                    }
                }
            }
        }
    }
}
