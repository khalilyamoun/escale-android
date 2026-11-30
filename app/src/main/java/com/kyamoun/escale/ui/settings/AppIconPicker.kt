package com.kyamoun.escale.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toBitmap
import com.kyamoun.escale.R
import com.kyamoun.escale.domain.AppIcon
import com.kyamoun.escale.ui.components.LineGlyph
import com.kyamoun.escale.ui.components.LineIcon
import com.kyamoun.escale.ui.components.Section
import com.kyamoun.escale.ui.components.SettingDescription
import com.kyamoun.escale.ui.theme.TextAction

internal val AppIcon.label: Int get() = when (this) {
    AppIcon.Doorway -> R.string.app_icon_doorway
    AppIcon.Mooring -> R.string.app_icon_mooring
    AppIcon.Waypoint -> R.string.app_icon_waypoint
    AppIcon.Landing -> R.string.app_icon_landing
    AppIcon.Pixel -> R.string.app_icon_pixel
}

private val AppIcon.image: Int get() = when (this) {
    AppIcon.Doorway -> R.mipmap.ic_launcher
    AppIcon.Mooring -> R.mipmap.ic_launcher_mooring
    AppIcon.Waypoint -> R.mipmap.ic_launcher_waypoint
    AppIcon.Landing -> R.mipmap.ic_launcher_landing
    AppIcon.Pixel -> R.mipmap.ic_launcher_pixel
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppIconPicker(selected: AppIcon, failed: Boolean, retry: () -> Unit, onSelect: (AppIcon) -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val density = LocalDensity.current
    val size = with(density) { 48.dp.roundToPx() }
    Section(stringResource(R.string.app_icon)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val tileWidth = (84.dp * density.fontScale.coerceAtLeast(1f)).coerceAtMost(maxWidth)
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppIcon.entries.forEach { icon ->
                    val checked = selected == icon
                    val border = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    Surface(shape = MaterialTheme.shapes.small, border = BorderStroke(if (checked) 2.dp else 1.dp, border)) {
                        Box(Modifier.width(tileWidth).selectable(checked, role = Role.RadioButton, onClick = { onSelect(icon) })
                            .padding(vertical = 8.dp, horizontal = 4.dp)) {
                            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                val preview = remember(icon, resources, size) {
                                    requireNotNull(ResourcesCompat.getDrawable(resources, icon.image, context.theme))
                                        .toBitmap(size, size).asImageBitmap()
                                }
                                Image(preview, contentDescription = null, Modifier.size(48.dp))
                                Text(stringResource(icon.label), style = MaterialTheme.typography.labelMedium)
                            }
                            if (checked) LineIcon(LineGlyph.Check, Modifier.align(Alignment.TopEnd).size(16.dp))
                        }
                    }
                }
            }
        }
        SettingDescription(stringResource(R.string.app_icon_launcher_note))
        if (failed) {
            Text(stringResource(R.string.app_icon_failed), color = MaterialTheme.colorScheme.error)
            TextAction(onClick = retry) { Text(stringResource(R.string.retry)) }
        }
    }
}
