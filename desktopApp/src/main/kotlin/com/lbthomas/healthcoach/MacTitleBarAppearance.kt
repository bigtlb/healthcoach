package com.lbthomas.healthcoach

import com.lbthomas.healthcoach.core.enums.ThemeMode

/**
 * The value for macOS's `apple.awt.application.appearance` property that matches [themeMode]:
 * "system" follows the macOS light/dark setting (and its live changes), the others force one.
 */
internal fun macAppearanceFor(themeMode: ThemeMode): String = when (themeMode) {
    ThemeMode.SYSTEM -> "system"
    ThemeMode.LIGHT -> "NSAppearanceNameAqua"
    ThemeMode.DARK -> "NSAppearanceNameDarkAqua"
}

/**
 * Makes macOS window title bars match the app's theme setting. Without it, Java draws them in
 * light mode regardless of macOS or the app's theme.
 *
 * Java reads this property once, when its window system starts, so this must run before any
 * window or other AWT/Compose UI is created. Changing the theme while the app runs takes effect
 * for the title bar at the next start; with "System default", it follows macOS live.
 * Does nothing on other platforms.
 */
internal fun applyMacTitleBarAppearance(themeMode: ThemeMode) {
    if (!System.getProperty("os.name", "").lowercase().contains("mac")) return
    System.setProperty("apple.awt.application.appearance", macAppearanceFor(themeMode))
}
