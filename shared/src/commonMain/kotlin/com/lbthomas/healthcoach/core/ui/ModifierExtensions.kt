package com.lbthomas.healthcoach.core.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*

/**
 * Common modifier extension for handling Enter and Escape key events in dialogs.
 *
 * @param onConfirm Callback executed when Enter or NumPadEnter is pressed.
 * @param onDismiss Callback executed when Escape is pressed.
 * @param onDismissDropdown Returns true when Escape dismissed a dropdown instead of the dialog.
 */
fun Modifier.onDialogKeyEvents(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    onDismissDropdown: () -> Boolean = { false }
): Modifier = this.onPreviewKeyEvent { keyEvent ->
    if (keyEvent.type == KeyEventType.KeyDown) {
        when (keyEvent.key) {
            Key.Escape -> {
                if (!onDismissDropdown()) onDismiss()
                true
            }
            Key.Enter, Key.NumPadEnter -> {
                onConfirm()
                true
            }
            else -> false
        }
    } else {
        false
    }
}

fun Modifier.onDialogEscapeKeyEvents(
    onDismiss: () -> Unit,
    onDismissDropdown: () -> Boolean = { false }
): Modifier = this.onPreviewKeyEvent { keyEvent ->
    if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.Escape) {
        if (!onDismissDropdown()) onDismiss()
        true
    } else {
        false
    }
}
