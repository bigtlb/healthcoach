package com.lbthomas.healthcoach.features.foodjournal.ui.mealentry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Composable
internal fun MealFoodInfoCard(
    foodName: String,
    brand: String?,
    description: String?,
    selectedPortionDescription: String?
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = foodName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            if (!brand.isNullOrBlank()) {
                Text(
                    text = brand,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (selectedPortionDescription != null) {
                Text(
                    text = "Selected portion: $selectedPortionDescription",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@Preview(name = "Meal Food Information", widthDp = 440, heightDp = 280, showBackground = true)
@Composable
private fun MealFoodInfoCardPreview() {
    MaterialTheme {
        Surface {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                MealFoodInfoCard(
                    foodName = "Old-Fashioned Oats",
                    brand = "Example Foods",
                    description = "Whole-grain rolled oats",
                    selectedPortionDescription = "0.5 cup · 40 g"
                )
            }
        }
    }
}