package com.kyamoun.badboud.ui.launcher

import android.widget.Toast
import androidx.compose.material3.Text
import com.kyamoun.badboud.ui.theme.TextAction
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.kyamoun.badboud.R
import com.kyamoun.badboud.launcher.openPhone

@Composable
internal fun PublicLauncherActions(onOpenDrawer: () -> Unit) {
    val context = LocalContext.current
    fun phone(emergency: Boolean) {
        if (!openPhone(context, emergency)) Toast.makeText(context, R.string.launcher_action_unavailable, Toast.LENGTH_SHORT).show()
    }
    TextAction(onClick = onOpenDrawer) { Text(stringResource(R.string.app_drawer)) }
    TextAction(onClick = { phone(false) }) { Text(stringResource(R.string.launcher_dialer)) }
    TextAction(onClick = { phone(true) }) { Text(stringResource(R.string.launcher_emergency)) }
}
