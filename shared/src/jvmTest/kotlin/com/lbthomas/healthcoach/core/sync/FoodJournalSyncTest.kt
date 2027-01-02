package com.lbthomas.healthcoach.core.sync

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.lbthomas.healthcoach.Database
import com.lbthomas.healthcoach.core.database.createDatabaseForDriver
import com.lbthomas.healthcoach.core.sync.handlers.*
import com.lbthomas.healthcoach.features.foodjournal.data.DefaultNutrientData
import kotlin.test.*

class FoodJournalSyncTest {

    private lateinit var driverA: JdbcSqliteDriver
    private lateinit var dbA: Database
    private lateinit var driverB: JdbcSqliteDriver
    private lateinit var dbB: Database
    private lateinit var driverBase: JdbcSqliteDriver
    private lateinit var dbBase: Database

    @BeforeTest
    fun setUp() {
        driverA = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        dbA = createDatabaseForDriver(driverA)

        driverB = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        dbB = createDatabaseForDriver(driverB)

        driverBase = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        dbBase = createDatabaseForDriver(driverBase)
    }

    @Test
    fun testFoodUnitSyncHandlersBootstrapAndMerge() {
        // Insert custom food unit on dbA
        dbA.foodUnitQueries.insert("unit-custom", "CustomUnit", "cu", 0L, 1000L)

        // Bootstrap from dbA to dbB
        val bootstrapStats = FoodUnitTableSyncHandler.bootstrap(sourceDb = dbA, targetDb = dbB)
        assertEquals(0, bootstrapStats.uploaded)
        assertEquals(1, bootstrapStats.downloaded)

        val unitsOnB = dbB.foodUnitQueries.selectAll().executeAsList()
        assertTrue(unitsOnB.any { it.id == "unit-custom" && it.name == "CustomUnit" })

        // 3-way merge with update on dbA and keep on dbB
        dbBase.foodUnitQueries.insert("unit-custom", "CustomUnit", "cu", 0L, 1000L)
        dbA.foodUnitQueries.update("CustomUnitUpdated", "cu", 0L, 2000L, "unit-custom")

        val mergeStats = FoodUnitTableSyncHandler.threeWayMerge(baseDb = dbBase, localDb = dbA, remoteDb = dbB)
        assertEquals(1, mergeStats.uploaded) // remote updated
        assertEquals(0, mergeStats.downloaded)

        val updatedUnitOnB = dbB.foodUnitQueries.selectById("unit-custom").executeAsOneOrNull()
        assertNotNull(updatedUnitOnB)
        assertEquals("CustomUnitUpdated", updatedUnitOnB.name)
    }

    @Test
    fun testFoodItemSyncHandlers() {
        // Insert master food on dbA
        dbA.foodItemQueries.insertWithIdentity(
            id = "food-1",
            name = "Oatmeal",
            brand = "Quaker",
            description = "Rolled oats",
            sourceFdcId = "sr-test-171688",
            sourceProvider = "usda",
            sourceItemId = "sr-test-171688",
            defaultPortionId = null,
            updated_at = 1000L
        )

        // Union merge
        val stats = FoodItemTableSyncHandler.unionMerge(localDb = dbA, remoteDb = dbB)
        assertEquals(1, stats.uploaded)
        assertEquals(0, stats.downloaded)

        val foodOnB = dbB.foodItemQueries.selectById("food-1").executeAsOneOrNull()
        assertNotNull(foodOnB)
        assertEquals("Oatmeal", foodOnB.name)
        assertEquals("Rolled oats", foodOnB.description)
        assertEquals("sr-test-171688", foodOnB.sourceFdcId)
        assertEquals("usda", foodOnB.sourceProvider)
        assertEquals("sr-test-171688", foodOnB.sourceItemId)

        // Delete on dbA in 3-way merge
        dbBase.foodItemQueries.insertWithIdentity(
            id = "food-1",
            name = "Oatmeal",
            brand = "Quaker",
            description = "Rolled oats",
            sourceFdcId = "sr-test-171688",
            sourceProvider = "usda",
            sourceItemId = "sr-test-171688",
            defaultPortionId = null,
            updated_at = 1000L
        )
        FoodItemTableSyncHandler.delete(dbA, "food-1")

        val threeWayStats = FoodItemTableSyncHandler.threeWayMerge(baseDb = dbBase, localDb = dbA, remoteDb = dbB)
        assertEquals(1, threeWayStats.uploaded)
        assertNull(dbB.foodItemQueries.selectById("food-1").executeAsOneOrNull())
    }

