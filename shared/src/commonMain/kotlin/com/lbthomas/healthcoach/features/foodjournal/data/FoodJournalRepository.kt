package com.lbthomas.healthcoach.features.foodjournal.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import app.cash.sqldelight.db.SqlDriver
import com.lbthomas.healthcoach.Database
import com.lbthomas.healthcoach.core.database.DriverFactory
import com.lbthomas.healthcoach.core.database.importFoodCatalogSeed
import com.lbthomas.healthcoach.core.database.notifyDatabaseQueriesChanged
import com.lbthomas.healthcoach.core.enums.MealTime
import com.lbthomas.healthcoach.core.utils.currentEpochMillis
import com.lbthomas.healthcoach.core.utils.generateUuid
import com.lbthomas.healthcoach.foodjournal.data.FoodItem
import com.lbthomas.healthcoach.foodjournal.data.FoodCodeConflict
import com.lbthomas.healthcoach.foodjournal.data.FoodPortion
import com.lbthomas.healthcoach.foodjournal.data.FoodUnit
import com.lbthomas.healthcoach.foodjournal.data.MealEntry
import com.lbthomas.healthcoach.foodjournal.data.NutrientType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

private data class FoodItemSavePlan(
    val portions: List<FoodPortionData>,
    val nutrientsByPortionId: Map<String, Map<String, Double>>,
    val defaultPortionId: String
)

