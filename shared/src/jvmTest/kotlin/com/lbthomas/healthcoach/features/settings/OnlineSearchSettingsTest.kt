package com.lbthomas.healthcoach.features.settings

import com.lbthomas.healthcoach.features.foodjournal.data.USDA_DEMO_KEY
import com.lbthomas.healthcoach.features.foodjournal.data.resolveUsdaApiKey
import com.lbthomas.healthcoach.features.settings.data.SettingsStore
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OnlineSearchSettingsTest {

    @Test
    fun rawUsdaKeyRoundTripsThroughJsonEscaping() {
        val settingsFile = File.createTempFile("online_search_settings", ".json")
        val key = " key/with\\slash\"quote\nnext-line "
        try {
            SettingsStore(settingsFile).updateSettings {
                it.copy(onlineSearch = it.onlineSearch.copy(usdaApiKey = key))
            }

            assertTrue("\\\"" in settingsFile.readText())
            assertEquals(key, SettingsStore(settingsFile).settings.value.onlineSearch.usdaApiKey)
        } finally {
            settingsFile.delete()
        }
    }

    @Test
    fun detailedSearchLoggingDefaultsOffAndPersistsWhenEnabled() {
        val settingsFile = File.createTempFile("online_search_logging", ".json")
        try {
            settingsFile.writeText("""{"onlineSearch":{}}""")
            val settingsStore = SettingsStore(settingsFile)

            assertEquals(false, settingsStore.settings.value.onlineSearch.detailedSearchLogging)

            settingsStore.updateSettings {
                it.copy(onlineSearch = it.onlineSearch.copy(detailedSearchLogging = true))
            }

            assertEquals(true, SettingsStore(settingsFile).settings.value.onlineSearch.detailedSearchLogging)
        } finally {
            settingsFile.delete()
        }
    }

    @Test
    fun blankKeyUsesDemoKeyAndConfiguredKeyIsTrimmed() {
        assertEquals(USDA_DEMO_KEY, resolveUsdaApiKey(""))
        assertEquals(USDA_DEMO_KEY, resolveUsdaApiKey("   "))
        assertEquals("personal-key", resolveUsdaApiKey(" personal-key "))
    }
}