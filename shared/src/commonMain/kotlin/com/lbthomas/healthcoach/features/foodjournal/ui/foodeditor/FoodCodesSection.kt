package com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.lbthomas.healthcoach.core.ui.BarcodeScanAction

@Composable
internal fun FoodCodesSection(
    foodCodes: List<String>,
    duplicateCodes: Set<String>,
    legacyCodeConflicts: List<String>,
    imeAction: ImeAction,
    keyboardActions: KeyboardActions,
    onCodeChange: (Int, String) -> Unit,
    onRemoveCode: (Int) -> Unit,
    onAddCode: () -> Unit,
    onBarcodeScanned: (String) -> Unit,
    onResolveCodeConflict: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FoodEditorSectionHeading("Food codes")
        foodCodes.forEachIndexed { index, code ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = code,
                    onValueChange = { onCodeChange(index, it) },
                    label = { Text(if (index == 0) "Code (optional)" else "Additional code") },
                    singleLine = true,
                    isError = code.trim() in duplicateCodes,
                    supportingText = {
                        if (code.trim() in duplicateCodes) Text("This code is already assigned to another food.")
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = imeAction
                    ),
                    keyboardActions = keyboardActions,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = { onRemoveCode(index) }) {
                    Text("Remove")
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onAddCode,
                modifier = Modifier
                    .weight(1f)
                    .focusProperties { canFocus = true }
                    .testTag("add_food_code")
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Add code")
            }
            BarcodeScanAction(
                onBarcodeScanned = onBarcodeScanned,
                modifier = Modifier
                    .weight(1f)
                    .focusProperties { canFocus = true }
                    .testTag("scan_food_code"),
                contentDescription = "Scan and add UPC code",
                label = "Scan"
            )
        }
        legacyCodeConflicts.distinct().forEach { conflict ->
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = MaterialTheme.shapes.small
            ) {
                Column(Modifier.fillMaxWidth().padding(10.dp)) {
                    Text(
                        "Legacy code $conflict was associated with multiple foods and was held for review.",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall
                    )
                    TextButton(onClick = { onResolveCodeConflict(conflict) }) {
                        Text("Keep this code for this food")
                    }
                }
            }
        }
    }
}

@Preview(name = "Food Codes Section", widthDp = 600, heightDp = 500, showBackground = true)
@Composable
private fun FoodCodesSectionPreview() {
    MaterialTheme {
        Surface {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                FoodCodesSection(
                    foodCodes = listOf("012345678905", "098765432109"),
                    duplicateCodes = setOf("098765432109"),
                    legacyCodeConflicts = listOf("111222333444"),
                    imeAction = ImeAction.Next,
                    keyboardActions = KeyboardActions.Default,
                    onCodeChange = { _, _ -> },
                    onRemoveCode = {},
                    onAddCode = {},
                    onBarcodeScanned = {},
                    onResolveCodeConflict = {}
                )
            }
        }
    }
}