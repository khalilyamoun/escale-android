package com.kyamoun.badboud.ui.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Use legible text when an accent is suitable for a filled button but too dark for a label. */
@Composable
internal fun TextAction(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
                        contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
                        content: @Composable RowScope.() -> Unit) {
    TextButton(onClick, modifier = modifier, enabled = enabled, shape = MaterialTheme.shapes.small,
        colors = ButtonDefaults.textButtonColors(contentColor = LocalTheme.current.actionText),
        contentPadding = contentPadding, content = content)
}
