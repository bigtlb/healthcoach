package com.lbthomas.healthcoach.features.foodjournal.ui.dialogs

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.lbthomas.healthcoach.core.enums.MealTime
import com.lbthomas.healthcoach.core.isDebugBuild
import com.lbthomas.healthcoach.core.ui.DeleteConfirmationDialog
import com.lbthomas.healthcoach.core.ui.onDialogKeyEvents
import com.lbthomas.healthcoach.core.utils.today
import com.lbthomas.healthcoach.features.foodjournal.FoodJournalViewModel
import com.lbthomas.healthcoach.features.foodjournal.data.FoodCodeData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodItemData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodItemSummary
import com.lbthomas.healthcoach.features.foodjournal.data.nextFoodItemId
import com.lbthomas.healthcoach.features.foodjournal.data.findUniqueFoodItemByExactCode
import com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor.*
import com.lbthomas.healthcoach.features.foodjournal.ui.search.FoodSearchHeader
import com.lbthomas.healthcoach.features.foodjournal.ui.search.FoodSearchResultsList
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlinx.datetime.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoodSearchDialog(
    viewModel: FoodJournalViewModel,
    isWide: Boolean = false,
    autoSelectSingleCodeMatch: Boolean = false,
    initialMealTime: MealTime = MealTime.BREAKFAST,
    initialDate: LocalDate = today,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val searchQuery by viewModel.searchQuery.collectAsState()
    val searchResults by viewModel.searchResults.collectAsState()
    val recentFoods by viewModel.recentFoodItems.collectAsState()
    val frequentFoods by viewModel.frequentFoodItems.collectAsState()
    val allFoods by viewModel.foodItems.collectAsState()
    val availableUnits by viewModel.foodUnits.collectAsState()
    val portionLabelSuggestions by viewModel.portionLabelSuggestions.collectAsState()
    val availableNutrients by viewModel.nutrientTypes.collectAsState()
    val showDebugFoodNavigation = isDebugBuild()

    var selectedFoodForPortion by remember { mutableStateOf<FoodItemData?>(null) }
    var editingFoodItem by remember { mutableStateOf<FoodItemData?>(null) }
    var deletingFoodItem by remember { mutableStateOf<FoodItemSummary?>(null) }
    var availableFoodCodes by remember { mutableStateOf(emptyList<FoodCodeData>()) }
    var isLoadingFoodData by remember { mutableStateOf(false) }
    var detailRequestToken by remember { mutableStateOf(0) }
    var showCreateFoodDialog by remember { mutableStateOf(false) }
    var isSearchSubmitted by remember { mutableStateOf(false) }
    var hasAutoSelectedScannedFood by remember { mutableStateOf(false) }
    val detailLoadingScope = rememberCoroutineScope()

    fun loadFoodDetails(id: String, onLoaded: (FoodItemData) -> Unit) {
        val requestToken = detailRequestToken + 1
        detailRequestToken = requestToken
        isLoadingFoodData = true
        detailLoadingScope.launch {
            val foodItem = viewModel.loadFoodItemDetails(id)
            if (detailRequestToken == requestToken) {
                isLoadingFoodData = false
                if (foodItem != null) onLoaded(foodItem)
            }
        }
    }

    fun loadFoodEditor(id: String, onLoaded: (FoodItemData) -> Unit) {
        val requestToken = detailRequestToken + 1
        detailRequestToken = requestToken
        isLoadingFoodData = true
        detailLoadingScope.launch {
            val foodItem = viewModel.loadFoodItemDetails(id)
            val foodCodes = viewModel.loadFoodCodes()
            if (detailRequestToken == requestToken) {
                isLoadingFoodData = false
                availableFoodCodes = foodCodes
                if (foodItem != null) onLoaded(foodItem)
            }
        }
    }

    fun loadFoodCodes(onLoaded: () -> Unit) {
        val requestToken = detailRequestToken + 1
        detailRequestToken = requestToken
        isLoadingFoodData = true
        detailLoadingScope.launch {
            val foodCodes = viewModel.loadFoodCodes()
            if (detailRequestToken == requestToken) {
                availableFoodCodes = foodCodes
                isLoadingFoodData = false
                onLoaded()
            }
        }
    }

    val filteredRecentFoods = remember(recentFoods, searchQuery) {
        if (searchQuery.isBlank()) recentFoods else recentFoods.filter { it.matchesQuery(searchQuery) }
    }
    val filteredFrequentFoods = remember(frequentFoods, searchQuery) {
        if (searchQuery.isBlank()) frequentFoods else frequentFoods.filter { it.matchesQuery(searchQuery) }
    }
    val filteredAllFoods = remember(allFoods, searchQuery) {
        if (searchQuery.isBlank()) allFoods else allFoods.filter { it.matchesQuery(searchQuery) }
    }
    val foodReviewSequence = remember(
        isSearchSubmitted,
        searchResults,
        filteredRecentFoods,
        filteredFrequentFoods,
        filteredAllFoods
    ) {
        val displayedFoods = if (isSearchSubmitted) {
            searchResults.map { it.foodItem }
        } else {
            filteredRecentFoods + filteredFrequentFoods + filteredAllFoods
        }
        displayedFoods.distinctBy { it.id }
    }

    val searchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(autoSelectSingleCodeMatch, searchQuery, allFoods) {
        if (autoSelectSingleCodeMatch && !hasAutoSelectedScannedFood) {
            findUniqueFoodItemByExactCode(allFoods, searchQuery)?.let { summary ->
                hasAutoSelectedScannedFood = true
                loadFoodDetails(summary.id) { selectedFoodForPortion = it }
            }
        }
    }

    LaunchedEffect(Unit) {
        yield()
        searchFocusRequester.requestFocus()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = (
            if (isWide) {
                Modifier
                    .fillMaxWidth(0.85f)
                    .widthIn(max = 800.dp)
            } else {
                Modifier.fillMaxSize()
            }
        )
            .then(modifier)
            .testTag("food_search_and_log_dialog")
            .onDialogKeyEvents(
                onConfirm = {},
                onDismiss = onDismiss
            ),
        title = {
            FoodSearchHeader(
                title = "Add to ${initialMealTime.displayName}",
                searchQuery = searchQuery,
                onSearchQueryChange = {
                    viewModel.setSearchQuery(it)
                    isSearchSubmitted = false
                },
                onClearSearch = {
                    viewModel.clearSearchQuery()
                    isSearchSubmitted = false
                },
                onSearchSubmit = { isSearchSubmitted = true },
                isSearchSubmitted = isSearchSubmitted,
                onAddNewFood = { loadFoodCodes { showCreateFoodDialog = true } },
                focusRequester = searchFocusRequester
            )
        },
        text = {
            Box(Modifier.fillMaxSize()) {
                FoodSearchResultsList(
                    isSearchSubmitted = isSearchSubmitted,
                    searchQuery = searchQuery,
                    searchResults = searchResults,
                    allFoods = allFoods,
                    filteredRecentFoods = filteredRecentFoods,
                    filteredFrequentFoods = filteredFrequentFoods,
                    filteredAllFoods = filteredAllFoods,
                    onSelectFood = { summary ->
                        loadFoodDetails(summary.id) { selectedFoodForPortion = it }
                    },
                    onEditFood = { summary ->
                        loadFoodEditor(summary.id) { editingFoodItem = it }
                    },
                    onDeleteFood = { deletingFoodItem = it },
                    onCreateFoodWithQuery = { query ->
                        loadFoodCodes { editingFoodItem = newFoodItemDraft(query) }
                    },
                    onCreateNewFood = { loadFoodCodes { showCreateFoodDialog = true } },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 2.dp)
                )
                if (isLoadingFoodData) {
                    LinearProgressIndicator(
                        modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )

    // Create New Food Dialog
    if (showCreateFoodDialog) {
        FoodItemEditorDialog(
            foodItem = newFoodItemDraft(""),
            availableUnits = availableUnits,
            availableFoodCodes = availableFoodCodes,
            portionLabelSuggestions = portionLabelSuggestions,
            availableNutrients = availableNutrients,
            isWide = isWide,
            onConfirm = { newItem ->
                val newId = viewModel.addFoodItem(newItem)
                showCreateFoodDialog = false
                if (newId != null) {
                    loadFoodDetails(newId) { selectedFoodForPortion = it }
                }
            },
            onDismiss = { showCreateFoodDialog = false }
        )
    }

    // Edit Master Food Dialog
    editingFoodItem?.let { itemToEdit ->
        val nextFoodId = nextFoodItemId(foodReviewSequence, itemToEdit.id)
        val onNextFood: ((FoodItemData) -> Unit)? = nextFoodId
            ?.takeIf { showDebugFoodNavigation }
            ?.let { nextId ->
                { updatedItem ->
                    viewModel.updateFoodItem(updatedItem)
                    if (selectedFoodForPortion?.id == updatedItem.id) {
                        selectedFoodForPortion = updatedItem
                    }
                    editingFoodItem = null
                    loadFoodEditor(nextId) { editingFoodItem = it }
                }
            }
        FoodItemEditorDialog(
            foodItem = itemToEdit,
            availableUnits = availableUnits,
            availableFoodCodes = availableFoodCodes,
            portionLabelSuggestions = portionLabelSuggestions,
            availableNutrients = availableNutrients,
            isWide = isWide,
            onResolveCodeConflict = { value ->
                viewModel.resolveLegacyFoodCodeConflict(value, itemToEdit.id)
            },
            onNext = onNextFood,
            onConfirm = { updatedItem ->
                if (updatedItem.id.isEmpty()) {
                    val newId = viewModel.addFoodItem(updatedItem)
                    editingFoodItem = null
                    if (newId != null) {
                        loadFoodDetails(newId) { selectedFoodForPortion = it }
                    }
                } else {
                    viewModel.updateFoodItem(updatedItem)
                    editingFoodItem = null
                    if (selectedFoodForPortion?.id == updatedItem.id) {
                        loadFoodDetails(updatedItem.id) { selectedFoodForPortion = it }
                    }
                }
            },
            onDismiss = { editingFoodItem = null }
        )
    }

    // Delete Master Food Confirmation
    deletingFoodItem?.let { itemToDelete ->
        DeleteConfirmationDialog(
            title = "Delete Master Food Item",
            message = "Are you sure you want to delete \"${itemToDelete.name}\" from your food library?",
            note = "Note: Historical meal entries previously logged using this food will remain preserved.",
            onConfirm = {
                viewModel.deleteFoodItem(itemToDelete.id)
                deletingFoodItem = null
            },
            onDismiss = { deletingFoodItem = null }
        )
    }

    // Portion Entry Dialog (Log Meal)
    selectedFoodForPortion?.let { food ->
        MealEntryDialog(
            initialDate = initialDate,
            initialMealTime = initialMealTime,
            foodItem = food,
            availableNutrients = availableNutrients,
            isWide = isWide,
            onConfirm = { mealEntry ->
                viewModel.logMeal(mealEntry)
                viewModel.clearSearchQuery()
                selectedFoodForPortion = null
                onDismiss()
            },
            onDismiss = { selectedFoodForPortion = null },
            onEditFoodItemClick = { _ ->
                loadFoodEditor(food.id) { editingFoodItem = it }
            }
        )
    }
}

@Preview(name = "Food Search Dialog - Populated Library", widthDp = 800, heightDp = 700)
@Composable
private fun FoodSearchDialogBrowserPreview() {
    val sampleUnits = listOf(
        com.lbthomas.healthcoach.features.foodjournal.data.FoodUnitData("1", "Cup", "cup", true, 0L),
        com.lbthomas.healthcoach.features.foodjournal.data.FoodUnitData("2", "oz", "oz", false, 0L),
        com.lbthomas.healthcoach.features.foodjournal.data.FoodUnitData("3", "grams", "g", false, 0L)
    )
    val sampleItems = listOf(
        FoodItemData("1", "Rolled Oats", "Quaker", "Old fashioned whole grain oats", null, "Cup", 0.5, 150.0, 0L),
        FoodItemData("2", "Greek Yogurt Plain", "Kirkland", "Non-fat plain Greek yogurt", null, "Cup", 0.75, 100.0, 0L),
        FoodItemData("3", "Banana", null, "Medium fresh banana", null, "serving", 1.0, 105.0, 0L)
    )
    val viewModel = FoodJournalViewModel(
        previewDate = LocalDate(2023, 1, 5),
        previewUnits = sampleUnits,
        previewItems = sampleItems
    )
    FoodSearchDialog(
        viewModel = viewModel,
        initialMealTime = MealTime.BREAKFAST,
        initialDate = LocalDate(2023, 1, 5),
        onDismiss = {}
    )
}

@Preview(name = "Food Search Dialog - Filtered Sections", widthDp = 800, heightDp = 700)
@Composable
private fun FoodSearchDialogFilteredPreview() {
    val sampleUnits = listOf(
        com.lbthomas.healthcoach.features.foodjournal.data.FoodUnitData("1", "Cup", "cup", true, 0L)
    )
    val sampleItems = listOf(
        FoodItemData("1", "Rolled Oats", "Quaker", "Old fashioned whole grain oats", null, "Cup", 0.5, 150.0, 0L),
        FoodItemData("2", "Greek Yogurt Plain", "Kirkland", "Non-fat plain Greek yogurt", null, "Cup", 0.75, 100.0, 0L),
        FoodItemData("3", "Banana", null, "Medium fresh banana", null, "serving", 1.0, 105.0, 0L)
    )
    val viewModel = FoodJournalViewModel(
        previewDate = LocalDate(2023, 1, 5),
        previewUnits = sampleUnits,
        previewItems = sampleItems,
        previewSearchQuery = "oat"
    )
    FoodSearchDialog(
        viewModel = viewModel,
        initialMealTime = MealTime.BREAKFAST,
        initialDate = LocalDate(2023, 1, 5),
        onDismiss = {}
    )
}

@Preview(name = "Food Search Dialog - Empty Library", widthDp = 800, heightDp = 700)
@Composable
private fun FoodSearchDialogEmptyPreview() {
    val viewModel = FoodJournalViewModel(
        previewDate = LocalDate(2023, 1, 5),
        previewUnits = emptyList(),
        previewItems = emptyList()
    )
    FoodSearchDialog(
        viewModel = viewModel,
        initialMealTime = MealTime.LUNCH,
        initialDate = LocalDate(2023, 1, 5),
        onDismiss = {}
    )
}
