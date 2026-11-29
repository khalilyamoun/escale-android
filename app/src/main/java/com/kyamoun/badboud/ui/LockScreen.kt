package com.kyamoun.badboud.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kyamoun.badboud.R

@Composable
fun LockScreen(publicHome: Boolean = false, errorMessage: Int? = null, launcherActions: (@Composable () -> Unit)? = null, onUnlock: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Image(painterResource(R.drawable.ic_badboud), stringResource(R.string.app_name), Modifier.size(64.dp),
                colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary))
            Spacer(Modifier.height(24.dp))
            Button(onClick = onUnlock, shape = MaterialTheme.shapes.small) {
                Text(stringResource(if (publicHome) R.string.services else R.string.unlock_app))
            }
            if (errorMessage != null && !publicHome) {
                Text(stringResource(errorMessage), Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (launcherActions != null) {
                Spacer(Modifier.height(16.dp))
                launcherActions()
            }
        }
    }
}
