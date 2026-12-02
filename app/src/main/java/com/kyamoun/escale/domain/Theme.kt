package com.kyamoun.escale.domain

import kotlinx.serialization.Serializable

@Serializable enum class Layout { Grid, List, Compact }
@Serializable enum class IconStyle { Favicon, Monogram, MonogramOutline, FaviconTinted }
@Serializable enum class IconShape { Square, Rounded, Circle, None }
@Serializable enum class ThemeDensity { Comfortable, Compact }
@Serializable enum class ThemeFont { Geist, GeistMono, System }
@Serializable enum class SuggestionPosition { Off, Top, AboveDock }

@Serializable
data class SuggestionLayout(
    val position: SuggestionPosition = SuggestionPosition.Off,
    val count: Int = 4,
    val showTitle: Boolean = true,
)

@Serializable
data class ThemeShape(val cornerRadiusDp: Int = 4)

/** Opaque sRGB hex colors keep hand-edited and exported themes portable. */
@Serializable
data class ThemeColors(
    val background: String, val surface: String, val surfaceRaised: String, val outline: String,
    val text: String, val textMuted: String, val accent: String, val onAccent: String,
    val qualityVeryGood: String, val qualityGood: String, val qualityAverage: String,
    val qualityBad: String, val qualityVeryBad: String, val unreachable: String, val statusUnknown: String,
    val warning: String = "#85480B",
)

@Serializable
data class Theme(
    val id: String,
    val name: String,
    val isDark: Boolean,
    val colors: ThemeColors,
    val shape: ThemeShape = ThemeShape(),
    val density: ThemeDensity = ThemeDensity.Comfortable,
    val iconStyle: IconStyle = IconStyle.Favicon,
    val iconShape: IconShape = IconShape.Rounded,
    val fontFamily: ThemeFont = ThemeFont.Geist,
    val layout: Layout = Layout.Grid,
    val columns: Int = 3,
    val suggestions: SuggestionLayout = SuggestionLayout(),
    val baseThemeId: String? = null,
)

@Serializable
data class Appearance(
    val selectedThemeId: String = "graphite",
    val customThemes: List<Theme> = emptyList(),
    val showGroups: Boolean = true,
    val layoutOverride: Layout? = null,
    val columnsOverride: Int? = null,
    val iconStyleOverride: IconStyle? = null,
    val showAddresses: Boolean = true,
    val appIcon: AppIcon = AppIcon.Doorway,
    /** Null follows the theme's older placement setting, so existing configs keep their look. */
    val showSuggestions: Boolean? = null,
) {
    fun suggestionsShown(theme: Theme): Boolean = showSuggestions ?: (theme.suggestions.position != SuggestionPosition.Off)

    fun resolve(systemDark: Boolean = false): Theme {
        val id = if (selectedThemeId == "system") {
            if (systemDark) "graphite" else "paper"
        } else selectedThemeId
        val theme = customThemes.find { it.id == id } ?: BuiltInThemes.byId.getValue(id)
        if (layoutOverride == null && columnsOverride == null && iconStyleOverride == null) return theme
        return theme.copy(layout = layoutOverride ?: theme.layout, columns = columnsOverride ?: theme.columns,
            iconStyle = iconStyleOverride ?: theme.iconStyle)
    }

    val layout: Layout get() = layoutOverride ?: resolve().layout
    val columns: Int get() = columnsOverride ?: resolve().columns
    val iconStyle: IconStyle get() = iconStyleOverride ?: resolve().iconStyle

    fun select(id: String) = copy(selectedThemeId = id, layoutOverride = null, columnsOverride = null, iconStyleOverride = null)

    fun validate() {
        val reserved = BuiltInThemes.byId.keys + "system"
        require(columnsOverride == null || columnsOverride in 2..5) { "Invalid grid columns" }
        require(customThemes.all { it.id.isNotBlank() && it.id !in reserved } &&
            customThemes.distinctBy { it.id }.size == customThemes.size) { "Invalid custom theme ID" }
        require(selectedThemeId in reserved || customThemes.any { it.id == selectedThemeId }) { "Unknown selected theme" }
        customThemes.forEach { theme ->
            require(theme.name.isNotBlank()) { "Theme name is required" }
            require(theme.baseThemeId == null || theme.baseThemeId in BuiltInThemes.byId) { "Unknown base theme" }
            require(theme.shape.cornerRadiusDp in 0..20 && theme.columns in 2..5 &&
                theme.suggestions.count in 3..6) { "Invalid theme layout" }
            require(ThemeColorRole.entries.all { Contrast.isHex(it.read(theme.colors)) }) { "Invalid theme color" }
        }
    }
}

enum class ThemeColorRole(val read: (ThemeColors) -> String, val set: (ThemeColors, String) -> ThemeColors) {
    Background(ThemeColors::background, { c, v -> c.copy(background = v) }),
    Surface(ThemeColors::surface, { c, v -> c.copy(surface = v) }),
    Raised(ThemeColors::surfaceRaised, { c, v -> c.copy(surfaceRaised = v) }),
    Outline(ThemeColors::outline, { c, v -> c.copy(outline = v) }),
    Text(ThemeColors::text, { c, v -> c.copy(text = v) }),
    Muted(ThemeColors::textMuted, { c, v -> c.copy(textMuted = v) }),
    Accent(ThemeColors::accent, { c, v -> c.copy(accent = v) }),
    OnAccent(ThemeColors::onAccent, { c, v -> c.copy(onAccent = v) }),
    // Status marks read these four. The other quality fields stay in saved themes but nothing draws them.
    Up(ThemeColors::qualityVeryGood, { c, v -> c.copy(qualityVeryGood = v) }),
    Slow(ThemeColors::qualityBad, { c, v -> c.copy(qualityBad = v) }),
    Down(ThemeColors::unreachable, { c, v -> c.copy(unreachable = v) }),
    Unknown(ThemeColors::statusUnknown, { c, v -> c.copy(statusUnknown = v) }),
    Warning(ThemeColors::warning, { c, v -> c.copy(warning = v) }),
}

/** Status marks use four of the theme's quality colors: the scale's best for Up, its orange for Slow. */
fun ThemeColors.statusHex(status: ServiceStatus): String = when (status) {
    ServiceStatus.Up -> qualityVeryGood
    ServiceStatus.Slow -> qualityBad
    ServiceStatus.Down -> unreachable
    ServiceStatus.Unknown, ServiceStatus.NeedsVpn -> statusUnknown
}
