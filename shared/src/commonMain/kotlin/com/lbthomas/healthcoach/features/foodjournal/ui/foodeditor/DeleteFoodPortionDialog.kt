package com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.lbthomas.healthcoach.core.ui.onDialogKeyEvents

@Composable
internal fun DeleteFoodPortionDialog(
    portionLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.onDialogKeyEvents(
            onConfirm = onConfirm,
            onDismiss = onDismiss
        ),
        title = { Text("Delete portion?") },
        text = {
            Text(
                "$portionLabel and its nutrient values will be removed. Logged meals keep their saved description and calories; " +
                    "unavailable live nutrients will no longer be shown."
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}