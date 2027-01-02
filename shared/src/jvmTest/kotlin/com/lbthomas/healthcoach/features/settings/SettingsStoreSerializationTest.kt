package com.lbthomas.healthcoach.features.settings

import com.lbthomas.healthcoach.features.settings.data.SettingsStore
import com.lbthomas.healthcoach.core.sync.SyncConfig
import com.lbthomas.healthcoach.core.sync.SyncProviderType
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsStoreSerializationTest {

    @Test
    fun dailyNutritionPanelPreferencePersistsAcrossReload() {
        val settingsFile = File.createTempFile("settings_daily_nutrition", ".json")
        try {
            val settingsStore = SettingsStore(settingsFile)
            assertFalse(settingsStore.settings.value.ui.dailyNutritionExpanded)

            settingsStore.updateSettings {
                it.copy(ui = it.ui.copy(dailyNutritionExpanded = true))
            }

            assertTrue(SettingsStore(settingsFile).settings.value.ui.dailyNutritionExpanded)
        } finally {
            settingsFile.delete()
        }
    }

    @Test
    fun updateRemovesDeprecatedBloodPressureSettingsFromFile() {
        val settingsFile = File.createTempFile("settings_store", ".json")
        try {
            settingsFile.writeText(
                """
                {
                  "bloodPressure": {
                    "showDailyAverages": false,
                    "showDailyChanges": false,
                    "showInGraph": true,
                    "showMonthlyAverages": false,
                    "showMonthlyChanges": false,
                    "showPulseInGraph": true
                  },
                  "peerSync": {
                    "deviceName": "Existing desktop",
                    "instanceId": "existing-instance"
                  }
                }
                """.trimIndent()
            )

            val settingsStore = SettingsStore(settingsFile)
            assertTrue(settingsStore.settings.value.bloodPressure.showPulseInGraph)
            assertTrue(settingsStore.settings.value.onlineSearch.enabled)
            assertTrue(settingsStore.settings.value.onlineSearch.openFoodFactsEnabled)
            assertTrue(settingsStore.settings.value.onlineSearch.usdaEnabled)

            settingsStore.updateSettings { it.copy(ui = it.ui.copy(windowWidth = 1024)) }

            val savedSettings = settingsFile.readText()
            assertFalse(savedSettings.contains("showDailyAverages"))
            assertFalse(savedSettings.contains("showDailyChanges"))
            assertFalse(savedSettings.contains("showMonthlyAverages"))
            assertFalse(savedSettings.contains("showMonthlyChanges"))
            assertTrue(savedSettings.contains("showPulseInGraph"))
            assertTrue(savedSettings.contains("1024"))
        } finally {
            settingsFile.delete()
        }
    }

    @Test
    fun legacyThemeIdsRemainReadableAsStrings() {
        listOf("DEFAULT", "BLUE", "GREEN", "TEAL").forEach { themeId ->
            val settingsFile = File.createTempFile("settings_theme", ".json")
            try {
                settingsFile.writeText("""{"appearance":{"appTheme":"$themeId"}}""")

                assertEquals(themeId, SettingsStore(settingsFile).settings.value.appearance.appTheme)
            } finally {
                settingsFile.delete()
            }
        }
    }

    @Test
    fun existingGoogleDriveSettingsArePausedAndClearedOnceForVisibleFolderMigration() {
        val settingsFile = File.createTempFile("settings_google_drive_migration", ".json")
        try {
            settingsFile.writeText(
                """
                {
                  "sync": {
                    "syncEnabled": true,
                    "syncProvider": "GOOGLE_DRIVE",
                    "googleAccessToken": "old-access-token",
                    "googleRefreshToken": "old-refresh-token",
                    "googleAccountEmail": "person@example.com",
                    "googleTokenExpiresAt": 1000,
                    "googleRefreshTokenExpiresAt": 2000,
                    "googleTokenStatus": "Valid",
                    "googleDriveFolderId": "old-folder-id",
                    "googleDriveFolderName": "Old folder",
                    "lastSyncHash": "old-hash",
                    "lastSyncStatus": "Success",
                    "lastSyncTime": 3000
                  }
                }
                """.trimIndent()
            )

            val migrated = SettingsStore(settingsFile).settings.value.sync

            assertEquals(SyncProviderType.GOOGLE_DRIVE, migrated.syncProvider)
            assertFalse(migrated.syncEnabled)
            assertTrue(migrated.googleAccessToken.isBlank())
            assertTrue(migrated.googleRefreshToken.isBlank())
            assertTrue(migrated.googleAccountEmail.isBlank())
            assertEquals("", migrated.googleTokenStatus)
            assertEquals(null, migrated.googleTokenExpiresAt)
            assertEquals(null, migrated.googleRefreshTokenExpiresAt)
            assertTrue(migrated.googleDriveFolderId.isBlank())
            assertEquals(SyncConfig.DEFAULT_GOOGLE_DRIVE_FOLDER_NAME, migrated.googleDriveFolderName)
            assertEquals(null, migrated.lastSyncHash)
            assertEquals("Never", migrated.lastSyncStatus)
            assertEquals(null, migrated.lastSyncTime)
            assertTrue(migrated.googleDriveMigrationNoticePending)

            SettingsStore(settingsFile).updateSettings {
                it.copy(
                    sync = it.sync.copy(
                        googleAccessToken = "new-access-token",
                        googleRefreshToken = "new-refresh-token",
                        googleDriveFolderId = "new-folder-id",
                        googleDriveMigrationNoticePending = false
                    )
                )
            }
            val reloaded = SettingsStore(settingsFile).settings.value.sync
            assertFalse(reloaded.googleDriveMigrationNoticePending)
            assertEquals("new-access-token", reloaded.googleAccessToken)
            assertEquals("new-refresh-token", reloaded.googleRefreshToken)
            assertEquals("new-folder-id", reloaded.googleDriveFolderId)
        } finally {
            settingsFile.delete()
        }
    }

    @Test
    fun visibleFolderMigrationDoesNotResetNonGoogleSyncSettings() {
        val settingsFile = File.createTempFile("settings_local_migration", ".json")
        try {
            settingsFile.writeText(
                """
                {
                  "sync": {
                    "syncEnabled": true,
                    "syncProvider": "LOCAL_FOLDER",
                    "localSyncPath": "/tmp/healthcoach-sync",
                    "googleAccessToken": "unrelated-token",
                    "googleDriveFolderId": "unrelated-folder"
                  }
                }
                """.trimIndent()
            )

            val sync = SettingsStore(settingsFile).settings.value.sync

            assertEquals(SyncProviderType.LOCAL_FOLDER, sync.syncProvider)
            assertTrue(sync.syncEnabled)
            assertEquals("/tmp/healthcoach-sync", sync.localSyncPath)
            assertEquals("unrelated-token", sync.googleAccessToken)
            assertEquals("unrelated-folder", sync.googleDriveFolderId)
            assertFalse(sync.googleDriveMigrationNoticePending)
        } finally {
            settingsFile.delete()
        }
    }
}