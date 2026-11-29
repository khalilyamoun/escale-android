package com.kyamoun.badboud.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.ui.theme.LocalTheme

data class DetailValue(val label: Int, val value: String, val warning: Boolean = false)

@Composable
fun DetailGrid(values: List<DetailValue>) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        values.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                pair.forEach { cell ->
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(cell.label),style=MaterialTheme.typography.labelMedium,
                            color=LocalTheme.current.colors.textMuted)
                        Text(cell.value,style=MaterialTheme.typography.bodySmall,
                            color=if (cell.warning) LocalTheme.current.colors.warning else LocalTheme.current.colors.text)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun SheetAction(label: Int, glyph: LineGlyph, enabled: Boolean = true, danger: Boolean = false, onClick: ()->Unit) {
    val colors = LocalTheme.current.colors
    val ink = when { !enabled -> colors.textMuted; danger -> colors.unreachable; else -> colors.text }
    androidx.compose.runtime.CompositionLocalProvider(LocalContentColor provides ink) {
        Row(Modifier.fillMaxWidth().clickable(enabled=enabled,role=androidx.compose.ui.semantics.Role.Button,
            onClick=onClick).heightIn(min=48.dp), verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            LineIcon(glyph)
            Text(stringResource(label),style=MaterialTheme.typography.bodyMedium)
        }
    }
}
