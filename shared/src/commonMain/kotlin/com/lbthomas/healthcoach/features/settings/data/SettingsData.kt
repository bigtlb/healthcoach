package com.lbthomas.healthcoach.features.settings.data

import com.lbthomas.healthcoach.core.enums.FontSizePreference
import com.lbthomas.healthcoach.core.enums.GraphTimeFrame
import com.lbthomas.healthcoach.core.enums.SelectedPage
import com.lbthomas.healthcoach.core.enums.ShareImageType
import com.lbthomas.healthcoach.core.enums.ThemeMode
import com.lbthomas.healthcoach.core.enums.WeightUnit
import com.lbthomas.healthcoach.core.sync.SyncConfig
import com.lbthomas.healthcoach.core.sync.SyncProviderType
import com.lbthomas.healthcoach.core.sync.p2p.PeerClientRecord
import com.lbthomas.healthcoach.core.theme.AppTheme
import kotlinx.serialization.Serializable

@Serializable
data class AccessibilitySettings(
    val uiScale: Float = 1.0f
)

@Serializable
data class AppearanceSettings(
    val adaptiveDisplay: Boolean = true,
    val appTheme: String = AppTheme.DEFAULT,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val bodyTextSize: FontSizePreference = FontSizePreference.MEDIUM,
    val labelTextSize: FontSizePreference = FontSizePreference.MEDIUM
)

@Serializable
data class BloodPressureSettings(
    val showInGraph: Boolean = true,
    val showPulseInGraph: Boolean = false
)

@Serializable
data class FoodJournalSettings(
    val showInGraph: Boolean = true
)

@Serializable
data class OnlineSearchAuditEntry(
    val timestampMillis: Long,
    val action: String,
    val query: String,
    val host: String,
    val responseStatus: Int?,
    val itemCount: Int,
    val responseReason: String? = null
)

@Serializable
data class OnlineSearchDailyRequestCount(
    val day: String,
    val requestCount: Int
)

@Serializable
data class OnlineSearchRequestTimestamp(
    val timestampMillis: Long,
    val host: String
)

@Serializable
data class OnlineSearchSettings(
    val enabled: Boolean = true,
    val openFoodFactsEnabled: Boolean = true,
    val usdaEnabled: Boolean = true,
    val detailedSearchLogging: Boolean = false,
    val usdaApiKey: String = "",
    val auditEntries: List<OnlineSearchAuditEntry> = emptyList(),
    val dailyRequestCounts: Map<String, OnlineSearchDailyRequestCount> = emptyMap(),
    val recentRequestTimestamps: List<OnlineSearchRequestTimestamp> = emptyList()
)

fun OnlineSearchSettings.requestCountsForLastHour(nowMillis: Long): Map<String, Int> {
    val cutoffMillis = nowMillis - ONE_HOUR_MILLIS
    return recentRequestTimestamps.asSequence()
        .filter { it.timestampMillis in cutoffMillis..nowMillis }
        .groupingBy(OnlineSearchRequestTimestamp::host)
        .eachCount()
}

private const val ONE_HOUR_MILLIS = 3_600_000L

const val MAX_ONLINE_SEARCH_AUDIT_ENTRIES = 50

@Serializable
data class PeerSyncSettings(
    val deviceName: String = "",
    val instanceId: String = "",
    val isServerMode: Boolean = false,
    val lastConnectedTimestamp: Long? = null,
    val localServerEnabled: Boolean = false,
    val localServerHistory: List<PeerClientRecord> = emptyList(),
    val localServerPin: String = "",
    val localServerPort: Int = SyncConfig.DEFAULT_P2P_PORT,
    val serverHost: String = "",
    val serverInstanceId: String? = null,
    val serverName: String = "",
    val serverPort: Int = SyncConfig.DEFAULT_P2P_PORT,
    val serverToken: String = ""
)

