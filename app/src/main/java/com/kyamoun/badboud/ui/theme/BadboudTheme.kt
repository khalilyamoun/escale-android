package com.kyamoun.badboud.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.*

internal fun themeColor(hex: String) = Color(android.graphics.Color.parseColor(hex))

class ThemePalette(tokens: ThemeColors) {
    val background = themeColor(tokens.background)
    val surface = themeColor(tokens.surface)
    val surfaceRaised = themeColor(tokens.surfaceRaised)
    val outline = themeColor(tokens.outline)
    val text = themeColor(tokens.text)
    val textMuted = themeColor(tokens.textMuted)
    val accent = themeColor(tokens.accent)
    val onAccent = themeColor(tokens.onAccent)
    val qualityVeryGood = themeColor(tokens.qualityVeryGood)
    val qualityGood = themeColor(tokens.qualityGood)
    val qualityAverage = themeColor(tokens.qualityAverage)
    val qualityBad = themeColor(tokens.qualityBad)
    val qualityVeryBad = themeColor(tokens.qualityVeryBad)
    val unreachable = themeColor(tokens.unreachable)
    val statusUnknown = themeColor(tokens.statusUnknown)
    val warning = themeColor(tokens.warning)
}

class UiTheme(val theme: Theme) {
    val colors = ThemePalette(theme.colors)
    val compact = theme.density == ThemeDensity.Compact
    val actionText = if (with(theme.colors) {
        listOf(background, surface, surfaceRaised).all { Contrast.ratio(accent, it) >= 4.5 }
    }) colors.accent else colors.text
}

val LocalTheme = staticCompositionLocalOf<UiTheme> { error("Missing BadboudTheme") }
val UpColor: Color @Composable get() = LocalTheme.current.colors.accent
val DownColor: Color @Composable get() = LocalTheme.current.colors.unreachable
val UnknownColor: Color @Composable get() = LocalTheme.current.colors.statusUnknown
val DegradedColor: Color @Composable get() = LocalTheme.current.colors.warning

@Composable
fun BadboudTheme(appearance: Appearance, wallpaper: Boolean = false, content: @Composable () -> Unit) {
    val theme = appearance.resolve(isSystemInDarkTheme())
    val view = LocalView.current
    SideEffect {
        findActivity(view.context)?.let { activity ->
            WindowCompat.getInsetsController(activity.window, view).apply {
                isAppearanceLightStatusBars = !theme.isDark
                isAppearanceLightNavigationBars = !theme.isDark
            }
        }
    }
    ThemeContent(theme, wallpaper, content)
}

@Composable
internal fun ThemeContent(theme: Theme, wallpaper: Boolean = false, content: @Composable () -> Unit) {
    val ui = remember(theme) { UiTheme(theme) }
    val scheme = remember(ui, wallpaper) { scheme(ui, wallpaper) }
    val type = remember(theme.fontFamily) { typeFor(theme.fontFamily) }
    val shapes = remember(theme.shape) {
        val radius = theme.shape.cornerRadiusDp
        val control = RoundedCornerShape(radius.dp)
        val panel = RoundedCornerShape(if (radius == 0) 0.dp else (radius + 8).coerceAtMost(20).dp)
        Shapes(extraSmall = control, small = control, medium = control, large = panel, extraLarge = panel)
    }
    CompositionLocalProvider(LocalTheme provides ui) {
        MaterialTheme(colorScheme = scheme, typography = type, shapes = shapes, content = content)
    }
}

private fun scheme(theme: UiTheme, wallpaper: Boolean): ColorScheme = with(theme.colors) {
    // Keep labels and 8 dp quality marks readable over either extreme of an sRGB wallpaper.
    val base = if (wallpaper) background.copy(alpha = if (theme.theme.isDark) .88f else .92f) else background
    val panel = if (wallpaper) surface.copy(alpha = .92f) else surface
    val raised = if (wallpaper) surfaceRaised.copy(alpha = .98f) else surfaceRaised
    (if (theme.theme.isDark) darkColorScheme() else lightColorScheme()).copy(
        primary = accent, onPrimary = onAccent, primaryContainer = raised, onPrimaryContainer = text,
        secondary = textMuted, onSecondary = background, secondaryContainer = raised, onSecondaryContainer = text,
        tertiary = accent, onTertiary = onAccent, tertiaryContainer = raised, onTertiaryContainer = text,
        background = base, onBackground = text, surface = panel, onSurface = text, surfaceVariant = raised,
        surfaceBright = raised, surfaceDim = base, onSurfaceVariant = textMuted, surfaceTint = accent.copy(alpha = 0f),
        surfaceContainerLowest = base, surfaceContainerLow = panel, surfaceContainer = panel,
        surfaceContainerHigh = raised, surfaceContainerHighest = raised, inverseSurface = text,
        inverseOnSurface = background, inversePrimary = if (Contrast.ratio(theme.theme.colors.accent, theme.theme.colors.text) >= 4.5)
            accent else background, outline = textMuted, outlineVariant = outline,
        error = unreachable, onError = if (theme.theme.isDark) background else onAccent,
        errorContainer = raised, onErrorContainer = text,
        scrim = if (theme.theme.isDark) background else text,
        primaryFixed = accent, primaryFixedDim = accent, onPrimaryFixed = onAccent, onPrimaryFixedVariant = onAccent,
        secondaryFixed = surfaceRaised, secondaryFixedDim = surface, onSecondaryFixed = text, onSecondaryFixedVariant = textMuted,
        tertiaryFixed = accent, tertiaryFixedDim = accent, onTertiaryFixed = onAccent, onTertiaryFixedVariant = onAccent,
    )
}

private val geist = FontFamily(
    Font(R.font.geist_regular), Font(R.font.geist_medium, FontWeight.Medium),
    Font(R.font.geist_semibold, FontWeight.SemiBold),
)
private val geistMono = FontFamily(Font(R.font.geist_mono_regular))

private fun typeFor(font: ThemeFont): Typography {
    val body = when (font) {
        ThemeFont.Geist -> geist
        ThemeFont.GeistMono -> geistMono
        ThemeFont.System -> FontFamily.Default
    }
    val mono = if (font == ThemeFont.System) FontFamily.Monospace else geistMono
    fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, family: FontFamily = body) =
        TextStyle(fontFamily = family, fontSize = size.sp, fontWeight = weight, lineHeight = line.sp,
            fontFeatureSettings = "tnum", letterSpacing = 0.sp)
    return Typography(
        displayLarge = text(56, 64), displayMedium = text(44, 52), displaySmall = text(36, 44),
        headlineLarge = text(32, 40, FontWeight.Medium), headlineMedium = text(28, 36, FontWeight.Medium),
        headlineSmall = text(24, 32, FontWeight.Medium), titleLarge = text(20, 28, FontWeight.SemiBold),
        titleMedium = text(16, 24, FontWeight.Medium), titleSmall = text(14, 20, FontWeight.Medium),
        bodyLarge = text(16, 24), bodyMedium = text(14, 20), bodySmall = text(12, 16, family = mono),
        labelLarge = text(14, 20, FontWeight.Medium), labelMedium = text(12, 16, FontWeight.Medium),
        labelSmall = text(12, 16),
    )
}

private tailrec fun findActivity(context: Context): Activity? = when (context) {
    is Activity -> context
    is ContextWrapper -> findActivity(context.baseContext)
    else -> null
}
