package com.lbthomas.healthcoach.features.settings.ui.tabs

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.lbthomas.healthcoach.features.settings.ui.components.*
import com.lbthomas.healthcoach.core.di.previewAppModule
import com.lbthomas.healthcoach.core.enums.ThemeMode
import com.lbthomas.healthcoach.core.ui.VerticalScrollbarBox
import com.lbthomas.healthcoach.core.theme.HealthCoachTheme
import com.lbthomas.healthcoach.core.theme.LocalThemeCatalog
import com.lbthomas.healthcoach.core.theme.ThemeDefinition
import com.lbthomas.healthcoach.core.theme.loadPackagedThemeDefinitions
import com.lbthomas.healthcoach.core.theme.resolveTheme
import com.lbthomas.healthcoach.features.settings.SettingsViewModel
import com.lbthomas.healthcoach.features.settings.data.SettingsData
import org.koin.compose.KoinApplication
import org.koin.compose.koinInject
import org.koin.dsl.koinConfiguration

@Composable
internal fun AppearanceTabContent(
    settings: SettingsData,
    settingsViewModel: SettingsViewModel
) {
    val scrollState = rememberScrollState()
    VerticalScrollbarBox(state = scrollState, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(SettingsDialogDefaults.SectionSpacing)
        ) {
            ThemeModeOptions(settings, settingsViewModel)
            AdaptiveDisplayOptions(settings, settingsViewModel)
            ThemePaletteOptions(settings, settingsViewModel)
        }
    }
}

@Composable
private fun ThemePaletteOptions(
    settings: SettingsData,
    settingsViewModel: SettingsViewModel
) {
    val themes = LocalThemeCatalog.current
    val isDark = when (settings.appearance.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val selectedThemeId = themes.resolveTheme(settings.appearance.appTheme)?.id
    SettingsSection(title = "Color Theme") {
        Text("Choose a theme", color = MaterialTheme.colorScheme.onSurfaceVariant)
        themes.forEach { theme ->
            val isSelected = selectedThemeId == theme.id
            ThemePreviewCard(
                theme = theme,
                isDark = isDark,
                selected = isSelected,
                onClick = { settingsViewModel.setAppTheme(theme.id) }
            )
        }
    }
}

@Composable
private fun ThemeModeOptions(
    settings: SettingsData,
    settingsViewModel: SettingsViewModel
) {
    SettingsSection(title = "Theme Mode") {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            ThemeMode.entries.forEachIndexed { index, mode ->
                SegmentedButton(
                    modifier = Modifier.weight(if (mode == ThemeMode.SYSTEM) 1.25f else 1f),
                    selected = settings.appearance.themeMode == mode,
                    onClick = { settingsViewModel.setThemeMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = ThemeMode.entries.size
                    )
                ) {
                    Text(if (mode == ThemeMode.SYSTEM) "System" else mode.displayName, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun AdaptiveDisplayOptions(
    settings: SettingsData,
    settingsViewModel: SettingsViewModel
) {
    SettingsSection(title = "Display Options") {
        SettingSwitchRow(
            text = "Adaptive Display",
            checked = settings.appearance.adaptiveDisplay,
            onCheckedChange = { checked ->
                settingsViewModel.setAdaptiveDisplay(checked)
            }
        )
    }
}

@Preview
@Composable
private fun AppearanceTabPreview() {
    KoinApplication(
        configuration = koinConfiguration(declaration = { modules(previewAppModule) }),
        content = {
            val settingsViewModel: SettingsViewModel = koinInject()
            val settings by settingsViewModel.settings.collectAsState()
            val themeCatalog by produceState<List<ThemeDefinition>>(emptyList()) {
                value = loadPackagedThemeDefinitions()
            }
            HealthCoachTheme(
                theme = themeCatalog.resolveTheme(settings.appearance.appTheme),
                availableThemes = themeCatalog
            ) {
                Surface(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                    AppearanceTabContent(
                        settings = settings,
                        settingsViewModel = settingsViewModel
                    )
                }
            }
        }
    )
}
