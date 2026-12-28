package com.lbthomas.healthcoach.generator

import com.lbthomas.healthcoach.Database
import com.lbthomas.healthcoach.core.database.DriverFactory
import com.lbthomas.healthcoach.core.database.bundledFoodCatalogCounts
import com.lbthomas.healthcoach.core.database.createJdbcSqliteDriver
import kotlinx.datetime.*
import java.io.File
import java.nio.file.Files
import kotlin.time.Clock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SampleDatabaseGeneratorTest {

    @Test
    fun generatedSampleUsesBundledCatalogAndRecentJournalDates() {
        val tempDirectory = Files.createTempDirectory("sample-database-generator-test").toFile()
        try {
            val databaseFile = File(tempDirectory, "sample.db")
            SampleDatabaseGenerator.main(arrayOf(databaseFile.absolutePath))

            val driver = createJdbcSqliteDriver("jdbc:sqlite:${databaseFile.absolutePath}")
            try {
                val database = Database(driver)
                val foodIds = database.foodItemQueries.selectAll().executeAsList().map { it.id }.toSet()
                val meals = database.mealEntryQueries.selectAll().executeAsList()
                val today = Clock.System.todayIn(TimeZone.currentSystemDefault())
                val firstDate = today.minus(DatePeriod(days = 59)).toString()

                assertEquals(
                    DriverFactory(File(tempDirectory, "seed-cache").absolutePath).bundledFoodCatalogCounts().foods,
                    foodIds.size
                )
                assertTrue("food-sr-legacy-171890" in foodIds)
                assertFalse("food-oatmeal" in foodIds)
                assertTrue(meals.isNotEmpty())
                assertTrue(meals.all { it.foodId != null && it.foodId in foodIds })
                assertEquals(firstDate, meals.minOf { it.date })
                assertEquals(today.toString(), meals.maxOf { it.date })
            } finally {
                driver.close()
            }
        } finally {
            tempDirectory.deleteRecursively()
        }
    }
}