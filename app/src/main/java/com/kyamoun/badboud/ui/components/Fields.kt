package com.kyamoun.badboud.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription

@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

@Composable
fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, detail: String? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onChange)
    }
}

@Composable
fun <T> ChoiceField(label: String, options: List<T>, value: T, labelFor: @Composable (T) -> String,
                    onChange: (T) -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text(label, Modifier.weight(1f))
            Text(labelFor(value), color = MaterialTheme.colorScheme.onSurface)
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
fun FormColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
}

enum class LineGlyph { Add, Back, More, Refresh, Settings, Menu, Drag, Close }

@Composable
fun LineIcon(glyph: LineGlyph, modifier: Modifier = Modifier, description: String? = null) {
    val color = MaterialTheme.colorScheme.onSurface
    Canvas(modifier.size(24.dp).then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)) {
        val a = size.width / 6f
        val b = size.width * 5f / 6f
        val c = size.width / 2f
        fun line(x1: Float,y1:Float,x2:Float,y2:Float) = drawLine(color,Offset(x1,y1),Offset(x2,y2),
            strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round)
        when (glyph) {
            LineGlyph.Add -> { line(a,c,b,c); line(c,a,c,b) }
            LineGlyph.Back -> { line(a,c,b,c); line(a,c,c,a); line(a,c,c,b) }
            LineGlyph.Close -> { line(a,a,b,b); line(a,b,b,a) }
            LineGlyph.More -> listOf(a,c,b).forEach { drawCircle(color,1.5.dp.toPx(),Offset(c,it)) }
            LineGlyph.Refresh -> {
                drawArc(color,45f,285f,false,Offset(a,a), androidx.compose.ui.geometry.Size(b-a,b-a),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(1.8.dp.toPx(), cap = StrokeCap.Round))
                line(b,c,b,a); line(b,a,c,a)
            }
            LineGlyph.Drag -> { line(a,a,b,a); line(a,c,b,c); line(a,b,b,b) }
            LineGlyph.Settings, LineGlyph.Menu -> { line(a,a,b,a); line(a,c,b,c); line(a,b,b,b) }
        }
    }
}
