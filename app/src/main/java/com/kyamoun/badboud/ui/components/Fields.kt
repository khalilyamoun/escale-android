package com.kyamoun.badboud.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.ui.theme.LocalTheme

@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionHeading(title, Modifier.padding(bottom = 4.dp))
        content()
    }
}

@Composable
fun SectionHeading(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

@Composable
fun SettingDescription(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier) {
    SettingDescription(text, modifier.fillMaxWidth().padding(vertical = 16.dp))
}

@Composable
internal fun endpointInputStyle() = MaterialTheme.typography.bodyLarge.copy(
    fontFamily = MaterialTheme.typography.bodySmall.fontFamily, textDirection = TextDirection.Ltr,
    textAlign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left,
)

@Composable
fun EndpointText(text: String, modifier: Modifier = Modifier) {
    val align = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left
    Text(text, modifier, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = align,
        maxLines = 1, softWrap = false, overflow = TextOverflow.MiddleEllipsis)
}

@Composable
private fun SettingRow(label: String, detail: String?, modifier: Modifier, danger: Boolean = false,
                       enabled: Boolean = true, trailing: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = when {
                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                danger -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurface
            })
            if (detail != null) SettingDescription(detail)
        }
        trailing()
    }
}

@Composable
fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit,
              detail: String? = null, enabled: Boolean = true) {
    SettingRow(label, detail, Modifier.toggleable(value = checked, enabled = enabled,
        role = Role.Switch, onValueChange = onChange), enabled = enabled) {
        Switch(checked = checked, onCheckedChange = null, enabled = enabled, colors = switchColors())
    }
}

@Composable
fun <T> ChoiceField(label: String, options: List<T>, value: T, labelFor: @Composable (T) -> String,
                    onChange: (T) -> Unit, modifier: Modifier = Modifier, detail: String? = null,
                    menuHelp: String? = null) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = true }
            .heightIn(min = 48.dp).padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BoxWithConstraints(Modifier.weight(1f)) {
                    val current = labelFor(value)
                    if (maxWidth < 240.dp * LocalDensity.current.fontScale) {
                        Column {
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                            SettingDescription(current)
                        }
                    } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        Text(current, Modifier.widthIn(max = this@BoxWithConstraints.maxWidth * 0.52f),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                LineIcon(LineGlyph.Expand)
            }
            if (detail != null) SettingDescription(detail)
        }
        DropdownMenu(expanded, { expanded = false }) {
            if (menuHelp != null) SettingDescription(menuHelp,
                Modifier.widthIn(max = 280.dp).padding(horizontal = 12.dp, vertical = 8.dp))
            options.forEach { option ->
                DropdownMenuItem(text = { Text(labelFor(option)) },
                    modifier = Modifier.semantics { selected = option == value },
                    trailingIcon = if (option == value) ({ LineIcon(LineGlyph.Check) }) else null,
                    onClick = { expanded = false; onChange(option) })
            }
        }
    }
}

@Composable
fun ActionRow(label: String, onClick: () -> Unit) = ActionRow(label, null, onClick)

@Composable
fun ActionRow(label: String, detail: String?, onClick: () -> Unit) = ActionRow(label, detail, false, onClick)

@Composable
fun ActionRow(label: String, detail: String?, danger: Boolean, onClick: () -> Unit) {
    SettingRow(label, detail, Modifier.clickable(role = Role.Button, onClick = onClick), danger = danger) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
            LineIcon(if (danger) LineGlyph.Delete else LineGlyph.Forward)
        }
    }
}

@Composable
fun FormColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val compact = LocalTheme.current.compact
    val spacing = if (compact) 12.dp else 20.dp
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 720.dp).fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = if (compact) 16.dp else 20.dp, vertical = spacing),
            verticalArrangement = Arrangement.spacedBy(spacing), content = content)
    }
}