@Serializable
data class SyncSettings(
    val autoSyncIntervalMinutes: Int = 0,
    val autoSyncOnClose: Boolean = false,
    val googleAccessToken: String = "",
    val googleAccountEmail: String = "",
    val googleRefreshToken: String = "",
    val googleRefreshTokenExpiresAt: Long? = null,
    val googleTokenExpiresAt: Long? = null,
    val googleTokenStatus: String = "",
    val googleDriveFolderId: String = "",
    val googleDriveFolderName: String = SyncConfig.DEFAULT_GOOGLE_DRIVE_FOLDER_NAME,
    val lastSyncError: String? = null,
    val lastSyncFailed: Boolean = false,
    val lastSyncHash: String? = null,
    val lastLocalSchemaVersion: Long? = null,
    val lastRemoteSchemaVersion: Long? = null,
    val lastSyncStatus: String = "Never",
    val lastSyncTime: Long? = null,
    val localSyncPath: String = "",
    val remoteFileName: String = SyncConfig.DEFAULT_REMOTE_DB_NAME,
    val syncEnabled: Boolean = false,
    val syncProvider: SyncProviderType = SyncProviderType.LOCAL_FOLDER,
    val googleDriveVisibleFolderMigrationVersion: Int = 0,
    val googleDriveMigrationNoticePending: Boolean = false
)

@Serializable
data class UiSettings(
    val selectedGraphTimeFrame: GraphTimeFrame = GraphTimeFrame.ALL,
    val selectedPage: SelectedPage = SelectedPage.WeightView,
    val dailyNutritionExpanded: Boolean = false,
    val splitterPosition: Float = 0.5f,
    val windowHeight: Int = 600,
    val windowMaximized: Boolean = false,
    val windowWidth: Int = 800,
    val windowX: Int = 100,
    val windowY: Int = 100
)

@Serializable
data class SharingSettings(
    val selectedTimeFrame: GraphTimeFrame = GraphTimeFrame.ONE_MONTH,
    val showAbsoluteWeight: Boolean = true,
    val imageType: ShareImageType = ShareImageType.CHART,
    val mastodonInstance: String = "mastodon.social"
)

@Serializable
data class WeightSettings(
    val showInGraph: Boolean = true,
    val unit: WeightUnit = WeightUnit.US
)

@Serializable
data class SettingsData(
    val accessibility: AccessibilitySettings = AccessibilitySettings(),
    val appearance: AppearanceSettings = AppearanceSettings(),
    val bloodPressure: BloodPressureSettings = BloodPressureSettings(),
    val foodJournal: FoodJournalSettings = FoodJournalSettings(),
    val onlineSearch: OnlineSearchSettings = OnlineSearchSettings(),
    val peerSync: PeerSyncSettings = PeerSyncSettings(),
    val sharing: SharingSettings = SharingSettings(),
    val sync: SyncSettings = SyncSettings(),
    val ui: UiSettings = UiSettings(),
    val weight: WeightSettings = WeightSettings()
) {
    val graphTimeFrame: GraphTimeFrame get() = ui.selectedGraphTimeFrame

    fun toSyncConfig(): SyncConfig {
        val localPath = when (sync.syncProvider) {
            SyncProviderType.LOCAL_FOLDER -> sync.localSyncPath
            else -> ""
        }
        return SyncConfig(
            providerType = sync.syncProvider,
            remoteFileName = sync.remoteFileName.ifBlank { SyncConfig.DEFAULT_REMOTE_DB_NAME },
            localFolderPath = localPath,
            googleAccountEmail = sync.googleAccountEmail,
            googleAccessToken = sync.googleAccessToken,
            googleRefreshToken = sync.googleRefreshToken,
            googleDriveFolderId = sync.googleDriveFolderId,
            googleDriveFolderName = sync.googleDriveFolderName,
            peerServerHost = peerSync.serverHost,
            peerServerPort = peerSync.serverPort,
            peerServerToken = peerSync.serverToken,
            peerServerName = peerSync.serverName,
            peerServerInstanceId = peerSync.serverInstanceId ?: "",
            clientInstanceId = peerSync.instanceId,
            clientDeviceName = peerSync.deviceName
        )
    }
}
