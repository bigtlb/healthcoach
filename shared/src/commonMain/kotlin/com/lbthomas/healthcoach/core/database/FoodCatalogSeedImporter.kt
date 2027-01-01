package com.lbthomas.healthcoach.core.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.sqldelight.db.SqlDriver
import com.lbthomas.healthcoach.Database

// Increment when the bundled food catalog seed changes, even if the database schema does not.
internal const val FOOD_CATALOG_SEED_VERSION = 3L

private val FOOD_CATALOG_TABLES = listOf(
    SeedTable("foodUnit", "id"),
    SeedTable("nutrientUnit", "id"),
    SeedTable("nutritionProvenance", "id"),
    SeedTable("nutrientType", "parentTypeId IS NOT NULL, displayOrder, id"),
    SeedTable("foodItem", "id"),
    SeedTable("foodPortion", "basisPortionId IS NOT NULL, id"),
    SeedTable("foodNutrient", "foodPortionId, nutrientTypeId"),
    SeedTable("foodCode", "value"),
    SeedTable("foodCodeConflict", "value, foodItemId")
)

internal fun getFoodCatalogSeedVersion(driver: SqlDriver): Long {
    val tableCount = queryLong(
        driver,
        "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = 'foodCatalogSeedMetadata'"
    )
    if (tableCount == 0L) return 0L
    return queryLong(driver, "SELECT COALESCE(MAX(seedVersion), 0) FROM foodCatalogSeedMetadata")
}

internal fun importFoodCatalogSeedRows(seedDriver: SqlDriver, driver: SqlDriver) {
    FOOD_CATALOG_TABLES.forEach { table ->
        copyCatalogTable(seedDriver, driver, table)
    }
}

internal fun recordFoodCatalogSeedImported(driver: SqlDriver) {
    driver.execute(
        null,
        "INSERT OR REPLACE INTO foodCatalogSeedMetadata (seedVersion, importedAt) VALUES ($FOOD_CATALOG_SEED_VERSION, 0)",
        0,
        null
    ).value
}

internal fun importFoodCatalogSeed(
    database: Database,
    driver: SqlDriver,
    seedDriver: SqlDriver,
    force: Boolean = false
) {
    if (!force && getFoodCatalogSeedVersion(driver) >= FOOD_CATALOG_SEED_VERSION) return

    database.transaction {
        if (force || getFoodCatalogSeedVersion(driver) < FOOD_CATALOG_SEED_VERSION) {
            importFoodCatalogSeedRows(seedDriver, driver)
            recordFoodCatalogSeedImported(driver)
        }
    }
}

private fun copyCatalogTable(
    seedDriver: SqlDriver,
    driver: SqlDriver,
    table: SeedTable
): Long {
    val columns = readSeedColumns(seedDriver, table.name)
    val columnNames = columns.map { it.name }
    require("id" in columnNames) { "Seed table ${table.name} has no stable id column." }
    val idColumnIndex = columnNames.indexOf("id")
    val columnList = columnNames.joinToString(", ")
    val placeholders = columns.joinToString(", ") { "?" }
    val updateColumnIndexes = columns.indices.filterNot { it == idColumnIndex }
    val updateColumns = updateColumnIndexes.map(columns::get)
    val timestampColumnIndex = columnNames.indexOf("updated_at")
    val timestampGuard = if (timestampColumnIndex >= 0) {
        " AND ${table.name}.updated_at <= ?"
    } else {
        ""
    }
    val updateSql = """
        UPDATE ${table.name}
        SET ${updateColumns.joinToString(", ") { "${it.name} = ?" }}
        WHERE id = ?$timestampGuard
    """.trimIndent()
    val insertSql = "INSERT OR IGNORE INTO ${table.name} ($columnList) VALUES ($placeholders)"

    return seedDriver.executeQuery(
        null,
        "SELECT $columnList FROM ${table.name} ORDER BY ${table.orderBy}",
        { cursor ->
            var rowCount = 0L
            while (cursor.next().value) {
                if (updateColumnIndexes.isNotEmpty()) {
                    driver.execute(
                        null,
                        updateSql,
                        updateColumnIndexes.size + 1 + if (timestampColumnIndex >= 0) 1 else 0
                    ) {
                        updateColumnIndexes.forEachIndexed { parameterIndex, columnIndex ->
                            bindValue(this, cursor, columnIndex, parameterIndex, columns[columnIndex].type)
                        }
                        val idParameterIndex = updateColumnIndexes.size
                        bindValue(this, cursor, idColumnIndex, idParameterIndex, columns[idColumnIndex].type)
                        if (timestampColumnIndex >= 0) {
                            bindValue(
                                this,
                                cursor,
                                timestampColumnIndex,
                                idParameterIndex + 1,
                                columns[timestampColumnIndex].type
                            )
                        }
                    }.value
                }
                driver.execute(null, insertSql, columns.size) {
                    columns.forEachIndexed { index, column ->
                        bindValue(this, cursor, index, index, column.type)
                    }
                }.value
                rowCount++
            }
            QueryResult.Value(rowCount)
        },
        0,
        null
    ).value
}

private fun readSeedColumns(seedDriver: SqlDriver, table: String): List<SeedColumn> = seedDriver.executeQuery(
    null,
    "PRAGMA table_info($table)",
    { cursor ->
        QueryResult.Value(
            buildList {
                while (cursor.next().value) {
                    val name = cursor.getString(1) ?: error("Seed table $table has an unnamed column.")
                    val declaredType = cursor.getString(2)?.uppercase()
                        ?: error("Seed table $table.$name has no declared type.")
                    val type = when {
                        declaredType.startsWith("TEXT") -> SeedValueType.TEXT
                        declaredType.startsWith("INTEGER") -> SeedValueType.INTEGER
                        declaredType.startsWith("REAL") -> SeedValueType.REAL
                        else -> error("Seed table $table.$name has unsupported type $declaredType.")
                    }
                    add(SeedColumn(name, type))
                }
            }
        )
    },
    0,
    null
).value.also { columns -> require(columns.isNotEmpty()) { "Seed table $table does not exist." } }

private data class SeedTable(val name: String, val orderBy: String)

private data class SeedColumn(val name: String, val type: SeedValueType)

private enum class SeedValueType {
    TEXT,
    INTEGER,
    REAL
}

private fun bindValue(
    statement: SqlPreparedStatement,
    cursor: SqlCursor,
    columnIndex: Int,
    parameterIndex: Int,
    type: SeedValueType
) {
    when (type) {
        SeedValueType.TEXT -> statement.bindString(parameterIndex, cursor.getString(columnIndex))
        SeedValueType.INTEGER -> statement.bindLong(parameterIndex, cursor.getLong(columnIndex))
        SeedValueType.REAL -> statement.bindDouble(parameterIndex, cursor.getDouble(columnIndex))
    }
}

private fun queryLong(driver: SqlDriver, sql: String): Long = driver.executeQuery(
    null,
    sql,
    { cursor: SqlCursor -> QueryResult.Value(if (cursor.next().value) cursor.getLong(0) else null) },
    0,
    null
).value ?: 0L
