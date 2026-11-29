package com.kyamoun.badboud.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import android.app.Activity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.kyamoun.badboud.domain.Accent
import com.kyamoun.badboud.domain.Appearance
import com.kyamoun.badboud.domain.ThemeId

val UpColor = Color(0xFF2D5BE3)
val DownColor = Color(0xFFD14343)
val UnknownColor = Color(0xFF81858D)
val DegradedColor = Color(0xFFC98A1B)

@Composable
fun BadboudTheme(appearance: Appearance, content: @Composable () -> Unit) {
    val systemDark = isSystemInDarkTheme()
    val theme = if (appearance.theme == ThemeId.System) {
        if (systemDark) ThemeId.Graphite else ThemeId.Paper
    } else appearance.theme
    val dark = theme in setOf(ThemeId.Graphite, ThemeId.Ink, ThemeId.Slate)
    val background = when (theme) {
        ThemeId.Ink -> Color.Black
        ThemeId.Slate -> Color(0xFF141C28)
        ThemeId.Paper -> Color(0xFFF6F7F9)
        ThemeId.Sand -> Color(0xFFF6F0E5)
        else -> Color(0xFF151619)
    }
    val surface = when (theme) {
        ThemeId.Ink -> Color(0xFF0D0D10)
        ThemeId.Slate -> Color(0xFF1D2837)
        ThemeId.Paper -> Color.White
        ThemeId.Sand -> Color(0xFFFFFAF2)
        else -> Color(0xFF202125)
    }
    val accent = when (appearance.accent) {
        Accent.Cobalt -> UpColor
        Accent.Indigo -> Color(0xFF7965D8)
        Accent.Amber -> Color(0xFFC98A1B)
        Accent.Rose -> Color(0xFFD66C91)
        Accent.Graphite -> if (dark) Color(0xFFAFB2BB) else Color(0xFF535660)
    }
    val scheme = if (dark) darkColorScheme(
        primary = accent, onPrimary = Color.White, secondary = accent,
        tertiary = DegradedColor, background = background, surface = surface,
        surfaceVariant = surface.copy(red = (surface.red + .025f).coerceAtMost(1f)),
        outline = Color(0xFF4A4C54), onBackground = Color(0xFFEDEEF2),
        onSurface = Color(0xFFEDEEF2), onSurfaceVariant = Color(0xFFACAFB9),
        error = DownColor
    ) else lightColorScheme(
        primary = accent, onPrimary = Color.White, secondary = accent,
        tertiary = DegradedColor, background = background, surface = surface,
        surfaceVariant = if (theme == ThemeId.Sand) Color(0xFFECE3D5) else Color(0xFFE8EAF0),
        outline = Color(0xFFB5B7BF), onBackground = Color(0xFF202126),
        onSurface = Color(0xFF202126), onSurfaceVariant = Color(0xFF636670),
        error = DownColor
    )
    val view = LocalView.current
    SideEffect {
        (contextActivity(view.context))?.let { activity ->
            WindowCompat.getInsetsController(activity.window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialTheme(colorScheme = scheme, typography = geistTypography(), content = content)
}

/** Drop the four named Geist TTF files into res/font; missing files use the platform font. */
@Composable
private fun geistTypography(): Typography {
    val context = LocalContext.current
    return remember(context) {
        fun resource(name: String): Int = context.resources.getIdentifier(name, "font", context.packageName)
        val regular = resource("geist_regular")
        val medium = resource("geist_medium")
        val semibold = resource("geist_semibold")
        val mono = resource("geist_mono_regular")
        val family = if (regular != 0 && medium != 0 && semibold != 0) FontFamily(
            Font(regular, FontWeight.Normal), Font(medium, FontWeight.Medium),
            Font(semibold, FontWeight.SemiBold)
        ) else FontFamily.Default
        val monoFamily = if (mono != 0) FontFamily(Font(mono)) else FontFamily.Monospace
        fun text(size: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
            fontFamily = family, fontSize = size.sp, fontWeight = weight,
            fontFeatureSettings = "tnum", lineHeight = (size + 6).sp
        )
        Typography(
            headlineMedium = text(28, FontWeight.SemiBold),
            headlineSmall = text(24, FontWeight.SemiBold),
            titleLarge = text(20, FontWeight.SemiBold),
            titleMedium = text(16, FontWeight.Medium),
            titleSmall = text(14, FontWeight.Medium),
            bodyLarge = text(16), bodyMedium = text(14),
            bodySmall = text(12).copy(fontFamily = monoFamily),
            labelLarge = text(14, FontWeight.Medium), labelMedium = text(12, FontWeight.Medium),
            labelSmall = text(11, FontWeight.Medium)
        )
    }
}

private tailrec fun contextActivity(context: android.content.Context): Activity? = when (context) {
    is Activity -> context
    is android.content.ContextWrapper -> contextActivity(context.baseContext)
    else -> null
}
