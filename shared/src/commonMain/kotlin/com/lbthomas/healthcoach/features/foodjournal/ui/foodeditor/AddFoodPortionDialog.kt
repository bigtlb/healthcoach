package com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardType
import com.lbthomas.healthcoach.core.ui.onDialogKeyEvents

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddFoodPortionDialog(
    basisPortions: List<FoodPortionDraft>,
    onConfirm: (basisPortionId: String?, multiplier: String) -> Unit,
    onDismiss: () -> Unit
) {
    var isDerived by remember { mutableStateOf(false) }
    var selectedBasisId by remember(basisPortions) { mutableStateOf(basisPortions.firstOrNull()?.id) }
    var multiplier by remember { mutableStateOf("1") }
    var basisDropdownExpanded by remember { mutableStateOf(false) }
    val selectedBasis = basisPortions.firstOrNull { it.id == selectedBasisId }
    val parsedMultiplier = multiplier.toDoubleOrNull()
    val isValid = !isDerived || (
        selectedBasis != null && parsedMultiplier != null && parsedMultiplier.isFinite() && parsedMultiplier > 0.0
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.onDialogKeyEvents(
            onConfirm = {
                if (isValid) onConfirm(if (isDerived) selectedBasisId else null, multiplier)
            },
            onDismiss = onDismiss,
            onDismissDropdown = {
                if (basisDropdownExpanded) {
                    basisDropdownExpanded = false
                    true
                } else {
                    false
                }
            }
        ),
        title = { Text("Add portion") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Is this portion derived from another one?")
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { isDerived = false },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = !isDerived, onClick = { isDerived = false })
                    Text("No, enter its own nutrition values")
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = basisPortions.isNotEmpty()) { isDerived = true },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = isDerived,
                        onClick = { isDerived = true },
                        enabled = basisPortions.isNotEmpty()
                    )
                    Text("Yes, derive it from a basis portion")
                }
                if (isDerived && basisPortions.isEmpty()) {
                    Text("Add nutrition values to a basis portion first.", color = MaterialTheme.colorScheme.error)
                }
                if (isDerived && basisPortions.isNotEmpty()) {
                    ExposedDropdownMenuBox(
                        expanded = basisDropdownExpanded,
                        onExpandedChange = { basisDropdownExpanded = it },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = selectedBasis?.let(::foodPortionOptionTitle).orEmpty(),
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Basis portion") },
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = basisDropdownExpanded)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                        )
                        ExposedDropdownMenu(
                            expanded = basisDropdownExpanded,
                            onDismissRequest = { basisDropdownExpanded = false }
                        ) {
                            basisPortions.forEach { basis ->
                                DropdownMenuItem(
                                    text = { Text(foodPortionOptionTitle(basis)) },
                                    onClick = {
                                        selectedBasisId = basis.id
                                        basisDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = multiplier,
                        onValueChange = { multiplier = it },
                        label = { Text("Multiplier from basis") },
                        singleLine = true,
                        isError = multiplier.isNotBlank() &&
                            (parsedMultiplier?.let { !it.isFinite() || it <= 0.0 } != false),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(if (isDerived) selectedBasisId else null, multiplier) },
                enabled = isValid
            ) { Text("Continue") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Preview(name = "Add Food Portion", widthDp = 480, heightDp = 480, showBackground = true)
@Composable
private fun AddFoodPortionDialogPreview() {
    MaterialTheme {
        AddFoodPortionDialog(
            basisPortions = listOf(
                FoodPortionDraft(
                    id = "portion-cup",
                    label = "Cup",
                    quantityText = "1",
                    foodUnitId = "unit-cup",
                    foodUnitName = "Cup",
                    basisPortionId = null,
                    multiplierText = "",
                    nutrientInputs = mapOf("nutrient-energy" to "150")
                )
            ),
            onConfirm = { _, _ -> },
            onDismiss = {}
        )
    }
}