package com.lbthomas.healthcoach.features.foodjournal.ui.dialogs

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.lbthomas.healthcoach.core.enums.MealTime
import com.lbthomas.healthcoach.core.isDebugBuild
import com.lbthomas.healthcoach.core.ui.DeleteConfirmationDialog
import com.lbthomas.healthcoach.core.ui.onDialogKeyEvents
import com.lbthomas.healthcoach.core.ui.onDialogEscapeKeyEvents
import com.lbthomas.healthcoach.core.utils.today
import com.lbthomas.healthcoach.features.foodjournal.FoodJournalViewModel
import com.lbthomas.healthcoach.features.foodjournal.data.FoodCodeData
import com.lbthomas.healthcoach.features.foodjournal.data.DefaultNutrientData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodNutrientData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodPortionData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodItemData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodItemSummary
import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodDetails
import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodSearchItem
import com.lbthomas.healthcoach.features.foodjournal.data.hasEditorNutrition
import com.lbthomas.healthcoach.features.foodjournal.data.nextFoodItemId
import com.lbthomas.healthcoach.features.foodjournal.data.findUniqueFoodItemByExactCode
import com.lbthomas.healthcoach.core.utils.generateUuid
import com.lbthomas.healthcoach.features.foodjournal.ui.foodeditor.*
import com.lbthomas.healthcoach.features.foodjournal.ui.search.FoodSearchHeader
import com.lbthomas.healthcoach.features.foodjournal.ui.search.FoodSearchQueryHistory
import com.lbthomas.healthcoach.features.foodjournal.ui.search.FoodSearchResultsList
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlinx.datetime.LocalDate
import kotlin.math.round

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
    val onlineSearchResults by viewModel.onlineSearchResults.collectAsState()
    val onlineSearchEnabled by viewModel.onlineSearchEnabled.collectAsState()
    val showOnlineSearchProviderTabs by viewModel.showOnlineSearchProviderTabs.collectAsState()
    val isOnlineSearchLoading by viewModel.isOnlineSearchLoading.collectAsState()
    val showOpenFoodFactsRateLimitNotice by viewModel.showOpenFoodFactsRateLimitNotice.collectAsState()
    val showUsdaRateLimitNotice by viewModel.showUsdaRateLimitNotice.collectAsState()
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
    var onlineSearchQuery by remember { mutableStateOf<String?>(null) }
    val searchQueryHistory = remember { FoodSearchQueryHistory() }
    val detailLoadingScope = rememberCoroutineScope()

    fun navigateToPreviousSearch(): Boolean {
        val previousSearch = searchQueryHistory.previous(searchQuery) ?: return false
        viewModel.setSearchQuery(previousSearch)
        isSearchSubmitted = false
        return true
    }

    fun navigateToNextSearch(): Boolean {
        val nextSearch = searchQueryHistory.next() ?: return false
        viewModel.setSearchQuery(nextSearch)
        isSearchSubmitted = false
        return true
    }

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

    fun selectOnlineFood(item: OnlineFoodSearchItem) {
        val requestToken = detailRequestToken + 1
        detailRequestToken = requestToken
        isLoadingFoodData = true
        detailLoadingScope.launch {
            val localFood = viewModel.loadFoodItemBySourceIdentity(item.provider, item.sourceItemId)
                ?: item.barcode?.let { code ->
                    findUniqueFoodItemByExactCode(allFoods, code)?.let { summary ->
                        viewModel.loadFoodItemDetails(summary.id)
                    }
                }
            if (detailRequestToken != requestToken) return@launch
            if (localFood != null) {
                isLoadingFoodData = false
                selectedFoodForPortion = localFood
                return@launch
            }

            val hasEditorNutrition = item.details?.portions?.any { portion ->
                DefaultNutrientData.ENERGY_TYPE_ID in portion.nutrients
            } == true
            val details = if (hasEditorNutrition) {
                item.details
            } else {
                viewModel.loadOnlineFoodDetails(item, searchQuery)
            }
            val foodCodes = viewModel.loadFoodCodes()
            if (detailRequestToken == requestToken) {
                availableFoodCodes = foodCodes
                isLoadingFoodData = false
                editingFoodItem = onlineFoodItemDraft(item, details)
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
            .onDialogEscapeKeyEvents(onDismiss = onDismiss),
        title = {
            FoodSearchHeader(
                title = "Add to ${initialMealTime.displayName}",
                searchQuery = searchQuery,
                onSearchQueryChange = {
                    searchQueryHistory.resetNavigation()
                    viewModel.setSearchQuery(it)
                    isSearchSubmitted = false
                },
                onClearSearch = {
                    searchQueryHistory.resetNavigation()
                    viewModel.clearSearchQuery()
                    viewModel.clearOnlineSearchResults()
                    onlineSearchQuery = null
                    isSearchSubmitted = false
                },
                onSearchSubmit = {
                    searchQueryHistory.record(searchQuery)
                    viewModel.clearOnlineSearchResults()
                    onlineSearchQuery = null
                    isSearchSubmitted = true
                },
                isSearchSubmitted = isSearchSubmitted,
                onAddNewFood = { loadFoodCodes { showCreateFoodDialog = true } },
                onScanBarcode = { code ->
                    searchQueryHistory.resetNavigation()
                    hasAutoSelectedScannedFood = false
                    viewModel.setSearchQuery(code)
                    viewModel.clearOnlineSearchResults()
                    onlineSearchQuery = null
                    isSearchSubmitted = false
                },
                onlineSearchEnabled = onlineSearchEnabled,
                isOnlineSearchLoading = isOnlineSearchLoading,
                onOnlineSearch = {
                    val query = searchQuery.trim()
                    if (query.isNotEmpty() && onlineSearchEnabled) {
                        searchQueryHistory.record(query)
                        onlineSearchQuery = query
                        isSearchSubmitted = false
                        viewModel.searchOnlineFoods(query)
                    }
                },
                onPreviousSearch = ::navigateToPreviousSearch,
                onNextSearch = ::navigateToNextSearch,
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
                    onlineSearchResults = onlineSearchResults,
                    onlineSearchQuery = onlineSearchQuery,
                    showOnlineProviderTabs = showOnlineSearchProviderTabs,
                    onSelectOnlineFood = ::selectOnlineFood,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 2.dp)
                )
                if (isLoadingFoodData || isOnlineSearchLoading) {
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

    if (showOpenFoodFactsRateLimitNotice) {
        val confirmButtonFocusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            yield()
            confirmButtonFocusRequester.requestFocus()
        }
        AlertDialog(
            onDismissRequest = viewModel::dismissOpenFoodFactsRateLimitNotice,
            modifier = Modifier.onDialogKeyEvents(
                onConfirm = viewModel::dismissOpenFoodFactsRateLimitNotice,
                onDismiss = viewModel::dismissOpenFoodFactsRateLimitNotice
            ),
            title = {
                Text(buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append("Open Food Facts")
                    }
                    append(" search is rate limited")
                })
            },
            text = {
                Text(buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append("Open Food Facts")
                    }
                    append(" rejected this request because a rate limit was exceeded. Published Product Opener limits:\n\n")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append("Product lookups: 15 requests per minute per IP address")
                    }
                    append("\n")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append("Product Opener searches: 10 requests per minute per IP address")
                    }
                    append("\n\nThese limits are per IP. HealthCoach's counter only includes requests from this installation, so other traffic on your IP may also count. Text search uses Search-a-licious, whose separate numeric rate limit is not published. Try again later, or disable ")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append("Open Food Facts")
                    }
                    append(" in ")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append("Settings > Online")
                    }
                    append(".")
                })
            },
            confirmButton = {
                TextButton(
                    modifier = Modifier.focusRequester(confirmButtonFocusRequester),
                    onClick = viewModel::dismissOpenFoodFactsRateLimitNotice
                ) {
                    Text("OK")
                }
            }
        )
    } else if (showUsdaRateLimitNotice) {
        val confirmButtonFocusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            yield()
            confirmButtonFocusRequester.requestFocus()
        }
        AlertDialog(
            onDismissRequest = viewModel::dismissUsdaRateLimitNotice,
            modifier = Modifier.onDialogKeyEvents(
                onConfirm = viewModel::dismissUsdaRateLimitNotice,
                onDismiss = viewModel::dismissUsdaRateLimitNotice
            ),
            title = {
                Text(buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append("USDA")
                    }
                    append(" search is rate limited")
                })
            },
            text = {
                Text(buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append("USDA")
                    }
                    append(" rejected this request because a rate limit was exceeded. Public ")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append("DEMO_KEY")
                    }
                    append(" limits:\n\n")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append("Hourly limit: 30 requests per hour per IP address")
                    }
                    append("\n")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append("Daily limit: 50 requests per day per IP address")
                    }
                    append("\n\nHealthCoach's counter only includes requests from this installation, so other traffic ")
                    append("on your IP may also count. Try again later, turn off ")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append("USDA")
                    }
                    append(", or add your own key in ")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append("Settings > Online")
                    }
                    append(".")
                })
            },
            confirmButton = {
                TextButton(
                    modifier = Modifier.focusRequester(confirmButtonFocusRequester),
                    onClick = viewModel::dismissUsdaRateLimitNotice
                ) {
                    Text("OK")
                }
            }
        )
    }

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
                viewModel.clearOnlineSearchResults()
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

