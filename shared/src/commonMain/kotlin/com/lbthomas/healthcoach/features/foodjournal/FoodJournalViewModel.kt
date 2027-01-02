package com.lbthomas.healthcoach.features.foodjournal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lbthomas.healthcoach.core.utils.today
import com.lbthomas.healthcoach.features.foodjournal.data.DailyMealSummaryData
import com.lbthomas.healthcoach.features.foodjournal.data.DefaultNutrientData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodCodeData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodItemData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodItemSummary
import com.lbthomas.healthcoach.features.foodjournal.data.FoodItemSummarySearch
import com.lbthomas.healthcoach.features.foodjournal.data.FoodItemSummarySearchResult
import com.lbthomas.healthcoach.features.foodjournal.data.FoodJournalRepository
import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodDetails
import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodSearchItem
import com.lbthomas.healthcoach.features.foodjournal.data.OnlineFoodSearcher
import com.lbthomas.healthcoach.features.foodjournal.data.FoodUnitData
import com.lbthomas.healthcoach.features.foodjournal.data.MealEntryData
import com.lbthomas.healthcoach.features.foodjournal.data.NutrientTypeData
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

open class FoodJournalViewModel : ViewModel {
    val repository: FoodJournalRepository?

    private val _selectedDate = MutableStateFlow(today)
    val selectedDate: StateFlow<LocalDate> = _selectedDate.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val foodUnits: StateFlow<List<FoodUnitData>>
    val portionLabelSuggestions: StateFlow<List<String>>
    val nutrientTypes: StateFlow<List<NutrientTypeData>>
    val foodItems: StateFlow<List<FoodItemSummary>>
    val searchResults: StateFlow<List<FoodItemSummarySearchResult>>
    val recentFoodItems: StateFlow<List<FoodItemSummary>>
    val frequentFoodItems: StateFlow<List<FoodItemSummary>>
    val onlineSearchResults: StateFlow<List<OnlineFoodSearchItem>>
    val onlineSearchEnabled: StateFlow<Boolean>
    val showOnlineSearchProviderTabs: StateFlow<Boolean>
    val isOnlineSearchLoading: StateFlow<Boolean>
    val showOpenFoodFactsRateLimitNotice: StateFlow<Boolean>
    val showUsdaRateLimitNotice: StateFlow<Boolean>
    val dailyMealSummary: StateFlow<DailyMealSummaryData>
    val dailyCalorieTotals: StateFlow<Map<LocalDate, Double>>
    private val previewFoodItems: Map<String, FoodItemData>
    private val _onlineSearchResults = MutableStateFlow<List<OnlineFoodSearchItem>>(emptyList())
    private val _onlineSearchEnabled = MutableStateFlow(true)
    private val _showOnlineSearchProviderTabs = MutableStateFlow(false)
    private val _isOnlineSearchLoading = MutableStateFlow(false)
    private val _showOpenFoodFactsRateLimitNotice = MutableStateFlow(false)
    private val _showUsdaRateLimitNotice = MutableStateFlow(false)
    private val onlineFoodSearcher: OnlineFoodSearcher?