class FoodJournalRepository(
    private val database: Database,
    private val driverFactory: DriverFactory? = null,
    private val sqlDriver: SqlDriver? = null
) {
    private val mealNutritionProjection = MealNutritionProjection(database)

    /**
     * Ensures all default measurement units and seed food items exist.
     * Can be invoked anytime to restore missing default records.
     */
    fun ensureDefaultFoods() {
        DefaultFoodData.ensureDefaultFoodData(database)
        if (driverFactory != null && sqlDriver != null) {
            val seedDriver = driverFactory.createFoodCatalogSeedDriver(
                driverFactory.getFoodCatalogSeedDatabasePath()
            )
            try {
                importFoodCatalogSeed(
                    database = database,
                    driver = sqlDriver,
                    seedDriver = seedDriver,
                    force = true
                )
                sqlDriver.notifyDatabaseQueriesChanged()
            } finally {
                seedDriver.close()
            }
        }
    }

    // ==========================================
    // Food Units
    // ==========================================

    fun observeAllFoodUnits(): Flow<List<FoodUnitData>> = database
        .foodUnitQueries
        .selectAll()
        .asFlow()
        .mapToList(Dispatchers.IO)
        .map { units -> units.map(FoodUnit::toData) }

    fun getFoodUnitById(id: String): FoodUnitData? =
        database.foodUnitQueries.selectById(id).executeAsOneOrNull()?.toData()

    fun observeNutrientTypes(): Flow<List<NutrientTypeData>> = database
        .nutrientTypeQueries
        .selectAll()
        .asFlow()
        .mapToList(Dispatchers.IO)
        .map { types -> types.map { type ->
            val unit = database.nutrientUnitQueries.selectById(type.defaultUnitId).executeAsOne()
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
        } }

    fun observeFoodCodeConflicts(): Flow<List<FoodCodeConflictData>> = database
        .foodCodeConflictQueries
        .selectAll()
        .asFlow()
        .mapToList(Dispatchers.IO)
        .map { conflicts -> conflicts.map(FoodCodeConflict::toData) }

    suspend fun loadAllFoodCodes(): List<FoodCodeData> = withContext(Dispatchers.IO) {
        database.foodCodeQueries.selectAll().executeAsList()
            .map { FoodCodeData(it.id, it.foodItemId, it.value_, it.updated_at) }
    }

    suspend fun loadFoodCodesForFoodItem(foodItemId: String): List<String> = withContext(Dispatchers.IO) {
        database.foodCodeQueries.selectByFoodItemId(foodItemId).executeAsList()
            .map { it.value_ }
    }

    fun observePortionLabelSuggestions(): Flow<List<String>> {
        DefaultNutrientData.ensureSeedData(database)
        return database.portionLabelQueries
            .selectAll()
            .asFlow()
            .mapToList(Dispatchers.IO)
            .map { labels -> labels.map { it.label } }
    }

    fun addFoodUnit(
        name: String,
        abbreviation: String? = null,
        isDefault: Boolean = false,
        id: String = generateUuid(),
        updatedAt: Long = currentEpochMillis()
    ): String {
        database.foodUnitQueries.insert(
            id = id,
            name = name.trim(),
            abbreviation = abbreviation?.trim(),
            isDefault = if (isDefault) 1L else 0L,
            updated_at = updatedAt
        )
        return id
    }

    fun updateFoodUnit(
        unit: FoodUnitData,
        updatedAt: Long = currentEpochMillis()
    ) {
        database.foodUnitQueries.update(
            name = unit.name.trim(),
            abbreviation = unit.abbreviation?.trim(),
            isDefault = if (unit.isDefault) 1L else 0L,
            updated_at = updatedAt,
            id = unit.id
        )
    }

    fun deleteFoodUnit(id: String) {
        database.foodUnitQueries.delete(id)
    }

    // ==========================================
    // Master Food Items
    // ==========================================

    fun observeFoodItemSummaries(): Flow<List<FoodItemSummary>> {
        val summaries = database.foodItemQueries
            .selectCatalogSummaries()
            .asFlow()
            .mapToList(Dispatchers.IO)
        val foodCodes = database.foodCodeQueries
            .selectAll()
            .asFlow()
            .mapToList(Dispatchers.IO)
            .map { rows -> rows.groupBy({ it.foodItemId }, { it.value_ }) }

        return combine(summaries, foodCodes) { rows, codesByFoodItemId ->
            rows.map { row ->
                FoodItemSummary(
                    id = row.id,
                    name = row.name,
                    brand = row.brand,
                    description = row.description,
                    defaultPortionId = row.defaultPortionId,
                    portionLabel = row.portionLabel,
                    portionQuantity = row.portionQuantity,
                    foodUnitName = row.foodUnitName,
                    caloriesPerUnit = row.caloriesPerUnit,
                    usageCount = row.usageCount,
                    lastUsedAt = row.lastUsedAt,
                    foodCodes = codesByFoodItemId[row.id].orEmpty()
                )
            }
        }
    }

    fun observeRecentFoodItemSummaries(limit: Long = 10): Flow<List<FoodItemSummary>> =
        observeFoodItemSummaries().map { summaries -> FoodItemSummarySearch.recent(summaries, limit) }

    fun observeFrequentFoodItemSummaries(limit: Long = 10): Flow<List<FoodItemSummary>> =
        observeFoodItemSummaries().map { summaries -> FoodItemSummarySearch.frequent(summaries, limit) }

    fun searchFoodItemSummariesWithRelevance(
        query: String,
        nowMillis: Long = currentEpochMillis()
    ): Flow<List<FoodItemSummarySearchResult>> = observeFoodItemSummaries()
        .map { summaries -> FoodItemSummarySearch.rank(summaries, query, nowMillis) }

    fun getFoodItemById(id: String): FoodItemData? =
        database.foodItemQueries.selectById(id).executeAsOneOrNull()?.let(::toFoodItemData)

    suspend fun loadFoodItemBySourceIdentity(sourceProvider: String, sourceItemId: String): FoodItemData? =
        withContext(Dispatchers.IO) {
            if (sourceProvider.isBlank() || sourceItemId.isBlank()) return@withContext null
            database.foodItemQueries.selectBySourceIdentity(sourceProvider, sourceItemId)
                .executeAsList()
                .singleOrNull()
                ?.let(::toFoodItemData)
        }

    suspend fun loadFoodItemDetails(id: String): FoodItemData? = withContext(Dispatchers.IO) {
        getFoodItemById(id)
    }

    fun addFoodItem(
        name: String,
        unitName: String,
        unitQuantity: Double?,
        caloriesPerUnit: Double,
        brand: String? = null,
        upc: String? = null,
        description: String? = null,
        id: String = generateUuid(),
        updatedAt: Long = currentEpochMillis(),
        foodCodes: List<String> = upc?.let(::listOf) ?: emptyList(),
        nutrients: Map<String, Double> = emptyMap(),
        portionLabel: String = unitName,
        foodUnitName: String? = null
    ): String {
        val item = FoodItemData(
            id = id,
            name = name,
            brand = brand,
            upc = upc,
            description = description,
            unitName = unitName,
            unitQuantity = unitQuantity,
            caloriesPerUnit = caloriesPerUnit,
            updatedAt = updatedAt,
            portionLabel = portionLabel,
            foodUnitName = foodUnitName ?: unitName.takeIf { unitQuantity != null },
            foodCodes = foodCodes,
            nutrients = nutrients
        )
        saveFoodItem(item, updatedAt)
        return id
    }

    fun addFoodItem(item: FoodItemData): String {
        val id = item.id.takeIf(String::isNotBlank) ?: generateUuid()
        saveFoodItem(item.copy(id = id), currentEpochMillis())
        return id
    }

    fun updateFoodItem(
        item: FoodItemData,
        updatedAt: Long = currentEpochMillis()
    ) {
        saveFoodItem(item, updatedAt)
    }

    fun resolveLegacyFoodCodeConflict(value: String, selectedFoodItemId: String) {
        val conflicts = database.foodCodeConflictQueries.selectByValue(value).executeAsList()
        require(conflicts.any { it.foodItemId == selectedFoodItemId }) {
            "The selected food does not own this legacy code conflict."
        }
        val existingCode = database.foodCodeQueries.selectByValue(value).executeAsOneOrNull()
        if (existingCode != null && existingCode.foodItemId != selectedFoodItemId) {
            throw DuplicateFoodCodeException(value)
        }

        val updatedAt = currentEpochMillis()
        database.transaction {
            if (existingCode == null) {
                database.foodCodeQueries.insert(
                    id = generateUuid(),
                    foodItemId = selectedFoodItemId,
                    value_ = value,
                    updated_at = updatedAt
                )
            }
            database.foodCodeConflictQueries.deleteByValue(value)
        }
    }

    fun getFoodPortions(foodItemId: String): List<FoodPortionData> {
        val portions = database.foodPortionQueries.selectByFoodItemId(foodItemId).executeAsList()
        return portions.map { portion ->
            val unit = portion.foodUnitId?.let { database.foodUnitQueries.selectById(it).executeAsOneOrNull() }
            val basisId = portion.basisPortionId ?: portion.id
            val scale = portion.multiplier ?: 1.0
            val nutrients = getFoodNutrients(basisId).map { nutrient ->
                nutrient.copy(foodPortionId = portion.id, value = nutrient.value * scale)
            }
            FoodPortionData(
                id = portion.id,
                foodItemId = portion.foodItemId,
                label = portion.label,
                quantity = portion.quantity,
                foodUnitId = portion.foodUnitId,
                basisPortionId = portion.basisPortionId,
                multiplier = portion.multiplier,
                updatedAt = portion.updated_at,
                foodUnitName = unit?.name,
                foodUnitAbbreviation = unit?.abbreviation,
                nutrients = nutrients
            )
        }
    }

    fun getFoodNutrients(foodPortionId: String): List<FoodNutrientData> =
        database.foodNutrientQueries.selectByFoodPortionId(foodPortionId).executeAsList().map { nutrient ->
            FoodNutrientData(
                id = nutrient.id,
                foodPortionId = nutrient.foodPortionId,
                nutrientTypeId = nutrient.nutrientTypeId,
                nutrientUnitId = nutrient.nutrientUnitId,
                value = nutrient.value_,
                provenanceId = nutrient.provenanceId,
                updatedAt = nutrient.updated_at,
                nutrientUnitAbbreviation = database.nutrientUnitQueries
                    .selectById(nutrient.nutrientUnitId).executeAsOne().abbreviation
            )
        }

    fun addFoodPortion(
        foodItemId: String,
        label: String,
        quantity: Double?,
        foodUnitId: String?,
        nutrients: Map<String, Double>,
        basisPortionId: String? = null,
        multiplier: Double? = null,
        id: String = generateUuid(),
        updatedAt: Long = currentEpochMillis()
    ): String {
        require(label.isNotBlank()) { "Portion label is required." }
        require((quantity == null) == (foodUnitId == null)) {
            "Portion quantity and measure unit must either both be present or both be absent."
        }
        if (quantity != null) {
            require(quantity.isFinite() && quantity > 0.0) { "Portion quantity must be positive." }
        }
        require(database.foodItemQueries.selectById(foodItemId).executeAsOneOrNull() != null) {
            "Food item does not exist."
        }
        if (foodUnitId != null) {
            require(database.foodUnitQueries.selectById(foodUnitId).executeAsOneOrNull() != null) {
                "Food unit does not exist."
            }
        }

        val nutrientValues = nutrients.toMap()
        require(nutrientValues.values.all { it.isFinite() && it >= 0.0 }) {
            "Nutrient values must be finite and non-negative."
        }
        DefaultNutrientData.ensureSeedData(database)
        val nutrientTypes = database.nutrientTypeQueries.selectAll().executeAsList().associateBy { it.id }
        require(nutrientValues.keys.all(nutrientTypes::containsKey)) { "Unknown nutrient type." }

        if (basisPortionId == null) {
            require(multiplier == null) { "A basis portion cannot have a multiplier." }
            require(nutrientValues.isNotEmpty()) { "A basis portion must have at least one nutrient amount." }
        } else {
            require(multiplier != null && multiplier.isFinite() && multiplier > 0.0) {
                "A derived portion requires a positive multiplier."
            }
            require(nutrientValues.isEmpty()) { "A derived portion cannot store nutrient amounts." }
            val basis = database.foodPortionQueries.selectById(basisPortionId).executeAsOneOrNull()
            require(basis != null && basis.foodItemId == foodItemId && basis.basisPortionId == null) {
                "A derived portion must point directly to a basis for the same food."
            }
            require(database.foodNutrientQueries.selectByFoodPortionId(basisPortionId)
                .executeAsList().isNotEmpty()
            ) { "The basis portion must have nutrient amounts." }
        }

        database.transaction {
            database.foodPortionQueries.insert(
                id = id,
                foodItemId = foodItemId,
                label = label.trim(),
                quantity = quantity,
                foodUnitId = foodUnitId,
                basisPortionId = basisPortionId,
                multiplier = multiplier,
                updated_at = updatedAt
            )
            nutrientValues.forEach { (typeId, value) ->
                database.foodNutrientQueries.insert(
                    id = "food-nutrient-$id-$typeId",
                    foodPortionId = id,
                    nutrientTypeId = typeId,
                    nutrientUnitId = nutrientTypes.getValue(typeId).defaultUnitId,
                    value_ = value,
                    provenanceId = DefaultNutrientData.USER_PROVENANCE_ID,
                    updated_at = updatedAt
                )
            }
        }
        return id
    }

    private fun saveFoodItem(item: FoodItemData, updatedAt: Long) {
        require(item.name.isNotBlank()) { "Food name is required." }
        require(item.caloriesPerUnit.isFinite() && item.caloriesPerUnit >= 0.0) { "Calories must not be negative." }

        val codes = (item.foodCodes.ifEmpty { listOfNotNull(item.upc) })
            .map(String::trim)
            .filter(String::isNotEmpty)
            .distinct()
        DefaultNutrientData.ensureSeedData(database)
        val typesById = database.nutrientTypeQueries.selectAll().executeAsList().associateBy { it.id }

        val existingFood = database.foodItemQueries.selectById(item.id).executeAsOneOrNull()
        val existingPortions = database.foodPortionQueries.selectByFoodItemId(item.id).executeAsList()
        val savePlan = buildFoodItemSavePlan(item, existingPortions, typesById, updatedAt)

        validateFoodCodeOwnership(item.id, codes)

        persistFoodItem(item, codes, existingFood, existingPortions, typesById, savePlan, updatedAt)
    }

    private fun persistFoodItem(
        item: FoodItemData,
        codes: List<String>,
        existingFood: FoodItem?,
        existingPortions: List<FoodPortion>,
        typesById: Map<String, NutrientType>,
        savePlan: FoodItemSavePlan,
        updatedAt: Long
    ) {
        val cleanedName = item.name.trim()
        val cleanedBrand = item.brand?.trim()?.takeIf(String::isNotEmpty)
        val cleanedDescription = item.description?.trim()?.takeIf(String::isNotEmpty)
        val sourceProvider = item.sourceProvider ?: existingFood?.sourceProvider
            ?: existingFood?.sourceFdcId?.let { "usda" }
        val sourceItemId = item.sourceItemId ?: existingFood?.sourceItemId ?: existingFood?.sourceFdcId
        val sourceFdcId = sourceItemId.takeIf { sourceProvider == "usda" }

        database.transaction {
            if (existingFood == null) {
                database.foodItemQueries.insertWithIdentity(
                    id = item.id,
                    name = cleanedName,
                    brand = cleanedBrand,
                    description = cleanedDescription,
                    sourceFdcId = sourceFdcId,
                    sourceProvider = sourceProvider,
                    sourceItemId = sourceItemId,
                    defaultPortionId = null,
                    updated_at = updatedAt
                )
            }

            val isNewBuiltInFood = item.id.startsWith("food-sr-legacy-") && existingFood == null
            savePlan.portions.filter { it.basisPortionId == null }
                .plus(savePlan.portions.filter { it.basisPortionId != null })
                .forEach { portion ->
                    saveFoodPortion(
                        foodItemId = item.id,
                        portion = portion,
                        nutrientValues = savePlan.nutrientsByPortionId.getValue(portion.id),
                        typesById = typesById,
                        isNewBuiltInFood = isNewBuiltInFood,
                        updatedAt = updatedAt
                    )
                }

            deleteRemovedFoodPortions(
                existingPortions = existingPortions,
                desiredPortionIds = savePlan.portions.mapTo(mutableSetOf()) { it.id },
                shouldDeleteMissing = item.portions.isNotEmpty()
            )
            synchronizeFoodCodes(item.id, codes, updatedAt)

            database.foodItemQueries.updateWithIdentity(
                name = cleanedName,
                brand = cleanedBrand,
                description = cleanedDescription,
                sourceFdcId = sourceFdcId,
                sourceProvider = sourceProvider,
                sourceItemId = sourceItemId,
                defaultPortionId = savePlan.defaultPortionId,
                updated_at = updatedAt,
                id = item.id
            )
        }
    }

    private fun saveFoodPortion(
        foodItemId: String,
        portion: FoodPortionData,
        nutrientValues: Map<String, Double>,
        typesById: Map<String, NutrientType>,
        isNewBuiltInFood: Boolean,
        updatedAt: Long
    ) {
        val existing = database.foodPortionQueries.selectById(portion.id).executeAsOneOrNull()
        require(existing == null || existing.foodItemId == foodItemId) {
            "Food portion belongs to another food item."
        }
        val unitId = resolveFoodUnitId(portion, updatedAt)
        if (existing == null) {
            database.foodPortionQueries.insert(
                id = portion.id,
                foodItemId = foodItemId,
                label = portion.label.trim(),
                quantity = portion.quantity,
                foodUnitId = unitId,
                basisPortionId = portion.basisPortionId,
                multiplier = portion.multiplier,
                updated_at = updatedAt
            )
        } else {
            database.foodPortionQueries.update(
                foodItemId = foodItemId,
                label = portion.label.trim(),
                quantity = portion.quantity,
                foodUnitId = unitId,
                basisPortionId = portion.basisPortionId,
                multiplier = portion.multiplier,
                updated_at = updatedAt,
                id = portion.id
            )
        }
        synchronizeFoodNutrients(portion, nutrientValues, typesById, isNewBuiltInFood, updatedAt)
    }

    private fun resolveFoodUnitId(portion: FoodPortionData, updatedAt: Long): String? {
        if (portion.quantity == null) return null
        val unitName = portion.foodUnitName?.trim()?.takeIf(String::isNotEmpty) ?: return portion.foodUnitId
        return database.foodUnitQueries.selectByName(unitName).executeAsOneOrNull()?.id
            ?: portion.foodUnitId?.takeIf { id ->
                database.foodUnitQueries.selectById(id).executeAsOneOrNull()?.name == unitName
            }
            ?: addFoodUnit(name = unitName, updatedAt = updatedAt)
    }

    private fun synchronizeFoodNutrients(
        portion: FoodPortionData,
        nutrientValues: Map<String, Double>,
        typesById: Map<String, NutrientType>,
        isNewBuiltInFood: Boolean,
        updatedAt: Long
    ) {
        val existingNutrients = database.foodNutrientQueries.selectByFoodPortionId(portion.id)
            .executeAsList().associateBy { it.nutrientTypeId }
        existingNutrients.values.filterNot { it.nutrientTypeId in nutrientValues }
            .forEach { database.foodNutrientQueries.delete(it.id) }
        nutrientValues.forEach { (typeId, value) ->
            val existing = existingNutrients[typeId]
            if (existing == null) {
                database.foodNutrientQueries.insert(
                    id = "food-nutrient-${portion.id}-${typeId}",
                    foodPortionId = portion.id,
                    nutrientTypeId = typeId,
                    nutrientUnitId = typesById.getValue(typeId).defaultUnitId,
                    value_ = value,
                    provenanceId = if (isNewBuiltInFood) {
                        DefaultNutrientData.BUILT_IN_PROVENANCE_ID
                    } else {
                        portion.nutrients.firstOrNull { it.nutrientTypeId == typeId }?.provenanceId
                            ?: DefaultNutrientData.USER_PROVENANCE_ID
                    },
                    updated_at = updatedAt
                )
            } else if (existing.value_ != value) {
                database.foodNutrientQueries.update(
                    foodPortionId = portion.id,
                    nutrientTypeId = typeId,
                    nutrientUnitId = typesById.getValue(typeId).defaultUnitId,
                    value_ = value,
                    provenanceId = DefaultNutrientData.USER_PROVENANCE_ID,
                    updated_at = updatedAt,
                    id = existing.id
                )
            }
        }
    }

    private fun deleteRemovedFoodPortions(
        existingPortions: List<FoodPortion>,
        desiredPortionIds: Set<String>,
        shouldDeleteMissing: Boolean
    ) {
        if (!shouldDeleteMissing) return
        val removed = existingPortions.filterNot { it.id in desiredPortionIds }
        removed.forEach { portion ->
            val retainedChildren = database.foodPortionQueries.selectByBasisPortionId(portion.id)
                .executeAsList().filter { it.id in desiredPortionIds }
            require(retainedChildren.isEmpty()) {
                "A portion used as the basis for another portion cannot be deleted."
            }
        }
        removed.filter { it.basisPortionId != null }
            .plus(removed.filter { it.basisPortionId == null })
            .forEach { portion ->
                database.foodNutrientQueries.deleteByFoodPortionId(portion.id)
                database.foodPortionQueries.delete(portion.id)
            }
    }

    private fun synchronizeFoodCodes(foodItemId: String, codes: List<String>, updatedAt: Long) {
        val previousCodes = database.foodCodeQueries.selectByFoodItemId(foodItemId).executeAsList()
            .associateBy { it.value_ }
        previousCodes.values.filterNot { it.value_ in codes }
            .forEach { database.foodCodeQueries.delete(it.id) }
        codes.filterNot(previousCodes::containsKey).forEach { value ->
            database.foodCodeQueries.insert(
                id = generateUuid(),
                foodItemId = foodItemId,
                value_ = value,
                updated_at = updatedAt
            )
        }
    }

    private fun validateFoodCodeOwnership(foodItemId: String, codes: List<String>) {
        codes.forEach { value ->
            val owner = database.foodCodeQueries.selectByValue(value).executeAsOneOrNull()
            if (owner != null && owner.foodItemId != foodItemId) throw DuplicateFoodCodeException(value)
        }
    }

    private fun buildFoodItemSavePlan(
        item: FoodItemData,
        existingPortions: List<FoodPortion>,
        typesById: Map<String, NutrientType>,
        updatedAt: Long
    ): FoodItemSavePlan {
        val sourcePortions = item.portions.ifEmpty {
            listOf(createDefaultFoodPortion(item, existingPortions, typesById, updatedAt))
        }
        val sourcePortionsById = sourcePortions.associateBy { it.id }
        require(sourcePortions.size == sourcePortionsById.size && sourcePortions.all { it.id.isNotBlank() }) {
            "Food portion IDs must be unique and non-empty."
        }

        val defaultPortionId = item.defaultPortionId?.takeIf(sourcePortionsById::containsKey)
            ?: sourcePortions.firstOrNull { it.basisPortionId == null }?.id
            ?: sourcePortions.firstOrNull()?.id
            ?: error("A food must have at least one portion.")
        val portions = sourcePortions.map { portion ->
            if (portion.id == defaultPortionId) {
                portion.copy(
                    label = item.portionLabel,
                    quantity = item.unitQuantity,
                    foodUnitId = item.foodUnitName?.takeIf(String::isNotBlank)?.let { portion.foodUnitId },
                    foodUnitName = item.foodUnitName
                )
            } else {
                portion
            }
        }
        val nutrientsByPortionId = buildFoodPortionNutrientValues(item, portions, defaultPortionId, typesById)
        validateDerivedFoodPortions(portions, nutrientsByPortionId)

        return FoodItemSavePlan(portions, nutrientsByPortionId, defaultPortionId)
    }

    private fun createDefaultFoodPortion(
        item: FoodItemData,
        existingPortions: List<FoodPortion>,
        typesById: Map<String, NutrientType>,
        updatedAt: Long
    ): FoodPortionData {
        val portionId = item.defaultPortionId
            ?: existingPortions.firstOrNull { it.basisPortionId == null }?.id
            ?: "food-portion-default-${item.id}"
        val nutrientValues = item.nutrients.toMutableMap().apply {
            put(DefaultNutrientData.ENERGY_TYPE_ID, item.caloriesPerUnit)
        }
        return FoodPortionData(
            id = portionId,
            foodItemId = item.id,
            label = item.portionLabel,
            quantity = item.unitQuantity,
            foodUnitId = null,
            basisPortionId = null,
            multiplier = null,
            updatedAt = updatedAt,
            foodUnitName = item.foodUnitName,
            nutrients = nutrientValues.map { (typeId, value) ->
                FoodNutrientData(
                    id = "",
                    foodPortionId = portionId,
                    nutrientTypeId = typeId,
                    nutrientUnitId = typesById[typeId]?.defaultUnitId.orEmpty(),
                    value = value,
                    provenanceId = DefaultNutrientData.USER_PROVENANCE_ID,
                    updatedAt = updatedAt
                )
            }
        )
    }

    private fun buildFoodPortionNutrientValues(
        item: FoodItemData,
        portions: List<FoodPortionData>,
        defaultPortionId: String,
        typesById: Map<String, NutrientType>
    ): Map<String, Map<String, Double>> = portions.associate { portion ->
        val nutrientValues = if (portion.basisPortionId == null) {
            portion.nutrients.associate { it.nutrientTypeId to it.value }.toMutableMap().apply {
                if (portion.id == defaultPortionId) {
                    putAll(item.nutrients)
                    put(DefaultNutrientData.ENERGY_TYPE_ID, item.caloriesPerUnit)
                }
            }
        } else {
            emptyMap()
        }
        validateFoodPortion(portion, nutrientValues, typesById)
        portion.id to nutrientValues
    }

    private fun validateFoodPortion(
        portion: FoodPortionData,
        nutrientValues: Map<String, Double>,
        typesById: Map<String, NutrientType>
    ) {
        require(portion.label.isNotBlank()) { "Food portion label is required." }
        val hasMeasureUnit = portion.foodUnitId != null || !portion.foodUnitName.isNullOrBlank()
        require((portion.quantity == null) == !hasMeasureUnit) {
            "Portion quantity and measure unit must either both be present or both be absent."
        }
        if (portion.quantity != null) {
            require(portion.quantity.isFinite() && portion.quantity > 0.0) {
                "Portion quantity must be positive."
            }
        }
        require(nutrientValues.isNotEmpty() || portion.basisPortionId != null) {
            "A basis portion must have at least one nutrient amount."
        }
        require(nutrientValues.values.all { it.isFinite() && it >= 0.0 }) {
            "Nutrient values must be finite and non-negative."
        }
        require(nutrientValues.keys.all(typesById::containsKey)) { "Unknown nutrient type." }
    }

    private fun validateDerivedFoodPortions(
        portions: List<FoodPortionData>,
        nutrientsByPortionId: Map<String, Map<String, Double>>
    ) {
        val portionsById = portions.associateBy { it.id }
        portions.filter { it.basisPortionId != null }.forEach { portion ->
            require(portion.multiplier != null && portion.multiplier.isFinite() && portion.multiplier > 0.0) {
                "A derived portion requires a positive multiplier."
            }
            val basis = portionsById[portion.basisPortionId]
            require(
                basis != null && basis.basisPortionId == null &&
                    nutrientsByPortionId[portion.basisPortionId].orEmpty().isNotEmpty()
            ) {
                "A derived portion must point directly to a nutrient-bearing basis for the same food."
            }
        }
    }

    private fun toFoodItemData(item: FoodItem): FoodItemData {
        val portions = getFoodPortions(item.id)
        val defaultPortion = portions.firstOrNull { it.id == item.defaultPortionId }
            ?: portions.firstOrNull { it.basisPortionId == null }
        val codes = database.foodCodeQueries.selectByFoodItemId(item.id).executeAsList().map { it.value_ }
        val nutrients = defaultPortion?.nutrients.orEmpty().associate { it.nutrientTypeId to it.value }
        val conflicts = database.foodCodeConflictQueries.selectByFoodItemId(item.id)
            .executeAsList()
            .map { it.value_ }

        return FoodItemData(
            id = item.id,
            name = item.name,
            brand = item.brand,
            upc = codes.firstOrNull(),
            description = item.description,
            unitName = defaultPortion?.label ?: "serving",
            unitQuantity = defaultPortion?.quantity,
            caloriesPerUnit = nutrients[DefaultNutrientData.ENERGY_TYPE_ID] ?: 0.0,
            updatedAt = item.updated_at,
            defaultPortionId = defaultPortion?.id ?: item.defaultPortionId,
            portionLabel = defaultPortion?.label ?: "serving",
            foodUnitName = defaultPortion?.foodUnitName,
            foodCodes = codes,
            nutrients = nutrients,
            legacyCodeConflicts = conflicts,
            portions = portions,
            lastUsedPortionId = database.mealEntryQueries
                .selectLastUsedFoodPortionId(item.id)
                .executeAsOneOrNull(),
            sourceProvider = item.sourceProvider ?: item.sourceFdcId?.let { "usda" },
            sourceItemId = item.sourceItemId ?: item.sourceFdcId
        )
    }

    fun deleteFoodItem(id: String) {
        database.transaction {
            val portions = database.foodPortionQueries.selectByFoodItemId(id).executeAsList()
            portions.forEach { portion ->
                database.foodNutrientQueries.deleteByFoodPortionId(portion.id)
            }
            portions.filter { it.basisPortionId != null }.forEach { portion ->
                database.foodPortionQueries.delete(portion.id)
            }
            portions.filter { it.basisPortionId == null }.forEach { portion ->
                database.foodPortionQueries.delete(portion.id)
            }
            database.foodCodeQueries.deleteByFoodItemId(id)
            database.foodCodeConflictQueries.selectByFoodItemId(id).executeAsList().forEach { conflict ->
                database.foodCodeConflictQueries.delete(conflict.id)
            }
            database.foodItemQueries.delete(id)
        }
    }

    // ==========================================
    // Meal Entries
    // ==========================================

    fun observeAllMealEntries(): Flow<List<MealEntryData>> = observeMealEntries(
        database.mealEntryQueries.selectAll().asFlow().mapToList(Dispatchers.IO)
    )

    fun observeMealEntriesByDate(date: LocalDate): Flow<List<MealEntryData>> = observeMealEntries(
        database.mealEntryQueries.selectByDate(date.toString()).asFlow().mapToList(Dispatchers.IO)
    )

    fun observeMealEntriesByDateRange(startDate: LocalDate, endDate: LocalDate): Flow<List<MealEntryData>> =
        observeMealEntries(
            database.mealEntryQueries.selectByDateRange(startDate.toString(), endDate.toString())
                .asFlow().mapToList(Dispatchers.IO)
        )

    fun observeDailyCalorieTotals(): Flow<Map<LocalDate, Double>> = database
        .mealEntryQueries
        .selectDailyCalorieTotals()
        .asFlow()
        .mapToList(Dispatchers.IO)
        .map { rows ->
            rows.associate { row ->
                LocalDate.parse(row.date) to (row.totalCalories )
            }
        }

    fun observeDailyCalorieTotalByDate(date: LocalDate): Flow<Double> = database
        .mealEntryQueries
        .selectDailyCalorieTotalByDate(date.toString())
        .asFlow()
        .mapToOneOrNull(Dispatchers.IO)
        .map { it?.totalCalories ?: 0.0 }

    fun observeDailyNutrientTotals(): Flow<Map<LocalDate, Map<String, Double>>> = observeAllMealEntries()
        .map { entries ->
            entries.groupBy { it.date }.mapValues { (_, dateEntries) ->
                dateEntries.flatMap { it.nutrients }
                    .groupBy { it.nutrientTypeId }
                    .mapValues { (_, nutrients) -> nutrients.sumOf { it.consumedValue } }
            }
                .filterValues { it.isNotEmpty() }
        }

    fun observeDailyMealSummary(date: LocalDate): Flow<DailyMealSummaryData> =
        observeMealEntriesByDate(date).map { entries ->
            val groups = MealTime.entries.sortedBy { it.order }.map { mealTime ->
                val mealEntries = entries.filter { it.mealTime == mealTime }
                MealTimeGroupData(
                    mealTime = mealTime,
                    entries = mealEntries,
                    subtotalCalories = mealEntries.sumOf { it.totalCalories }
                )
            }
            DailyMealSummaryData(
                date = date,
                totalCalories = entries.sumOf { it.totalCalories },
                mealGroups = groups,
                nutrientTotals = entries.flatMap { it.nutrients }
                    .groupBy { it.nutrientTypeId }
                    .mapValues { (_, nutrients) -> nutrients.sumOf { it.consumedValue } }
            )
        }

    private fun observeMealEntries(entries: Flow<List<MealEntry>>): Flow<List<MealEntryData>> = combine(
        entries,
        mealNutritionProjection.observeSources()
    ) { mealEntries, sources ->
        mealEntries.map { entry ->
            entry.toData(mealNutritionProjection.project(entry, sources))
        }
    }

    fun addMealEntry(entry: MealEntryData, updatedAt: Long = currentEpochMillis()): String {
        DefaultNutrientData.ensureSeedData(database)
        val id = entry.id.ifBlank { generateUuid() }
        val savedEntry = entry.copy(id = id, updatedAt = updatedAt)
        database.transaction {
            val snapshot = materializeMealSnapshot(savedEntry, existing = null, updatedAt = updatedAt)
            insertMealEntrySnapshot(snapshot, updatedAt)
        }
        return id
    }

    fun replaceMealEntry(
        existingMealEntryId: String,
        replacement: MealEntryData,
        updatedAt: Long = currentEpochMillis()
    ): String? {
        DefaultNutrientData.ensureSeedData(database)
        require(existingMealEntryId.isNotBlank()) { "Meal entry ID is required." }
        val newId = generateUuid()
        var replacedId: String? = null
        database.transaction {
            if (database.mealEntryQueries.selectById(existingMealEntryId).executeAsOneOrNull() == null) {
                return@transaction
            }
            val savedEntry = replacement.copy(id = newId, updatedAt = updatedAt)
            val snapshot = materializeMealSnapshot(savedEntry, existing = null, updatedAt = updatedAt)
            database.mealEntryQueries.delete(existingMealEntryId)
            insertMealEntrySnapshot(snapshot, updatedAt)
            replacedId = newId
        }
        return replacedId
    }

    fun prepareMealReplacement(
        existingMealEntry: MealEntryData,
        updatedFoodItem: FoodItemData
    ): MealEntryData? {
        val replacement = refreshedMealEntry(existingMealEntry, updatedFoodItem) ?: return null
        val selectedPortion = getFoodPortions(updatedFoodItem.id)
            .firstOrNull { it.id == replacement.foodPortionId }
            ?: return null
        val energy = selectedPortion.nutrients.firstOrNull {
            it.nutrientTypeId == DefaultNutrientData.ENERGY_TYPE_ID
        } ?: return null
        val energyType = database.nutrientTypeQueries.selectById(energy.nutrientTypeId).executeAsOneOrNull()
            ?: return null
        val calories = try {
            convertNutrientValue(energy.value, energy.nutrientUnitId, energyType.defaultUnitId) *
                replacement.portionMultiplier
        } catch (_: IllegalArgumentException) {
            return null
        }
        val totalCaloriesSnapshot = roundCaloriesUp(calories)
        if (!totalCaloriesSnapshot.isFinite() || totalCaloriesSnapshot < 0.0) return null
        return replacement.copy(totalCaloriesSnapshot = totalCaloriesSnapshot)
    }

    private fun insertMealEntrySnapshot(snapshot: MealEntryData, updatedAt: Long) {
        database.mealEntryQueries.insert(
            id = snapshot.id,
            date = snapshot.date.toString(),
            mealTime = snapshot.mealTime.name,
            foodId = snapshot.foodId,
            foodPortionId = snapshot.foodPortionId,
            foodName = snapshot.foodName.trim(),
            foodDescription = snapshot.foodDescription?.trim()?.takeIf(String::isNotEmpty),
            brand = snapshot.brand?.trim()?.takeIf(String::isNotEmpty),
            portionLabelSnapshot = snapshot.portionLabelSnapshot,
            portionQuantitySnapshot = snapshot.portionQuantitySnapshot,
            portionMeasureUnitIdSnapshot = snapshot.portionMeasureUnitIdSnapshot,
            portionMeasureUnitNameSnapshot = snapshot.portionMeasureUnitNameSnapshot,
            portionMeasureUnitAbbreviationSnapshot = snapshot.portionMeasureUnitAbbreviationSnapshot,
            portionMultiplier = snapshot.portionMultiplier,
            totalCaloriesSnapshot = snapshot.totalCaloriesSnapshot,
            updated_at = updatedAt
        )
    }

    fun addMealEntry(
        date: LocalDate,
        mealTime: MealTime,
        foodName: String,
        unitName: String,
        unitQuantity: Double,
        caloriesPerUnit: Double,
        portionMultiplier: Double,
        totalCalories: Double = portionMultiplier * caloriesPerUnit,
        foodId: String? = null,
        foodDescription: String? = null,
        brand: String? = null,
        id: String = generateUuid(),
        updatedAt: Long = currentEpochMillis()
    ): String {
        return addMealEntry(
            MealEntryData(
                id = id,
                date = date,
                mealTime = mealTime,
                foodId = foodId,
                foodName = foodName.trim(),
                foodDescription = foodDescription,
                brand = brand,
                portionLabelSnapshot = unitName.trim(),
                portionQuantitySnapshot = unitQuantity,
                portionMultiplier = portionMultiplier,
                totalCaloriesSnapshot = roundCaloriesUp(totalCalories),
                updatedAt = updatedAt,
            ),
            updatedAt
        )
    }

    fun updateMealEntry(
        entry: MealEntryData,
        updatedAt: Long = currentEpochMillis()
    ) {
        DefaultNutrientData.ensureSeedData(database)
        require(entry.id.isNotBlank()) { "Meal entry ID is required." }
        require(entry.portionMultiplier.isFinite() && entry.portionMultiplier > 0.0) {
            "Meal portion amount must be positive."
        }
        database.transaction {
            val oldRow = database.mealEntryQueries.selectById(entry.id).executeAsOneOrNull()
                ?: return@transaction
            val oldEntry = oldRow.toData()
            val snapshot = materializeMealSnapshot(entry, oldEntry, updatedAt)
            database.mealEntryQueries.update(
                date = snapshot.date.toString(),
                mealTime = snapshot.mealTime.name,
                foodId = snapshot.foodId,
                foodPortionId = snapshot.foodPortionId,
                foodName = snapshot.foodName.trim(),
                foodDescription = snapshot.foodDescription?.trim()?.takeIf(String::isNotEmpty),
                brand = snapshot.brand?.trim()?.takeIf(String::isNotEmpty),
                portionLabelSnapshot = snapshot.portionLabelSnapshot,
                portionQuantitySnapshot = snapshot.portionQuantitySnapshot,
                portionMeasureUnitIdSnapshot = snapshot.portionMeasureUnitIdSnapshot,
                portionMeasureUnitNameSnapshot = snapshot.portionMeasureUnitNameSnapshot,
                portionMeasureUnitAbbreviationSnapshot = snapshot.portionMeasureUnitAbbreviationSnapshot,
                portionMultiplier = snapshot.portionMultiplier,
                totalCaloriesSnapshot = snapshot.totalCaloriesSnapshot,
                updated_at = updatedAt,
                id = entry.id
            )
        }
    }

    private fun materializeMealSnapshot(
        entry: MealEntryData,
        existing: MealEntryData?,
        updatedAt: Long
    ): MealEntryData {
        require(entry.foodName.isNotBlank()) { "Meal food name is required." }
        require(entry.portionLabelSnapshot.isNotBlank()) { "Meal portion label is required." }
        require(entry.portionQuantitySnapshot.isFinite() && entry.portionQuantitySnapshot > 0.0) {
            "Meal portion quantity must be positive."
        }
        require(entry.portionMultiplier.isFinite() && entry.portionMultiplier > 0.0) {
            "Meal portion amount must be positive."
        }
        require(entry.totalCaloriesSnapshot.isFinite() && entry.totalCaloriesSnapshot >= 0.0) {
            "Meal calories must be finite and non-negative."
        }

        val samePortion = existing != null && existing.foodId == entry.foodId &&
            existing.foodPortionId == entry.foodPortionId
        if (samePortion) {
            val current = requireNotNull(existing)
            val scale = entry.portionMultiplier / current.portionMultiplier
            return entry.copy(
                foodName = current.foodName,
                foodDescription = current.foodDescription,
                brand = current.brand,
                portionLabelSnapshot = current.portionLabelSnapshot,
                portionQuantitySnapshot = current.portionQuantitySnapshot,
                portionMeasureUnitIdSnapshot = current.portionMeasureUnitIdSnapshot,
                portionMeasureUnitNameSnapshot = current.portionMeasureUnitNameSnapshot,
                portionMeasureUnitAbbreviationSnapshot = current.portionMeasureUnitAbbreviationSnapshot,
                totalCaloriesSnapshot = roundCaloriesUp(current.totalCaloriesSnapshot * scale),
                nutrients = emptyList(),
                updatedAt = updatedAt
            )
        }

        val portionId = entry.foodPortionId ?: return entry.copy(
            totalCaloriesSnapshot = roundCaloriesUp(entry.totalCaloriesSnapshot),
            nutrients = emptyList(),
            updatedAt = updatedAt
        )
        val foodId = requireNotNull(entry.foodId) { "A selected food portion requires a food item." }
        val portion = getFoodPortions(foodId).firstOrNull { it.id == portionId }
            ?: throw IllegalArgumentException("Selected food portion does not belong to the food item.")
        val energy = portion.nutrients.firstOrNull {
            it.nutrientTypeId == DefaultNutrientData.ENERGY_TYPE_ID
        } ?: throw IllegalArgumentException("Selected food portion must include an energy amount.")
        val energyType = database.nutrientTypeQueries.selectById(energy.nutrientTypeId).executeAsOne()
        val normalizedCalories = convertNutrientValue(
            value = energy.value,
            fromUnitId = energy.nutrientUnitId,
            toUnitId = energyType.defaultUnitId
        )
        val totalCaloriesSnapshot = roundCaloriesUp(normalizedCalories * entry.portionMultiplier)
        require(totalCaloriesSnapshot.isFinite() && totalCaloriesSnapshot >= 0.0) {
            "Selected food portion must include an energy amount."
        }
        return entry.copy(
            portionLabelSnapshot = portion.label,
            portionQuantitySnapshot = portion.quantity ?: 1.0,
            portionMeasureUnitIdSnapshot = portion.foodUnitId,
            portionMeasureUnitNameSnapshot = portion.foodUnitName,
            portionMeasureUnitAbbreviationSnapshot = portion.foodUnitAbbreviation,
            totalCaloriesSnapshot = totalCaloriesSnapshot,
            nutrients = emptyList(),
            updatedAt = updatedAt
        )
    }

    private fun convertNutrientValue(value: Double, fromUnitId: String, toUnitId: String): Double {
        if (fromUnitId == toUnitId) return value
        val fromCode = database.nutrientUnitQueries.selectById(fromUnitId).executeAsOne().code
        val toCode = database.nutrientUnitQueries.selectById(toUnitId).executeAsOne().code
        return convertNutrientValueByCode(value, fromCode, toCode)
    }

    fun deleteMealEntry(id: String) {
        database.mealEntryQueries.delete(id)
    }

}

