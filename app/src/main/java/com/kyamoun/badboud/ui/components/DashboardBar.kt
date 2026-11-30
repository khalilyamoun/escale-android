package com.kyamoun.badboud.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DashboardBar(title: String, onBack: (() -> Unit)?, homeActionCount: Int,
                          titleContent: (@Composable () -> Unit)? = null,
                          actions: @Composable RowScope.(compact: Boolean) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(Modifier.fillMaxWidth().windowInsetsPadding(TopAppBarDefaults.windowInsets)
            .padding(start = if (onBack == null) 20.dp else 4.dp, end = 4.dp)) {
            val scale = LocalDensity.current.fontScale
            val compact = maxWidth < 420.dp * scale
            val separateActions = homeActionCount > 0 && maxWidth < 48.dp * homeActionCount + 100.dp * scale
            val heading: @Composable () -> Unit = titleContent ?: {
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            }
            if (separateActions) {
                Column {
                    Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) { heading() }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { actions(true) }
                }
            } else {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (onBack != null) IconButton(onClick = onBack) {
                        LineIcon(LineGlyph.Back, description = stringResource(R.string.back))
                    }
                    Box(Modifier.weight(1f).padding(vertical = 4.dp)) { heading() }
                    actions(compact)
                }
            }
        }
    }
}