    @OptIn(ExperimentalCoroutinesApi::class)
    constructor(
        repository: FoodJournalRepository,
        onlineFoodSearcher: OnlineFoodSearcher? = null
    ) : super() {
        this.repository = repository
        this.onlineFoodSearcher = onlineFoodSearcher
        previewFoodItems = emptyMap()
        onlineSearchResults = _onlineSearchResults.asStateFlow()
        onlineSearchEnabled = _onlineSearchEnabled.asStateFlow()
        showOnlineSearchProviderTabs = _showOnlineSearchProviderTabs.asStateFlow()
        isOnlineSearchLoading = _isOnlineSearchLoading.asStateFlow()
        showOpenFoodFactsRateLimitNotice = _showOpenFoodFactsRateLimitNotice.asStateFlow()
        showUsdaRateLimitNotice = _showUsdaRateLimitNotice.asStateFlow()
        onlineFoodSearcher?.let { searcher ->
            _onlineSearchEnabled.value = searcher.settings.value.onlineSearch.let { settings ->
                settings.enabled && (settings.openFoodFactsEnabled || settings.usdaEnabled)
            }
            _showOnlineSearchProviderTabs.value = searcher.settings.value.onlineSearch.let { settings ->
                settings.openFoodFactsEnabled && settings.usdaEnabled
            }
            viewModelScope.launch {
                searcher.settings.collect { data ->
                    _onlineSearchEnabled.value = data.onlineSearch.let { settings ->
                        settings.enabled && (settings.openFoodFactsEnabled || settings.usdaEnabled)
                    }
                    _showOnlineSearchProviderTabs.value = data.onlineSearch.let { settings ->
                        settings.openFoodFactsEnabled && settings.usdaEnabled
                    }
                }
            }
        }

        foodUnits = repository
            .observeAllFoodUnits()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        portionLabelSuggestions = repository
            .observePortionLabelSuggestions()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        nutrientTypes = repository
            .observeNutrientTypes()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        foodItems = repository
            .observeFoodItemSummaries()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        recentFoodItems = foodItems
            .map { summaries -> FoodItemSummarySearch.recent(summaries, 30) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        frequentFoodItems = foodItems
            .map { summaries -> FoodItemSummarySearch.frequent(summaries, 30) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        searchResults = combine(_searchQuery, foodItems) { query, summaries ->
                FoodItemSummarySearch.rank(summaries, query)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

        dailyMealSummary = _selectedDate
            .flatMapLatest { date ->
                repository.observeDailyMealSummary(date)
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                DailyMealSummaryData(today, 0.0, emptyList())
            )

        dailyCalorieTotals = repository
            .observeDailyCalorieTotals()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    }

    // Preview constructor
    constructor(
        previewDate: LocalDate = today,
        previewSummary: DailyMealSummaryData = DailyMealSummaryData(previewDate, 0.0, emptyList()),
        previewUnits: List<FoodUnitData> = emptyList(),
        previewItems: List<FoodItemData> = emptyList(),
        previewRecentItems: List<FoodItemData> = previewItems,
        previewFrequentItems: List<FoodItemData> = previewItems,
        previewSearchQuery: String = "",
        previewDailyCalorieTotals: Map<LocalDate, Double> = emptyMap()
    ) : super() {
        this.repository = null
        this.onlineFoodSearcher = null
        previewFoodItems = previewItems.associateBy { it.id }
        onlineSearchResults = _onlineSearchResults.asStateFlow()
        onlineSearchEnabled = _onlineSearchEnabled.asStateFlow()
        showOnlineSearchProviderTabs = _showOnlineSearchProviderTabs.asStateFlow()
        isOnlineSearchLoading = _isOnlineSearchLoading.asStateFlow()
        showOpenFoodFactsRateLimitNotice = _showOpenFoodFactsRateLimitNotice.asStateFlow()
        showUsdaRateLimitNotice = _showUsdaRateLimitNotice.asStateFlow()
        _selectedDate.value = previewDate
        _searchQuery.value = previewSearchQuery
        dailyMealSummary = MutableStateFlow(previewSummary).asStateFlow()
        foodUnits = MutableStateFlow(
            previewUnits.sortedWith(compareBy<FoodUnitData> { it.name.lowercase() }.thenBy { it.name })
        ).asStateFlow()
        portionLabelSuggestions = MutableStateFlow(
            DefaultNutrientData.PortionLabels.sortedWith(compareBy<String> { it.lowercase() }.thenBy { it })
        ).asStateFlow()
        nutrientTypes = MutableStateFlow(DefaultNutrientData.Types.map { type ->
            val unit = DefaultNutrientData.Units.first { it.id == type.defaultUnitId }
            NutrientTypeData(
                id = type.id,
                code = type.code,
                name = type.name,
                displayOrder = type.displayOrder,
                displayGroup = type.displayGroup,
                parentTypeId = type.parentTypeId,
                defaultUnitId = type.defaultUnitId,
                defaultUnitAbbreviation = unit.abbreviation
            )
        }).asStateFlow()
        val previewSummaries = previewItems.map(FoodItemData::toSummary)
        foodItems = MutableStateFlow(previewSummaries).asStateFlow()
        recentFoodItems = MutableStateFlow(previewRecentItems.map(FoodItemData::toSummary)).asStateFlow()
        frequentFoodItems = MutableStateFlow(previewFrequentItems.map(FoodItemData::toSummary)).asStateFlow()
        searchResults = MutableStateFlow(previewSummaries.map { FoodItemSummarySearchResult(it, 100.0) }).asStateFlow()
        dailyCalorieTotals = MutableStateFlow(previewDailyCalorieTotals).asStateFlow()
    }

    fun setSelectedDate(date: LocalDate) {
        _selectedDate.value = date
    }

    fun selectPreviousDay() {
        _selectedDate.value = _selectedDate.value.minus(DatePeriod(days = 1))
    }

    fun selectNextDay() {
        _selectedDate.value = _selectedDate.value.plus(DatePeriod(days = 1))
    }

    fun selectToday() {
        _selectedDate.value = today
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearSearchQuery() {
        _searchQuery.value = ""
    }

    fun searchOnlineFoods(query: String = _searchQuery.value) {
        val searcher = onlineFoodSearcher ?: return
        viewModelScope.launch {
            _isOnlineSearchLoading.value = true
            _showOpenFoodFactsRateLimitNotice.value = false
            _showUsdaRateLimitNotice.value = false
            try {
                val outcome = searcher.searchWithStatus(query)
                _onlineSearchResults.value = outcome.items
                _showOpenFoodFactsRateLimitNotice.value = "openfoodfacts" in outcome.rateLimitedProviders
                _showUsdaRateLimitNotice.value = "usda" in outcome.rateLimitedProviders
            } finally {
                _isOnlineSearchLoading.value = false
            }
        }
    }

    fun dismissUsdaRateLimitNotice() {
        _showUsdaRateLimitNotice.value = false
    }

    fun dismissOpenFoodFactsRateLimitNotice() {
        _showOpenFoodFactsRateLimitNotice.value = false
    }

    fun clearOnlineSearchResults() {
        _onlineSearchResults.value = emptyList()
    }

    suspend fun loadFoodItemBySourceIdentity(sourceProvider: String, sourceItemId: String): FoodItemData? =
        repository?.loadFoodItemBySourceIdentity(sourceProvider, sourceItemId)

    suspend fun loadOnlineFoodDetails(item: OnlineFoodSearchItem, query: String = item.name): OnlineFoodDetails? =
        onlineFoodSearcher?.loadDetails(item, query) ?: item.details

    // Food Unit Operations
    fun addFoodUnit(name: String, abbreviation: String? = null, isDefault: Boolean = false): String? {
        return repository?.addFoodUnit(name, abbreviation, isDefault)
    }

    fun updateFoodUnit(unit: FoodUnitData) {
        repository?.updateFoodUnit(unit)
    }

    fun deleteFoodUnit(id: String) {
        repository?.deleteFoodUnit(id)
    }

    // Master Food Item Operations
    fun addFoodItem(
        name: String,
        unitName: String,
        unitQuantity: Double?,
        caloriesPerUnit: Double,
        brand: String? = null,
        upc: String? = null,
        description: String? = null,
        foodCodes: List<String> = upc?.let(::listOf) ?: emptyList(),
        nutrients: Map<String, Double> = emptyMap(),
        portionLabel: String = unitName,
        foodUnitName: String? = null
    ): String? {
        return repository?.addFoodItem(
            name = name,
            unitName = unitName,
            unitQuantity = unitQuantity,
            caloriesPerUnit = caloriesPerUnit,
            brand = brand,
            upc = upc,
            description = description,
            foodCodes = foodCodes,
            nutrients = nutrients,
            portionLabel = portionLabel,
            foodUnitName = foodUnitName
        )
    }

    fun addFoodItem(item: FoodItemData): String? = repository?.addFoodItem(item)

    fun resolveLegacyFoodCodeConflict(value: String, selectedFoodItemId: String) {
        repository?.resolveLegacyFoodCodeConflict(value, selectedFoodItemId)
    }

    fun updateFoodItem(item: FoodItemData) {
        repository?.updateFoodItem(item)
    }

    suspend fun loadFoodItemDetails(id: String): FoodItemData? {
        val source = repository ?: return previewFoodItems[id]
        return source.loadFoodItemDetails(id)
    }

    suspend fun loadFoodCodes(): List<FoodCodeData> = repository?.loadAllFoodCodes().orEmpty()

    suspend fun loadFoodCodesForFoodItem(id: String): List<String> {
        val source = repository ?: return previewFoodItems[id]?.foodCodes.orEmpty()
        return source.loadFoodCodesForFoodItem(id)
    }

    fun deleteFoodItem(id: String) {
        repository?.deleteFoodItem(id)
    }

    // Meal Entry Operations
    fun logMeal(entry: MealEntryData): String? = repository?.addMealEntry(entry)

    fun replaceMealEntry(existingMealEntryId: String, replacement: MealEntryData): String? =
        repository?.replaceMealEntry(existingMealEntryId, replacement)

    fun prepareMealReplacement(existingMealEntry: MealEntryData, updatedFoodItem: FoodItemData): MealEntryData? =
        repository?.prepareMealReplacement(existingMealEntry, updatedFoodItem)

    fun updateMealEntry(entry: MealEntryData) {
        repository?.updateMealEntry(entry)
    }

    fun deleteMealEntry(id: String) {
        repository?.deleteMealEntry(id)
    }
}

private fun FoodItemData.toSummary() = FoodItemSummary(
    id = id,
    name = name,
    brand = brand,
    description = description,
    defaultPortionId = defaultPortionId,
    portionLabel = portionLabel,
    portionQuantity = unitQuantity,
    foodUnitName = foodUnitName,
    caloriesPerUnit = caloriesPerUnit,
    usageCount = 0L,
    lastUsedAt = 0L,
    foodCodes = foodCodes
)
