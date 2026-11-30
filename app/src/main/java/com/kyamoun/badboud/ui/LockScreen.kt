package com.kyamoun.badboud.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.R

@Composable
internal fun EntryScreen(showMark: Boolean = true, content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (showMark) Image(painterResource(R.drawable.ic_badboud), stringResource(R.string.app_name),
                    Modifier.padding(bottom = 8.dp).size(64.dp), colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary))
                content()
            }
        }
    }
}

@Composable
fun LockScreen(publicHome: Boolean = false, errorMessage: Int? = null, launcherActions: (@Composable () -> Unit)? = null,
               onUnlock: () -> Unit) {
    EntryScreen {
        Button(onClick = onUnlock, shape = MaterialTheme.shapes.small) {
            Text(stringResource(if (publicHome) R.string.services else R.string.unlock_app))
        }
        if (errorMessage != null && !publicHome) {
            Text(stringResource(errorMessage), style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.error)
        }
        launcherActions?.invoke()
    }
}
