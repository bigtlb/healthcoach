package com.lbthomas.healthcoach.features.foodjournal

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.lbthomas.healthcoach.Database
import com.lbthomas.healthcoach.core.database.DriverFactory
import com.lbthomas.healthcoach.core.database.bundledFoodCatalogCounts
import com.lbthomas.healthcoach.core.database.notifyDatabaseQueriesChanged
import com.lbthomas.healthcoach.core.enums.MealTime
import com.lbthomas.healthcoach.features.foodjournal.data.DailyMealSummaryData
import com.lbthomas.healthcoach.features.foodjournal.data.DefaultNutrientData
import com.lbthomas.healthcoach.features.foodjournal.data.DuplicateFoodCodeException
import com.lbthomas.healthcoach.features.foodjournal.data.FoodItemData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodJournalRepository
import com.lbthomas.healthcoach.features.foodjournal.data.FoodNutrientData
import com.lbthomas.healthcoach.features.foodjournal.data.FoodPortionData
import com.lbthomas.healthcoach.features.foodjournal.data.MealEntryData
import com.lbthomas.healthcoach.features.foodjournal.data.NutrientValueData
import com.lbthomas.healthcoach.features.foodjournal.data.findUniqueFoodItemByExactCode
import com.lbthomas.healthcoach.features.foodjournal.data.hasSameSavedMealValues
import com.lbthomas.healthcoach.features.foodjournal.data.refreshedMealEntry
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import java.nio.file.Files
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FoodJournalRepositoryTest {

    private lateinit var database: Database
    private lateinit var repository: FoodJournalRepository
    private lateinit var driver: JdbcSqliteDriver
    private lateinit var driverFactory: DriverFactory

    @BeforeTest
    fun setup() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.create(driver)
        database = Database(driver)
        driverFactory = DriverFactory(Files.createTempDirectory("food-journal-repository-test").toString())
        repository = FoodJournalRepository(database, driverFactory, driver)
    }

    @Test
    fun foodItemSourceIdentityAndNutrientProvenancePersist() = runBlocking {
        val foodId = repository.addFoodItem(
            FoodItemData(
                id = "online-food-1",
                name = "Online food",
                unitName = "serving",
                caloriesPerUnit = 100.0,
                updatedAt = 1000L,
                defaultPortionId = "online-food-portion-1",
                portionLabel = "100 g",
                foodUnitName = "g",
                unitQuantity = 100.0,
                nutrients = mapOf("nutrient-protein" to 2.0),
                portions = listOf(
                    FoodPortionData(
                        id = "online-food-portion-1",
                        foodItemId = "online-food-1",
                        label = "100 g",
                        quantity = 100.0,
                        foodUnitId = null,
                        basisPortionId = null,
                        multiplier = null,
                        updatedAt = 1000L,
                        foodUnitName = "g",
                        nutrients = listOf(
                            FoodNutrientData(
                                id = "imported-protein",
                                foodPortionId = "online-food-portion-1",
                                nutrientTypeId = "nutrient-protein",
                                nutrientUnitId = "nutrient-unit-g",
                                value = 2.0,
                                provenanceId = "provenance-open-food-facts",
                                updatedAt = 1000L
                            )
                        )
                    )
                ),
                sourceProvider = "openfoodfacts",
                sourceItemId = "off-123"
            )
        )

        val loaded = repository.getFoodItemById(foodId)

        assertEquals("openfoodfacts", loaded?.sourceProvider)
        assertEquals("off-123", loaded?.sourceItemId)
        assertEquals(
            "provenance-open-food-facts",
            loaded?.portions?.single()?.nutrients?.single { it.nutrientTypeId == "nutrient-protein" }?.provenanceId
        )
        assertEquals(foodId, repository.loadFoodItemBySourceIdentity("openfoodfacts", "off-123")?.id)
        assertNull(repository.loadFoodItemBySourceIdentity("openfoodfacts", "missing"))
    }

    @Test
    fun testFoodUnitCrud() = runBlocking {
        val unitId = repository.addFoodUnit(
            name = "Cup",
            abbreviation = "c",
            isDefault = true
        )

        val units = repository.observeAllFoodUnits().first()
        assertEquals(1, units.size)
        assertEquals("Cup", units[0].name)
        assertEquals("c", units[0].abbreviation)
        assertTrue(units[0].isDefault)

        repository.updateFoodUnit(units[0].copy(name = "Large Cup"))
        val updatedUnits = repository.observeAllFoodUnits().first()
        assertEquals("Large Cup", updatedUnits[0].name)

        repository.deleteFoodUnit(unitId)
        val emptyUnits = repository.observeAllFoodUnits().first()
        assertEquals(0, emptyUnits.size)
    }

    @Test
    fun testFoodUnitsAndPortionLabelsSortCaseInsensitively() = runBlocking {
        listOf("banana", "Apple", "apple", "Cup", "grams").forEach { name ->
            repository.addFoodUnit(name)
        }
        listOf("banana", "Wheat", "wheat").forEachIndexed { index, label ->
            database.portionLabelQueries.insert("test-portion-label-$index", label)
        }

        val unitNames = repository.observeAllFoodUnits().first().map { it.name }
        val portionLabels = repository.observePortionLabelSuggestions().first()

        assertEquals(
            listOf("Apple", "apple", "banana", "Cup", "grams"),
            unitNames
        )
        assertEquals(
            portionLabels.sortedWith(compareBy<String> { it.lowercase() }.thenBy { it }),
            portionLabels
        )
        assertTrue(portionLabels.indexOf("Wheat") < portionLabels.indexOf("wheat"))
    }

    @Test
    fun testReviewedDefaultCatalogSeedsAllPortionsAndNutrients() = runBlocking {
        repository.ensureDefaultFoods()

        val foodSummary = repository.observeFoodItemSummaries().first()
            .single { it.name == "Thick Sliced Bacon (Pan-Fried)" }
        val food = repository.loadFoodItemDetails(foodSummary.id)!!
        val defaultPortion = food.portions.single { it.id == food.defaultPortionId }

        assertTrue(food.portions.size >= 3)
        assertEquals(defaultPortion.label, food.portionLabel)
        assertEquals(defaultPortion.quantity, food.unitQuantity)
        assertEquals(defaultPortion.foodUnitName, food.foodUnitName)
        assertTrue(food.nutrients.isNotEmpty())
        assertTrue(food.portions.all { it.id != it.basisPortionId })
        assertTrue(database.foodUnitQueries.selectAll().executeAsList().none { it.name.equals("Slice", true) })
    }

    @Test
    fun testBasisOnlyReplacementPreservesOriginalSeedServingAndCalories() = runBlocking {
        repository.ensureDefaultFoods()

        val replacement = repository.observeFoodItemSummaries().first()
            .single { it.name == "Sausage, Egg & Cheese Croissant Sandwich" }
        val food = repository.loadFoodItemDetails(replacement.id)!!
        val originalServing = food.portions.single { it.id == food.defaultPortionId }
        val originalServingCalories = originalServing.nutrients.single {
            it.nutrientTypeId == DefaultNutrientData.ENERGY_TYPE_ID
        }

        assertEquals("Serving", originalServing.label)
        assertEquals(1.0, originalServing.quantity)
        assertEquals("Each", originalServing.foodUnitName)
        assertEquals(490.0, originalServingCalories.value)
        assertEquals(DefaultNutrientData.BUILT_IN_PROVENANCE_ID, originalServingCalories.provenanceId)
        assertTrue(food.portions.any { portion ->
            portion.id != originalServing.id && portion.label == "100g" && portion.nutrients.any {
                it.nutrientTypeId == DefaultNutrientData.ENERGY_TYPE_ID
            }
        })
    }

    @Test
    fun testFoodItemCrud() = runBlocking {
        val foodId = repository.addFoodItem(
            name = "Rolled Oats",
            brand = "Quaker",
            upc = "0123456789",
            description = "100% Whole Grain",
            unitName = "Cup",
            unitQuantity = 1.0,
            caloriesPerUnit = 150.0
        )

        val summaries = repository.observeFoodItemSummaries().first()
        assertEquals(1, summaries.size)
        val item = repository.loadFoodItemDetails(foodId)!!
        assertEquals("Rolled Oats", item.name)
        assertEquals("Quaker", item.brand)
        assertEquals(150.0, item.caloriesPerUnit)

        repository.updateFoodItem(item.copy(caloriesPerUnit = 160.0))
        val updated = repository.getFoodItemById(foodId)
        assertNotNull(updated)
        assertEquals(160.0, updated.caloriesPerUnit)

        repository.deleteFoodItem(foodId)
        val afterDelete = repository.observeFoodItemSummaries().first()
        assertEquals(0, afterDelete.size)
    }

    @Test
    fun testFoodItemCodesAndNutrientBlankVersusZero() = runBlocking {
        val foodId = repository.addFoodItem(
            name = "Nutrition Test Food",
            unitName = "Each",
            unitQuantity = 1.0,
            caloriesPerUnit = 120.0,
            portionLabel = "Serving",
            foodUnitName = "grams",
            foodCodes = listOf("000123456789", "market-alias"),
            nutrients = mapOf(
                "nutrient-total-carbohydrate" to 0.0,
                "nutrient-protein" to 8.5
            )
        )
        database.foodCodeConflictQueries.insert("conflict-$foodId", foodId, "legacy-conflict", 1L)

        val food = repository.loadFoodItemDetails(foodId)!!
        assertEquals(listOf("000123456789", "market-alias"), repository.loadFoodCodesForFoodItem(foodId))
        assertTrue(repository.loadFoodCodesForFoodItem("missing-food").isEmpty())
        assertEquals("Serving", food.portionLabel)
        assertEquals("grams", food.foodUnitName)
        assertEquals(setOf("000123456789", "market-alias"), food.foodCodes.toSet())
        assertEquals(listOf("legacy-conflict"), food.legacyCodeConflicts)
        assertEquals(1, food.portions.size)
        assertEquals(120.0, food.nutrients["nutrient-energy"])
        assertEquals(0.0, food.nutrients["nutrient-total-carbohydrate"])
        assertEquals(8.5, food.nutrients["nutrient-protein"])
        assertTrue("nutrient-total-fat" !in food.nutrients)

        val portionId = requireNotNull(food.defaultPortionId)
        val portion = database.foodPortionQueries.selectById(portionId).executeAsOne()
        assertEquals(null, portion.basisPortionId)
        assertEquals(null, portion.multiplier)
        assertEquals(
            setOf("nutrient-energy", "nutrient-total-carbohydrate", "nutrient-protein"),
            database.foodNutrientQueries.selectByFoodPortionId(portionId)
                .executeAsList().map { it.nutrientTypeId }.toSet()
        )

        assertFailsWith<DuplicateFoodCodeException> {
            repository.addFoodItem(
                name = "Duplicate Code Food",
                unitName = "Each",
                unitQuantity = 1.0,
                caloriesPerUnit = 50.0,
                foodCodes = listOf("000123456789")
            )
        }
        Unit
    }

    @Test
    fun labelOnlyFoodPortionRoundTripsWithoutCreatingMeasureUnit() {
        val foodId = repository.addFoodItem(
            name = "Label-only food",
            unitName = "Serving",
            unitQuantity = null,
            caloriesPerUnit = 80.0,
            portionLabel = "Serving",
            foodUnitName = null
        )

        val food = repository.getFoodItemById(foodId)!!
        assertEquals("Serving", food.portionLabel)
        assertNull(food.unitQuantity)
        assertNull(food.foodUnitName)
        assertEquals(80.0, food.caloriesPerUnit)

        val portion = repository.getFoodPortions(foodId).single()
        assertNull(portion.quantity)
        assertNull(portion.foodUnitId)
        assertNull(portion.foodUnitName)
        assertEquals(80.0, portion.nutrients.single { it.nutrientTypeId == DefaultNutrientData.ENERGY_TYPE_ID }.value)
        assertTrue(database.foodUnitQueries.selectAll().executeAsList().isEmpty())

        repository.updateFoodItem(food.copy(description = "Still label-only"))
        val reopened = repository.getFoodItemById(foodId)!!
        assertNull(reopened.unitQuantity)
        assertNull(reopened.foodUnitName)
        assertNull(repository.getFoodPortions(foodId).single().quantity)
        assertTrue(database.foodUnitQueries.selectAll().executeAsList().isEmpty())
    }

    @Test
    fun foodPortionMeasurementMustBeAnOptionalPairWithPositiveQuantity() {
        val foodId = repository.addFoodItem(
            name = "Measurement validation food",
            unitName = "Serving",
            unitQuantity = null,
            caloriesPerUnit = 50.0,
            portionLabel = "Serving"
        )
        val food = repository.getFoodItemById(foodId)!!

        assertFailsWith<IllegalArgumentException> {
            repository.updateFoodItem(food.copy(unitQuantity = 1.0, foodUnitName = null))
        }
        assertFailsWith<IllegalArgumentException> {
            repository.updateFoodItem(food.copy(unitQuantity = null, foodUnitName = "Cup"))
        }
        listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY).forEach { quantity ->
            assertFailsWith<IllegalArgumentException> {
                repository.updateFoodItem(food.copy(unitQuantity = quantity, foodUnitName = "Cup"))
            }
        }
    }

    @Test
    fun labelOnlyPortionLogsWithNormalServingCountAndNullMeasureSnapshot() = runBlocking {
        val foodId = repository.addFoodItem(
            name = "Label-only meal",
            unitName = "Serving",
            unitQuantity = null,
            caloriesPerUnit = 75.0,
            portionLabel = "Serving",
            foodUnitName = null
        )
        val food = repository.getFoodItemById(foodId)!!
        val portion = food.portions.single()
        val date = LocalDate(2026, 12, 24)

        val mealId = repository.addMealEntry(
            MealEntryData(
                id = "",
                date = date,
                mealTime = MealTime.LUNCH,
                foodId = foodId,
                foodPortionId = portion.id,
                foodName = food.name,
                portionLabelSnapshot = portion.label,
                portionQuantitySnapshot = 1.0,
                portionMultiplier = 2.0,
                updatedAt = 0L,
                totalCaloriesSnapshot = 0.0
            )
        )

        val meal = repository.observeMealEntriesByDate(date).first().single()
        assertEquals(mealId, meal.id)
        assertEquals("Serving", meal.portionLabelSnapshot)
        assertEquals(1.0, meal.portionQuantitySnapshot)
        assertNull(meal.portionMeasureUnitIdSnapshot)
        assertNull(meal.portionMeasureUnitNameSnapshot)
        assertNull(meal.portionMeasureUnitAbbreviationSnapshot)
        assertEquals(150.0, meal.totalCalories)
        assertEquals(150.0, repository.observeDailyMealSummary(date).first().totalCalories)
    }

    @Test
    fun testLegacyDuplicateCodeCanBeExplicitlyResolved() {
        val firstFoodId = repository.addFoodItem(
            name = "Conflict Food A",
            unitName = "Each",
            unitQuantity = 1.0,
            caloriesPerUnit = 50.0
        )
        val secondFoodId = repository.addFoodItem(
            name = "Conflict Food B",
            unitName = "Each",
            unitQuantity = 1.0,
            caloriesPerUnit = 60.0
        )
        database.foodCodeConflictQueries.insert("conflict-a", firstFoodId, "legacy-duplicate", 100L)
        database.foodCodeConflictQueries.insert("conflict-b", secondFoodId, "legacy-duplicate", 100L)

        repository.resolveLegacyFoodCodeConflict("legacy-duplicate", secondFoodId)

        val resolved = database.foodCodeQueries.selectByValue("legacy-duplicate").executeAsOne()
        assertEquals(secondFoodId, resolved.foodItemId)
        assertTrue(database.foodCodeConflictQueries.selectByValue("legacy-duplicate").executeAsList().isEmpty())
    }

    @Test
    fun testMultipleBasisAndDerivedFoodPortionsEnforceNutrientRules() {
        val foodId = repository.addFoodItem(
            name = "Multiple Portions",
            unitName = "Slice",
            unitQuantity = 1.0,
            caloriesPerUnit = 100.0
        )
        val gramUnitId = repository.addFoodUnit("grams", "g")
        val secondBasisId = repository.addFoodPortion(
            foodItemId = foodId,
            label = "Per 100 g",
            quantity = 100.0,
            foodUnitId = gramUnitId,
            nutrients = mapOf(
                "nutrient-energy" to 240.0,
                "nutrient-protein" to 12.0
            )
        )
        val derivedPortionId = repository.addFoodPortion(
            foodItemId = foodId,
            label = "Whole package",
            quantity = 1.0,
            foodUnitId = gramUnitId,
            nutrients = emptyMap(),
            basisPortionId = secondBasisId,
            multiplier = 4.0
        )

        assertEquals(2, repository.getFoodPortions(foodId).count { it.basisPortionId == null })
        assertEquals(secondBasisId, repository.getFoodPortions(foodId).first { it.id == derivedPortionId }.basisPortionId)
        assertTrue(repository.getFoodNutrients(derivedPortionId).isEmpty())
        assertEquals(2, repository.getFoodNutrients(secondBasisId).size)

        assertFailsWith<IllegalArgumentException> {
            repository.addFoodPortion(
                foodItemId = foodId,
                label = "Empty basis",
                quantity = 1.0,
                foodUnitId = gramUnitId,
                nutrients = emptyMap()
            )
        }
        assertFailsWith<IllegalArgumentException> {
            repository.addFoodPortion(
                foodItemId = foodId,
                label = "Chained derived portion",
                quantity = 1.0,
                foodUnitId = gramUnitId,
                nutrients = emptyMap(),
                basisPortionId = derivedPortionId,
                multiplier = 2.0
            )
        }
    }

    @Test
    fun updateFoodItemPersistsMultipleBasesDerivedPortionsAndSafeDeletion() {
        val foodId = repository.addFoodItem(
            name = "Portion editor test",
            unitName = "Serving",
            unitQuantity = 1.0,
            caloriesPerUnit = 100.0
        )
        val food = repository.getFoodItemById(foodId)!!
        val gramUnitId = repository.addFoodUnit("grams", "g")
        val energyUnitId = database.nutrientTypeQueries.selectById(DefaultNutrientData.ENERGY_TYPE_ID)
            .executeAsOne().defaultUnitId
        val proteinUnitId = database.nutrientTypeQueries.selectById("nutrient-protein")
            .executeAsOne().defaultUnitId
        val secondBasisId = "portion-editor-basis-2"
        val derivedPortionId = "portion-editor-derived"
        val secondBasis = FoodPortionData(
            id = secondBasisId,
            foodItemId = foodId,
            label = "100 g",
            quantity = 100.0,
            foodUnitId = gramUnitId,
            basisPortionId = null,
            multiplier = null,
            updatedAt = 10L,
            foodUnitName = "grams",
            nutrients = listOf(
                FoodNutrientData(
                    id = "portion-editor-energy",
                    foodPortionId = secondBasisId,
                    nutrientTypeId = DefaultNutrientData.ENERGY_TYPE_ID,
                    nutrientUnitId = energyUnitId,
                    value = 250.0,
                    provenanceId = DefaultNutrientData.USER_PROVENANCE_ID,
                    updatedAt = 10L
                ),
                FoodNutrientData(
                    id = "portion-editor-protein",
                    foodPortionId = secondBasisId,
                    nutrientTypeId = "nutrient-protein",
                    nutrientUnitId = proteinUnitId,
                    value = 12.0,
                    provenanceId = DefaultNutrientData.USER_PROVENANCE_ID,
                    updatedAt = 10L
                )
            )
        )
        val derivedPortion = FoodPortionData(
            id = derivedPortionId,
            foodItemId = foodId,
            label = "Package",
            quantity = null,
            foodUnitId = null,
            basisPortionId = secondBasisId,
            multiplier = 2.0,
            updatedAt = 10L
        )

        repository.updateFoodItem(food.copy(portions = food.portions + secondBasis + derivedPortion))

        val saved = repository.getFoodItemById(foodId)!!
        assertEquals(3, saved.portions.size)
        val savedDerived = saved.portions.first { it.id == derivedPortionId }
        assertEquals(secondBasisId, savedDerived.basisPortionId)
        assertEquals(2.0, savedDerived.multiplier)
        assertEquals(500.0, savedDerived.nutrients.single { it.nutrientTypeId == DefaultNutrientData.ENERGY_TYPE_ID }.value)
        assertEquals(24.0, savedDerived.nutrients.single { it.nutrientTypeId == "nutrient-protein" }.value)
        assertTrue(database.foodNutrientQueries.selectByFoodPortionId(derivedPortionId).executeAsList().isEmpty())

        assertFailsWith<IllegalArgumentException> {
            repository.updateFoodItem(saved.copy(portions = saved.portions.filterNot { it.id == secondBasisId }))
        }

        repository.updateFoodItem(saved.copy(portions = saved.portions.filterNot { it.id == derivedPortionId }))
        val withoutDerived = repository.getFoodItemById(foodId)!!
        assertEquals(2, withoutDerived.portions.size)
        repository.updateFoodItem(withoutDerived.copy(portions = withoutDerived.portions.filterNot { it.id == secondBasisId }))
        assertEquals(1, repository.getFoodItemById(foodId)!!.portions.size)
    }

    @Test
    fun testMealEntryLoggingKeepsCaloriesAndProjectsCurrentNutrients() = runBlocking {
        repository.addFoodUnit(name = "Cup", abbreviation = "cup", id = "unit-cup")
        val foodId = repository.addFoodItem(
            name = "Greek Yogurt",
            brand = "Chobani",
            unitName = "Cup",
            foodUnitName = "Cup",
            unitQuantity = 1.0,
            caloriesPerUnit = 120.0,
            description = "Plain non-fat",
            portionLabel = "Serving",
            nutrients = mapOf(
                "nutrient-protein" to 10.0,
                "nutrient-total-carbohydrate" to 5.0,
                "nutrient-total-fat" to 2.0
            )
        )

        val mealDate = LocalDate(2026, 9, 30)
        val food = repository.getFoodItemById(foodId)!!
        val selectedPortion = food.portions.first { it.id == food.defaultPortionId }
        val mealId = repository.addMealEntry(
            MealEntryData(
                id = "",
                date = mealDate,
                mealTime = MealTime.BREAKFAST,
                foodId = foodId,
                foodPortionId = selectedPortion.id,
                foodName = food.name,
                foodDescription = food.description,
                brand = food.brand,
                portionLabelSnapshot = selectedPortion.label,
                portionQuantitySnapshot = requireNotNull(selectedPortion.quantity),
                portionMeasureUnitIdSnapshot = selectedPortion.foodUnitId,
                portionMeasureUnitNameSnapshot = selectedPortion.foodUnitName,
                portionMeasureUnitAbbreviationSnapshot = selectedPortion.foodUnitAbbreviation,
                portionMultiplier = 1.5,
                updatedAt = 0L,
                totalCaloriesSnapshot = 0.0
            )
        )

        val summary = repository.observeDailyMealSummary(mealDate).first()
        assertEquals(180.0, summary.totalCalories)
        assertEquals(180.0, summary.mealGroups.first { it.mealTime == MealTime.BREAKFAST }
            .entries.single().totalCaloriesSnapshot)
        val breakfastGroup = summary.mealGroups.first { it.mealTime == MealTime.BREAKFAST }
        assertEquals(1, breakfastGroup.entries.size)
        assertEquals(180.0, breakfastGroup.subtotalCalories)
        assertEquals("Greek Yogurt", breakfastGroup.entries[0].foodName)
        assertEquals(15.0, summary.nutrientTotals["nutrient-protein"])
        assertEquals(7.5, summary.nutrientTotals["nutrient-total-carbohydrate"])
        assertEquals(15.0, repository.observeDailyNutrientTotals().first()[mealDate]?.get("nutrient-protein"))

        // Nutrients follow the master food while the logged calorie value remains authoritative.
        val masterFood = repository.getFoodItemById(foodId)!!
        repository.updateFoodItem(
            masterFood.copy(
                caloriesPerUnit = 200.0,
                name = "Greek Yogurt 2.0",
                nutrients = masterFood.nutrients + ("nutrient-protein" to 99.0)
            )
        )

        // Saved descriptive and calorie snapshots remain unchanged.
        val entries = repository.observeMealEntriesByDate(mealDate).first()
        assertEquals(1, entries.size)
        assertEquals("Greek Yogurt", entries[0].foodName)
        assertEquals(180.0, entries[0].totalCalories)
        assertEquals(148.5, entries[0].nutrients.first { it.nutrientTypeId == "nutrient-protein" }.consumedValue)
        assertEquals("unit-cup", entries[0].portionMeasureUnitIdSnapshot)
        assertEquals("Cup", entries[0].portionMeasureUnitNameSnapshot)
        assertEquals("cup", entries[0].portionMeasureUnitAbbreviationSnapshot)
        assertEquals("Serving", entries[0].portionLabelSnapshot)
        assertEquals(148.5, repository.observeDailyMealSummary(mealDate).first().nutrientTotals["nutrient-protein"])

        repository.deleteFoodItem(foodId)
        val afterCatalogDeletion = repository.observeMealEntriesByDate(mealDate).first().single()
        assertEquals("Greek Yogurt", afterCatalogDeletion.foodName)
        assertEquals("Cup", afterCatalogDeletion.portionMeasureUnitNameSnapshot)
        assertEquals(180.0, afterCatalogDeletion.totalCalories)
        assertTrue(afterCatalogDeletion.nutrients.isEmpty())

        repository.updateMealEntry(afterCatalogDeletion.copy(portionMultiplier = 2.0))
        val editedSnapshot = repository.observeMealEntriesByDate(mealDate).first().single()
        assertEquals(240.0, editedSnapshot.totalCalories)
        assertEquals(240.0, editedSnapshot.totalCaloriesSnapshot)
        assertTrue(editedSnapshot.nutrients.isEmpty())
        assertEquals("cup", editedSnapshot.portionMeasureUnitAbbreviationSnapshot)
    }

    @Test
    fun mealNutritionFollowsLiveDerivedPortionDataAndLeavesCaloriesStable() = runBlocking {
        val foodId = repository.addFoodItem(
            name = "Live nutrient food",
            unitName = "Serving",
            unitQuantity = 1.0,
            caloriesPerUnit = 100.0,
            nutrients = mapOf("nutrient-protein" to 1.0)
        )
        val food = repository.getFoodItemById(foodId)!!
        val basisPortion = food.portions.single()
        val derivedPortionId = repository.addFoodPortion(
            foodItemId = foodId,
            label = "Double serving",
            quantity = 2.0,
            foodUnitId = requireNotNull(basisPortion.foodUnitId),
            nutrients = emptyMap(),
            basisPortionId = basisPortion.id,
            multiplier = 2.0
        )
        val mealDate = LocalDate(2026, 12, 26)
        repository.addMealEntry(
            MealEntryData(
                id = "live-derived-meal",
                date = mealDate,
                mealTime = MealTime.DINNER,
                foodId = foodId,
                foodPortionId = derivedPortionId,
                foodName = food.name,
                portionLabelSnapshot = "Double serving",
                portionQuantitySnapshot = 2.0,
                portionMeasureUnitIdSnapshot = basisPortion.foodUnitId,
                portionMeasureUnitNameSnapshot = basisPortion.foodUnitName,
                portionMeasureUnitAbbreviationSnapshot = basisPortion.foodUnitAbbreviation,
                portionMultiplier = 3.0,
                updatedAt = 0L,
                totalCaloriesSnapshot = 0.0
            )
        )

        val updates = Channel<List<MealEntryData>>(Channel.UNLIMITED)
        val collection = launch {
            repository.observeMealEntriesByDate(mealDate).collect(updates::send)
        }
        try {
            val initial = withTimeout(2_000) { updates.receive().single() }
            assertEquals(6.0, initial.nutrients.single { it.nutrientTypeId == "nutrient-protein" }.consumedValue)
            assertFalse(initial.nutrients.any { it.nutrientTypeId == DefaultNutrientData.ENERGY_TYPE_ID })
            assertEquals(600.0, initial.totalCaloriesSnapshot)

            val protein = database.foodNutrientQueries.selectByFoodPortionId(basisPortion.id)
                .executeAsList().single { it.nutrientTypeId == "nutrient-protein" }
            val energy = database.foodNutrientQueries.selectByFoodPortionId(basisPortion.id)
                .executeAsList().single { it.nutrientTypeId == DefaultNutrientData.ENERGY_TYPE_ID }
            val milligramsId = database.nutrientUnitQueries.selectByCode("mg").executeAsOne().id
            database.transaction {
                database.foodNutrientQueries.update(
                    foodPortionId = protein.foodPortionId,
                    nutrientTypeId = protein.nutrientTypeId,
                    nutrientUnitId = milligramsId,
                    value_ = 1500.0,
                    provenanceId = protein.provenanceId,
                    updated_at = 2L,
                    id = protein.id
                )
                database.foodNutrientQueries.update(
                    foodPortionId = energy.foodPortionId,
                    nutrientTypeId = energy.nutrientTypeId,
                    nutrientUnitId = energy.nutrientUnitId,
                    value_ = 999.0,
                    provenanceId = energy.provenanceId,
                    updated_at = 2L,
                    id = energy.id
                )
            }

            val refreshed = withTimeout(2_000) {
                while (true) {
                    val entry = updates.receive().single()
                    if (entry.nutrients.singleOrNull { it.nutrientTypeId == "nutrient-protein" }
                            ?.consumedValue == 9.0
                    ) return@withTimeout entry
                }
                error("Unreachable")
            }
            assertEquals(600.0, refreshed.totalCalories)
            val dailySummary = repository.observeDailyMealSummary(mealDate).first()
            assertEquals(600.0, dailySummary.totalCalories)
            assertEquals(9.0, dailySummary.nutrientTotals["nutrient-protein"])
            assertFalse(DefaultNutrientData.ENERGY_TYPE_ID in dailySummary.nutrientTotals)
            assertEquals(
                9.0,
                repository.observeDailyNutrientTotals().first()[mealDate]?.get("nutrient-protein")
            )

            val derivedPortion = database.foodPortionQueries.selectById(derivedPortionId).executeAsOne()
            database.foodPortionQueries.update(
                foodItemId = derivedPortion.foodItemId,
                label = derivedPortion.label,
                quantity = derivedPortion.quantity,
                foodUnitId = derivedPortion.foodUnitId,
                basisPortionId = derivedPortion.basisPortionId,
                multiplier = 3.0,
                updated_at = 3L,
                id = derivedPortion.id
            )
            val refreshedPortion = withTimeout(2_000) {
                while (true) {
                    val entry = updates.receive().single()
                    if (entry.nutrients.singleOrNull { it.nutrientTypeId == "nutrient-protein" }
                            ?.consumedValue == 13.5
                    ) return@withTimeout entry
                }
                error("Unreachable")
            }
            assertEquals(600.0, refreshedPortion.totalCalories)
            assertEquals(
                13.5,
                repository.observeDailyNutrientTotals().first()[mealDate]?.get("nutrient-protein")
            )

            database.foodNutrientQueries.delete(protein.id)
            val withoutProtein = withTimeout(2_000) {
                while (true) {
                    val entry = updates.receive().single()
                    if (entry.nutrients.isEmpty()) return@withTimeout entry
                }
                error("Unreachable")
            }
            assertTrue(withoutProtein.nutrients.isEmpty())
            assertEquals(600.0, withoutProtein.totalCaloriesSnapshot)

            database.foodPortionQueries.delete(derivedPortionId)
            val withoutPortion = withTimeout(2_000) {
                while (true) {
                    val entry = updates.receive().single()
                    if (entry.foodPortionId == derivedPortionId && entry.nutrients.isEmpty()) {
                        return@withTimeout entry
                    }
                }
                error("Unreachable")
            }
            assertTrue(withoutPortion.nutrients.isEmpty())
            assertEquals(600.0, withoutPortion.totalCaloriesSnapshot)
        } finally {
            collection.cancel()
            updates.close()
        }
    }

    @Test
    fun unlinkedMealCaloriesAreSavedAndScaledWhenAmountChanges() = runBlocking {
        val mealDate = LocalDate(2026, 12, 26)
        val mealId = repository.addMealEntry(
            date = mealDate,
            mealTime = MealTime.LUNCH,
            foodName = "Unlinked meal",
            unitName = "Serving",
            unitQuantity = 1.0,
            caloriesPerUnit = 123.0,
            portionMultiplier = 1.0,
            totalCalories = 123.4
        )

        val logged = repository.observeMealEntriesByDate(mealDate).first().single()
        assertEquals(124.0, logged.totalCaloriesSnapshot)

        repository.updateMealEntry(logged.copy(portionMultiplier = 1.5))

        val updated = repository.observeMealEntriesByDate(mealDate).first().single()
        assertEquals(186.0, updated.totalCalories)
        assertEquals(186.0, updated.totalCaloriesSnapshot)
        assertEquals(186.0, repository.observeDailyCalorieTotalByDate(mealDate).first())
    }

    @Test
    fun dailyMealSummaryRefreshesAfterPeerServerDatabaseReplacementNotification() = runBlocking {
        val mealDate = LocalDate(2026, 12, 25)
        val mealId = "meal-entry-sync-refresh"
        repository.addMealEntry(
            date = mealDate,
            mealTime = MealTime.BREAKFAST,
            foodName = "Synced food",
            unitName = "Serving",
            unitQuantity = 1.0,
            caloriesPerUnit = 100.0,
            portionMultiplier = 1.0,
            totalCalories = 100.0,
            id = mealId
        )

        val summaries = Channel<DailyMealSummaryData>(Channel.UNLIMITED)
        val collection = launch {
            repository.observeDailyMealSummary(mealDate).collect(summaries::send)
        }
        try {
            assertEquals(100.0, withTimeout(2_000) { summaries.receive() }.totalCalories)

            driver.execute(
                null,
                "UPDATE mealEntry SET totalCaloriesSnapshot = 200.0 WHERE id = '$mealId'",
                0,
                null
            )

            // Mirrors the PeerServerManager callback after swapping the database file.
            driver.notifyDatabaseQueriesChanged()

            val refreshed = withTimeout(2_000) {
                while (true) {
                    val summary = summaries.receive()
                    if (summary.totalCalories == 200.0) return@withTimeout summary
                }
                error("Unreachable")
            }
            assertEquals(200.0, refreshed.totalCalories)
        } finally {
            collection.cancel()
            summaries.close()
        }
    }

    @Test
    fun replacingMealAfterFoodEditCreatesFreshSnapshotAndKeepsPortionAndMultiplier() = runBlocking {
        repository.addFoodUnit(name = "Cup", abbreviation = "cup", id = "unit-cup")
        val foodId = repository.addFoodItem(
            name = "Original food",
            unitName = "Serving",
            unitQuantity = 1.0,
            caloriesPerUnit = 100.0,
            portionLabel = "Serving",
            foodUnitName = "Cup",
            nutrients = mapOf("nutrient-protein" to 10.0)
        )
        val originalFood = repository.getFoodItemById(foodId)!!
        val originalPortion = originalFood.portions.single()
        val mealDate = LocalDate(2026, 12, 25)
        val originalMealId = repository.addMealEntry(
            MealEntryData(
                id = "original-meal-entry",
                date = mealDate,
                mealTime = MealTime.DINNER,
                foodId = foodId,
                foodPortionId = originalPortion.id,
                foodName = originalFood.name,
                portionLabelSnapshot = originalPortion.label,
                portionQuantitySnapshot = originalPortion.quantity ?: 1.0,
                portionMeasureUnitIdSnapshot = originalPortion.foodUnitId,
                portionMeasureUnitNameSnapshot = originalPortion.foodUnitName,
                portionMeasureUnitAbbreviationSnapshot = originalPortion.foodUnitAbbreviation,
                portionMultiplier = 2.0,
                updatedAt = 0L,
                totalCaloriesSnapshot = 0.0
            )
        )
        val oldMeal = repository.observeMealEntriesByDate(mealDate).first().single()

        repository.updateFoodItem(
            originalFood.copy(
                name = "Updated food",
                caloriesPerUnit = 150.0,
                nutrients = mapOf("nutrient-protein" to 25.0),
                portions = originalFood.portions.map { portion ->
                    portion.copy(
                        nutrients = portion.nutrients.map { nutrient ->
                            nutrient.copy(
                                value = when (nutrient.nutrientTypeId) {
                                    DefaultNutrientData.ENERGY_TYPE_ID -> 150.0
                                    "nutrient-protein" -> 25.0
                                    else -> nutrient.value
                                }
                            )
                        }
                    )
                }
            )
        )
        val updatedFood = repository.getFoodItemById(foodId)!!
        val replacement = repository.prepareMealReplacement(oldMeal, updatedFood)!!

        assertEquals(originalPortion.id, replacement.foodPortionId)
        assertEquals(2.0, replacement.portionMultiplier)
        assertEquals(mealDate, replacement.date)
        assertEquals(MealTime.DINNER, replacement.mealTime)
        assertEquals(300.0, replacement.totalCaloriesSnapshot)

        val replacementId = repository.replaceMealEntry(
            existingMealEntryId = originalMealId,
            replacement = replacement,
            updatedAt = 1234L
        )!!
        val entries = repository.observeMealEntriesByDate(mealDate).first()

        assertTrue(replacementId != originalMealId)
        assertEquals(1, entries.size)
        assertEquals(replacementId, entries.single().id)
        assertEquals("Updated food", entries.single().foodName)
        assertEquals(originalPortion.id, entries.single().foodPortionId)
        assertEquals(2.0, entries.single().portionMultiplier)
        assertEquals(300.0, entries.single().totalCalories)
        assertEquals(50.0, entries.single().nutrients.single { it.nutrientTypeId == "nutrient-protein" }.consumedValue)
        assertEquals(1234L, database.mealEntryQueries.selectById(replacementId).executeAsOne().updated_at)
    }

    @Test
    fun mealRefreshComparisonIgnoresNutrientAmountsButIncludesCaloriesAndMetadata() {
        val savedMeal = MealEntryData(
            id = "saved-meal",
            date = LocalDate(2026, 12, 25),
            mealTime = MealTime.DINNER,
            foodId = "food",
            foodPortionId = "portion",
            foodName = "Food",
            portionLabelSnapshot = "Serving",
            portionQuantitySnapshot = 1.0,
            portionMultiplier = 2.0,
            updatedAt = 1L,
            totalCaloriesSnapshot = 200.0,
            nutrients = listOf(
                NutrientValueData(
                    nutrientTypeId = "nutrient-protein",
                    nutrientUnitId = "unit-g",
                    consumedValue = 10.0
                )
            )
        )

        assertTrue(
            savedMeal.hasSameSavedMealValues(
                savedMeal.copy(
                    id = "",
                    updatedAt = 2L,
                    nutrients = savedMeal.nutrients.map { it.copy(consumedValue = 25.0) }
                )
            )
        )
        assertFalse(savedMeal.hasSameSavedMealValues(savedMeal.copy(totalCaloriesSnapshot = 201.0)))
        assertFalse(savedMeal.hasSameSavedMealValues(savedMeal.copy(foodName = "Renamed food")))
        assertFalse(savedMeal.hasSameSavedMealValues(savedMeal.copy(portionLabelSnapshot = "Large serving")))
    }

    @Test
    fun failedMealReplacementKeepsOriginalEntryAndCalories() = runBlocking {
        val foodId = repository.addFoodItem(
            name = "Food",
            unitName = "Serving",
            unitQuantity = 1.0,
            caloriesPerUnit = 100.0
        )
        val food = repository.getFoodItemById(foodId)!!
        val portion = food.portions.single()
        val mealDate = LocalDate(2026, 12, 25)
        val mealId = repository.addMealEntry(
            MealEntryData(
                id = "meal-to-preserve",
                date = mealDate,
                mealTime = MealTime.LUNCH,
                foodId = foodId,
                foodPortionId = portion.id,
                foodName = food.name,
                portionLabelSnapshot = portion.label,
                portionQuantitySnapshot = portion.quantity ?: 1.0,
                portionMultiplier = 1.0,
                updatedAt = 0L,
                totalCaloriesSnapshot = 0.0
            )
        )
        val original = repository.observeMealEntriesByDate(mealDate).first().single()

        assertFailsWith<IllegalArgumentException> {
            repository.replaceMealEntry(
                existingMealEntryId = mealId,
                replacement = refreshedMealEntry(original, food)!!.copy(portionMultiplier = 0.0)
            )
        }

        val remaining = repository.observeMealEntriesByDate(mealDate).first().single()
        assertEquals(mealId, remaining.id)
        assertEquals(100.0, remaining.totalCalories)
    }

    @Test
    fun refreshedMealEntryFallsBackToDefaultOrFirstUsablePortion() {
        val foodId = "refresh-food"
        val energyPortion = FoodPortionData(
            id = "default-portion",
            foodItemId = foodId,
            label = "Serving",
            quantity = 1.0,
            foodUnitId = null,
            basisPortionId = null,
            multiplier = null,
            updatedAt = 1L,
            nutrients = listOf(
                FoodNutrientData(
                    id = "default-energy",
                    foodPortionId = "default-portion",
                    nutrientTypeId = DefaultNutrientData.ENERGY_TYPE_ID,
                    nutrientUnitId = DefaultNutrientData.ENERGY_UNIT_ID,
                    value = 100.0,
                    provenanceId = DefaultNutrientData.USER_PROVENANCE_ID,
                    updatedAt = 1L
                )
            )
        )
        val sortedFirstPortion = energyPortion.copy(
            id = "a-portion",
            label = "Apple",
            nutrients = energyPortion.nutrients.map { it.copy(id = "a-energy", foodPortionId = "a-portion") }
        )
        val oldMeal = MealEntryData(
            id = "old-meal",
            date = LocalDate(2026, 12, 25),
            mealTime = MealTime.DINNER,
            foodId = foodId,
            foodPortionId = "removed-portion",
            foodName = "Old food name",
            portionLabelSnapshot = "Old serving",
            portionQuantitySnapshot = 1.0,
            portionMultiplier = 1.5,
            updatedAt = 1L,
            totalCaloriesSnapshot = 0.0
        )
        val food = FoodItemData(
            id = foodId,
            name = "Updated food",
            unitName = "Serving",
            unitQuantity = 1.0,
            caloriesPerUnit = 100.0,
            updatedAt = 2L,
            defaultPortionId = energyPortion.id,
            portions = listOf(sortedFirstPortion, energyPortion)
        )

        assertEquals(energyPortion.id, refreshedMealEntry(oldMeal, food)?.foodPortionId)
        assertEquals(
            sortedFirstPortion.id,
            refreshedMealEntry(oldMeal, food.copy(defaultPortionId = "missing-default"))?.foodPortionId
        )
        assertNull(refreshedMealEntry(oldMeal, food.copy(portions = emptyList())))
        assertNull(refreshedMealEntry(oldMeal, food.copy(id = "different-food")))
    }

    @Test
    fun refreshedMealEntryKeepsSelectedDerivedPortionWithBasisNutrients() {
        val foodId = "derived-refresh-food"
        val basisPortion = FoodPortionData(
            id = "100g-portion",
            foodItemId = foodId,
            label = "100g",
            quantity = 100.0,
            foodUnitId = "grams",
            basisPortionId = null,
            multiplier = null,
            updatedAt = 1L,
            foodUnitName = "grams",
            nutrients = listOf(
                FoodNutrientData(
                    id = "basis-energy",
                    foodPortionId = "100g-portion",
                    nutrientTypeId = DefaultNutrientData.ENERGY_TYPE_ID,
                    nutrientUnitId = DefaultNutrientData.ENERGY_UNIT_ID,
                    value = 541.0,
                    provenanceId = DefaultNutrientData.USER_PROVENANCE_ID,
                    updatedAt = 1L
                )
            )
        )
        val selectedPortion = FoodPortionData(
            id = "slice-portion",
            foodItemId = foodId,
            label = "Slice",
            quantity = 8.0,
            foodUnitId = "grams",
            basisPortionId = basisPortion.id,
            multiplier = 0.08,
            updatedAt = 1L,
            foodUnitName = "grams",
            nutrients = emptyList()
        )
        val oldMeal = MealEntryData(
            id = "old-meal",
            date = LocalDate(2026, 12, 26),
            mealTime = MealTime.BREAKFAST,
            foodId = foodId,
            foodPortionId = selectedPortion.id,
            foodName = "Old food name",
            portionLabelSnapshot = selectedPortion.label,
            portionQuantitySnapshot = selectedPortion.quantity ?: 1.0,
            portionMultiplier = 6.0,
            updatedAt = 1L,
            totalCaloriesSnapshot = 260.0
        )
        val editedFood = FoodItemData(
            id = foodId,
            name = "Updated food",
            unitName = "grams",
            unitQuantity = 100.0,
            caloriesPerUnit = 541.0,
            updatedAt = 2L,
            defaultPortionId = selectedPortion.id,
            portions = listOf(basisPortion, selectedPortion)
        )

        assertEquals(selectedPortion.id, refreshedMealEntry(oldMeal, editedFood)?.foodPortionId)
    }

    @Test
    fun loggedMealCaloriesRoundUpToWholeCalories() = runBlocking {
        val foodId = repository.addFoodItem(
            name = "Fractional-calorie food",
            unitName = "Serving",
            unitQuantity = 1.0,
            caloriesPerUnit = 10.1
        )
        val food = repository.getFoodItemById(foodId)!!
        val portion = food.portions.single()

        val mealId = repository.addMealEntry(
            MealEntryData(
                id = "fractional-calorie-meal",
                date = LocalDate(2026, 9, 30),
                mealTime = MealTime.BREAKFAST,
                foodId = foodId,
                foodPortionId = portion.id,
                foodName = food.name,
                portionLabelSnapshot = portion.label,
                portionQuantitySnapshot = portion.quantity ?: 1.0,
                portionMultiplier = 1.5,
                updatedAt = 0L,
                totalCaloriesSnapshot = 0.0
            )
        )

        val savedMeal = database.mealEntryQueries.selectById(mealId).executeAsOne()
        assertEquals(16.0, savedMeal.totalCaloriesSnapshot)
        assertEquals(16.0, repository.observeDailyMealSummary(LocalDate(2026, 9, 30)).first().totalCalories)
    }

    @Test
    fun foodDetailsExposeMostRecentlyLoggedPortionForNextLog() {
        val foodId = repository.addFoodItem(
            name = "Oats",
            unitName = "Serving",
            unitQuantity = 1.0,
            caloriesPerUnit = 150.0
        )
        val food = repository.getFoodItemById(foodId)!!
        val defaultPortion = food.portions.single()
        val alternatePortionId = repository.addFoodPortion(
            foodItemId = foodId,
            label = "Large Bowl",
            quantity = 2.0,
            foodUnitId = defaultPortion.foodUnitId,
            nutrients = mapOf(DefaultNutrientData.ENERGY_TYPE_ID to 300.0)
        )

        repository.addMealEntry(
            MealEntryData(
                id = "meal-last-used-portion",
                date = LocalDate(2026, 12, 24),
                mealTime = MealTime.BREAKFAST,
                foodId = foodId,
                foodPortionId = alternatePortionId,
                foodName = food.name,
                portionLabelSnapshot = "Large Bowl",
                portionQuantitySnapshot = 2.0,
                portionMultiplier = 1.0,
                updatedAt = 0L,
                totalCaloriesSnapshot = 0.0
            ),
            updatedAt = 100L
        )

        assertEquals(alternatePortionId, repository.getFoodItemById(foodId)?.lastUsedPortionId)

        repository.addMealEntry(
            MealEntryData(
                id = "meal-newer-default-portion",
                date = LocalDate(2026, 12, 25),
                mealTime = MealTime.BREAKFAST,
                foodId = foodId,
                foodPortionId = defaultPortion.id,
                foodName = food.name,
                portionLabelSnapshot = defaultPortion.label,
                portionQuantitySnapshot = defaultPortion.quantity ?: 1.0,
                portionMultiplier = 1.0,
                updatedAt = 0L,
                totalCaloriesSnapshot = 0.0
            ),
            updatedAt = 200L
        )

        assertEquals(defaultPortion.id, repository.getFoodItemById(foodId)?.lastUsedPortionId)
    }

    @Test
    fun testNegativeCaloriesAreRejectedBeforeMealEntryIsSaved() {
        val mealId = "meal-atomic-failure"
        assertFailsWith<IllegalArgumentException> {
            repository.addMealEntry(
                MealEntryData(
                    id = mealId,
                    date = LocalDate(2026, 9, 30),
                    mealTime = MealTime.LUNCH,
                    foodName = "Invalid snapshot",
                    portionLabelSnapshot = "Serving",
                    portionQuantitySnapshot = 1.0,
                    portionMultiplier = 1.0,
                    updatedAt = 0L,
                    totalCaloriesSnapshot = -1.0
                )
            )
        }
        assertEquals(null, database.mealEntryQueries.selectById(mealId).executeAsOneOrNull())
    }

    @Test
    fun testTokenizedMultiFieldSearch() = runBlocking {
        repository.addFoodItem(
            name = "Rolled Oats",
            brand = "Quaker",
            unitName = "Cup",
            unitQuantity = 1.0,
            caloriesPerUnit = 150.0,
            description = "Organic hot cereal"
        )
        repository.addFoodItem(
            name = "Greek Yogurt Plain",
            brand = "Kirkland",
            unitName = "Cup",
            unitQuantity = 1.0,
            caloriesPerUnit = 100.0,
            description = "Low fat organic"
        )
        repository.addFoodItem(
            name = "Whole Almonds",
            brand = "Kirkland",
            unitName = "oz",
            unitQuantity = 1.0,
            caloriesPerUnit = 160.0,
            description = "Dry roasted"
        )

        // Multi-word search matching across brand and name: "Quaker Oats"
        val search1 = repository.searchFoodItemSummariesWithRelevance("Quaker Oats").first()
        assertEquals(1, search1.size)
        assertEquals("Rolled Oats", search1[0].foodItem.name)

        // Multi-word search matching brand and description: "Kirkland roasted"
        val search2 = repository.searchFoodItemSummariesWithRelevance("Kirkland roasted").first()
        assertEquals(1, search2.size)
        assertEquals("Whole Almonds", search2[0].foodItem.name)

        // Brand matching multiple items: "Kirkland"
        val search3 = repository.searchFoodItemSummariesWithRelevance("Kirkland").first()
        assertEquals(2, search3.size)
    }

    @Test
    fun testSearchRelevanceBoostedByFrequentAndRecentUsage() = runBlocking {
        val now = 1775000000000L

        // Food 1: "Oatmeal standard" - 0 usages
        val food1Id = repository.addFoodItem(
            name = "Oatmeal Standard",
            brand = "Store Brand",
            unitName = "Cup",
            unitQuantity = 1.0,
            caloriesPerUnit = 150.0
        )

        // Food 2: "Oatmeal Instant" - logged 5 times recently
        val food2Id = repository.addFoodItem(
            name = "Oatmeal Instant",
            brand = "Quaker",
            unitName = "Packet",
            unitQuantity = 1.0,
            caloriesPerUnit = 160.0
        )

        for (i in 1..5) {
            repository.addMealEntry(
                date = LocalDate(2026, 9, 30),
                mealTime = MealTime.BREAKFAST,
                foodId = food2Id,
                foodName = "Oatmeal Instant",
                unitName = "Packet",
                unitQuantity = 1.0,
                caloriesPerUnit = 160.0,
                portionMultiplier = 1.0,
                totalCalories = 160.0,
                updatedAt = now - (i * 3600_000L) // Logged today / recently
            )
        }

        val searchResults = repository.searchFoodItemSummariesWithRelevance("Oatmeal", nowMillis = now).first()
        assertEquals(2, searchResults.size)

        // The frequently and recently used food item should rank FIRST
        assertEquals(food2Id, searchResults[0].foodItem.id)
        assertEquals("Oatmeal Instant", searchResults[0].foodItem.name)
        assertTrue(searchResults[0].relevanceScore > searchResults[1].relevanceScore)

        assertEquals(food1Id, searchResults[1].foodItem.id)
        assertEquals("Oatmeal Standard", searchResults[1].foodItem.name)
    }

    @Test
    fun catalogSummaryMatchesCardFieldsAndResolvesDerivedDefaultPortion() = runBlocking {
        val foodId = repository.addFoodItem(
            name = "Oats",
            brand = "Sample Brand",
            description = "Whole grain",
            unitName = "Serving",
            unitQuantity = 1.0,
            caloriesPerUnit = 120.0,
            foodUnitName = "grams"
        )
        val basis = repository.getFoodItemById(foodId)!!.portions.single()
        val derivedPortionId = repository.addFoodPortion(
            foodItemId = foodId,
            label = "Large Bowl",
            quantity = 2.0,
            foodUnitId = basis.foodUnitId,
            nutrients = emptyMap(),
            basisPortionId = basis.id,
            multiplier = 2.5
        )
        database.foodItemQueries.update(
            name = "Oats",
            brand = "Sample Brand",
            description = "Whole grain",
            defaultPortionId = derivedPortionId,
            updated_at = 100L,
            id = foodId
        )

        val summary = repository.observeFoodItemSummaries().first().single()
        val detailedFood = repository.getFoodItemById(foodId)!!

        assertEquals(detailedFood.id, summary.id)
        assertEquals(detailedFood.name, summary.name)
        assertEquals(detailedFood.brand, summary.brand)
        assertEquals(detailedFood.description, summary.description)
        assertEquals(derivedPortionId, summary.defaultPortionId)
        assertEquals("Large Bowl", summary.portionLabel)
        assertEquals(2.0, summary.portionQuantity)
        assertEquals(detailedFood.foodUnitName, summary.foodUnitName)
        assertEquals(300.0, summary.caloriesPerUnit)
        assertEquals(detailedFood.caloriesPerUnit, summary.caloriesPerUnit)
        assertEquals(0L, summary.usageCount)
        assertEquals(0L, summary.lastUsedAt)

        database.foodItemQueries.update(
            name = "Oats",
            brand = "Sample Brand",
            description = "Whole grain",
            defaultPortionId = null,
            updated_at = 101L,
            id = foodId
        )
        val fallbackSummary = repository.observeFoodItemSummaries().first().single()
        assertEquals(basis.id, fallbackSummary.defaultPortionId)
        assertEquals(basis.label, fallbackSummary.portionLabel)
        assertEquals(basis.nutrients.single { it.nutrientTypeId == DefaultNutrientData.ENERGY_TYPE_ID }.value,
            fallbackSummary.caloriesPerUnit)
    }

    @Test
    fun catalogSummaryUsageOrderingAndSearchRankingMatchPickerBehavior() = runBlocking {
        val now = 1775000000000L
        val unusedFoodId = repository.addFoodItem(
            name = "Oatmeal Standard",
            brand = "Store Brand",
            unitName = "Serving",
            unitQuantity = 1.0,
            caloriesPerUnit = 150.0,
            foodCodes = listOf("012345678905", "Store-Item-A")
        )
        val frequentFoodId = repository.addFoodItem(
            name = "Oatmeal Instant",
            brand = "Quaker",
            unitName = "Serving",
            unitQuantity = 1.0,
            caloriesPerUnit = 160.0
        )
        for (i in 1..5) {
            repository.addMealEntry(
                date = LocalDate(2026, 9, 30),
                mealTime = MealTime.BREAKFAST,
                foodId = frequentFoodId,
                foodName = "Oatmeal Instant",
                unitName = "Serving",
                unitQuantity = 1.0,
                caloriesPerUnit = 160.0,
                portionMultiplier = 1.0,
                totalCalories = 160.0,
                updatedAt = now - (i * 3600_000L)
            )
        }
        repository.addMealEntry(
            date = LocalDate(2026, 9, 30),
            mealTime = MealTime.BREAKFAST,
            foodId = unusedFoodId,
            foodName = "Oatmeal Standard",
            unitName = "Serving",
            unitQuantity = 1.0,
            caloriesPerUnit = 150.0,
            portionMultiplier = 1.0,
            totalCalories = 150.0,
            updatedAt = now - 2 * 24 * 3600_000L
        )

        val summaries = repository.observeFoodItemSummaries().first()
        val recent = repository.observeRecentFoodItemSummaries(1).first()
        val frequent = repository.observeFrequentFoodItemSummaries(2).first()
        val search = repository.searchFoodItemSummariesWithRelevance("Oatmeal", nowMillis = now).first()

        assertEquals(listOf("Oatmeal Instant", "Oatmeal Standard"), summaries.map { it.name })
        assertEquals(listOf(frequentFoodId), recent.map { it.id })
        assertEquals(listOf(frequentFoodId, unusedFoodId), frequent.map { it.id })
        assertEquals(listOf(frequentFoodId, unusedFoodId), search.map { it.foodItem.id })
        assertEquals(5L, search.first().foodItem.usageCount)
        assertTrue(search.first().relevanceScore > search.last().relevanceScore)

        val exactCodeSearch = repository.searchFoodItemSummariesWithRelevance("012345678905", now).first()
        val partialCodeSearch = repository.searchFoodItemSummariesWithRelevance("56789", now).first()
        val mixedSearch = repository.searchFoodItemSummariesWithRelevance("Oatmeal 012345678905", now).first()
        val textCodeSearch = repository.searchFoodItemSummariesWithRelevance("store-item-a", now).first()

        assertEquals(listOf(unusedFoodId), exactCodeSearch.map { it.foodItem.id })
        assertEquals(listOf(unusedFoodId), partialCodeSearch.map { it.foodItem.id })
        assertEquals(listOf(unusedFoodId), mixedSearch.map { it.foodItem.id })
        assertEquals(listOf(unusedFoodId), textCodeSearch.map { it.foodItem.id })
        assertEquals(listOf("012345678905", "Store-Item-A"), exactCodeSearch.single().foodItem.foodCodes)
        assertEquals(unusedFoodId, findUniqueFoodItemByExactCode(summaries, "012345678905")?.id)
        assertNull(findUniqueFoodItemByExactCode(summaries, "56789"))
        assertNull(
            findUniqueFoodItemByExactCode(
                summaries + summaries.single { it.id == unusedFoodId }.copy(id = "duplicate-food"),
                "012345678905"
            )
        )
    }

    @Test
    fun catalogSummaryFlowRefreshesWhenJoinedTablesChange() = runBlocking {
        val unitId = repository.addFoodUnit("grams", "g")
        val foodId = repository.addFoodItem(
            name = "Flow Food",
            unitName = "Serving",
            unitQuantity = 100.0,
            caloriesPerUnit = 200.0,
            portionLabel = "Serving",
            foodUnitName = "grams"
        )
        val portionId = repository.getFoodItemById(foodId)!!.defaultPortionId!!
        val updates = Channel<com.lbthomas.healthcoach.features.foodjournal.data.FoodItemSummary>(Channel.UNLIMITED)
        val job = launch {
            repository.observeFoodItemSummaries().collect { summaries ->
                summaries.singleOrNull { it.id == foodId }?.let { updates.send(it) }
            }
        }

        try {
            assertEquals("Flow Food", updates.receive().name)

            database.foodItemQueries.update(
                name = "Updated Food",
                brand = null,
                description = null,
                defaultPortionId = portionId,
                updated_at = 100L,
                id = foodId
            )
            assertEquals("Updated Food", updates.receive().name)

            database.foodPortionQueries.update(
                foodItemId = foodId,
                label = "Updated Serving",
                quantity = 100.0,
                foodUnitId = unitId,
                basisPortionId = null,
                multiplier = null,
                updated_at = 101L,
                id = portionId
            )
            assertEquals("Updated Serving", updates.receive().portionLabel)

            val energy = database.foodNutrientQueries.selectByFoodPortionId(portionId)
                .executeAsList().single { it.nutrientTypeId == DefaultNutrientData.ENERGY_TYPE_ID }
            database.foodNutrientQueries.update(
                foodPortionId = portionId,
                nutrientTypeId = energy.nutrientTypeId,
                nutrientUnitId = energy.nutrientUnitId,
                value_ = 250.0,
                provenanceId = energy.provenanceId,
                updated_at = 102L,
                id = energy.id
            )
            assertEquals(250.0, updates.receive().caloriesPerUnit)

            database.foodUnitQueries.update(
                name = "grams updated",
                abbreviation = "g",
                isDefault = 0L,
                updated_at = 103L,
                id = unitId
            )
            assertEquals("grams updated", updates.receive().foodUnitName)

            repository.addMealEntry(
                date = LocalDate(2026, 12, 24),
                mealTime = MealTime.LUNCH,
                foodId = foodId,
                foodName = "Updated Food",
                unitName = "Updated Serving",
                unitQuantity = 100.0,
                caloriesPerUnit = 250.0,
                portionMultiplier = 1.0,
                totalCalories = 250.0,
                updatedAt = 104L
            )
            val afterMeal = updates.receive()
            assertEquals(1L, afterMeal.usageCount)
            assertEquals(104L, afterMeal.lastUsedAt)

            repository.updateFoodItem(
                repository.getFoodItemById(foodId)!!.copy(foodCodes = listOf("000987654321")),
                updatedAt = 105L
            )
            val afterCode = withTimeout(1_000) {
                var latest = updates.receive()
                while (latest.foodCodes != listOf("000987654321")) {
                    latest = updates.receive()
                }
                latest
            }
            assertEquals(listOf("000987654321"), afterCode.foodCodes)
            assertEquals(
                listOf(foodId),
                repository.searchFoodItemSummariesWithRelevance("000987654321").first().map { it.foodItem.id }
            )
        } finally {
            job.cancel()
            updates.close()
        }
    }

    @Test
    fun testFoodItemMatchesQuery() {
        val item = com.lbthomas.healthcoach.features.foodjournal.data.FoodItemData(
            id = "1",
            name = "Rolled Oats",
            brand = "Quaker",
            description = "Organic hot cereal",
            unitName = "Cup",
            unitQuantity = 1.0,
            caloriesPerUnit = 150.0,
            updatedAt = 0L,
            foodCodes = listOf("001234567890")
        )
        val summary = com.lbthomas.healthcoach.features.foodjournal.data.FoodItemSummary(
            id = "1",
            name = "Rolled Oats",
            brand = "Quaker",
            description = "Organic hot cereal",
            defaultPortionId = null,
            portionLabel = "Cup",
            portionQuantity = 1.0,
            foodUnitName = null,
            caloriesPerUnit = 150.0,
            usageCount = 0,
            lastUsedAt = 0L,
            foodCodes = listOf("001234567890")
        )

        // Blank query matches everything
        assertTrue(item.matchesQuery(""))
        assertTrue(item.matchesQuery("   "))

        // Single word matches in name, brand, or description
        assertTrue(item.matchesQuery("oat"))
        assertTrue(item.matchesQuery("QUAKER"))
        assertTrue(item.matchesQuery("cereal"))
        assertTrue(item.matchesQuery("001234567890"))

        // Multi-token match across fields
        assertTrue(item.matchesQuery("quaker oats"))
        assertTrue(item.matchesQuery("rolled organic"))
        assertEquals(item.matchesQuery("rolled organic"), summary.matchesQuery("rolled organic"))
        assertEquals(item.matchesQuery("001234567890"), summary.matchesQuery("001234567890"))

        // Non-matching query
        kotlin.test.assertFalse(item.matchesQuery("banana"))
        kotlin.test.assertFalse(item.matchesQuery("quaker yogurt"))
        kotlin.test.assertEquals(item.matchesQuery("quaker yogurt"), summary.matchesQuery("quaker yogurt"))
    }

    @Test
    fun testEnsureDefaultFoodDataSeedingAndSelfHealing() = runBlocking {
        // Initially empty test DB
        assertEquals(0, repository.observeFoodItemSummaries().first().size)
        assertEquals(0, repository.observeAllFoodUnits().first().size)

        // Seed default food items and units
        repository.ensureDefaultFoods()

        val seededItems = repository.observeFoodItemSummaries().first()
        val seededUnits = repository.observeAllFoodUnits().first()

        assertEquals(driverFactory.bundledFoodCatalogCounts().foods, seededItems.size, "Should import the complete bundled food catalog")
        assertTrue(seededUnits.size >= 15, "Should seed metric and US measurement units (found ${seededUnits.size})")
        assertTrue(seededUnits.any { it.name == "Each" })
        assertTrue(seededUnits.any { it.name == "grams" })
        assertTrue(seededUnits.any { it.name == "Milliliters" })
        assertTrue(seededUnits.any { it.id == "unit-pint" && it.name == "Pint" && it.abbreviation == "pt" })
        assertTrue(seededUnits.any { it.id == "unit-quart" && it.name == "Quart" && it.abbreviation == "qt" })
        assertTrue(seededUnits.any { it.id == "unit-gallon" && it.name == "Gallon" && it.abbreviation == "gal" })
        assertFalse(seededUnits.any { it.name == "Slice" })
        assertTrue(seededUnits.any { it.name == "Package" })
        val portionLabels = repository.observePortionLabelSuggestions().first()
        assertTrue("Slice" in portionLabels)
        assertTrue("Package" in portionLabels)
        assertTrue("Bar" in portionLabels)
        assertTrue(portionLabels.containsAll(setOf(
            "Carton", "Cube", "Small", "Medium", "Large", "Extra Large", "Mashed", "Pot", "Packet", "Leaf", "Head"
        )))

        // Verify the source-reviewed replacements for selected built-in products are present
        val jimmyDeanSeed = seededItems.single { it.name == "Sausage, Egg & Cheese Croissant Sandwich" }
        val jimmyDean = repository.getFoodItemById(jimmyDeanSeed.id)
        assertNotNull(jimmyDean)
        assertEquals("Sausage, Egg & Cheese Croissant Sandwich", jimmyDean.name)

        val thickBaconSeed = seededItems.single { it.name == "Thick Sliced Bacon (Pan-Fried)" }
        val thickBacon = repository.getFoodItemById(thickBaconSeed.id)
        assertNotNull(thickBacon)

        val regularBaconSeed = seededItems.single { it.name == "Regular Bacon (Pan-Fried)" }
        val regularBacon = repository.getFoodItemById(regularBaconSeed.id)
        assertNotNull(regularBacon)

        val pureProteinSeed = seededItems.single { it.name == "Vanilla Protein Shake (30g Protein)" }
        val pureProtein = repository.getFoodItemById(pureProteinSeed.id)
        assertNotNull(pureProtein)

        val greekYogurtSeed = seededItems.single { it.name == "Plain Greek Yogurt (0% Fat)" }
        val greekYogurt = repository.getFoodItemById(greekYogurtSeed.id)
        assertNotNull(greekYogurt)

        val cottageCheeseSeed = seededItems.single { it.name == "Low Fat Cottage Cheese (2% Milkfat)" }
        val cottageCheese = repository.getFoodItemById(cottageCheeseSeed.id)
        assertNotNull(cottageCheese)

        val americanCheeseSeed = seededItems.single { it.name == "American Cheese Singles" }
        val americanCheese = repository.getFoodItemById(americanCheeseSeed.id)
        assertNotNull(americanCheese)

        val ramenSeed = seededItems.single { it.name == "Chicken Flavor Ramen Noodle Soup" }
        val ramen = repository.getFoodItemById(ramenSeed.id)
        assertNotNull(ramen)

        val potstickersSeed = seededItems.single { it.name == "Vegetable Potstickers / Dumplings" }
        val potstickers = repository.getFoodItemById(potstickersSeed.id)
        assertNotNull(potstickers)

        val meatballsSeed = seededItems.single { it.name == "Italian Style Beef Meatballs" }
        val meatballs = repository.getFoodItemById(meatballsSeed.id)
        assertNotNull(meatballs)

        val cannedChickenSeed = seededItems.single { it.name == "Premium Chunk Chicken Breast (Canned)" }
        val cannedChicken = repository.getFoodItemById(cannedChickenSeed.id)
        assertNotNull(cannedChicken)

        val tunaSeed = seededItems.single { it.name == "Chunk Light Tuna in Water (5 oz can)" }
        val tuna = repository.getFoodItemById(tunaSeed.id)
        assertNotNull(tuna)

        val flatbreadSeed = seededItems.single { it.name == "Carb Wise / Carb Balance Flatbread" }
        val flatbread = repository.getFoodItemById(flatbreadSeed.id)
        assertNotNull(flatbread)

        // Test Self-Healing: Delete a default item and verify it is restored upon ensureDefaultFoods
        repository.deleteFoodItem(jimmyDeanSeed.id)
        kotlin.test.assertNull(repository.getFoodItemById(jimmyDeanSeed.id))

        repository.ensureDefaultFoods()
        val restoredItem = repository.getFoodItemById(jimmyDeanSeed.id)
        assertNotNull(restoredItem, "Deleted default food item should be restored by ensureDefaultFoods")
        assertEquals("Sausage, Egg & Cheese Croissant Sandwich", restoredItem.name)

        // Test Customization Preservation: Modify an existing default item, ensureDefaultFoods should NOT overwrite it
        repository.updateFoodItem(restoredItem.copy(caloriesPerUnit = 550.0))
        repository.ensureDefaultFoods()
        val preservedItem = repository.getFoodItemById(jimmyDeanSeed.id)
        assertNotNull(preservedItem)
        assertEquals(550.0, preservedItem.caloriesPerUnit, "User customized calories must be preserved")
    }
}
