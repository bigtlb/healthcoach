package com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Composable
internal fun FoodDetailsSection(
    name: String,
    onNameChange: (String) -> Unit,
    brand: String,
    onBrandChange: (String) -> Unit,
    description: String,
    onDescriptionChange: (String) -> Unit,
    isNameValid: Boolean,
    imeAction: ImeAction,
    keyboardActions: KeyboardActions,
    nameInputFocusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FoodEditorSectionHeading("Food details")
        OutlinedTextField(
            value = name,
            onValueChange = onNameChange,
            label = { Text("Food Name *") },
            placeholder = { Text("e.g. Rolled Oats") },
            singleLine = true,
            isError = name.isNotEmpty() && !isNameValid,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = imeAction
            ),
            keyboardActions = keyboardActions,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(nameInputFocusRequester)
        )
        OutlinedTextField(
            value = brand,
            onValueChange = onBrandChange,
            label = { Text("Brand (Optional)") },
            placeholder = { Text("e.g. Quaker") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = imeAction
            ),
            keyboardActions = keyboardActions,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = description,
            onValueChange = onDescriptionChange,
            label = { Text("Description (Optional)") },
            placeholder = { Text("e.g. 100% whole grain, quick-cooking") },
            minLines = 3,
            maxLines = 3,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Default
            ),
            keyboardActions = keyboardActions,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Preview(name = "Food Details Section", widthDp = 600, heightDp = 440, showBackground = true)
@Composable
private fun FoodDetailsSectionPreview() {
    MaterialTheme {
        Surface {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                FoodDetailsSection(
                    name = "Rolled Oats",
                    onNameChange = {},
                    brand = "Quaker",
                    onBrandChange = {},
                    description = "100% whole grain, quick-cooking",
                    onDescriptionChange = {},
                    isNameValid = true,
                    imeAction = ImeAction.Next,
                    keyboardActions = KeyboardActions.Default,
                    nameInputFocusRequester = FocusRequester()
                )
            }
        }
    }
}