package com.kyamoun.badboud.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.kyamoun.badboud.ui.theme.LocalTheme

@Composable
internal fun fieldColors(): TextFieldColors {
    val focus = LocalTheme.current.actionText
    return OutlinedTextFieldDefaults.colors(focusedLabelColor = focus, focusedBorderColor = focus, cursorColor = focus)
}

@Composable
internal fun switchColors() = SwitchDefaults.colors(checkedBorderColor = LocalTheme.current.actionText)

@Composable
internal fun LoadingLine() {
    LinearProgressIndicator(Modifier.fillMaxWidth(), color = LocalTheme.current.actionText,
        trackColor = MaterialTheme.colorScheme.surfaceVariant)
}
