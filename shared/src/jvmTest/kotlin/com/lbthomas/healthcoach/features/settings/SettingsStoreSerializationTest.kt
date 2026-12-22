package com.lbthomas.healthcoach.features.settings

import com.lbthomas.healthcoach.features.settings.data.SettingsStore
import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsStoreSerializationTest {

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
}