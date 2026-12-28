package com.lbthomas.healthcoach.features.foodjournal.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.lbthomas.healthcoach.core.di.previewAppModule
import com.lbthomas.healthcoach.core.enums.MealTime
import com.lbthomas.healthcoach.core.ui.BarcodeScanAction
import com.lbthomas.healthcoach.core.ui.DeleteConfirmationDialog
import com.lbthomas.healthcoach.core.ui.Tooltip
import com.lbthomas.healthcoach.features.foodjournal.data.FoodCodeData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodItemData
import com.lbthomas.healthcoach.features.foodjournal.data.MealEntryData
import com.lbthomas.healthcoach.features.foodjournal.FoodJournalViewModel
import com.lbthomas.healthcoach.features.foodjournal.MealFoodEditFlowState
import com.lbthomas.healthcoach.features.foodjournal.ui.dialogs.FoodItemEditorDialog
import com.lbthomas.healthcoach.features.foodjournal.ui.dialogs.FoodSearchDialog
import com.lbthomas.healthcoach.features.foodjournal.ui.dialogs.MealEntryDialog
import com.lbthomas.healthcoach.features.foodjournal.ui.journal.DailyCalorieSummaryCard
import com.lbthomas.healthcoach.features.foodjournal.ui.journal.MealTimeCardList
import com.lbthomas.healthcoach.features.profile.ProfileViewModel
import com.lbthomas.healthcoach.features.settings.SettingsViewModel
import org.koin.compose.KoinApplication
import org.koin.compose.koinInject
import org.koin.dsl.koinConfiguration

