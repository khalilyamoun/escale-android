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
fun SettingDescription(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit,
              detail: String? = null, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled,
        role = Role.Switch, onValueChange = onChange).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (detail != null) SettingDescription(detail)
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
fun <T> ChoiceField(label: String, options: List<T>, value: T, labelFor: @Composable (T) -> String,
                    onChange: (T) -> Unit, modifier: Modifier = Modifier, detail: String? = null) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = true }
            .heightIn(min = 48.dp).padding(vertical = 4.dp), verticalArrangement = Arrangement.Center) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(labelFor(value), modifier = Modifier.widthIn(max = 152.dp), maxLines = 2,
                    overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                LineIcon(LineGlyph.Expand)
            }
            if (detail != null) SettingDescription(detail)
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
    ActionRow(label, null, onClick)
}

@Composable
fun ActionRow(label: String, detail: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            if (detail != null) SettingDescription(detail)
        }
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

enum class LineGlyph { Add, Back, Forward, More, Refresh, Drag, Expand, Timer, Open, Browser, App, Copy, Share, Edit, Move, Pin, Hide, Delete, Search, Info, Vpn }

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
            LineGlyph.Open -> { line(4,6,4,16); line(4,16,14,16); line(8,12,16,4); line(11,4,16,4); line(16,4,16,9) }
            LineGlyph.Browser -> {
                drawCircle(color,7*unit,center,style=Stroke(stroke)); line(3,10,17,10)
                drawOval(color,Offset(7*unit,3*unit),Size(6*unit,14*unit),style=Stroke(stroke))
            }
            LineGlyph.App -> { drawRect(color,Offset(5*unit,2*unit),Size(10*unit,16*unit),style=Stroke(stroke)); line(9,15,11,15) }
            LineGlyph.Copy -> { drawRect(color,Offset(7*unit,7*unit),Size(9*unit,10*unit),style=Stroke(stroke))
                line(4,13,4,3); line(4,3,12,3) }
            LineGlyph.Share -> { line(5,10,14,5); line(5,10,14,15)
                listOf(4 to 10,15 to 4,15 to 16).forEach { (x,y) -> drawCircle(color,2*unit,Offset(x*unit,y*unit)) } }
            LineGlyph.Edit -> { line(4,12,13,3); line(13,3,16,6); line(16,6,7,15); line(7,15,3,16); line(3,16,4,12) }
            LineGlyph.Move -> { line(10,3,10,17); line(7,6,10,3); line(10,3,13,6); line(7,14,10,17); line(10,17,13,14) }
            LineGlyph.Pin -> { line(6,3,14,3); line(7,3,7,8); line(13,3,13,8); line(7,8,4,12)
                line(13,8,16,12); line(4,12,16,12); line(10,12,10,17) }
            LineGlyph.Hide -> { drawCircle(color,7*unit,center,style=Stroke(stroke)); line(5,15,15,5) }
            LineGlyph.Delete -> { line(3,5,17,5); line(8,3,12,3); line(5,6,6,17); line(6,17,14,17); line(14,17,15,6) }
            LineGlyph.Search -> { drawCircle(color,5*unit,Offset(8*unit,8*unit),style=Stroke(stroke)); line(12,12,17,17) }
            LineGlyph.Info -> { drawCircle(color,7*unit,center,style=Stroke(stroke)); line(10,10,10,14); line(10,6,10,7) }
            LineGlyph.Vpn -> { line(4,4,10,2); line(10,2,16,4); line(16,4,15,12); line(15,12,10,17); line(10,17,5,12); line(5,12,4,4) }
            LineGlyph.Timer -> {
                drawCircle(color, 7f*unit, center, style = Stroke(stroke))
                line(10,6,10,10); line(10,10,13,12)
            }
        }
    }
}
