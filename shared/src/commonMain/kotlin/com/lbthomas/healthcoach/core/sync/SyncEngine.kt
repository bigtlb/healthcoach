package com.lbthomas.healthcoach.core.sync

import app.cash.sqldelight.db.SqlDriver
import co.touchlab.kermit.Logger
import com.lbthomas.healthcoach.Database
import com.lbthomas.healthcoach.core.database.*
import com.lbthomas.healthcoach.core.sync.handlers.*
import com.lbthomas.healthcoach.core.sync.p2p.PeerDiscoveryBrowser
import com.lbthomas.healthcoach.core.utils.currentEpochMillis
import com.lbthomas.healthcoach.features.settings.data.SettingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed class SyncResult {
    data class Success(
        val message: String,
        val metadata: SyncMetadata,
        val stats: SyncStats = SyncStats()
    ) : SyncResult()
    data class ConflictResolved(val message: String, val metadata: SyncMetadata) : SyncResult()
    data class Error(val error: Throwable, val message: String) : SyncResult()
    data object Cancelled : SyncResult()
}

sealed class SchemaCompatibilityResult {
    data object Compatible : SchemaCompatibilityResult()
    data class LocalOlderThanRemote(val localVersion: Long, val remoteVersion: Long) : SchemaCompatibilityResult()
    data class LocalNewerThanRemote(val localVersion: Long, val remoteVersion: Long) : SchemaCompatibilityResult()
}

class IncompatibleSchemaException(message: String) : Exception(message)