internal fun onlineFoodItemDraft(item: OnlineFoodSearchItem, details: OnlineFoodDetails?): FoodItemData {
    val codes = (listOfNotNull(item.barcode) + details?.barcodes.orEmpty()).distinct()
    val portions = details?.portions.orEmpty().map { sourcePortion ->
        val portionId = generateUuid()
        val nutrients = sourcePortion.nutrients.mapNotNull { (nutrientTypeId, value) ->
            val nutrientType = DefaultNutrientData.Types.firstOrNull { it.id == nutrientTypeId } ?: return@mapNotNull null
            FoodNutrientData(
                id = generateUuid(),
                foodPortionId = portionId,
                nutrientTypeId = nutrientTypeId,
                nutrientUnitId = nutrientType.defaultUnitId,
                value = if (value.isFinite()) round(value * 1000.0) / 1000.0 else value,
                provenanceId = when (item.provider) {
                    "usda" -> DefaultNutrientData.USDA_PROVENANCE_ID
                    else -> DefaultNutrientData.OPEN_FOOD_FACTS_PROVENANCE_ID
                },
                updatedAt = 0L
            )
        }
        FoodPortionData(
            id = portionId,
            foodItemId = "",
            label = sourcePortion.label,
            quantity = sourcePortion.quantity,
            foodUnitId = null,
            basisPortionId = null,
            multiplier = null,
            updatedAt = 0L,
            foodUnitName = sourcePortion.unitName,
            nutrients = nutrients
        )
    }
    val defaultPortion = portions.firstOrNull { portion ->
        portion.nutrients.any { it.nutrientTypeId == DefaultNutrientData.ENERGY_TYPE_ID }
    } ?: portions.firstOrNull()
    val defaultNutrients = defaultPortion?.nutrients.orEmpty().associate { it.nutrientTypeId to it.value }
    val calories = defaultNutrients[DefaultNutrientData.ENERGY_TYPE_ID] ?: 0.0

    return FoodItemData(
        id = "",
        name = details?.name ?: item.name,
        brand = details?.brand ?: item.brand,
        upc = codes.firstOrNull(),
        description = details?.description ?: item.description,
        unitName = defaultPortion?.label ?: "Serving",
        unitQuantity = defaultPortion?.quantity,
        caloriesPerUnit = calories,
        updatedAt = 0L,
        defaultPortionId = defaultPortion?.id,
        portionLabel = defaultPortion?.label ?: "Serving",
        foodUnitName = defaultPortion?.foodUnitName,
        foodCodes = codes,
        nutrients = defaultNutrients.filterKeys { it != DefaultNutrientData.ENERGY_TYPE_ID },
        portions = portions,
        sourceProvider = item.provider,
        sourceItemId = item.sourceItemId
    )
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
