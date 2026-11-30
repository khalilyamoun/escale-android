package com.kyamoun.badboud.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.AppInventory
import com.kyamoun.badboud.domain.AppStatus
import com.kyamoun.badboud.domain.DrawerApp
import com.kyamoun.badboud.domain.IconShape
import com.kyamoun.badboud.domain.IconStyle
import com.kyamoun.badboud.domain.Service
import com.kyamoun.badboud.domain.ServiceKind
import com.kyamoun.badboud.ui.components.LineGlyph
import com.kyamoun.badboud.ui.components.LineIcon
import com.kyamoun.badboud.ui.launcher.AppImage
import com.kyamoun.badboud.ui.theme.LocalTheme

@Composable
internal fun serviceInventory(services: AppServices, service: Service): AppInventory? =
    if (service.kind == ServiceKind.App) services.launcherApps.inventory.collectAsStateWithLifecycle().value else null

@Composable
internal fun AppStatus?.unavailableLabel(): String? = when (this) {
    AppStatus.NotInstalled -> stringResource(R.string.service_not_installed)
    AppStatus.WorkPaused -> stringResource(R.string.service_work_paused)
    else -> null
}

@Composable
internal fun ServiceIcon(services: AppServices, service: Service, style: IconStyle, lanRevision: Int = 0,
                         sample: Boolean = false, app: DrawerApp? = null, unavailable: Boolean = false) {
    val ui = LocalTheme.current
    val iconSize = if (ui.compact) 24.dp else 28.dp
    if (service.kind == ServiceKind.App) {
        Box(Modifier.size(iconSize).alpha(if (unavailable) .6f else 1f), contentAlignment = Alignment.Center) {
            if (app != null) AppImage(services, app, iconSize)
            else LineIcon(LineGlyph.App)
            if (service.needsVpn) {
                // Android draws its own profile badge near the bottom of the app icon.
                CompositionLocalProvider(LocalContentColor provides ui.colors.text) {
                    LineIcon(LineGlyph.Vpn, Modifier.align(Alignment.TopStart).size(16.dp)
                        .background(ui.colors.surfaceRaised, CircleShape).padding(1.dp),
                        description = stringResource(R.string.needs_vpn))
                }
            }
        }
        return
    }
    val favicon = style == IconStyle.Favicon || style == IconStyle.FaviconTinted
    val bitmap by produceState<android.graphics.Bitmap?>(null, service.url, service.iconUrl, favicon, lanRevision, sample) {
        value = if (favicon && !sample) services.faviconCache.load(service) else null
    }
    val shape = when (ui.theme.iconShape) {
        IconShape.Square, IconShape.None -> RectangleShape
        IconShape.Rounded -> MaterialTheme.shapes.small
        IconShape.Circle -> CircleShape
    }
    val frame = if (ui.theme.iconShape == IconShape.None) Modifier
        else if (style == IconStyle.MonogramOutline) Modifier.border(1.dp, ui.colors.outline, shape).clip(shape)
        else Modifier.clip(shape).background(ui.colors.surfaceRaised)
    Box(Modifier.size(iconSize).then(frame), contentAlignment = Alignment.Center) {
        val image = bitmap
        if (favicon && sample) {
            Image(painterResource(R.drawable.ic_badboud), contentDescription = null, modifier = Modifier.fillMaxSize(.75f),
                colorFilter = ColorFilter.tint(if (style == IconStyle.FaviconTinted) ui.colors.accent else ui.colors.textMuted))
        } else if (favicon && image != null) {
            val tint = remember(style, ui.colors.accent) {
                if (style == IconStyle.FaviconTinted) tinted(ui.colors.accent) else null
            }
            Image(image.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize(.85f), colorFilter = tint)
        } else {
            val initial = remember(service.name) {
                service.name.trim().let { if (it.isEmpty()) "" else it.substring(0, it.offsetByCodePoints(0, 1)).uppercase(java.util.Locale.ROOT) }
            }
            Text(initial, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleSmall, maxLines = 1,
                color = if (style == IconStyle.MonogramOutline) ui.colors.textMuted else ui.colors.text)
        }
    }
}

@Composable
internal fun SmallServiceTile(
    services: AppServices, service: Service, style: IconStyle, modifier: Modifier,
    quality: @Composable () -> Unit,
) {
    val inventory = serviceInventory(services, service)
    val unavailable = inventory?.status(service).unavailableLabel()
    ShortcutTile(service.name, modifier, unavailable) {
        Box(Modifier.size(width = 48.dp, height = 40.dp), contentAlignment = Alignment.Center) {
            ServiceIcon(services, service, style, app = inventory?.appFor(service), unavailable = unavailable != null)
            Box(Modifier.align(Alignment.TopEnd)) { quality() }
        }
    }
}

@Composable
internal fun ShortcutTile(label: String, modifier: Modifier = Modifier, status: String? = null,
                          icon: @Composable () -> Unit) {
    val width = 80.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    Column(modifier.width(width).heightIn(min = 48.dp).padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        icon()
        Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelMedium,
            color = if (status == null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        if (status != null) Text(status, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Map luminance to an accent ramp. An opaque multicolour image retains its internal detail. */
private fun tinted(accent: Color): ColorFilter {
    val matrix = ColorMatrix()
    for ((row, component) in listOf(accent.red, accent.green, accent.blue).withIndex()) {
        matrix[row, 0] = .2126f * component * .8f
        matrix[row, 1] = .7152f * component * .8f
        matrix[row, 2] = .0722f * component * .8f
        matrix[row, 4] = 51f * component
    }
    return ColorFilter.colorMatrix(matrix)
}
