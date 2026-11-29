package com.kyamoun.badboud.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.AppServices
import com.kyamoun.badboud.R
import com.kyamoun.badboud.domain.IconShape
import com.kyamoun.badboud.domain.IconStyle
import com.kyamoun.badboud.domain.Service
import com.kyamoun.badboud.ui.theme.LocalTheme

@Composable
internal fun ServiceIcon(services: AppServices, service: Service, style: IconStyle, lanRevision: Int = 0,
                         sample: Boolean = false) {
    val ui = LocalTheme.current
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
    Box(Modifier.size(if (ui.compact) 24.dp else 28.dp).then(frame), contentAlignment = Alignment.Center) {
        val image = bitmap
        if (favicon && sample) {
            Image(painterResource(R.drawable.ic_badboud), contentDescription = null, modifier = Modifier.fillMaxSize(.75f),
                colorFilter = ColorFilter.tint(if (style == IconStyle.FaviconTinted) ui.colors.accent else ui.colors.textMuted))
        } else if (favicon && image != null) {
            val tint = remember(style, ui.colors.accent) {
                if (style == IconStyle.FaviconTinted) tinted(ui.colors.accent)
                else ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
            }
            Image(image.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize(.85f), colorFilter = tint)
        } else {
            val initial = remember(service.name) {
                service.name.trim().let { if (it.isEmpty()) "" else it.substring(0, it.offsetByCodePoints(0, 1)).uppercase(java.util.Locale.ROOT) }
            }
            Text(initial, style = MaterialTheme.typography.titleSmall, maxLines = 1,
                color = if (style == IconStyle.MonogramOutline) ui.colors.textMuted else ui.colors.text)
        }
    }
}

@Composable
internal fun SmallServiceTile(
    services: AppServices, service: Service, style: IconStyle, modifier: Modifier,
    quality: @Composable () -> Unit,
) {
    Column(modifier.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(width = 48.dp, height = 40.dp), contentAlignment = Alignment.Center) {
            ServiceIcon(services, service, style)
            Box(Modifier.align(Alignment.TopEnd)) { quality() }
        }
        Text(service.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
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
