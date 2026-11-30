package com.kyamoun.badboud.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.ui.theme.LocalTheme

data class DetailValue(val label: Int, val value: String, val warning: Boolean = false)

@Composable
fun DetailGrid(values: List<DetailValue>) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= 288.dp * LocalDensity.current.fontScale) 2 else 1
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            values.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    row.forEach { cell ->
                        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                            Text(stringResource(cell.label), style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(cell.value, style = MaterialTheme.typography.bodySmall,
                                color = if (cell.warning) LocalTheme.current.colors.warning else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    if (row.size < columns) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun SheetAction(label: Int, glyph: LineGlyph, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    ListAction(stringResource(label), enabled, danger, onClick) { LineIcon(glyph) }
}

@Composable
internal fun MenuAction(label: String, enabled: Boolean = true, danger: Boolean = false, action: () -> Unit) {
    ListAction(label, enabled, danger, action)
}

@Composable
private fun ListAction(label: String, enabled: Boolean, danger: Boolean, onClick: () -> Unit,
                       icon: (@Composable () -> Unit)? = null) {
    val ink = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        danger -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }
    CompositionLocalProvider(LocalContentColor provides ink) {
        Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            icon?.invoke()
            Text(label, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
