package com.lbthomas.healthcoach.core.database

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.lbthomas.healthcoach.Database
import com.lbthomas.healthcoach.shared.R
import java.io.File
import java.util.zip.GZIPInputStream

actual open class DriverFactory(private val context: Context) {
    actual open fun createDriver(): SqlDriver {
        return AndroidSqliteDriver(
            schema = Database.Schema,
            context = context,
            name = "healthcoach.db",
            callback = object : AndroidSqliteDriver.Callback(Database.Schema) {
                override fun onConfigure(db: SupportSQLiteDatabase) {
                    super.onConfigure(db)
                    db.setForeignKeyConstraintsEnabled(true)
                }
            }
        )
            .also(::configureForeignKeyConstraints)
    }

    actual open fun createDriverForPath(dbFilePath: String): SqlDriver {
        return AndroidSqliteDriver(
            schema = Database.Schema,
            context = context,
            name = dbFilePath,
            callback = object : AndroidSqliteDriver.Callback(Database.Schema) {
                override fun onConfigure(db: SupportSQLiteDatabase) {
                    super.onConfigure(db)
                    db.setForeignKeyConstraintsEnabled(true)
                }
            }
        )
            .also(::configureForeignKeyConstraints)
    }

    actual open fun createFoodCatalogSeedDriver(dbFilePath: String): SqlDriver {
        return AndroidSqliteDriver(
            schema = Database.Schema,
            context = context,
            name = dbFilePath,
            callback = object : AndroidSqliteDriver.Callback(Database.Schema) {
                override fun onCreate(db: SupportSQLiteDatabase) = Unit
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }
        )
    }

    actual open fun getDatabaseDirectory(): String {
        return context.getDatabasePath("healthcoach.db").parentFile?.absolutePath ?: context.filesDir.absolutePath
    }

    actual open fun getDatabaseFilePath(): String {
        return context.getDatabasePath("healthcoach.db").absolutePath
    }

    actual open fun getFoodCatalogSeedDatabasePath(): String {
        val directory = File(context.cacheDir, "food-catalog-seed")
        directory.mkdirs()
        val seedFile = File(directory, "food-catalog-seed-v$FOOD_CATALOG_SEED_VERSION.db")
        if (!seedFile.exists() || seedFile.length() == 0L) {
            val temporaryFile = File.createTempFile("food-catalog-seed-", ".tmp", directory)
            try {
                GZIPInputStream(context.resources.openRawResource(R.raw.food_catalog_seed)).use { input ->
                    temporaryFile.outputStream().use(input::copyTo)
                }
                if (!temporaryFile.renameTo(seedFile)) {
                    seedFile.delete()
                    check(temporaryFile.renameTo(seedFile)) { "Unable to prepare the bundled food catalog seed." }
                }
            } finally {
                temporaryFile.delete()
            }
        }
        return seedFile.absolutePath
    }
}

actual fun createDbFolder(): String = "."
