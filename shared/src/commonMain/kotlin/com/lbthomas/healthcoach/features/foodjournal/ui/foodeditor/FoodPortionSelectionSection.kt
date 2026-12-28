package com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.lbthomas.healthcoach.features.foodjournal.ui.components.PortionSelectionOption
import com.lbthomas.healthcoach.features.foodjournal.ui.components.PortionSelectionRow
import com.lbthomas.healthcoach.features.foodjournal.ui.components.disambiguatePortionSelectionOptions

@Composable
internal fun FoodPortionSelectionSection(
    portionDrafts: List<FoodPortionDraft>,
    selectedPortionId: String,
    defaultPortionId: String,
    onSelectPortion: (String) -> Unit,
    onAddPortion: () -> Unit,
    onMakeDefault: (String) -> Unit,
    onMakeReference: () -> Unit,
    onDeletePortion: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedPortion = portionDrafts.first { it.id == selectedPortionId }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FoodEditorSectionHeading("Portions and nutrition")
        PortionSelectionRow(
            options = disambiguatePortionSelectionOptions(
                portionDrafts.map { PortionSelectionOption(it.id, foodPortionOptionTitle(it)) }
            ),
            selectedPortionId = selectedPortionId,
            defaultPortionId = defaultPortionId,
            onSelected = onSelectPortion
        ) {
            IconButton(onClick = onAddPortion, modifier = Modifier.testTag("add_food_portion")) {
                Icon(Icons.Default.Add, contentDescription = "Add portion")
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            if (selectedPortion.id == defaultPortionId) {
                Text("Default", color = MaterialTheme.colorScheme.primary)
            } else {
                TextButton(onClick = { onMakeDefault(selectedPortion.id) }) {
                    Text("Make default")
                }
            }
            if (canMakeFoodPortionReference(selectedPortion, portionDrafts)) {
                TextButton(
                    onClick = onMakeReference,
                    modifier = Modifier.testTag("make_food_reference")
                ) {
                    Text("Reference")
                }
            }
            TextButton(
                enabled = isFoodPortionDeletable(selectedPortion.id, portionDrafts),
                onClick = { onDeletePortion(selectedPortion.id) },
                modifier = Modifier.testTag("delete_food_portion")
            ) {
                Text("Delete portion")
            }
        }
    }
}

@Preview(name = "Food Portion Selection", widthDp = 600, heightDp = 240, showBackground = true)
@Composable
private fun FoodPortionSelectionSectionPreview() {
    MaterialTheme {
        Surface {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                FoodPortionSelectionSection(
                    portionDrafts = listOf(
                        FoodPortionDraft("serving", "Serving", "1", "unit", "Serving", null, "", emptyMap()),
                        FoodPortionDraft("cup", "Cup", "1", "cup", "Cup", null, "", emptyMap()),
                        FoodPortionDraft("half", "Half serving", "0.5", "unit", "Serving", "serving", "0.5", emptyMap())
                    ),
                    selectedPortionId = "cup",
                    defaultPortionId = "serving",
                    onSelectPortion = {},
                    onAddPortion = {},
                    onMakeDefault = {},
                    onMakeReference = {},
                    onDeletePortion = {}
                )
            }
        }
    }
}