@Composable
fun FoodJournalScreen(
    showLogFood: Boolean = false,
    scannedFoodCode: String? = null,
    modifier: Modifier = Modifier,
    isWideLayout: Boolean = false,
    onLogFoodDismiss: () -> Unit = {},
    onRequestFocus: () -> Unit = {}
) {
    val viewModel = koinInject<FoodJournalViewModel>()
    val profileViewModel = koinInject<ProfileViewModel>()
    val settingsViewModel = koinInject<SettingsViewModel>()
    val selectedDate by viewModel.selectedDate.collectAsState()
    val dailySummary by viewModel.dailyMealSummary.collectAsState()
    val availableUnits by viewModel.foodUnits.collectAsState()
    val portionLabelSuggestions by viewModel.portionLabelSuggestions.collectAsState()
    val availableNutrients by viewModel.nutrientTypes.collectAsState()
    val metabolicProfile by profileViewModel.metabolicProfile.collectAsState()
    val settings by settingsViewModel.settings.collectAsState()

    val targetCalories = metabolicProfile?.let { it.targetCalories ?: it.maintenanceCalories }

    var showSearchAndLogDialog by remember { mutableStateOf(false) }
    var targetMealTime by remember { mutableStateOf(MealTime.BREAKFAST) }
    var entryToEdit by remember { mutableStateOf<MealEntryData?>(null) }
    var entryToDelete by remember { mutableStateOf<MealEntryData?>(null) }
    var isBarcodeSearch by remember { mutableStateOf(false) }
    var editFoodCodes by remember(entryToEdit?.id) { mutableStateOf<List<String>>(emptyList()) }
    var editFoodItem by remember(entryToEdit?.id) { mutableStateOf<FoodItemData?>(null) }
    var foodItemEditRequestId by remember { mutableStateOf<String?>(null) }
    var foodItemForEdit by remember { mutableStateOf<FoodItemData?>(null) }
    var foodEditorCodes by remember { mutableStateOf<List<FoodCodeData>>(emptyList()) }
    val mealFoodEditFlow = remember { MealFoodEditFlowState() }
    val foodItemRefreshCandidate = mealFoodEditFlow.foodItemRefreshCandidate
    val mealRefreshCandidate = mealFoodEditFlow.mealRefreshCandidate

    LaunchedEffect(entryToEdit?.id, entryToEdit?.foodId) {
        editFoodItem = entryToEdit?.foodId?.let { foodId ->
            viewModel.loadFoodItemDetails(foodId)
        }
        editFoodCodes = entryToEdit?.foodId?.let { foodId ->
            viewModel.loadFoodCodesForFoodItem(foodId)
        }.orEmpty()
    }

    LaunchedEffect(foodItemEditRequestId) {
        val foodId = foodItemEditRequestId ?: return@LaunchedEffect
        val foodItem = viewModel.loadFoodItemDetails(foodId)
        val foodCodes = viewModel.loadFoodCodes()
        if (foodItemEditRequestId == foodId) {
            foodEditorCodes = foodCodes
            foodItemForEdit = foodItem
        }
    }

    LaunchedEffect(showLogFood, scannedFoodCode) {
        if (showLogFood) {
            targetMealTime = MealTime.BREAKFAST
            scannedFoodCode?.let { code ->
                viewModel.setSearchQuery(code)
                isBarcodeSearch = true
            }
            showSearchAndLogDialog = true
        }
    }

    if (showSearchAndLogDialog) {
        FoodSearchDialog(
            viewModel = viewModel,
            isWide = isWideLayout,
            autoSelectSingleCodeMatch = isBarcodeSearch,
            initialMealTime = targetMealTime,
            initialDate = selectedDate,
            onDismiss = {
                showSearchAndLogDialog = false
                if (isBarcodeSearch) {
                    viewModel.clearSearchQuery()
                    isBarcodeSearch = false
                }
                if (showLogFood) onLogFoodDismiss()
                onRequestFocus()
            }
        )
    }

    entryToEdit?.let { entry ->
        MealEntryDialog(
            initialDate = entry.date,
            initialMealTime = entry.mealTime,
            foodItem = editFoodItem,
            existingMealEntry = entry,
            foodCodes = editFoodCodes,
            availableNutrients = availableNutrients,
            isWide = isWideLayout,
            onConfirm = { updatedEntry ->
                viewModel.updateMealEntry(updatedEntry)
                entryToEdit = null
                mealFoodEditFlow.clearPrompt()
                onRequestFocus()
            },
            onDismiss = {
                entryToEdit = null
                mealFoodEditFlow.clearPrompt()
                onRequestFocus()
            },
            onEditFoodItemClick = { selectedPortionId ->
                entry.foodId?.let { foodId ->
                    mealFoodEditFlow.beginEditingFoodForMeal(entry, selectedPortionId)
                    foodItemForEdit = null
                    foodItemEditRequestId = foodId
                }
            },
            foodItemRefreshCandidate = foodItemRefreshCandidate,
            mealRefreshCandidate = mealRefreshCandidate,
            onRefreshMealFromFood = { replacement ->
                if (viewModel.replaceMealEntry(entry.id, replacement) != null) {
                    entryToEdit = null
                    mealFoodEditFlow.clearPrompt()
                    onRequestFocus()
                }
            },
            onDismissFoodRefresh = {
                mealFoodEditFlow.clearPrompt()
            }
        )
    }

    foodItemForEdit?.let { itemToEdit ->
        FoodItemEditorDialog(
            foodItem = itemToEdit,
            availableUnits = availableUnits,
            availableFoodCodes = foodEditorCodes,
            portionLabelSuggestions = portionLabelSuggestions,
            availableNutrients = availableNutrients,
            isWide = isWideLayout,
            onResolveCodeConflict = { value ->
                viewModel.resolveLegacyFoodCodeConflict(value, itemToEdit.id)
            },
            onConfirm = { updatedItem ->
                val mealToRefresh = mealFoodEditFlow.mealEntryForFood(updatedItem)
                viewModel.updateFoodItem(updatedItem)
                val replacement = mealToRefresh?.let { viewModel.prepareMealReplacement(it, updatedItem) }
                val returningToMeal = mealFoodEditFlow.completeFoodEdit(updatedItem, replacement)
                if (returningToMeal) editFoodItem = updatedItem
                foodItemForEdit = null
                foodItemEditRequestId = null
                if (!returningToMeal) onRequestFocus()
            },
            onDismiss = {
                val returnToMeal = mealFoodEditFlow.cancelFoodEdit()
                foodItemForEdit = null
                foodItemEditRequestId = null
                if (!returnToMeal) onRequestFocus()
            }
        )
    }

    entryToDelete?.let { entry ->
        DeleteConfirmationDialog(
            title = "Delete Meal Entry",
            message = "Are you sure you want to delete \"${entry.foodName}\" from ${entry.mealTime.displayName}?",
            note = null,
            confirmButtonText = "Delete",
            onConfirm = {
                viewModel.deleteMealEntry(entry.id)
                entryToDelete = null
                onRequestFocus()
            },
            onDismiss = {
                entryToDelete = null
                onRequestFocus()
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (isWideLayout) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Food Journal",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BarcodeScanAction(
                        onBarcodeScanned = { code ->
                            viewModel.setSearchQuery(code)
                            isBarcodeSearch = true
                            targetMealTime = MealTime.BREAKFAST
                            showSearchAndLogDialog = true
                        },
                        modifier = Modifier.size(36.dp),
                        contentDescription = "Scan barcode to search foods",
                        isSmallFab = true
                    )
                    Tooltip("Log food entry") {
                        FloatingActionButton(
                            onClick = {
                                targetMealTime = MealTime.BREAKFAST
                                showSearchAndLogDialog = true
                            },
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Log food",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        // Daily summary and all meal slots share one scrollable list.
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            MealTimeCardList(
                summary = dailySummary,
                isWideLayout = isWideLayout,
                summaryContent = {
                    DailyCalorieSummaryCard(
                        selectedDate = selectedDate,
                        totalCalories = dailySummary.totalCalories,
                        targetCalories = targetCalories,
                        nutrientTotals = dailySummary.nutrientTotals,
                        nutrientTypes = availableNutrients,
                        showDailyNutrients = settings.ui.dailyNutritionExpanded,
                        onShowDailyNutrientsChange = settingsViewModel::setDailyNutritionExpanded,
                        onPreviousDay = { viewModel.selectPreviousDay() },
                        onNextDay = { viewModel.selectNextDay() },
                        onToday = { viewModel.selectToday() },
                        onDateSelected = { date -> viewModel.setSelectedDate(date) }
                    )
                },
                onAddFoodClick = { mealTime ->
                    targetMealTime = mealTime
                    showSearchAndLogDialog = true
                },
                onEditEntryClick = { entry ->
                    entryToEdit = entry
                },
                onDeleteEntryClick = { entry ->
                    entryToDelete = entry
                }
            )
        }
    }
}

@Preview(
    name = "Journal View - Compact",
    showBackground = true,
    backgroundColor = 0xEADDFF,
    device = "spec:width=360dp,height=780dp,dpi=420"
)
@Composable
fun FoodJournalScreenCompactPreview() {
    KoinApplication(
        configuration = koinConfiguration(declaration = { modules(previewAppModule) }),
        content = {
            FoodJournalScreen(showLogFood = false, isWideLayout = false)
        }
    )
}

@Preview(
    name = "Journal View - Wide Split Layout",
    showBackground = true,
    widthDp = 600,
    heightDp = 800
)
@Composable
fun FoodJournalScreenWidePreview() {
    KoinApplication(
        configuration = koinConfiguration(declaration = { modules(previewAppModule) }),
        content = {
            FoodJournalScreen(showLogFood = false, isWideLayout = true)
        }
    )
}
