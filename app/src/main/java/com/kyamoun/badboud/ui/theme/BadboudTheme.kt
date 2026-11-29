package com.kyamoun.badboud.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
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
import com.kyamoun.badboud.domain.Appearance
import com.kyamoun.badboud.domain.ThemeId

val UpColor = Color(0xFF2D5BE3)
val DownColor = Color(0xFFD14343)
val UnknownColor = Color(0xFF81858D)
val DegradedColor = Color(0xFFC98A1B)

@Composable
fun BadboudTheme(appearance: Appearance, content: @Composable () -> Unit) {
    val darkSystem = isSystemInDarkTheme()
    val theme = if (appearance.theme == ThemeId.System) {
        if (darkSystem) ThemeId.Graphite else ThemeId.Paper
    } else appearance.theme
    val dark = theme == ThemeId.Ink || theme == ThemeId.Slate || theme == ThemeId.Graphite
    val background = when (theme) {
        ThemeId.Ink -> Color.Black
        ThemeId.Slate -> Color(0xFF171A20)
        ThemeId.Paper -> Color(0xFFF9F9FA)
        ThemeId.Sand -> Color(0xFFF7F5F1)
        else -> Color(0xFF17181A)
    }
    val surface = when (theme) {
        ThemeId.Ink -> Color(0xFF101113)
        ThemeId.Slate -> Color(0xFF202329)
        ThemeId.Sand -> Color(0xFFEFEBE5)
        ThemeId.Paper -> Color.White
        else -> Color(0xFF202124)
    }
    val raised = if (dark) Color(0xFF2B2C30) else Color(0xFFE9E9EB)
    val text = if (dark) Color(0xFFEBEBED) else Color(0xFF202124)
    val muted = if (dark) Color(0xFFB2B3BA) else Color(0xFF58595F)
    val rule = if (dark) Color(0xFF37383C) else Color(0xFFDCDCDF)
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = UpColor, onPrimary = Color.White, primaryContainer = raised, onPrimaryContainer = text,
        secondary = muted, onSecondary = background, secondaryContainer = raised, onSecondaryContainer = text,
        tertiary = muted, onTertiary = background, tertiaryContainer = raised, onTertiaryContainer = text,
        background = background, onBackground = text, surface = background, surfaceBright = surface,
        surfaceDim = background, onSurface = text, surfaceVariant = raised, onSurfaceVariant = muted,
        surfaceTint = Color.Transparent, surfaceContainerLowest = background, surfaceContainerLow = surface,
        surfaceContainer = surface, surfaceContainerHigh = raised, surfaceContainerHighest = raised,
        inverseSurface = text, inverseOnSurface = background, inversePrimary = UpColor,
        outline = muted, outlineVariant = rule, error = DownColor, onError = Color.White,
        errorContainer = surface, onErrorContainer = text,
    )
    val view = LocalView.current
    SideEffect {
        findActivity(view.context)?.let { activity ->
            WindowCompat.getInsetsController(activity.window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialTheme(colorScheme = scheme, typography = typography, shapes = shapes, content = content)
}

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp), small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(8.dp), large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp),
)

// A font-free build can replace the pair with FontFamily.Default to FontFamily.Monospace.
private val families = FontFamily(
    Font(R.font.geist_regular), Font(R.font.geist_medium, FontWeight.Medium),
    Font(R.font.geist_semibold, FontWeight.SemiBold),
) to FontFamily(Font(R.font.geist_mono_regular))

private fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, family: FontFamily = families.first) =
    TextStyle(fontFamily = family, fontSize = size.sp, fontWeight = weight, lineHeight = line.sp,
        fontFeatureSettings = "tnum", letterSpacing = 0.sp)

private val typography = Typography(
    headlineMedium = text(28, 36, FontWeight.Medium), headlineSmall = text(24, 32, FontWeight.Medium),
    titleLarge = text(20, 28, FontWeight.SemiBold), titleMedium = text(16, 24, FontWeight.Medium),
    titleSmall = text(14, 20, FontWeight.Medium), bodyLarge = text(16, 24), bodyMedium = text(14, 20),
    bodySmall = text(12, 16, family = families.second), labelLarge = text(14, 20, FontWeight.Medium),
    labelMedium = text(12, 16, FontWeight.Medium), labelSmall = text(12, 16),
)

private tailrec fun findActivity(context: Context): Activity? = when (context) {
    is Activity -> context
    is ContextWrapper -> findActivity(context.baseContext)
    else -> null
}
