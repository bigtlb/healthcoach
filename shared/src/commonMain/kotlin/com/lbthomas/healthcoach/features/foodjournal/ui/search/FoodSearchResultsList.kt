package com.lbthomas.healthcoach.features.foodjournal.ui.search

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.lbthomas.healthcoach.features.foodjournal.data.DefaultNutrientData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodItemSummary
import com.lbthomas.healthcoach.features.foodjournal.data.FoodItemSummarySearchResult
import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodSearchItem
import com.lbthomas.healthcoach.features.foodjournal.data.roundCaloriesUp
import kotlin.math.round

@Composable
fun FoodSearchResultsList(
    isSearchSubmitted: Boolean,
    searchQuery: String,
    searchResults: List<FoodItemSummarySearchResult>,
    allFoods: List<FoodItemSummary>,
    filteredRecentFoods: List<FoodItemSummary>,
    filteredFrequentFoods: List<FoodItemSummary>,
    filteredAllFoods: List<FoodItemSummary>,
    onSelectFood: (FoodItemSummary) -> Unit,
    onEditFood: (FoodItemSummary) -> Unit,
    onDeleteFood: (FoodItemSummary) -> Unit,
    onCreateFoodWithQuery: (String) -> Unit,
    onCreateNewFood: () -> Unit,
    onlineSearchResults: List<OnlineFoodSearchItem> = emptyList(),
    onlineSearchQuery: String? = null,
    showOnlineProviderTabs: Boolean = false,
    onSelectOnlineFood: (OnlineFoodSearchItem) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val selectedOnlineProvider = remember(onlineSearchQuery) {
        mutableStateOf(OPEN_FOOD_FACTS_PROVIDER)
    }
    val onlineProviderTabs = onlineFoodProviderTabs(onlineSearchResults)
    val displayedOnlineResults = if (showOnlineProviderTabs) {
        filterOnlineFoodResults(onlineSearchResults, selectedOnlineProvider.value)
    } else {
        onlineSearchResults
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
    ) {
        if (isSearchSubmitted) {
            // When Search is pressed: actual found foods results (weighted with recent & frequent)
            if (searchResults.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "No foods found matching \"$searchQuery\"",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        OutlinedButton(
                            onClick = { onCreateFoodWithQuery(searchQuery.trim()) }
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Create \"${searchQuery.trim()}\"")
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    item {
                        Text(
                            text = "Search Results (${searchResults.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                        )
                    }
                    items(searchResults, key = { it.foodItem.id }) { result ->
                        FoodItemCard(
                            foodItem = result.foodItem,
                            usageCount = result.foodItem.usageCount,
                            onSelect = { onSelectFood(result.foodItem) },
                            onEdit = { onEditFood(result.foodItem) },
                            onDelete = { onDeleteFood(result.foodItem) }
                        )
                    }
                }
            }
        } else {
            // Dynamic Filter View: Recently Logged, Frequently Logged, All Foods filtered by typed text
            if (allFoods.isEmpty() && onlineSearchQuery == null) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Restaurant,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                        )
                        Text(
                            text = "Your food library is empty",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Create your first food item to start logging meals.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Button(onClick = onCreateNewFood) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Create Food Item")
                        }
                    }
                }
            } else if (searchQuery.isNotBlank() && filteredRecentFoods.isEmpty() && filteredFrequentFoods.isEmpty() && filteredAllFoods.isEmpty() && onlineSearchQuery == null) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "No foods found matching \"$searchQuery\"",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        OutlinedButton(
                            onClick = { onCreateFoodWithQuery(searchQuery.trim()) }
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Create \"${searchQuery.trim()}\"")
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (onlineSearchQuery != null) {
                        item {
                            Text(
                                text = onlineFoodResultsHeaderText(onlineSearchResults.size, onlineSearchQuery),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                            )
                        }
                        if (showOnlineProviderTabs) {
                            item {
                                val selectedTabIndex = onlineProviderTabs.indexOfFirst {
                                    it.provider == selectedOnlineProvider.value
                                }.coerceAtLeast(0)
                                PrimaryTabRow(selectedTabIndex = selectedTabIndex) {
                                    onlineProviderTabs.forEachIndexed { index, tab ->
                                        Tab(
                                            selected = index == selectedTabIndex,
                                            onClick = { selectedOnlineProvider.value = tab.provider },
                                            text = { Text("${tab.label} (${tab.resultCount})") }
                                        )
                                    }
                                }
                            }
                        }
                        items(
                            displayedOnlineResults,
                            key = { "online_${it.provider}_${it.sourceItemId}" }
                        ) { item ->
                            OnlineFoodSearchCard(item, onClick = { onSelectOnlineFood(item) })
                        }
                    }

                    if (filteredRecentFoods.isNotEmpty()) {
                        item {
                            Text(
                                text = "Recently Logged",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                            )
                        }
                        items(filteredRecentFoods, key = { "recent_${it.id}" }) { item ->
                            FoodItemCard(
                                foodItem = item,
                                onSelect = { onSelectFood(item) },
                                onEdit = { onEditFood(item) },
                                onDelete = { onDeleteFood(item) }
                            )
                        }
                    }

                    if (filteredFrequentFoods.isNotEmpty()) {
                        item {
                            Text(
                                text = "Frequently Logged",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                            )
                        }
                        items(filteredFrequentFoods, key = { "frequent_${it.id}" }) { item ->
                            FoodItemCard(
                                foodItem = item,
                                onSelect = { onSelectFood(item) },
                                onEdit = { onEditFood(item) },
                                onDelete = { onDeleteFood(item) }
                            )
                        }
                    }

                    if (filteredAllFoods.isNotEmpty()) {
                        item {
                            val label = if (searchQuery.isBlank()) "All Foods (${allFoods.size})" else "All Foods (${filteredAllFoods.size})"
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                            )
                        }
                        items(filteredAllFoods, key = { "all_${it.id}" }) { item ->
                            FoodItemCard(
                                foodItem = item,
                                onSelect = { onSelectFood(item) },
                                onEdit = { onEditFood(item) },
                                onDelete = { onDeleteFood(item) }
                            )
                        }
                    }
                }
            }
        }
    }
}

