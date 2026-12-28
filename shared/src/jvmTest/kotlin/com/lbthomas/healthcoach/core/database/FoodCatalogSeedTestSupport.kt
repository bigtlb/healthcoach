package com.lbthomas.healthcoach.core.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver

internal data class FoodCatalogSeedCounts(
    val foods: Int,
    val portions: Int,
    val nutrients: Int,
    val foodCodes: Int
)

internal fun DriverFactory.bundledFoodCatalogCounts(): FoodCatalogSeedCounts {
    val seedDriver = createFoodCatalogSeedDriver(getFoodCatalogSeedDatabasePath())
    return try {
        FoodCatalogSeedCounts(
            foods = seedDriver.countRows("foodItem"),
            portions = seedDriver.countRows("foodPortion"),
            nutrients = seedDriver.countRows("foodNutrient"),
            foodCodes = seedDriver.countRows("foodCode")
        )
    } finally {
        seedDriver.close()
    }
}

private fun SqlDriver.countRows(table: String): Int = executeQuery(
    null,
    "SELECT COUNT(*) FROM $table",
    { cursor: SqlCursor -> QueryResult.Value(if (cursor.next().value) cursor.getLong(0) else null) },
    0,
    null
).value?.toInt() ?: 0