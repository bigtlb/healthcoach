package com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
internal fun FoodEditorSectionHeading(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(text, style = MaterialTheme.typography.titleSmall)
        HorizontalDivider(modifier = Modifier.weight(1f))
    }
}

@Composable
internal fun FoodEditorNutritionHeader() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Nutrient", modifier = Modifier.weight(1.2f), style = MaterialTheme.typography.labelSmall)
        Text("Amount", modifier = Modifier.weight(0.8f), style = MaterialTheme.typography.labelSmall)
        Text(
            "%DV*",
            modifier = Modifier.width(44.dp),
            textAlign = TextAlign.End,
            style = MaterialTheme.typography.labelSmall
        )
    }
    HorizontalDivider(thickness = 2.dp)
}

@Composable
internal fun FoodEditorNutritionRule() {
    HorizontalDivider(thickness = 3.dp, color = MaterialTheme.colorScheme.onSurface)
}