package com.lbthomas.healthcoach.core.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.lbthomas.healthcoach.core.enums.FontSizePreference
import com.lbthomas.healthcoach.core.enums.ThemeMode

@Composable
fun HealthCoachTheme(
    theme: ThemeDefinition? = null,
    availableThemes: List<ThemeDefinition> = listOfNotNull(theme),
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    bodyTextSize: FontSizePreference = FontSizePreference.MEDIUM,
    labelTextSize: FontSizePreference = FontSizePreference.MEDIUM,
    uiScale: Float = 1.0f,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = when {
        theme != null && isDark -> theme.darkScheme
        theme != null -> theme.lightScheme
        isDark -> darkColorScheme()
        else -> lightColorScheme()
    }
    val graphTokens = when {
        theme != null && isDark -> theme.darkGraph
        theme != null -> theme.lightGraph
        else -> LocalThemeGraphTokens.current
    }
    val typography = appTypography(
        bodyDeltaSp = bodyTextSize.deltaSp,
        labelDeltaSp = labelTextSize.deltaSp
    )

    val currentDensity = LocalDensity.current
    val effectiveScale = uiScale.coerceIn(0.5f, 2.5f)
    val scaledDensity = remember(currentDensity, effectiveScale) {
        Density(
            density = currentDensity.density * effectiveScale,
            fontScale = currentDensity.fontScale
        )
    }

    CompositionLocalProvider(
        LocalThemeGraphTokens provides graphTokens,
        LocalThemeCatalog provides availableThemes,
        LocalDensity provides scaledDensity
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content
        )
    }
}