// ==========================================
// Extension Mappers
// ==========================================

private fun FoodUnit.toData(): FoodUnitData =
    FoodUnitData(
        id = id,
        name = name,
        abbreviation = abbreviation,
        isDefault = isDefault != 0L,
        updatedAt = updated_at
    )

private fun FoodCodeConflict.toData(): FoodCodeConflictData =
    FoodCodeConflictData(
        id = id,
        foodItemId = foodItemId,
        value = value_,
        updatedAt = updated_at
    )

private fun MealEntry.toData(nutrients: List<NutrientValueData> = emptyList()): MealEntryData =
    MealEntryData(
        id = id,
        date = LocalDate.parse(date),
        mealTime = MealTime.fromName(mealTime),
        foodId = foodId,
        foodPortionId = foodPortionId,
        foodName = foodName,
        foodDescription = foodDescription,
        brand = brand,
        portionLabelSnapshot = portionLabelSnapshot,
        portionQuantitySnapshot = portionQuantitySnapshot,
        portionMeasureUnitIdSnapshot = portionMeasureUnitIdSnapshot,
        portionMeasureUnitNameSnapshot = portionMeasureUnitNameSnapshot,
        portionMeasureUnitAbbreviationSnapshot = portionMeasureUnitAbbreviationSnapshot,
        portionMultiplier = portionMultiplier,
        updatedAt = updated_at,
        totalCaloriesSnapshot = totalCaloriesSnapshot,
        nutrients = nutrients
    )