    @Test
    fun testMealEntrySyncHandlers() {
        listOf(dbA, dbB, dbBase).forEach(DefaultNutrientData::ensureSeedData)
        // Insert meal entry on dbA
        dbA.mealEntryQueries.insert(
            id = "meal-1",
            date = "2026-09-30",
            mealTime = "BREAKFAST",
            foodId = "food-1",
            foodPortionId = "portion-logical-1",
            foodName = "Oatmeal",
            foodDescription = "Rolled oats",
            brand = "Quaker",
            portionLabelSnapshot = "Serving",
            portionQuantitySnapshot = 1.0,
            portionMeasureUnitIdSnapshot = "unit-cup",
            portionMeasureUnitNameSnapshot = "Cup",
            portionMeasureUnitAbbreviationSnapshot = "cup",
            portionMultiplier = 1.5,
            updated_at = 1000L,
            totalCaloriesSnapshot = 225.0
        )

        val stats = MealEntryTableSyncHandler.unionMerge(localDb = dbA, remoteDb = dbB)
        assertEquals(1, stats.uploaded)
        assertEquals(0, stats.downloaded)

        val mealOnB = dbB.mealEntryQueries.selectById("meal-1").executeAsOneOrNull()
        assertNotNull(mealOnB)
        assertEquals("2026-09-30", mealOnB.date)
        assertEquals("BREAKFAST", mealOnB.mealTime)
        assertEquals("portion-logical-1", mealOnB.foodPortionId)
        assertEquals("Cup", mealOnB.portionMeasureUnitNameSnapshot)
        assertEquals(225.0, mealOnB.totalCaloriesSnapshot)
    }

    @Test
    fun testFoodNutrientSyncHandler() {
        listOf(dbA, dbB, dbBase).forEach(DefaultNutrientData::ensureSeedData)
        dbA.foodItemQueries.insertWithSource(
            id = "food-nutrient-sync",
            name = "Synced food",
            brand = null,
            description = null,
            sourceFdcId = null,
            defaultPortionId = "portion-nutrient-sync",
            updated_at = 1000L
        )
        dbA.foodPortionQueries.insert(
            id = "portion-nutrient-sync",
            foodItemId = "food-nutrient-sync",
            label = "Serving",
            quantity = 1.0,
            foodUnitId = "unit-each",
            basisPortionId = null,
            multiplier = null,
            updated_at = 1000L
        )
        dbA.foodNutrientQueries.insert(
            id = "food-nutrient-row-sync",
            foodPortionId = "portion-nutrient-sync",
            nutrientTypeId = DefaultNutrientData.ENERGY_TYPE_ID,
            nutrientUnitId = DefaultNutrientData.ENERGY_UNIT_ID,
            value_ = 135.0,
            provenanceId = DefaultNutrientData.USER_PROVENANCE_ID,
            updated_at = 1000L
        )

        FoodItemTableSyncHandler.unionMerge(localDb = dbA, remoteDb = dbB)
        FoodPortionTableSyncHandler.unionMerge(localDb = dbA, remoteDb = dbB)
        val stats = FoodNutrientTableSyncHandler.unionMerge(localDb = dbA, remoteDb = dbB)

        assertEquals(1, stats.uploaded)
        assertEquals(0, stats.downloaded)
        val nutrientOnB = dbB.foodNutrientQueries.selectByFoodPortionId("portion-nutrient-sync")
            .executeAsList().single()
        assertEquals(135.0, nutrientOnB.value_)
    }

    @Test
    fun testSyncDeletionOfBasisPortionRemovesDerivedPortionsAndNutrients() {
        dbA.foodItemQueries.insert(
            id = "food-portion-delete",
            name = "Food with portions",
            brand = null,
            description = null,
            defaultPortionId = "portion-basis-delete",
            updated_at = 100L
        )
        dbA.foodPortionQueries.insert(
            id = "portion-basis-delete",
            foodItemId = "food-portion-delete",
            label = "Serving",
            quantity = 1.0,
            foodUnitId = "unit-each",
            basisPortionId = null,
            multiplier = null,
            updated_at = 100L
        )
        dbA.foodPortionQueries.insert(
            id = "portion-derived-delete",
            foodItemId = "food-portion-delete",
            label = "Package",
            quantity = 2.0,
            foodUnitId = "unit-each",
            basisPortionId = "portion-basis-delete",
            multiplier = 2.0,
            updated_at = 100L
        )
        dbA.foodNutrientQueries.insert(
            id = "food-nutrient-basis-delete",
            foodPortionId = "portion-basis-delete",
            nutrientTypeId = DefaultNutrientData.ENERGY_TYPE_ID,
            nutrientUnitId = DefaultNutrientData.ENERGY_UNIT_ID,
            value_ = 100.0,
            provenanceId = "provenance-user",
            updated_at = 100L
        )

        FoodPortionTableSyncHandler.delete(dbA, "portion-basis-delete")

        assertTrue(dbA.foodPortionQueries.selectByFoodItemId("food-portion-delete").executeAsList().isEmpty())
        assertTrue(dbA.foodNutrientQueries.selectByFoodPortionId("portion-basis-delete").executeAsList().isEmpty())
    }

