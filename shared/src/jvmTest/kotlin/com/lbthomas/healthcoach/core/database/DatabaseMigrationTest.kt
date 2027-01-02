package com.lbthomas.healthcoach.core.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.lbthomas.healthcoach.Database
import com.lbthomas.healthcoach.features.bloodpressure.data.BloodPressureRepository
import com.lbthomas.healthcoach.features.foodjournal.data.DefaultFoodData
import com.lbthomas.healthcoach.features.weight.data.WeightRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DatabaseMigrationTest {

    @Test
    fun testDatabaseInitializationEnablesForeignKeys() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        createDatabaseForDriver(driver)
        val foreignKeysEnabled = driver.executeQuery(
            null,
            "PRAGMA foreign_keys",
            { cursor -> QueryResult.Value(if (cursor.next().value) cursor.getLong(0) else null) },
            0,
            null
        ).value

        assertEquals(1L, foreignKeysEnabled)
    }

    @Test
    fun migrationFromV7PreservesUsdaSourceIdentity() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        driver.execute(
            null,
            "CREATE TABLE foodItem (id TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL, brand TEXT, description TEXT, defaultPortionId TEXT, updated_at INTEGER NOT NULL, sourceFdcId TEXT)",
            0
        )
        driver.execute(
            null,
            "INSERT INTO foodItem (id, name, updated_at, sourceFdcId) VALUES ('legacy-food', 'Legacy USDA food', 10, 'fdc-123')",
            0
        )

        Database.Schema.migrate(driver, 7L, 8L)

        val identity = driver.executeQuery(
            null,
            "SELECT sourceProvider, sourceItemId FROM foodItem WHERE id = 'legacy-food'",
            { cursor ->
                QueryResult.Value(if (cursor.next().value) cursor.getString(0) to cursor.getString(1) else null)
            },
            0,
            null
        ).value
        assertEquals("usda" to "fdc-123", identity)
    }

    @Test
    fun testFoodCatalogSeedUpdatesExistingRowsWithoutDeletingLocalOnlyRows() {
        val seedDriver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        val targetDriver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.create(seedDriver)
        Database.Schema.create(targetDriver)

        seedDriver.execute(
            null,
            """INSERT INTO foodItem (id, name, updated_at) VALUES ('seed-food', 'Seed v1', 10)""",
            0
        )
        targetDriver.execute(
            null,
            """INSERT INTO foodItem (id, name, updated_at) VALUES ('seed-food', 'Old seed row', 5)""",
            0
        )
        targetDriver.execute(
            null,
            """INSERT INTO foodItem (id, name, updated_at) VALUES ('local-only-food', 'Local food', 5)""",
            0
        )

        importFoodCatalogSeedRows(seedDriver, targetDriver)
        var foods = Database(targetDriver).foodItemQueries.selectAll().executeAsList().associateBy { it.id }
        assertEquals("Seed v1", foods.getValue("seed-food").name)
        assertEquals("Local food", foods.getValue("local-only-food").name)

        targetDriver.execute(
            null,
            """UPDATE foodItem SET name = 'Newer local edit', updated_at = 20 WHERE id = 'seed-food'""",
            0
        )
        importFoodCatalogSeedRows(seedDriver, targetDriver)
        foods = Database(targetDriver).foodItemQueries.selectAll().executeAsList().associateBy { it.id }
        assertEquals("Newer local edit", foods.getValue("seed-food").name)

        seedDriver.execute(
            null,
            """UPDATE foodItem SET name = 'Seed at same timestamp', updated_at = 20 WHERE id = 'seed-food'""",
            0
        )
        importFoodCatalogSeedRows(seedDriver, targetDriver)
        foods = Database(targetDriver).foodItemQueries.selectAll().executeAsList().associateBy { it.id }
        assertEquals("Seed at same timestamp", foods.getValue("seed-food").name)

        seedDriver.execute(
            null,
            """UPDATE foodItem SET name = 'Seed v2', updated_at = 30 WHERE id = 'seed-food'""",
            0
        )
        importFoodCatalogSeedRows(seedDriver, targetDriver)
        foods = Database(targetDriver).foodItemQueries.selectAll().executeAsList().associateBy { it.id }
        assertEquals("Seed v2", foods.getValue("seed-food").name)
        assertEquals("Local food", foods.getValue("local-only-food").name)
    }

    @Test
    fun testDatabaseInitializationImportsNewSeedWithoutSchemaMigrationOnlyOnce() {
        val tempDirectory = Files.createTempDirectory("pending-food-catalog-seed")
        val seedPath = tempDirectory.resolve("food-catalog-seed.db").toString()
        val seedDriver = createJdbcSqliteDriver("jdbc:sqlite:$seedPath")
        Database.Schema.create(seedDriver)
        seedDriver.execute(
            null,
            "INSERT INTO foodItem (id, name, updated_at) VALUES ('seed-food', 'Seed v1', 10)",
            0
        )
        seedDriver.close()

        val driverFactory = object : DriverFactory(tempDirectory.resolve("app").toString()) {
            override fun getFoodCatalogSeedDatabasePath(): String = seedPath
        }
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        Database.Schema.create(driver)
        val previousSeedVersion = (FOOD_CATALOG_SEED_VERSION - 1L).coerceAtLeast(0L)
        driver.execute(
            null,
            "INSERT INTO foodCatalogSeedMetadata (seedVersion, importedAt) VALUES ($previousSeedVersion, 0)",
            0
        )
        setDbVersion(driver, Database.Schema.version)

        val database = createDatabaseForDriver(driver, driverFactory)
        assertEquals(Database.Schema.version, getDbVersion(driver))
        assertEquals(FOOD_CATALOG_SEED_VERSION, getFoodCatalogSeedVersion(driver))
        assertEquals("Seed v1", database.foodItemQueries.selectById("seed-food").executeAsOne().name)

        val updatedSeedDriver = createJdbcSqliteDriver("jdbc:sqlite:$seedPath")
        updatedSeedDriver.execute(
            null,
            "UPDATE foodItem SET name = 'Seed v2', updated_at = 20 WHERE id = 'seed-food'",
            0
        )
        updatedSeedDriver.close()

        val reopenedDatabase = createDatabaseForDriver(driver, driverFactory)
        assertEquals("Seed v1", reopenedDatabase.foodItemQueries.selectById("seed-food").executeAsOne().name)
    }

    @Test
    fun testConsolidatedMigrationCopiesHistoricalCaloriesWithoutMealNutrient() {
        val driver = createLegacyV6Database()
        val database = createDatabaseForDriver(
            driver,
            DriverFactory(Files.createTempDirectory("legacy-meal-calorie-migration").toString())
        )
        val entries = database.mealEntryQueries.selectAll().executeAsList().associateBy { it.id }

        assertEquals(123.45, entries.getValue("meal-preserved").totalCaloriesSnapshot)
        assertEquals(321.0, entries.getValue("meal-linked-to-replaced-food").totalCaloriesSnapshot)
        assertEquals(45.67, entries.getValue("meal-unlinked").totalCaloriesSnapshot)
        assertNull(entries.getValue("meal-unlinked").foodId)
        assertFalse(hasMealNutrientTable(driver))
        assertTrue(hasFoodCatalogSeedMetadataTable(driver))
    }

    @Test
    fun testDriverFactoryEnablesForeignKeysForStagingConnections() {
        val tempDirectory = Files.createTempDirectory("foreign-key-driver-test").toFile()
        val driver = DriverFactory().createDriverForPath("${tempDirectory.absolutePath}/staging.db")
        try {
            val foreignKeysEnabled = driver.executeQuery(
                null,
                "PRAGMA foreign_keys",
                { cursor -> QueryResult.Value(if (cursor.next().value) cursor.getLong(0) else null) },
                0,
                null
            ).value

            assertEquals(1L, foreignKeysEnabled)
        } finally {
            driver.close()
            tempDirectory.deleteRecursively()
        }
    }

    @Test
    fun testMigrationFromV3ToV4PreservesDataAndGeneratesUuids() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)

        // Initialize schema at version 3 (weightEntry + legacy bloodPressureEntry from 2.sqm)
        driver.execute(
            null,
            """
            CREATE TABLE weightEntry (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                date TEXT NOT NULL,
                weight REAL NOT NULL
            );
            """.trimIndent(),
            0
        )

        driver.execute(
            null,
            """
            CREATE TABLE bloodPressureEntry (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                dateTime TEXT NOT NULL,
                systolic INTEGER NOT NULL,
                diastolic INTEGER NOT NULL,
                pulse INTEGER
            );
            """.trimIndent(),
            0
        )

        setDbVersion(driver, 3L)

        // Insert legacy data with auto-increment IDs
        driver.execute(
            null,
            "INSERT INTO weightEntry (date, weight) VALUES ('2026-01-10', 78.5);",
            0
        )
        driver.execute(
            null,
            "INSERT INTO weightEntry (date, weight) VALUES ('2026-01-11', 78.2);",
            0
        )
        driver.execute(
            null,
            "INSERT INTO bloodPressureEntry (dateTime, systolic, diastolic, pulse) VALUES ('2026-01-10T08:00:00Z', 120, 80, 72);",
            0
        )

        // Execute migration from 3 to 4 (runs 3.sqm)
        Database.Schema.migrate(driver, 3L, 4L)
        setDbVersion(driver, 4L)

        assertEquals(4L, getDbVersion(driver))

        val database = Database(driver)
        val weightRepo = WeightRepository(database)
        val bpRepo = BloodPressureRepository(database)

        val weightEntries = weightRepo.observeAllEntries().first()
        assertEquals(2, weightEntries.size)
        assertTrue(weightEntries.all { it.id.isNotEmpty() && it.id.length == 36 })
        assertTrue(weightEntries.all { it.updatedAt > 0L })

        val bpEntries = bpRepo.observeAllEntries().first()
        assertEquals(1, bpEntries.size)
        assertTrue(bpEntries.all { it.id.isNotEmpty() && it.id.length == 36 })
        assertEquals(120, bpEntries[0].systolic)
        assertEquals(80, bpEntries[0].diastolic)
        assertEquals(72, bpEntries[0].pulse)
        assertTrue(bpEntries[0].updatedAt > 0L)
    }

    @Test
    fun testMigrationFromV2ToV4PreservesData() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)

        // Initialize schema at version 2 (only weightEntry)
        driver.execute(
            null,
            """
            CREATE TABLE weightEntry (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                date TEXT NOT NULL,
                weight REAL NOT NULL
            );
            """.trimIndent(),
            0
        )
        setDbVersion(driver, 2L)

        driver.execute(
            null,
            "INSERT INTO weightEntry (date, weight) VALUES ('2026-01-10', 75.0);",
            0
        )

        // Execute migration from 2 to 4 (runs 2.sqm then 3.sqm)
        Database.Schema.migrate(driver, 2L, 4L)
        setDbVersion(driver, 4L)

        val database = Database(driver)
        val weightRepo = WeightRepository(database)
        val bpRepo = BloodPressureRepository(database)

        val weightEntries = weightRepo.observeAllEntries().first()
        assertEquals(1, weightEntries.size)
        assertEquals("2026-01-10", weightEntries[0].date.toString())
        assertEquals(75.0, weightEntries[0].weight)
        assertTrue(weightEntries[0].id.isNotEmpty() && weightEntries[0].id.length == 36)

        // Verify bloodPressureEntry table was created by 2.sqm and migrated by 3.sqm
        val bpEntries = bpRepo.observeAllEntries().first()
        assertEquals(0, bpEntries.size)
    }

    @Test
    fun testSchemaVersionIsEightOnCreation() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        assertEquals(8L, Database.Schema.version)

        Database.Schema.create(driver)
        setDbVersion(driver, Database.Schema.version)
        assertEquals(8L, getDbVersion(driver))
    }

    @Test
    fun testMigrationFromV6PreservesFoodAndMealDataAndIsDeterministic() {
        val firstDriver = createLegacyV6Database()
        val secondDriver = createLegacyV6Database()
        val firstDriverFactory = DriverFactory(Files.createTempDirectory("first-food-catalog-migration").toString())
        val firstDb = createDatabaseForDriver(
            firstDriver,
            firstDriverFactory
        )
        val secondDb = createDatabaseForDriver(
            secondDriver,
            DriverFactory(Files.createTempDirectory("second-food-catalog-migration").toString())
        )
        val portionLabels = firstDb.portionLabelQueries.selectAll().executeAsList().map { it.label }.toSet()
        assertTrue(portionLabels.containsAll(setOf(
            "Carton", "Cube", "Small", "Medium", "Large", "Extra Large", "Mashed", "Pot", "Packet", "Leaf", "Head", "100 g"
        )))
        val seedCounts = firstDriverFactory.bundledFoodCatalogCounts()
        val foods = firstDb.foodItemQueries.selectAll().executeAsList().associateBy { it.id }
        assertEquals(seedCounts.foods + 3, foods.size)
        assertFalse("food-usda-0001" in foods)
        assertEquals("food-portion-legacy-food-unique", foods.getValue("food-unique").defaultPortionId)
        val replacement = foods.values.single { it.name == "Chicken Breast (Boneless, Skinless, Cooked)" }
        assertNotEquals("food-usda-0001", replacement.id)
        assertTrue(replacement.id in foods)
        assertNotNull(replacement.sourceFdcId)
        val manualFoodId = "01a2aeb0-1b82-73ea-b1fb-747ab8cbb512"
        assertEquals("Black Forest Ham & Swiss Cheese Stuffed Croissant", foods.getValue(manualFoodId).name)
        assertEquals(1798227739125L, foods.getValue(manualFoodId).updated_at)

        val portions = firstDb.foodPortionQueries.selectAll().executeAsList().associateBy { it.foodItemId }
        assertEquals(seedCounts.portions + 3, firstDb.foodPortionQueries.selectAll().executeAsList().size)
        assertEquals(seedCounts.nutrients + 3, firstDb.foodNutrientQueries.selectAll().executeAsList().size)
        assertEquals("Each", portions.getValue("food-unique").label)
        assertEquals(1.0, portions.getValue("food-unique").quantity)
        assertEquals("unit-each", portions.getValue("food-unique").foodUnitId)
        assertEquals(100L, portions.getValue("food-unique").updated_at)
        assertEquals("Slice", portions.getValue("food-duplicate-a").label)
        assertEquals(null, portions.getValue("food-duplicate-a").quantity)
        assertEquals(null, portions.getValue("food-duplicate-a").foodUnitId)
        assertEquals("legacy-food-unit-6f7468657220756e6974", portions.getValue("food-duplicate-b").foodUnitId)
        assertEquals(null, firstDb.foodUnitQueries.selectByName("Slice").executeAsOneOrNull())
        val manualPortion = firstDb.foodPortionQueries.selectAll().executeAsList()
            .single { it.id == "01a2aeae-5838-7162-9fae-233002fabfc1" }
        assertEquals(manualFoodId, manualPortion.foodItemId)
        assertEquals("Serving", manualPortion.label)
        assertEquals(1798227739125L, manualPortion.updated_at)

        val uniqueCode = firstDb.foodCodeQueries.selectByValue("000987654321").executeAsOne()
        assertEquals("food-unique", uniqueCode.foodItemId)
        assertEquals(100L, uniqueCode.updated_at)
        val replacedCode = firstDb.foodCodeQueries.selectByValue("000111222333").executeAsOne()
        assertEquals(replacement.id, replacedCode.foodItemId)
        assertEquals(manualFoodId, firstDb.foodCodeQueries.selectByValue("4069365759479").executeAsOne().foodItemId)
        assertEquals(seedCounts.foodCodes + 2, firstDb.foodCodeQueries.selectAll().executeAsList().size)

        val conflicts = firstDb.foodCodeConflictQueries.selectByValue("000123456789").executeAsList()
        assertEquals(setOf("food-duplicate-a", "food-duplicate-b"), conflicts.map { it.foodItemId }.toSet())
        assertEquals(200L, conflicts.first { it.foodItemId == "food-duplicate-a" }.updated_at)

        val energy = firstDb.foodNutrientQueries.selectByFoodPortionId("food-portion-legacy-food-unique")
            .executeAsOne()
        assertEquals("nutrient-energy", energy.nutrientTypeId)
        assertEquals(95.0, energy.value_)
        assertEquals("provenance-user", energy.provenanceId)
        assertEquals(100L, energy.updated_at)
        val manualEnergy = firstDb.foodNutrientQueries.selectByFoodPortionId(manualPortion.id)
            .executeAsList().single { it.nutrientTypeId == "nutrient-energy" }
        assertEquals(260.0, manualEnergy.value_)
        assertEquals("provenance-user", manualEnergy.provenanceId)

        val meal = firstDb.mealEntryQueries.selectById("meal-preserved").executeAsOne()
        assertEquals("Each", meal.portionLabelSnapshot)
        assertEquals(1.0, meal.portionQuantitySnapshot)
        assertEquals(null, meal.portionMeasureUnitIdSnapshot)
        assertEquals(null, meal.portionMeasureUnitNameSnapshot)
        assertEquals(null, meal.portionMeasureUnitAbbreviationSnapshot)
        assertEquals(null, meal.foodPortionId)
        assertEquals("Historical Food Snapshot", meal.foodName)
        assertEquals(300L, meal.updated_at)
        assertEquals(123.45, meal.totalCaloriesSnapshot)
        val relinkedMeal = firstDb.mealEntryQueries.selectById("meal-linked-to-replaced-food").executeAsOne()
        assertEquals(replacement.id, relinkedMeal.foodId)
        assertNull(relinkedMeal.foodPortionId)
        assertEquals("Legacy food snapshot", relinkedMeal.foodName)
        assertEquals(321.0, relinkedMeal.totalCaloriesSnapshot)
        assertFalse(hasMealNutrientTable(firstDriver))
        assertFalse(hasMealNutrientTable(secondDriver))

        assertEquals(
            firstDb.foodPortionQueries.selectAll().executeAsList().map { it.id to it.updated_at },
            secondDb.foodPortionQueries.selectAll().executeAsList().map { it.id to it.updated_at }
        )
        assertEquals(
            firstDb.foodNutrientQueries.selectAll().executeAsList().map { it.id to it.value_ },
            secondDb.foodNutrientQueries.selectAll().executeAsList().map { it.id to it.value_ }
        )
        assertEquals(
            firstDb.foodCodeConflictQueries.selectAll().executeAsList().map { it.id to it.value_ },
            secondDb.foodCodeConflictQueries.selectAll().executeAsList().map { it.id to it.value_ }
        )
        assertEquals(
            firstDb.mealEntryQueries.selectAll().executeAsList()
                .map { it.id to it.totalCaloriesSnapshot },
            secondDb.mealEntryQueries.selectAll().executeAsList()
                .map { it.id to it.totalCaloriesSnapshot }
        )
    }

    @Test
    fun testSingleMigrationCreatesIndexesAndCascadeRelationships() {
        val driver = createLegacyV6Database()
        val database = createDatabaseForDriver(
            driver,
            DriverFactory(Files.createTempDirectory("single-food-catalog-migration").toString())
        )

        val indexes = driver.executeQuery(
            null,
            "SELECT name FROM sqlite_master WHERE type = 'index' AND name IN (" +
                "'foodItem_name_idx', 'foodPortion_foodItemId_label_idx', " +
                "'foodCode_foodItemId_value_idx', 'mealEntry_foodId_updatedAt_idx')",
            { cursor ->
                val names = mutableSetOf<String>()
                while (cursor.next().value) names += requireNotNull(cursor.getString(0))
                QueryResult.Value(names)
            },
            0,
            null
        ).value

        assertEquals(
            setOf(
                "foodItem_name_idx",
                "foodPortion_foodItemId_label_idx",
                "foodCode_foodItemId_value_idx",
                "mealEntry_foodId_updatedAt_idx"
            ),
            indexes
        )

        database.mealEntryQueries.delete("meal-preserved")
        assertFalse(hasMealNutrientTable(driver))

        database.foodItemQueries.delete("food-unique")
        assertTrue(database.foodPortionQueries.selectByFoodItemId("food-unique").executeAsList().isEmpty())
        assertTrue(database.foodCodeQueries.selectByFoodItemId("food-unique").executeAsList().isEmpty())
        assertTrue(
            database.foodNutrientQueries.selectByFoodPortionId("food-portion-legacy-food-unique")
                .executeAsList().isEmpty()
        )

        database.foodItemQueries.delete("food-duplicate-a")
        assertEquals(
            listOf("food-duplicate-b"),
            database.foodCodeConflictQueries.selectByValue("000123456789").executeAsList().map { it.foodItemId }
        )
    }

    @Test
    fun testMigrationFromV4ToLatestCreatesFoodJournalTablesAndSeedsUnits() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)

        // Initialize schema at version 4 (UUID weightEntry and bloodPressureEntry)
        driver.execute(
            null,
            """
            CREATE TABLE weightEntry (
                id TEXT PRIMARY KEY NOT NULL,
                date TEXT NOT NULL,
                weight REAL NOT NULL,
                updated_at INTEGER NOT NULL
            );
            """.trimIndent(),
            0
        )

        driver.execute(
            null,
            """
            CREATE TABLE bloodPressureEntry (
                id TEXT PRIMARY KEY NOT NULL,
                dateTime TEXT NOT NULL,
                systolic INTEGER NOT NULL,
                diastolic INTEGER NOT NULL,
                pulse INTEGER,
                updated_at INTEGER NOT NULL
            );
            """.trimIndent(),
            0
        )

        setDbVersion(driver, 4L)

        val driverFactory = DriverFactory(Files.createTempDirectory("v4-food-catalog-migration").toString())
        val database = createDatabaseForDriver(driver, driverFactory)
        assertEquals(Database.Schema.version, getDbVersion(driver))
        val units = database.foodUnitQueries.selectAll().executeAsList()
        assertTrue(units.size >= DefaultFoodData.DefaultUnits.size)
        assertTrue(units.map { it.name }.containsAll(DefaultFoodData.DefaultUnits.map { it.name }))
        assertTrue(units.any { it.name == "Each" })
        assertTrue(units.any { it.name == "Piece" })
        assertTrue(units.none { it.name.equals("Slice", ignoreCase = true) })
        assertTrue(units.any { it.name == "Cup" })
        assertTrue(units.any { it.name == "oz" })
        assertTrue(units.any { it.name == "grams" })
        assertTrue(units.any { it.name == "Tablespoon" })
        assertTrue(units.any { it.name == "Teaspoon" })
        assertTrue(units.any { it.name == "Lbs" })
        assertTrue(units.any { it.name == "Package" })

        // Check foodItem and mealEntry can be queried
        val foodItems = database.foodItemQueries.selectAll().executeAsList()
        assertEquals(driverFactory.bundledFoodCatalogCounts().foods, foodItems.size)
        assertTrue(foodItems.none { it.id.startsWith("food-usda-") })

        val mealEntries = database.mealEntryQueries.selectAll().executeAsList()
        assertEquals(0, mealEntries.size)
    }

    @Test
    fun testMigrationFromV5ToV6CreatesProfileSettingTable() = runBlocking {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)

        // Initialize schema at version 4 (UUID weightEntry and bloodPressureEntry)
        driver.execute(
            null,
            """
            CREATE TABLE weightEntry (
                id TEXT PRIMARY KEY NOT NULL,
                date TEXT NOT NULL,
                weight REAL NOT NULL,
                updated_at INTEGER NOT NULL
            );
            """.trimIndent(),
            0
        )

        driver.execute(
            null,
            """
            CREATE TABLE bloodPressureEntry (
                id TEXT PRIMARY KEY NOT NULL,
                dateTime TEXT NOT NULL,
                systolic INTEGER NOT NULL,
                diastolic INTEGER NOT NULL,
                pulse INTEGER,
                updated_at INTEGER NOT NULL
            );
            """.trimIndent(),
            0
        )

        setDbVersion(driver, 4L)

        // Migrate 4 -> 5 (runs 4.sqm)
        Database.Schema.migrate(driver, 4L, 5L)
        setDbVersion(driver, 5L)

        // Migrate 5 -> 6 (runs 5.sqm)
        Database.Schema.migrate(driver, 5L, 6L)
        setDbVersion(driver, 6L)

        assertEquals(6L, getDbVersion(driver))

        val database = Database(driver)
        val initialSettings = database.profileSettingQueries.selectAll().executeAsList()
        assertEquals(0, initialSettings.size)

        database.profileSettingQueries.insertOrUpdate("user_name", "Alice", 1000L)
        val alice = database.profileSettingQueries.selectByKey("user_name").executeAsOneOrNull()
        assertEquals("user_name", alice?.key)
        assertEquals("Alice", alice?.value_)
        assertEquals(1000L, alice?.updated_at)
    }

    private fun hasMealNutrientTable(driver: JdbcSqliteDriver): Boolean = driver.executeQuery(
        null,
        "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'mealNutrient'",
        { cursor -> QueryResult.Value(cursor.next().value) },
        0,
        null
    ).value

    private fun hasFoodCatalogSeedMetadataTable(driver: JdbcSqliteDriver): Boolean = driver.executeQuery(
        null,
        "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'foodCatalogSeedMetadata'",
        { cursor -> QueryResult.Value(cursor.next().value) },
        0,
        null
    ).value

    private fun createLegacyV6Database(): JdbcSqliteDriver {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        driver.execute(
            null,
            """
            CREATE TABLE weightEntry (
                id TEXT PRIMARY KEY NOT NULL,
                date TEXT NOT NULL,
                weight REAL NOT NULL,
                updated_at INTEGER NOT NULL
            );
            """.trimIndent(),
            0
        )
        driver.execute(
            null,
            """
            CREATE TABLE bloodPressureEntry (
                id TEXT PRIMARY KEY NOT NULL,
                dateTime TEXT NOT NULL,
                systolic INTEGER NOT NULL,
                diastolic INTEGER NOT NULL,
                pulse INTEGER,
                updated_at INTEGER NOT NULL
            );
            """.trimIndent(),
            0
        )
        setDbVersion(driver, 4L)
        Database.Schema.migrate(driver, 4L, 6L)
        setDbVersion(driver, 6L)

        driver.execute(
            null,
            """
            INSERT INTO foodItem (id, name, brand, upc, description, unitName, unitQuantity, caloriesPerUnit, updated_at)
            VALUES ('food-unique', 'Apple', NULL, '000987654321', 'Fresh', 'Each', 1.0, 95.0, 100);
            """.trimIndent(),
            0
        )
        driver.execute(
            null,
            """
            INSERT INTO foodItem (id, name, brand, upc, description, unitName, unitQuantity, caloriesPerUnit, updated_at)
            VALUES ('food-duplicate-a', 'Food A', 'Brand', '000123456789', NULL, 'Slice', 2.0, 140.0, 200);
            """.trimIndent(),
            0
        )
        driver.execute(
            null,
            """
            INSERT INTO foodItem (id, name, brand, upc, description, unitName, unitQuantity, caloriesPerUnit, updated_at)
            VALUES ('food-duplicate-b', 'Food B', NULL, '000123456789', NULL, 'other unit', 1.5, 210.0, 250);
            """.trimIndent(),
            0
        )
        driver.execute(
            null,
            """
            INSERT INTO foodItem (id, name, brand, upc, description, unitName, unitQuantity, caloriesPerUnit, updated_at)
            VALUES ('food-usda-0001', 'Chicken Breast (Boneless, Skinless, Cooked)', NULL, '000111222333',
                'Legacy seed description', 'oz', 4.0, 187.0, 400);
            """.trimIndent(),
            0
        )
        driver.execute(
            null,
            """
            INSERT INTO mealEntry (
                id, date, mealTime, foodId, foodName, foodDescription, brand, unitName,
                unitQuantity, caloriesPerUnit, portionMultiplier, totalCalories, updated_at
            ) VALUES (
                'meal-preserved', '2026-03-01', 'LUNCH', 'food-unique', 'Historical Food Snapshot',
                NULL, NULL, 'Each', 1.0, 90.0, 1.5, 123.45, 300
            );
            """.trimIndent(),
            0
        )
        driver.execute(
            null,
            """
            INSERT INTO mealEntry (
                id, date, mealTime, foodId, foodName, foodDescription, brand, unitName,
                unitQuantity, caloriesPerUnit, portionMultiplier, totalCalories, updated_at
            ) VALUES (
                'meal-linked-to-replaced-food', '2026-03-02', 'DINNER', 'food-usda-0001', 'Legacy food snapshot',
                NULL, NULL, 'oz', 4.0, 80.0, 1.0, 321.0, 401
            );
            """.trimIndent(),
            0
        )
        driver.execute(
            null,
            """
            INSERT INTO mealEntry (
                id, date, mealTime, foodId, foodName, foodDescription, brand, unitName,
                unitQuantity, caloriesPerUnit, portionMultiplier, totalCalories, updated_at
            ) VALUES (
                'meal-unlinked', '2026-03-03', 'BREAKFAST', NULL, 'Historical unlinked meal',
                NULL, NULL, 'Serving', 1.0, 40.0, 1.0, 45.67, 500
            );
            """.trimIndent(),
            0
        )
        return driver
    }
}
