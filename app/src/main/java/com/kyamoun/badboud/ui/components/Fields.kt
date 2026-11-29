package com.kyamoun.badboud.ui.components

import com.kyamoun.badboud.ui.theme.LocalTheme
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, Modifier.padding(bottom = 8.dp).semantics { heading() },
            style = MaterialTheme.typography.titleMedium)
        content()
    }
}

@Composable
fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit,
              detail: String? = null, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled,
        role = Role.Switch, onValueChange = onChange).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (detail != null) Text(detail, style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
fun <T> ChoiceField(label: String, options: List<T>, value: T, labelFor: @Composable (T) -> String,
                    onChange: (T) -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = true }.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(labelFor(value), modifier = Modifier.widthIn(max = 152.dp), maxLines = 2,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            LineIcon(LineGlyph.Expand)
        }
        DropdownMenu(expanded, { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(labelFor(option)) }, onClick = {
                    expanded = false
                    onChange(option)
                })
            }
        }
    }
}

@Composable
fun ActionRow(label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        LineIcon(LineGlyph.Forward)
    }
}

@Composable
fun FormColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val compact = LocalTheme.current.compact
    val spacing = if (compact) 8.dp else 16.dp
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 720.dp).fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = if (compact) 16.dp else 20.dp, vertical = spacing),
            verticalArrangement = Arrangement.spacedBy(spacing), content = content)
    }
}

enum class LineGlyph { Add, Back, Forward, More, Refresh, Drag, Expand, Timer }

@Composable
fun LineIcon(glyph: LineGlyph, modifier: Modifier = Modifier, description: String? = null) {
    val color = LocalContentColor.current
    val semantics = if (description == null) Modifier else Modifier.semantics { contentDescription = description }
    Canvas(modifier.size(20.dp).then(semantics)) {
        val unit = size.width / 20f
        val stroke = 1.5.dp.toPx()
        fun line(x1: Int, y1: Int, x2: Int, y2: Int) = drawLine(color,
            Offset(x1 * unit, y1 * unit), Offset(x2 * unit, y2 * unit), stroke, StrokeCap.Round)
        when (glyph) {
            LineGlyph.Add -> { line(3,10,17,10); line(10,3,10,17) }
            LineGlyph.Back -> {
                if (layoutDirection == LayoutDirection.Ltr) { line(4,10,10,4); line(4,10,10,16) }
                else { line(16,10,10,4); line(16,10,10,16) }
                line(4,10,16,10)
            }
            LineGlyph.Forward -> {
                if (layoutDirection == LayoutDirection.Ltr) { line(7,5,12,10); line(12,10,7,15) }
                else { line(13,5,8,10); line(8,10,13,15) }
            }
            LineGlyph.More -> listOf(4,10,16).forEach { drawCircle(color, 1.4f * unit, Offset(10*unit,it*unit)) }
            LineGlyph.Refresh -> {
                drawArc(color, 30f, 280f, false, Offset(3*unit,3*unit), Size(14*unit,14*unit),
                    style = Stroke(stroke, cap = StrokeCap.Round))
                line(16,3,16,8); line(16,8,11,8)
            }
            LineGlyph.Drag -> { line(3,7,17,7); line(3,13,17,13) }
            LineGlyph.Expand -> { line(5,8,10,13); line(10,13,15,8) }
            LineGlyph.Timer -> {
                drawCircle(color, 7f*unit, center, style = Stroke(stroke))
                line(10,6,10,10); line(10,10,13,12)
            }
        }
    }
}