class SyncEngine(
    private val localDatabase: Database,
    private val driverFactory: DriverFactory,
    private val settingsStore: SettingsStore? = null,
    private val discoveryBrowser: PeerDiscoveryBrowser? = null,
    private val adapterFactory: (SyncConfig, PeerDiscoveryBrowser?, ((String, Int) -> Unit)?) -> RemoteStorageAdapter =
        { config, browser, onAddressUpdated ->
            StorageAdapterFactory.createAdapter(config, browser, onAddressUpdated)
        },
    val tableHandlers: List<TableSyncHandler> = listOf(
        WeightTableSyncHandler,
        BloodPressureTableSyncHandler,
        FoodUnitTableSyncHandler,
        FoodItemTableSyncHandler,
        FoodCodeConflictTableSyncHandler,
        FoodCodeTableSyncHandler,
        FoodPortionTableSyncHandler,
        FoodNutrientTableSyncHandler,
        MealEntryTableSyncHandler,
        ProfileTableSyncHandler
    )
) {
    private val syncAttemptMutex = Mutex()

    companion object {
        private const val MAX_SYNC_RETRIES = 3
        private const val SCHEMA_COMPATIBILITY_URL =
            "https://bigtlb.github.io/healthcoach/database-schema-compatibility.html"
    }

    fun getSyncDirectory(): String {
        val baseDir = driverFactory.getDatabaseDirectory()
        val syncDir = FileUtils.joinPath(baseDir, "sync")
        FileUtils.ensureDirectoryExists(syncDir)
        return syncDir
    }

    fun getSyncedCachePath(providerType: SyncProviderType = SyncProviderType.LOCAL_FOLDER): String {
        val providerKey = providerType.name.lowercase()
        return FileUtils.joinPath(getSyncDirectory(), "synced_cache_$providerKey.db.gz")
    }

    fun getSyncedWorkingCachePath(providerType: SyncProviderType = SyncProviderType.LOCAL_FOLDER): String {
        val providerKey = providerType.name.lowercase()
        return FileUtils.joinPath(getSyncDirectory(), "synced_cache_$providerKey.db")
    }

    fun getSyncedCacheMetaPath(providerType: SyncProviderType = SyncProviderType.LOCAL_FOLDER): String {
        val providerKey = providerType.name.lowercase()
        return FileUtils.joinPath(getSyncDirectory(), "synced_cache_$providerKey.meta")
    }

    fun getTargetConfigKey(config: SyncConfig): String {
        val remoteFileName = config.remoteFileName.ifBlank { SyncConfig.DEFAULT_REMOTE_DB_NAME }.trim()
        return when (config.providerType) {
            SyncProviderType.LOCAL_FOLDER -> "LOCAL_FOLDER:${config.localFolderPath.trim()}:$remoteFileName"
            SyncProviderType.GOOGLE_DRIVE -> "GOOGLE_DRIVE:${config.googleAccountEmail.trim().lowercase()}:$remoteFileName"
            SyncProviderType.PEER_TO_PEER -> "PEER_TO_PEER:${config.peerServerHost.trim()}:${config.peerServerPort}:${config.peerServerToken.trim()}:$remoteFileName"
        }
    }

    fun hasSyncedCache(providerType: SyncProviderType): Boolean {
        val gzPath = getSyncedCachePath(providerType)
        val dbPath = getSyncedWorkingCachePath(providerType)
        return FileUtils.fileExists(gzPath) || FileUtils.fileExists(dbPath)
    }

    fun migrateLegacyCacheIfNeeded(providerType: SyncProviderType, targetKey: String) {
        val syncDir = getSyncDirectory()
        val legacyDbPath = FileUtils.joinPath(syncDir, "synced_cache.db")
        val legacyGzPath = FileUtils.joinPath(syncDir, "synced_cache.db.gz")
        val compressedCachePath = getSyncedCachePath(providerType)

        if (!hasSyncedCache(providerType)) {
            if (FileUtils.fileExists(legacyDbPath)) {
                Logger.i("Migrating legacy uncompressed synced_cache.db to $compressedCachePath")
                if (storeBaseCache(legacyDbPath, providerType, targetKey)) {
                    FileUtils.deleteFile(legacyDbPath)
                }
            } else if (FileUtils.fileExists(legacyGzPath)) {
                Logger.i("Migrating legacy synced_cache.db.gz to $compressedCachePath")
                if (storeBaseCache(legacyGzPath, providerType, targetKey, sourceIsCompressed = true)) {
                    FileUtils.deleteFile(legacyGzPath)
                }
            }
        } else {
            if (FileUtils.fileExists(legacyDbPath)) {
                FileUtils.deleteFile(legacyDbPath)
            }
            if (FileUtils.fileExists(legacyGzPath)) {
                FileUtils.deleteFile(legacyGzPath)
            }
        }
    }

    fun getRemoteStagingPath(): String = FileUtils.joinPath(getSyncDirectory(), "remote_staging.db")
    fun getMetadataPath(): String = FileUtils.joinPath(getSyncDirectory(), "sync_metadata.json")

    fun loadSyncMetadata(): SyncMetadata {
        val metadataPath = getMetadataPath()
        return if (FileUtils.fileExists(metadataPath)) {
            val jsonContent = FileUtils.calculateFileSha256(metadataPath)?.let {
                // Read metadata
                try {
                    // Load json string from disk if possible
                    null
                } catch (_: Exception) {
                    null
                }
            }
            SyncMetadata()
        } else {
            SyncMetadata()
        }
    }

    fun saveSyncMetadata(metadata: SyncMetadata) {
        val metadataPath = getMetadataPath()
        try {
            val jsonStr = SyncMetadata.toJson(metadata)
            val tempPath = "$metadataPath.tmp"
            // We can write via temporary staging or update settings store
            settingsStore?.updateSettings {
                it.copy(
                    sync = it.sync.copy(
                        lastSyncStatus = metadata.lastSyncStatus,
                        lastSyncTime = metadata.lastSyncedTimestamp,
                        lastSyncHash = metadata.lastSyncedHash,
                        lastLocalSchemaVersion = metadata.localSchemaVersion,
                        lastRemoteSchemaVersion = metadata.remoteSchemaVersion ?: it.sync.lastRemoteSchemaVersion,
                        lastSyncError = metadata.lastSyncError,
                        lastSyncFailed = metadata.lastSyncStatus.startsWith("Error")
                    )
                )
            }
        } catch (e: Exception) {
            Logger.e("Failed to persist sync metadata", e)
        }
    }

    fun checkSchemaCompatibility(stagingDriver: SqlDriver): SchemaCompatibilityResult {
        val remoteVersion = getDbVersion(stagingDriver)
        val localVersion = Database.Companion.Schema.version
        return when {
            remoteVersion > localVersion -> SchemaCompatibilityResult.LocalOlderThanRemote(localVersion, remoteVersion)
            remoteVersion < localVersion -> SchemaCompatibilityResult.LocalNewerThanRemote(localVersion, remoteVersion)
            else -> SchemaCompatibilityResult.Compatible
        }
    }

    suspend fun sync(config: SyncConfig): SyncResult {
        var retries = 0
        while (retries < MAX_SYNC_RETRIES) {
            currentCoroutineContext().ensureActive()
            val result = syncAttemptMutex.withLock {
                try {
                    executeSyncAttempt(config)
                } finally {
                    if (!FileUtils.deleteFile(getRemoteStagingPath())) {
                        Logger.w("Failed to remove temporary remote staging database")
                    }
                }
            }
            if (result !is SyncResult.ConflictResolved) {
                return result
            }
            retries++
            Logger.w("Concurrent modification detected. Retrying sync (attempt ${retries + 1}/$MAX_SYNC_RETRIES)...")
        }
        val err = "Sync failed after $MAX_SYNC_RETRIES attempts due to continuous concurrent changes."
        val metadata = SyncMetadata(
            lastSyncedTimestamp = currentEpochMillis(),
            lastSyncStatus = "Error: Conflict",
            lastSyncError = err
        )
        saveSyncMetadata(metadata)
        return SyncResult.Error(IllegalStateException(err), err)
    }

    private suspend fun executeSyncAttempt(config: SyncConfig): SyncResult {
        val adapter = adapterFactory(
            config,
            discoveryBrowser
        ) { newHost, newPort ->
                settingsStore?.updateSettings {
                    it.copy(
                        peerSync = it.peerSync.copy(
                            serverHost = newHost,
                            serverPort = newPort
                        )
                    )
                }
            }
        val remoteFileName = config.remoteFileName.ifBlank { SyncConfig.DEFAULT_REMOTE_DB_NAME }
        val providerType = config.providerType
        val compressedCachePath = getSyncedCachePath(providerType)
        val workingCachePath = getSyncedWorkingCachePath(providerType)
        val metaPath = getSyncedCacheMetaPath(providerType)
        val stagingPath = getRemoteStagingPath()
        val liveDbPath = driverFactory.getDatabaseFilePath()
        val currentTargetKey = getTargetConfigKey(config)

        try {
            currentCoroutineContext().ensureActive()
            if (!FileUtils.deleteFile(stagingPath) || FileUtils.fileExists(stagingPath)) {
                throw IllegalStateException("Could not clear a previous remote staging database.")
            }

            // 0. Invalidate cache if the target configuration for this provider has changed
            migrateLegacyCacheIfNeeded(providerType, currentTargetKey)
            if (hasSyncedCache(providerType)) {
                val savedTargetKey = FileUtils.readUtf8String(metaPath)
                if (savedTargetKey != null && savedTargetKey != currentTargetKey) {
                    Logger.i("Configuration for provider $providerType changed from '$savedTargetKey' to '$currentTargetKey'. Clearing cached base snapshot.")
                    clearLocalSyncCache(providerType)
                }
            }

            // 1. Test connection
            val connResult = adapter.testConnection()
            if (connResult.isFailure) {
                val ex = connResult.exceptionOrNull() ?: Exception("Failed to connect to storage provider")
                val msg = "Storage connection failed: ${ex.message}"
                val metadata = SyncMetadata(
                    lastSyncedTimestamp = currentEpochMillis(),
                    lastSyncStatus = "Error: Connection",
                    lastSyncError = msg
                )
                saveSyncMetadata(metadata)
                return SyncResult.Error(ex, msg)
            }

            // 2. Check if remote file exists
            val remoteMetadata = adapter.getFileMetadata(remoteFileName)

            if (remoteMetadata == null && adapter.lastOperationError != null) {
                val operationError = adapter.lastOperationError!!
                val metadata = SyncMetadata(
                    lastSyncedTimestamp = currentEpochMillis(),
                    lastSyncStatus = "Error: Remote metadata",
                    lastSyncError = operationError
                )
                saveSyncMetadata(metadata)
                return SyncResult.Error(IllegalStateException(operationError), operationError)
            }

            if (remoteMetadata == null || !remoteMetadata.exists) {
                return initialUpload(
                    adapter = adapter,
                    remoteFileName = remoteFileName,
                    liveDbPath = liveDbPath,
                    stagingPath = stagingPath,
                    providerType = providerType,
                    currentTargetKey = currentTargetKey
                )
            }

            // Remote exists: Download to staging
            val expectedHash = remoteMetadata.sha256Hash
            val stagingResult = downloadAndMigrateRemote(
                adapter = adapter,
                remoteFileName = remoteFileName,
                stagingPath = stagingPath,
                providerType = providerType,
                expectedHash = expectedHash
            )
            if (stagingResult != null) return stagingResult

            currentCoroutineContext().ensureActive()

            val syncStats = mergeStagingDatabase(
                providerType = providerType,
                stagingPath = stagingPath,
                compressedCachePath = compressedCachePath,
                workingCachePath = workingCachePath
            )

            currentCoroutineContext().ensureActive()

            // 4. Compact and atomic upload with optimistic concurrency check
            val stagingCompactDriver = driverFactory.createDriverForPath(stagingPath)
            try {
                incrementalVacuum(stagingCompactDriver)
            } catch (e: Exception) {
                Logger.w("Failed to vacuum staging database prior to upload: ${e.message}")
            } finally {
                closeSyncDriver(stagingCompactDriver, "staging compaction")
            }

            val uploadSuccess = adapter.uploadFile(stagingPath, remoteFileName, expectedHash)
            if (!uploadSuccess) {
                val operationError = adapter.lastOperationError
                if (adapter.lastUploadErrorIsSchemaMismatch) {
                    val schemaError = operationError
                        ?: "Remote storage rejected the upload because the database schemas are incompatible."
                    val metadata = SyncMetadata(
                        lastSyncedTimestamp = currentEpochMillis(),
                        lastSyncStatus = "Error: Schema Mismatch",
                        lastSyncError = schemaError,
                        remoteSchemaVersion = adapter.lastRemoteSchemaVersion
                    )
                    saveSyncMetadata(metadata)
                    return SyncResult.Error(IncompatibleSchemaException(schemaError), schemaError)
                }
                if (operationError != null) {
                    val metadata = SyncMetadata(
                        lastSyncedTimestamp = currentEpochMillis(),
                        lastSyncStatus = "Error: Upload",
                        lastSyncError = operationError
                    )
                    saveSyncMetadata(metadata)
                    return SyncResult.Error(IllegalStateException(operationError), operationError)
                }
                Logger.w("Remote file was modified concurrently during sync merge.")
                return SyncResult.ConflictResolved("Concurrent update detected; retrying merge", loadSyncMetadata())
            }

            // 5. Update persistent base cache (compressed) and configuration metadata
            storeBaseCache(stagingPath, providerType, currentTargetKey)
            val finalHash = FileUtils.calculateFileSha256(stagingPath)
            val msg = syncStats.toSummaryMessage()
            val metadata = SyncMetadata(
                lastSyncedHash = finalHash,
                lastSyncedTimestamp = currentEpochMillis(),
                lastSyncStatus = "Success (${syncStats.uploaded} uploaded, ${syncStats.downloaded} downloaded)",
                lastSyncError = null,
                localSchemaVersion = Database.Companion.Schema.version,
                remoteSchemaVersion = Database.Companion.Schema.version
            )
            saveSyncMetadata(metadata)
            Logger.i("Sync completed successfully for $providerType: $msg. Final hash: $finalHash")
            return SyncResult.Success(msg, metadata, syncStats)

        } catch (c: CancellationException) {
            Logger.i("Sync operation was cancelled")
            return SyncResult.Cancelled
        } catch (e: Exception) {
            Logger.e("Sync operation encountered an error: ${e.message}", e)
            val msg = e.message ?: "Unknown sync error (${e::class.simpleName ?: "Exception"})"
            val metadata = SyncMetadata(
                lastSyncedTimestamp = currentEpochMillis(),
                lastSyncStatus = "Error: ${e::class.simpleName ?: "Exception"}",
                lastSyncError = msg
            )
            saveSyncMetadata(metadata)
            return SyncResult.Error(e, msg)
        } finally {
            try {
                adapter.close()
            } catch (e: Exception) {
                Logger.w("Failed to close $providerType storage adapter: ${e.message}")
            } finally {
                // Clean up temporary uncompressed working database to save space
                FileUtils.deleteFile(workingCachePath)
            }
        }
    }

    private suspend fun initialUpload(
        adapter: RemoteStorageAdapter,
        remoteFileName: String,
        liveDbPath: String,
        stagingPath: String,
        providerType: SyncProviderType,
        currentTargetKey: String
    ): SyncResult {
        Logger.i("Remote database does not exist. Performing initial upload of local database.")
        FileUtils.copyFile(liveDbPath, stagingPath)
        val stagingDriver = driverFactory.createDriverForPath(stagingPath)
        try {
            incrementalVacuum(stagingDriver)
        } catch (e: Exception) {
            Logger.w("Failed to vacuum staging database prior to initial upload: ${e.message}")
        } finally {
            stagingDriver.close()
        }

        if (!adapter.uploadFile(stagingPath, remoteFileName, null)) {
            val error = adapter.lastOperationError ?: "Failed to upload local database to remote storage"
            val metadata = SyncMetadata(
                lastSyncedTimestamp = currentEpochMillis(),
                lastSyncStatus = "Error: Upload",
                lastSyncError = error
            )
            saveSyncMetadata(metadata)
            return SyncResult.Error(IllegalStateException(error), error)
        }

        storeBaseCache(stagingPath, providerType, currentTargetKey)
        val stats = SyncStats(
            uploaded = tableHandlers.sumOf { it.selectRecordCount(localDatabase) },
            downloaded = 0
        )
        val finalHash = FileUtils.calculateFileSha256(stagingPath)
        val metadata = SyncMetadata(
            lastSyncedHash = finalHash,
            lastSyncedTimestamp = currentEpochMillis(),
            lastSyncStatus = "Success (${stats.uploaded} uploaded, ${stats.downloaded} downloaded)",
            lastSyncError = null,
            localSchemaVersion = Database.Companion.Schema.version,
            remoteSchemaVersion = Database.Companion.Schema.version
        )
        saveSyncMetadata(metadata)
        return SyncResult.Success(stats.toSummaryMessage(), metadata, stats)
    }

    private suspend fun downloadAndMigrateRemote(
        adapter: RemoteStorageAdapter,
        remoteFileName: String,
        stagingPath: String,
        providerType: SyncProviderType,
        expectedHash: String?
    ): SyncResult? {
        if (!adapter.downloadFile(remoteFileName, stagingPath)) {
            val error = "Failed to download remote database file"
            saveSyncMetadata(
                SyncMetadata(
                    lastSyncedTimestamp = currentEpochMillis(),
                    lastSyncStatus = "Error: Download",
                    lastSyncError = error
                )
            )
            return SyncResult.Error(IllegalStateException(error), error)
        }

        if (FileUtils.isGzipFile(stagingPath)) {
            val tempDecompressed = "$stagingPath.decompressed_${currentEpochMillis()}"
            if (FileUtils.decompressGzip(stagingPath, tempDecompressed)) {
                FileUtils.moveFile(tempDecompressed, stagingPath)
            } else {
                FileUtils.deleteFile(tempDecompressed)
            }
        }

        val stagingDriver = driverFactory.createDriverForPath(stagingPath)
        try {
            when (val compatibility = checkSchemaCompatibility(stagingDriver)) {
                is SchemaCompatibilityResult.LocalOlderThanRemote -> {
                    val direction = if (providerType == SyncProviderType.PEER_TO_PEER) {
                        "The server database schema is newer than this client (server schema ${compatibility.remoteVersion}, client schema ${compatibility.localVersion}). Upgrade the client to match the server."
                    } else {
                        "The remote database schema (${compatibility.remoteVersion}) is newer than this client (schema ${compatibility.localVersion}). Upgrade the client before syncing."
                    }
                    val message = "$direction See $SCHEMA_COMPATIBILITY_URL"
                    saveSyncMetadata(
                        SyncMetadata(
                            lastSyncedTimestamp = currentEpochMillis(),
                            lastSyncStatus = "Error: Schema Mismatch",
                            lastSyncError = message,
                            remoteSchemaVersion = compatibility.remoteVersion
                        )
                    )
                    return SyncResult.Error(IncompatibleSchemaException(message), message)
                }
                is SchemaCompatibilityResult.LocalNewerThanRemote -> {
                    if (providerType == SyncProviderType.PEER_TO_PEER) {
                        val message = "The server database schema is older than this client (server schema ${compatibility.remoteVersion}, client schema ${compatibility.localVersion}). Upgrade the server to match the client. See $SCHEMA_COMPATIBILITY_URL"
                        saveSyncMetadata(
                            SyncMetadata(
                                lastSyncedTimestamp = currentEpochMillis(),
                                lastSyncStatus = "Error: Schema Mismatch",
                                lastSyncError = message,
                                remoteSchemaVersion = compatibility.remoteVersion
                            )
                        )
                        return SyncResult.Error(IncompatibleSchemaException(message), message)
                    }

                    if (!adapter.createSchemaBackup(remoteFileName, compatibility.remoteVersion, expectedHash)) {
                        val message = "Could not create a versioned backup of the remote schema ${compatibility.remoteVersion}; remote migration was stopped to protect the original database."
                        saveSyncMetadata(
                            SyncMetadata(
                                lastSyncedTimestamp = currentEpochMillis(),
                                lastSyncStatus = "Error: Backup",
                                lastSyncError = message,
                                remoteSchemaVersion = compatibility.remoteVersion
                            )
                        )
                        return SyncResult.Error(IllegalStateException(message), message)
                    }

                    Logger.i("Migrating remote database from version ${compatibility.remoteVersion} to ${compatibility.localVersion} after creating a backup")
                    Database.Companion.Schema.migrate(stagingDriver, compatibility.remoteVersion, compatibility.localVersion)
                    setDbVersion(stagingDriver, compatibility.localVersion)
                }
                is SchemaCompatibilityResult.Compatible -> Unit
            }
        } finally {
            stagingDriver.close()
        }
        return null
    }

    private fun mergeStagingDatabase(
        providerType: SyncProviderType,
        stagingPath: String,
        compressedCachePath: String,
        workingCachePath: String
    ): SyncStats {
        val stagingDriver = driverFactory.createDriverForPath(stagingPath)
        var baseDriver: SqlDriver? = null
        try {
            val stagingDatabase = createDatabaseForDriver(stagingDriver, driverFactory, stagingPath)
            val hasBaseCache = when {
                FileUtils.fileExists(compressedCachePath) -> {
                    FileUtils.deleteFile(workingCachePath)
                    FileUtils.decompressGzip(compressedCachePath, workingCachePath)
                }
                else -> FileUtils.fileExists(workingCachePath)
            }

            var stats = SyncStats()
            if (!hasBaseCache) {
                Logger.i("Base cache absent for $providerType. Performing fresh sync / bootstrap.")
                if (tableHandlers.all { !it.hasRecords(localDatabase) }) {
                    Logger.i("Local database is empty. Bootstrapping from remote records.")
                    tableHandlers.forEach { handler ->
                        stats += handler.bootstrap(sourceDb = stagingDatabase, targetDb = localDatabase)
                    }
                } else {
                    tableHandlers.forEach { handler ->
                        stats += handler.unionMerge(localDb = localDatabase, remoteDb = stagingDatabase)
                    }
                }
            } else {
                Logger.i("Base cache exists for $providerType. Performing 3-way differential merge across all registered tables.")
                val openedBaseDriver = driverFactory.createDriverForPath(workingCachePath)
                baseDriver = openedBaseDriver
                val baseDatabase = createDatabaseForDriver(openedBaseDriver, driverFactory, workingCachePath)
                tableHandlers.forEach { handler ->
                    stats += handler.threeWayMerge(baseDb = baseDatabase, localDb = localDatabase, remoteDb = stagingDatabase)
                }
            }
            return stats
        } finally {
            baseDriver?.let { closeSyncDriver(it, "base-cache merge") }
            closeSyncDriver(stagingDriver, "staging merge")
        }
    }

    private fun closeSyncDriver(driver: SqlDriver, purpose: String) {
        try {
            driver.close()
        } catch (e: Exception) {
            Logger.w("Failed to close $purpose database driver: ${e.message}")
        }
    }

    private fun storeBaseCache(
        sourcePath: String,
        providerType: SyncProviderType,
        targetKey: String,
        sourceIsCompressed: Boolean = false
    ): Boolean {
        val cachePath = getSyncedCachePath(providerType)
        val workingCachePath = getSyncedWorkingCachePath(providerType)
        val metaPath = getSyncedCacheMetaPath(providerType)
        val tempCachePath = "$cachePath.tmp"
        FileUtils.deleteFile(tempCachePath)

        val stored = try {
            val prepared = if (sourceIsCompressed) {
                FileUtils.copyFile(sourcePath, tempCachePath)
            } else {
                FileUtils.compressGzip(sourcePath, tempCachePath)
            }
            prepared &&
                FileUtils.fileExists(tempCachePath) &&
                FileUtils.isGzipFile(tempCachePath) &&
                FileUtils.moveFile(tempCachePath, cachePath) &&
                FileUtils.isGzipFile(cachePath) &&
                FileUtils.writeUtf8String(metaPath, targetKey)
        } catch (e: Exception) {
            Logger.w("Failed to store compressed sync baseline: ${e.message}")
            false
        } finally {
            FileUtils.deleteFile(tempCachePath)
        }

        if (!stored) {
            FileUtils.deleteFile(cachePath)
            FileUtils.deleteFile(workingCachePath)
            FileUtils.deleteFile(metaPath)
            Logger.w("Could not store the sync baseline; the next sync will rebuild it.")
        }
        return stored
    }

    /**
     * Clears local sync staging and cache files and resets sync metadata in settings.
     * If [providerType] is specified, clears only that provider's cache and metadata key.
     * If [providerType] is null, clears all provider caches, staging, and metadata.
     */
    fun clearLocalSyncCache(providerType: SyncProviderType? = null) {
        try {
            if (providerType != null) {
                FileUtils.deleteFile(getSyncedCachePath(providerType))
                FileUtils.deleteFile(getSyncedWorkingCachePath(providerType))
                FileUtils.deleteFile(getSyncedCacheMetaPath(providerType))
                Logger.i("Cleared local sync cache for provider $providerType")
            } else {
                for (type in SyncProviderType.entries) {
                    FileUtils.deleteFile(getSyncedCachePath(type))
                    FileUtils.deleteFile(getSyncedWorkingCachePath(type))
                    FileUtils.deleteFile(getSyncedCacheMetaPath(type))
                }
                FileUtils.deleteFile(FileUtils.joinPath(getSyncDirectory(), "synced_cache.db"))
                FileUtils.deleteFile(FileUtils.joinPath(getSyncDirectory(), "synced_cache.db.gz"))
                FileUtils.deleteFile(getRemoteStagingPath())
                FileUtils.deleteFile(getMetadataPath())
                saveSyncMetadata(
                    SyncMetadata(
                        lastSyncedHash = null,
                        lastSyncedTimestamp = 0L,
                        lastSyncStatus = "Never Synced",
                        lastSyncError = null
                    )
                )
                Logger.i("Cleared all local sync caches and metadata")
            }
        } catch (e: Exception) {
            Logger.w("Failed to clear local sync cache: ${e.message}")
        }
    }

    /**
     * Resets the remote sync destination file and clears the local base cache for that provider.
     */
    suspend fun resetRemoteDestination(
        adapter: RemoteStorageAdapter,
        remoteFileName: String = SyncConfig.DEFAULT_REMOTE_DB_NAME
    ): Result<Unit> {
        return try {
            val deleteSuccess = adapter.deleteFile(remoteFileName)
            clearLocalSyncCache(adapter.providerType)
            if (deleteSuccess) {
                Logger.i("Successfully reset remote destination for provider ${adapter.providerType.name}")
                Result.success(Unit)
            } else {
                val err = "Failed to delete remote file for provider ${adapter.providerType.name}"
                Logger.w(err)
                Result.failure(Exception(err))
            }
        } catch (e: Exception) {
            Logger.e("Error resetting remote destination: ${e.message}", e)
            Result.failure(e)
        }
    }
}
