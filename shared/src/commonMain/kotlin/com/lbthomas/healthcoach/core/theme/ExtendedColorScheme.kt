package com.lbthomas.healthcoach.core.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class ColorFamily(
    val color: Color,
    val onColor: Color,
    val colorContainer: Color,
    val onColorContainer: Color
)

@Immutable
data class ExtendedColorScheme(
    val graphWeight: ColorFamily,
    val graphSystolic: ColorFamily,
    val graphDiastolic: ColorFamily,
    val graphPulse: ColorFamily,
    val graphCalories: ColorFamily,
    val weightIncrease: ColorFamily,
    val weightDecrease: ColorFamily,
    val weightNoChange: ColorFamily,
)

private val unspecifiedColorFamily = ColorFamily(
    color = Color.Unspecified,
    onColor = Color.Unspecified,
    colorContainer = Color.Unspecified,
    onColorContainer = Color.Unspecified
)

private val unspecifiedExtendedColors = ExtendedColorScheme(
    graphWeight = unspecifiedColorFamily,
    graphSystolic = unspecifiedColorFamily,
    graphDiastolic = unspecifiedColorFamily,
    graphPulse = unspecifiedColorFamily,
    graphCalories = unspecifiedColorFamily,
    weightIncrease = unspecifiedColorFamily,
    weightDecrease = unspecifiedColorFamily,
    weightNoChange = unspecifiedColorFamily
)

private val unspecifiedThemeGraphTokens = ThemeGraphTokens(
    extendedColors = unspecifiedExtendedColors,
    maintenanceReference = Color.Unspecified,
    targetReference = Color.Unspecified,
    bloodPressureCategories = emptyMap()
)

val LocalThemeGraphTokens = staticCompositionLocalOf { unspecifiedThemeGraphTokens }

val MaterialTheme.themeGraphTokens: ThemeGraphTokens
    @Composable
    @ReadOnlyComposable
    get() = LocalThemeGraphTokens.current

val MaterialTheme.extendedColors: ExtendedColorScheme
    @Composable
    @ReadOnlyComposable
    get() = themeGraphTokens.extendedColors