fun onlineFoodResultsHeaderText(resultCount: Int, query: String): String =
    "Online results ($resultCount) - ${query.trim()}"

@Composable
private fun OnlineFoodSearchCard(item: OnlineFoodSearchItem, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(item.name, style = MaterialTheme.typography.titleSmall)
            item.brand?.takeIf(String::isNotBlank)?.let { brand ->
                Text(brand, style = MaterialTheme.typography.bodySmall)
            }
            onlineFoodSearchSummary(item)?.let { summary ->
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = when (item.provider) {
                    "openfoodfacts" -> "Open Food Facts"
                    else -> item.provider
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

internal fun onlineFoodSearchSummary(item: OnlineFoodSearchItem): String? {
    val portions = item.details?.portions.orEmpty()
    if (portions.isEmpty()) return null

    val caloriePortion = portions.firstOrNull { portion ->
        portion.label.equals("Serving", ignoreCase = true) &&
            portion.nutrients[DefaultNutrientData.ENERGY_TYPE_ID] != null
    } ?: portions.firstOrNull { it.nutrients[DefaultNutrientData.ENERGY_TYPE_ID] != null }
    val displayedPortion = caloriePortion
        ?: portions.firstOrNull { it.label.equals("Serving", ignoreCase = true) }
        ?: portions.first()
    val measure = listOfNotNull(
        displayedPortion.quantity?.let(::formatOnlineSearchQuantity),
        displayedPortion.unitName?.takeIf(String::isNotBlank)
    ).joinToString(" ")
    val portionDescription = if (measure.isBlank()) {
        displayedPortion.label
    } else {
        "${displayedPortion.label} ($measure)"
    }
    val calories = caloriePortion?.nutrients?.get(DefaultNutrientData.ENERGY_TYPE_ID)
        ?.let(::roundCaloriesUp)
        ?.toLong()
        ?.let { "$it kcal" }
    val portionTypeCount = "${portions.size} portion ${if (portions.size == 1) "type" else "types"}"

    return listOfNotNull(portionDescription, calories, portionTypeCount).joinToString(" • ")
}

private fun formatOnlineSearchQuantity(value: Double): String {
    val rounded = round(value * 1000.0) / 1000.0
    return if (rounded % 1.0 == 0.0) rounded.toLong().toString() else rounded.toString()
}
