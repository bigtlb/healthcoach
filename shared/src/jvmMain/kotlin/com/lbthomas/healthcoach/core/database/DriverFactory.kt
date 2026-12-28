package com.lbthomas.healthcoach.core.database

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties
import java.util.zip.GZIPInputStream
import kotlin.io.path.Path
import kotlin.io.path.createDirectories

actual open class DriverFactory(private val customDbFolder: String? = null) {
    actual open fun createDriver(): SqlDriver {
        val dbFolder = customDbFolder ?: createDbFolder()
        return createJdbcSqliteDriver("jdbc:sqlite:${dbFolder}/healthcoach.db")
            .also(::configureForeignKeyConstraints)
    }

    actual open fun createDriverForPath(dbFilePath: String): SqlDriver {
        return createJdbcSqliteDriver("jdbc:sqlite:${dbFilePath}")
            .also(::configureForeignKeyConstraints)
    }

    actual open fun createFoodCatalogSeedDriver(dbFilePath: String): SqlDriver {
        return createJdbcSqliteDriver("jdbc:sqlite:${dbFilePath}")
    }

    actual open fun getDatabaseDirectory(): String {
        return customDbFolder ?: createDbFolder()
    }

    actual open fun getDatabaseFilePath(): String {
        return "${getDatabaseDirectory()}/healthcoach.db"
    }

    actual open fun getFoodCatalogSeedDatabasePath(): String {
        val directory = Path(getDatabaseDirectory()).resolve("cache").createDirectories()
        val seedFile = directory.resolve("food-catalog-seed-v$FOOD_CATALOG_SEED_VERSION.db")
        val cacheHit = Files.exists(seedFile) && Files.size(seedFile) > 0L
        if (!cacheHit) {
            val resource = DriverFactory::class.java.classLoader
                .getResourceAsStream("food-catalog-seed.db.gz")
                ?: error("The bundled food catalog seed resource is missing.")
            val temporaryFile = Files.createTempFile(directory, "food-catalog-seed-", ".tmp")
            try {
                GZIPInputStream(resource).use { input ->
                    Files.newOutputStream(temporaryFile).use(input::copyTo)
                }
                Files.move(temporaryFile, seedFile, StandardCopyOption.REPLACE_EXISTING)
            } finally {
                Files.deleteIfExists(temporaryFile)
            }
        }
        return seedFile.toString()
    }
}

fun createJdbcSqliteDriver(databaseUrl: String): JdbcSqliteDriver = JdbcSqliteDriver(
    databaseUrl,
    Properties().apply { setProperty("foreign_keys", "true") }
)

actual fun createDbFolder(): String {
    val osName = System.getProperty("os.name", "").lowercase()
    val userHome = System.getProperty("user.home", "")
    val appName = "healthcoach"

    val baseDir = when {
        osName.contains("win") -> System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() } ?: "$userHome/AppData/Local"
        osName.contains("mac") -> "$userHome/Library/Application Support"
        else -> System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() } ?: "$userHome/.local/share"
    }

    return Path(baseDir).resolve(appName).createDirectories().toString()
}
