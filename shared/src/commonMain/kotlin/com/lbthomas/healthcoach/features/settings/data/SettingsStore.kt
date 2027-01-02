package com.lbthomas.healthcoach.features.settings.data

import com.lbthomas.healthcoach.core.getDefaultDeviceName
import com.lbthomas.healthcoach.core.sync.SyncConfig
import com.lbthomas.healthcoach.core.sync.SyncProviderType
import com.lbthomas.healthcoach.core.sync.p2p.PeerClientRecord
import com.lbthomas.healthcoach.core.utils.generateUuid
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.serialization.json.Json
import java.io.File

open class SettingsStore(private val settingsFile: File) {
    companion object {
        private const val GOOGLE_DRIVE_VISIBLE_FOLDER_MIGRATION_VERSION = 1
        private const val ONE_HOUR_MILLIS = 3_600_000L
    }
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<SettingsData> = _settings.asStateFlow()

    private fun loadSettings(): SettingsData {
        val loaded = runCatching {
            if (settingsFile.exists()) {
                json.decodeFromString<SettingsData>(settingsFile.readText())
            } else {
                SettingsData()
            }
        }.getOrDefault(SettingsData())

        val ensured = ensureInstanceIdentity(migrateGoogleDriveVisibleFolderSettings(loaded))
        if (ensured != loaded) {
            saveSettings(ensured)
        }
        return ensured
    }

    private fun migrateGoogleDriveVisibleFolderSettings(settings: SettingsData): SettingsData {
        val sync = settings.sync
        if (sync.googleDriveVisibleFolderMigrationVersion >= GOOGLE_DRIVE_VISIBLE_FOLDER_MIGRATION_VERSION) {
            return settings
        }

        val migratedSync = if (sync.syncProvider == SyncProviderType.GOOGLE_DRIVE) {
            sync.copy(
                googleAccessToken = "",
                googleAccountEmail = "",
                googleRefreshToken = "",
                googleRefreshTokenExpiresAt = null,
                googleTokenExpiresAt = null,
                googleTokenStatus = "",
                googleDriveFolderId = "",
                googleDriveFolderName = SyncConfig.DEFAULT_GOOGLE_DRIVE_FOLDER_NAME,
                lastSyncError = null,
                lastSyncFailed = false,
                lastSyncHash = null,
                lastLocalSchemaVersion = null,
                lastRemoteSchemaVersion = null,
                lastSyncStatus = "Never",
                lastSyncTime = null,
                syncEnabled = false,
                googleDriveVisibleFolderMigrationVersion = GOOGLE_DRIVE_VISIBLE_FOLDER_MIGRATION_VERSION,
                googleDriveMigrationNoticePending = true
            )
        } else {
            sync.copy(googleDriveVisibleFolderMigrationVersion = GOOGLE_DRIVE_VISIBLE_FOLDER_MIGRATION_VERSION)
        }

        return settings.copy(sync = migratedSync)
    }

    private fun ensureInstanceIdentity(settings: SettingsData): SettingsData {
        var peerSync = settings.peerSync
        var updated = false
        if (peerSync.instanceId.isBlank()) {
            peerSync = peerSync.copy(instanceId = generateUuid())
            updated = true
        }
        if (peerSync.deviceName.isBlank() || peerSync.deviceName == "HealthCoach Device") {
            peerSync = peerSync.copy(deviceName = getDefaultDeviceName())
            updated = true
        }
        return if (updated) settings.copy(peerSync = peerSync) else settings
    }

    fun updateSettings(transform: (SettingsData) -> SettingsData) {
        val updated = _settings.updateAndGet(transform)
        saveSettings(updated)
    }

    fun setPeerServerPin(pin: String) {
        updateSettings { it.copy(peerSync = it.peerSync.copy(localServerPin = pin)) }
    }

    fun addServerHistoryRecord(record: PeerClientRecord) {
        updateSettings { current ->
            val existing = current.peerSync.localServerHistory.find { it.clientInstanceId == record.clientInstanceId }
            val tokenToUse = record.authToken.ifBlank { existing?.authToken.orEmpty() }
            val mergedRecord = record.copy(authToken = tokenToUse)
            val filtered = current.peerSync.localServerHistory.filter { it.clientInstanceId != record.clientInstanceId }
            current.copy(peerSync = current.peerSync.copy(localServerHistory = listOf(mergedRecord) + filtered))
        }
    }

    fun clearServerHistory() {
        updateSettings { it.copy(peerSync = it.peerSync.copy(localServerHistory = emptyList())) }
    }

    fun recordOnlineSearchRequest(entry: OnlineSearchAuditEntry, day: String) {
        updateSettings { current ->
            val previousCount = current.onlineSearch.dailyRequestCounts[entry.host]
            val requestCount = if (previousCount?.day == day) previousCount.requestCount + 1 else 1
            val cutoffMillis = entry.timestampMillis - ONE_HOUR_MILLIS
            current.copy(
                onlineSearch = current.onlineSearch.copy(
                    auditEntries = (listOf(entry) + current.onlineSearch.auditEntries)
                        .take(MAX_ONLINE_SEARCH_AUDIT_ENTRIES),
                    dailyRequestCounts = current.onlineSearch.dailyRequestCounts + (
                        entry.host to OnlineSearchDailyRequestCount(day, requestCount)
                        ),
                    recentRequestTimestamps = current.onlineSearch.recentRequestTimestamps
                        .filter { it.timestampMillis in cutoffMillis..entry.timestampMillis } +
                        OnlineSearchRequestTimestamp(entry.timestampMillis, entry.host)
                )
            )
        }
    }

    fun clearOnlineSearchAuditHistory() {
        updateSettings {
            it.copy(onlineSearch = it.onlineSearch.copy(auditEntries = emptyList()))
        }
    }

    fun resetSettings() {
        val fresh = ensureInstanceIdentity(SettingsData())
        _settings.value = fresh
        saveSettings(fresh)
    }

    private fun saveSettings(settingsToSave: SettingsData) {
        runCatching {
            val parent = settingsFile.parentFile
            if (parent != null && !parent.exists()) {
                parent.mkdirs()
            }
            settingsFile.writeText(json.encodeToString(settingsToSave))
        }
    }

}