    @Test
    fun testThreeWaySyncDoesNotRestoreDerivedPortionAfterBasisDeletion() {
        listOf(dbBase, dbA, dbB).forEach { database ->
            database.foodItemQueries.insert(
                id = "food-portion-conflict",
                name = "Food with portion conflict",
                brand = null,
                description = null,
                defaultPortionId = null,
                updated_at = 100L
            )
            database.foodPortionQueries.insert(
                id = "portion-basis-conflict",
                foodItemId = "food-portion-conflict",
                label = "Serving",
                quantity = 1.0,
                foodUnitId = "unit-each",
                basisPortionId = null,
                multiplier = null,
                updated_at = 100L
            )
            database.foodPortionQueries.insert(
                id = "portion-derived-conflict",
                foodItemId = "food-portion-conflict",
                label = "Package",
                quantity = 2.5,
                foodUnitId = "unit-each",
                basisPortionId = "portion-basis-conflict",
                multiplier = 2.5,
                updated_at = 100L
            )
        }

        FoodPortionTableSyncHandler.delete(dbA, "portion-basis-conflict")
        dbB.foodPortionQueries.update(
            foodItemId = "food-portion-conflict",
            label = "Edited package",
            quantity = 2.5,
            foodUnitId = "unit-each",
            basisPortionId = "portion-basis-conflict",
            multiplier = 2.5,
            updated_at = 200L,
            id = "portion-derived-conflict"
        )

        val stats = FoodPortionTableSyncHandler.threeWayMerge(dbBase, dbA, dbB)

        assertEquals(1, stats.uploaded)
        listOf(dbA, dbB).forEach { database ->
            assertTrue(database.foodPortionQueries.selectByFoodItemId("food-portion-conflict")
                .executeAsList().isEmpty())
        }
    }

    @Test
    fun testThreeWaySyncDoesNotCreateNestedPortionWhenBasisHasConcurrentDependent() {
        listOf(dbBase, dbA, dbB).forEach { database ->
            database.foodItemQueries.insert(
                id = "food-nested-portion-conflict",
                name = "Food with nested portion conflict",
                brand = null,
                description = null,
                defaultPortionId = null,
                updated_at = 100L
            )
            database.foodPortionQueries.insert(
                id = "portion-reference-conflict",
                foodItemId = "food-nested-portion-conflict",
                label = "100 g",
                quantity = 100.0,
                foodUnitId = "unit-each",
                basisPortionId = null,
                multiplier = null,
                updated_at = 100L
            )
            database.foodPortionQueries.insert(
                id = "portion-serving-conflict",
                foodItemId = "food-nested-portion-conflict",
                label = "Serving",
                quantity = 32.0,
                foodUnitId = "unit-each",
                basisPortionId = null,
                multiplier = null,
                updated_at = 100L
            )
            database.foodPortionQueries.insert(
                id = "portion-package-conflict",
                foodItemId = "food-nested-portion-conflict",
                label = "Package",
                quantity = 2.5,
                foodUnitId = "unit-each",
                basisPortionId = "portion-serving-conflict",
                multiplier = 2.5,
                updated_at = 100L
            )
        }

        FoodPortionTableSyncHandler.delete(dbA, "portion-package-conflict")
        dbA.foodPortionQueries.update(
            foodItemId = "food-nested-portion-conflict",
            label = "Serving",
            quantity = 32.0,
            foodUnitId = "unit-each",
            basisPortionId = "portion-reference-conflict",
            multiplier = 0.32,
            updated_at = 200L,
            id = "portion-serving-conflict"
        )
        dbB.foodPortionQueries.update(
            foodItemId = "food-nested-portion-conflict",
            label = "Edited package",
            quantity = 2.5,
            foodUnitId = "unit-each",
            basisPortionId = "portion-serving-conflict",
            multiplier = 2.5,
            updated_at = 200L,
            id = "portion-package-conflict"
        )

        FoodPortionTableSyncHandler.threeWayMerge(dbBase, dbA, dbB)

        val localServing = dbA.foodPortionQueries.selectById("portion-serving-conflict").executeAsOne()
        assertEquals("portion-reference-conflict", localServing.basisPortionId)
        assertNull(dbA.foodPortionQueries.selectById("portion-package-conflict").executeAsOneOrNull())
        val remoteServing = dbB.foodPortionQueries.selectById("portion-serving-conflict").executeAsOne()
        assertNull(remoteServing.basisPortionId)
        assertEquals(
            "portion-serving-conflict",
            dbB.foodPortionQueries.selectById("portion-package-conflict").executeAsOne().basisPortionId
        )
    }

