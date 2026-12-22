package com.lbthomas.healthcoach

import com.lbthomas.healthcoach.core.enums.ThemeMode
import kotlin.test.Test
import kotlin.test.assertEquals

class MacTitleBarAppearanceTest {
    @Test
    fun mapsEachThemeModeToMacAppearance() {
        assertEquals("system", macAppearanceFor(ThemeMode.SYSTEM))
        assertEquals("NSAppearanceNameAqua", macAppearanceFor(ThemeMode.LIGHT))
        assertEquals("NSAppearanceNameDarkAqua", macAppearanceFor(ThemeMode.DARK))
    }
}
