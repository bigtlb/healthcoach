package com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lbthomas.healthcoach.features.foodjournal.data.DefaultNutrientData
import com.lbthomas.healthcoach.features.foodjournal.data.NutrientTypeData
import kotlin.math.roundToInt

@Composable
internal fun NutrientAmountField(
    type: NutrientTypeData,
    value: String,
    imeAction: ImeAction,
    focusRequester: FocusRequester,
    onNext: () -> Unit,
    onDone: () -> Unit,
    keyboardNavigationPending: State<Boolean>,
    onKeyboardFocusConsumed: () -> Unit,
    onValueChange: (String) -> Unit
) {
    val fieldValue = rememberNutrientAmountFieldValue(value)
    val dailyValue = DefaultNutrientData.DailyValues.firstOrNull { it.nutrientTypeId == type.id }
    val isPrimaryCoreNutrient = type.displayGroup == "CORE" && type.parentTypeId == null
    val rowFontWeight = if (isPrimaryCoreNutrient) FontWeight.SemiBold else FontWeight.Normal
    val amount = value.toDoubleOrNull()
    val isInvalid = value.isNotBlank() && (amount?.let { !it.isFinite() || it < 0.0 } != false)
    val percentage = amount?.let {
        if (it.isFinite() && it >= 0.0) {
            dailyValue?.let { daily -> (it / daily.referenceValue * 100.0).roundToInt() }
        } else {
            null
        }
    }
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "${type.name} (${type.defaultUnitAbbreviation})",
                modifier = Modifier
                    .weight(1.2f)
                    .padding(start = if (type.parentTypeId == null) 0.dp else 16.dp),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = rowFontWeight)
            )
            OutlinedTextField(
                value = fieldValue.value,
                onValueChange = {
                    fieldValue.value = it
                    onValueChange(it.text)
                },
                placeholder = { Text("—") },
                singleLine = true,
                isError = isInvalid,
                supportingText = {
                    if (isInvalid) Text("Enter a non-negative number.")
                },
                textStyle = LocalTextStyle.current.copy(fontWeight = rowFontWeight),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = imeAction),
                keyboardActions = KeyboardActions(
                    onNext = { onNext() },
                    onDone = { onDone() }
                ),
                modifier = Modifier
                    .weight(0.8f)
                    .focusRequester(focusRequester)
                    .testTag("nutrient_${type.code}")
                    .onFocusChanged { focusState ->
                        if (focusState.isFocused && keyboardNavigationPending.value) {
                            fieldValue.value = selectAllText(fieldValue.value)
                            onKeyboardFocusConsumed()
                        }
                    }
            )
            Text(
                percentage?.let { "$it%" } ?: "—",
                modifier = Modifier.width(44.dp),
                textAlign = TextAlign.End,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = rowFontWeight)
            )
        }
        HorizontalDivider()
    }
}

@Composable
internal fun rememberNutrientAmountFieldValue(value: String): MutableState<TextFieldValue> {
    val fieldValue = remember { mutableStateOf(TextFieldValue(value)) }
    LaunchedEffect(value) {
        if (fieldValue.value.text != value) {
            fieldValue.value = TextFieldValue(value, selection = TextRange(value.length))
        }
    }
    return fieldValue
}