    @Test
    fun testNutrientSyncDoesNotCopyNutrientsWithoutTheirPortion() {
        dbA.foodItemQueries.insert(
            id = "food-orphan-nutrient-sync",
            name = "Food with nutrient",
            brand = null,
            description = null,
            defaultPortionId = null,
            updated_at = 100L
        )
        driverB.execute(null, "PRAGMA foreign_keys = OFF", 0, null)
        dbB.foodNutrientQueries.insert(
            id = "orphan-nutrient-sync",
            foodPortionId = "missing-portion-sync",
            nutrientTypeId = DefaultNutrientData.ENERGY_TYPE_ID,
            nutrientUnitId = DefaultNutrientData.ENERGY_UNIT_ID,
            value_ = 135.0,
            provenanceId = DefaultNutrientData.USER_PROVENANCE_ID,
            updated_at = 100L
        )
        driverB.execute(null, "PRAGMA foreign_keys = ON", 0, null)

        FoodNutrientTableSyncHandler.unionMerge(dbA, dbB)

        assertNull(dbA.foodNutrientQueries.selectAll().executeAsList().firstOrNull {
            it.id == "orphan-nutrient-sync"
        })
    }

    @Test
    fun testSyncDeletionOfFoodCascadesCatalogChildren() {
        listOf(dbA, dbB, dbBase).forEach { database ->
            database.foodItemQueries.insert(
                id = "food-tree-delete",
                name = "Food with linked records",
                brand = null,
                description = null,
                defaultPortionId = "portion-tree-basis",
                updated_at = 100L
            )
            database.foodCodeQueries.insert("food-tree-code", "food-tree-delete", "tree-delete-code", 100L)
            database.foodPortionQueries.insert(
                id = "portion-tree-basis",
                foodItemId = "food-tree-delete",
                label = "Serving",
                quantity = 1.0,
                foodUnitId = "unit-each",
                basisPortionId = null,
                multiplier = null,
                updated_at = 100L
            )
            database.foodPortionQueries.insert(
                id = "portion-tree-derived",
                foodItemId = "food-tree-delete",
                label = "Package",
                quantity = 2.0,
                foodUnitId = "unit-each",
                basisPortionId = "portion-tree-basis",
                multiplier = 2.0,
                updated_at = 100L
            )
            database.foodNutrientQueries.insert(
                id = "food-tree-energy",
                foodPortionId = "portion-tree-basis",
                nutrientTypeId = DefaultNutrientData.ENERGY_TYPE_ID,
                nutrientUnitId = DefaultNutrientData.ENERGY_UNIT_ID,
                value_ = 100.0,
                provenanceId = "provenance-user",
                updated_at = 100L
            )
        }

        FoodItemTableSyncHandler.delete(dbA, "food-tree-delete")
        val stats = FoodItemTableSyncHandler.threeWayMerge(baseDb = dbBase, localDb = dbA, remoteDb = dbB)

        assertEquals(1, stats.uploaded)
        assertNull(dbB.foodItemQueries.selectById("food-tree-delete").executeAsOneOrNull())
        assertTrue(dbB.foodCodeQueries.selectByFoodItemId("food-tree-delete").executeAsList().isEmpty())
        assertTrue(dbB.foodPortionQueries.selectByFoodItemId("food-tree-delete").executeAsList().isEmpty())
        assertTrue(dbB.foodNutrientQueries.selectByFoodPortionId("portion-tree-basis").executeAsList().isEmpty())
    }
}
